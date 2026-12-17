package com.hisab360.app.feature.reports

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.data.repository.LedgerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.YearMonth
import javax.inject.Inject

data class ReportsUiState(
    val selectedMonth: YearMonth = DateTimeUtils.currentYearMonthIst(),
    val accountFilterId: String? = null,
    val accounts: List<AccountEntity> = emptyList(),
    val snapshot: FinancialReportSnapshot? = null,
    val exportStatus: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val reportsRepository: ReportsRepository,
    private val ledgerRepository: LedgerRepository,
    private val exporter: ReportExporter
) : ViewModel() {

    private val selectedMonth = MutableStateFlow(DateTimeUtils.currentYearMonthIst())
    private val accountFilterId = MutableStateFlow<String?>(null)
    private val exportStatus = MutableStateFlow<String?>(null)

    private val reportFlow = combine(selectedMonth, accountFilterId) { m, acc -> m to acc }
        .flatMapLatest { (m, acc) -> reportsRepository.observeReport(m, acc) }

    val uiState: StateFlow<ReportsUiState> = combine(
        selectedMonth,
        accountFilterId,
        ledgerRepository.observeAccounts(),
        reportFlow,
        exportStatus
    ) { m, accId, accounts, snap, status ->
        ReportsUiState(
            selectedMonth = m,
            accountFilterId = accId,
            accounts = accounts,
            snapshot = snap,
            exportStatus = status
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReportsUiState())

    fun previousMonth() {
        selectedMonth.value = selectedMonth.value.minusMonths(1)
    }

    fun nextMonth() {
        selectedMonth.value = selectedMonth.value.plusMonths(1)
    }

    fun selectAccount(accountId: String?) {
        accountFilterId.value = accountId
    }

    fun exportAndShare(context: Context, format: String) {
        val snap = uiState.value.snapshot ?: return
        viewModelScope.launch {
            runCatching {
                val file: File = when (format) {
                    "CSV" -> exporter.exportCsv(snap)
                    "XLSX" -> exporter.exportXlsx(snap)
                    else -> exporter.exportPdf(snap)
                }
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val mime = when (format) {
                    "CSV" -> "text/csv"
                    "XLSX" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    else -> "application/pdf"
                }
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Export Hisab 360 $format Report"))
                file.name
            }.onSuccess { name ->
                exportStatus.value = "Generated $name"
            }.onFailure { err ->
                exportStatus.value = "Export failed: ${err.message}"
            }
        }
    }

    fun clearStatus() {
        exportStatus.value = null
    }
}
