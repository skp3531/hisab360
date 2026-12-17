package com.hisab360.app.feature.transactions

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.feature.dashboard.TransactionRowCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityScreen(
    onOpenStatementImport: () -> Unit,
    viewModel: ActivityViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var inspectedTxn by remember { mutableStateOf<TransactionEntity?>(null) }
    var editingTxn by remember { mutableStateOf<TransactionEntity?>(null) }
    var reversalReason by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::onSearchChange,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text("Search merchant, category, UTR...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenStatementImport,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null)
                    Spacer(Modifier.height(4.dp))
                    Text("Import Statement")
                }
                OutlinedButton(
                    onClick = viewModel::scanRecentSms,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Sms, contentDescription = null)
                    Text(" Scan SMS")
                }
            }
        }

        item {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = !state.onlyPendingReview && state.typeFilter == null,
                    onClick = {
                        viewModel.onPendingOnlyToggle(false)
                        viewModel.onTypeFilterChange(null)
                    },
                    label = { Text("All") }
                )
                FilterChip(
                    selected = state.onlyPendingReview,
                    onClick = { viewModel.onPendingOnlyToggle(!state.onlyPendingReview) },
                    label = { Text("Needs Review (${state.pendingReviewCount})") }
                )
                listOf(
                    TransactionType.EXPENSE to "Expense",
                    TransactionType.INCOME to "Income",
                    TransactionType.TRANSFER to "Transfer",
                    TransactionType.CREDIT_CARD_PURCHASE to "Card Spend",
                    TransactionType.LOAN_PAYMENT to "EMI"
                ).forEach { (type, label) ->
                    FilterChip(
                        selected = state.typeFilter == type,
                        onClick = {
                            viewModel.onTypeFilterChange(if (state.typeFilter == type) null else type)
                        },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (state.statusMessage != null) {
            item {
                HisabCard {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(state.statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::clearMessage) { Text("OK") }
                    }
                }
            }
        }

        if (state.transactions.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No matching transactions",
                        subtitle = "Try clearing filters or import a bank statement.",
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong
                    )
                }
            }
        } else {
            items(state.transactions, key = { it.id }) { txn ->
                TransactionRowCard(txn = txn, onClick = {
                    reversalReason = ""
                    inspectedTxn = txn
                })
            }
        }
    }

    inspectedTxn?.let { txn ->
        AlertDialog(
            onDismissRequest = { inspectedTxn = null },
            title = { Text(txn.merchant.ifBlank { txn.categoryName }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Amount: ${MoneyFormatter.formatInr(txn.amountPaise)}")
                    Text("Type: ${txn.type.name}")
                    Text("Date: ${DateTimeUtils.formatDate(txn.effectiveAt)}")
                    Text("Method: ${txn.paymentMethod.name}")
                    val origin = if (txn.isDemoData) "Demo Dataset" else txn.captureSource.name
                    Text("Source: $origin")
                    Text("Status: ${txn.verificationStatus.name}")
                    if (txn.referenceNumber.isNotBlank()) Text("Reference: ${txn.referenceNumber}")
                    if (txn.description.isNotBlank()) Text("Note: ${txn.description}")

                    if (txn.verificationStatus != VerificationStatus.REVERSED && txn.reversedTransactionId == null) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                editingTxn = txn
                                inspectedTxn = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Edit Transaction")
                        }
                        OutlinedTextField(
                            value = reversalReason,
                            onValueChange = { reversalReason = it },
                            label = { Text("Reversal reason (if reversing)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                if (txn.verificationStatus == VerificationStatus.PENDING_REVIEW) {
                    Button(onClick = {
                        viewModel.verifyTransaction(txn.id)
                        inspectedTxn = null
                    }) {
                        Text("Verify")
                    }
                } else if (txn.verificationStatus != VerificationStatus.REVERSED && txn.reversedTransactionId == null) {
                    Button(onClick = {
                        viewModel.reverseTransaction(txn.id, reversalReason)
                        inspectedTxn = null
                    }) {
                        Text("Reverse Entry")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedTxn = null }) { Text("Close") }
            }
        )
    }

    editingTxn?.let { txn ->
        var amount by remember(txn.id) { mutableStateOf(MoneyFormatter.paiseToPlainDecimal(txn.amountPaise)) }
        var category by remember(txn.id) { mutableStateOf(txn.categoryName) }
        var merchant by remember(txn.id) { mutableStateOf(txn.merchant) }
        var description by remember(txn.id) { mutableStateOf(txn.description) }
        var ref by remember(txn.id) { mutableStateOf(txn.referenceNumber) }
        var dateText by remember(txn.id) { mutableStateOf(DateTimeUtils.formatDate(txn.effectiveAt)) }

        AlertDialog(
            onDismissRequest = { editingTxn = null },
            title = { Text("Edit Transaction") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true)
                    OutlinedTextField(value = merchant, onValueChange = { merchant = it }, label = { Text("Merchant") }, singleLine = true)
                    OutlinedTextField(value = dateText, onValueChange = { dateText = it }, label = { Text("Date (DD/MM/YYYY)") }, singleLine = true)
                    OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("Reference / UTR") }, singleLine = true)
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Notes") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.editTransaction(txn, amount, category, merchant, description, ref, dateText)
                    editingTxn = null
                }) { Text("Save Changes") }
            },
            dismissButton = {
                TextButton(onClick = { editingTxn = null }) { Text("Cancel") }
            }
        )
    }
}
