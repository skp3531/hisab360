package com.hisab360.app.feature.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisab360.app.core.designsystem.AppHeader
import com.hisab360.app.core.designsystem.BudgetCard
import com.hisab360.app.core.designsystem.FilterChipsRow
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.LoadingStateView
import com.hisab360.app.core.designsystem.MonthSelectorBar
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.designsystem.SummaryCard
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.feature.budgets.BudgetsViewModel
import kotlin.math.max

@Composable
fun InsightsScreen(
    onOpenBudgets: () -> Unit,
    onOpenFullReports: () -> Unit,
    reportsViewModel: ReportsViewModel = hiltViewModel(),
    budgetsViewModel: BudgetsViewModel = hiltViewModel(),
    modifier: Modifier = Modifier
) {
    val reportState by reportsViewModel.uiState.collectAsStateWithLifecycle()
    val budgetState by budgetsViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showExportMenu by remember { mutableStateOf(false) }

    val snap = reportState.snapshot
    if (snap == null) {
        LoadingStateView(modifier = modifier.fillMaxSize())
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(HisabTheme.colors.background),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppHeader(
                    title = "Insights",
                    subtitle = "Cash flow, categories & budgets",
                    modifier = Modifier.weight(1f)
                )
                Box {
                    OutlinedButton(
                        onClick = { showExportMenu = true },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Export")
                    }
                    DropdownMenu(
                        expanded = showExportMenu,
                        onDismissRequest = { showExportMenu = false }
                    ) {
                        listOf("PDF", "CSV", "XLSX").forEach { fmt ->
                            DropdownMenuItem(
                                text = { Text("Export $fmt") },
                                onClick = {
                                    showExportMenu = false
                                    reportsViewModel.exportAndShare(context, fmt)
                                }
                            )
                        }
                    }
                }
            }
        }

        if (reportState.exportStatus != null) {
            item {
                HisabCard {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(reportState.exportStatus.orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = reportsViewModel::clearStatus) { Text("OK") }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MonthSelectorBar(
                    monthLabel = DateTimeUtils.formatMonthYear(reportState.selectedMonth),
                    onPrevious = {
                        reportsViewModel.previousMonth()
                        budgetsViewModel.previousMonth()
                    },
                    onNext = {
                        reportsViewModel.nextMonth()
                        budgetsViewModel.nextMonth()
                    }
                )
                if (reportState.accounts.isNotEmpty()) {
                    val chips = listOf<String?>(null) + reportState.accounts.map { it.id }
                    FilterChipsRow(
                        items = chips,
                        selectedItem = reportState.accountFilterId,
                        labelOf = { id ->
                            if (id == null) "All Accounts"
                            else reportState.accounts.firstOrNull { it.id == id }?.name ?: "Account"
                        },
                        onSelect = reportsViewModel::selectAccount
                    )
                }
            }
        }

        // Top 3 Summary Metrics (equal height, clean single-line labels)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryCard(
                    title = "Income",
                    value = MoneyFormatter.formatCompactInr(snap.incomePaise),
                    valueColor = HisabTheme.colors.income,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                SummaryCard(
                    title = "Expenses",
                    value = MoneyFormatter.formatCompactInr(snap.expensePaise),
                    valueColor = HisabTheme.colors.expense,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                SummaryCard(
                    title = "Surplus",
                    value = MoneyFormatter.formatCompactInr(snap.netSavingsPaise),
                    supportingText = "${snap.savingsRatePercent}% saved",
                    valueColor = if (snap.netSavingsPaise >= 0L) HisabTheme.colors.income else HisabTheme.colors.expense,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }

        // Income vs Expenses Chart
        item {
            val maxBar = max(1L, max(snap.incomePaise, snap.expensePaise))
            HisabCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Income vs Expenses", style = MaterialTheme.typography.titleMedium, color = HisabTheme.colors.textPrimary)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Income", style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.textSecondary)
                            Text(MoneyFormatter.formatInr(snap.incomePaise), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        LinearProgressIndicator(
                            progress = { (snap.incomePaise.toFloat() / maxBar.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)),
                            color = HisabTheme.colors.income,
                            trackColor = HisabTheme.colors.surfaceMuted,
                            gapSize = 0.dp,
                            drawStopIndicator = {}
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Expenses", style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.textSecondary)
                            Text(MoneyFormatter.formatInr(snap.expensePaise), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        LinearProgressIndicator(
                            progress = { (snap.expensePaise.toFloat() / maxBar.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)),
                            color = HisabTheme.colors.expense,
                            trackColor = HisabTheme.colors.surfaceMuted,
                            gapSize = 0.dp,
                            drawStopIndicator = {}
                        )
                    }
                }
            }
        }

        // Six-Month Cash Flow Chart
        item {
            val maxVal = max(1L, snap.sixMonthCashFlow.maxOfOrNull { max(it.incomePaise, it.expensePaise) } ?: 1L)
            HisabCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Six-Month Cash Flow", style = MaterialTheme.typography.titleMedium, color = HisabTheme.colors.textPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.width(10.dp).height(10.dp).background(HisabTheme.colors.income, RoundedCornerShape(3.dp)))
                                Text("Income", style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.textSecondary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.width(10.dp).height(10.dp).background(HisabTheme.colors.expense, RoundedCornerShape(3.dp)))
                                Text("Expense", style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.textSecondary)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        snap.sixMonthCashFlow.forEach { pt ->
                            val incFrac = (pt.incomePaise.toFloat() / maxVal.toFloat()).coerceIn(0.05f, 1f)
                            val expFrac = (pt.expensePaise.toFloat() / maxVal.toFloat()).coerceIn(0.05f, 1f)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    MoneyFormatter.formatCompactInr(pt.netSavingsPaise),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (pt.netSavingsPaise >= 0L) HisabTheme.colors.income else HisabTheme.colors.expense
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.height(92.dp),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(12.dp)
                                            .height((88 * incFrac).dp)
                                            .background(HisabTheme.colors.income, RoundedCornerShape(4.dp))
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(12.dp)
                                            .height((88 * expFrac).dp)
                                            .background(HisabTheme.colors.expense, RoundedCornerShape(4.dp))
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(pt.yearMonth.month.name.take(3), style = MaterialTheme.typography.labelSmall, color = HisabTheme.colors.textSecondary)
                            }
                        }
                    }
                }
            }
        }

        // Spending by Category
        if (snap.categoryBreakdown.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Spending by Category",
                    actionLabel = "Full Report",
                    onActionClick = onOpenFullReports
                )
            }
            item {
                HisabCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        snap.categoryBreakdown.take(6).forEach { cat ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(cat.categoryName, style = MaterialTheme.typography.titleSmall, color = HisabTheme.colors.textPrimary)
                                    Text(
                                        "${MoneyFormatter.formatInr(cat.totalPaise, showPaise = false)} (${cat.percentage}%)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HisabTheme.colors.textSecondary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (cat.percentage / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)),
                                    color = HisabTheme.colors.accent,
                                    trackColor = HisabTheme.colors.surfaceMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Budget Overview
        item {
            SectionHeader(
                title = "Budget Overview",
                actionLabel = "Manage Budgets",
                onActionClick = onOpenBudgets
            )
        }
        val overview = budgetState.overview
        if (overview == null) {
            item {
                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No monthly budget set yet", style = MaterialTheme.typography.titleSmall, color = HisabTheme.colors.textPrimary)
                        Text(
                            "Set monthly and category spending limits to monitor your budget in real time.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        Button(onClick = onOpenBudgets, shape = RoundedCornerShape(12.dp)) {
                            Text("Set Budget")
                        }
                    }
                }
            }
        } else {
            item {
                BudgetCard(
                    categoryName = "Monthly Budget",
                    spentPaise = overview.totalSpentPaise,
                    limitPaise = overview.overallLimitPaise,
                    remainingPaise = overview.remainingPaise,
                    utilizationPercent = overview.utilizationPercent,
                    alertThresholdPercent = overview.alertThresholdPercent
                )
            }
            items(overview.categoryProgress.take(4), key = { it.categoryName }) { cat ->
                BudgetCard(
                    categoryName = cat.categoryName,
                    spentPaise = cat.spentPaise,
                    limitPaise = cat.limitPaise,
                    remainingPaise = cat.remainingPaise,
                    utilizationPercent = cat.utilizationPercent,
                    alertThresholdPercent = overview.alertThresholdPercent
                )
            }
        }
    }
}
