package com.hisab360.app.feature.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.AccountType
import com.hisab360.app.core.database.UpiProviderType
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.AccountPaymentAppEntity
import com.hisab360.app.core.database.entity.CardEmiPlanEntity
import com.hisab360.app.core.database.entity.CardStatementEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.PaymentAppEntity
import com.hisab360.app.core.security.CardVisualStyle
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.data.repository.CreditCardRepository
import com.hisab360.app.data.repository.LedgerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AccountsUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val upiApps: List<PaymentAppEntity> = emptyList(),
    val upiLinks: List<AccountPaymentAppEntity> = emptyList(),
    val cards: List<CreditCardEntity> = emptyList(),
    val unpaidStatements: List<CardStatementEntity> = emptyList(),
    val cardVisualStyles: List<CardVisualStyle> = emptyList(),
    val cardEmiPlans: List<CardEmiPlanEntity> = emptyList(),
    val message: String? = null
)

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val cardRepository: CreditCardRepository,
    private val prefs: SecurityPreferences
) : ViewModel() {

    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<AccountsUiState> = combine(
        ledgerRepository.observeAccounts(),
        ledgerRepository.observePaymentApps(),
        ledgerRepository.observePaymentAppLinks(),
        cardRepository.observeCards(),
        cardRepository.observeUnpaidStatements(),
        prefs.cardVisualStyles,
        cardRepository.observeCardEmiPlans(),
        message
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        AccountsUiState(
            accounts = values[0] as List<AccountEntity>,
            upiApps = values[1] as List<PaymentAppEntity>,
            upiLinks = values[2] as List<AccountPaymentAppEntity>,
            cards = values[3] as List<CreditCardEntity>,
            unpaidStatements = values[4] as List<CardStatementEntity>,
            cardVisualStyles = values[5] as List<CardVisualStyle>,
            cardEmiPlans = values[6] as List<CardEmiPlanEntity>,
            message = values[7] as String?
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AccountsUiState())

    fun addAccount(
        name: String,
        bankName: String,
        type: AccountType,
        maskedNumber: String,
        openingBalanceRaw: String,
        includeInNetWorth: Boolean = true
    ) {
        if (name.isBlank()) {
            message.value = "Account name is required"
            return
        }
        val paise = MoneyFormatter.parseToPaise(openingBalanceRaw.ifBlank { "0" }) ?: run {
            message.value = "Invalid opening balance"
            return
        }
        viewModelScope.launch {
            runCatching {
                ledgerRepository.createAccount(
                    name = name,
                    bankName = bankName.ifBlank { name },
                    type = type,
                    maskedNumber = maskedNumber,
                    openingBalancePaise = paise,
                    openingDateEpochMillis = DateTimeUtils.nowEpochMillis(),
                    includeInTotalBalance = includeInNetWorth
                )
            }.onSuccess {
                message.value = "Account '${it.name}' added with balanced opening entry"
            }.onFailure {
                message.value = it.message ?: "Failed to add account"
            }
        }
    }

    fun reconcileAccount(accountId: String, actualBalanceRaw: String) {
        val paise = MoneyFormatter.parseToPaise(actualBalanceRaw) ?: run {
            message.value = "Enter valid statement balance"
            return
        }
        viewModelScope.launch {
            ledgerRepository.reconcileAccount(accountId, paise)
            message.value = "Account reconciled to ${MoneyFormatter.formatInr(paise)}"
        }
    }

    fun toggleArchiveAccount(account: AccountEntity) {
        viewModelScope.launch {
            val next = if (account.status == AccountStatus.ACTIVE) AccountStatus.ARCHIVED else AccountStatus.ACTIVE
            ledgerRepository.updateAccountStatus(account.id, next)
            message.value = "${account.name} marked ${next.name.lowercase()}"
        }
    }

    fun toggleIncludeInNetWorth(account: AccountEntity) {
        viewModelScope.launch {
            val nextInclude = !account.includeInTotalBalance
            ledgerRepository.updateAccountIncludeInNetWorth(account.id, nextInclude)
            message.value = if (nextInclude) {
                "${account.name} included in Net Worth & Total Balance"
            } else {
                "${account.name} excluded from Net Worth & Total Balance"
            }
        }
    }

    fun addUpiApp(
        provider: UpiProviderType,
        displayName: String,
        upiHandle: String,
        linkedAccountId: String
    ) {
        if (linkedAccountId.isBlank()) {
            message.value = "Select a bank account to link this UPI app"
            return
        }
        viewModelScope.launch {
            runCatching {
                ledgerRepository.addPaymentAppAndLink(
                    provider = provider,
                    displayName = displayName.ifBlank { provider.name.replace('_', ' ') },
                    upiHandle = upiHandle,
                    linkedAccountId = linkedAccountId
                )
            }.onSuccess {
                message.value = "UPI app linked to bank account"
            }.onFailure {
                message.value = it.message ?: "Failed to link UPI app"
            }
        }
    }

    fun linkUpiApp(paymentAppId: String, accountId: String) {
        if (accountId.isBlank()) {
            message.value = "Select an active bank account to link"
            return
        }
        viewModelScope.launch {
            runCatching {
                ledgerRepository.linkUpiAppToAccount(paymentAppId, accountId)
            }.onSuccess {
                message.value = "UPI bank link updated"
            }.onFailure {
                message.value = it.message ?: "Failed to update UPI link"
            }
        }
    }

    fun addCreditCard(
        bankName: String,
        nickname: String,
        maskedNumber: String,
        limitRaw: String,
        outstandingRaw: String,
        billingDay: Int,
        dueDay: Int
    ) {
        val limit = MoneyFormatter.parseToPaise(limitRaw)
        if (nickname.isBlank() || limit == null || limit <= 0L) {
            message.value = "Enter valid card nickname and credit limit"
            return
        }
        val outstanding = MoneyFormatter.parseToPaise(outstandingRaw.ifBlank { "0" }) ?: 0L
        viewModelScope.launch {
            cardRepository.addCard(
                bankName = bankName.ifBlank { "Bank" },
                nickname = nickname,
                maskedNumber = maskedNumber,
                creditLimitPaise = limit,
                billingCycleDay = billingDay,
                dueDayOfMonth = dueDay,
                initialOutstandingPaise = outstanding
            )
            message.value = "Credit card '$nickname' added"
        }
    }

    fun convertCardSpendToEmi(
        cardId: String,
        title: String,
        principalRaw: String,
        ratePercentRaw: String,
        processingFeeRaw: String,
        tenureMonths: Int
    ) {
        val principal = MoneyFormatter.parseToPaise(principalRaw)
        if (title.isBlank() || principal == null || principal <= 0L || tenureMonths <= 0) {
            message.value = "Enter valid EMI title, principal, and tenure"
            return
        }
        val rateBps = ((ratePercentRaw.toDoubleOrNull() ?: 0.0) * 100).toInt().coerceAtLeast(0)
        val fee = MoneyFormatter.parseToPaise(processingFeeRaw.ifBlank { "0" }) ?: 0L
        viewModelScope.launch {
            runCatching {
                cardRepository.convertPurchaseToCardEmi(
                    creditCardId = cardId,
                    originalCardTransactionId = null,
                    title = title,
                    principalPaise = principal,
                    interestRateBps = rateBps,
                    processingFeePaise = fee,
                    tenureMonths = tenureMonths,
                    conversionDate = DateTimeUtils.todayIst()
                )
            }.onSuccess {
                message.value = "Card EMI plan created (${MoneyFormatter.formatInr(it.monthlyEmiPaise)}/mo)"
            }.onFailure {
                message.value = it.message ?: "Failed to convert to Card EMI"
            }
        }
    }

    fun recordCardStatement(
        cardId: String,
        totalDueRaw: String,
        minimumDueRaw: String,
        dueDateRaw: String
    ) {
        val total = MoneyFormatter.parseToPaise(totalDueRaw)
        val minDue = MoneyFormatter.parseToPaise(minimumDueRaw.ifBlank { "0" }) ?: 0L
        val dueDate = DateTimeUtils.parseDisplayDate(dueDateRaw)
        if (total == null || total <= 0L || dueDate == null) {
            message.value = "Enter valid total due and DD/MM/YYYY due date"
            return
        }
        viewModelScope.launch {
            cardRepository.createOrReconcileStatement(
                creditCardId = cardId,
                totalDuePaise = total,
                minimumDuePaise = minDue,
                statementDate = DateTimeUtils.todayIst(),
                dueDate = dueDate
            )
            message.value = "Card statement saved (${MoneyFormatter.formatInr(total)} due ${DateTimeUtils.formatDate(dueDate)})"
        }
    }

    fun deleteAccount(account: AccountEntity) {
        viewModelScope.launch {
            runCatching {
                ledgerRepository.deleteAccount(account.id)
            }.onSuccess {
                message.value = "${account.name} deleted"
            }.onFailure {
                message.value = it.message ?: "Failed to delete account"
            }
        }
    }

    fun deletePaymentApp(app: PaymentAppEntity) {
        viewModelScope.launch {
            runCatching {
                ledgerRepository.deletePaymentApp(app.id)
            }.onSuccess {
                message.value = "${app.displayName} removed"
            }.onFailure {
                message.value = it.message ?: "Failed to remove UPI app"
            }
        }
    }

    fun deleteCreditCard(card: CreditCardEntity) {
        viewModelScope.launch {
            runCatching {
                cardRepository.deleteCard(card.id)
            }.onSuccess {
                message.value = "${card.nickname} deleted"
            }.onFailure {
                message.value = it.message ?: "Failed to delete credit card"
            }
        }
    }

    fun clearMessage() {
        message.value = null
    }
}
