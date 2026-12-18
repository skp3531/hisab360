package com.hisab360.app.feature.recurring

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.CategoryEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.RecurringTransactionEntity
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.data.repository.CreditCardRepository
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.data.repository.RecurringRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RecurringUiState(
    val items: List<RecurringTransactionEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val cards: List<CreditCardEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val message: String? = null
)

@HiltViewModel
class RecurringViewModel @Inject constructor(
    private val recurringRepository: RecurringRepository,
    private val ledgerRepository: LedgerRepository,
    private val cardRepository: CreditCardRepository
) : ViewModel() {

    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<RecurringUiState> = combine(
        recurringRepository.observeRecurring(),
        ledgerRepository.observeAccounts(),
        cardRepository.observeCards(),
        ledgerRepository.observeCategories(),
        message
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val accounts = (values[1] as List<AccountEntity>).filter { it.status == AccountStatus.ACTIVE }
        @Suppress("UNCHECKED_CAST")
        RecurringUiState(
            items = values[0] as List<RecurringTransactionEntity>,
            accounts = accounts,
            cards = values[2] as List<CreditCardEntity>,
            categories = values[3] as List<CategoryEntity>,
            message = values[4] as String?
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecurringUiState())

    fun addRecurring(
        title: String,
        rawAmount: String,
        type: TransactionType,
        accountId: String?,
        creditCardId: String?,
        categoryName: String,
        paymentMethod: PaymentMethod,
        dayOfMonth: Int
    ) {
        val amountPaise = MoneyFormatter.parseToPaise(rawAmount)
        if (amountPaise == null || amountPaise <= 0L) {
            message.value = "Enter a valid positive amount"
            return
        }
        val isIncome = type == TransactionType.INCOME
        val resolvedType = if (!isIncome && creditCardId != null) TransactionType.CREDIT_CARD_PURCHASE else type
        if (isIncome && accountId.isNullOrBlank()) {
            message.value = "Select a destination account for recurring income"
            return
        }
        if (!isIncome && creditCardId.isNullOrBlank() && accountId.isNullOrBlank()) {
            message.value = "Select an account or credit card for recurring expense"
            return
        }
        viewModelScope.launch {
            runCatching {
                recurringRepository.createMonthlyRecurring(
                    title = title,
                    type = resolvedType,
                    amountPaise = amountPaise,
                    sourceAccountId = if (!isIncome && creditCardId == null) accountId else null,
                    destinationAccountId = if (isIncome) accountId else null,
                    creditCardId = if (!isIncome) creditCardId else null,
                    categoryName = categoryName.ifBlank { if (isIncome) "Salary" else "Other" },
                    paymentMethod = if (creditCardId != null) PaymentMethod.CREDIT_CARD else paymentMethod,
                    dayOfMonth = dayOfMonth
                )
            }.onSuccess {
                message.value = "Recurring '${it.title}' scheduled for Day ${dayOfMonth.coerceIn(1, 31)} each month"
            }.onFailure { err ->
                message.value = err.message ?: "Unable to save recurring transaction"
            }
        }
    }

    fun toggleActive(id: String) {
        viewModelScope.launch {
            recurringRepository.toggleActive(id)
        }
    }

    fun postNow(item: RecurringTransactionEntity) {
        viewModelScope.launch {
            val posted = recurringRepository.postSingleOccurrence(item.id)
            message.value = if (posted) {
                "Posted '${item.title}' to double-entry ledger"
            } else {
                "'${item.title}' is already posted for this month"
            }
        }
    }

    fun checkDueNow() {
        viewModelScope.launch {
            val count = recurringRepository.processDueRecurringTransactions()
            message.value = if (count > 0) {
                "Auto-posted $count due recurring transaction(s)"
            } else {
                "All recurring entries are up to date"
            }
        }
    }

    fun deleteRecurring(id: String) {
        viewModelScope.launch {
            recurringRepository.deleteRecurring(id)
            message.value = "Recurring entry removed"
        }
    }

    fun clearMessage() {
        message.value = null
    }
}
