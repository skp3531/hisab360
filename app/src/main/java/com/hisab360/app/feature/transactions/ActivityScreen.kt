package com.hisab360.app.feature.transactions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.designsystem.AppHeader
import com.hisab360.app.core.designsystem.ConfirmationDialog
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.feature.dashboard.TransactionRowCard
import java.time.YearMonth

@Composable
fun ActivityScreen(
    onOpenStatementImport: () -> Unit,
    viewModel: ActivityViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var inspectedTxn by remember { mutableStateOf<TransactionEntity?>(null) }
    var editingTxn by remember { mutableStateOf<TransactionEntity?>(null) }
    var showApproveAllConfirm by remember { mutableStateOf(false) }
    var reversalReason by remember { mutableStateOf("") }

    val today = remember { DateTimeUtils.todayIst() }
    val currentYm = remember { YearMonth.from(today) }
    val grouped = remember(state.transactions, today) {
        state.transactions.groupBy { txn ->
            val d = DateTimeUtils.toLocalDate(txn.effectiveAt)
            when {
                d == today -> "Today"
                d == today.minusDays(1) -> "Yesterday"
                YearMonth.from(d) == currentYm -> "Earlier This Month"
                else -> DateTimeUtils.formatMonthYear(YearMonth.from(d))
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(HisabTheme.colors.background),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AppHeader(
                title = "Activity",
                subtitle = "${state.transactions.size} entries"
            )
        }

        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::onSearchChange,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text("Search transactions...") },
                shape = RoundedCornerShape(12.dp),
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
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Import File", maxLines = 1)
                }
                OutlinedButton(
                    onClick = viewModel::scanRecentSms,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Sms, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Scan SMS", maxLines = 1)
                }
            }
        }

        item {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 16.dp)
            ) {
                item {
                    ActivityFilterChip(
                        selected = !state.onlyPendingReview && state.typeFilter == null,
                        label = "All",
                        onClick = {
                            viewModel.onPendingOnlyToggle(false)
                            viewModel.onTypeFilterChange(null)
                        }
                    )
                }
                item {
                    ActivityFilterChip(
                        selected = state.typeFilter == TransactionType.INCOME && !state.onlyPendingReview,
                        label = "Income",
                        onClick = {
                            viewModel.onPendingOnlyToggle(false)
                            viewModel.onTypeFilterChange(if (state.typeFilter == TransactionType.INCOME) null else TransactionType.INCOME)
                        }
                    )
                }
                item {
                    ActivityFilterChip(
                        selected = state.typeFilter == TransactionType.EXPENSE && !state.onlyPendingReview,
                        label = "Expenses",
                        onClick = {
                            viewModel.onPendingOnlyToggle(false)
                            viewModel.onTypeFilterChange(if (state.typeFilter == TransactionType.EXPENSE) null else TransactionType.EXPENSE)
                        }
                    )
                }
                item {
                    ActivityFilterChip(
                        selected = state.typeFilter == TransactionType.TRANSFER && !state.onlyPendingReview,
                        label = "Transfers",
                        onClick = {
                            viewModel.onPendingOnlyToggle(false)
                            viewModel.onTypeFilterChange(if (state.typeFilter == TransactionType.TRANSFER) null else TransactionType.TRANSFER)
                        }
                    )
                }
                item {
                    ActivityFilterChip(
                        selected = state.onlyPendingReview,
                        label = "Needs Review (${state.pendingReviewCount})",
                        onClick = { viewModel.onPendingOnlyToggle(!state.onlyPendingReview) }
                    )
                }
                item {
                    ActivityFilterChip(
                        selected = state.typeFilter == TransactionType.CREDIT_CARD_PURCHASE && !state.onlyPendingReview,
                        label = "Card Spend",
                        onClick = {
                            viewModel.onPendingOnlyToggle(false)
                            viewModel.onTypeFilterChange(if (state.typeFilter == TransactionType.CREDIT_CARD_PURCHASE) null else TransactionType.CREDIT_CARD_PURCHASE)
                        }
                    )
                }
                item {
                    ActivityFilterChip(
                        selected = state.typeFilter == TransactionType.LOAN_PAYMENT && !state.onlyPendingReview,
                        label = "EMI",
                        onClick = {
                            viewModel.onPendingOnlyToggle(false)
                            viewModel.onTypeFilterChange(if (state.typeFilter == TransactionType.LOAN_PAYMENT) null else TransactionType.LOAN_PAYMENT)
                        }
                    )
                }
            }
        }

        if (state.pendingReviewCount > 0) {
            item {
                HisabCard(containerColor = HisabTheme.colors.warningBg) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Transaction Review",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (HisabTheme.colors.isDark) HisabTheme.colors.warning else androidx.compose.ui.graphics.Color(0xFF92400E)
                            )
                            Text(
                                text = "${state.pendingReviewCount} pending verification",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (HisabTheme.colors.isDark) HisabTheme.colors.warning else androidx.compose.ui.graphics.Color(0xFF92400E)
                            )
                        }
                        Button(
                            onClick = { showApproveAllConfirm = true },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Approve All", maxLines = 1)
                        }
                    }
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
                        subtitle = "Try clearing search or filter chips, or import a statement.",
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong
                    )
                }
            }
        } else {
            grouped.forEach { (sectionTitle, sectionTxns) ->
                item(key = "hdr_$sectionTitle") {
                    Text(
                        text = sectionTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HisabTheme.colors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(sectionTxns, key = { it.id }) { txn ->
                    val accName = state.accountNames[txn.sourceAccountId]
                        ?: state.accountNames[txn.destinationAccountId]
                    TransactionRowCard(
                        txn = txn,
                        accountName = accName,
                        onClick = {
                            reversalReason = ""
                            inspectedTxn = txn
                        }
                    )
                }
            }
        }
    }

    inspectedTxn?.let { txn ->
        AlertDialog(
            onDismissRequest = { inspectedTxn = null },
            title = { Text(txn.merchant.ifBlank { txn.categoryName }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Amount: ${MoneyFormatter.formatInr(txn.amountPaise)}", fontWeight = FontWeight.SemiBold)
                    Text("Type: ${txn.type.name}")
                    Text("Date: ${DateTimeUtils.formatDate(txn.effectiveAt)}")
                    Text("Method: ${txn.paymentMethod.name}")
                    val accLabel = state.accountNames[txn.sourceAccountId] ?: state.accountNames[txn.destinationAccountId]
                    if (!accLabel.isNullOrBlank()) Text("Account: $accLabel")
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
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Edit Transaction")
                        }
                        OutlinedTextField(
                            value = reversalReason,
                            onValueChange = { reversalReason = it },
                            label = { Text("Reversal reason (if reversing)") },
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                if (txn.verificationStatus == VerificationStatus.PENDING_REVIEW) {
                    Button(
                        onClick = {
                            viewModel.verifyTransaction(txn.id)
                            inspectedTxn = null
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Verify") }
                } else if (txn.verificationStatus != VerificationStatus.REVERSED && txn.reversedTransactionId == null) {
                    Button(
                        onClick = {
                            viewModel.reverseTransaction(txn.id, reversalReason)
                            inspectedTxn = null
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Reverse Entry") }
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
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = merchant, onValueChange = { merchant = it }, label = { Text("Merchant") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = dateText, onValueChange = { dateText = it }, label = { Text("Date (DD/MM/YYYY)") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("Reference / UTR") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Notes") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.editTransaction(txn, amount, category, merchant, description, ref, dateText)
                        editingTxn = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Save Changes") }
            },
            dismissButton = {
                TextButton(onClick = { editingTxn = null }) { Text("Cancel") }
            }
        )
    }

    if (showApproveAllConfirm) {
        ConfirmationDialog(
            title = "Approve All Pending Entries?",
            message = "Mark all ${state.pendingReviewCount} pending transaction(s) as verified?",
            confirmLabel = "Approve All",
            onConfirm = {
                viewModel.approveAllPendingTransactions()
                showApproveAllConfirm = false
            },
            onDismiss = { showApproveAllConfirm = false }
        )
    }
}

@Composable
private fun ActivityFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = HisabTheme.colors.accentContainer,
            selectedLabelColor = HisabTheme.colors.accent
        )
    )
}
