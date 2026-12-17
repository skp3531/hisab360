package com.hisab360.app.feature.importstatement

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.ImportBatchEntity
import com.hisab360.app.data.repository.CreditCardRepository
import com.hisab360.app.data.repository.LedgerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class StatementImportUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val cards: List<CreditCardEntity> = emptyList(),
    val pastBatches: List<ImportBatchEntity> = emptyList(),
    val selectedAccountId: String? = null,
    val selectedCardId: String? = null,
    val fileName: String = "",
    val parsedTable: ParsedStatementTable? = null,
    val mapping: ColumnMapping = ColumnMapping(),
    val stagedRows: List<StagedImportRow> = emptyList(),
    val needsPdfPassword: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

@HiltViewModel
class StatementImportViewModel @Inject constructor(
    private val importRepository: StatementImportRepository,
    private val ledgerRepository: LedgerRepository,
    private val cardRepository: CreditCardRepository
) : ViewModel() {

    private var cachedFileBytes: ByteArray? = null
    private val localState = MutableStateFlow(StatementImportUiState())

    val uiState: StateFlow<StatementImportUiState> = combine(
        localState,
        ledgerRepository.observeActiveAccounts(),
        cardRepository.observeCards(),
        importRepository.observeBatches()
    ) { state, accounts, cards, batches ->
        state.copy(
            accounts = accounts,
            cards = cards,
            pastBatches = batches,
            selectedAccountId = state.selectedAccountId ?: if (state.selectedCardId == null) accounts.firstOrNull()?.id else null
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatementImportUiState())

    fun selectAccount(accountId: String) {
        localState.value = localState.value.copy(selectedAccountId = accountId, selectedCardId = null)
        recalculateStaging()
    }

    fun selectCard(cardId: String) {
        localState.value = localState.value.copy(selectedCardId = cardId, selectedAccountId = null)
        recalculateStaging()
    }

    fun loadFileFromUri(context: Context, uri: Uri, pdfPassword: String? = null) {
        viewModelScope.launch {
            localState.value = localState.value.copy(isLoading = true, errorMessage = null, successMessage = null)
            val fileName = resolveFileName(context, uri)
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes == null || bytes.isEmpty()) {
                localState.value = localState.value.copy(isLoading = false, errorMessage = "Unable to read selected file.")
                return@launch
            }
            cachedFileBytes = bytes
            parseBytes(fileName, bytes, pdfPassword)
        }
    }

    fun retryPdfWithPassword(password: String) {
        val bytes = cachedFileBytes ?: return
        viewModelScope.launch {
            parseBytes(localState.value.fileName, bytes, password)
        }
    }

    fun dismissPasswordPrompt() {
        localState.value = localState.value.copy(needsPdfPassword = false)
    }

    private suspend fun parseBytes(fileName: String, bytes: ByteArray, pdfPassword: String?) {
        val lower = fileName.lowercase()
        val outcome = withContext(Dispatchers.Default) {
            when {
                lower.endsWith(".xlsx") -> StatementParser.parseXlsx(bytes)
                lower.endsWith(".pdf") -> StatementParser.parsePdf(bytes, pdfPassword)
                else -> StatementParser.parseCsv(bytes.inputStream())
            }
        }

        when (outcome) {
            is StatementParseOutcome.Success -> {
                val table = outcome.table
                val staged = importRepository.stageRowsForReview(
                    table = table,
                    mapping = table.suggestedMapping,
                    targetAccountId = localState.value.selectedAccountId,
                    targetCreditCardId = localState.value.selectedCardId
                )
                localState.value = localState.value.copy(
                    fileName = fileName,
                    parsedTable = table,
                    mapping = table.suggestedMapping,
                    stagedRows = staged,
                    needsPdfPassword = false,
                    isLoading = false,
                    errorMessage = if (staged.isEmpty()) "No valid dated transaction rows found in file." else null
                )
            }
            StatementParseOutcome.PasswordRequired -> {
                localState.value = localState.value.copy(
                    fileName = fileName,
                    needsPdfPassword = true,
                    isLoading = false,
                    errorMessage = null
                )
            }
            StatementParseOutcome.InvalidPassword -> {
                localState.value = localState.value.copy(
                    fileName = fileName,
                    needsPdfPassword = true,
                    isLoading = false,
                    errorMessage = "Incorrect PDF password. Please try again."
                )
            }
            is StatementParseOutcome.ScannedPdfUnsupported -> {
                localState.value = localState.value.copy(
                    fileName = fileName,
                    needsPdfPassword = false,
                    isLoading = false,
                    parsedTable = null,
                    stagedRows = emptyList(),
                    errorMessage = outcome.reason
                )
            }
            is StatementParseOutcome.Error -> {
                localState.value = localState.value.copy(
                    fileName = fileName,
                    needsPdfPassword = false,
                    isLoading = false,
                    errorMessage = outcome.message
                )
            }
        }
    }

    fun updateMapping(newMapping: ColumnMapping) {
        localState.value = localState.value.copy(mapping = newMapping)
        recalculateStaging()
    }

    private fun recalculateStaging() {
        val table = localState.value.parsedTable ?: return
        viewModelScope.launch {
            val staged = importRepository.stageRowsForReview(
                table = table,
                mapping = localState.value.mapping,
                targetAccountId = localState.value.selectedAccountId,
                targetCreditCardId = localState.value.selectedCardId
            )
            localState.value = localState.value.copy(stagedRows = staged)
        }
    }

    fun toggleRowSelection(rowIndex: Int) {
        val updated = localState.value.stagedRows.map { item ->
            if (item.normalized.rowIndex == rowIndex) item.copy(selectedForImport = !item.selectedForImport)
            else item
        }
        localState.value = localState.value.copy(stagedRows = updated)
    }

    fun confirmImport() {
        val state = uiState.value
        val table = state.parsedTable ?: return
        if (state.selectedAccountId == null && state.selectedCardId == null) {
            localState.value = localState.value.copy(errorMessage = "Select a target account or credit card first.")
            return
        }
        viewModelScope.launch {
            localState.value = localState.value.copy(isLoading = true)
            runCatching {
                importRepository.commitImport(
                    fileName = state.fileName,
                    format = table.format,
                    bankPreset = table.bankPreset,
                    targetAccountId = state.selectedAccountId,
                    targetCreditCardId = state.selectedCardId,
                    stagedRows = state.stagedRows
                )
            }.onSuccess { summary ->
                localState.value = localState.value.copy(
                    isLoading = false,
                    parsedTable = null,
                    stagedRows = emptyList(),
                    successMessage = "Imported ${summary.importedCount} rows (${summary.duplicateCount} duplicates skipped, ${summary.skippedCount} skipped)."
                )
            }.onFailure { err ->
                localState.value = localState.value.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Import failed"
                )
            }
        }
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && idx >= 0) {
                return cursor.getString(idx) ?: "statement.csv"
            }
        }
        return uri.lastPathSegment ?: "statement.csv"
    }
}
