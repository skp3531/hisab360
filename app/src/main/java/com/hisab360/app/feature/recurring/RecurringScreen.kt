package com.hisab360.app.feature.recurring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.hisab360.app.core.database.CategoryKind
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.StatusBadge
import com.hisab360.app.core.designsystem.SummaryCard
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecurringScreen(
    onBack: () -> Unit,
    viewModel: RecurringViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }

    val activeItems = remember(state.items) { state.items.filter { it.isActive } }
    val monthlyIncomePaise = remember(activeItems) {
        activeItems.filter { it.type == TransactionType.INCOME }.sumOf { it.amountPaise }
    }
    val monthlyExpensePaise = remember(activeItems) {
        activeItems.filter { it.type != TransactionType.INCOME }.sumOf { it.amountPaise }
    }
    val accountNames = remember(state.accounts) { state.accounts.associate { it.id to it.name } }
    val cardNames = remember(state.cards) { state.cards.associate { it.id to it.nickname } }

    Scaffold(
        containerColor = HisabTheme.colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Recurring Transactions") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { showAddDialog = true }) { Text("+ Add") }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.message != null) {
                item {
                    HisabCard {
                        Row(
                            modifier = Modifier.padding(12.dp),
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
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SummaryCard(
                        title = "Monthly Income",
                        value = MoneyFormatter.formatCompactInr(monthlyIncomePaise),
                        valueColor = HisabTheme.colors.income,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryCard(
                        title = "Monthly Expenses",
                        value = MoneyFormatter.formatCompactInr(monthlyExpensePaise),
                        valueColor = HisabTheme.colors.expense,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showAddDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Add Recurring")
                    }
                    OutlinedButton(
                        onClick = viewModel::checkDueNow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Run Due Check")
                    }
                }
            }

            if (state.items.isEmpty()) {
                item {
                    HisabCard {
                        EmptyStateView(
                            title = "No recurring transactions yet",
                            subtitle = "Automate monthly Salary, Rent, SIPs, subscriptions, or EMIs. Due items auto-post once per month on launch.",
                            icon = Icons.Outlined.Autorenew,
                            actionLabel = "Add Monthly Recurring",
                            onAction = { showAddDialog = true }
                        )
                    }
                }
            } else {
                items(state.items, key = { it.id }) { item ->
                    val isIncome = item.type == TransactionType.INCOME
                    val dueDate = DateTimeUtils.toLocalDate(item.nextDueDateEpochMillis)
                    val targetLabel = item.creditCardId?.let { cardNames[it] }
                        ?: item.sourceAccountId?.let { accountNames[it] }
                        ?: item.destinationAccountId?.let { accountNames[it] }
                        ?: "Account"

                    HisabCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = HisabTheme.colors.textPrimary
                                    )
                                    Text(
                                        text = "${item.categoryName} • $targetLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HisabTheme.colors.textSecondary
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = (if (isIncome) "+" else "-") + MoneyFormatter.formatInr(item.amountPaise),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isIncome) HisabTheme.colors.income else HisabTheme.colors.expense,
                                    softWrap = false,
                                    maxLines = 1
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                StatusBadge(
                                    label = "Monthly • Day ${dueDate.dayOfMonth}",
                                    containerColor = HisabTheme.colors.accentContainer,
                                    contentColor = HisabTheme.colors.accent
                                )
                                StatusBadge(
                                    label = "Next due: ${DateTimeUtils.formatDate(dueDate)}",
                                    containerColor = HisabTheme.colors.surfaceMuted,
                                    contentColor = HisabTheme.colors.textSecondary
                                )
                                if (!item.isActive) {
                                    StatusBadge(
                                        label = "Paused",
                                        containerColor = HisabTheme.colors.warningBg,
                                        contentColor = HisabTheme.colors.warning
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (item.isActive) "Active" else "Paused",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HisabTheme.colors.textSecondary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = item.isActive,
                                        onCheckedChange = { viewModel.toggleActive(item.id) }
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { viewModel.postNow(item) }) {
                                        Text("Post Now")
                                    }
                                    IconButton(onClick = { viewModel.deleteRecurring(item.id) }) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete recurring ${item.title}",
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

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var isIncome by remember { mutableStateOf(false) }
        var useCard by remember { mutableStateOf(false) }
        var selectedAccountId by remember { mutableStateOf(state.accounts.firstOrNull()?.id) }
        var selectedCardId by remember { mutableStateOf(state.cards.firstOrNull()?.id) }
        var dayOfMonth by remember { mutableIntStateOf(DateTimeUtils.todayIst().dayOfMonth) }
        var paymentMethod by remember { mutableStateOf(PaymentMethod.AUTO_DEBIT) }

        val categories = remember(isIncome, state.categories) {
            val kind = if (isIncome) CategoryKind.INCOME else CategoryKind.EXPENSE
            state.categories.filter { it.kind == kind }.map { it.name }
                .ifEmpty { if (isIncome) listOf("Salary", "Other Income") else listOf("Rent", "EMI & Loan", "Internet", "Other") }
        }
        var selectedCategory by remember(isIncome) {
            mutableStateOf(categories.firstOrNull() ?: "Other")
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Monthly Recurring") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !isIncome,
                            onClick = { isIncome = false },
                            label = { Text("Expense / SIP / EMI") }
                        )
                        FilterChip(
                            selected = isIncome,
                            onClick = {
                                isIncome = true
                                useCard = false
                            },
                            label = { Text("Income / Salary") }
                        )
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title / Payee") },
                        placeholder = { Text("e.g., Monthly Rent, Mutual Fund SIP, Salary") },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount (₹)") },
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )

                    if (!isIncome && state.cards.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !useCard,
                                onClick = { useCard = false },
                                label = { Text("Bank / Cash") }
                            )
                            FilterChip(
                                selected = useCard,
                                onClick = { useCard = true },
                                label = { Text("Credit Card") }
                            )
                        }
                    }

                    if (!useCard) {
                        Text(if (isIncome) "To Account" else "From Account", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.accounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedAccountId == acc.id,
                                    onClick = { selectedAccountId = acc.id },
                                    label = { Text(acc.name) }
                                )
                            }
                        }
                    } else {
                        Text("Credit Card", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.cards.forEach { card ->
                                FilterChip(
                                    selected = selectedCardId == card.id,
                                    onClick = { selectedCardId = card.id },
                                    label = { Text(card.nickname) }
                                )
                            }
                        }
                    }

                    Text("Category", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        categories.take(8).forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat) }
                            )
                        }
                    }

                    Text("Day of Month", style = MaterialTheme.typography.labelMedium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { dayOfMonth = if (dayOfMonth <= 1) 31 else dayOfMonth - 1 },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("-") }
                        Text(
                            text = "Day $dayOfMonth",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedButton(
                            onClick = { dayOfMonth = if (dayOfMonth >= 31) 1 else dayOfMonth + 1 },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("+") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 5, 10, 15, 28).forEach { d ->
                            FilterChip(
                                selected = dayOfMonth == d,
                                onClick = { dayOfMonth = d },
                                label = { Text("$d") }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addRecurring(
                            title = title,
                            rawAmount = amount,
                            type = if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE,
                            accountId = if (useCard) null else selectedAccountId,
                            creditCardId = if (useCard) selectedCardId else null,
                            categoryName = selectedCategory,
                            paymentMethod = paymentMethod,
                            dayOfMonth = dayOfMonth
                        )
                        showAddDialog = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}
