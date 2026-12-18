package com.hisab360.app.feature.gmail

import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.security.GmailCardRule
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.AppResult
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.data.repository.CreditCardRepository
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.feature.importstatement.StatementImportRepository
import com.hisab360.app.feature.importstatement.StatementParseOutcome
import com.hisab360.app.feature.importstatement.StatementParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.time.YearMonth
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.SocketFactory
import javax.net.ssl.SSLSocketFactory

data class GmailSyncSummary(
    val emailsChecked: Int = 0,
    val statementsImported: Int = 0,
    val transactionsAdded: Int = 0,
    val skippedAlreadyImported: Int = 0,
    val passwordLockedSkipped: Int = 0,
    val errorMessage: String? = null
)

@Singleton
class GmailStatementImporter @Inject constructor(
    private val db: HisabDatabase,
    private val prefs: SecurityPreferences,
    private val imapClient: GmailImapClient,
    private val ledgerRepository: LedgerRepository,
    private val cardRepository: CreditCardRepository,
    private val statementImportRepository: StatementImportRepository
) {
    private val mutex = Mutex()

    suspend fun syncMonthlyStatementsNow(
        daysBack: Long = 45L,
        host: String = GmailImapClient.DEFAULT_HOST,
        port: Int = GmailImapClient.DEFAULT_PORT,
        socketFactory: SocketFactory = SSLSocketFactory.getDefault()
    ): GmailSyncSummary = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!prefs.hasGmailCredentials()) {
                return@withContext GmailSyncSummary(
                    errorMessage = "Configure Gmail email and App Password first."
                )
            }
            ledgerRepository.ensureBootstrapped()
            val userId = ledgerRepository.activeUserId()
            val cards = db.creditCardDao().getCardsOnce(userId)
            if (cards.isEmpty()) {
                return@withContext GmailSyncSummary(
                    errorMessage = "Add at least one Credit Card under Accounts before syncing statements."
                )
            }

            val sinceDate = DateTimeUtils.todayIst().minusDays(daysBack)
            val fetchRes = imapClient.fetchStatementMessages(
                email = prefs.getGmailEmail(),
                appPassword = prefs.getGmailAppPassword(),
                sinceDate = sinceDate,
                host = host,
                port = port,
                socketFactory = socketFactory
            )

            val messages = when (fetchRes) {
                is AppResult.Success -> fetchRes.data
                is AppResult.Error -> return@withContext GmailSyncSummary(errorMessage = fetchRes.message)
            }

            val processedIds = prefs.getProcessedGmailMessageIds()
            val rulesByCard = prefs.gmailCardRules.value.associateBy { it.cardId }

            var statementsImported = 0
            var txnsAdded = 0
            var skippedAlready = 0
            var lockedSkipped = 0

            for (msg in messages) {
                if (msg.messageId in processedIds) {
                    skippedAlready++
                    continue
                }
                if (msg.attachments.isEmpty()) continue

                val matchingCard = resolveMatchingCard(msg, cards, rulesByCard) ?: continue
                val rule = rulesByCard[matchingCard.id]
                val password = rule?.let { prefs.decryptCardPdfPassword(it) }

                var messageHadSuccess = false
                for (attachment in msg.attachments) {
                    val lower = attachment.fileName.lowercase(Locale.ENGLISH)
                    val outcome = when {
                        lower.endsWith(".xlsx") -> StatementParser.parseXlsx(attachment.bytes)
                        lower.endsWith(".pdf") -> StatementParser.parsePdf(attachment.bytes, password)
                        lower.endsWith(".csv") -> StatementParser.parseCsv(ByteArrayInputStream(attachment.bytes))
                        else -> continue
                    }

                    if (outcome == StatementParseOutcome.PasswordRequired ||
                        outcome == StatementParseOutcome.InvalidPassword
                    ) {
                        lockedSkipped++
                        continue
                    }

                    // Extract credit card summary (due amount & due date) from PDF if available
                    if (lower.endsWith(".pdf")) {
                        val summary = StatementParser.extractCardStatementSummary(attachment.bytes, password)
                        if (summary != null && summary.totalDuePaise != null && summary.totalDuePaise > 0L) {
                            val stmtDate = summary.statementDate ?: DateTimeUtils.todayIst()
                            val dueDate = summary.dueDate ?: stmtDate.plusDays(18)
                            cardRepository.createOrReconcileStatement(
                                creditCardId = matchingCard.id,
                                totalDuePaise = summary.totalDuePaise,
                                minimumDuePaise = summary.minimumDuePaise ?: 0L,
                                statementDate = stmtDate,
                                dueDate = dueDate
                            )
                            messageHadSuccess = true
                        }
                    }

                    if (outcome is StatementParseOutcome.Success) {
                        val staged = statementImportRepository.stageRowsForReview(
                            table = outcome.table,
                            mapping = outcome.table.suggestedMapping,
                            targetAccountId = null,
                            targetCreditCardId = matchingCard.id
                        )
                        if (staged.isNotEmpty()) {
                            val commitRes = statementImportRepository.commitImport(
                                fileName = "Gmail: ${attachment.fileName}",
                                format = outcome.table.format,
                                bankPreset = outcome.table.bankPreset,
                                targetAccountId = null,
                                targetCreditCardId = matchingCard.id,
                                stagedRows = staged
                            )
                            txnsAdded += commitRes.importedCount
                            messageHadSuccess = true
                        }
                    }
                }

                if (messageHadSuccess) {
                    statementsImported++
                    prefs.markGmailMessageProcessed(msg.messageId)
                    prefs.markGmailCardImportedMonth(
                        matchingCard.id,
                        DateTimeUtils.currentYearMonthIst().toString()
                    )
                }
            }

            prefs.setLastGmailSyncTimestamp(DateTimeUtils.nowEpochMillis())
            GmailSyncSummary(
                emailsChecked = messages.size,
                statementsImported = statementsImported,
                transactionsAdded = txnsAdded,
                skippedAlreadyImported = skippedAlready,
                passwordLockedSkipped = lockedSkipped
            )
        }
    }

    private fun resolveMatchingCard(
        msg: ParsedGmailMessage,
        cards: List<CreditCardEntity>,
        rulesByCard: Map<String, GmailCardRule>
    ): CreditCardEntity? {
        val haystack = "${msg.from} ${msg.subject} ${msg.bodyText} ${msg.attachments.joinToString { it.fileName }}"
            .lowercase(Locale.ENGLISH)

        // 1. Explicit enabled rule match (sender keyword or last4)
        for (card in cards) {
            val rule = rulesByCard[card.id]
            if (rule != null && !rule.enabled) continue
            val kw = rule?.senderKeyword?.trim()?.lowercase(Locale.ENGLISH).orEmpty()
            val last4 = card.maskedNumber.takeLast(4).filter { it.isDigit() }
            if (kw.isNotBlank() && haystack.contains(kw)) return card
            if (last4.length == 4 && haystack.contains(last4)) return card
        }

        // 2. Fallback bank/nickname match when email explicitly mentions "credit card" or "statement"
        val isStatementEmail = haystack.contains("statement") || haystack.contains("credit card")
        if (!isStatementEmail) return null

        val matchingBankCards = cards.filter { card ->
            val rule = rulesByCard[card.id]
            if (rule != null && !rule.enabled) return@filter false
            val bankToken = card.bankName.lowercase(Locale.ENGLISH).split(" ").firstOrNull().orEmpty()
            val nickToken = card.nickname.lowercase(Locale.ENGLISH).split(" ").firstOrNull().orEmpty()
            (bankToken.length >= 3 && haystack.contains(bankToken)) ||
                (nickToken.length >= 3 && haystack.contains(nickToken))
        }
        return if (matchingBankCards.size == 1) matchingBankCards.first()
        else if (cards.size == 1 && (rulesByCard[cards.first().id]?.enabled != false)) cards.first()
        else null
    }
}
