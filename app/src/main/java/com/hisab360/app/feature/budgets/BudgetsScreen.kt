package com.hisab360.app.feature.budgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.ExpenseRed
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.IncomeGreen
import com.hisab360.app.core.designsystem.WarningAmber
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetsScreen(
    onBack: () -> Unit,
    viewModel: BudgetsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showEditBudget by remember { mutableStateOf(false) }
    var showAddCat by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Budgets • ${DateTimeUtils.formatMonthYear(state.selectedMonth)}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { showEditBudget = true }) {
                        Text(if (state.overview == null) "Set Budget" else "Edit")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(onClick = viewModel::previousMonth) { Text("Prev Month") }
                    OutlinedButton(onClick = { showAddCat = true }) { Text("+ Category") }
                    OutlinedButton(onClick = viewModel::nextMonth) { Text("Next Month") }
                }
            }

            val overview = state.overview
            if (overview == null) {
                item {
                    HisabCard {
                        EmptyStateView(
                            title = "No budget set for this month",
                            subtitle = "Set an overall monthly limit and category caps to track spending utilization.",
                            icon = Icons.Outlined.Savings,
                            actionLabel = "Configure Budget",
                            onAction = { showEditBudget = true }
                        )
                    }
                }
            } else {
                item {
                    val progress = (overview.utilizationPercent / 100f).coerceIn(0f, 1f)
                    val barColor = when {
                        overview.isExceeded -> ExpenseRed
                        overview.isOverThreshold -> WarningAmber
                        else -> IncomeGreen
                    }
                    HisabCard {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Overall Monthly Budget", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "${MoneyFormatter.formatInr(overview.totalSpentPaise)} spent of ${MoneyFormatter.formatInr(overview.overallLimitPaise)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = barColor)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Utilization: ${overview.utilizationPercent}%", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "Remaining: ${MoneyFormatter.formatInr(overview.remainingPaise)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (overview.remainingPaise < 0) ExpenseRed else IncomeGreen
                                )
                            }
                        }
                    }
                }

                items(overview.categoryProgress, key = { it.categoryName }) { item ->
                    val progress = (item.utilizationPercent / 100f).coerceIn(0f, 1f)
                    val color = when {
                        item.isExceeded -> ExpenseRed
                        item.isOverThreshold -> WarningAmber
                        else -> MaterialTheme.colorScheme.primary
                    }
                    HisabCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.categoryName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${MoneyFormatter.formatInr(item.spentPaise, showPaise = false)} / ${MoneyFormatter.formatInr(item.limitPaise, showPaise = false)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = color)
                            Text(
                                text = "${item.utilizationPercent}% used • Remaining ${MoneyFormatter.formatInr(item.remainingPaise, showPaise = false)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.isExceeded) ExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditBudget) {
        var overall by remember {
            mutableStateOf(
                state.overview?.overallLimitPaise?.let { MoneyFormatter.paiseToPlainDecimal(it) } ?: "40000"
            )
        }
        var threshold by remember { mutableStateOf((state.overview?.alertThresholdPercent ?: 80).toString()) }
        val catInputs = remember {
            mutableStateMapOf<String, String>().apply {
                state.overview?.categoryProgress?.forEach {
                    put(it.categoryName, MoneyFormatter.paiseToPlainDecimal(it.limitPaise))
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showEditBudget = false },
            title = { Text("Configure Monthly Budget") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        OutlinedTextField(
                            value = overall,
                            onValueChange = { overall = it },
                            label = { Text("Overall Monthly Limit (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = threshold,
                            onValueChange = { threshold = it },
                            label = { Text("Alert Threshold (%)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true
                        )
                    }
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text("Optional Category Limits (₹):", style = MaterialTheme.typography.labelMedium)
                    }
                    items(state.expenseCategories) { cat ->
                        OutlinedTextField(
                            value = catInputs[cat.name].orEmpty(),
                            onValueChange = { catInputs[cat.name] = it },
                            label = { Text(cat.name) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveBudget(overall, threshold.toIntOrNull() ?: 80, catInputs)
                    showEditBudget = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditBudget = false }) { Text("Cancel") } }
        )
    }

    if (showAddCat) {
        var newCatName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCat = false },
            title = { Text("New Expense Category") },
            text = {
                OutlinedTextField(
                    value = newCatName,
                    onValueChange = { newCatName = it },
                    label = { Text("Category Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addCustomCategory(newCatName)
                    showAddCat = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddCat = false }) { Text("Cancel") } }
        )
    }
}
