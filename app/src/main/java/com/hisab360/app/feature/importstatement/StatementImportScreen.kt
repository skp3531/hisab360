package com.hisab360.app.feature.importstatement

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisab360.app.core.designsystem.ExpenseRed
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.IncomeGreen
import com.hisab360.app.core.designsystem.LoadingStateView
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.designsystem.StatusBadge
import com.hisab360.app.core.designsystem.WarningAmberBg
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.domain.accounting.DuplicateConfidence

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatementImportScreen(
    onBack: () -> Unit,
    initialUri: android.net.Uri? = null,
    onConsumeInitialUri: () -> Unit = {},
    onOpenGmailSync: () -> Unit = {},
    viewModel: StatementImportViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(initialUri) {
        if (initialUri != null) {
            viewModel.loadFileFromUri(context, initialUri)
            onConsumeInitialUri()
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadFileFromUri(context, uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import Bank Statement") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                HisabCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("1. Target Account or Credit Card", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.accounts.forEach { acc ->
                                FilterChip(
                                    selected = state.selectedAccountId == acc.id,
                                    onClick = { viewModel.selectAccount(acc.id) },
                                    label = { Text(acc.name) }
                                )
                            }
                            state.cards.forEach { card ->
                                FilterChip(
                                    selected = state.selectedCardId == card.id,
                                    onClick = { viewModel.selectCard(card.id) },
                                    label = { Text("Card: ${card.nickname}") }
                                )
                            }
                        }
                        Button(
                            onClick = {
                                filePicker.launch(
                                    arrayOf(
                                        "text/csv",
                                        "text/comma-separated-values",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        "application/pdf",
                                        "*/*"
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null)
                            Spacer(Modifier.height(4.dp))
                            Text(" Choose CSV, XLSX, or Text PDF")
                        }
                        OutlinedButton(
                            onClick = onOpenGmailSync,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.MarkEmailRead, contentDescription = null)
                            Spacer(Modifier.height(4.dp))
                            Text(" Auto-Import Card Statements from Gmail")
                        }
                    }
                }
            }

            if (state.isLoading) {
                item { LoadingStateView() }
            }

            if (state.errorMessage != null) {
                item {
                    HisabCard {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            color = ExpenseRed,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (state.successMessage != null) {
                item {
                    HisabCard {
                        Text(
                            text = state.successMessage.orEmpty(),
                            color = IncomeGreen,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (state.parsedTable != null && state.stagedRows.isNotEmpty()) {
                val table = state.parsedTable!!
                item {
                    HisabCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("2. Review Parsed Statement (${table.bankPreset})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("File: ${state.fileName} • ${state.stagedRows.size} normalized rows", style = MaterialTheme.typography.bodySmall)
                            Text(
                                "Columns detected: Date=${table.headers.getOrNull(state.mapping.dateCol)}, Narration=${table.headers.getOrNull(state.mapping.narrationCol)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val selectedCount = state.stagedRows.count { it.selectedForImport }
                            Button(
                                onClick = viewModel::confirmImport,
                                enabled = selectedCount > 0,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Confirm & Import ($selectedCount selected)")
                            }
                        }
                    }
                }

                items(state.stagedRows, key = { it.normalized.rowIndex }) { item ->
                    val r = item.normalized
                    HisabCard {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = item.selectedForImport,
                                onCheckedChange = { viewModel.toggleRowSelection(r.rowIndex) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.narration, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                                Text(
                                    "${DateTimeUtils.formatDate(r.date)} • ${item.categoryOverride}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (item.duplicateAssessment.confidence != DuplicateConfidence.NONE) {
                                    StatusBadge(
                                        label = item.duplicateAssessment.confidence.name.replace('_', ' '),
                                        containerColor = WarningAmberBg,
                                        contentColor = Color(0xFF92400E)
                                    )
                                }
                            }
                            Text(
                                text = MoneyFormatter.formatInr(r.amountPaise, showPlusSign = r.isCredit),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (r.isCredit) IncomeGreen else ExpenseRed
                            )
                        }
                    }
                }
            }

            if (state.pastBatches.isNotEmpty()) {
                item { SectionHeader(title = "Import History") }
                items(state.pastBatches, key = { it.id }) { batch ->
                    HisabCard {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(batch.fileName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${batch.fileFormat.name} (${batch.bankParserKey}) • ${DateTimeUtils.formatDate(batch.createdAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "Imported ${batch.importedRows} / ${batch.totalRows} • Duplicates: ${batch.duplicateRows}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.needsPdfPassword) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = viewModel::dismissPasswordPrompt,
            title = { Text("Password-Protected PDF") },
            text = {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Enter PDF Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.retryPdfWithPassword(password) }) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPasswordPrompt) { Text("Cancel") }
            }
        )
    }
}
