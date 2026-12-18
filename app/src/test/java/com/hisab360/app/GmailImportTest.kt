package com.hisab360.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.security.KeystoreCryptoManager
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.data.repository.CreditCardRepository
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.domain.accounting.DoubleEntryAccountingEngine
import com.hisab360.app.domain.accounting.DuplicateDetector
import com.hisab360.app.feature.gmail.GmailImapClient
import com.hisab360.app.feature.gmail.GmailStatementImporter
import com.hisab360.app.feature.importstatement.StatementImportRepository
import com.hisab360.app.feature.importstatement.StatementParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.time.LocalDate
import java.util.Base64
import javax.net.SocketFactory
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class GmailImportTest {

    private lateinit var context: Context
    private lateinit var db: HisabDatabase
    private lateinit var prefs: SecurityPreferences
    private lateinit var engine: DoubleEntryAccountingEngine
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var cardRepo: CreditCardRepository
    private lateinit var importRepo: StatementImportRepository
    private lateinit var importer: GmailStatementImporter

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HisabDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = SecurityPreferences(context, KeystoreCryptoManager())
        engine = DoubleEntryAccountingEngine(db)
        ledgerRepo = LedgerRepository(db, engine, prefs)
        cardRepo = CreditCardRepository(db, ledgerRepo, engine)
        val duplicateDetector = DuplicateDetector(db.transactionDao())
        importRepo = StatementImportRepository(db, ledgerRepo, duplicateDetector)
        importer = GmailStatementImporter(db, prefs, GmailImapClient(), ledgerRepo, cardRepo, importRepo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun extractsCardStatementSummaryFieldsFromPdfText() {
        val sampleText = """
            HDFC Bank Credit Card Statement
            Card No: XXXX XXXX XXXX 7742
            Statement Date: 15/12/2026
            Payment Due Date: 05/01/2027
            Total Amount Due: Rs. 12,450.50
            Minimum Amount Due: Rs. 625.00
        """.trimIndent()

        val summary = StatementParser.extractCardStatementSummaryFromText(sampleText)
        assertEquals(1_245_050L, summary.totalDuePaise)
        assertEquals(62_500L, summary.minimumDuePaise)
        assertEquals(LocalDate.of(2026, 12, 15), summary.statementDate)
        assertEquals(LocalDate.of(2027, 1, 5), summary.dueDate)
        assertEquals("7742", summary.cardLast4)
    }

    @Test
    fun parsesMimeEmailAndImportsMonthlyStatementViaMockImapServer() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val card = cardRepo.addCard("HDFC Bank", "HDFC Millennia", "7742", 15_000_000L, 15, 5)
        prefs.saveGmailCredentials("user@gmail.com", "abcd efgh ijkl mnop")
        prefs.upsertGmailCardRule(card.id, "hdfcbank", null, enabled = true)

        val csvPayload = """
            Date,Narration,Debit,Credit,Balance
            12/12/2026,Swiggy Food Order,450.00,,450.00
            14/12/2026,Amazon India,1999.00,,2449.00
        """.trimIndent()
        val b64 = Base64.getEncoder().encodeToString(csvPayload.toByteArray(Charsets.UTF_8))
        val rawMime = (
            "From: HDFC Bank Cards <statements@hdfcbank.net>\r\n" +
                "Subject: Your HDFC Bank Credit Card Statement ending 7742\r\n" +
                "Message-ID: <stmt-dec-2026@hdfcbank.net>\r\n" +
                "Content-Type: multipart/mixed; boundary=\"BOUND42\"\r\n" +
                "\r\n" +
                "--BOUND42\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n" +
                "\r\n" +
                "Dear Customer, attached is your monthly credit card statement.\r\n" +
                "--BOUND42\r\n" +
                "Content-Type: text/csv; name=\"hdfc_stmt_dec.csv\"\r\n" +
                "Content-Disposition: attachment; filename=\"hdfc_stmt_dec.csv\"\r\n" +
                "Content-Transfer-Encoding: base64\r\n" +
                "\r\n" +
                "$b64\r\n" +
                "--BOUND42--\r\n"
            ).toByteArray(Charsets.ISO_8859_1)

        val parsed = GmailImapClient.parseMimeEmail("101", rawMime)
        assertEquals(1, parsed.attachments.size)
        assertEquals("hdfc_stmt_dec.csv", parsed.attachments.first().fileName)

        val server = ServerSocket(0)
        val serverThread = thread(start = true) {
            repeat(2) {
                val client = server.accept()
                client.use { sock ->
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                    val out = sock.getOutputStream()
                    fun sendLine(s: String) {
                        out.write((s + "\r\n").toByteArray(Charsets.ISO_8859_1))
                        out.flush()
                    }
                    sendLine("* OK Mock Gmail IMAP ready")
                    while (true) {
                        val line = reader.readLine() ?: break
                        val tag = line.substringBefore(' ')
                        val upper = line.uppercase()
                        when {
                            upper.contains(" LOGIN ") -> sendLine("$tag OK LOGIN completed")
                            upper.contains(" SELECT ") -> sendLine("$tag OK [READ-ONLY] SELECT completed")
                            upper.contains(" SEARCH ") -> {
                                sendLine("* SEARCH 101")
                                sendLine("$tag OK SEARCH completed")
                            }
                            upper.contains(" FETCH ") -> {
                                out.write("* 1 FETCH (UID 101 BODY[] {${rawMime.size}}\r\n".toByteArray(Charsets.ISO_8859_1))
                                out.write(rawMime)
                                out.write(")\r\n".toByteArray(Charsets.ISO_8859_1))
                                sendLine("$tag OK FETCH completed")
                            }
                            upper.contains(" LOGOUT") -> {
                                sendLine("* BYE Mock IMAP logging out")
                                sendLine("$tag OK LOGOUT completed")
                                return@use
                            }
                            else -> sendLine("$tag OK")
                        }
                    }
                }
            }
        }

        try {
            val firstRun = importer.syncMonthlyStatementsNow(
                host = "127.0.0.1",
                port = server.localPort,
                socketFactory = SocketFactory.getDefault()
            )
            assertEquals(null, firstRun.errorMessage)
            assertEquals(1, firstRun.emailsChecked)
            assertEquals(1, firstRun.statementsImported)
            assertEquals(2, firstRun.transactionsAdded)

            val txns = ledgerRepo.observeTransactions().first()
            assertEquals(2, txns.size)
            assertEquals(244_900L, db.creditCardDao().getCardById(card.id)!!.outstandingPaise)

            // Re-running must skip the already-imported Gmail message
            val secondRun = importer.syncMonthlyStatementsNow(
                host = "127.0.0.1",
                port = server.localPort,
                socketFactory = SocketFactory.getDefault()
            )
            assertEquals(0, secondRun.statementsImported)
            assertEquals(1, secondRun.skippedAlreadyImported)

            val (debits, credits) = ledgerRepo.getTrialBalance()
            assertEquals(debits, credits)
        } finally {
            server.close()
            serverThread.join(2000)
        }
    }
}
