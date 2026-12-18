package com.hisab360.app.feature.reports

import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.LoanStatus
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.data.repository.BudgetRepository
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.data.repository.MonthlyBudgetOverview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

data class CategorySpendItem(
    val categoryName: String,
    val totalPaise: Long,
    val percentage: Int
) {
    val formattedPercentage: String
        get() = if (totalPaise > 0L && percentage <= 0) "<1%" else "$percentage%"

    val progressFraction: Float
        get() = when {
            totalPaise <= 0L -> 0f
            percentage <= 0 -> 0.01f
            else -> (percentage / 100f).coerceIn(0f, 1f)
        }
}

data class ChannelSpendItem(
    val label: String,
    val totalPaise: Long
)

data class MonthlyCashFlowPoint(
    val yearMonth: YearMonth,
    val incomePaise: Long,
    val expensePaise: Long,
    val netSavingsPaise: Long
)

data class FinancialReportSnapshot(
    val selectedMonth: YearMonth,
    val incomePaise: Long,
    val expensePaise: Long,
    val netSavingsPaise: Long,
    val savingsRatePercent: Int,
    val categoryBreakdown: List<CategorySpendItem>,
    val accountBreakdown: List<ChannelSpendItem>,
    val upiBreakdown: List<ChannelSpendItem>,
    val sixMonthCashFlow: List<MonthlyCashFlowPoint>,
    val yearlyIncomePaise: Long,
    val yearlyExpensePaise: Long,
    val totalLoanOutstandingPaise: Long,
    val monthlyEmiCommitmentPaise: Long,
    val totalCardOutstandingPaise: Long,
    val totalCardLimitPaise: Long,
    val cardUtilizationPercent: Int,
    val budgetOverview: MonthlyBudgetOverview?,
    val filteredTransactions: List<TransactionEntity>
)

@Singleton
class ReportsRepository @Inject constructor(
    private val db: HisabDatabase,
    private val ledgerRepository: LedgerRepository,
    private val budgetRepository: BudgetRepository
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeReport(
        yearMonth: YearMonth,
        accountFilterId: String? = null,
        categoryFilter: String? = null
    ): Flow<FinancialReportSnapshot> {
        return ledgerRepository.observeActiveUserId().flatMapLatest { userId ->
            combine(
                db.transactionDao().observeAll(userId),
                db.accountDao().observeAll(userId),
                db.paymentAppDao().observeApps(userId),
                db.loanDao().observeLoans(userId),
                db.creditCardDao().observeCards(userId),
                budgetRepository.observeMonthlyBudgetOverview(yearMonth)
            ) { flows ->
            @Suppress("UNCHECKED_CAST")
            val txns = flows[0] as List<TransactionEntity>
            @Suppress("UNCHECKED_CAST")
            val accounts = flows[1] as List<com.hisab360.app.core.database.entity.AccountEntity>
            @Suppress("UNCHECKED_CAST")
            val upiApps = flows[2] as List<com.hisab360.app.core.database.entity.PaymentAppEntity>
            @Suppress("UNCHECKED_CAST")
            val loans = flows[3] as List<com.hisab360.app.core.database.entity.LoanEntity>
            @Suppress("UNCHECKED_CAST")
            val cards = flows[4] as List<com.hisab360.app.core.database.entity.CreditCardEntity>
            val budgetOverview = flows[5] as MonthlyBudgetOverview?

            val (startMs, endMs) = DateTimeUtils.monthBounds(yearMonth)
            val activeTxns = txns.filter {
                it.verificationStatus != VerificationStatus.REVERSED &&
                    it.reversedTransactionId == null
            }

            val monthTxns = activeTxns.filter { txn ->
                txn.effectiveAt in startMs..endMs &&
                    (accountFilterId == null || txn.sourceAccountId == accountFilterId || txn.destinationAccountId == accountFilterId) &&
                    (categoryFilter == null || txn.categoryName == categoryFilter)
            }

            val income = monthTxns.filter { it.type == TransactionType.INCOME }.sumOf { it.amountPaise }
            val grossExpense = monthTxns.filter {
                it.type == TransactionType.EXPENSE || it.type == TransactionType.CREDIT_CARD_PURCHASE
            }.sumOf { it.amountPaise }
            val refunds = monthTxns.filter { it.type == TransactionType.REFUND && it.reversedTransactionId == null }
                .sumOf { it.amountPaise }
            val expense = (grossExpense - refunds).coerceAtLeast(0L)
            val netSavings = income - expense
            val savingsRate = if (income > 0L) ((netSavings * 100L) / income).toInt() else 0

            val expenseTxns = monthTxns.filter {
                it.type == TransactionType.EXPENSE || it.type == TransactionType.CREDIT_CARD_PURCHASE
            }
            val catBreakdown = expenseTxns
                .groupBy { it.categoryName }
                .map { (cat, list) ->
                    val sum = list.sumOf { it.amountPaise }
                    val pct = if (grossExpense > 0L) ((sum * 100.0) / grossExpense).roundToInt().coerceIn(0, 100) else 0
                    CategorySpendItem(cat, sum, pct)
                }
                .sortedByDescending { it.totalPaise }

            val accountNames = accounts.associateBy({ it.id }, { it.name })
            val accBreakdown = expenseTxns
                .filter { it.sourceAccountId != null }
                .groupBy { accountNames[it.sourceAccountId] ?: "Bank Account" }
                .map { (name, list) -> ChannelSpendItem(name, list.sumOf { it.amountPaise }) }
                .sortedByDescending { it.totalPaise }

            val upiNames = upiApps.associateBy({ it.id }, { it.displayName })
            val upiBreakdown = expenseTxns
                .filter { it.paymentMethod == PaymentMethod.UPI }
                .groupBy { it.upiAppId?.let { id -> upiNames[id] } ?: "UPI (Direct)" }
                .map { (name, list) -> ChannelSpendItem(name, list.sumOf { it.amountPaise }) }
                .sortedByDescending { it.totalPaise }

            val cashFlow = (5 downTo 0).map { offset ->
                val ym = yearMonth.minusMonths(offset.toLong())
                val (s, e) = DateTimeUtils.monthBounds(ym)
                val slice = activeTxns.filter { it.effectiveAt in s..e }
                val inc = slice.filter { it.type == TransactionType.INCOME }.sumOf { it.amountPaise }
                val exp = slice.filter {
                    it.type == TransactionType.EXPENSE || it.type == TransactionType.CREDIT_CARD_PURCHASE
                }.sumOf { it.amountPaise }
                MonthlyCashFlowPoint(ym, inc, exp, inc - exp)
            }

            val yearStart = DateTimeUtils.toStartOfDayEpochMillis(yearMonth.atDay(1).withDayOfYear(1))
            val yearEnd = DateTimeUtils.toEndOfDayEpochMillis(yearMonth.atDay(1).withMonth(12).withDayOfMonth(31))
            val yearTxns = activeTxns.filter { it.effectiveAt in yearStart..yearEnd }
            val yearIncome = yearTxns.filter { it.type == TransactionType.INCOME }.sumOf { it.amountPaise }
            val yearExpense = yearTxns.filter {
                it.type == TransactionType.EXPENSE || it.type == TransactionType.CREDIT_CARD_PURCHASE
            }.sumOf { it.amountPaise }

            val activeLoans = loans.filter { it.status == LoanStatus.ACTIVE }
            val loanOutstanding = activeLoans.sumOf { it.outstandingPrincipalPaise }
            val monthlyEmi = activeLoans.sumOf { it.emiAmountPaise }

            val activeCards = cards.filter { it.status.name == "ACTIVE" }
            val cardOutstanding = activeCards.sumOf { it.outstandingPaise }
            val cardLimit = activeCards.sumOf { it.creditLimitPaise }
            val cardUtil = if (cardLimit > 0L) ((cardOutstanding * 100L) / cardLimit).toInt() else 0

            FinancialReportSnapshot(
                selectedMonth = yearMonth,
                incomePaise = income,
                expensePaise = expense,
                netSavingsPaise = netSavings,
                savingsRatePercent = savingsRate,
                categoryBreakdown = catBreakdown,
                accountBreakdown = accBreakdown,
                upiBreakdown = upiBreakdown,
                sixMonthCashFlow = cashFlow,
                yearlyIncomePaise = yearIncome,
                yearlyExpensePaise = yearExpense,
                totalLoanOutstandingPaise = loanOutstanding,
                monthlyEmiCommitmentPaise = monthlyEmi,
                totalCardOutstandingPaise = cardOutstanding,
                totalCardLimitPaise = cardLimit,
                cardUtilizationPercent = cardUtil,
                budgetOverview = budgetOverview,
                filteredTransactions = monthTxns
            )
            }
        }
    }
}
