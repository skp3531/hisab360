package com.hisab360.app.feature.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.domain.accounting.DuplicateConfidence
import com.hisab360.app.domain.accounting.DuplicateDetector
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SmsTransactionReceiver : BroadcastReceiver() {

    @Inject lateinit var prefs: SecurityPreferences
    @Inject lateinit var db: HisabDatabase
    @Inject lateinit var ledgerRepository: LedgerRepository
    @Inject lateinit var duplicateDetector: DuplicateDetector

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!prefs.smsConsentGranted.value) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                ledgerRepository.ensureBootstrapped()
                val userId = ledgerRepository.activeUserId()
                val accounts = db.accountDao().getAllOnce(userId)
                val cards = db.creditCardDao().getCardsOnce(userId)

                val enabledSenders = prefs.getEnabledSmsSenders()
                for (sms in messages) {
                    val sender = sms.originatingAddress.orEmpty()
                    val body = sms.messageBody.orEmpty()
                    val parsed = BankSmsParser.parseIfAllowed(sender, body, enabledSenders) ?: continue
                    val ts = sms.timestampMillis.takeIf { it > 0L } ?: DateTimeUtils.nowEpochMillis()

                    val matchedCard = if (parsed.maskedLast4.isNotBlank() &&
                        parsed.transactionType == TransactionType.CREDIT_CARD_PURCHASE
                    ) {
                        cards.firstOrNull { it.maskedNumber.endsWith(parsed.maskedLast4) }
                    } else null

                    val matchedAccount = if (matchedCard == null && parsed.maskedLast4.isNotBlank()) {
                        accounts.firstOrNull { it.maskedNumber.endsWith(parsed.maskedLast4) }
                    } else if (matchedCard == null) {
                        accounts.firstOrNull()
                    } else null

                    if (matchedCard == null && matchedAccount == null) continue

                    val fingerprint = DuplicateDetector.computeFingerprint(
                        "SMS",
                        parsed.amountPaise.toString(),
                        parsed.maskedLast4,
                        parsed.referenceNumber.ifBlank { (ts / 60_000L).toString() }
                    )

                    val assessment = duplicateDetector.assessCandidate(
                        userId = userId,
                        sourceFingerprint = fingerprint,
                        amountPaise = parsed.amountPaise,
                        effectiveAtMillis = ts,
                        isCredit = parsed.transactionType == TransactionType.INCOME ||
                            parsed.transactionType == TransactionType.REFUND,
                        referenceNumber = parsed.referenceNumber,
                        merchant = parsed.merchant,
                        accountId = matchedAccount?.id,
                        creditCardId = matchedCard?.id
                    )

                    if (assessment.confidence == DuplicateConfidence.EXACT_SOURCE_FINGERPRINT ||
                        assessment.confidence == DuplicateConfidence.EXACT_REFERENCE_MATCH
                    ) {
                        continue
                    }

                    val status = if (
                        prefs.smsAutoAddVerified.value &&
                        !parsed.isAmbiguous &&
                        assessment.confidence == DuplicateConfidence.NONE
                    ) {
                        VerificationStatus.VERIFIED
                    } else {
                        VerificationStatus.PENDING_REVIEW
                    }

                    ledgerRepository.recordTransaction(
                        type = if (matchedCard != null) TransactionType.CREDIT_CARD_PURCHASE else parsed.transactionType,
                        amountPaise = parsed.amountPaise,
                        sourceAccountId = if (parsed.transactionType != TransactionType.INCOME && matchedCard == null) matchedAccount?.id else null,
                        destinationAccountId = if (parsed.transactionType == TransactionType.INCOME || parsed.transactionType == TransactionType.REFUND) matchedAccount?.id else null,
                        creditCardId = matchedCard?.id,
                        categoryName = parsed.suggestedCategory,
                        merchant = parsed.merchant,
                        description = "Detected from ${parsed.bankHint} SMS",
                        effectiveAtMillis = ts,
                        paymentMethod = parsed.paymentMethod,
                        referenceNumber = parsed.referenceNumber,
                        captureSource = CaptureSource.SMS,
                        verificationStatus = status,
                        sourceFingerprint = fingerprint,
                        rawSnippetRedacted = parsed.redactedSnippet
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
