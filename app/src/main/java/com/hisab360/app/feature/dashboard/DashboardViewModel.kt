package com.hisab360.app.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.CardStatementEntity
import com.hisab360.app.core.database.entity.CategoryEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.database.entity.LoanInstallmentEntity
import com.hisab360.app.core.database.entity.PaymentAppEntity
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.network.NetworkMonitor
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.sync.AutoSyncManager
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.data.repository.CreditCardRepository
import com.hisab360.app.data.repository.DashboardSummary
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.data.repository.LoanRepository
import com.hisab360.app.data.repository.RecurringRepository
import com.hisab360.app.domain.validation.TransactionValidator
import com.hisab360.app.domain.validation.ValidationResult
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.feature.gmail.GmailStatementImporter
import com.hisab360.app.feature.reports.CategorySpendItem
import com.hisab360.app.feature.sms.SmsInboxScanner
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
import kotlin.math.roundToInt

data class DashboardUiState(
    val selectedMonth: YearMonth = DateTimeUtils.currentYearMonthIst(),
    val selectedAccountId: String? = null,
    val summary: DashboardSummary = DashboardSummary(),
    val accounts: List<AccountEntity> = emptyList(),
    val cards: List<CreditCardEntity> = emptyList(),
    val loans: List<LoanEntity> = emptyList(),
    val upiApps: List<PaymentAppEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val upcomingInstallments: List<LoanInstallmentEntity> = emptyList(),
    val unpaidStatements: List<CardStatementEntity> = emptyList(),
    val recentTransactions: List<TransactionEntity> = emptyList(),
    val topCategories: List<CategorySpendItem> = emptyList(),
    val isOnline: Boolean = true,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val loanRepository: LoanRepository,
    private val cardRepository: CreditCardRepository,
    private val recurringRepository: RecurringRepository,
    private val smsInboxScanner: SmsInboxScanner,
    private val gmailImporter: GmailStatementImporter,
    private val autoSyncManager: AutoSyncManager,
    private val prefs: SecurityPreferences,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    init {
        viewModelScope.launch {
            runCatching {
                ledgerRepository.ensureBootstrapped()
                val notes = mutableListOf<String>()

                val recurringPosted = recurringRepository.processDueRecurringTransactions()
                if (recurringPosted > 0) {
                    notes += if (recurringPosted == 1) "1 recurring entry auto-posted" else "$recurringPosted recurring entries auto-posted"
                }

                if (prefs.smsConsentGranted.value && smsInboxScanner.hasSmsPermission()) {
                    val smsRes = smsInboxScanner.scanRecentBankSms(daysBack = 7)
                    if (smsRes.autoAddedCount > 0) {
                        notes += "${smsRes.autoAddedCount} SMS txn(s) auto-added"
                    } else if (smsRes.importedForReviewCount > 0) {
                        notes += "${smsRes.importedForReviewCount} SMS awaiting review"
                    }
                }

                val nowMs = DateTimeUtils.nowEpochMillis()
                val gmailStale = nowMs - prefs.getLastGmailSyncTimestamp() >= 12L * 3600_000L
                if (prefs.gmailAutoImportEnabled.value && prefs.hasGmailCredentials() && gmailStale && networkMonitor.isOnline.value) {
                    val gmailRes = gmailImporter.syncMonthlyStatementsNow()
                    if (gmailRes.statementsImported > 0) {
                        notes += "${gmailRes.statementsImported} Gmail card statement(s) imported"
                    }
                }

                autoSyncManager.triggerImmediateSyncIfSignedIn()
                if (notes.isNotEmpty()) {
                    feedbackMessage.value = notes.joinToString(" • ")
                }
            }
        }
    }

    private val selectedMonth = MutableStateFlow(DateTimeUtils.currentYearMonthIst())
    private val selectedAccountId = MutableStateFlow<String?>(null)
    private val feedbackMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)

    private val summaryFlow = combine(selectedMonth, selectedAccountId) { month, accId ->
        month to accId
    }.flatMapLatest { (month, accId) ->
        ledgerRepository.observeDashboardSummary(month, accId)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        selectedMonth,
        selectedAccountId,
        summaryFlow,
        ledgerRepository.observeAccounts(),
        cardRepository.observeCards(),
        loanRepository.observeLoans(),
        ledgerRepository.observePaymentApps(),
        ledgerRepository.observeCategories(),
        loanRepository.observeUpcomingInstallments(),
        cardRepository.observeUnpaidStatements(),
        ledgerRepository.observeTransactions(),
        networkMonitor.isOnline,
        feedbackMessage,
        errorMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val accounts = values[3] as List<AccountEntity>
        @Suppress("UNCHECKED_CAST")
        val cards = values[4] as List<CreditCardEntity>
        @Suppress("UNCHECKED_CAST")
        val loans = values[5] as List<LoanEntity>
        @Suppress("UNCHECKED_CAST")
        val upiApps = values[6] as List<PaymentAppEntity>
        @Suppress("UNCHECKED_CAST")
        val categories = values[7] as List<CategoryEntity>
        @Suppress("UNCHECKED_CAST")
        val upcomingEmis = values[8] as List<LoanInstallmentEntity>
        @Suppress("UNCHECKED_CAST")
        val unpaidBills = values[9] as List<CardStatementEntity>
        @Suppress("UNCHECKED_CAST")
        val allTxns = values[10] as List<TransactionEntity>

        val accId = values[1] as String?
        val month = values[0] as YearMonth
        val (startMillis, endMillis) = DateTimeUtils.monthBounds(month)

        val filteredTxns = allTxns.filter { txn ->
            accId == null || txn.sourceAccountId == accId || txn.destinationAccountId == accId
        }
        val filteredRecent = filteredTxns.take(5)

        val monthSpendTxns = filteredTxns.filter { txn ->
            txn.effectiveAt in startMillis..endMillis &&
                txn.verificationStatus != VerificationStatus.REVERSED &&
                txn.reversedTransactionId == null &&
                (txn.type == TransactionType.EXPENSE || txn.type == TransactionType.CREDIT_CARD_PURCHASE)
        }
        val totalSpend = monthSpendTxns.sumOf { it.amountPaise }.coerceAtLeast(1L)
        val topCategories = monthSpendTxns
            .groupBy { it.categoryName.ifBlank { "Other" } }
            .map { (cat, rows) ->
                val catTotal = rows.sumOf { it.amountPaise }
                val pct = ((catTotal * 100.0) / totalSpend).roundToInt().coerceIn(0, 100)
                CategorySpendItem(
                    categoryName = cat,
                    totalPaise = catTotal,
                    percentage = pct
                )
            }
            .sortedByDescending { it.totalPaise }
            .take(4)

        DashboardUiState(
            selectedMonth = month,
            selectedAccountId = accId,
            summary = values[2] as DashboardSummary,
            accounts = accounts.filter { it.status == AccountStatus.ACTIVE },
            cards = cards,
            loans = loans,
            upiApps = upiApps,
            categories = categories,
            upcomingInstallments = upcomingEmis.take(5),
            unpaidStatements = unpaidBills.take(5),
            recentTransactions = filteredRecent,
            topCategories = topCategories,
            isOnline = values[11] as Boolean,
            feedbackMessage = values[12] as String?,
            errorMessage = values[13] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState()
    )

    fun previousMonth() {
        selectedMonth.value = selectedMonth.value.minusMonths(1)
    }

    fun nextMonth() {
        selectedMonth.value = selectedMonth.value.plusMonths(1)
    }

    fun selectAccountFilter(accountId: String?) {
        selectedAccountId.value = accountId
    }

    fun clearMessages() {
        feedbackMessage.value = null
        errorMessage.value = null
    }

    fun verifyTransaction(txnId: String) {
        viewModelScope.launch {
            ledgerRepository.verifyTransaction(txnId)
            feedbackMessage.value = "Transaction verified"
        }
    }

    fun deleteTransaction(txnId: String) {
        viewModelScope.launch {
            runCatching {
                ledgerRepository.deleteTransaction(txnId)
            }.onSuccess {
                feedbackMessage.value = "Transaction deleted"
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Unable to delete transaction"
            }
        }
    }

    fun editTransaction(
        original: TransactionEntity,
        rawAmount: String,
        categoryName: String,
        merchant: String,
        description: String,
        referenceNumber: String,
        dateRaw: String
    ) {
        val amountPaise = com.hisab360.app.core.utilities.MoneyFormatter.parseToPaise(rawAmount)
        val parsedDate = DateTimeUtils.parseDisplayDate(dateRaw)
        if (amountPaise == null || amountPaise <= 0L || parsedDate == null || categoryName.isBlank()) {
            errorMessage.value = "Enter valid amount, category, and DD/MM/YYYY date"
            return
        }
        viewModelScope.launch {
            runCatching {
                ledgerRepository.editTransaction(
                    originalId = original.id,
                    newAmountPaise = amountPaise,
                    newType = original.type,
                    newSourceAccountId = original.sourceAccountId,
                    newDestinationAccountId = original.destinationAccountId,
                    newCreditCardId = original.creditCardId,
                    newCategoryName = categoryName,
                    newMerchant = merchant,
                    newDescription = description,
                    newReferenceNumber = referenceNumber,
                    newEffectiveAtMillis = DateTimeUtils.toStartOfDayEpochMillis(parsedDate)
                )
            }.onSuccess {
                feedbackMessage.value = "Transaction updated with immutable ledger audit trail"
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Unable to edit transaction"
            }
        }
    }

    fun submitQuickTransaction(
        type: TransactionType,
        rawAmount: String,
        sourceAccountId: String?,
        destinationAccountId: String?,
        creditCardId: String?,
        loanId: String?,
        categoryName: String,
        merchant: String,
        description: String,
        paymentMethod: PaymentMethod,
        upiAppId: String?,
        referenceNumber: String,
        effectiveDateMillis: Long,
        repeatMonthly: Boolean = false,
        repeatDayOfMonth: Int = 1,
        onSuccess: () -> Unit
    ) {
        val (amountPaise, amountErr) = TransactionValidator.validateAmountInput(rawAmount)
        if (amountErr != null) {
            errorMessage.value = amountErr
            return
        }
        val validation = TransactionValidator.validateTransaction(
            type = type,
            amountPaise = amountPaise,
            sourceAccountId = sourceAccountId,
            destinationAccountId = destinationAccountId,
            creditCardId = creditCardId,
            loanId = loanId,
            categoryName = categoryName
        )
        if (validation is ValidationResult.Invalid) {
            errorMessage.value = validation.message
            return
        }

        viewModelScope.launch {
            runCatching {
                when (type) {
                    TransactionType.LOAN_PAYMENT -> {
                        loanRepository.recordEmiPayment(
                            loanId = loanId!!,
                            sourceAccountId = sourceAccountId!!,
                            amountPaise = amountPaise!!,
                            paymentDateMillis = effectiveDateMillis
                        )
                    }
                    TransactionType.CREDIT_CARD_PAYMENT -> {
                        cardRepository.recordCardPayment(
                            creditCardId = creditCardId!!,
                            sourceAccountId = sourceAccountId!!,
                            amountPaise = amountPaise!!,
                            paymentDateMillis = effectiveDateMillis
                        )
                    }
                    TransactionType.CREDIT_CARD_PURCHASE -> {
                        cardRepository.recordCardPurchase(
                            creditCardId = creditCardId!!,
                            amountPaise = amountPaise!!,
                            categoryName = categoryName,
                            merchant = merchant,
                            description = description,
                            effectiveAtMillis = effectiveDateMillis
                        )
                    }
                    else -> {
                        ledgerRepository.recordTransaction(
                            type = type,
                            amountPaise = amountPaise!!,
                            sourceAccountId = sourceAccountId,
                            destinationAccountId = destinationAccountId,
                            creditCardId = creditCardId,
                            loanId = loanId,
                            categoryName = categoryName,
                            merchant = merchant,
                            description = description,
                            effectiveAtMillis = effectiveDateMillis,
                            paymentMethod = paymentMethod,
                            upiAppId = upiAppId,
                            referenceNumber = referenceNumber
                        )
                    }
                }
                if (repeatMonthly && (type == TransactionType.EXPENSE || type == TransactionType.INCOME || type == TransactionType.CREDIT_CARD_PURCHASE)) {
                    recurringRepository.createMonthlyRecurring(
                        title = merchant.ifBlank { categoryName },
                        type = type,
                        amountPaise = amountPaise!!,
                        sourceAccountId = sourceAccountId,
                        destinationAccountId = destinationAccountId,
                        creditCardId = creditCardId,
                        categoryName = categoryName,
                        paymentMethod = paymentMethod,
                        dayOfMonth = repeatDayOfMonth,
                        startNextMonthFromDateMillis = effectiveDateMillis
                    )
                }
            }.onSuccess {
                feedbackMessage.value = if (repeatMonthly) {
                    "Entry posted & monthly recurring scheduled (Day $repeatDayOfMonth)"
                } else {
                    "Entry posted to ledger"
                }
                onSuccess()
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Failed to record transaction"
            }
        }
    }
}
