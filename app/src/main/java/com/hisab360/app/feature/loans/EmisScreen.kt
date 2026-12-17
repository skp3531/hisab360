package com.hisab360.app.feature.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import com.hisab360.app.core.database.InterestRateType
import com.hisab360.app.core.database.LoanType
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.HisabCard
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.LoanCard
import com.hisab360.app.core.designsystem.SummaryCard
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.domain.accounting.LoanEmiCalculator

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun EmisScreen(
    onBack: () -> Unit = {},
    viewModel: LoansViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAddLoan by remember { mutableStateOf(false) }
    var payTargetLoan by remember { mutableStateOf<LoanEntity?>(null) }
    var rateTargetLoan by remember { mutableStateOf<LoanEntity?>(null) }

    val totalOutstanding = remember(state.loans) { state.loans.sumOf { it.outstandingPrincipalPaise } }
    val totalMonthlyEmi = remember(state.loans) { state.loans.sumOf { it.emiAmountPaise } }
    val nextDueText = remember(state.loans) {
        val day = state.loans.minOfOrNull { it.dueDayOfMonth }
        if (day != null) "Day $day" else "—"
    }

    Scaffold(
        containerColor = HisabTheme.colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Loans & EMIs") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { showAddLoan = true }) { Text("+ Add Loan") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = HisabTheme.colors.background)
            )
        }
    ) { padding ->
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (state.message != null) {
            item {
                HisabCard {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(state.message.orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::clearMessage) { Text("OK") }
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SummaryCard(
                    title = "Total Outstanding",
                    value = MoneyFormatter.formatCompactInr(totalOutstanding),
                    modifier = Modifier.weight(1f)
                )
                SummaryCard(
                    title = "Monthly EMI",
                    value = MoneyFormatter.formatCompactInr(totalMonthlyEmi),
                    supportingText = "Next due: $nextDueText",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            SectionHeader(
                title = "Active Loans",
                actionLabel = "+ Add Loan",
                onActionClick = { showAddLoan = true }
            )
        }

        if (state.loans.isEmpty()) {
            item {
                HisabCard {
                    EmptyStateView(
                        title = "No loans tracked",
                        subtitle = "Add home, personal, vehicle, education or zero-interest loans with auto-generated EMI schedules.",
                        icon = Icons.Outlined.AccountBalance,
                        actionLabel = "Add Loan",
                        onAction = { showAddLoan = true }
                    )
                }
            }
        } else {
            items(state.loans, key = { it.id }) { loan ->
                val paidPct = if (loan.originalPrincipalPaise > 0L) {
                    ((loan.originalPrincipalPaise - loan.outstandingPrincipalPaise).toFloat() / loan.originalPrincipalPaise.toFloat()).coerceIn(0f, 1f)
                } else 0f

                LoanCard(
                    name = loan.name,
                    lenderSubtitle = "${loan.lenderName} • ${loan.loanType.name} • ${loan.interestRateBps / 100.0}% p.a.",
                    outstandingPaise = loan.outstandingPrincipalPaise,
                    emiPaise = loan.emiAmountPaise,
                    nextDueDateText = "Due day ${loan.dueDayOfMonth}",
                    repaymentFraction = paidPct,
                    onScheduleClick = { viewModel.selectLoanForSchedule(loan.id) },
                    onPayClick = { payTargetLoan = loan },
                    onRateClick = { rateTargetLoan = loan }
                )
            }
        }

        if (state.cardEmiPlans.isNotEmpty()) {
            item {
                SectionHeader(title = "Credit Card EMI Plans")
            }
            items(state.cardEmiPlans, key = { it.id }) { plan ->
                HisabCard {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(plan.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${plan.remainingInstallments}/${plan.tenureMonths} instalments left • ${plan.interestRateBps / 100.0}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(MoneyFormatter.formatInr(plan.monthlyEmiPaise), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Bal: ${MoneyFormatter.formatInr(plan.outstandingLiabilityPaise, showPaise = false)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
    }

    if (showAddLoan) {
        var name by remember { mutableStateOf("") }
        var lender by remember { mutableStateOf("") }
        var ref by remember { mutableStateOf("") }
        var loanType by remember { mutableStateOf(LoanType.PERSONAL) }
        var rateType by remember { mutableStateOf(InterestRateType.REDUCING_BALANCE) }
        var principal by remember { mutableStateOf("") }
        var rate by remember { mutableStateOf("10.5") }
        var tenure by remember { mutableStateOf("24") }
        var dueDay by remember { mutableStateOf("5") }
        var linkedAcc by remember { mutableStateOf(state.accounts.firstOrNull()?.id) }
        var recordDisbursement by remember { mutableStateOf(false) }

        val previewEmi = remember(principal, rate, tenure, rateType) {
            val p = MoneyFormatter.parseToPaise(principal)
            val t = tenure.toIntOrNull()
            val bps = ((rate.toDoubleOrNull() ?: 0.0) * 100).toInt().coerceAtLeast(0)
            if (p != null && p > 0L && t != null && t > 0) {
                runCatching { LoanEmiCalculator.calculateMonthlyEmiPaise(p, bps, t, rateType) }.getOrNull()
            } else null
        }

        AlertDialog(
            onDismissRequest = { showAddLoan = false },
            title = { Text("Add Loan") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Loan Name") }, singleLine = true)
                    }
                    item {
                        OutlinedTextField(value = lender, onValueChange = { lender = it }, label = { Text("Lender / Bank") }, singleLine = true)
                    }
                    item {
                        OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("Loan Account / Ref No.") }, singleLine = true)
                    }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LoanType.entries.forEach { t ->
                                FilterChip(selected = loanType == t, onClick = { loanType = t }, label = { Text(t.name) })
                            }
                        }
                    }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            InterestRateType.entries.forEach { r ->
                                FilterChip(selected = rateType == r, onClick = { rateType = r }, label = { Text(r.name.replace('_', ' ')) })
                            }
                        }
                    }
                    item {
                        OutlinedTextField(value = principal, onValueChange = { principal = it }, label = { Text("Principal (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("Rate % p.a.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = tenure, onValueChange = { tenure = it }, label = { Text("Tenure (mo)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                    item {
                        OutlinedTextField(value = dueDay, onValueChange = { dueDay = it }, label = { Text("Due Day (1-31)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    }
                    if (previewEmi != null) {
                        item {
                            Text(
                                "Estimated Monthly EMI: ${MoneyFormatter.formatInr(previewEmi)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (state.accounts.isNotEmpty()) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = recordDisbursement, onCheckedChange = { recordDisbursement = it })
                                Text("Credit disbursement to ${state.accounts.firstOrNull { it.id == linkedAcc }?.name ?: "account"}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addLoan(
                        name = name,
                        lenderName = lender,
                        referenceNumber = ref,
                        loanType = loanType,
                        linkedAccountId = linkedAcc,
                        principalRaw = principal,
                        ratePercentRaw = rate,
                        rateType = rateType,
                        tenureMonths = tenure.toIntOrNull() ?: 12,
                        dueDay = dueDay.toIntOrNull() ?: 5,
                        recordDisbursement = recordDisbursement
                    )
                    showAddLoan = false
                }) { Text("Save Loan") }
            },
            dismissButton = { TextButton(onClick = { showAddLoan = false }) { Text("Cancel") } }
        )
    }

    if (state.selectedLoanId != null) {
        AlertDialog(
            onDismissRequest = { viewModel.selectLoanForSchedule(null) },
            title = { Text("Amortization Schedule") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.selectedLoanSchedule, key = { it.id }) { inst ->
                        HisabCard {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("#${inst.installmentNumber} • ${DateTimeUtils.formatDate(inst.dueDateEpochMillis)}", style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        "P: ${MoneyFormatter.formatInr(inst.principalComponentPaise, showPaise = false)} | I: ${MoneyFormatter.formatInr(inst.interestComponentPaise, showPaise = false)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(MoneyFormatter.formatInr(inst.totalDuePaise), style = MaterialTheme.typography.titleSmall)
                                    Text(inst.status.name, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.selectLoanForSchedule(null) }) { Text("Close") }
            }
        )
    }

    payTargetLoan?.let { loan ->
        var amount by remember { mutableStateOf(MoneyFormatter.paiseToPlainDecimal(loan.emiAmountPaise)) }
        var sourceAccId by remember { mutableStateOf(loan.linkedBankAccountId ?: state.accounts.firstOrNull()?.id.orEmpty()) }
        var isPrepay by remember { mutableStateOf(false) }
        var isForeclose by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { payTargetLoan = null },
            title = { Text("Pay ${loan.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Payment Amount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.accounts.forEach { acc ->
                            FilterChip(selected = sourceAccId == acc.id, onClick = { sourceAccId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !isPrepay && !isForeclose, onClick = { isPrepay = false; isForeclose = false }, label = { Text("Regular EMI") })
                        FilterChip(selected = isPrepay, onClick = { isPrepay = true; isForeclose = false }, label = { Text("Prepay") })
                        FilterChip(selected = isForeclose, onClick = {
                            isForeclose = true
                            isPrepay = false
                            amount = MoneyFormatter.paiseToPlainDecimal(loan.outstandingPrincipalPaise)
                        }, label = { Text("Foreclose") })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (sourceAccId.isNotBlank()) {
                            viewModel.recordPayment(loan.id, sourceAccId, amount, isPrepay, isForeclose)
                        }
                        payTargetLoan = null
                    },
                    enabled = sourceAccId.isNotBlank()
                ) { Text("Post Payment") }
            },
            dismissButton = { TextButton(onClick = { payTargetLoan = null }) { Text("Cancel") } }
        )
    }

    rateTargetLoan?.let { loan ->
        var newRate by remember { mutableStateOf((loan.interestRateBps / 100.0).toString()) }
        AlertDialog(
            onDismissRequest = { rateTargetLoan = null },
            title = { Text("Update Floating Rate") },
            text = {
                OutlinedTextField(
                    value = newRate,
                    onValueChange = { newRate = it },
                    label = { Text("New Annual Rate (%)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateFloatingRate(loan.id, newRate)
                    rateTargetLoan = null
                }) { Text("Recalculate") }
            },
            dismissButton = { TextButton(onClick = { rateTargetLoan = null }) { Text("Cancel") } }
        )
    }
}
