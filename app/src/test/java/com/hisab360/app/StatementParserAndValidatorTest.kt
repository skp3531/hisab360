package com.hisab360.app

import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.domain.validation.TransactionValidator
import com.hisab360.app.domain.validation.ValidationResult
import com.hisab360.app.feature.importstatement.StatementParseOutcome
import com.hisab360.app.feature.importstatement.StatementParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StatementParserAndValidatorTest {

    @Test
    fun parsesBankCsvWithPreambleAndQuotedCommas() {
        val csv = """
            HDFC Bank Statement
            Account: XX4821

            Date,Narration,Ref No,Debit,Credit,Balance
            15/12/2026,"UPI-SWIGGY, BANGALORE",UTR99887766,645.50,,124354.50
            16/12/2026,NEFT SALARY CREDIT,UTR11223344,,95000.00,219354.50
        """.trimIndent()

        val outcome = StatementParser.parseCsv(csv.byteInputStream())
        assertTrue(outcome is StatementParseOutcome.Success)
        val table = (outcome as StatementParseOutcome.Success).table
        assertEquals("HDFC_BANK", table.bankPreset)

        val rows = StatementParser.normalizeRows(table, table.suggestedMapping)
        assertEquals(2, rows.size)
        assertEquals(64_550L, rows[0].amountPaise)
        assertEquals(false, rows[0].isCredit)
        assertEquals("Food", rows[0].suggestedCategory)
        assertEquals(9_500_000L, rows[1].amountPaise)
        assertEquals(true, rows[1].isCredit)
    }

    @Test
    fun parsesXlsxWorkbookFromZipStream() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun put(name: String, xml: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            put(
                "xl/sharedStrings.xml",
                """<sst><si><t>Date</t></si><si><t>Description</t></si><si><t>Debit</t></si><si><t>17/12/2026</t></si><si><t>DMART GROCERY</t></si></sst>"""
            )
            put(
                "xl/worksheets/sheet1.xml",
                """<worksheet><sheetData>
                    <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>2</v></c></row>
                    <row r="2"><c r="A2" t="s"><v>3</v></c><c r="B2" t="s"><v>4</v></c><c r="C2"><v>1250.00</v></c></row>
                </sheetData></worksheet>"""
            )
        }
        val outcome = StatementParser.parseXlsx(baos.toByteArray())
        assertTrue(outcome is StatementParseOutcome.Success)
        val table = (outcome as StatementParseOutcome.Success).table
        val rows = StatementParser.normalizeRows(table, table.suggestedMapping)
        assertEquals(1, rows.size)
        assertEquals(125_000L, rows[0].amountPaise)
        assertEquals("Groceries", rows[0].suggestedCategory)
    }

    @Test
    fun rejectsInvalidTransactionInputs() {
        val (_, amtErr) = TransactionValidator.validateAmountInput("-50")
        assertTrue(amtErr != null)

        val sameAccountTransfer = TransactionValidator.validateTransaction(
            type = TransactionType.TRANSFER,
            amountPaise = 10_000L,
            sourceAccountId = "acc1",
            destinationAccountId = "acc1",
            creditCardId = null,
            loanId = null,
            categoryName = "Self Transfer"
        )
        assertTrue(sameAccountTransfer is ValidationResult.Invalid)
    }
}
