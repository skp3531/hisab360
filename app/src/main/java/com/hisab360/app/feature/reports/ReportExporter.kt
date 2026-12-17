package com.hisab360.app.feature.reports

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReportExporter @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private fun exportsDir(): File {
        return File(context.cacheDir, "exports").apply { mkdirs() }
    }

    fun exportCsv(snapshot: FinancialReportSnapshot): File {
        val file = File(exportsDir(), "hisab360_report_${snapshot.selectedMonth}.csv")
        file.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.appendLine("Date,Type,Category,Merchant,Description,Method,Reference,Amount (INR),Status")
            snapshot.filteredTransactions.forEach { txn ->
                val line = listOf(
                    DateTimeUtils.formatDate(txn.effectiveAt),
                    txn.type.name,
                    txn.categoryName,
                    txn.merchant,
                    txn.description,
                    txn.paymentMethod.name,
                    txn.referenceNumber,
                    MoneyFormatter.paiseToPlainDecimal(txn.amountPaise),
                    txn.verificationStatus.name
                ).joinToString(",") { escapeCsv(it) }
                writer.appendLine(line)
            }
        }
        return file
    }

    fun exportXlsx(snapshot: FinancialReportSnapshot): File {
        val file = File(exportsDir(), "hisab360_report_${snapshot.selectedMonth}.xlsx")
        val rows = mutableListOf<List<String>>()
        rows += listOf("Hisab 360 Financial Report", snapshot.selectedMonth.toString())
        rows += listOf("Monthly Income (INR)", MoneyFormatter.paiseToPlainDecimal(snapshot.incomePaise))
        rows += listOf("Monthly Expense (INR)", MoneyFormatter.paiseToPlainDecimal(snapshot.expensePaise))
        rows += listOf("Monthly Surplus (INR)", MoneyFormatter.paiseToPlainDecimal(snapshot.netSavingsPaise))
        rows += listOf("Loan Outstanding (INR)", MoneyFormatter.paiseToPlainDecimal(snapshot.totalLoanOutstandingPaise))
        rows += listOf("Card Outstanding (INR)", MoneyFormatter.paiseToPlainDecimal(snapshot.totalCardOutstandingPaise))
        rows += listOf("")
        rows += listOf("Date", "Type", "Category", "Merchant", "Description", "Method", "Reference", "Amount (INR)", "Status")
        snapshot.filteredTransactions.forEach { txn ->
            rows += listOf(
                DateTimeUtils.formatDate(txn.effectiveAt),
                txn.type.name,
                txn.categoryName,
                txn.merchant,
                txn.description,
                txn.paymentMethod.name,
                txn.referenceNumber,
                MoneyFormatter.paiseToPlainDecimal(txn.amountPaise),
                txn.verificationStatus.name
            )
        }
        writeMinimalXlsx(file, rows)
        return file
    }

    fun exportPdf(snapshot: FinancialReportSnapshot): File {
        val file = File(exportsDir(), "hisab360_report_${snapshot.selectedMonth}.pdf")
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842

        val titlePaint = Paint().apply {
            color = Color.rgb(14, 39, 68)
            textSize = 18f
            isFakeBoldText = true
        }
        val headerPaint = Paint().apply {
            color = Color.rgb(16, 185, 129)
            textSize = 12f
            isFakeBoldText = true
        }
        val bodyPaint = Paint().apply {
            color = Color.rgb(15, 23, 42)
            textSize = 10f
        }
        val mutedPaint = Paint().apply {
            color = Color.rgb(82, 96, 117)
            textSize = 9f
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas
        var y = 48f

        canvas.drawText("HISAB 360 — Monthly Financial Report", 36f, y, titlePaint)
        y += 20f
        canvas.drawText("Period: ${DateTimeUtils.formatMonthYear(snapshot.selectedMonth)}", 36f, y, headerPaint)
        y += 22f

        val summaryLines = listOf(
            "Income: ${MoneyFormatter.formatInr(snapshot.incomePaise)}    Expenses: ${MoneyFormatter.formatInr(snapshot.expensePaise)}    Monthly Surplus: ${MoneyFormatter.formatInr(snapshot.netSavingsPaise)}",
            "Monthly EMI: ${MoneyFormatter.formatInr(snapshot.monthlyEmiCommitmentPaise)}    Loan Outstanding: ${MoneyFormatter.formatInr(snapshot.totalLoanOutstandingPaise)}",
            "Credit Card Outstanding: ${MoneyFormatter.formatInr(snapshot.totalCardOutstandingPaise)} (${snapshot.cardUtilizationPercent}% utilization)"
        )
        summaryLines.forEach { line ->
            canvas.drawText(line, 36f, y, bodyPaint)
            y += 16f
        }
        y += 12f
        canvas.drawText("Transactions (${snapshot.filteredTransactions.size})", 36f, y, titlePaint.apply { textSize = 13f })
        y += 18f
        canvas.drawText("Date        Type         Category          Merchant                   Amount", 36f, y, mutedPaint)
        y += 12f

        snapshot.filteredTransactions.forEach { txn: TransactionEntity ->
            if (y > pageHeight - 48f) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 48f
            }
            val dateStr = DateTimeUtils.formatDate(txn.effectiveAt).padEnd(11)
            val typeStr = txn.type.name.take(11).padEnd(12)
            val catStr = txn.categoryName.take(16).padEnd(17)
            val merchStr = txn.merchant.ifBlank { txn.description }.take(24).padEnd(25)
            val amtStr = MoneyFormatter.formatInr(txn.amountPaise)
            canvas.drawText("$dateStr $typeStr $catStr $merchStr $amtStr", 36f, y, bodyPaint)
            y += 15f
        }

        doc.finishPage(page)
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n')
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    private fun writeMinimalXlsx(file: File, rows: List<List<String>>) {
        val sheetXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            rows.forEachIndexed { rIdx, cols ->
                val rowNum = rIdx + 1
                append("""<row r="$rowNum">""")
                cols.forEachIndexed { cIdx, value ->
                    val colRef = indexToColLetters(cIdx) + rowNum
                    val escaped = escapeXml(value)
                    append("""<c r="$colRef" t="inlineStr"><is><t>$escaped</t></is></c>""")
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets><sheet name="Hisab360 Report" sheetId="1" r:id="rId1"/></sheets>
</workbook>"""

        val workbookRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>"""

        ZipOutputStream(FileOutputStream(file)).use { zos ->
            fun addEntry(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            addEntry("[Content_Types].xml", contentTypes)
            addEntry("_rels/.rels", rootRels)
            addEntry("xl/workbook.xml", workbookXml)
            addEntry("xl/_rels/workbook.xml.rels", workbookRels)
            addEntry("xl/worksheets/sheet1.xml", sheetXml)
        }
    }

    private fun indexToColLetters(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A' + (n % 26)))
            n = n / 26 - 1
        }
        return sb.reverse().toString()
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
