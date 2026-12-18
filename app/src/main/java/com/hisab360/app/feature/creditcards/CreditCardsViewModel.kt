package com.hisab360.app.feature.creditcards

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.AccountType
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.CardEmiPlanEntity
import com.hisab360.app.core.database.entity.CardStatementEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.TransactionEntity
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

data class CreditCardsUiState(
    val cards: List<CreditCardEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val allStatements: List<CardStatementEntity> = emptyList(),
    val unpaidStatements: List<CardStatementEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val cardEmiPlans: List<CardEmiPlanEntity> = emptyList(),
    val visualStyles: List<CardVisualStyle> = emptyList(),
    val message: String? = null
) {
    val paymentBankAccounts: List<AccountEntity>
        get() = accounts.filter {
            it.status == AccountStatus.ACTIVE &&
                it.type != AccountType.CASH &&
                it.type != AccountType.WALLET
        }.ifEmpty { accounts.filter { it.status == AccountStatus.ACTIVE } }
}

@HiltViewModel
class CreditCardsViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val cardRepository: CreditCardRepository,
    private val prefs: SecurityPreferences
) : ViewModel() {

    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<CreditCardsUiState> = combine(
        cardRepository.observeCards(),
        ledgerRepository.observeAccounts(),
        cardRepository.observeAllStatements(),
        cardRepository.observeUnpaidStatements(),
        ledgerRepository.observeTransactions(),
        cardRepository.observeCardEmiPlans(),
        prefs.cardVisualStyles,
        message
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        CreditCardsUiState(
            cards = values[0] as List<CreditCardEntity>,
            accounts = values[1] as List<AccountEntity>,
            allStatements = values[2] as List<CardStatementEntity>,
            unpaidStatements = values[3] as List<CardStatementEntity>,
            transactions = values[4] as List<TransactionEntity>,
            cardEmiPlans = values[5] as List<CardEmiPlanEntity>,
            visualStyles = values[6] as List<CardVisualStyle>,
            message = values[7] as String?
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CreditCardsUiState())

    fun addCreditCard(
        bankName: String,
        nickname: String,
        maskedNumber: String,
        limitRaw: String,
        outstandingRaw: String,
        billingDay: Int,
        dueDay: Int,
        themeId: String = "AUTO",
        networkId: String = "AUTO"
    ) {
        val limit = MoneyFormatter.parseToPaise(limitRaw)
        if (nickname.isBlank() || limit == null || limit <= 0L) {
            message.value = "Enter valid card nickname and credit limit"
            return
        }
        val outstanding = MoneyFormatter.parseToPaise(outstandingRaw.ifBlank { "0" }) ?: 0L
        viewModelScope.launch {
            runCatching {
                val created = cardRepository.addCard(
                    bankName = bankName.ifBlank { "Bank" },
                    nickname = nickname,
                    maskedNumber = maskedNumber,
                    creditLimitPaise = limit,
                    billingCycleDay = billingDay,
                    dueDayOfMonth = dueDay,
                    initialOutstandingPaise = outstanding
                )
                if (themeId != "AUTO" || networkId != "AUTO") {
                    prefs.setCardVisualStyle(created.id, themeId, networkId)
                }
                created
            }.onSuccess {
                message.value = "Credit card '${it.nickname}' added"
            }.onFailure {
                message.value = it.message ?: "Failed to add credit card"
            }
        }
    }

    fun updateCreditCard(
        cardId: String,
        bankName: String,
        nickname: String,
        maskedNumber: String,
        limitRaw: String,
        billingDay: Int,
        dueDay: Int,
        themeId: String,
        networkId: String
    ) {
        val limit = MoneyFormatter.parseToPaise(limitRaw)
        if (nickname.isBlank() || limit == null || limit <= 0L) {
            message.value = "Enter valid card nickname and credit limit"
            return
        }
        viewModelScope.launch {
            runCatching {
                cardRepository.updateCardDetails(
                    cardId = cardId,
                    bankName = bankName,
                    nickname = nickname,
                    maskedNumber = maskedNumber,
                    creditLimitPaise = limit,
                    billingCycleDay = billingDay,
                    dueDayOfMonth = dueDay
                )
                prefs.setCardVisualStyle(cardId, themeId, networkId)
            }.onSuccess {
                message.value = "Updated $nickname"
            }.onFailure {
                message.value = it.message ?: "Failed to update credit card"
            }
        }
    }

    fun setCardStyle(cardId: String, themeId: String, networkId: String) {
        prefs.setCardVisualStyle(cardId, themeId, networkId)
        message.value = "Card design updated"
    }

    fun payCardBill(
        card: CreditCardEntity,
        sourceAccountId: String,
        amountRaw: String,
        statementId: String? = null
    ) {
        val amountPaise = MoneyFormatter.parseToPaise(amountRaw)
        if (sourceAccountId.isBlank()) {
            message.value = "Select a bank account to pay from"
            return
        }
        if (amountPaise == null || amountPaise <= 0L) {
            message.value = "Enter a valid payment amount"
            return
        }
        viewModelScope.launch {
            runCatching {
                cardRepository.recordCardPayment(
                    creditCardId = card.id,
                    sourceAccountId = sourceAccountId,
                    amountPaise = amountPaise,
                    statementId = statementId
                )
            }.onSuccess {
                message.value = "Paid ${MoneyFormatter.formatInr(amountPaise)} toward ${card.nickname}"
            }.onFailure {
                message.value = it.message ?: "Failed to record card payment"
            }
        }
    }

    fun payAllDueCardsTogether(
        sourceAccountId: String,
        unpaidStatements: List<CardStatementEntity>,
        cards: List<CreditCardEntity>
    ) {
        if (sourceAccountId.isBlank()) {
            message.value = "Add or select an active bank account to pay all cards"
            return
        }
        viewModelScope.launch {
            runCatching {
                var paidCount = 0
                var totalPaidPaise = 0L
                for (card in cards) {
                    val activeStmt = unpaidStatements
                        .filter { it.creditCardId == card.id && !it.isReconciled && it.totalDuePaise > it.paidAmountPaise }
                        .minByOrNull { it.dueDateEpochMillis }
                    val payAmount = when {
                        activeStmt != null -> (activeStmt.totalDuePaise - activeStmt.paidAmountPaise).coerceAtLeast(0L)
                        card.outstandingPaise > 0L -> card.outstandingPaise
                        else -> 0L
                    }
                    if (payAmount > 0L) {
                        cardRepository.recordCardPayment(
                            creditCardId = card.id,
                            sourceAccountId = sourceAccountId,
                            amountPaise = payAmount,
                            statementId = activeStmt?.id
                        )
                        paidCount++
                        totalPaidPaise += payAmount
                    }
                }
                paidCount to totalPaidPaise
            }.onSuccess { (count, total) ->
                message.value = if (count > 0) {
                    "Paid ${MoneyFormatter.formatInr(total)} across $count cards"
                } else {
                    "All credit cards are already settled"
                }
            }.onFailure {
                message.value = it.message ?: "Batch card payment failed"
            }
        }
    }

    fun addCardPurchase(
        card: CreditCardEntity,
        amountRaw: String,
        merchant: String,
        category: String,
        description: String
    ) {
        val amount = MoneyFormatter.parseToPaise(amountRaw)
        if (amount == null || amount <= 0L) {
            message.value = "Enter a valid purchase amount"
            return
        }
        viewModelScope.launch {
            runCatching {
                cardRepository.recordCardPurchase(
                    creditCardId = card.id,
                    amountPaise = amount,
                    categoryName = category.ifBlank { "Shopping" },
                    merchant = merchant.ifBlank { "Card Spend" },
                    description = description
                )
            }.onSuccess {
                message.value = "Added ${MoneyFormatter.formatInr(amount)} spend on ${card.nickname}"
            }.onFailure {
                message.value = it.message ?: "Failed to add card spend"
            }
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

    fun editTransaction(
        txn: TransactionEntity,
        rawAmount: String,
        categoryName: String,
        merchant: String,
        description: String,
        referenceNumber: String,
        dateText: String
    ) {
        val newAmount = MoneyFormatter.parseToPaise(rawAmount) ?: run {
            message.value = "Invalid amount"
            return
        }
        val parsedDate = DateTimeUtils.parseDisplayDate(dateText)?.let { DateTimeUtils.toStartOfDayEpochMillis(it) }
            ?: txn.effectiveAt
        viewModelScope.launch {
            runCatching {
                ledgerRepository.editTransaction(
                    originalId = txn.id,
                    newAmountPaise = newAmount,
                    newType = txn.type,
                    newSourceAccountId = txn.sourceAccountId,
                    newDestinationAccountId = txn.destinationAccountId,
                    newCreditCardId = txn.creditCardId,
                    newCategoryName = categoryName,
                    newMerchant = merchant,
                    newDescription = description,
                    newReferenceNumber = referenceNumber,
                    newEffectiveAtMillis = parsedDate
                )
            }.onSuccess {
                message.value = "Transaction updated with balanced adjustment"
            }.onFailure {
                message.value = it.message ?: "Failed to edit transaction"
            }
        }
    }

    fun verifyTransaction(txnId: String) {
        viewModelScope.launch {
            ledgerRepository.verifyTransaction(txnId)
            message.value = "Transaction marked verified"
        }
    }

    fun deleteTransaction(txnId: String) {
        viewModelScope.launch {
            runCatching {
                ledgerRepository.deleteTransaction(txnId, "Deleted from Credit Cards")
            }.onSuccess {
                message.value = "Transaction deleted permanently"
            }.onFailure {
                message.value = it.message ?: "Failed to delete transaction"
            }
        }
    }

    fun clearMessage() {
        message.value = null
    }
}
