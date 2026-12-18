package com.hisab360.app.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.hisab360.app.core.database.CategoryKind
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.CategoryEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.database.entity.PaymentAppEntity
import com.hisab360.app.core.designsystem.ExpenseRed
import androidx.compose.foundation.shape.RoundedCornerShape
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.utilities.DateTimeUtils

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickEntrySheet(
    initialType: TransactionType,
    accounts: List<AccountEntity>,
    cards: List<CreditCardEntity>,
    loans: List<LoanEntity>,
    upiApps: List<PaymentAppEntity>,
    categories: List<CategoryEntity>,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSubmit: (
        type: TransactionType,
        rawAmount: String,
        sourceAccountId: String?,
        destinationAccountId: String?,
        creditCardId: String?,
        loanId: String?,
        categoryName: String,
        merchant: String,
        description: String,
        paymentMethod: PaymentMethod,
        upiAppId: String?,
        referenceNumber: String,
        effectiveDateMillis: Long,
        repeatMonthly: Boolean,
        repeatDayOfMonth: Int
    ) -> Unit
) {
    var selectedType by remember { mutableStateOf(initialType) }
    var amountText by remember { mutableStateOf("") }
    var sourceAccountId by remember { mutableStateOf(accounts.firstOrNull()?.id) }
    var destinationAccountId by remember {
        mutableStateOf(
            if (initialType == TransactionType.TRANSFER && accounts.size > 1) accounts[1].id
            else accounts.firstOrNull()?.id
        )
    }
    var selectedCardId by remember { mutableStateOf(cards.firstOrNull()?.id) }
    var selectedLoanId by remember { mutableStateOf(loans.firstOrNull()?.id) }
    var paymentMethod by remember { mutableStateOf(PaymentMethod.UPI) }
    var selectedUpiId by remember { mutableStateOf(upiApps.firstOrNull()?.id) }
    var merchant by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(DateTimeUtils.formatDate(DateTimeUtils.todayIst())) }
    var useCardForExpense by remember { mutableStateOf(false) }
    var isPositiveAdjustment by remember { mutableStateOf(true) }
    var showAdvanced by remember { mutableStateOf(false) }
    var repeatMonthly by remember { mutableStateOf(false) }
    var repeatDayOfMonth by remember { mutableIntStateOf(DateTimeUtils.todayIst().dayOfMonth) }
    var localError by remember { mutableStateOf<String?>(null) }

    val availableCategories = remember(selectedType, categories) {
        val kind = if (selectedType == TransactionType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        val filtered = categories.filter { it.kind == kind }.map { it.name }
        when (selectedType) {
            TransactionType.TRANSFER -> listOf("Self Transfer", "ATM Withdrawal", "Cash Deposit", "Wallet Top-up")
            TransactionType.LOAN_PAYMENT -> listOf("EMI & Loan")
            TransactionType.CREDIT_CARD_PAYMENT -> listOf("Credit Card Bill")
            TransactionType.BALANCE_ADJUSTMENT -> listOf("Balance Adjustment")
            TransactionType.REFUND -> listOf("Refund", "Shopping", "Food", "Travel", "Other")
            else -> filtered.ifEmpty { listOf("Other") }
        }
    }
    var selectedCategory by remember(selectedType) {
        mutableStateOf(availableCategories.firstOrNull() ?: "Other")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = HisabTheme.colors.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = when (selectedType) {
                    TransactionType.EXPENSE -> "Add Expense"
                    TransactionType.INCOME -> "Add Income"
                    TransactionType.TRANSFER -> "Transfer Money"
                    TransactionType.LOAN_PAYMENT -> "Record EMI Payment"
                    TransactionType.CREDIT_CARD_PAYMENT -> "Record Credit Card Payment"
                    TransactionType.REFUND -> "Record Refund"
                    TransactionType.BALANCE_ADJUSTMENT -> "Balance Adjustment"
                    TransactionType.CREDIT_CARD_PURCHASE -> "Credit Card Purchase"
                    TransactionType.LOAN_DISBURSEMENT -> "Loan Disbursement"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("Amount") },
                prefix = { Text("₹ ", fontWeight = FontWeight.SemiBold) },
                placeholder = { Text("1,250.00") },
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (selectedType == TransactionType.EXPENSE && cards.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useCardForExpense,
                        onClick = { useCardForExpense = false },
                        label = { Text("Bank / Cash / UPI") }
                    )
                    FilterChip(
                        selected = useCardForExpense,
                        onClick = {
                            useCardForExpense = true
                            paymentMethod = PaymentMethod.CREDIT_CARD
                        },
                        label = { Text("Credit Card") }
                    )
                }
            }

            if (selectedType == TransactionType.TRANSFER && accounts.size >= 2) {
                Text("Quick Transfer Presets", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val cashAcc = accounts.firstOrNull { it.type == com.hisab360.app.core.database.AccountType.CASH }
                    val bankAcc = accounts.firstOrNull { it.type != com.hisab360.app.core.database.AccountType.CASH }
                    if (cashAcc != null && bankAcc != null) {
                        FilterChip(
                            selected = sourceAccountId == bankAcc.id && destinationAccountId == cashAcc.id,
                            onClick = {
                                sourceAccountId = bankAcc.id
                                destinationAccountId = cashAcc.id
                                selectedCategory = "ATM Withdrawal"
                                merchant = "ATM Cash Withdrawal"
                            },
                            label = { Text("Cash Withdrawal (ATM)") }
                        )
                        FilterChip(
                            selected = sourceAccountId == cashAcc.id && destinationAccountId == bankAcc.id,
                            onClick = {
                                sourceAccountId = cashAcc.id
                                destinationAccountId = bankAcc.id
                                selectedCategory = "Cash Deposit"
                                merchant = "Cash Deposit to Bank"
                            },
                            label = { Text("Cash Deposit") }
                        )
                    }
                }
            }

            if (selectedType == TransactionType.BALANCE_ADJUSTMENT) {
                Text("Adjustment Direction", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isPositiveAdjustment,
                        onClick = { isPositiveAdjustment = true },
                        label = { Text("Increase (+)") }
                    )
                    FilterChip(
                        selected = !isPositiveAdjustment,
                        onClick = { isPositiveAdjustment = false },
                        label = { Text("Decrease (-)") }
                    )
                }
            }

            if ((selectedType == TransactionType.EXPENSE && !useCardForExpense) ||
                selectedType == TransactionType.TRANSFER ||
                selectedType == TransactionType.LOAN_PAYMENT ||
                selectedType == TransactionType.CREDIT_CARD_PAYMENT ||
                selectedType == TransactionType.BALANCE_ADJUSTMENT
            ) {
                Text(
                    text = if (selectedType == TransactionType.BALANCE_ADJUSTMENT) "Account to Adjust" else "From Account",
                    style = MaterialTheme.typography.labelMedium
                )
                if (accounts.isEmpty()) {
                    Text("No active accounts found. Add an account in the Accounts tab first.", color = ExpenseRed, style = MaterialTheme.typography.bodySmall)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        accounts.forEach { acc ->
                            FilterChip(
                                selected = sourceAccountId == acc.id,
                                onClick = { sourceAccountId = acc.id },
                                label = { Text(acc.name) }
                            )
                        }
                    }
                }
            }

            if (selectedType == TransactionType.INCOME ||
                selectedType == TransactionType.TRANSFER ||
                selectedType == TransactionType.REFUND
            ) {
                Text("To Account", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.forEach { acc ->
                        FilterChip(
                            selected = destinationAccountId == acc.id,
                            onClick = { destinationAccountId = acc.id },
                            label = { Text(acc.name) }
                        )
                    }
                }
            }

            if ((selectedType == TransactionType.EXPENSE && useCardForExpense) ||
                selectedType == TransactionType.CREDIT_CARD_PAYMENT ||
                selectedType == TransactionType.CREDIT_CARD_PURCHASE
            ) {
                Text("Credit Card", style = MaterialTheme.typography.labelMedium)
                if (cards.isEmpty()) {
                    Text("No credit cards found. Add a card in the Accounts tab.", color = ExpenseRed, style = MaterialTheme.typography.bodySmall)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        cards.forEach { card ->
                            FilterChip(
                                selected = selectedCardId == card.id,
                                onClick = { selectedCardId = card.id },
                                label = { Text("${card.nickname} ${card.maskedNumber}") }
                            )
                        }
                    }
                }
            }

            if (selectedType == TransactionType.LOAN_PAYMENT) {
                Text("Loan", style = MaterialTheme.typography.labelMedium)
                if (loans.isEmpty()) {
                    Text("No active loans found. Add a loan in the EMIs tab.", color = ExpenseRed, style = MaterialTheme.typography.bodySmall)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        loans.forEach { loan ->
                            FilterChip(
                                selected = selectedLoanId == loan.id,
                                onClick = { selectedLoanId = loan.id },
                                label = { Text(loan.name) }
                            )
                        }
                    }
                }
            }

            if (!useCardForExpense && (selectedType == TransactionType.EXPENSE || selectedType == TransactionType.INCOME)) {
                Text("Payment Method", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        PaymentMethod.UPI to "UPI",
                        PaymentMethod.BANK_TRANSFER to "Bank",
                        PaymentMethod.CASH to "Cash",
                        PaymentMethod.DEBIT_CARD to "Debit Card"
                    ).forEach { (method, label) ->
                        FilterChip(
                            selected = paymentMethod == method,
                            onClick = { paymentMethod = method },
                            label = { Text(label) }
                        )
                    }
                }
                if (paymentMethod == PaymentMethod.UPI && upiApps.isNotEmpty()) {
                    Text("UPI App", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        upiApps.forEach { app ->
                            FilterChip(
                                selected = selectedUpiId == app.id,
                                onClick = { selectedUpiId = app.id },
                                label = { Text(app.displayName) }
                            )
                        }
                    }
                }
            }

            Text("Category", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                availableCategories.take(10).forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }

            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it },
                label = { Text("Merchant / Payee") },
                placeholder = { Text("e.g., DMart, Swiggy, Salary") },
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (selectedType == TransactionType.EXPENSE || selectedType == TransactionType.INCOME) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Repeat Monthly", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        Text(
                            "Auto-post on the selected day each month",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                    }
                    Switch(
                        checked = repeatMonthly,
                        onCheckedChange = { enabled ->
                            repeatMonthly = enabled
                            if (enabled) {
                                DateTimeUtils.parseDisplayDate(dateText)?.let {
                                    repeatDayOfMonth = it.dayOfMonth
                                }
                            }
                        }
                    )
                }

                if (repeatMonthly) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Day of Month (1–31)", style = MaterialTheme.typography.labelMedium)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { repeatDayOfMonth = if (repeatDayOfMonth <= 1) 31 else repeatDayOfMonth - 1 },
                                shape = RoundedCornerShape(10.dp)
                            ) { Text("-") }
                            Text(
                                text = "Day $repeatDayOfMonth",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            OutlinedButton(
                                onClick = { repeatDayOfMonth = if (repeatDayOfMonth >= 31) 1 else repeatDayOfMonth + 1 },
                                shape = RoundedCornerShape(10.dp)
                            ) { Text("+") }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1, 5, 10, 15, 28).forEach { day ->
                                FilterChip(
                                    selected = repeatDayOfMonth == day,
                                    onClick = { repeatDayOfMonth = day },
                                    label = { Text("$day") }
                                )
                            }
                        }
                    }
                }
            }

            TextButton(onClick = { showAdvanced = !showAdvanced }) {
                Text(if (showAdvanced) "Hide Date, Reference & Notes" else "Add Date, Reference & Notes (Optional)")
            }

            if (showAdvanced) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = dateText,
                        onValueChange = { dateText = it },
                        label = { Text("Date (DD/MM/YYYY)") },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = reference,
                        onValueChange = { reference = it },
                        label = { Text("UTR / Ref") },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Notes") },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val displayedError = localError ?: errorMessage
            if (displayedError != null) {
                Text(
                    text = displayedError,
                    color = ExpenseRed,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = {
                        val parsedDate = DateTimeUtils.parseDisplayDate(dateText)
                        if (parsedDate == null) {
                            localError = "Enter a valid date in DD/MM/YYYY format"
                            return@Button
                        }
                        localError = null
                        val effectiveMillis = DateTimeUtils.toStartOfDayEpochMillis(parsedDate)
                        val resolvedType = if (selectedType == TransactionType.EXPENSE && useCardForExpense) {
                            TransactionType.CREDIT_CARD_PURCHASE
                        } else selectedType
                        val resolvedSource = when {
                            useCardForExpense -> null
                            resolvedType == TransactionType.BALANCE_ADJUSTMENT && isPositiveAdjustment -> null
                            else -> sourceAccountId
                        }
                        val resolvedDest = when {
                            resolvedType == TransactionType.BALANCE_ADJUSTMENT && isPositiveAdjustment -> sourceAccountId
                            resolvedType == TransactionType.BALANCE_ADJUSTMENT && !isPositiveAdjustment -> null
                            else -> destinationAccountId
                        }
                        onSubmit(
                            resolvedType,
                            amountText,
                            resolvedSource,
                            resolvedDest,
                            if (useCardForExpense || resolvedType == TransactionType.CREDIT_CARD_PAYMENT || resolvedType == TransactionType.CREDIT_CARD_PURCHASE) selectedCardId else null,
                            if (resolvedType == TransactionType.LOAN_PAYMENT) selectedLoanId else null,
                            selectedCategory,
                            merchant,
                            description,
                            paymentMethod,
                            if (paymentMethod == PaymentMethod.UPI) selectedUpiId else null,
                            reference,
                            effectiveMillis,
                            repeatMonthly && (selectedType == TransactionType.EXPENSE || selectedType == TransactionType.INCOME),
                            repeatDayOfMonth
                        )
                    }
                ) {
                    Text("Save Entry")
                }
            }
        }
    }
}
