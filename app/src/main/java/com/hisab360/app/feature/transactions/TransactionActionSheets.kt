package com.hisab360.app.feature.transactions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.StatusBadge
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailsSheet(
    txn: TransactionEntity,
    accountLabel: String?,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onVerify: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val isReversal = txn.reversedTransactionId != null
    val isReversed = txn.verificationStatus == VerificationStatus.REVERSED
    val canMutate = !isReversed && !isReversal
    val isIncomeLike = !isReversal && (
        txn.type == TransactionType.INCOME ||
            txn.type == TransactionType.REFUND ||
            txn.type == TransactionType.LOAN_DISBURSEMENT
        )
    val amountColor = when {
        isReversed || isReversal -> HisabTheme.colors.textSecondary
        isIncomeLike -> HisabTheme.colors.income
        txn.type == TransactionType.TRANSFER ||
            txn.type == TransactionType.CREDIT_CARD_PAYMENT ||
            txn.type == TransactionType.BALANCE_ADJUSTMENT -> HisabTheme.colors.textPrimary
        else -> HisabTheme.colors.expense
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = HisabTheme.colors.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = txn.merchant.ifBlank { txn.categoryName },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = HisabTheme.colors.textPrimary
                    )
                    StatusBadge(
                        label = txn.type.name.replace('_', ' '),
                        containerColor = HisabTheme.colors.accentContainer,
                        contentColor = HisabTheme.colors.accent
                    )
                }
                Text(
                    text = MoneyFormatter.formatInr(txn.amountPaise),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = amountColor,
                    softWrap = false,
                    maxLines = 1
                )
            }

            HisabCard(containerColor = HisabTheme.colors.background) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailRow("Category", txn.categoryName)
                    HorizontalDivider(color = HisabTheme.colors.border.copy(alpha = 0.6f))
                    DetailRow("Date", DateTimeUtils.formatDate(txn.effectiveAt))
                    if (!accountLabel.isNullOrBlank()) {
                        HorizontalDivider(color = HisabTheme.colors.border.copy(alpha = 0.6f))
                        DetailRow("Account", accountLabel)
                    }
                    HorizontalDivider(color = HisabTheme.colors.border.copy(alpha = 0.6f))
                    DetailRow("Method", txn.paymentMethod.name.replace('_', ' '))
                    HorizontalDivider(color = HisabTheme.colors.border.copy(alpha = 0.6f))
                    DetailRow("Source", if (txn.isDemoData) "Demo Dataset" else txn.captureSource.name)
                    HorizontalDivider(color = HisabTheme.colors.border.copy(alpha = 0.6f))
                    DetailRow("Status", txn.verificationStatus.name.replace('_', ' '))
                    if (txn.referenceNumber.isNotBlank()) {
                        HorizontalDivider(color = HisabTheme.colors.border.copy(alpha = 0.6f))
                        DetailRow("Reference", txn.referenceNumber)
                    }
                    if (txn.description.isNotBlank()) {
                        HorizontalDivider(color = HisabTheme.colors.border.copy(alpha = 0.6f))
                        DetailRow("Notes", txn.description)
                    }
                }
            }

            if (txn.verificationStatus == VerificationStatus.PENDING_REVIEW) {
                Button(
                    onClick = onVerify,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Verify Transaction")
                }
            }

            if (canMutate) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onEdit,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Edit")
                    }
                    OutlinedButton(
                        onClick = onRequestDelete,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HisabTheme.colors.expense.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = HisabTheme.colors.expense),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Delete")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onRequestDelete,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HisabTheme.colors.expense.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = HisabTheme.colors.expense),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Delete")
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = HisabTheme.colors.textSecondary,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = HisabTheme.colors.textPrimary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTransactionSheet(
    txn: TransactionEntity,
    onDismiss: () -> Unit,
    onSave: (
        amountRaw: String,
        category: String,
        merchant: String,
        description: String,
        reference: String,
        dateText: String
    ) -> Unit
) {
    var amount by remember(txn.id) { mutableStateOf(MoneyFormatter.paiseToPlainDecimal(txn.amountPaise)) }
    var category by remember(txn.id) { mutableStateOf(txn.categoryName) }
    var merchant by remember(txn.id) { mutableStateOf(txn.merchant) }
    var description by remember(txn.id) { mutableStateOf(txn.description) }
    var ref by remember(txn.id) { mutableStateOf(txn.referenceNumber) }
    var dateText by remember(txn.id) { mutableStateOf(DateTimeUtils.formatDate(txn.effectiveAt)) }
    var localError by remember(txn.id) { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = HisabTheme.colors.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Edit Transaction",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = HisabTheme.colors.textPrimary
            )

            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("Amount (₹)") },
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                label = { Text("Category") },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it },
                label = { Text("Merchant / Payee") },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = dateText,
                onValueChange = { dateText = it },
                label = { Text("Date (DD/MM/YYYY)") },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = ref,
                onValueChange = { ref = it },
                label = { Text("Reference / UTR") },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Notes") },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (localError != null) {
                Text(
                    text = localError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = HisabTheme.colors.expense
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = {
                        val parsedAmount = MoneyFormatter.parseToPaise(amount)
                        val parsedDate = DateTimeUtils.parseDisplayDate(dateText)
                        when {
                            parsedAmount == null || parsedAmount <= 0L ->
                                localError = "Enter a valid positive amount"
                            category.isBlank() ->
                                localError = "Category cannot be empty"
                            parsedDate == null ->
                                localError = "Enter a valid date in DD/MM/YYYY format"
                            else -> {
                                localError = null
                                onSave(amount, category, merchant, description, ref, dateText)
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save Changes")
                }
            }
        }
    }
}

@Composable
fun DeleteTransactionDialog(
    txn: TransactionEntity,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(24.dp),
            color = HisabTheme.colors.surface,
            tonalElevation = 6.dp
        ) {
            DeleteTransactionDialogContent(
                txn = txn,
                onDismiss = onDismiss,
                onConfirmDelete = onConfirmDelete,
                modifier = Modifier.padding(24.dp)
            )
        }
    }
}

@Composable
fun DeleteTransactionDialogContent(
    txn: TransactionEntity,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var step by remember(txn.id) { mutableStateOf(1) }
    var confirmText by remember(txn.id) { mutableStateOf("") }
    val isLegacyReversedPair =
        txn.verificationStatus == VerificationStatus.REVERSED || txn.reversedTransactionId != null
    val isTextValid = confirmText.trim().equals("DELETE", ignoreCase = true)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (step == 1) "Delete Transaction?" else "Confirm Permanent Delete",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = HisabTheme.colors.textPrimary
        )

        if (step == 1) {
            val label = txn.merchant.ifBlank { txn.categoryName }
            val amountText = MoneyFormatter.formatInr(txn.amountPaise)
            val summary = if (isLegacyReversedPair) {
                "Delete $label ($amountText) and its paired reversal entry? Account balances remain unchanged and Debits = Credits stays balanced."
            } else {
                "Delete $label ($amountText)? This permanently removes the entry and restores the affected account balance."
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = HisabTheme.colors.textSecondary
            )
        } else {
            Text(
                text = "Step 2 of 2: Type DELETE below to permanently delete this entry.",
                style = MaterialTheme.typography.bodyMedium,
                color = HisabTheme.colors.textSecondary
            )
            OutlinedTextField(
                value = confirmText,
                onValueChange = { confirmText = it },
                label = { Text("Type DELETE to confirm") },
                placeholder = { Text("DELETE") },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Button(
                onClick = {
                    if (step == 1) {
                        step = 2
                    } else {
                        onConfirmDelete()
                    }
                },
                enabled = step == 1 || isTextValid,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = HisabTheme.colors.expense,
                    contentColor = Color.White
                )
            ) {
                Text(if (step == 1) "Continue" else "Delete Entry")
            }
        }
    }
}
