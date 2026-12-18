package com.hisab360.app.feature.creditcards

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.entity.CardStatementEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.designsystem.ConfirmationDialog
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.feature.transactions.DeleteTransactionDialog
import com.hisab360.app.feature.transactions.EditTransactionSheet
import com.hisab360.app.feature.transactions.TransactionDetailsSheet
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class CreditCardViewMode {
    OVERVIEW,
    DETAIL,
    TRANSACTIONS
}

private enum class OverviewTopTab {
    TOTAL_DUE,
    RECENT_SPENDS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreditCardsScreen(
    initialCardId: String? = null,
    onBack: () -> Unit = {},
    onOpenGmailSync: () -> Unit = {},
    viewModel: CreditCardsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var viewMode by remember(initialCardId) {
        mutableStateOf(if (!initialCardId.isNullOrBlank()) CreditCardViewMode.DETAIL else CreditCardViewMode.OVERVIEW)
    }
    var overviewTab by remember { mutableStateOf(OverviewTopTab.TOTAL_DUE) }
    var selectedCardId by remember(initialCardId) { mutableStateOf(initialCardId) }
    var showUtilizationDetails by remember { mutableStateOf(false) }
    var showDueBreakdown by remember { mutableStateOf(false) }

    // Dialog states
    var showAddCardDialog by remember { mutableStateOf(false) }
    var editCardTarget by remember { mutableStateOf<CreditCardEntity?>(null) }
    var payCardTarget by remember { mutableStateOf<CreditCardEntity?>(null) }
    var showPayAllDialog by remember { mutableStateOf(false) }
    var addSpendTarget by remember { mutableStateOf<CreditCardEntity?>(null) }
    var statementTarget by remember { mutableStateOf<CreditCardEntity?>(null) }
    var emiTarget by remember { mutableStateOf<CreditCardEntity?>(null) }
    var deleteCardTarget by remember { mutableStateOf<CreditCardEntity?>(null) }

    // Transaction action sheet states
    var inspectedTxn by remember { mutableStateOf<TransactionEntity?>(null) }
    var editingTxn by remember { mutableStateOf<TransactionEntity?>(null) }
    var deletingTxn by remember { mutableStateOf<TransactionEntity?>(null) }

    LaunchedEffect(state.cards) {
        val current = selectedCardId
        if (state.cards.isNotEmpty() && (current == null || state.cards.none { it.id == current })) {
            selectedCardId = state.cards.first().id
        } else if (state.cards.isEmpty()) {
            selectedCardId = null
            if (viewMode != CreditCardViewMode.OVERVIEW) {
                viewMode = CreditCardViewMode.OVERVIEW
            }
        }
    }

    val stylesMap = remember(state.visualStyles) {
        state.visualStyles.associateBy { it.cardId }
    }
    val featuredCard = remember(state.cards, selectedCardId) {
        state.cards.firstOrNull { it.id == selectedCardId } ?: state.cards.firstOrNull()
    }
    val stackedCards = remember(state.cards, featuredCard) {
        state.cards.filter { it.id != featuredCard?.id }
    }

    val cardDueMap = remember(state.cards, state.unpaidStatements) {
        state.cards.associate { card ->
            card.id to computeCardDueBadge(card, state.unpaidStatements)
        }
    }

    val dueCardsCount = remember(cardDueMap) {
        cardDueMap.values.count { it.amountPaise > 0L }
    }
    val totalDuePaise = remember(cardDueMap) {
        cardDueMap.values.sumOf { it.amountPaise }
    }
    val totalAvailableCreditPaise = remember(state.cards) {
        state.cards.sumOf { (it.creditLimitPaise - it.outstandingPaise).coerceAtLeast(0L) }
    }
    val totalCreditLimitPaise = remember(state.cards) {
        state.cards.sumOf { it.creditLimitPaise.coerceAtLeast(0L) }
    }

    val cardTransactions = remember(state.transactions, state.cards) {
        val cardIds = state.cards.map { it.id }.toSet()
        state.transactions.filter { it.creditCardId != null && it.creditCardId in cardIds }
    }

    Scaffold(
        containerColor = HisabTheme.colors.background,
        bottomBar = {
            if (viewMode != CreditCardViewMode.TRANSACTIONS) {
                CardThumbnailDockBar(
                    cards = state.cards,
                    stylesMap = stylesMap,
                    isAllSelected = viewMode == CreditCardViewMode.OVERVIEW,
                    selectedCardId = if (viewMode == CreditCardViewMode.DETAIL) featuredCard?.id else null,
                    onSelectAll = { viewMode = CreditCardViewMode.OVERVIEW },
                    onSelectCard = { card ->
                        selectedCardId = card.id
                        viewMode = CreditCardViewMode.DETAIL
                        showUtilizationDetails = false
                    },
                    onAddCard = { showAddCardDialog = true }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.message != null) {
                HisabCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            state.message.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::clearMessage) { Text("OK") }
                    }
                }
            }

            when (viewMode) {
                CreditCardViewMode.OVERVIEW -> {
                    CardsOverviewContent(
                        cards = state.cards,
                        featuredCard = featuredCard,
                        stackedCards = stackedCards,
                        stylesMap = stylesMap,
                        cardDueMap = cardDueMap,
                        dueCardsCount = dueCardsCount,
                        totalDuePaise = totalDuePaise,
                        totalAvailableCreditPaise = totalAvailableCreditPaise,
                        totalCreditLimitPaise = totalCreditLimitPaise,
                        cardTransactions = cardTransactions,
                        overviewTab = overviewTab,
                        showDueBreakdown = showDueBreakdown,
                        onBack = onBack,
                        onSelectTab = { overviewTab = it },
                        onToggleBreakdown = { showDueBreakdown = !showDueBreakdown },
                        onOpenGmailSync = onOpenGmailSync,
                        onPayAllCards = { showPayAllDialog = true },
                        onPayCard = { payCardTarget = it },
                        onPromoteStackedCard = { card -> selectedCardId = card.id },
                        onOpenCardDetail = { card ->
                            selectedCardId = card.id
                            viewMode = CreditCardViewMode.DETAIL
                            showUtilizationDetails = false
                        },
                        onViewAllTransactions = {
                            if (featuredCard != null) selectedCardId = featuredCard.id
                            viewMode = CreditCardViewMode.TRANSACTIONS
                        },
                        onAddCard = { showAddCardDialog = true },
                        onInspectTransaction = { inspectedTxn = it }
                    )
                }

                CreditCardViewMode.DETAIL -> {
                    val card = featuredCard
                    if (card != null) {
                        val thisCardTxns = remember(cardTransactions, card.id) {
                            cardTransactions.filter { it.creditCardId == card.id }
                        }
                        val thisCardStatements = remember(state.allStatements, card.id) {
                            state.allStatements.filter { it.creditCardId == card.id }
                        }
                        val thisCardEmis = remember(state.cardEmiPlans, card.id) {
                            state.cardEmiPlans.filter { it.creditCardId == card.id }
                        }
                        CardDetailContent(
                            card = card,
                            theme = resolveCardTheme(card, stylesMap[card.id]),
                            network = resolveCardNetwork(card, stylesMap[card.id]),
                            dueBadge = cardDueMap[card.id] ?: computeCardDueBadge(card, state.unpaidStatements),
                            statements = thisCardStatements,
                            transactions = thisCardTxns,
                            emiPlans = thisCardEmis,
                            showUtilizationDetails = showUtilizationDetails,
                            onToggleUtilizationDetails = { showUtilizationDetails = !showUtilizationDetails },
                            onBack = { viewMode = CreditCardViewMode.OVERVIEW },
                            onPayNow = { payCardTarget = card },
                            onLogSpend = { addSpendTarget = card },
                            onEditCard = { editCardTarget = card },
                            onRecordStatement = { statementTarget = card },
                            onConvertToEmi = { emiTarget = card },
                            onDeleteCard = { deleteCardTarget = card },
                            onViewAllTransactions = { viewMode = CreditCardViewMode.TRANSACTIONS },
                            onInspectTransaction = { inspectedTxn = it }
                        )
                    }
                }

                CreditCardViewMode.TRANSACTIONS -> {
                    val card = featuredCard
                    val txns = remember(cardTransactions, card?.id) {
                        if (card != null) cardTransactions.filter { it.creditCardId == card.id } else cardTransactions
                    }
                    CardAllTransactionsContent(
                        card = card,
                        transactions = txns,
                        onBack = {
                            viewMode = if (card != null) CreditCardViewMode.DETAIL else CreditCardViewMode.OVERVIEW
                        },
                        onInspectTransaction = { inspectedTxn = it }
                    )
                }
            }
        }
    }

    // Add Card Dialog
    if (showAddCardDialog) {
        CardEditorDialog(
            title = "Add Credit Card",
            existingCard = null,
            existingStyle = null,
            onDismiss = { showAddCardDialog = false },
            onSave = { bank, nick, last4, limit, outstanding, billingDay, dueDay, themeId, networkId ->
                viewModel.addCreditCard(
                    bankName = bank,
                    nickname = nick,
                    maskedNumber = last4,
                    limitRaw = limit,
                    outstandingRaw = outstanding,
                    billingDay = billingDay,
                    dueDay = dueDay,
                    themeId = themeId,
                    networkId = networkId
                )
                showAddCardDialog = false
            }
        )
    }

    // Edit Card + Design Style Dialog
    editCardTarget?.let { card ->
        CardEditorDialog(
            title = "Edit ${card.nickname}",
            existingCard = card,
            existingStyle = stylesMap[card.id],
            onDismiss = { editCardTarget = null },
            onSave = { bank, nick, last4, limit, _, billingDay, dueDay, themeId, networkId ->
                viewModel.updateCreditCard(
                    cardId = card.id,
                    bankName = bank,
                    nickname = nick,
                    maskedNumber = last4,
                    limitRaw = limit,
                    billingDay = billingDay,
                    dueDay = dueDay,
                    themeId = themeId,
                    networkId = networkId
                )
                editCardTarget = null
            }
        )
    }

    // Pay Single Card Dialog
    payCardTarget?.let { card ->
        val badge = cardDueMap[card.id] ?: computeCardDueBadge(card, state.unpaidStatements)
        val defaultPayPaise = badge.amountPaise.takeIf { it > 0L } ?: card.outstandingPaise.coerceAtLeast(100_00L)
        val unpaidStmt = state.unpaidStatements
            .filter { it.creditCardId == card.id && !it.isReconciled }
            .minByOrNull { it.dueDateEpochMillis }
        val bankAccounts = state.paymentBankAccounts
        var selectedAccountId by remember(card.id) { mutableStateOf(bankAccounts.firstOrNull()?.id.orEmpty()) }
        var amountRaw by remember(card.id) { mutableStateOf(MoneyFormatter.paiseToPlainDecimal(defaultPayPaise)) }

        AlertDialog(
            onDismissRequest = { payCardTarget = null },
            title = { Text("Pay ${card.nickname}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${card.bankName} •• ${extractCardLast4(card.maskedNumber)} • Outstanding ${MoneyFormatter.formatInr(card.outstandingPaise)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = HisabTheme.colors.textSecondary
                    )
                    OutlinedTextField(
                        value = amountRaw,
                        onValueChange = { amountRaw = it },
                        label = { Text("Payment Amount (₹)") },
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (unpaidStmt != null && unpaidStmt.minimumDuePaise > 0L) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    amountRaw = MoneyFormatter.paiseToPlainDecimal(
                                        (unpaidStmt.totalDuePaise - unpaidStmt.paidAmountPaise).coerceAtLeast(0L)
                                    )
                                },
                                label = { Text("Full Due") }
                            )
                            FilterChip(
                                selected = false,
                                onClick = { amountRaw = MoneyFormatter.paiseToPlainDecimal(unpaidStmt.minimumDuePaise) },
                                label = { Text("Min Due ${MoneyFormatter.formatInr(unpaidStmt.minimumDuePaise, showPaise = false)}") }
                            )
                        }
                    }
                    Text("Pay From Account:", style = MaterialTheme.typography.labelMedium)
                    if (bankAccounts.isEmpty()) {
                        Text(
                            "No active bank accounts found. Add a bank account under Accounts first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.warning
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            bankAccounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedAccountId == acc.id,
                                    onClick = { selectedAccountId = acc.id },
                                    label = { Text("${acc.name} (${MoneyFormatter.formatInr(acc.currentBalancePaise, showPaise = false)})") }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.payCardBill(card, selectedAccountId, amountRaw, unpaidStmt?.id)
                        payCardTarget = null
                    },
                    enabled = bankAccounts.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Pay Now") }
            },
            dismissButton = { TextButton(onClick = { payCardTarget = null }) { Text("Cancel") } }
        )
    }

    // Pay All Cards Together Dialog
    if (showPayAllDialog) {
        val bankAccounts = state.paymentBankAccounts
        var selectedAccountId by remember { mutableStateOf(bankAccounts.firstOrNull()?.id.orEmpty()) }
        val dueList = state.cards.mapNotNull { card ->
            val amt = cardDueMap[card.id]?.amountPaise ?: 0L
            if (amt > 0L) card to amt else null
        }

        AlertDialog(
            onDismissRequest = { showPayAllDialog = false },
            title = { Text("Pay all cards together") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (dueList.isEmpty()) {
                        Text("All your cards currently have ₹0.00 statement due.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(
                            "Settle ${MoneyFormatter.formatInr(totalDuePaise)} across ${dueList.size} card(s) with balanced double-entry transfers:",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        dueList.forEach { (card, amt) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${card.bankName} •• ${extractCardLast4(card.maskedNumber)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text(MoneyFormatter.formatInr(amt), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text("Pay From Account:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            bankAccounts.forEach { acc ->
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
                if (dueList.isNotEmpty()) {
                    Button(
                        onClick = {
                            viewModel.payAllDueCardsTogether(selectedAccountId, state.unpaidStatements, state.cards)
                            showPayAllDialog = false
                        },
                        enabled = bankAccounts.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Pay ${MoneyFormatter.formatInr(totalDuePaise, showPaise = false)}") }
                } else {
                    TextButton(onClick = { showPayAllDialog = false }) { Text("Close") }
                }
            },
            dismissButton = {
                if (dueList.isNotEmpty()) {
                    TextButton(onClick = { showPayAllDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    // Add Card Spend Dialog
    addSpendTarget?.let { card ->
        var amount by remember { mutableStateOf("") }
        var merchant by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("Shopping") }
        var notes by remember { mutableStateOf("") }
        val cats = listOf("Shopping", "Food & Dining", "Groceries", "Travel", "Fuel", "Bills", "Other")

        AlertDialog(
            onDismissRequest = { addSpendTarget = null },
            title = { Text("Add Spend on ${card.nickname}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        value = merchant,
                        onValueChange = { merchant = it },
                        label = { Text("Merchant") },
                        placeholder = { Text("e.g., Amazon, Swiggy, Fuel") },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cats.forEach { c ->
                            FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                        }
                    }
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (Optional)") },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addCardPurchase(card, amount, merchant, category, notes)
                        addSpendTarget = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Add Spend") }
            },
            dismissButton = { TextButton(onClick = { addSpendTarget = null }) { Text("Cancel") } }
        )
    }

    // Record Statement Dialog
    statementTarget?.let { card ->
        var totalDue by remember { mutableStateOf(MoneyFormatter.paiseToPlainDecimal(card.outstandingPaise)) }
        var minDue by remember { mutableStateOf("0") }
        var dueDateText by remember { mutableStateOf(DateTimeUtils.formatDate(DateTimeUtils.todayIst().plusDays(15))) }

        AlertDialog(
            onDismissRequest = { statementTarget = null },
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
                        statementTarget = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Save Statement") }
            },
            dismissButton = { TextButton(onClick = { statementTarget = null }) { Text("Cancel") } }
        )
    }

    // Convert to EMI Dialog
    emiTarget?.let { card ->
        var title by remember { mutableStateOf("") }
        var principal by remember { mutableStateOf("") }
        var rate by remember { mutableStateOf("14.0") }
        var fee by remember { mutableStateOf("199") }
        var tenure by remember { mutableStateOf("6") }

        AlertDialog(
            onDismissRequest = { emiTarget = null },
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
                        emiTarget = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Create EMI") }
            },
            dismissButton = { TextButton(onClick = { emiTarget = null }) { Text("Cancel") } }
        )
    }

    // Delete Card Confirm
    deleteCardTarget?.let { card ->
        ConfirmationDialog(
            title = "Delete '${card.nickname}'?",
            message = "This permanently removes this credit card and its card transactions while keeping Debits = Credits balanced.",
            confirmLabel = "Delete Card",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteCreditCard(card)
                deleteCardTarget = null
            },
            onDismiss = { deleteCardTarget = null }
        )
    }

    // Transaction Details / Edit / Delete sheets
    inspectedTxn?.let { txn ->
        val cardName = state.cards.firstOrNull { it.id == txn.creditCardId }?.nickname
        TransactionDetailsSheet(
            txn = txn,
            accountLabel = cardName,
            onDismiss = { inspectedTxn = null },
            onEdit = {
                editingTxn = txn
                inspectedTxn = null
            },
            onVerify = {
                viewModel.verifyTransaction(txn.id)
                inspectedTxn = null
            },
            onRequestDelete = {
                deletingTxn = txn
                inspectedTxn = null
            }
        )
    }

    editingTxn?.let { txn ->
        EditTransactionSheet(
            txn = txn,
            onDismiss = { editingTxn = null },
            onSave = { amount, cat, merch, desc, ref, dateText ->
                viewModel.editTransaction(txn, amount, cat, merch, desc, ref, dateText)
                editingTxn = null
            }
        )
    }

    deletingTxn?.let { txn ->
        DeleteTransactionDialog(
            txn = txn,
            onDismiss = { deletingTxn = null },
            onConfirmDelete = {
                viewModel.deleteTransaction(txn.id)
                deletingTxn = null
            }
        )
    }
}

@Composable
private fun CardsOverviewContent(
    cards: List<CreditCardEntity>,
    featuredCard: CreditCardEntity?,
    stackedCards: List<CreditCardEntity>,
    stylesMap: Map<String, com.hisab360.app.core.security.CardVisualStyle>,
    cardDueMap: Map<String, CardDueBadge>,
    dueCardsCount: Int,
    totalDuePaise: Long,
    totalAvailableCreditPaise: Long,
    totalCreditLimitPaise: Long,
    cardTransactions: List<TransactionEntity>,
    overviewTab: OverviewTopTab,
    showDueBreakdown: Boolean,
    onBack: () -> Unit,
    onSelectTab: (OverviewTopTab) -> Unit,
    onToggleBreakdown: () -> Unit,
    onOpenGmailSync: () -> Unit,
    onPayAllCards: () -> Unit,
    onPayCard: (CreditCardEntity) -> Unit,
    onPromoteStackedCard: (CreditCardEntity) -> Unit,
    onOpenCardDetail: (CreditCardEntity) -> Unit,
    onViewAllTransactions: () -> Unit,
    onAddCard: () -> Unit,
    onInspectTransaction: (TransactionEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header with Back + Segmented Pill Toggle + Gmail Sync Icon
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = HisabTheme.colors.surface,
                    border = BorderStroke(1.dp, HisabTheme.colors.border),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = HisabTheme.colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Segmented Toggle: TOTAL DUE [count] | RECENT SPENDS
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = HisabTheme.colors.surfaceMuted,
                    border = BorderStroke(1.dp, HisabTheme.colors.border)
                ) {
                    Row(modifier = Modifier.padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        val dueSelected = overviewTab == OverviewTopTab.TOTAL_DUE
                        Surface(
                            onClick = { onSelectTab(OverviewTopTab.TOTAL_DUE) },
                            shape = RoundedCornerShape(20.dp),
                            color = if (dueSelected) HisabTheme.colors.surface else Color.Transparent,
                            shadowElevation = if (dueSelected) 2.dp else 0.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = "TOTAL DUE",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (dueSelected) HisabTheme.colors.textPrimary else HisabTheme.colors.textSecondary
                                )
                                if (dueCardsCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .size(17.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFEF4444)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = dueCardsCount.toString(),
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        val spendsSelected = overviewTab == OverviewTopTab.RECENT_SPENDS
                        Surface(
                            onClick = { onSelectTab(OverviewTopTab.RECENT_SPENDS) },
                            shape = RoundedCornerShape(20.dp),
                            color = if (spendsSelected) HisabTheme.colors.surface else Color.Transparent,
                            shadowElevation = if (spendsSelected) 2.dp else 0.dp
                        ) {
                            Text(
                                text = "RECENT SPENDS",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (spendsSelected) HisabTheme.colors.textPrimary else HisabTheme.colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Surface(
                    onClick = onOpenGmailSync,
                    shape = CircleShape,
                    color = HisabTheme.colors.surface,
                    border = BorderStroke(1.dp, HisabTheme.colors.border),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.MarkEmailRead,
                            contentDescription = "Gmail Card Statements",
                            tint = HisabTheme.colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (cards.isEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                HisabCard {
                    EmptyStateView(
                        title = "No credit cards yet",
                        subtitle = "Add your credit cards to get embossed metallic cards, track utilization gauges, pay bills together, and auto-import Gmail PDF statements.",
                        icon = Icons.Outlined.CreditCard,
                        actionLabel = "Add Credit Card",
                        onAction = onAddCard
                    )
                }
            }
        } else if (overviewTab == OverviewTopTab.TOTAL_DUE) {
            // Centered Total Statement Due Hero Block
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (dueCardsCount > 0) "STATEMENT DUE FOR $dueCardsCount ${if (dueCardsCount == 1) "CARD" else "CARDS"}" else "ALL ${cards.size} ${if (cards.size == 1) "CARD" else "CARDS"} SETTLED",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp,
                        color = HisabTheme.colors.textSecondary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.clickable(onClick = onToggleBreakdown)
                    ) {
                        Text(
                            text = MoneyFormatter.formatInr(totalDuePaise),
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = HisabTheme.colors.textPrimary
                        )
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Breakdown",
                            tint = HisabTheme.colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(visible = showDueBreakdown) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = HisabTheme.colors.surface,
                            border = BorderStroke(1.dp, HisabTheme.colors.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                cards.forEach { card ->
                                    val badge = cardDueMap[card.id]
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "${card.bankName} •• ${extractCardLast4(card.maskedNumber)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = HisabTheme.colors.textPrimary
                                        )
                                        Text(
                                            MoneyFormatter.formatInr(badge?.amountPaise ?: 0L),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if ((badge?.amountPaise ?: 0L) > 0L) HisabTheme.colors.expense else HisabTheme.colors.income
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (totalDuePaise > 0L) {
                        Button(
                            onClick = onPayAllCards,
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (HisabTheme.colors.isDark) HisabTheme.colors.accent else Color(0xFF111827),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text(
                                text = "Pay all cards together",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Credit Limit / Gmail auto-sync status pill (matching screenshot's slim progress bar)
                    val availRatio = if (totalCreditLimitPaise > 0L) {
                        (totalAvailableCreditPaise.toFloat() / totalCreditLimitPaise.toFloat()).coerceIn(0f, 1f)
                    } else 1f
                    Surface(
                        onClick = onOpenGmailSync,
                        shape = RoundedCornerShape(14.dp),
                        color = HisabTheme.colors.surface,
                        border = BorderStroke(1.dp, HisabTheme.colors.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(HisabTheme.colors.accentContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Percent,
                                    contentDescription = null,
                                    tint = HisabTheme.colors.accent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "${MoneyFormatter.formatInr(totalAvailableCreditPaise, showPaise = false)} credit available",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HisabTheme.colors.textPrimary
                                )
                                LinearProgressIndicator(
                                    progress = { availRatio },
                                    modifier = Modifier
                                        .width(150.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = HisabTheme.colors.accent,
                                    trackColor = HisabTheme.colors.surfaceMuted
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = HisabTheme.colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Featured Hero Card
            featuredCard?.let { card ->
                val badge = cardDueMap[card.id] ?: computeCardDueBadge(card, emptyList())
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PhysicalCreditCardMockup(
                            card = card,
                            theme = resolveCardTheme(card, stylesMap[card.id]),
                            network = resolveCardNetwork(card, stylesMap[card.id]),
                            dueBadge = badge,
                            showPayButton = true,
                            payButtonLabel = if (badge.amountPaise > 0L) "Pay now" else "Details",
                            onCardClick = { onOpenCardDetail(card) },
                            onPayClick = {
                                if (badge.amountPaise > 0L) onPayCard(card) else onOpenCardDetail(card)
                            }
                        )

                        Surface(
                            onClick = { onOpenCardDetail(card) },
                            shape = RoundedCornerShape(18.dp),
                            color = HisabTheme.colors.surface,
                            border = BorderStroke(1.dp, HisabTheme.colors.border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "View details",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HisabTheme.colors.textPrimary
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = HisabTheme.colors.textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Stacked Remaining Cards Deck
            if (stackedCards.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        stackedCards.forEachIndexed { idx, card ->
                            val badge = cardDueMap[card.id] ?: computeCardDueBadge(card, emptyList())
                            StackedCardDeckItem(
                                card = card,
                                theme = resolveCardTheme(card, stylesMap[card.id]),
                                network = resolveCardNetwork(card, stylesMap[card.id]),
                                dueBadge = badge,
                                onClick = { onPromoteStackedCard(card) },
                                modifier = Modifier.offset(y = (-14 * idx).dp)
                            )
                        }
                    }
                }
            }
        } else {
            // RECENT SPENDS Overview Mode
            val spendTxns = cardTransactions.filter { it.type == TransactionType.CREDIT_CARD_PURCHASE }
            val totalSpentPaise = spendTxns.sumOf { it.amountPaise }

            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "RECENT CARD SPENDS ACROSS ${cards.size} ${if (cards.size == 1) "CARD" else "CARDS"}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.1.sp,
                        color = HisabTheme.colors.textSecondary
                    )
                    Text(
                        text = MoneyFormatter.formatInr(totalSpentPaise),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = HisabTheme.colors.textPrimary
                    )
                }
            }

            if (cardTransactions.isEmpty()) {
                item {
                    HisabCard {
                        EmptyStateView(
                            title = "No card transactions yet",
                            subtitle = "Add a card spend or import your credit card PDF/CSV statement from Gmail to see recent spends.",
                            icon = Icons.Outlined.CreditCard,
                            actionLabel = "Sync Gmail Statements",
                            onAction = onOpenGmailSync
                        )
                    }
                }
            } else {
                items(cardTransactions.take(15), key = { it.id }) { txn ->
                    MinimalistCardTransactionRow(
                        txn = txn,
                        onClick = { onInspectTransaction(txn) }
                    )
                }
                item {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "View all transactions",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline,
                            color = HisabTheme.colors.textPrimary,
                            modifier = Modifier
                                .clickable(onClick = onViewAllTransactions)
                                .padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CardDetailContent(
    card: CreditCardEntity,
    theme: CardVisualTheme,
    network: CardNetwork,
    dueBadge: CardDueBadge,
    statements: List<CardStatementEntity>,
    transactions: List<TransactionEntity>,
    emiPlans: List<com.hisab360.app.core.database.entity.CardEmiPlanEntity>,
    showUtilizationDetails: Boolean,
    onToggleUtilizationDetails: () -> Unit,
    onBack: () -> Unit,
    onPayNow: () -> Unit,
    onLogSpend: () -> Unit,
    onEditCard: () -> Unit,
    onRecordStatement: () -> Unit,
    onConvertToEmi: () -> Unit,
    onDeleteCard: () -> Unit,
    onViewAllTransactions: () -> Unit,
    onInspectTransaction: (TransactionEntity) -> Unit
) {
    var overflowExpanded by remember { mutableStateOf(false) }
    val latestStmt = statements.firstOrNull()
    val recentSpendsTotalPaise = transactions
        .filter { it.type == TransactionType.CREDIT_CARD_PURCHASE }
        .sumOf { it.amountPaise }
    val availableCredit = (card.creditLimitPaise - card.outstandingPaise).coerceAtLeast(0L)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Nav Bar: Back Arrow + Overflow (⋯)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back to Cards",
                        tint = HisabTheme.colors.textPrimary
                    )
                }

                Box {
                    IconButton(onClick = { overflowExpanded = true }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreHoriz,
                            contentDescription = "Card actions",
                            tint = HisabTheme.colors.textPrimary
                        )
                    }
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Add Card Spend") },
                            onClick = {
                                overflowExpanded = false
                                onLogSpend()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Card & Style") },
                            onClick = {
                                overflowExpanded = false
                                onEditCard()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Record Statement") },
                            onClick = {
                                overflowExpanded = false
                                onRecordStatement()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Convert Spend to EMI") },
                            onClick = {
                                overflowExpanded = false
                                onConvertToEmi()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Card", color = HisabTheme.colors.expense) },
                            onClick = {
                                overflowExpanded = false
                                onDeleteCard()
                            }
                        )
                    }
                }
            }
        }

        // Status + Due Amount + Pay Now CTA Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (dueBadge.isSettled) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = HisabTheme.colors.income,
                                modifier = Modifier.size(13.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (dueBadge.isOverdue) Color(0xFFEF4444) else HisabTheme.colors.warning)
                            )
                        }
                        Text(
                            text = dueBadge.statusLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = if (dueBadge.isOverdue) HisabTheme.colors.expense else HisabTheme.colors.textSecondary
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = MoneyFormatter.formatInr(dueBadge.amountPaise),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = HisabTheme.colors.textPrimary
                        )
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = HisabTheme.colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = if (dueBadge.amountPaise > 0L) onPayNow else onLogSpend,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (HisabTheme.colors.isDark) HisabTheme.colors.accent else Color(0xFF111827),
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                        modifier = Modifier.height(42.dp)
                    ) {
                        Text(
                            text = if (dueBadge.amountPaise > 0L) "Pay now" else "+ Add spend",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Physical Card Mockup with 15.3% Utilization Pill & Thin Bottom Edge Progress Bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PhysicalCreditCardMockup(
                    card = card,
                    theme = theme,
                    network = network,
                    dueBadge = dueBadge,
                    showPayButton = false,
                    showUtilizationPill = true,
                    utilizationExpanded = showUtilizationDetails,
                    showEdgeProgress = true,
                    onUtilizationClick = onToggleUtilizationDetails,
                    onCardClick = onToggleUtilizationDetails
                )

                AnimatedVisibility(visible = showUtilizationDetails) {
                    HisabCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Credit Limit", fontSize = 11.sp, color = HisabTheme.colors.textSecondary)
                                Text(
                                    MoneyFormatter.formatInr(card.creditLimitPaise, showPaise = false),
                                    fontWeight = FontWeight.Bold,
                                    color = HisabTheme.colors.textPrimary
                                )
                            }
                            Column {
                                Text("Available", fontSize = 11.sp, color = HisabTheme.colors.textSecondary)
                                Text(
                                    MoneyFormatter.formatInr(availableCredit, showPaise = false),
                                    fontWeight = FontWeight.Bold,
                                    color = HisabTheme.colors.income
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Billing Day", fontSize = 11.sp, color = HisabTheme.colors.textSecondary)
                                Text(
                                    "Day ${card.billingCycleDay} • Due ${card.dueDayOfMonth}",
                                    fontWeight = FontWeight.SemiBold,
                                    color = HisabTheme.colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        // SPENDS SUMMARY Section (Matches Screenshot 4)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "SPENDS SUMMARY",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    color = HisabTheme.colors.textSecondary
                )

                Surface(
                    onClick = onRecordStatement,
                    shape = RoundedCornerShape(14.dp),
                    color = HisabTheme.colors.surface,
                    border = BorderStroke(1.dp, HisabTheme.colors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (latestStmt != null) {
                            val stmtDate = Instant.ofEpochMilli(latestStmt.statementDateEpochMillis)
                                .atZone(ZoneId.of("Asia/Kolkata")).toLocalDate()
                            val startStr = Instant.ofEpochMilli(latestStmt.cycleStartEpochMillis)
                                .atZone(ZoneId.of("Asia/Kolkata")).toLocalDate()
                                .format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
                            val endStr = stmtDate.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
                            val monthName = stmtDate.month.name.lowercase(Locale.ENGLISH)
                                .replaceFirstChar { it.uppercaseChar() }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "$monthName statement",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HisabTheme.colors.textPrimary
                                )
                                Text(
                                    text = if (latestStmt.isReconciled) "statement paid in full" else "no hidden charges",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HisabTheme.colors.income
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = MoneyFormatter.formatInr(latestStmt.totalDuePaise),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = HisabTheme.colors.textPrimary
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = HisabTheme.colors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = "$startStr - $endStr",
                                    fontSize = 11.sp,
                                    color = HisabTheme.colors.textSecondary
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "Current statement cycle",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HisabTheme.colors.textPrimary
                                )
                                Text(
                                    text = "Tap to log statement bill • Auto-syncs via Gmail",
                                    fontSize = 12.sp,
                                    color = HisabTheme.colors.income
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = HisabTheme.colors.textSecondary
                            )
                        }
                    }
                }
            }
        }

        // RECENT SPENDS Pill Header
        item {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Surface(
                    onClick = onViewAllTransactions,
                    shape = RoundedCornerShape(22.dp),
                    color = HisabTheme.colors.surface,
                    border = BorderStroke(1.dp, HisabTheme.colors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "RECENT SPENDS • CYCLE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = HisabTheme.colors.textSecondary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = MoneyFormatter.formatInr(recentSpendsTotalPaise),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = HisabTheme.colors.textPrimary
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = HisabTheme.colors.textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // Recent Card Transactions
        if (transactions.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No transactions on ${card.nickname}",
                        subtitle = "Log a spend on this card or sync statements from Gmail to populate transactions.",
                        icon = Icons.Outlined.CreditCard,
                        actionLabel = "Add Card Spend",
                        onAction = onLogSpend
                    )
                }
            }
        } else {
            items(transactions.take(6), key = { it.id }) { txn ->
                MinimalistCardTransactionRow(
                    txn = txn,
                    onClick = { onInspectTransaction(txn) }
                )
            }

            item {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "View all transactions",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                        color = HisabTheme.colors.textPrimary,
                        modifier = Modifier
                            .clickable(onClick = onViewAllTransactions)
                            .padding(vertical = 8.dp)
                    )
                }
            }
        }

        // TRACK YOUR MILESTONES & EMIs (Matches bottom hint in Screenshot 3)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "TRACK YOUR MILESTONES",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    color = HisabTheme.colors.textSecondary
                )
                HisabCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Credit Utilization",
                                style = MaterialTheme.typography.titleSmall,
                                color = HisabTheme.colors.textPrimary
                            )
                            Text(
                                text = "${MoneyFormatter.formatInr(availableCredit, showPaise = false)} free of ${MoneyFormatter.formatInr(card.creditLimitPaise, showPaise = false)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabTheme.colors.accent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (emiPlans.isNotEmpty()) {
                            HorizontalDivider(color = HisabTheme.colors.border)
                            emiPlans.forEach { plan ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${plan.title} (${plan.remainingInstallments}/${plan.tenureMonths} EMIs)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HisabTheme.colors.textPrimary
                                    )
                                    Text(
                                        "${MoneyFormatter.formatInr(plan.monthlyEmiPaise)}/mo",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        } else {
                            TextButton(
                                onClick = onConvertToEmi,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("Convert a purchase into monthly EMI →", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardAllTransactionsContent(
    card: CreditCardEntity?,
    transactions: List<TransactionEntity>,
    onBack: () -> Unit,
    onInspectTransaction: (TransactionEntity) -> Unit
) {
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortHighest by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf("ALL") } // ALL, SPENDS, PAYMENTS
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    val availableCategories = remember(transactions) {
        transactions.map { it.categoryName }.distinct().sorted()
    }

    val filtered = remember(transactions, searchQuery, sortHighest, typeFilter, selectedCategory) {
        transactions
            .filter { txn ->
                when (typeFilter) {
                    "SPENDS" -> txn.type == TransactionType.CREDIT_CARD_PURCHASE
                    "PAYMENTS" -> txn.type == TransactionType.CREDIT_CARD_PAYMENT || txn.type == TransactionType.REFUND
                    else -> true
                }
            }
            .filter { txn ->
                selectedCategory == null || txn.categoryName.equals(selectedCategory, ignoreCase = true)
            }
            .filter { txn ->
                searchQuery.isBlank() ||
                    txn.merchant.contains(searchQuery, ignoreCase = true) ||
                    txn.categoryName.contains(searchQuery, ignoreCase = true)
            }
            .let { list ->
                if (sortHighest) list.sortedByDescending { it.amountPaise } else list
            }
    }

    val netSpendsPaise = remember(filtered) {
        filtered.filter { it.type == TransactionType.CREDIT_CARD_PURCHASE }.sumOf { it.amountPaise }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Nav: Back Arrow & Search Toggle (Screenshot 2)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = HisabTheme.colors.textPrimary
                    )
                }
                if (card != null) {
                    Text(
                        text = "${card.bankName} •• ${extractCardLast4(card.maskedNumber)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = HisabTheme.colors.textSecondary,
                        fontWeight = FontWeight.Medium
                    )
                }
                IconButton(onClick = { searchOpen = !searchOpen }) {
                    Icon(
                        imageVector = if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                        contentDescription = "Search transactions",
                        tint = HisabTheme.colors.textPrimary
                    )
                }
            }
        }

        if (searchOpen) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search merchant or category...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Crisp Headline "transactions"
        item {
            Text(
                text = "transactions",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = HisabTheme.colors.textPrimary
            )
        }

        // Filter Pills Row: MOST RECENT, CATEGORY, TYPE
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    PillFilterChip(
                        label = if (sortHighest) "HIGHEST FIRST" else "MOST RECENT",
                        selected = sortHighest,
                        onClick = { sortHighest = !sortHighest }
                    )
                }
                item {
                    var catMenu by remember { mutableStateOf(false) }
                    Box {
                        PillFilterChip(
                            label = selectedCategory?.uppercase(Locale.ENGLISH) ?: "CATEGORY",
                            selected = selectedCategory != null,
                            onClick = { catMenu = true }
                        )
                        DropdownMenu(expanded = catMenu, onDismissRequest = { catMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("All Categories") },
                                onClick = {
                                    selectedCategory = null
                                    catMenu = false
                                }
                            )
                            availableCategories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat) },
                                    onClick = {
                                        selectedCategory = cat
                                        catMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
                item {
                    PillFilterChip(
                        label = when (typeFilter) {
                            "SPENDS" -> "SPENDS"
                            "PAYMENTS" -> "PAYMENTS"
                            else -> "TYPE"
                        },
                        selected = typeFilter != "ALL",
                        onClick = {
                            typeFilter = when (typeFilter) {
                                "ALL" -> "SPENDS"
                                "SPENDS" -> "PAYMENTS"
                                else -> "ALL"
                            }
                        }
                    )
                }
            }
        }

        // Centered RECENT SPENDS Summary Pill
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = HisabTheme.colors.surface,
                    border = BorderStroke(1.dp, HisabTheme.colors.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "RECENT SPENDS • ${filtered.size} ENTRIES",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = HisabTheme.colors.textSecondary
                        )
                        Text(
                            text = MoneyFormatter.formatInr(netSpendsPaise),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = HisabTheme.colors.textPrimary
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No matching transactions",
                        subtitle = "Adjust filters or search criteria to see card entries."
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { txn ->
                MinimalistCardTransactionRow(
                    txn = txn,
                    onClick = { onInspectTransaction(txn) }
                )
            }
        }
    }
}

@Composable
private fun PillFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) HisabTheme.colors.accentContainer else HisabTheme.colors.surface,
        border = BorderStroke(1.dp, if (selected) HisabTheme.colors.accent else HisabTheme.colors.border)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = if (selected) HisabTheme.colors.accent else HisabTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun MinimalistCardTransactionRow(
    txn: TransactionEntity,
    onClick: () -> Unit
) {
    val isPaymentOrRefund = txn.type == TransactionType.CREDIT_CARD_PAYMENT || txn.type == TransactionType.REFUND
    val catLower = txn.categoryName.lowercase(Locale.ENGLISH)
    val iconVector = when {
        isPaymentOrRefund -> Icons.Outlined.Payments
        "grocer" in catLower -> Icons.Outlined.ShoppingCart
        "food" in catLower || "dining" in catLower -> Icons.Outlined.Restaurant
        "shop" in catLower -> Icons.Outlined.ShoppingBag
        "fuel" in catLower || "travel" in catLower || "transport" in catLower -> Icons.Outlined.DirectionsCar
        else -> Icons.AutoMirrored.Outlined.ReceiptLong
    }
    val dateLabel = Instant.ofEpochMilli(txn.effectiveAt)
        .atZone(ZoneId.of("Asia/Kolkata"))
        .toLocalDate()
        .format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = HisabTheme.colors.surface,
            border = BorderStroke(1.dp, HisabTheme.colors.border),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = if (isPaymentOrRefund) HisabTheme.colors.income else HisabTheme.colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = txn.merchant.ifBlank { txn.categoryName },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = HisabTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isPaymentOrRefund) "credit card bills" else txn.categoryName.lowercase(Locale.ENGLISH),
                fontSize = 12.sp,
                color = HisabTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (isPaymentOrRefund) "+${MoneyFormatter.formatInr(txn.amountPaise)}" else MoneyFormatter.formatInr(txn.amountPaise),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (isPaymentOrRefund) HisabTheme.colors.income else HisabTheme.colors.textPrimary
            )
            Text(
                text = dateLabel,
                fontSize = 11.sp,
                color = HisabTheme.colors.textSecondary
            )
        }
    }
}

@Composable
private fun CardThumbnailDockBar(
    cards: List<CreditCardEntity>,
    stylesMap: Map<String, com.hisab360.app.core.security.CardVisualStyle>,
    isAllSelected: Boolean,
    selectedCardId: String?,
    onSelectAll: () -> Unit,
    onSelectCard: (CreditCardEntity) -> Unit,
    onAddCard: () -> Unit
) {
    Surface(
        color = HisabTheme.colors.surface,
        shadowElevation = 6.dp
    ) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = HisabTheme.colors.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clickable(onClick = onSelectAll)
                        .padding(end = 10.dp)
                ) {
                    Text(
                        text = "ALL (${cards.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isAllSelected) HisabTheme.colors.textPrimary else HisabTheme.colors.textSecondary
                    )
                    Box(
                        modifier = Modifier
                            .width(26.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isAllSelected) HisabTheme.colors.textPrimary else Color.Transparent)
                    )
                }

                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(cards, key = { _, c -> c.id }) { _, card ->
                        CreditCardThumbnail(
                            card = card,
                            theme = resolveCardTheme(card, stylesMap[card.id]),
                            selected = !isAllSelected && selectedCardId == card.id,
                            onClick = { onSelectCard(card) }
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = onAddCard,
                    shape = RoundedCornerShape(10.dp),
                    color = HisabTheme.colors.accentContainer,
                    border = BorderStroke(1.dp, HisabTheme.colors.accent.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = HisabTheme.colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Add card",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = HisabTheme.colors.accent
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardEditorDialog(
    title: String,
    existingCard: CreditCardEntity?,
    existingStyle: com.hisab360.app.core.security.CardVisualStyle?,
    onDismiss: () -> Unit,
    onSave: (
        bankName: String,
        nickname: String,
        maskedNumber: String,
        limitRaw: String,
        outstandingRaw: String,
        billingDay: Int,
        dueDay: Int,
        themeId: String,
        networkId: String
    ) -> Unit
) {
    var bank by remember { mutableStateOf(existingCard?.bankName.orEmpty()) }
    var nickname by remember { mutableStateOf(existingCard?.nickname.orEmpty()) }
    var last4 by remember { mutableStateOf(existingCard?.let { extractCardLast4(it.maskedNumber) }.orEmpty()) }
    var limit by remember { mutableStateOf(existingCard?.let { MoneyFormatter.paiseToPlainDecimal(it.creditLimitPaise) }.orEmpty()) }
    var outstanding by remember { mutableStateOf(existingCard?.let { MoneyFormatter.paiseToPlainDecimal(it.outstandingPaise) } ?: "0") }
    var billingDay by remember { mutableStateOf((existingCard?.billingCycleDay ?: 20).toString()) }
    var dueDay by remember { mutableStateOf((existingCard?.dueDayOfMonth ?: 5).toString()) }
    var selectedThemeId by remember { mutableStateOf(existingStyle?.themeId ?: "AUTO") }
    var selectedNetworkId by remember { mutableStateOf(existingStyle?.network ?: "AUTO") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = bank, onValueChange = { bank = it }, label = { Text("Issuing Bank") }, placeholder = { Text("e.g., Axis Bank, HDFC, IDFC") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("Card / Holder Name") }, placeholder = { Text("e.g., Ace RuPay or Sanjaya") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                OutlinedTextField(value = last4, onValueChange = { last4 = it.take(4) }, label = { Text("Last 4 digits") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(value = limit, onValueChange = { limit = it }, label = { Text("Credit Limit (₹)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                if (existingCard == null) {
                    OutlinedTextField(value = outstanding, onValueChange = { outstanding = it }, label = { Text("Current Outstanding (₹)") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = billingDay, onValueChange = { billingDay = it }, label = { Text("Cycle Day") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dueDay, onValueChange = { dueDay = it }, label = { Text("Due Day") }, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                }

                Text("Card Artwork Style", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = selectedThemeId == "AUTO",
                        onClick = { selectedThemeId = "AUTO" },
                        label = { Text("Auto") }
                    )
                    CardVisualTheme.entries.forEach { t ->
                        FilterChip(
                            selected = selectedThemeId == t.id,
                            onClick = { selectedThemeId = t.id },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(t.accentGlow)
                                    )
                                    Text(t.label)
                                }
                            }
                        )
                    }
                }

                Text("Card Network", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = selectedNetworkId == "AUTO", onClick = { selectedNetworkId = "AUTO" }, label = { Text("Auto") })
                    CardNetwork.entries.forEach { net ->
                        FilterChip(
                            selected = selectedNetworkId == net.id,
                            onClick = { selectedNetworkId = net.id },
                            label = { Text(net.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        bank,
                        nickname,
                        last4,
                        limit,
                        outstanding,
                        billingDay.toIntOrNull() ?: 20,
                        dueDay.toIntOrNull() ?: 5,
                        selectedThemeId,
                        selectedNetworkId
                    )
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text(if (existingCard == null) "Add Card" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
