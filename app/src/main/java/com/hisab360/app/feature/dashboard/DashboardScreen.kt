package com.hisab360.app.feature.dashboard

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.designsystem.AppHeader
import com.hisab360.app.core.designsystem.BalanceCard
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.FilterChipsRow
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.MonthSelectorBar
import com.hisab360.app.core.designsystem.OfflineBanner
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.designsystem.StatusBadge
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import java.util.Locale
import kotlin.math.max

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectAccount: (String?) -> Unit,
    onOpenActivity: () -> Unit,
    onOpenEmis: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenCreditCards: () -> Unit = onOpenAccounts,
    onQuickAddExpense: () -> Unit,
    onQuickAction: (TransactionType) -> Unit = { onQuickAddExpense() },
    onOpenScan: () -> Unit = onOpenActivity,
    onOpenCloudSync: () -> Unit = onOpenAccounts,
    onInspectTransaction: ((TransactionEntity) -> Unit)? = null,
    onEditTransaction: ((TransactionEntity) -> Unit)? = null,
    onVerifyTransaction: ((TransactionEntity) -> Unit)? = null,
    onDeleteTransaction: ((TransactionEntity) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(HisabTheme.colors.background),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header
        item {
            AppHeader(
                title = "Hisab 360",
                subtitle = "Your money at a glance",
                onProfileClick = onOpenCloudSync
            )
        }

        if (!state.isOnline) {
            item {
                OfflineBanner()
            }
        }

        // Month selector + Account filter chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MonthSelectorBar(
                    monthLabel = DateTimeUtils.formatMonthYear(state.selectedMonth),
                    onPrevious = onPreviousMonth,
                    onNext = onNextMonth
                )
                if (state.accounts.isNotEmpty()) {
                    val accountChips = listOf<String?>(null) + state.accounts.map { it.id }
                    FilterChipsRow(
                        items = accountChips,
                        selectedItem = state.selectedAccountId,
                        labelOf = { id ->
                            if (id == null) "All Accounts"
                            else state.accounts.firstOrNull { it.id == id }?.name ?: "Account"
                        },
                        onSelect = onSelectAccount
                    )
                }
            }
        }

        // Hero Balance Card
        item {
            BalanceCard(
                subtitle = if (state.selectedAccountId == null) "Total Balance" else "Filtered Account Balance",
                totalBalanceText = MoneyFormatter.formatInr(state.summary.totalAvailableBalancePaise),
                incomeText = MoneyFormatter.formatInr(state.summary.monthlyIncomePaise, showPaise = false),
                expenseText = MoneyFormatter.formatInr(state.summary.monthlyExpensesPaise, showPaise = false)
            )
        }

        // 4 Compact Quick Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    label = "Add Expense",
                    icon = Icons.Outlined.ArrowUpward,
                    tint = HisabTheme.colors.expense,
                    containerBg = HisabTheme.colors.expenseBg,
                    onClick = { onQuickAction(TransactionType.EXPENSE) },
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    label = "Add Income",
                    icon = Icons.Outlined.ArrowDownward,
                    tint = HisabTheme.colors.income,
                    containerBg = HisabTheme.colors.incomeBg,
                    onClick = { onQuickAction(TransactionType.INCOME) },
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    label = "Transfer",
                    icon = Icons.Outlined.SwapHoriz,
                    tint = Color(0xFF2563EB),
                    containerBg = Color(0xFFDBEAFE),
                    onClick = { onQuickAction(TransactionType.TRANSFER) },
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    label = "Scan",
                    icon = Icons.Outlined.DocumentScanner,
                    tint = HisabTheme.colors.accent,
                    containerBg = HisabTheme.colors.accentContainer,
                    onClick = onOpenScan,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Monthly Overview: Surplus + Simple Income vs Expense Chart
        item {
            val maxBar = max(1L, max(state.summary.monthlyIncomePaise, state.summary.monthlyExpensesPaise))
            val incFraction = if (state.summary.monthlyIncomePaise == 0L) 0f
            else (state.summary.monthlyIncomePaise.toFloat() / maxBar.toFloat()).coerceIn(0.06f, 1f)
            val expFraction = if (state.summary.monthlyExpensesPaise == 0L) 0f
            else (state.summary.monthlyExpensesPaise.toFloat() / maxBar.toFloat()).coerceIn(0.06f, 1f)

            HisabCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Monthly Surplus",
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabTheme.colors.textSecondary
                            )
                            Text(
                                text = MoneyFormatter.formatInr(state.summary.monthlySurplusPaise, showPaise = false),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (state.summary.monthlySurplusPaise >= 0L) HisabTheme.colors.income else HisabTheme.colors.expense
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Net Worth",
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabTheme.colors.textSecondary
                            )
                            Text(
                                text = MoneyFormatter.formatCompactInr(state.summary.netWorthPaise),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = HisabTheme.colors.textPrimary
                            )
                        }
                    }

                    HorizontalComparisonBar(
                        label = "Income",
                        amountText = MoneyFormatter.formatInr(state.summary.monthlyIncomePaise, showPaise = false),
                        fraction = incFraction,
                        barColor = HisabTheme.colors.income
                    )
                    HorizontalComparisonBar(
                        label = "Expenses",
                        amountText = MoneyFormatter.formatInr(state.summary.monthlyExpensesPaise, showPaise = false),
                        fraction = expFraction,
                        barColor = HisabTheme.colors.expense
                    )
                }
            }
        }

        // Pending Review Notice (compact pill when items need review)
        if (state.summary.pendingReviewCount > 0) {
            item {
                HisabCard(
                    containerColor = HisabTheme.colors.warningBg,
                    onClick = onOpenActivity
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = HisabTheme.colors.warning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "${state.summary.pendingReviewCount} detected transactions awaiting review",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (HisabTheme.colors.isDark) HisabTheme.colors.warning else Color(0xFF92400E),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Upcoming Card Bills & EMIs (easy access from Home)
        if (state.unpaidStatements.isNotEmpty() || state.upcomingInstallments.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Upcoming Bills & EMIs",
                    actionLabel = if (state.unpaidStatements.isNotEmpty()) "Cards" else "EMIs",
                    onActionClick = if (state.unpaidStatements.isNotEmpty()) onOpenCreditCards else onOpenEmis
                )
            }
            item {
                HisabCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        state.unpaidStatements.take(2).forEach { stmt ->
                            val cardName = state.cards.firstOrNull { it.id == stmt.creditCardId }?.nickname ?: "Credit Card"
                            val remaining = (stmt.totalDuePaise - stmt.paidAmountPaise).coerceAtLeast(0L)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onOpenCreditCards),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cardName, style = MaterialTheme.typography.titleSmall, color = HisabTheme.colors.textPrimary)
                                    Text(
                                        "Card bill due ${DateTimeUtils.formatDate(stmt.dueDateEpochMillis)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HisabTheme.colors.textSecondary
                                    )
                                }
                                Text(
                                    MoneyFormatter.formatInr(remaining),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = HisabTheme.colors.expense
                                )
                            }
                        }
                        state.upcomingInstallments.take(2).forEach { inst ->
                            val loanName = state.loans.firstOrNull { it.id == inst.loanId }?.name ?: "Loan EMI"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onOpenEmis),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(loanName, style = MaterialTheme.typography.titleSmall, color = HisabTheme.colors.textPrimary)
                                    Text(
                                        "EMI #${inst.installmentNumber} due ${DateTimeUtils.formatDate(inst.dueDateEpochMillis)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HisabTheme.colors.textSecondary
                                    )
                                }
                                Text(
                                    MoneyFormatter.formatInr(inst.totalDuePaise),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HisabTheme.colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Spending by Category
        if (state.topCategories.isNotEmpty()) {
            item {
                SectionHeader(title = "Spending by Category")
            }
            item {
                HisabCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        state.topCategories.forEach { cat ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = cat.categoryName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = HisabTheme.colors.textPrimary
                                    )
                                    Text(
                                        text = "${MoneyFormatter.formatInr(cat.totalPaise, showPaise = false)} (${cat.formattedPercentage})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HisabTheme.colors.textSecondary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { cat.progressFraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                    color = HisabTheme.colors.accent,
                                    trackColor = HisabTheme.colors.surfaceMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Transactions (Latest 5)
        item {
            SectionHeader(
                title = "Recent Transactions",
                actionLabel = "See All Transactions",
                onActionClick = onOpenActivity
            )
        }

        if (state.recentTransactions.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No transactions yet",
                        subtitle = "Record an expense, income, or transfer — or scan a bank statement.",
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        actionLabel = "Add First Entry",
                        onAction = onQuickAddExpense
                    )
                }
            }
        } else {
            items(state.recentTransactions.take(5), key = { it.id }) { txn ->
                TransactionRowCard(
                    txn = txn,
                    accountName = state.accounts.firstOrNull {
                        it.id == txn.sourceAccountId || it.id == txn.destinationAccountId
                    }?.name,
                    onClick = { onInspectTransaction?.invoke(txn) ?: onOpenActivity() },
                    onEdit = onEditTransaction?.let { cb -> { cb(txn) } },
                    onVerify = onVerifyTransaction?.let { cb -> { cb(txn) } },
                    onDelete = onDeleteTransaction?.let { cb -> { cb(txn) } }
                )
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    tint: Color,
    containerBg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = HisabTheme.colors.surface,
        border = BorderStroke(1.dp, HisabTheme.colors.border)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (HisabTheme.colors.isDark) tint.copy(alpha = 0.20f) else containerBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = HisabTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HorizontalComparisonBar(
    label: String,
    amountText: String,
    fraction: Float,
    barColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.textSecondary)
            Text(amountText, style = MaterialTheme.typography.titleSmall, color = HisabTheme.colors.textPrimary, fontWeight = FontWeight.SemiBold)
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(8.dp)),
            color = barColor,
            trackColor = HisabTheme.colors.surfaceMuted,
            gapSize = 0.dp,
            drawStopIndicator = {}
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionRowCard(
    txn: TransactionEntity,
    accountName: String? = null,
    onClick: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onVerify: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isReversal = txn.reversedTransactionId != null
    val isReversed = txn.verificationStatus == VerificationStatus.REVERSED
    val canMutate = !isReversed && !isReversal
    val showMenu = onEdit != null || onVerify != null || onDelete != null
    val isIncomeLike = !isReversal && (
        txn.type == TransactionType.INCOME ||
            txn.type == TransactionType.REFUND ||
            txn.type == TransactionType.LOAN_DISBURSEMENT
        )
    val isNeutral = isReversal ||
        txn.type == TransactionType.TRANSFER ||
        txn.type == TransactionType.CREDIT_CARD_PAYMENT ||
        txn.type == TransactionType.BALANCE_ADJUSTMENT

    val amountColor = when {
        isReversed || isReversal -> HisabTheme.colors.textSecondary
        isIncomeLike -> HisabTheme.colors.income
        isNeutral -> HisabTheme.colors.textPrimary
        else -> HisabTheme.colors.expense
    }
    val iconTint = when {
        isReversed || isReversal -> HisabTheme.colors.textSecondary
        isIncomeLike -> HisabTheme.colors.income
        isNeutral -> Color(0xFF2563EB)
        else -> HisabTheme.colors.expense
    }
    val iconBg = when {
        isReversed || isReversal -> HisabTheme.colors.surfaceMuted
        isIncomeLike -> HisabTheme.colors.incomeBg
        isNeutral -> if (HisabTheme.colors.isDark) Color(0xFF1E3A5F) else Color(0xFFDBEAFE)
        else -> HisabTheme.colors.expenseBg
    }

    val amountPrefix = when {
        isIncomeLike -> "+"
        isNeutral -> ""
        else -> "-"
    }
    val formattedAmount = "$amountPrefix${MoneyFormatter.formatInr(txn.amountPaise)}"

    val categoryLower = txn.categoryName.lowercase(Locale.ENGLISH)
    val iconVector = when {
        txn.type == TransactionType.TRANSFER -> Icons.Outlined.SwapHoriz
        txn.type == TransactionType.CREDIT_CARD_PURCHASE || txn.type == TransactionType.CREDIT_CARD_PAYMENT -> Icons.Outlined.CreditCard
        txn.type == TransactionType.LOAN_PAYMENT -> Icons.Outlined.AccountBalance
        categoryLower.contains("grocer") -> Icons.Outlined.ShoppingCart
        categoryLower.contains("food") || categoryLower.contains("dining") -> Icons.Outlined.Restaurant
        categoryLower.contains("shop") -> Icons.Outlined.ShoppingBag
        categoryLower.contains("travel") || categoryLower.contains("fuel") || categoryLower.contains("transport") -> Icons.Outlined.DirectionsCar
        isIncomeLike -> Icons.Outlined.Payments
        else -> Icons.AutoMirrored.Outlined.ReceiptLong
    }

    HisabCard(onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = txn.merchant.ifBlank { txn.categoryName },
                        style = MaterialTheme.typography.titleMedium,
                        color = HisabTheme.colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (showMenu) {
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = "Transaction actions",
                                    tint = HisabTheme.colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("View Details") },
                                    onClick = {
                                        menuExpanded = false
                                        onClick()
                                    }
                                )
                                if (onVerify != null && txn.verificationStatus == VerificationStatus.PENDING_REVIEW) {
                                    DropdownMenuItem(
                                        text = { Text("Verify Entry") },
                                        onClick = {
                                            menuExpanded = false
                                            onVerify()
                                        }
                                    )
                                }
                                if (onEdit != null && canMutate) {
                                    DropdownMenuItem(
                                        text = { Text("Edit Transaction") },
                                        onClick = {
                                            menuExpanded = false
                                            onEdit()
                                        }
                                    )
                                }
                                if (onDelete != null) {
                                    DropdownMenuItem(
                                        text = { Text("Delete Transaction", color = HisabTheme.colors.expense) },
                                        onClick = {
                                            menuExpanded = false
                                            onDelete()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val categoryAndDate = listOf(
                        if (txn.type == TransactionType.TRANSFER) "Internal Transfer" else txn.categoryName,
                        DateTimeUtils.formatDate(txn.effectiveAt)
                    ).joinToString(" • ")
                    Text(
                        text = categoryAndDate,
                        style = MaterialTheme.typography.bodySmall,
                        color = HisabTheme.colors.textSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Text(
                        text = formattedAmount,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = amountColor,
                        softWrap = false,
                        maxLines = 1
                    )
                }
                val hasAccountPill = !accountName.isNullOrBlank()
                val hasStatusBadge = txn.verificationStatus != VerificationStatus.VERIFIED || isReversal
                if (hasAccountPill || txn.isDemoData || hasStatusBadge) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (hasAccountPill) {
                            StatusBadge(
                                label = accountName!!,
                                containerColor = HisabTheme.colors.surfaceMuted,
                                contentColor = HisabTheme.colors.textSecondary
                            )
                        }
                        if (txn.isDemoData) {
                            StatusBadge(
                                label = "Demo",
                                containerColor = HisabTheme.colors.accentContainer,
                                contentColor = HisabTheme.colors.accent
                            )
                        }
                        if (hasStatusBadge) {
                            StatusBadge(
                                label = if (isReversal) "REVERSAL" else txn.verificationStatus.name.replace('_', ' '),
                                containerColor = HisabTheme.colors.warningBg,
                                contentColor = if (HisabTheme.colors.isDark) HisabTheme.colors.warning else Color(0xFF92400E)
                            )
                        }
                    }
                }
            }
        }
    }
}
