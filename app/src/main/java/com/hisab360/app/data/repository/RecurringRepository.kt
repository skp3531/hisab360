package com.hisab360.app.data.repository

import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.RecurrenceFrequency
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.RecurringTransactionEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.UuidProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RecurringRepository @Inject constructor(
    private val db: HisabDatabase,
    private val ledgerRepository: LedgerRepository,
    private val cardRepository: CreditCardRepository
) {
    private val recurringDao = db.recurringDao()
    private val transactionDao = db.transactionDao()
    private val postingMutex = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeRecurring(): Flow<List<RecurringTransactionEntity>> =
        ledgerRepository.observeActiveUserId().flatMapLatest { recurringDao.observeAll(it) }

    suspend fun getAllOnce(): List<RecurringTransactionEntity> =
        recurringDao.getAllOnce(ledgerRepository.activeUserId())

    suspend fun createMonthlyRecurring(
        title: String,
        type: TransactionType,
        amountPaise: Long,
        sourceAccountId: String? = null,
        destinationAccountId: String? = null,
        creditCardId: String? = null,
        categoryName: String,
        paymentMethod: PaymentMethod,
        dayOfMonth: Int,
        startNextMonthFromDateMillis: Long? = null,
        autoPost: Boolean = true
    ): RecurringTransactionEntity {
        require(amountPaise > 0L) { "Recurring amount must be positive" }
        val userId = ledgerRepository.activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val clampedDay = dayOfMonth.coerceIn(1, 31)

        val nextDueDate = if (startNextMonthFromDateMillis != null) {
            val baseDate = DateTimeUtils.toLocalDate(startNextMonthFromDateMillis)
            val nextMonth = YearMonth.from(baseDate).plusMonths(1)
            nextMonth.atDay(minOf(clampedDay, nextMonth.lengthOfMonth()))
        } else {
            val today = DateTimeUtils.todayIst()
            val thisMonth = YearMonth.from(today)
            val candidate = thisMonth.atDay(minOf(clampedDay, thisMonth.lengthOfMonth()))
            if (candidate.isBefore(today)) {
                val nextMonth = thisMonth.plusMonths(1)
                nextMonth.atDay(minOf(clampedDay, nextMonth.lengthOfMonth()))
            } else {
                candidate
            }
        }

        val entity = RecurringTransactionEntity(
            id = UuidProvider.newUuid(),
            userId = userId,
            title = title.trim().ifBlank { categoryName },
            type = type,
            amountPaise = amountPaise,
            sourceAccountId = sourceAccountId,
            destinationAccountId = destinationAccountId,
            creditCardId = creditCardId,
            categoryName = categoryName,
            paymentMethod = paymentMethod,
            frequency = RecurrenceFrequency.MONTHLY,
            nextDueDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(nextDueDate),
            autoPost = autoPost,
            isActive = true,
            createdAt = now,
            updatedAt = now,
            syncState = SyncState.PENDING
        )
        recurringDao.upsert(entity)
        return entity
    }

    suspend fun toggleActive(recurringId: String) {
        val existing = recurringDao.getById(recurringId) ?: return
        recurringDao.upsert(
            existing.copy(
                isActive = !existing.isActive,
                updatedAt = DateTimeUtils.nowEpochMillis(),
                syncState = SyncState.PENDING
            )
        )
    }

    suspend fun deleteRecurring(recurringId: String) {
        val existing = recurringDao.getById(recurringId) ?: return
        val now = DateTimeUtils.nowEpochMillis()
        recurringDao.upsert(
            existing.copy(
                isActive = false,
                deletedAt = now,
                updatedAt = now,
                syncState = SyncState.PENDING
            )
        )
    }

    suspend fun postSingleOccurrence(
        recurringId: String,
        targetMonth: YearMonth = DateTimeUtils.currentYearMonthIst()
    ): Boolean = postingMutex.withLock {
        val rule = recurringDao.getById(recurringId) ?: return@withLock false
        val userId = ledgerRepository.activeUserId()
        val fingerprint = monthlyFingerprint(rule.id, targetMonth)
        if (transactionDao.findSourceByFingerprint(userId, fingerprint) != null) {
            return@withLock false
        }

        val currentDueDate = DateTimeUtils.toLocalDate(rule.nextDueDateEpochMillis)
        val postDate = targetMonth.atDay(minOf(currentDueDate.dayOfMonth, targetMonth.lengthOfMonth()))
        val postMillis = DateTimeUtils.toStartOfDayEpochMillis(postDate)

        postRecurringToLedger(rule, postMillis, fingerprint)

        val currentDueYm = YearMonth.from(currentDueDate)
        if (!targetMonth.isBefore(currentDueYm)) {
            val nextYm = targetMonth.plusMonths(1)
            val nextDate = nextYm.atDay(minOf(currentDueDate.dayOfMonth, nextYm.lengthOfMonth()))
            recurringDao.upsert(
                rule.copy(
                    nextDueDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(nextDate),
                    updatedAt = DateTimeUtils.nowEpochMillis(),
                    syncState = SyncState.PENDING
                )
            )
        }
        true
    }

    /**
     * Checks all active recurring entries due up to [today] and posts any unposted monthly
     * occurrences into the double-entry ledger, preventing duplicate posting for the same month.
     */
    suspend fun processDueRecurringTransactions(today: LocalDate = DateTimeUtils.todayIst()): Int =
        postingMutex.withLock {
            val userId = ledgerRepository.activeUserId()
            val endOfTodayMillis = DateTimeUtils.toEndOfDayEpochMillis(today)
            val dueRules = recurringDao.getDueRecurring(userId, endOfTodayMillis)
                .filter { it.autoPost && it.isActive }
            if (dueRules.isEmpty()) return@withLock 0

            var postedCount = 0
            val now = DateTimeUtils.nowEpochMillis()

            for (rule in dueRules) {
                var nextDueMillis = rule.nextDueDateEpochMillis
                var dueDate = DateTimeUtils.toLocalDate(nextDueMillis)
                var iterations = 0
                val preferredDay = dueDate.dayOfMonth

                while (!dueDate.isAfter(today) && iterations < 12) {
                    val ym = YearMonth.from(dueDate)
                    val fingerprint = monthlyFingerprint(rule.id, ym)
                    val alreadyPosted = transactionDao.findSourceByFingerprint(userId, fingerprint) != null
                    if (!alreadyPosted) {
                        val posted = runCatching {
                            postRecurringToLedger(rule, nextDueMillis, fingerprint)
                        }.isSuccess
                        if (posted) {
                            postedCount++
                        } else {
                            break
                        }
                    }

                    val nextYm = ym.plusMonths(1)
                    dueDate = nextYm.atDay(minOf(preferredDay, nextYm.lengthOfMonth()))
                    nextDueMillis = DateTimeUtils.toStartOfDayEpochMillis(dueDate)
                    iterations++
                }

                if (nextDueMillis != rule.nextDueDateEpochMillis) {
                    recurringDao.upsert(
                        rule.copy(
                            nextDueDateEpochMillis = nextDueMillis,
                            updatedAt = now,
                            syncState = SyncState.PENDING
                        )
                    )
                }
            }
            postedCount
        }

    private suspend fun postRecurringToLedger(
        rule: RecurringTransactionEntity,
        effectiveAtMillis: Long,
        fingerprint: String
    ) {
        if (rule.creditCardId != null &&
            (rule.type == TransactionType.EXPENSE || rule.type == TransactionType.CREDIT_CARD_PURCHASE)
        ) {
            cardRepository.recordCardPurchase(
                creditCardId = rule.creditCardId,
                amountPaise = rule.amountPaise,
                categoryName = rule.categoryName,
                merchant = rule.title,
                description = "Recurring monthly: ${rule.title}",
                effectiveAtMillis = effectiveAtMillis,
                sourceFingerprint = fingerprint,
                isRecurringInstance = true
            )
        } else {
            ledgerRepository.recordTransaction(
                type = rule.type,
                amountPaise = rule.amountPaise,
                sourceAccountId = rule.sourceAccountId,
                destinationAccountId = rule.destinationAccountId,
                creditCardId = rule.creditCardId,
                categoryName = rule.categoryName,
                merchant = rule.title,
                description = "Recurring monthly: ${rule.title}",
                effectiveAtMillis = effectiveAtMillis,
                paymentMethod = rule.paymentMethod,
                captureSource = CaptureSource.SYSTEM,
                verificationStatus = VerificationStatus.VERIFIED,
                sourceFingerprint = fingerprint,
                isRecurringInstance = true
            )
        }
    }

    companion object {
        fun monthlyFingerprint(recurringId: String, yearMonth: YearMonth): String =
            "recurring:$recurringId:$yearMonth"
    }
}
