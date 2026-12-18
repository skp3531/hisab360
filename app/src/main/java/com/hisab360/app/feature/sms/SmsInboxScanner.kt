package com.hisab360.app.feature.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.domain.accounting.DuplicateConfidence
import com.hisab360.app.domain.accounting.DuplicateDetector
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class SmsScanResult(
    val scannedCount: Int,
    val importedForReviewCount: Int,
    val skippedDuplicatesCount: Int,
    val autoAddedCount: Int = 0
) {
    val totalAddedCount: Int get() = autoAddedCount + importedForReviewCount
}

@Singleton
class SmsInboxScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: SecurityPreferences,
    private val db: HisabDatabase,
    private val ledgerRepository: LedgerRepository,
    private val duplicateDetector: DuplicateDetector
) {
    fun hasSmsPermission(): Boolean {
        val readGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
        val receiveGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECEIVE_SMS
        ) == PackageManager.PERMISSION_GRANTED
        return readGranted && receiveGranted
    }

    suspend fun scanRecentBankSms(daysBack: Int = 30): SmsScanResult = withContext(Dispatchers.IO) {
        if (!prefs.smsConsentGranted.value || !hasSmsPermission()) {
            return@withContext SmsScanResult(0, 0, 0, 0)
        }
        ledgerRepository.ensureBootstrapped()
        val userId = ledgerRepository.activeUserId()
        val accounts = db.accountDao().getAllOnce(userId)
        val cards = db.creditCardDao().getCardsOnce(userId)
        if (accounts.isEmpty() && cards.isEmpty()) return@withContext SmsScanResult(0, 0, 0, 0)

        val cutoff = DateTimeUtils.nowEpochMillis() - daysBack.toLong() * 86_400_000L
        var scanned = 0
        var importedForReview = 0
        var autoAdded = 0
        var skippedDuplicates = 0

        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(cutoff.toString()),
            "${Telephony.Sms.DATE} DESC LIMIT 250"
        )

        cursor?.use { c ->
            val addrIdx = c.getColumnIndex(Telephony.Sms.ADDRESS)
            val bodyIdx = c.getColumnIndex(Telephony.Sms.BODY)
            val dateIdx = c.getColumnIndex(Telephony.Sms.DATE)

            while (c.moveToNext()) {
                scanned++
                val sender = if (addrIdx >= 0) c.getString(addrIdx).orEmpty() else ""
                val body = if (bodyIdx >= 0) c.getString(bodyIdx).orEmpty() else ""
                val ts = if (dateIdx >= 0) c.getLong(dateIdx) else DateTimeUtils.nowEpochMillis()

                val parsed = BankSmsParser.parseIfAllowed(sender, body, prefs.getEnabledSmsSenders()) ?: continue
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
                    skippedDuplicates++
                    continue
                }

                val targetStatus = if (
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
                    description = "Auto-detected from ${parsed.bankHint} SMS",
                    effectiveAtMillis = ts,
                    paymentMethod = parsed.paymentMethod,
                    referenceNumber = parsed.referenceNumber,
                    captureSource = CaptureSource.SMS,
                    verificationStatus = targetStatus,
                    sourceFingerprint = fingerprint,
                    rawSnippetRedacted = parsed.redactedSnippet
                )
                if (targetStatus == VerificationStatus.VERIFIED) autoAdded++ else importedForReview++
            }
        }
        prefs.setLastSmsScanTimestamp(DateTimeUtils.nowEpochMillis())
        SmsScanResult(scanned, importedForReview, skippedDuplicates, autoAdded)
    }
}
