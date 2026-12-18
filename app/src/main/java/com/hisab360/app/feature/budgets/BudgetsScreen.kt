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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TopAppBarDefaults
import com.hisab360.app.core.designsystem.BudgetCard
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.MonthSelectorBar
import com.hisab360.app.core.designsystem.SummaryCard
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
    var prefillFromLastMonth by remember { mutableStateOf(false) }
    var showAddCat by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = HisabTheme.colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Budgets") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { showAddCat = true }) { Text("+ Category") }
                    TextButton(onClick = {
                        prefillFromLastMonth = false
                        showEditBudget = true
                    }) {
                        Text("Set Budget")
                    }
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
                MonthSelectorBar(
                    monthLabel = DateTimeUtils.formatMonthYear(state.selectedMonth),
                    onPrevious = viewModel::previousMonth,
                    onNext = viewModel::nextMonth
                )
            }

            val overview = state.overview
            if (overview == null) {
                item {
                    HisabCard {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            EmptyStateView(
                                title = "No budget set for this month",
                                subtitle = "Set a monthly budget and optional category caps to monitor spending.",
                                icon = Icons.Outlined.Savings,
                                actionLabel = "Set Budget",
                                onAction = {
                                    prefillFromLastMonth = false
                                    showEditBudget = true
                                }
                            )
                            OutlinedButton(
                                onClick = {
                                    if (state.lastMonthSuggestion != null) {
                                        prefillFromLastMonth = true
                                        showEditBudget = true
                                    } else {
                                        viewModel.notifyNoLastMonthData()
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.padding(bottom = 20.dp)
                            ) {
                                Text("Auto-suggest from last month")
                            }
                        }
                    }
                }
            } else {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SummaryCard(
                            title = "Monthly Budget",
                            value = MoneyFormatter.formatCompactInr(overview.overallLimitPaise),
                            modifier = Modifier.weight(1f)
                        )
                        SummaryCard(
                            title = "Total Spent",
                            value = MoneyFormatter.formatCompactInr(overview.totalSpentPaise),
                            valueColor = HisabTheme.colors.expense,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryCard(
                            title = "Remaining",
                            value = MoneyFormatter.formatCompactInr(overview.remainingPaise),
                            valueColor = if (overview.remainingPaise < 0L) HisabTheme.colors.expense else HisabTheme.colors.income,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item {
                    BudgetCard(
                        categoryName = "Overall Monthly Budget",
                        spentPaise = overview.totalSpentPaise,
                        limitPaise = overview.overallLimitPaise,
                        remainingPaise = overview.remainingPaise,
                        utilizationPercent = overview.utilizationPercent,
                        alertThresholdPercent = overview.alertThresholdPercent
                    )
                }

                items(overview.categoryProgress, key = { it.categoryName }) { item ->
                    BudgetCard(
                        categoryName = item.categoryName,
                        spentPaise = item.spentPaise,
                        limitPaise = item.limitPaise,
                        remainingPaise = item.remainingPaise,
                        utilizationPercent = item.utilizationPercent,
                        alertThresholdPercent = overview.alertThresholdPercent
                    )
                }
            }
        }
    }

    if (showEditBudget) {
        val suggestion = state.lastMonthSuggestion
        var overall by remember(showEditBudget, prefillFromLastMonth) {
            mutableStateOf(
                if (prefillFromLastMonth && suggestion != null) {
                    MoneyFormatter.paiseToPlainDecimal(suggestion.overallLimitPaise)
                } else {
                    state.overview?.overallLimitPaise?.let { MoneyFormatter.paiseToPlainDecimal(it) } ?: "40000"
                }
            )
        }
        var threshold by remember(showEditBudget) {
            mutableStateOf((state.overview?.alertThresholdPercent ?: 80).toString())
        }
        var suggestionNote by remember(showEditBudget) {
            mutableStateOf(
                if (prefillFromLastMonth && suggestion != null) {
                    "Pre-filled from ${DateTimeUtils.formatMonthYear(suggestion.sourceMonth)} spending"
                } else null
            )
        }
        val catInputs = remember(showEditBudget, prefillFromLastMonth) {
            mutableStateMapOf<String, String>().apply {
                if (prefillFromLastMonth && suggestion != null) {
                    suggestion.categoryLimits.forEach { (cat, paise) ->
                        put(cat, MoneyFormatter.paiseToPlainDecimal(paise))
                    }
                } else {
                    state.overview?.categoryProgress?.forEach {
                        put(it.categoryName, MoneyFormatter.paiseToPlainDecimal(it.limitPaise))
                    }
                }
            }
        }

        AlertDialog(
            onDismissRequest = {
                prefillFromLastMonth = false
                showEditBudget = false
            },
            title = { Text("Configure Monthly Budget") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        OutlinedButton(
                            onClick = {
                                if (suggestion != null) {
                                    overall = MoneyFormatter.paiseToPlainDecimal(suggestion.overallLimitPaise)
                                    catInputs.clear()
                                    suggestion.categoryLimits.forEach { (cat, paise) ->
                                        catInputs[cat] = MoneyFormatter.paiseToPlainDecimal(paise)
                                    }
                                    suggestionNote = "Pre-filled from ${DateTimeUtils.formatMonthYear(suggestion.sourceMonth)} spending"
                                } else {
                                    suggestionNote = "No spending data found for ${DateTimeUtils.formatMonthYear(state.selectedMonth.minusMonths(1))}"
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Auto-suggest from last month")
                        }
                    }
                    if (suggestionNote != null) {
                        item {
                            Text(
                                text = suggestionNote.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (suggestion != null) HisabTheme.colors.accent else HisabTheme.colors.warning
                            )
                        }
                    }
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
                    prefillFromLastMonth = false
                    showEditBudget = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    prefillFromLastMonth = false
                    showEditBudget = false
                }) { Text("Cancel") }
            }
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
