package com.hisab360.app.feature.sms

import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.AccountType
import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.domain.accounting.DuplicateConfidence
import com.hisab360.app.domain.accounting.DuplicateDetector

sealed class SmsRecordOutcome {
    data object SkippedUnmatched : SmsRecordOutcome()
    data object SkippedDuplicate : SmsRecordOutcome()
    data class Recorded(val status: VerificationStatus) : SmsRecordOutcome()
}

/**
 * Shared SMS resolution and recording pipeline used by both [SmsInboxScanner] and
 * [SmsTransactionReceiver], ensuring double-entry foreign/account constraints are always satisfied.
 */
object SmsTransactionRecorder {

    suspend fun recordParsedSms(
        parsed: ParsedSmsTransaction,
        timestampMillis: Long,
        userId: String,
        accounts: List<AccountEntity>,
        cards: List<CreditCardEntity>,
        loans: List<LoanEntity>,
        prefs: SecurityPreferences,
        ledgerRepository: LedgerRepository,
        duplicateDetector: DuplicateDetector
    ): SmsRecordOutcome {
        val activeAccounts = accounts.filter { it.status == AccountStatus.ACTIVE }.ifEmpty { accounts }
        if (activeAccounts.isEmpty() && cards.isEmpty()) return SmsRecordOutcome.SkippedUnmatched

        val matchedCard = resolveCard(parsed, cards)
        val matchedAccount = resolveAccount(parsed, activeAccounts)
        val cashAccount = activeAccounts.firstOrNull {
            it.type == AccountType.CASH || it.type == AccountType.WALLET
        }
        val matchedLoan = if (parsed.direction == SmsDirection.EMI_DEBIT) {
            loans.firstOrNull {
                parsed.bankHint != "Bank" && it.lenderName.contains(parsed.bankHint.split(" ").first(), ignoreCase = true)
            } ?: loans.singleOrNull()
        } else null

        val effectiveType: TransactionType
        var sourceAccountId: String? = null
        var destinationAccountId: String? = null
        var creditCardId: String? = null
        var loanId: String? = null
        var effectiveCategory = parsed.suggestedCategory

        when {
            parsed.transactionType == TransactionType.CREDIT_CARD_PURCHASE && matchedCard != null -> {
                effectiveType = TransactionType.CREDIT_CARD_PURCHASE
                creditCardId = matchedCard.id
            }
            parsed.transactionType == TransactionType.INCOME -> {
                val dest = matchedAccount ?: return SmsRecordOutcome.SkippedUnmatched
                effectiveType = TransactionType.INCOME
                destinationAccountId = dest.id
            }
            parsed.transactionType == TransactionType.REFUND -> {
                if (matchedCard != null) {
                    effectiveType = TransactionType.REFUND
                    creditCardId = matchedCard.id
                } else {
                    val dest = matchedAccount ?: return SmsRecordOutcome.SkippedUnmatched
                    effectiveType = TransactionType.REFUND
                    destinationAccountId = dest.id
                }
            }
            parsed.direction == SmsDirection.ATM_WITHDRAWAL -> {
                val src = matchedAccount ?: return SmsRecordOutcome.SkippedUnmatched
                if (cashAccount != null && cashAccount.id != src.id) {
                    effectiveType = TransactionType.TRANSFER
                    sourceAccountId = src.id
                    destinationAccountId = cashAccount.id
                    effectiveCategory = "ATM Withdrawal"
                } else {
                    effectiveType = TransactionType.EXPENSE
                    sourceAccountId = src.id
                    effectiveCategory = "Cash Withdrawal"
                }
            }
            parsed.direction == SmsDirection.EMI_DEBIT && matchedLoan != null && matchedAccount != null -> {
                effectiveType = TransactionType.LOAN_PAYMENT
                sourceAccountId = matchedAccount.id
                loanId = matchedLoan.id
            }
            else -> {
                // Covers standard expenses, debit-card spends, unmatched EMI debits, or card SMS without a linked card
                val src = matchedAccount ?: return SmsRecordOutcome.SkippedUnmatched
                effectiveType = TransactionType.EXPENSE
                sourceAccountId = src.id
            }
        }

        val fingerprint = DuplicateDetector.computeFingerprint(
            "SMS",
            parsed.amountPaise.toString(),
            parsed.maskedLast4,
            parsed.referenceNumber.ifBlank { (timestampMillis / 60_000L).toString() }
        )

        val isCredit = effectiveType == TransactionType.INCOME || effectiveType == TransactionType.REFUND
        val assessment = duplicateDetector.assessCandidate(
            userId = userId,
            sourceFingerprint = fingerprint,
            amountPaise = parsed.amountPaise,
            effectiveAtMillis = timestampMillis,
            isCredit = isCredit,
            referenceNumber = parsed.referenceNumber,
            merchant = parsed.merchant,
            accountId = sourceAccountId ?: destinationAccountId,
            creditCardId = creditCardId
        )

        if (assessment.confidence == DuplicateConfidence.EXACT_SOURCE_FINGERPRINT ||
            assessment.confidence == DuplicateConfidence.EXACT_REFERENCE_MATCH
        ) {
            return SmsRecordOutcome.SkippedDuplicate
        }

        val fellBackUnmatchedCard =
            parsed.transactionType == TransactionType.CREDIT_CARD_PURCHASE && matchedCard == null
        val targetStatus = if (
            prefs.smsAutoAddVerified.value &&
            !parsed.isAmbiguous &&
            !fellBackUnmatchedCard &&
            assessment.confidence == DuplicateConfidence.NONE
        ) {
            VerificationStatus.VERIFIED
        } else {
            VerificationStatus.PENDING_REVIEW
        }

        ledgerRepository.recordTransaction(
            type = effectiveType,
            amountPaise = parsed.amountPaise,
            sourceAccountId = sourceAccountId,
            destinationAccountId = destinationAccountId,
            creditCardId = creditCardId,
            loanId = loanId,
            categoryName = effectiveCategory,
            merchant = parsed.merchant,
            description = "Auto-detected from ${parsed.bankHint} SMS",
            effectiveAtMillis = timestampMillis,
            paymentMethod = parsed.paymentMethod,
            referenceNumber = parsed.referenceNumber,
            captureSource = CaptureSource.SMS,
            verificationStatus = targetStatus,
            sourceFingerprint = fingerprint,
            rawSnippetRedacted = parsed.redactedSnippet
        )
        return SmsRecordOutcome.Recorded(targetStatus)
    }

    private fun resolveCard(parsed: ParsedSmsTransaction, cards: List<CreditCardEntity>): CreditCardEntity? {
        if (parsed.transactionType != TransactionType.CREDIT_CARD_PURCHASE &&
            parsed.transactionType != TransactionType.REFUND
        ) {
            return null
        }
        if (parsed.maskedLast4.isNotBlank()) {
            cards.firstOrNull { it.maskedNumber.endsWith(parsed.maskedLast4) }?.let { return it }
        }
        if (parsed.transactionType == TransactionType.CREDIT_CARD_PURCHASE && parsed.bankHint != "Bank") {
            val bankToken = parsed.bankHint.split(" ").firstOrNull().orEmpty()
            if (bankToken.length >= 3) {
                val byBank = cards.filter {
                    it.bankName.contains(bankToken, ignoreCase = true) ||
                        it.nickname.contains(bankToken, ignoreCase = true)
                }
                if (byBank.size == 1 && parsed.maskedLast4.isBlank()) return byBank.first()
            }
        }
        return if (parsed.transactionType == TransactionType.CREDIT_CARD_PURCHASE && parsed.maskedLast4.isBlank()) {
            cards.singleOrNull()
        } else {
            null
        }
    }

    private fun resolveAccount(parsed: ParsedSmsTransaction, accounts: List<AccountEntity>): AccountEntity? {
        if (parsed.maskedLast4.isNotBlank()) {
            accounts.firstOrNull { it.maskedNumber.endsWith(parsed.maskedLast4) }?.let { return it }
        }
        if (parsed.bankHint != "Bank") {
            val bankToken = parsed.bankHint.split(" ").firstOrNull().orEmpty()
            if (bankToken.length >= 3) {
                accounts.firstOrNull {
                    it.bankName.contains(bankToken, ignoreCase = true) ||
                        it.name.contains(bankToken, ignoreCase = true)
                }?.let { return it }
            }
        }
        return accounts.firstOrNull { it.type != AccountType.CASH && it.type != AccountType.WALLET }
            ?: accounts.firstOrNull()
    }
}
