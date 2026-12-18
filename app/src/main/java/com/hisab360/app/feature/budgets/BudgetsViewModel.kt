package com.hisab360.app.feature.budgets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.CategoryKind
import com.hisab360.app.core.database.entity.CategoryEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.data.repository.BudgetRepository
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.data.repository.MonthlyBudgetOverview
import com.hisab360.app.data.repository.SuggestedBudget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject

data class BudgetsUiState(
    val selectedMonth: YearMonth = DateTimeUtils.currentYearMonthIst(),
    val overview: MonthlyBudgetOverview? = null,
    val lastMonthSuggestion: SuggestedBudget? = null,
    val expenseCategories: List<CategoryEntity> = emptyList(),
    val message: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BudgetsViewModel @Inject constructor(
    private val budgetRepository: BudgetRepository,
    private val ledgerRepository: LedgerRepository
) : ViewModel() {

    private val selectedMonth = MutableStateFlow(DateTimeUtils.currentYearMonthIst())
    private val message = MutableStateFlow<String?>(null)

    private val overviewFlow = selectedMonth.flatMapLatest { ym ->
        budgetRepository.observeMonthlyBudgetOverview(ym)
    }

    private val suggestionFlow = selectedMonth.flatMapLatest { ym ->
        budgetRepository.observeSuggestedBudgetFromPreviousMonth(ym)
    }

    val uiState: StateFlow<BudgetsUiState> = combine(
        selectedMonth,
        overviewFlow,
        suggestionFlow,
        ledgerRepository.observeCategories(),
        message
    ) { ym, overview, suggestion, cats, msg ->
        BudgetsUiState(
            selectedMonth = ym,
            overview = overview,
            lastMonthSuggestion = suggestion,
            expenseCategories = cats.filter { it.kind == CategoryKind.EXPENSE },
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BudgetsUiState())

    fun previousMonth() {
        selectedMonth.value = selectedMonth.value.minusMonths(1)
    }

    fun nextMonth() {
        selectedMonth.value = selectedMonth.value.plusMonths(1)
    }

    fun saveBudget(overallRaw: String, thresholdPct: Int, categoryLimitsRaw: Map<String, String>) {
        val overall = MoneyFormatter.parseToPaise(overallRaw)
        if (overall == null || overall <= 0L) {
            message.value = "Enter a valid overall monthly budget limit"
            return
        }
        val catLimits = categoryLimitsRaw.mapNotNull { (cat, raw) ->
            val p = MoneyFormatter.parseToPaise(raw)
            if (p != null && p > 0L) cat to p else null
        }.toMap()

        viewModelScope.launch {
            budgetRepository.saveMonthlyBudget(
                yearMonth = selectedMonth.value,
                overallLimitPaise = overall,
                alertThresholdPercent = thresholdPct,
                categoryLimits = catLimits
            )
            message.value = "Budget saved for ${DateTimeUtils.formatMonthYear(selectedMonth.value)}"
        }
    }

    fun addCustomCategory(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            ledgerRepository.addCustomCategory(name, CategoryKind.EXPENSE)
            message.value = "Custom category '$name' added"
        }
    }

    fun notifyNoLastMonthData() {
        val prevMonth = DateTimeUtils.formatMonthYear(selectedMonth.value.minusMonths(1))
        message.value = "No spending data found for $prevMonth to auto-suggest."
    }

    fun clearMessage() {
        message.value = null
    }
}
