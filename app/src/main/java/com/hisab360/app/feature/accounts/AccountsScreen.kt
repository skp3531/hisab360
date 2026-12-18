package com.hisab360.app.feature.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.hisab360.app.core.designsystem.AccountCard
import com.hisab360.app.core.designsystem.AppHeader
import com.hisab360.app.core.designsystem.ConfirmationDialog
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.FilterChipsRow
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.designsystem.SummaryCard
import com.hisab360.app.core.utilities.DateTimeUtils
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
    var deleteAccountTarget by remember { mutableStateOf<AccountEntity?>(null) }
    var deleteUpiTarget by remember { mutableStateOf<PaymentAppEntity?>(null) }
    var deleteCardTarget by remember { mutableStateOf<CreditCardEntity?>(null) }
    var selectedSection by remember { mutableStateOf("All") }

    val bankAccounts = remember(state.accounts) {
        state.accounts.filter { it.type != AccountType.CASH && it.type != AccountType.WALLET }
    }
    val cashWallets = remember(state.accounts) {
        state.accounts.filter { it.type == AccountType.CASH || it.type == AccountType.WALLET }
    }
    val activeAccounts = remember(state.accounts) {
        state.accounts.filter { it.status == AccountStatus.ACTIVE }
    }
    val activeBankCount = remember(activeAccounts) {
        activeAccounts.count { it.type != AccountType.CASH && it.type != AccountType.WALLET }
    }
    val activeCashWalletCount = remember(activeAccounts) {
        activeAccounts.count { it.type == AccountType.CASH || it.type == AccountType.WALLET }
    }
    val totalAvailablePaise = remember(state.accounts) {
        state.accounts
            .filter { it.status == AccountStatus.ACTIVE && it.includeInTotalBalance }
            .sumOf { it.currentBalancePaise }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(HisabTheme.colors.background),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            AppHeader(
                title = "My Accounts",
                subtitle = pluralizeCount(activeAccounts.size, "active account", "active accounts")
            )
        }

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

        item {
            SummaryCard(
                title = "Total Available Balance",
                value = MoneyFormatter.formatInr(totalAvailablePaise),
                supportingText = "${pluralizeCount(activeBankCount, "bank account", "bank accounts")} • ${pluralizeCount(activeCashWalletCount, "cash & wallet", "cash & wallets")} • ${pluralizeCount(state.cards.size, "card", "cards")}"
            )
        }

        item {
            FilterChipsRow(
                items = listOf("All", "Banks", "Cash", "UPI", "Cards"),
                selectedItem = selectedSection,
                labelOf = { it },
                onSelect = { selectedSection = it }
            )
        }

        // Section 1: Bank Accounts
        if (selectedSection == "All" || selectedSection == "Banks") {
        item {
            SectionHeader(
                title = "Bank Accounts",
                actionLabel = "+ Add Account",
                onActionClick = { showAddAccount = true }
            )
        }

        if (bankAccounts.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No bank accounts added",
                        subtitle = "Add your savings or current accounts to track reconciled balances.",
                        icon = Icons.Outlined.AccountBalance,
                        actionLabel = "Add Account",
                        onAction = { showAddAccount = true }
                    )
                }
            }
        } else {
            items(bankAccounts, key = { it.id }) { acc ->
                AccountCard(
                    name = acc.name,
                    subtitle = "${acc.bankName} • ${acc.maskedNumber.ifBlank { acc.type.name }}",
                    balancePaise = acc.currentBalancePaise,
                    isCash = false,
                    isArchived = acc.status == AccountStatus.ARCHIVED,
                    includeInNetWorth = acc.includeInTotalBalance,
                    onReconcile = { reconcileTarget = acc },
                    onToggleIncludeInNetWorth = { viewModel.toggleIncludeInNetWorth(acc) },
                    onToggleArchive = { viewModel.toggleArchiveAccount(acc) },
                    onDelete = { deleteAccountTarget = acc }
                )
            }
        }
        }

        // Section 2: Cash & Wallets
        if (selectedSection == "All" || selectedSection == "Cash") {
        item {
            SectionHeader(
                title = "Cash & Wallets",
                actionLabel = if (cashWallets.isEmpty()) "+ Add Wallet" else null,
                onActionClick = if (cashWallets.isEmpty()) { { showAddAccount = true } } else null
            )
        }

        if (cashWallets.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No cash wallets",
                        subtitle = "Add a cash wallet to track ATM withdrawals and cash expenses.",
                        actionLabel = "Add Cash Wallet",
                        onAction = { showAddAccount = true }
                    )
                }
            }
        } else {
            items(cashWallets, key = { it.id }) { wallet ->
                AccountCard(
                    name = wallet.name,
                    subtitle = wallet.type.name,
                    balancePaise = wallet.currentBalancePaise,
                    isCash = true,
                    isArchived = wallet.status == AccountStatus.ARCHIVED,
                    includeInNetWorth = wallet.includeInTotalBalance,
                    onReconcile = { reconcileTarget = wallet },
                    onToggleIncludeInNetWorth = { viewModel.toggleIncludeInNetWorth(wallet) },
                    onToggleArchive = { viewModel.toggleArchiveAccount(wallet) },
                    onDelete = { deleteAccountTarget = wallet }
                )
            }
        }
        }

        // Section 3: UPI Apps
        if (selectedSection == "All" || selectedSection == "UPI") {
        item {
            SectionHeader(
                title = "UPI Apps",
                actionLabel = "+ Link UPI",
                onActionClick = { showAddUpi = true }
            )
        }

        if (state.upiApps.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No UPI apps linked",
                        subtitle = "Link Google Pay, PhonePe, or Paytm to a bank account without adding phantom balances.",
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
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(HisabTheme.colors.accentContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.QrCode2, contentDescription = null, tint = HisabTheme.colors.accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(app.displayName, style = MaterialTheme.typography.titleMedium, color = HisabTheme.colors.textPrimary)
                            Text(
                                text = if (linkedNames.isNotBlank()) "Linked to $linkedNames" else "Unlinked — tap Link Bank",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isUnlinked) HisabTheme.colors.warning else HisabTheme.colors.accent
                            )
                            if (app.upiHandle.isNotBlank()) {
                                Text(app.upiHandle, style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.textSecondary)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { linkUpiTarget = app }) {
                                Text(if (linkedAccountIds.isEmpty()) "Link Bank" else "Change")
                            }
                            androidx.compose.material3.IconButton(onClick = { deleteUpiTarget = app }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete ${app.displayName}",
                                    tint = HisabTheme.colors.expense
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // Section 4: Credit Cards
        if (selectedSection == "All" || selectedSection == "Cards") {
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
                        subtitle = "Track credit limits, available limits, payment due dates, and bill settlements.",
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
                val utilColor = if (utilPct > 70) HisabTheme.colors.expense else HisabTheme.colors.accent

                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(card.nickname, style = MaterialTheme.typography.titleMedium, color = HisabTheme.colors.textPrimary)
                                Text(
                                    "${card.bankName} ${card.maskedNumber} • Due day ${card.dueDayOfMonth}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabTheme.colors.textSecondary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    MoneyFormatter.formatInr(card.outstandingPaise),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (card.outstandingPaise > 0L) HisabTheme.colors.expense else HisabTheme.colors.income
                                )
                                Text(
                                    "Avail ${MoneyFormatter.formatInr(available, showPaise = false)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabTheme.colors.textSecondary
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { utilFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(6.dp)),
                            color = utilColor,
                            trackColor = HisabTheme.colors.surfaceMuted
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Limit ${MoneyFormatter.formatInr(card.creditLimitPaise, showPaise = false)} ($utilPct% used)",
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabTheme.colors.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { cardStatementTarget = card }) { Text("Statement") }
                                TextButton(onClick = { cardEmiTarget = card }) { Text("EMI") }
                                androidx.compose.material3.IconButton(onClick = { deleteCardTarget = card }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete ${card.nickname}",
                                        tint = HisabTheme.colors.expense
                                    )
                                }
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
        var includeInNetWorth by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showAddAccount = false },
            title = { Text("Add Account") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Account Nickname") }, placeholder = { Text("e.g., HDFC Salary") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = bank, onValueChange = { bank = it }, label = { Text("Bank / Institution") }, placeholder = { Text("e.g., HDFC Bank") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = masked, onValueChange = { masked = it }, label = { Text("Last 4 digits (Optional)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(
                        value = opening,
                        onValueChange = { opening = it },
                        label = { Text("Opening Balance (₹)") },
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AccountType.entries.forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.name) })
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Include in Net Worth", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = includeInNetWorth, onCheckedChange = { includeInNetWorth = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addAccount(name, bank, type, masked, opening, includeInNetWorth)
                        showAddAccount = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Save") }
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
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.reconcileAccount(acc.id, actualBal)
                        reconcileTarget = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Reconcile") }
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
                    OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Display Name") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = handle, onValueChange = { handle = it }, label = { Text("UPI ID / VPA (Optional)") }, shape = RoundedCornerShape(12.dp), singleLine = true)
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
                Button(
                    onClick = {
                        viewModel.addUpiApp(provider, displayName, handle, linkedAccountId)
                        showAddUpi = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Link") }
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
                        color = HisabTheme.colors.textSecondary
                    )
                    if (activeAccounts.isEmpty()) {
                        Text(
                            "No active bank accounts available. Add or restore a bank account first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.warning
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
                    enabled = selectedAccountId.isNotBlank(),
                    shape = RoundedCornerShape(12.dp)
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
                    OutlinedTextField(value = bank, onValueChange = { bank = it }, label = { Text("Issuing Bank") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("Card Nickname") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = last4, onValueChange = { last4 = it }, label = { Text("Last 4 digits") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(value = limit, onValueChange = { limit = it }, label = { Text("Credit Limit (₹)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = outstanding, onValueChange = { outstanding = it }, label = { Text("Current Outstanding (₹)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = dueDay, onValueChange = { dueDay = it }, label = { Text("Due Day (1-31)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addCreditCard(bank, nickname, last4, limit, outstanding, 20, dueDay.toIntOrNull() ?: 5)
                        showAddCard = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Add Card") }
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
            title = { Text("Convert ${card.nickname} to EMI") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Item / Plan Name") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                    OutlinedTextField(value = principal, onValueChange = { principal = it }, label = { Text("Principal (₹)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("Interest % p.a.") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = fee, onValueChange = { fee = it }, label = { Text("Processing Fee (₹)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = tenure, onValueChange = { tenure = it }, label = { Text("Tenure (Months)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.convertCardSpendToEmi(card.id, title, principal, rate, fee, tenure.toIntOrNull() ?: 6)
                        cardEmiTarget = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Create EMI") }
            },
            dismissButton = { TextButton(onClick = { cardEmiTarget = null }) { Text("Cancel") } }
        )
    }

    cardStatementTarget?.let { card ->
        var totalDue by remember { mutableStateOf(MoneyFormatter.paiseToPlainDecimal(card.outstandingPaise)) }
        var minDue by remember { mutableStateOf("0") }
        var dueDateText by remember { mutableStateOf(DateTimeUtils.formatDate(DateTimeUtils.todayIst().plusDays(15))) }

        AlertDialog(
            onDismissRequest = { cardStatementTarget = null },
            title = { Text("${card.nickname} Statement") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = totalDue, onValueChange = { totalDue = it }, label = { Text("Total Bill Due (₹)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = minDue, onValueChange = { minDue = it }, label = { Text("Minimum Due (₹)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = dueDateText, onValueChange = { dueDateText = it }, label = { Text("Due Date (DD/MM/YYYY)") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.recordCardStatement(card.id, totalDue, minDue, dueDateText)
                        cardStatementTarget = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { cardStatementTarget = null }) { Text("Cancel") } }
        )
    }

    deleteAccountTarget?.let { acc ->
        ConfirmationDialog(
            title = "Delete '${acc.name}'?",
            message = "This permanently removes '${acc.name}' and its linked ledger transactions while keeping Debits = Credits balanced and syncing deletion to cloud.",
            confirmLabel = "Delete Account",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteAccount(acc)
                deleteAccountTarget = null
            },
            onDismiss = { deleteAccountTarget = null }
        )
    }

    deleteUpiTarget?.let { app ->
        ConfirmationDialog(
            title = "Remove '${app.displayName}'?",
            message = "This unlinks and removes this UPI app without deleting your bank account or past transactions.",
            confirmLabel = "Remove",
            isDestructive = true,
            onConfirm = {
                viewModel.deletePaymentApp(app)
                deleteUpiTarget = null
            },
            onDismiss = { deleteUpiTarget = null }
        )
    }

    deleteCardTarget?.let { card ->
        ConfirmationDialog(
            title = "Delete '${card.nickname}'?",
            message = "This permanently removes this credit card and its card transactions while keeping your ledger balanced.",
            confirmLabel = "Delete Card",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteCreditCard(card)
                deleteCardTarget = null
            },
            onDismiss = { deleteCardTarget = null }
        )
    }
}

private fun pluralizeCount(count: Int, singular: String, plural: String): String =
    if (count == 1) "$count $singular" else "$count $plural"
