package com.hisab360.app.data.repository

import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.BudgetCategoryEntity
import com.hisab360.app.core.database.entity.BudgetEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.UuidProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

data class CategoryBudgetProgress(
    val categoryName: String,
    val limitPaise: Long,
    val spentPaise: Long,
    val remainingPaise: Long,
    val utilizationPercent: Int,
    val isOverThreshold: Boolean,
    val isExceeded: Boolean
)

data class MonthlyBudgetOverview(
    val yearMonth: YearMonth,
    val overallLimitPaise: Long,
    val totalSpentPaise: Long,
    val remainingPaise: Long,
    val utilizationPercent: Int,
    val alertThresholdPercent: Int,
    val isOverThreshold: Boolean,
    val isExceeded: Boolean,
    val categoryProgress: List<CategoryBudgetProgress>
)

@Singleton
class BudgetRepository @Inject constructor(
    private val db: HisabDatabase,
    private val ledgerRepository: LedgerRepository
) {
    private val budgetDao = db.budgetDao()
    private val transactionDao = db.transactionDao()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeMonthlyBudgetOverview(yearMonth: YearMonth): Flow<MonthlyBudgetOverview?> {
        val key = yearMonth.toString()
        val (startMillis, endMillis) = DateTimeUtils.monthBounds(yearMonth)

        return ledgerRepository.observeActiveUserId().flatMapLatest { userId ->
            combine(
                budgetDao.observeBudgetForMonth(userId, key),
                budgetDao.observeAllBudgets(userId),
                transactionDao.observeInRange(userId, startMillis, endMillis)
            ) { budget, _, txns ->
            if (budget == null) return@combine null
            val catLimits = budgetDao.getBudgetCategoriesOnce(budget.id)
            val expenses = txns.filter {
                (it.type == TransactionType.EXPENSE || it.type == TransactionType.CREDIT_CARD_PURCHASE) &&
                    it.verificationStatus != VerificationStatus.REVERSED
            }
            val totalSpent = expenses.sumOf { it.amountPaise }
            val byCat = expenses.groupBy { it.categoryName }.mapValues { (_, list) -> list.sumOf { it.amountPaise } }

            val catProgress = catLimits.map { cat ->
                val spent = byCat[cat.categoryName] ?: 0L
                val util = if (cat.limitPaise > 0L) ((spent * 100L) / cat.limitPaise).toInt() else 0
                CategoryBudgetProgress(
                    categoryName = cat.categoryName,
                    limitPaise = cat.limitPaise,
                    spentPaise = spent,
                    remainingPaise = cat.limitPaise - spent,
                    utilizationPercent = util,
                    isOverThreshold = util >= cat.alertThresholdPercent,
                    isExceeded = spent > cat.limitPaise
                )
            }

            val overallUtil = if (budget.overallLimitPaise > 0L) {
                ((totalSpent * 100L) / budget.overallLimitPaise).toInt()
            } else 0

            MonthlyBudgetOverview(
                yearMonth = yearMonth,
                overallLimitPaise = budget.overallLimitPaise,
                totalSpentPaise = totalSpent,
                remainingPaise = budget.overallLimitPaise - totalSpent,
                utilizationPercent = overallUtil,
                alertThresholdPercent = budget.alertThresholdPercent,
                isOverThreshold = overallUtil >= budget.alertThresholdPercent,
                isExceeded = totalSpent > budget.overallLimitPaise,
                categoryProgress = catProgress
            )
        }
        }
    }

    suspend fun saveMonthlyBudget(
        yearMonth: YearMonth,
        overallLimitPaise: Long,
        alertThresholdPercent: Int = 80,
        isRecurring: Boolean = true,
        categoryLimits: Map<String, Long> = emptyMap()
    ): BudgetEntity {
        val userId = ledgerRepository.activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val existing = budgetDao.getBudgetForMonthOnce(userId, yearMonth.toString())
        val budget = existing?.copy(
            overallLimitPaise = overallLimitPaise,
            alertThresholdPercent = alertThresholdPercent.coerceIn(10, 100),
            isRecurring = isRecurring,
            updatedAt = now,
            version = existing.version + 1,
            syncState = SyncState.PENDING
        ) ?: BudgetEntity(
            id = UuidProvider.newUuid(),
            userId = userId,
            yearMonth = yearMonth.toString(),
            overallLimitPaise = overallLimitPaise,
            alertThresholdPercent = alertThresholdPercent.coerceIn(10, 100),
            isRecurring = isRecurring,
            createdAt = now,
            updatedAt = now
        )
        budgetDao.upsertBudget(budget)

        val existingCategories = budgetDao.getBudgetCategoriesOnce(budget.id)
            .associateBy { it.categoryName }

        categoryLimits.forEach { (catName, limitPaise) ->
            if (limitPaise > 0L) {
                val existingCat = existingCategories[catName]
                budgetDao.upsertBudgetCategory(
                    existingCat?.copy(
                        limitPaise = limitPaise,
                        alertThresholdPercent = alertThresholdPercent,
                        updatedAt = now,
                        syncState = SyncState.PENDING
                    ) ?: BudgetCategoryEntity(
                        id = UuidProvider.newUuid(),
                        userId = userId,
                        budgetId = budget.id,
                        categoryName = catName,
                        limitPaise = limitPaise,
                        alertThresholdPercent = alertThresholdPercent,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            }
        }
        return budget
    }
}
