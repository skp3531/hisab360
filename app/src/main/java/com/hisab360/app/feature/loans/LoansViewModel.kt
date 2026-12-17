package com.hisab360.app.feature.loans

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.InterestRateType
import com.hisab360.app.core.database.LoanType
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.CardEmiPlanEntity
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.database.entity.LoanInstallmentEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.data.repository.CreditCardRepository
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.data.repository.LoanRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoansUiState(
    val loans: List<LoanEntity> = emptyList(),
    val cardEmiPlans: List<CardEmiPlanEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val selectedLoanId: String? = null,
    val selectedLoanSchedule: List<LoanInstallmentEntity> = emptyList(),
    val message: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LoansViewModel @Inject constructor(
    private val loanRepository: LoanRepository,
    private val cardRepository: CreditCardRepository,
    private val ledgerRepository: LedgerRepository
) : ViewModel() {

    private val selectedLoanId = MutableStateFlow<String?>(null)
    private val message = MutableStateFlow<String?>(null)

    private val scheduleFlow = selectedLoanId.flatMapLatest { loanId ->
        if (loanId == null) flowOf(emptyList()) else loanRepository.observeInstallments(loanId)
    }

    val uiState: StateFlow<LoansUiState> = combine(
        loanRepository.observeLoans(),
        cardRepository.observeCardEmiPlans(),
        ledgerRepository.observeActiveAccounts(),
        selectedLoanId,
        scheduleFlow,
        message
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        LoansUiState(
            loans = values[0] as List<LoanEntity>,
            cardEmiPlans = values[1] as List<CardEmiPlanEntity>,
            accounts = values[2] as List<AccountEntity>,
            selectedLoanId = values[3] as String?,
            selectedLoanSchedule = values[4] as List<LoanInstallmentEntity>,
            message = values[5] as String?
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LoansUiState())

    fun selectLoanForSchedule(loanId: String?) {
        selectedLoanId.value = loanId
    }

    fun addLoan(
        name: String,
        lenderName: String,
        referenceNumber: String,
        loanType: LoanType,
        linkedAccountId: String?,
        principalRaw: String,
        ratePercentRaw: String,
        rateType: InterestRateType,
        tenureMonths: Int,
        dueDay: Int,
        recordDisbursement: Boolean
    ) {
        val principal = MoneyFormatter.parseToPaise(principalRaw)
        if (name.isBlank() || principal == null || principal <= 0L || tenureMonths <= 0) {
            message.value = "Enter valid loan name, principal, and tenure"
            return
        }
        val rateBps = ((ratePercentRaw.toDoubleOrNull() ?: 0.0) * 100).toInt().coerceAtLeast(0)
        viewModelScope.launch {
            runCatching {
                loanRepository.createLoan(
                    name = name,
                    lenderName = lenderName.ifBlank { "Lender" },
                    referenceNumber = referenceNumber,
                    loanType = loanType,
                    linkedBankAccountId = linkedAccountId,
                    principalPaise = principal,
                    interestRateBps = rateBps,
                    rateType = rateType,
                    startDate = DateTimeUtils.todayIst(),
                    tenureMonths = tenureMonths,
                    dueDayOfMonth = dueDay,
                    recordDisbursementToAccount = recordDisbursement
                )
            }.onSuccess {
                message.value = "Loan '${it.name}' created with ${it.tenureMonths}-month schedule"
            }.onFailure {
                message.value = it.message ?: "Failed to create loan"
            }
        }
    }

    fun recordPayment(
        loanId: String,
        sourceAccountId: String,
        amountRaw: String,
        isPrepayment: Boolean,
        isForeclosure: Boolean
    ) {
        val amount = MoneyFormatter.parseToPaise(amountRaw)
        if (amount == null || amount <= 0L) {
            message.value = "Enter valid payment amount"
            return
        }
        viewModelScope.launch {
            runCatching {
                loanRepository.recordEmiPayment(
                    loanId = loanId,
                    sourceAccountId = sourceAccountId,
                    amountPaise = amount,
                    isPrepayment = isPrepayment,
                    isForeclosure = isForeclosure
                )
            }.onSuccess {
                message.value = "Loan payment posted with principal/interest split"
            }.onFailure {
                message.value = it.message ?: "Failed to post loan payment"
            }
        }
    }

    fun updateFloatingRate(loanId: String, newRatePercentRaw: String) {
        val bps = ((newRatePercentRaw.toDoubleOrNull() ?: -1.0) * 100).toInt()
        if (bps < 0) {
            message.value = "Enter valid interest rate"
            return
        }
        viewModelScope.launch {
            loanRepository.updateFloatingInterestRate(loanId, bps)
            message.value = "Floating interest rate updated & remaining schedule recalculated"
        }
    }

    fun clearMessage() {
        message.value = null
    }
}
