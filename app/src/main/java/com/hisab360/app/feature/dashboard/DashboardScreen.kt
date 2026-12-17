package com.hisab360.app.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.designsystem.EmeraldAccent
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.ExpenseRed
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.IncomeGreen
import com.hisab360.app.core.designsystem.NavyPrimary
import com.hisab360.app.core.designsystem.OfflineBanner
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.designsystem.StatusBadge
import com.hisab360.app.core.designsystem.WarningAmber
import com.hisab360.app.core.designsystem.WarningAmberBg
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectAccount: (String?) -> Unit,
    onOpenActivity: () -> Unit,
    onOpenEmis: () -> Unit,
    onOpenAccounts: () -> Unit,
    onQuickAddExpense: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!state.isOnline) {
            item {
                OfflineBanner()
            }
        }

        // Month selector + Account filter
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPreviousMonth) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous month")
                }
                Text(
                    text = DateTimeUtils.formatMonthYear(state.selectedMonth),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onNextMonth) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next month")
                }
            }

            if (state.accounts.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 16.dp)
                ) {
                    item {
                        FilterChip(
                            selected = state.selectedAccountId == null,
                            onClick = { onSelectAccount(null) },
                            label = { Text("All Accounts") }
                        )
                    }
                    items(state.accounts) { acc ->
                        FilterChip(
                            selected = state.selectedAccountId == acc.id,
                            onClick = { onSelectAccount(acc.id) },
                            label = { Text(acc.name) }
                        )
                    }
                }
            }
        }

        // Hero Balance Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NavyPrimary, RoundedCornerShape(20.dp))
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Reconciled Available Balance",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                    Text(
                        text = MoneyFormatter.formatInr(state.summary.totalAvailableBalancePaise),
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Income", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                            Text(
                                text = MoneyFormatter.formatInr(state.summary.monthlyIncomePaise, showPaise = false),
                                style = MaterialTheme.typography.titleMedium,
                                color = EmeraldAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Column {
                            Text("Expenses", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                            Text(
                                text = MoneyFormatter.formatInr(state.summary.monthlyExpensesPaise, showPaise = false),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFFFCA5A5),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Monthly Surplus", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                            Text(
                                text = MoneyFormatter.formatInr(state.summary.monthlySurplusPaise, showPaise = false),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Net Worth / Assets / Liabilities Card
        item {
            HisabCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Total Assets", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            MoneyFormatter.formatCompactInr(state.summary.totalAssetsPaise),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = IncomeGreen
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Total Liabilities", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            MoneyFormatter.formatCompactInr(state.summary.totalLiabilitiesPaise),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ExpenseRed
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Net Worth", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            MoneyFormatter.formatCompactInr(state.summary.netWorthPaise),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Pending review alert
        if (state.summary.pendingReviewCount > 0) {
            item {
                HisabCard(
                    containerColor = WarningAmberBg,
                    onClick = onOpenActivity
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = WarningAmber)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${state.summary.pendingReviewCount} entries awaiting verification",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color(0xFF78350F)
                            )
                            Text(
                                text = "Tap to review detected SMS or imported statement rows",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF92400E)
                            )
                        }
                    }
                }
            }
        }

        // Debt & Obligations Summary Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HisabCard(
                    modifier = Modifier.weight(1f),
                    onClick = onOpenEmis
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Icon(Icons.Outlined.AccountBalance, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Monthly EMI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = MoneyFormatter.formatInr(state.summary.monthlyEmiCommitmentPaise, showPaise = false),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Loan: ${MoneyFormatter.formatCompactInr(state.summary.totalLoanOutstandingPaise)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HisabCard(
                    modifier = Modifier.weight(1f),
                    onClick = onOpenAccounts
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Icon(Icons.Outlined.CreditCard, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Card Outstanding", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = MoneyFormatter.formatInr(state.summary.totalCardOutstandingPaise, showPaise = false),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${state.cards.size} active cards",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Upcoming Payments
        if (state.upcomingInstallments.isNotEmpty() || state.unpaidStatements.isNotEmpty()) {
            item {
                SectionHeader(title = "Upcoming Payments", actionLabel = "Manage", onActionClick = onOpenEmis)
            }
            items(state.upcomingInstallments.take(3)) { inst ->
                val remaining = (inst.totalDuePaise - inst.paidAmountPaise).coerceAtLeast(0L)
                val loanName = state.loans.firstOrNull { it.id == inst.loanId }?.name ?: "Loan EMI"
                HisabCard {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("$loanName • EMI #${inst.installmentNumber}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Due ${DateTimeUtils.formatDate(inst.dueDateEpochMillis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = MoneyFormatter.formatInr(remaining),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ExpenseRed
                        )
                    }
                }
            }
            items(state.unpaidStatements.take(2)) { stmt ->
                val cardName = state.cards.firstOrNull { it.id == stmt.creditCardId }?.nickname ?: "Credit Card"
                val remaining = (stmt.totalDuePaise - stmt.paidAmountPaise).coerceAtLeast(0L)
                HisabCard {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("$cardName Bill Due", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Due ${DateTimeUtils.formatDate(stmt.dueDateEpochMillis)} • Min ${MoneyFormatter.formatInr(stmt.minimumDuePaise, showPaise = false)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = MoneyFormatter.formatInr(remaining),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = WarningAmber
                        )
                    }
                }
            }
        }

        // Recent Transactions
        item {
            SectionHeader(title = "Recent Activity", actionLabel = "See All", onActionClick = onOpenActivity)
        }

        if (state.recentTransactions.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No transactions yet",
                        subtitle = "Tap + to record an expense, income, or transfer — or import a bank statement.",
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        actionLabel = "Add First Entry",
                        onAction = onQuickAddExpense
                    )
                }
            }
        } else {
            items(state.recentTransactions, key = { it.id }) { txn ->
                TransactionRowCard(txn = txn, onClick = onOpenActivity)
            }
        }
    }
}

@Composable
fun TransactionRowCard(
    txn: TransactionEntity,
    onClick: () -> Unit
) {
    val isReversal = txn.reversedTransactionId != null
    val isReversed = txn.verificationStatus == VerificationStatus.REVERSED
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
        isReversed || isReversal -> MaterialTheme.colorScheme.onSurfaceVariant
        isIncomeLike -> IncomeGreen
        isNeutral -> MaterialTheme.colorScheme.primary
        else -> ExpenseRed
    }

    HisabCard(onClick = onClick) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isIncomeLike) Icons.AutoMirrored.Outlined.TrendingUp else Icons.AutoMirrored.Outlined.TrendingDown,
                contentDescription = null,
                tint = amountColor,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = txn.merchant.ifBlank { txn.categoryName },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                val originLabel = when {
                    txn.isDemoData -> "Demo"
                    else -> txn.captureSource.name
                }
                Text(
                    text = "${txn.categoryName} • ${DateTimeUtils.formatDate(txn.effectiveAt)} • ${txn.paymentMethod.name} ($originLabel)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (txn.verificationStatus != VerificationStatus.VERIFIED || isReversal) {
                    Spacer(modifier = Modifier.height(4.dp))
                    StatusBadge(
                        label = if (isReversal) "REVERSAL" else txn.verificationStatus.name.replace('_', ' '),
                        containerColor = WarningAmberBg,
                        contentColor = Color(0xFF92400E)
                    )
                }
            }
            Text(
                text = MoneyFormatter.formatInr(
                    txn.amountPaise,
                    showPlusSign = isIncomeLike
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = amountColor
            )
        }
    }
}
