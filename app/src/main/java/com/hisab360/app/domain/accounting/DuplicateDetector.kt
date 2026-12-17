package com.hisab360.app.domain.accounting

import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.dao.TransactionDao
import com.hisab360.app.core.database.entity.TransactionEntity
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

enum class DuplicateConfidence {
    NONE,
    EXACT_SOURCE_FINGERPRINT,
    EXACT_REFERENCE_MATCH,
    AMBIGUOUS_CANDIDATE
}

data class DuplicateAssessment(
    val confidence: DuplicateConfidence,
    val matchedTransaction: TransactionEntity? = null,
    val reason: String = ""
)

@Singleton
class DuplicateDetector @Inject constructor(
    private val transactionDao: TransactionDao
) {
    companion object {
        private const val CANDIDATE_WINDOW_MILLIS = 2L * 24 * 60 * 60 * 1000 // ±2 days

        fun computeFingerprint(vararg parts: String): String {
            val joined = parts.joinToString("|") { it.trim().lowercase(Locale.ENGLISH) }
            val digest = MessageDigest.getInstance("SHA-256").digest(joined.toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }
    }

    suspend fun assessCandidate(
        userId: String,
        sourceFingerprint: String,
        amountPaise: Long,
        effectiveAtMillis: Long,
        isCredit: Boolean,
        referenceNumber: String,
        merchant: String,
        accountId: String?,
        creditCardId: String?
    ): DuplicateAssessment {
        // 1. Exact same source previously ingested
        transactionDao.findSourceByFingerprint(userId, sourceFingerprint)?.let { existingSource ->
            val txn = transactionDao.getById(existingSource.transactionId)
            return DuplicateAssessment(
                confidence = DuplicateConfidence.EXACT_SOURCE_FINGERPRINT,
                matchedTransaction = txn,
                reason = "Source already imported/captured"
            )
        }

        // 2. Candidate search within ±2 days for same exact amount
        val candidates = transactionDao.findCandidateMatches(
            userId = userId,
            amountPaise = amountPaise,
            minDate = effectiveAtMillis - CANDIDATE_WINDOW_MILLIS,
            maxDate = effectiveAtMillis + CANDIDATE_WINDOW_MILLIS
        )

        val cleanRef = referenceNumber.trim().uppercase(Locale.ENGLISH)
        if (cleanRef.length >= 6) {
            val refMatch = candidates.firstOrNull { candidate ->
                candidate.referenceNumber.trim().equals(cleanRef, ignoreCase = true)
            }
            if (refMatch != null) {
                return DuplicateAssessment(
                    confidence = DuplicateConfidence.EXACT_REFERENCE_MATCH,
                    matchedTransaction = refMatch,
                    reason = "Matched exact reference $cleanRef & amount"
                )
            }
        }

        // 3. Ambiguous match requiring user review (same direction, amount, date proximity, account/merchant)
        val merchantNorm = normalizeMerchant(merchant)
        val ambiguous = candidates.firstOrNull { candidate ->
            val sameDirection = isCreditDirection(candidate.type) == isCredit
            val sameAccountOrCard = when {
                creditCardId != null -> candidate.creditCardId == creditCardId
                accountId != null -> candidate.sourceAccountId == accountId || candidate.destinationAccountId == accountId
                else -> true
            }
            val closeInTime = abs(candidate.effectiveAt - effectiveAtMillis) <= CANDIDATE_WINDOW_MILLIS
            val similarMerchant = merchantNorm.isNotBlank() &&
                (normalizeMerchant(candidate.merchant).contains(merchantNorm.take(6)) ||
                    merchantNorm.contains(normalizeMerchant(candidate.merchant).take(6)))
            sameDirection && closeInTime && (sameAccountOrCard || similarMerchant)
        }

        return if (ambiguous != null) {
            DuplicateAssessment(
                confidence = DuplicateConfidence.AMBIGUOUS_CANDIDATE,
                matchedTransaction = ambiguous,
                reason = "Potential duplicate with existing ${ambiguous.type.name} (${ambiguous.merchant.ifBlank { ambiguous.categoryName }})"
            )
        } else {
            DuplicateAssessment(DuplicateConfidence.NONE)
        }
    }

    private fun isCreditDirection(type: TransactionType): Boolean = when (type) {
        TransactionType.INCOME, TransactionType.REFUND, TransactionType.LOAN_DISBURSEMENT -> true
        else -> false
    }

    private fun normalizeMerchant(raw: String): String =
        raw.lowercase(Locale.ENGLISH).replace("[^a-z0-9]".toRegex(), "")
}
