package com.hisab360.app.feature.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.TransactionEntity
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
    val pendingReviewCount: Int = 0,
    val statusMessage: String? = null
)

@HiltViewModel
class ActivityViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val smsInboxScanner: SmsInboxScanner
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val typeFilter = MutableStateFlow<TransactionType?>(null)
    private val onlyPendingReview = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ActivityUiState> = combine(
        ledgerRepository.observeTransactions(),
        searchQuery,
        typeFilter,
        onlyPendingReview,
        statusMessage
    ) { allTxns, query, type, pendingOnly, msg ->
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

    fun reverseTransaction(txnId: String, reason: String) {
        viewModelScope.launch {
            runCatching {
                ledgerRepository.reverseTransaction(txnId, reason)
            }.onSuccess {
                statusMessage.value = "Auditable reversal entry posted"
            }.onFailure {
                statusMessage.value = it.message ?: "Unable to reverse transaction"
            }
        }
    }

    fun scanRecentSms() {
        viewModelScope.launch {
            if (!smsInboxScanner.hasSmsPermission()) {
                statusMessage.value = "Enable SMS consent & permissions in Settings -> SMS Detection first."
                return@launch
            }
            val result = smsInboxScanner.scanRecentBankSms()
            statusMessage.value = "Scanned ${result.scannedCount} SMS: ${result.importedForReviewCount} added for review, ${result.skippedDuplicatesCount} duplicates skipped."
        }
    }

    fun clearMessage() {
        statusMessage.value = null
    }
}
