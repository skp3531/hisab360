package com.hisab360.app.feature.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.feature.sms.SmsInboxScanner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ActivityUiState(
    val searchQuery: String = "",
    val typeFilter: TransactionType? = null,
    val onlyPendingReview: Boolean = false,
    val transactions: List<TransactionEntity> = emptyList(),
    val accountNames: Map<String, String> = emptyMap(),
    val pendingReviewCount: Int = 0,
    val statusMessage: String? = null
)

@HiltViewModel
class ActivityViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val smsInboxScanner: SmsInboxScanner,
    private val prefs: SecurityPreferences
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val typeFilter = MutableStateFlow<TransactionType?>(null)
    private val onlyPendingReview = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ActivityUiState> = combine(
        ledgerRepository.observeTransactions(),
        ledgerRepository.observeAccounts(),
        searchQuery,
        typeFilter,
        onlyPendingReview,
        statusMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allTxns = values[0] as List<TransactionEntity>
        @Suppress("UNCHECKED_CAST")
        val accounts = values[1] as List<com.hisab360.app.core.database.entity.AccountEntity>
        val query = values[2] as String
        val type = values[3] as TransactionType?
        val pendingOnly = values[4] as Boolean
        val msg = values[5] as String?

        val q = query.trim().lowercase()
        val filtered = allTxns.filter { txn ->
            val matchesQuery = q.isEmpty() ||
                txn.merchant.lowercase().contains(q) ||
                txn.categoryName.lowercase().contains(q) ||
                txn.description.lowercase().contains(q) ||
                txn.referenceNumber.lowercase().contains(q)
            val matchesType = type == null || txn.type == type
            val matchesPending = !pendingOnly || txn.verificationStatus == VerificationStatus.PENDING_REVIEW
            matchesQuery && matchesType && matchesPending
        }
        ActivityUiState(
            searchQuery = query,
            typeFilter = type,
            onlyPendingReview = pendingOnly,
            transactions = filtered,
            accountNames = accounts.associate { it.id to it.name },
            pendingReviewCount = allTxns.count { it.verificationStatus == VerificationStatus.PENDING_REVIEW },
            statusMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActivityUiState())

    fun onSearchChange(value: String) {
        searchQuery.value = value
    }

    fun onTypeFilterChange(type: TransactionType?) {
        typeFilter.value = type
    }

    fun onPendingOnlyToggle(enabled: Boolean) {
        onlyPendingReview.value = enabled
    }

    fun verifyTransaction(txnId: String) {
        viewModelScope.launch {
            ledgerRepository.verifyTransaction(txnId)
            statusMessage.value = "Transaction verified"
        }
    }

    fun approveAllPendingTransactions() {
        viewModelScope.launch {
            val count = ledgerRepository.verifyAllPendingTransactions()
            statusMessage.value = if (count > 0) {
                "Approved $count pending transaction(s)"
            } else {
                "No pending transactions to approve"
            }
        }
    }

    fun deleteTransaction(txnId: String) {
        viewModelScope.launch {
            runCatching {
                ledgerRepository.deleteTransaction(txnId)
            }.onSuccess {
                statusMessage.value = "Transaction deleted"
            }.onFailure {
                statusMessage.value = it.message ?: "Unable to delete transaction"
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
        val amountPaise = MoneyFormatter.parseToPaise(rawAmount)
        val parsedDate = DateTimeUtils.parseDisplayDate(dateRaw)
        if (amountPaise == null || amountPaise <= 0L) {
            statusMessage.value = "Enter a valid positive amount"
            return
        }
        if (parsedDate == null) {
            statusMessage.value = "Enter a valid date as DD/MM/YYYY"
            return
        }
        if (categoryName.isBlank()) {
            statusMessage.value = "Category cannot be empty"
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
                statusMessage.value = "Transaction updated with immutable ledger audit trail"
            }.onFailure {
                statusMessage.value = it.message ?: "Unable to edit transaction"
            }
        }
    }

    fun hasSmsPermission(): Boolean = smsInboxScanner.hasSmsPermission()

    fun enableConsentAndScanSms() {
        prefs.setSmsConsentGranted(true)
        scanRecentSms()
    }

    fun scanRecentSms() {
        viewModelScope.launch {
            if (!smsInboxScanner.hasSmsPermission()) {
                statusMessage.value = "Grant SMS permissions to check and add bank SMS transactions."
                return@launch
            }
            if (!prefs.smsConsentGranted.value) {
                prefs.setSmsConsentGranted(true)
            }
            runCatching {
                smsInboxScanner.scanRecentBankSms()
            }.onSuccess { result ->
                statusMessage.value = buildString {
                    append("Checked ${result.scannedCount} SMS: ")
                    append("${result.autoAddedCount} auto-added")
                    if (result.importedForReviewCount > 0) append(", ${result.importedForReviewCount} pending review")
                    append(", ${result.skippedDuplicatesCount} duplicates skipped.")
                }
            }.onFailure { err ->
                statusMessage.value = err.message ?: "Unable to scan SMS messages"
            }
        }
    }

    fun clearMessage() {
        statusMessage.value = null
    }
}
