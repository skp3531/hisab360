package com.hisab360.app.feature.reports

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisab360.app.core.designsystem.ExpenseRed
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.IncomeGreen
import androidx.compose.material3.TopAppBarDefaults
import com.hisab360.app.core.designsystem.FilterChipsRow
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.LoadingStateView
import com.hisab360.app.core.designsystem.MonthSelectorBar
import com.hisab360.app.core.designsystem.SummaryCard
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    onBack: () -> Unit,
    viewModel: ReportsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        containerColor = HisabTheme.colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Reports") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = HisabTheme.colors.background)
            )
        }
    ) { padding ->
        val snap = state.snapshot
        if (snap == null) {
            LoadingStateView(modifier = Modifier.padding(padding))
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                MonthSelectorBar(
                    monthLabel = DateTimeUtils.formatMonthYear(state.selectedMonth),
                    onPrevious = viewModel::previousMonth,
                    onNext = viewModel::nextMonth
                )
            }

            if (state.accounts.isNotEmpty()) {
                item {
                    val chips = listOf<String?>(null) + state.accounts.map { it.id }
                    FilterChipsRow(
                        items = chips,
                        selectedItem = state.accountFilterId,
                        labelOf = { id ->
                            if (id == null) "All Accounts"
                            else state.accounts.firstOrNull { it.id == id }?.name ?: "Account"
                        },
                        onSelect = viewModel::selectAccount
                    )
                }
            }

            if (state.exportStatus != null) {
                item {
                    HisabCard {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(state.exportStatus.orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::clearStatus) { Text("OK") }
                        }
                    }
                }
            }

            // Export buttons
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.exportAndShare(context, "PDF") }, modifier = Modifier.weight(1f)) { Text("PDF") }
                    OutlinedButton(onClick = { viewModel.exportAndShare(context, "CSV") }, modifier = Modifier.weight(1f)) { Text("CSV") }
                    OutlinedButton(onClick = { viewModel.exportAndShare(context, "XLSX") }, modifier = Modifier.weight(1f)) { Text("XLSX") }
                }
            }

            // Monthly Summary Card
            item {
                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Monthly Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("Income", style = MaterialTheme.typography.labelSmall)
                                Text(MoneyFormatter.formatInr(snap.incomePaise), color = IncomeGreen, fontWeight = FontWeight.Bold)
                            }
                            Column {
                                Text("Expenses", style = MaterialTheme.typography.labelSmall)
                                Text(MoneyFormatter.formatInr(snap.expensePaise), color = ExpenseRed, fontWeight = FontWeight.Bold)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Surplus (${snap.savingsRatePercent}%)", style = MaterialTheme.typography.labelSmall)
                                Text(MoneyFormatter.formatInr(snap.netSavingsPaise), fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Yearly (${snap.selectedMonth.year}): Income ${MoneyFormatter.formatCompactInr(snap.yearlyIncomePaise)} • Expenses ${MoneyFormatter.formatCompactInr(snap.yearlyExpensePaise)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 6-Month Cash Flow Bar Chart
            item {
                val maxVal = max(1L, snap.sixMonthCashFlow.maxOfOrNull { max(it.incomePaise, it.expensePaise) } ?: 1L)
                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("6-Month Cash Flow", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(modifier = Modifier.width(10.dp).height(10.dp).background(IncomeGreen, RoundedCornerShape(2.dp)))
                                    Text("Income", style = MaterialTheme.typography.labelSmall)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(modifier = Modifier.width(10.dp).height(10.dp).background(ExpenseRed, RoundedCornerShape(2.dp)))
                                    Text("Expense", style = MaterialTheme.typography.labelSmall)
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
                                        color = if (pt.netSavingsPaise >= 0L) IncomeGreen else ExpenseRed
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.height(95.dp),
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(12.dp)
                                                .height((90 * incFrac).dp)
                                                .background(IncomeGreen, RoundedCornerShape(4.dp))
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(12.dp)
                                                .height((90 * expFrac).dp)
                                                .background(ExpenseRed, RoundedCornerShape(4.dp))
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(pt.yearMonth.month.name.take(3), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }

            // Category Breakdown
            if (snap.categoryBreakdown.isNotEmpty()) {
                item { SectionHeader(title = "Spending by Category") }
                items(snap.categoryBreakdown) { cat ->
                    HisabCard {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(cat.categoryName, style = MaterialTheme.typography.titleSmall)
                                Text("${MoneyFormatter.formatInr(cat.totalPaise)} (${cat.percentage}%)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            }
                            LinearProgressIndicator(
                                progress = { (cat.percentage / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Bank & UPI Channels
            if (snap.upiBreakdown.isNotEmpty() || snap.accountBreakdown.isNotEmpty()) {
                item { SectionHeader(title = "Spending by Bank & UPI") }
                item {
                    HisabCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            snap.accountBreakdown.forEach { ch ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(ch.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(MoneyFormatter.formatInr(ch.totalPaise), fontWeight = FontWeight.SemiBold)
                                }
                            }
                            snap.upiBreakdown.forEach { ch ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("UPI: ${ch.label}", style = MaterialTheme.typography.bodyMedium)
                                    Text(MoneyFormatter.formatInr(ch.totalPaise), fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            // Debt & Credit Utilization
            item {
                HisabCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Loans & Credit Utilization", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("Loan Outstanding: ${MoneyFormatter.formatInr(snap.totalLoanOutstandingPaise)}")
                        Text("Monthly EMI Commitment: ${MoneyFormatter.formatInr(snap.monthlyEmiCommitmentPaise)}")
                        Text("Card Outstanding: ${MoneyFormatter.formatInr(snap.totalCardOutstandingPaise)} / ${MoneyFormatter.formatInr(snap.totalCardLimitPaise)} (${snap.cardUtilizationPercent}%)")
                    }
                }
            }
        }
    }
}
