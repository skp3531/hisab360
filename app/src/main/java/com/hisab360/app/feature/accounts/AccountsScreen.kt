package com.hisab360.app.feature.accounts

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
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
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
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.AccountType
import com.hisab360.app.core.database.UpiProviderType
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.PaymentAppEntity
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.ExpenseRed
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.IncomeGreen
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.designsystem.WarningAmber
import com.hisab360.app.core.utilities.MoneyFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountsScreen(
    viewModel: AccountsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var showAddAccount by remember { mutableStateOf(false) }
    var showAddUpi by remember { mutableStateOf(false) }
    var showAddCard by remember { mutableStateOf(false) }
    var reconcileTarget by remember { mutableStateOf<AccountEntity?>(null) }
    var cardEmiTarget by remember { mutableStateOf<CreditCardEntity?>(null) }
    var cardStatementTarget by remember { mutableStateOf<CreditCardEntity?>(null) }
    var linkUpiTarget by remember { mutableStateOf<PaymentAppEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (state.message != null) {
            item {
                HisabCard {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(state.message.orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::clearMessage) { Text("OK") }
                    }
                }
            }
        }

        // Bank, Cash & Wallet Accounts
        item {
            SectionHeader(
                title = "Bank, Cash & Wallets",
                actionLabel = "+ Add Account",
                onActionClick = { showAddAccount = true }
            )
        }

        if (state.accounts.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No accounts added",
                        subtitle = "Add your savings/current accounts or cash wallet to track reconciled balances.",
                        icon = Icons.Outlined.AccountBalance,
                        actionLabel = "Add Account",
                        onAction = { showAddAccount = true }
                    )
                }
            }
        } else {
            items(state.accounts, key = { it.id }) { acc ->
                HisabCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(acc.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${acc.bankName} • ${acc.type.name} ${acc.maskedNumber}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                MoneyFormatter.formatInr(acc.currentBalancePaise),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (acc.currentBalancePaise >= 0) IncomeGreen else ExpenseRed
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { reconcileTarget = acc }) {
                                Text("Reconcile")
                            }
                            TextButton(onClick = { viewModel.toggleArchiveAccount(acc) }) {
                                Text(if (acc.status == AccountStatus.ACTIVE) "Archive" else "Restore")
                            }
                        }
                    }
                }
            }
        }

        // UPI Apps linked to bank accounts
        item {
            SectionHeader(
                title = "UPI Apps & Linked Banks",
                actionLabel = "+ Link UPI App",
                onActionClick = { showAddUpi = true }
            )
        }

        if (state.upiApps.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No UPI apps linked",
                        subtitle = "Link Google Pay, PhonePe, Paytm or BHIM to your bank account to track UPI spend without phantom balances.",
                        icon = Icons.Outlined.QrCode2,
                        actionLabel = "Link UPI App",
                        onAction = { showAddUpi = true }
                    )
                }
            }
        } else {
            items(state.upiApps, key = { it.id }) { app ->
                val linkedAccountIds = state.upiLinks.filter { it.paymentAppId == app.id }.map { it.accountId }.toSet()
                val linkedAccounts = state.accounts.filter { it.id in linkedAccountIds }
                val linkedNames = linkedAccounts.joinToString { acc ->
                    if (acc.status == AccountStatus.ARCHIVED) "${acc.name} (Archived)" else acc.name
                }
                val isUnlinked = linkedAccountIds.isEmpty() || linkedAccounts.all { it.status == AccountStatus.ARCHIVED }
                HisabCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(app.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${app.provider.name.replace('_', ' ')} • ${app.upiHandle.ifBlank { "No VPA set" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Posts to: ${linkedNames.ifBlank { "Unlinked" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isUnlinked) WarningAmber else MaterialTheme.colorScheme.primary
                            )
                        }
                        TextButton(onClick = { linkUpiTarget = app }) {
                            Text(if (linkedAccountIds.isEmpty()) "Link Bank" else "Change")
                        }
                    }
                }
            }
        }

        // Credit Cards
        item {
            SectionHeader(
                title = "Credit Cards",
                actionLabel = "+ Add Card",
                onActionClick = { showAddCard = true }
            )
        }

        if (state.cards.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No credit cards",
                        subtitle = "Track credit limits, utilization, billing cycles, card EMIs, and bill payments.",
                        icon = Icons.Outlined.CreditCard,
                        actionLabel = "Add Credit Card",
                        onAction = { showAddCard = true }
                    )
                }
            }
        } else {
            items(state.cards, key = { it.id }) { card ->
                val available = (card.creditLimitPaise - card.outstandingPaise).coerceAtLeast(0L)
                val utilFraction = if (card.creditLimitPaise > 0L) {
                    (card.outstandingPaise.toFloat() / card.creditLimitPaise.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val utilPct = (utilFraction * 100).toInt()

                HisabCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(card.nickname, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${card.bankName} ${card.maskedNumber} • Due day ${card.dueDayOfMonth}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    MoneyFormatter.formatInr(card.outstandingPaise),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (utilPct > 70) ExpenseRed else WarningAmber
                                )
                                Text(
                                    "Avail: ${MoneyFormatter.formatInr(available, showPaise = false)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { utilFraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = if (utilPct > 70) ExpenseRed else MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Limit: ${MoneyFormatter.formatInr(card.creditLimitPaise, showPaise = false)} ($utilPct% used)", style = MaterialTheme.typography.bodySmall)
                            Row {
                                TextButton(onClick = { cardStatementTarget = card }) {
                                    Text("Statement")
                                }
                                TextButton(onClick = { cardEmiTarget = card }) {
                                    Text("Convert EMI")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddAccount) {
        var name by remember { mutableStateOf("") }
        var bank by remember { mutableStateOf("") }
        var masked by remember { mutableStateOf("") }
        var opening by remember { mutableStateOf("0") }
        var type by remember { mutableStateOf(AccountType.SAVINGS) }

        AlertDialog(
            onDismissRequest = { showAddAccount = false },
            title = { Text("Add Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Account Nickname") }, singleLine = true)
                    OutlinedTextField(value = bank, onValueChange = { bank = it }, label = { Text("Bank / Institution") }, singleLine = true)
                    OutlinedTextField(value = masked, onValueChange = { masked = it }, label = { Text("Last 4 digits") }, singleLine = true)
                    OutlinedTextField(
                        value = opening,
                        onValueChange = { opening = it },
                        label = { Text("Opening Balance (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AccountType.entries.forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.name) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addAccount(name, bank, type, masked, opening)
                    showAddAccount = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddAccount = false }) { Text("Cancel") } }
        )
    }

    reconcileTarget?.let { acc ->
        var actualBal by remember { mutableStateOf(MoneyFormatter.paiseToPlainDecimal(acc.currentBalancePaise)) }
        AlertDialog(
            onDismissRequest = { reconcileTarget = null },
            title = { Text("Reconcile ${acc.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ledger balance: ${MoneyFormatter.formatInr(acc.currentBalancePaise)}")
                    OutlinedTextField(
                        value = actualBal,
                        onValueChange = { actualBal = it },
                        label = { Text("Actual Statement Balance (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.reconcileAccount(acc.id, actualBal)
                    reconcileTarget = null
                }) { Text("Reconcile") }
            },
            dismissButton = { TextButton(onClick = { reconcileTarget = null }) { Text("Cancel") } }
        )
    }

    if (showAddUpi) {
        var provider by remember { mutableStateOf(UpiProviderType.GOOGLE_PAY) }
        var displayName by remember { mutableStateOf("Google Pay") }
        var handle by remember { mutableStateOf("") }
        var linkedAccountId by remember { mutableStateOf(state.accounts.firstOrNull { it.status == AccountStatus.ACTIVE }?.id.orEmpty()) }

        AlertDialog(
            onDismissRequest = { showAddUpi = false },
            title = { Text("Link UPI App") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        UpiProviderType.entries.forEach { p ->
                            FilterChip(
                                selected = provider == p,
                                onClick = {
                                    provider = p
                                    displayName = p.name.replace('_', ' ')
                                },
                                label = { Text(p.name.replace('_', ' ')) }
                            )
                        }
                    }
                    OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Display Name") }, singleLine = true)
                    OutlinedTextField(value = handle, onValueChange = { handle = it }, label = { Text("UPI ID / VPA (Optional)") }, singleLine = true)
                    Text("Link to Bank Account:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.accounts.filter { it.status == AccountStatus.ACTIVE }.forEach { acc ->
                            FilterChip(
                                selected = linkedAccountId == acc.id,
                                onClick = { linkedAccountId = acc.id },
                                label = { Text(acc.name) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addUpiApp(provider, displayName, handle, linkedAccountId)
                    showAddUpi = false
                }) { Text("Link") }
            },
            dismissButton = { TextButton(onClick = { showAddUpi = false }) { Text("Cancel") } }
        )
    }

    linkUpiTarget?.let { app ->
        val activeAccounts = state.accounts.filter { it.status == AccountStatus.ACTIVE && it.type != AccountType.CASH }
            .ifEmpty { state.accounts.filter { it.status == AccountStatus.ACTIVE } }
        val currentLinkedId = state.upiLinks.firstOrNull { it.paymentAppId == app.id }?.accountId
        var selectedAccountId by remember(app.id) {
            mutableStateOf(currentLinkedId?.takeIf { id -> activeAccounts.any { it.id == id } } ?: activeAccounts.firstOrNull()?.id.orEmpty())
        }
        AlertDialog(
            onDismissRequest = { linkUpiTarget = null },
            title = { Text("Link ${app.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Choose which bank account ${app.displayName} posts transactions to:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (activeAccounts.isEmpty()) {
                        Text(
                            "No active bank accounts available. Add or restore a bank account first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WarningAmber
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            activeAccounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedAccountId == acc.id,
                                    onClick = { selectedAccountId = acc.id },
                                    label = { Text(acc.name) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.linkUpiApp(app.id, selectedAccountId)
                        linkUpiTarget = null
                    },
                    enabled = selectedAccountId.isNotBlank()
                ) { Text("Save Link") }
            },
            dismissButton = { TextButton(onClick = { linkUpiTarget = null }) { Text("Cancel") } }
        )
    }

    if (showAddCard) {
        var bank by remember { mutableStateOf("") }
        var nickname by remember { mutableStateOf("") }
        var last4 by remember { mutableStateOf("") }
        var limit by remember { mutableStateOf("") }
        var outstanding by remember { mutableStateOf("0") }
        var dueDay by remember { mutableStateOf("5") }

        AlertDialog(
            onDismissRequest = { showAddCard = false },
            title = { Text("Add Credit Card") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bank, onValueChange = { bank = it }, label = { Text("Bank Name") }, singleLine = true)
                    OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("Card Nickname") }, singleLine = true)
                    OutlinedTextField(value = last4, onValueChange = { last4 = it }, label = { Text("Last 4 digits") }, singleLine = true)
                    OutlinedTextField(value = limit, onValueChange = { limit = it }, label = { Text("Credit Limit (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = outstanding, onValueChange = { outstanding = it }, label = { Text("Current Outstanding (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = dueDay, onValueChange = { dueDay = it }, label = { Text("Due Day of Month (1-31)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addCreditCard(bank, nickname, last4, limit, outstanding, 20, dueDay.toIntOrNull() ?: 5)
                    showAddCard = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddCard = false }) { Text("Cancel") } }
        )
    }

    cardEmiTarget?.let { card ->
        var title by remember { mutableStateOf("") }
        var principal by remember { mutableStateOf("") }
        var rate by remember { mutableStateOf("14.0") }
        var fee by remember { mutableStateOf("199") }
        var tenure by remember { mutableStateOf("6") }

        AlertDialog(
            onDismissRequest = { cardEmiTarget = null },
            title = { Text("Convert to Card EMI (${card.nickname})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Purchase Description") }, singleLine = true)
                    OutlinedTextField(value = principal, onValueChange = { principal = it }, label = { Text("Principal (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("Annual Interest Rate (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = fee, onValueChange = { fee = it }, label = { Text("Processing Fee (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = tenure, onValueChange = { tenure = it }, label = { Text("Tenure (Months)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.convertCardSpendToEmi(card.id, title, principal, rate, fee, tenure.toIntOrNull() ?: 6)
                    cardEmiTarget = null
                }) { Text("Convert") }
            },
            dismissButton = { TextButton(onClick = { cardEmiTarget = null }) { Text("Cancel") } }
        )
    }

    cardStatementTarget?.let { card ->
        var totalDue by remember { mutableStateOf(MoneyFormatter.paiseToPlainDecimal(card.outstandingPaise)) }
        var minDue by remember { mutableStateOf("0") }
        var dueDate by remember {
            val defaultDue = com.hisab360.app.core.utilities.DateTimeUtils.todayIst().plusDays(15)
            mutableStateOf(com.hisab360.app.core.utilities.DateTimeUtils.formatDate(defaultDue))
        }
        AlertDialog(
            onDismissRequest = { cardStatementTarget = null },
            title = { Text("Record Statement (${card.nickname})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = totalDue, onValueChange = { totalDue = it }, label = { Text("Total Amount Due (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = minDue, onValueChange = { minDue = it }, label = { Text("Minimum Due (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = dueDate, onValueChange = { dueDate = it }, label = { Text("Due Date (DD/MM/YYYY)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.recordCardStatement(card.id, totalDue, minDue, dueDate)
                    cardStatementTarget = null
                }) { Text("Save Statement") }
            },
            dismissButton = { TextButton(onClick = { cardStatementTarget = null }) { Text("Cancel") } }
        )
    }
}
