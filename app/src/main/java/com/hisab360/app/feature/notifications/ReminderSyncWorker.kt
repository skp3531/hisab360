package com.hisab360.app.feature.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.ReminderType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.ReminderEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.core.utilities.UuidProvider
import com.hisab360.app.data.repository.LedgerRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class ReminderSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val db: HisabDatabase,
    private val ledgerRepository: LedgerRepository,
    private val notifier: ReminderNotificationManager
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val userId = ledgerRepository.activeUserId()
            val now = DateTimeUtils.nowEpochMillis()
            val horizon = now + 3L * 86_400_000L // 3 days ahead

            // 1. Loan EMI reminders
            val upcomingEmis = db.loanDao().getUpcomingInstallmentsOnce(userId)
                .filter { it.dueDateEpochMillis <= horizon }
            upcomingEmis.forEach { inst ->
                val isOverdue = inst.dueDateEpochMillis < now
                val title = if (isOverdue) "Overdue Loan EMI" else "Upcoming Loan EMI Due"
                val msg = "EMI #${inst.installmentNumber} of ${MoneyFormatter.formatInr(inst.totalDuePaise - inst.paidAmountPaise)} due on ${DateTimeUtils.formatDate(inst.dueDateEpochMillis)}"
                insertDeduplicatedReminder(
                    userId = userId,
                    type = ReminderType.LOAN_EMI,
                    dedupeKey = "emi:${inst.id}:${DateTimeUtils.todayIst()}",
                    title = title,
                    message = msg,
                    relatedEntityId = inst.loanId,
                    triggerAt = now
                )
            }

            // 2. Credit Card bill reminders
            val unpaidCards = db.creditCardDao().getUnpaidStatementsOnce(userId)
                .filter { it.dueDateEpochMillis <= horizon }
            unpaidCards.forEach { stmt ->
                val remaining = stmt.totalDuePaise - stmt.paidAmountPaise
                insertDeduplicatedReminder(
                    userId = userId,
                    type = ReminderType.CARD_BILL,
                    dedupeKey = "card_bill:${stmt.id}:${DateTimeUtils.todayIst()}",
                    title = "Credit Card Bill Due",
                    message = "Remaining bill ${MoneyFormatter.formatInr(remaining)} due by ${DateTimeUtils.formatDate(stmt.dueDateEpochMillis)}",
                    relatedEntityId = stmt.creditCardId,
                    triggerAt = now
                )
            }

            // 3. Unverified transactions reminder
            val unverified = db.transactionDao().getAllOnce(userId)
                .count { it.verificationStatus == VerificationStatus.PENDING_REVIEW }
            if (unverified > 0) {
                insertDeduplicatedReminder(
                    userId = userId,
                    type = ReminderType.UNVERIFIED_TXN,
                    dedupeKey = "unverified:${DateTimeUtils.todayIst()}",
                    title = "Pending Transaction Reviews",
                    message = "You have $unverified detected/imported transactions waiting for verification.",
                    relatedEntityId = null,
                    triggerAt = now
                )
            }

            // Trigger any pending notifications
            val pending = db.reminderDao().getPendingToNotify(userId, now)
            pending.forEach { reminder ->
                notifier.notify(reminder.id.hashCode(), reminder.title, reminder.message)
                db.reminderDao().markTriggered(reminder.id, now)
            }

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun insertDeduplicatedReminder(
        userId: String,
        type: ReminderType,
        dedupeKey: String,
        title: String,
        message: String,
        relatedEntityId: String?,
        triggerAt: Long
    ) {
        val now = DateTimeUtils.nowEpochMillis()
        db.reminderDao().insertIgnore(
            ReminderEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                type = type,
                dedupeKey = dedupeKey,
                title = title,
                message = message,
                relatedEntityId = relatedEntityId,
                triggerAtEpochMillis = triggerAt,
                createdAt = now,
                updatedAt = now
            )
        )
    }
}
