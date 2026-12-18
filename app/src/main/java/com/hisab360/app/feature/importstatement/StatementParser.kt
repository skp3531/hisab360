package com.hisab360.app.feature.importstatement

import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.feature.sms.CategorySuggester
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.w3c.dom.Element
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.time.LocalDate
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class ColumnMapping(
    val dateCol: Int = 0,
    val narrationCol: Int = 1,
    val debitCol: Int? = null,
    val creditCol: Int? = null,
    val signedAmountCol: Int? = null,
    val typeCol: Int? = null,
    val balanceCol: Int? = null,
    val referenceCol: Int? = null
)

data class ParsedStatementTable(
    val format: CaptureSource,
    val bankPreset: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val suggestedMapping: ColumnMapping
)

data class NormalizedStatementRow(
    val rowIndex: Int,
    val date: LocalDate,
    val narration: String,
    val amountPaise: Long,
    val isCredit: Boolean,
    val referenceNumber: String,
    val runningBalancePaise: Long?,
    val suggestedCategory: String
)

data class CardStatementPdfSummary(
    val totalDuePaise: Long?,
    val minimumDuePaise: Long?,
    val statementDate: LocalDate?,
    val dueDate: LocalDate?,
    val cardLast4: String
)

sealed class StatementParseOutcome {
    data class Success(val table: ParsedStatementTable) : StatementParseOutcome()
    data object PasswordRequired : StatementParseOutcome()
    data object InvalidPassword : StatementParseOutcome()
    data class ScannedPdfUnsupported(val reason: String) : StatementParseOutcome()
    data class Error(val message: String) : StatementParseOutcome()
}

object StatementParser {

    fun parseCsv(inputStream: InputStream): StatementParseOutcome {
        return try {
            val allRows = mutableListOf<List<String>>()
            BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
                val rawText = reader.readText().removePrefix("\uFEFF")
                allRows.addAll(parseCsvText(rawText))
            }
            val cleaned = allRows.filter { row -> row.any { it.isNotBlank() } }
            if (cleaned.isEmpty()) {
                return StatementParseOutcome.Error("CSV file contains no readable rows")
            }
            val headerIdx = detectHeaderRowIndex(cleaned)
            val headers = cleaned[headerIdx]
            val dataRows = cleaned.drop(headerIdx + 1)
            val preset = detectBankPreset(cleaned.take(headerIdx + 1).flatten())
            val mapping = inferColumnMapping(headers)
            StatementParseOutcome.Success(
                ParsedStatementTable(
                    format = CaptureSource.CSV,
                    bankPreset = preset,
                    headers = headers,
                    rows = dataRows,
                    suggestedMapping = mapping
                )
            )
        } catch (e: Exception) {
            StatementParseOutcome.Error("Failed to parse CSV: ${e.message ?: "Unknown error"}")
        }
    }

    fun parseCsvText(csvText: String): List<List<String>> {
        val result = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val currentCell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < csvText.length) {
            val c = csvText[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < csvText.length && csvText[i + 1] == '"') {
                        currentCell.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    currentRow.add(currentCell.toString().trim())
                    currentCell.setLength(0)
                }
                (c == '\n' || c == '\r') && !inQuotes -> {
                    if (c == '\r' && i + 1 < csvText.length && csvText[i + 1] == '\n') i++
                    currentRow.add(currentCell.toString().trim())
                    currentCell.setLength(0)
                    if (currentRow.any { it.isNotEmpty() }) {
                        result.add(currentRow)
                    }
                    currentRow = mutableListOf()
                }
                else -> currentCell.append(c)
            }
            i++
        }
        if (currentCell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentCell.toString().trim())
            if (currentRow.any { it.isNotEmpty() }) {
                result.add(currentRow)
            }
        }
        return result
    }

    fun parseXlsx(bytes: ByteArray): StatementParseOutcome {
        return try {
            var sharedStrings = emptyList<String>()
            val sheetEntries = mutableListOf<Pair<String, ByteArray>>()

            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    val content = zis.readBytes()
                    when {
                        name == "xl/sharedStrings.xml" -> sharedStrings = parseSharedStringsXml(content)
                        name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") ->
                            sheetEntries.add(name to content)
                    }
                    entry = zis.nextEntry
                }
            }

            val firstSheet = sheetEntries.minByOrNull { it.first }?.second
                ?: return StatementParseOutcome.Error("No readable worksheet found in XLSX file")

            val rows = parseWorksheetXml(firstSheet, sharedStrings)
                .filter { row -> row.any { it.isNotBlank() } }

            if (rows.isEmpty()) {
                return StatementParseOutcome.Error("XLSX worksheet is empty")
            }
            val headerIdx = detectHeaderRowIndex(rows)
            val headers = rows[headerIdx]
            val dataRows = rows.drop(headerIdx + 1)
            val preset = detectBankPreset(rows.take(headerIdx + 1).flatten())
            StatementParseOutcome.Success(
                ParsedStatementTable(
                    format = CaptureSource.XLSX,
                    bankPreset = preset,
                    headers = headers,
                    rows = dataRows,
                    suggestedMapping = inferColumnMapping(headers)
                )
            )
        } catch (e: Exception) {
            StatementParseOutcome.Error("Failed to parse XLSX: ${e.message ?: "Unsupported or encrypted workbook"}")
        }
    }

    fun parsePdf(bytes: ByteArray, password: String? = null): StatementParseOutcome {
        var doc: PDDocument? = null
        return try {
            doc = if (password != null) {
                PDDocument.load(ByteArrayInputStream(bytes), password)
            } else {
                PDDocument.load(ByteArrayInputStream(bytes))
            }
            if (doc.numberOfPages == 0) {
                return StatementParseOutcome.Error("PDF has 0 pages")
            }
            val stripper = PDFTextStripper()
            val text = stripper.getText(doc).orEmpty()
            if (text.trim().length < 25) {
                return StatementParseOutcome.ScannedPdfUnsupported(
                    "This PDF appears to be a scanned image without selectable text. " +
                        "Scanned-PDF OCR is not available offline; please export a text PDF, CSV, or XLSX from your bank."
                )
            }
            val parsedRows = extractRowsFromStatementPdfText(text)
            if (parsedRows.isEmpty()) {
                return StatementParseOutcome.Error(
                    "Could not detect tabular statement rows in this PDF. Try exporting CSV or XLSX from your bank."
                )
            }
            val headers = listOf("Date", "Narration", "Debit", "Credit", "Balance")
            StatementParseOutcome.Success(
                ParsedStatementTable(
                    format = CaptureSource.PDF,
                    bankPreset = detectBankPreset(listOf(text.take(600))),
                    headers = headers,
                    rows = parsedRows,
                    suggestedMapping = ColumnMapping(
                        dateCol = 0,
                        narrationCol = 1,
                        debitCol = 2,
                        creditCol = 3,
                        balanceCol = 4
                    )
                )
            )
        } catch (e: InvalidPasswordException) {
            if (password.isNullOrEmpty()) StatementParseOutcome.PasswordRequired
            else StatementParseOutcome.InvalidPassword
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("password", ignoreCase = true)) {
                if (password.isNullOrEmpty()) StatementParseOutcome.PasswordRequired
                else StatementParseOutcome.InvalidPassword
            } else {
                StatementParseOutcome.Error("Failed to parse PDF: ${e.message ?: "Unknown error"}")
            }
        } finally {
            runCatching { doc?.close() }
        }
    }

    fun normalizeRows(table: ParsedStatementTable, mapping: ColumnMapping): List<NormalizedStatementRow> {
        val out = mutableListOf<NormalizedStatementRow>()
        table.rows.forEachIndexed { idx, row ->
            val rawDate = row.getOrNull(mapping.dateCol).orEmpty()
            val date = DateTimeUtils.parseFlexibleStatementDate(rawDate) ?: return@forEachIndexed
            val narration = row.getOrNull(mapping.narrationCol).orEmpty().trim()
            val ref = mapping.referenceCol?.let { row.getOrNull(it).orEmpty().trim() }.orEmpty()
            val balPaise = mapping.balanceCol?.let { col ->
                row.getOrNull(col)?.let { MoneyFormatter.parseToPaise(it) }
            }

            var amountPaise = 0L
            var isCredit = false

            if (mapping.debitCol != null || mapping.creditCol != null) {
                val debit = mapping.debitCol?.let { row.getOrNull(it) }?.let { MoneyFormatter.parseToPaise(it) } ?: 0L
                val credit = mapping.creditCol?.let { row.getOrNull(it) }?.let { MoneyFormatter.parseToPaise(it) } ?: 0L
                when {
                    credit > 0L -> {
                        amountPaise = credit
                        isCredit = true
                    }
                    debit > 0L -> {
                        amountPaise = debit
                        isCredit = false
                    }
                }
            } else if (mapping.signedAmountCol != null) {
                val rawAmt = row.getOrNull(mapping.signedAmountCol).orEmpty()
                val parsed = MoneyFormatter.parseToPaise(rawAmt) ?: 0L
                val typeHint = mapping.typeCol?.let { row.getOrNull(it).orEmpty().lowercase(Locale.ENGLISH) }.orEmpty()
                isCredit = when {
                    typeHint.contains("cr") || typeHint.contains("credit") || typeHint.contains("dep") -> true
                    typeHint.contains("dr") || typeHint.contains("debit") || typeHint.contains("with") -> false
                    else -> parsed > 0L
                }
                amountPaise = kotlin.math.abs(parsed)
            }

            if (amountPaise <= 0L) return@forEachIndexed

            val resolvedRef = ref.ifBlank { extractReferenceFromNarration(narration) }
            val suggestedCat = CategorySuggester.suggest(narration, isCredit)

            out += NormalizedStatementRow(
                rowIndex = idx,
                date = date,
                narration = narration.ifBlank { "Statement entry" },
                amountPaise = amountPaise,
                isCredit = isCredit,
                referenceNumber = resolvedRef,
                runningBalancePaise = balPaise,
                suggestedCategory = suggestedCat
            )
        }
        return out
    }

    private fun extractReferenceFromNarration(narration: String): String {
        val m = Regex("""\b([A-Z]{2,6}\d{6,16}|\d{12})\b""").find(narration)
        return m?.value.orEmpty()
    }

    private fun detectHeaderRowIndex(rows: List<List<String>>): Int {
        val headerKeywords = listOf("date", "narration", "description", "particular", "debit", "credit", "withdrawal", "deposit", "amount", "balance")
        rows.take(25).forEachIndexed { index, row ->
            val joined = row.joinToString(" ").lowercase(Locale.ENGLISH)
            val hits = headerKeywords.count { joined.contains(it) }
            if (hits >= 2) return index
        }
        return 0
    }

    private fun detectBankPreset(samples: List<String>): String {
        val text = samples.joinToString(" ").lowercase(Locale.ENGLISH)
        return when {
            text.contains("hdfc") -> "HDFC_BANK"
            text.contains("icici") -> "ICICI_BANK"
            text.contains("state bank") || text.contains("sbi") -> "SBI"
            text.contains("axis bank") -> "AXIS_BANK"
            text.contains("kotak") -> "KOTAK_BANK"
            else -> "GENERIC"
        }
    }

    fun inferColumnMapping(headers: List<String>): ColumnMapping {
        val lower = headers.map { it.trim().lowercase(Locale.ENGLISH) }
        val dateCol = lower.indexOfFirst { it.contains("txn date") || it.contains("transaction date") || it == "date" || it.contains("value date") }.takeIf { it >= 0 } ?: 0
        val narrationCol = lower.indexOfFirst { it.contains("narration") || it.contains("particular") || it.contains("description") || it.contains("remark") }.takeIf { it >= 0 } ?: 1
        val debitCol = lower.indexOfFirst { it.contains("debit") || it.contains("withdrawal") || it == "dr" }.takeIf { it >= 0 }
        val creditCol = lower.indexOfFirst { it.contains("credit") || it.contains("deposit") || it == "cr" }.takeIf { it >= 0 }
        val signedAmountCol = if (debitCol == null && creditCol == null) {
            lower.indexOfFirst { it.contains("amount") }.takeIf { it >= 0 }
        } else null
        val typeCol = lower.indexOfFirst { it.contains("dr/cr") || it == "type" || it.contains("cr/dr") }.takeIf { it >= 0 }
        val balanceCol = lower.indexOfFirst { it.contains("balance") }.takeIf { it >= 0 }
        val refCol = lower.indexOfFirst { it.contains("ref") || it.contains("chq") || it.contains("utr") }.takeIf { it >= 0 }

        return ColumnMapping(
            dateCol = dateCol,
            narrationCol = narrationCol,
            debitCol = debitCol,
            creditCol = creditCol,
            signedAmountCol = signedAmountCol,
            typeCol = typeCol,
            balanceCol = balanceCol,
            referenceCol = refCol
        )
    }

    private fun extractRowsFromStatementPdfText(text: String): List<List<String>> {
        val dateRegex = Regex("""^\s*(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{1,2}\s+[A-Za-z]{3}\s+\d{2,4})\s+(.+)$""")
        val moneyRegex = Regex("""([0-9][0-9,]*\.[0-9]{2})""")
        val rows = mutableListOf<List<String>>()
        for (line in text.lines()) {
            val match = dateRegex.find(line) ?: continue
            val dateStr = match.groupValues[1]
            val rest = match.groupValues[2]
            val amounts = moneyRegex.findAll(rest).map { it.value }.toList()
            if (amounts.isEmpty()) continue
            val firstAmtIdx = rest.indexOf(amounts.first())
            val narration = if (firstAmtIdx > 0) rest.substring(0, firstAmtIdx).trim() else rest
            val lowerRest = rest.lowercase(Locale.ENGLISH)

            val (debit, credit, balance) = when {
                amounts.size >= 3 -> Triple(amounts[0], amounts[1], amounts[2])
                amounts.size == 2 -> {
                    val isCr = lowerRest.contains(" cr") || lowerRest.contains("credit") || lowerRest.contains("deposit")
                    if (isCr) Triple("", amounts[0], amounts[1]) else Triple(amounts[0], "", amounts[1])
                }
                else -> {
                    val isCr = lowerRest.contains(" cr") || lowerRest.contains("credit")
                    if (isCr) Triple("", amounts[0], "") else Triple(amounts[0], "", "")
                }
            }
            rows.add(listOf(dateStr, narration, debit, credit, balance))
        }
        return rows
    }

    private fun parseSharedStringsXml(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(xmlBytes))
        val siNodes = doc.getElementsByTagName("si")
        for (i in 0 until siNodes.length) {
            val siElem = siNodes.item(i) as? Element ?: continue
            val tNodes = siElem.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                sb.append(tNodes.item(j).textContent.orEmpty())
            }
            result.add(sb.toString())
        }
        return result
    }

    private fun parseWorksheetXml(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(xmlBytes))
        val rowNodes = doc.getElementsByTagName("row")
        for (i in 0 until rowNodes.length) {
            val rowElem = rowNodes.item(i) as? Element ?: continue
            val currentRow = mutableListOf<String>()
            val cellNodes = rowElem.getElementsByTagName("c")
            for (j in 0 until cellNodes.length) {
                val cellElem = cellNodes.item(j) as? Element ?: continue
                val cellType = cellElem.getAttribute("t")
                val ref = cellElem.getAttribute("r").orEmpty()
                val colIdx = columnRefToIndex(ref, currentRow.size)
                val vText = cellElem.getElementsByTagName("v").item(0)?.textContent.orEmpty()
                val resolved = when (cellType) {
                    "s" -> vText.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                    "inlineStr" -> cellElem.getElementsByTagName("t").item(0)?.textContent.orEmpty()
                    else -> vText
                }
                setCellAt(currentRow, colIdx, resolved)
            }
            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow)
        }
        return rows
    }

    private fun setCellAt(row: MutableList<String>, colIndex: Int, value: String) {
        while (row.size <= colIndex) row.add("")
        row[colIndex] = value.trim()
    }

    private fun columnRefToIndex(ref: String, fallback: Int): Int {
        val letters = ref.takeWhile { it.isLetter() }.uppercase(Locale.ENGLISH)
        if (letters.isEmpty()) return fallback
        var idx = 0
        for (ch in letters) {
            idx = idx * 26 + (ch - 'A' + 1)
        }
        return (idx - 1).coerceAtLeast(0)
    }

    fun extractCardStatementSummary(pdfBytes: ByteArray, password: String? = null): CardStatementPdfSummary? {
        var doc: PDDocument? = null
        return try {
            doc = if (!password.isNullOrEmpty()) {
                PDDocument.load(ByteArrayInputStream(pdfBytes), password)
            } else {
                PDDocument.load(ByteArrayInputStream(pdfBytes))
            }
            if (doc.numberOfPages == 0) return null
            val text = PDFTextStripper().getText(doc).orEmpty()
            if (text.isBlank()) return null
            extractCardStatementSummaryFromText(text)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { doc?.close() }
        }
    }

    fun extractCardStatementSummaryFromText(text: String): CardStatementPdfSummary {
        val totalMatch = Regex(
            """(?:total\s+(?:amount\s+)?due|new\s+balance|amount\s+payable)[:\s]*(?:INR|Rs\.?|₹)?\s*([0-9][0-9,]*\.[0-9]{2})""",
            RegexOption.IGNORE_CASE
        ).find(text)
        val minMatch = Regex(
            """(?:minimum\s+(?:amount\s+)?due|min\.?\s*(?:amount\s+)?due)[:\s]*(?:INR|Rs\.?|₹)?\s*([0-9][0-9,]*\.[0-9]{2})""",
            RegexOption.IGNORE_CASE
        ).find(text)
        val dueDateMatch = Regex(
            """(?:payment\s+due\s+date|due\s+date)[:\s]*(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{1,2}\s+[A-Za-z]{3,9}\s+\d{2,4})""",
            RegexOption.IGNORE_CASE
        ).find(text)
        val stmtDateMatch = Regex(
            """(?:statement\s+date|billing\s+date)[:\s]*(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{1,2}\s+[A-Za-z]{3,9}\s+\d{2,4})""",
            RegexOption.IGNORE_CASE
        ).find(text)
        val last4Match = Regex(
            """(?:card\s*(?:no\.?|number)?[:\s]*(?:[xX*\d]{4}[\s-]*){1,3}|[xX*]{4,}[\s-]*|ending\s+(?:with\s+|in\s+)?)(\d{4})""",
            RegexOption.IGNORE_CASE
        ).find(text)

        return CardStatementPdfSummary(
            totalDuePaise = totalMatch?.groupValues?.getOrNull(1)?.let { MoneyFormatter.parseToPaise(it) },
            minimumDuePaise = minMatch?.groupValues?.getOrNull(1)?.let { MoneyFormatter.parseToPaise(it) },
            statementDate = stmtDateMatch?.groupValues?.getOrNull(1)?.let { DateTimeUtils.parseFlexibleStatementDate(it) },
            dueDate = dueDateMatch?.groupValues?.getOrNull(1)?.let { DateTimeUtils.parseFlexibleStatementDate(it) },
            cardLast4 = last4Match?.groupValues?.getOrNull(1).orEmpty()
        )
    }
}
