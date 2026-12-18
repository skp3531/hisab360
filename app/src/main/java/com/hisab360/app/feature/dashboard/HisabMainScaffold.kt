package com.hisab360.app.feature.dashboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.navigation.HisabRoute
import com.hisab360.app.core.navigation.HisabTab
import com.hisab360.app.feature.accounts.AccountsScreen
import com.hisab360.app.feature.budgets.BudgetsScreen
import com.hisab360.app.feature.creditcards.CreditCardsScreen
import com.hisab360.app.feature.gmail.GmailSyncScreen
import com.hisab360.app.feature.importstatement.StatementImportScreen
import com.hisab360.app.feature.loans.EmisScreen
import com.hisab360.app.feature.recurring.RecurringScreen
import com.hisab360.app.feature.reports.InsightsScreen
import com.hisab360.app.feature.reports.ReportsScreen
import com.hisab360.app.feature.settings.AccountSettingsScreen
import com.hisab360.app.feature.settings.MoreScreen
import com.hisab360.app.feature.settings.SecuritySettingsScreen
import com.hisab360.app.feature.settings.SmsSettingsScreen
import com.hisab360.app.feature.transactions.ActivityScreen
import com.hisab360.app.feature.transactions.DeleteTransactionDialog
import com.hisab360.app.feature.transactions.EditTransactionSheet
import com.hisab360.app.feature.transactions.TransactionDetailsSheet

@Composable
fun HisabMainScaffold(
    pendingStatementUri: android.net.Uri? = null,
    onConsumePendingStatementUri: () -> Unit = {},
    dashboardViewModel: DashboardViewModel = hiltViewModel()
) {
    val navController = rememberNavController()
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route
    val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()

    var showFabMenu by remember { mutableStateOf(false) }
    var activeEntryType by remember { mutableStateOf<TransactionType?>(null) }
    var homeInspectedTxn by remember { mutableStateOf<TransactionEntity?>(null) }
    var homeEditingTxn by remember { mutableStateOf<TransactionEntity?>(null) }
    var homeDeletingTxn by remember { mutableStateOf<TransactionEntity?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(dashboardState.feedbackMessage) {
        dashboardState.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            dashboardViewModel.clearMessages()
        }
    }

    LaunchedEffect(pendingStatementUri) {
        if (pendingStatementUri != null && currentRoute != HisabRoute.ImportStatement.route) {
            navController.navigate(HisabRoute.ImportStatement.route) {
                launchSingleTop = true
            }
        }
    }

    val isMainTab = HisabTab.entries.any { it.route == currentRoute }
    val showQuickFab = currentRoute == HisabTab.Activity.route

    Scaffold(
        containerColor = HisabTheme.colors.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (isMainTab) {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = HisabTheme.colors.border)
                    NavigationBar(
                        containerColor = HisabTheme.colors.surface,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        HisabTab.entries.forEach { tab ->
                            val icon = when (tab) {
                                HisabTab.Home -> Icons.Outlined.Home
                                HisabTab.Activity -> Icons.AutoMirrored.Outlined.ReceiptLong
                                HisabTab.Accounts -> Icons.Outlined.AccountBalanceWallet
                                HisabTab.Insights -> Icons.Outlined.Insights
                                HisabTab.More -> Icons.Outlined.Apps
                            }
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                alwaysShowLabel = true,
                                onClick = {
                                    if (tab == HisabTab.Home) {
                                        val returnedHome = navController.popBackStack(HisabTab.Home.route, inclusive = false)
                                        if (!returnedHome) {
                                            navController.navigate(HisabTab.Home.route) {
                                                popUpTo(0) { inclusive = true }
                                                launchSingleTop = true
                                            }
                                        }
                                    } else {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = false
                                            }
                                            launchSingleTop = true
                                            restoreState = false
                                        }
                                    }
                                },
                                icon = { Icon(icon, contentDescription = tab.label) },
                                label = {
                                    Text(
                                        text = tab.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = HisabTheme.colors.accent,
                                    selectedTextColor = HisabTheme.colors.accent,
                                    indicatorColor = HisabTheme.colors.accentContainer,
                                    unselectedIconColor = HisabTheme.colors.textSecondary,
                                    unselectedTextColor = HisabTheme.colors.textSecondary
                                )
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (showQuickFab) {
                Box {
                    FloatingActionButton(
                        onClick = { showFabMenu = true },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = HisabTheme.colors.accent,
                        contentColor = Color.White
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add transaction")
                    }

                    DropdownMenu(
                        expanded = showFabMenu,
                        onDismissRequest = { showFabMenu = false }
                    ) {
                        val quickOptions = listOf(
                            TransactionType.EXPENSE to "Add Expense",
                            TransactionType.INCOME to "Add Income",
                            TransactionType.TRANSFER to "Transfer Money",
                            TransactionType.LOAN_PAYMENT to "Record EMI Payment",
                            TransactionType.CREDIT_CARD_PAYMENT to "Record Card Payment",
                            TransactionType.REFUND to "Record Refund",
                            TransactionType.BALANCE_ADJUSTMENT to "Balance Adjustment"
                        )
                        quickOptions.forEach { (type, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    showFabMenu = false
                                    dashboardViewModel.clearMessages()
                                    activeEntryType = type
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = HisabTab.Home.route,
            modifier = Modifier.padding(padding)
        ) {
            composable(HisabTab.Home.route) {
                DashboardScreen(
                    state = dashboardState,
                    onPreviousMonth = dashboardViewModel::previousMonth,
                    onNextMonth = dashboardViewModel::nextMonth,
                    onSelectAccount = dashboardViewModel::selectAccountFilter,
                    onOpenActivity = { navController.navigate(HisabTab.Activity.route) },
                    onOpenEmis = { navController.navigate(HisabRoute.Emis.route) },
                    onOpenAccounts = { navController.navigate(HisabTab.Accounts.route) },
                    onOpenCreditCards = { navController.navigate(HisabRoute.CreditCards.createRoute()) },
                    onQuickAddExpense = { activeEntryType = TransactionType.EXPENSE },
                    onQuickAction = { type ->
                        dashboardViewModel.clearMessages()
                        activeEntryType = type
                    },
                    onOpenScan = { navController.navigate(HisabRoute.ImportStatement.route) },
                    onOpenCloudSync = { navController.navigate(HisabRoute.AccountSettings.route) },
                    onInspectTransaction = { homeInspectedTxn = it },
                    onEditTransaction = { homeEditingTxn = it },
                    onVerifyTransaction = { dashboardViewModel.verifyTransaction(it.id) },
                    onDeleteTransaction = { homeDeletingTxn = it }
                )
            }
            composable(HisabTab.Activity.route) {
                ActivityScreen(
                    onOpenStatementImport = { navController.navigate(HisabRoute.ImportStatement.route) }
                )
            }
            composable(HisabTab.Accounts.route) {
                AccountsScreen(
                    onOpenCreditCards = { cardId ->
                        navController.navigate(HisabRoute.CreditCards.createRoute(cardId))
                    }
                )
            }
            composable(HisabTab.Insights.route) {
                InsightsScreen(
                    onOpenBudgets = { navController.navigate(HisabRoute.Budgets.route) },
                    onOpenFullReports = { navController.navigate(HisabRoute.Reports.route) }
                )
            }
            composable(HisabTab.More.route) {
                MoreScreen(
                    onOpenBudgets = { navController.navigate(HisabRoute.Budgets.route) },
                    onOpenRecurring = { navController.navigate(HisabRoute.Recurring.route) },
                    onOpenLoans = { navController.navigate(HisabRoute.Emis.route) },
                    onOpenAccounts = { navController.navigate(HisabTab.Accounts.route) },
                    onOpenCreditCards = { navController.navigate(HisabRoute.CreditCards.createRoute()) },
                    onOpenReports = { navController.navigate(HisabRoute.Reports.route) },
                    onOpenImport = { navController.navigate(HisabRoute.ImportStatement.route) },
                    onOpenAccountSettings = { navController.navigate(HisabRoute.AccountSettings.route) },
                    onOpenSecurity = { navController.navigate(HisabRoute.SecuritySettings.route) },
                    onOpenSmsSettings = { navController.navigate(HisabRoute.SmsSettings.route) },
                    onOpenGmailSync = { navController.navigate(HisabRoute.GmailSync.route) }
                )
            }
            composable(
                route = HisabRoute.CreditCards.route,
                arguments = listOf(
                    navArgument("cardId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { backStackEntry ->
                CreditCardsScreen(
                    initialCardId = backStackEntry.arguments?.getString("cardId"),
                    onBack = { navController.popBackStack() },
                    onOpenGmailSync = { navController.navigate(HisabRoute.GmailSync.route) }
                )
            }
            composable(HisabRoute.Emis.route) {
                EmisScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.Budgets.route) {
                BudgetsScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.Recurring.route) {
                RecurringScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.Reports.route) {
                ReportsScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.ImportStatement.route) {
                StatementImportScreen(
                    onBack = { navController.popBackStack() },
                    initialUri = pendingStatementUri,
                    onConsumeInitialUri = onConsumePendingStatementUri,
                    onOpenGmailSync = { navController.navigate(HisabRoute.GmailSync.route) }
                )
            }
            composable(HisabRoute.AccountSettings.route) {
                AccountSettingsScreen(
                    onBack = { navController.popBackStack() }
                )
            }
            composable(HisabRoute.SecuritySettings.route) {
                SecuritySettingsScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.SmsSettings.route) {
                SmsSettingsScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.GmailSync.route) {
                GmailSyncScreen(onBack = { navController.popBackStack() })
            }
        }
    }

    activeEntryType?.let { entryType ->
        QuickEntrySheet(
            initialType = entryType,
            accounts = dashboardState.accounts,
            cards = dashboardState.cards,
            loans = dashboardState.loans,
            upiApps = dashboardState.upiApps,
            categories = dashboardState.categories,
            errorMessage = dashboardState.errorMessage,
            onDismiss = {
                dashboardViewModel.clearMessages()
                activeEntryType = null
            },
            onSubmit = { type, amount, srcAcc, destAcc, cardId, loanId, cat, merch, desc, method, upiId, ref, dateMs, repeatMonthly, repeatDay ->
                dashboardViewModel.submitQuickTransaction(
                    type = type,
                    rawAmount = amount,
                    sourceAccountId = srcAcc,
                    destinationAccountId = destAcc,
                    creditCardId = cardId,
                    loanId = loanId,
                    categoryName = cat,
                    merchant = merch,
                    description = desc,
                    paymentMethod = method,
                    upiAppId = upiId,
                    referenceNumber = ref,
                    effectiveDateMillis = dateMs,
                    repeatMonthly = repeatMonthly,
                    repeatDayOfMonth = repeatDay,
                    onSuccess = { activeEntryType = null }
                )
            }
        )
    }

    homeInspectedTxn?.let { txn ->
        val accountLabel = dashboardState.accounts.firstOrNull {
            it.id == txn.sourceAccountId || it.id == txn.destinationAccountId
        }?.name
        TransactionDetailsSheet(
            txn = txn,
            accountLabel = accountLabel,
            onDismiss = { homeInspectedTxn = null },
            onEdit = {
                homeEditingTxn = txn
                homeInspectedTxn = null
            },
            onVerify = {
                dashboardViewModel.verifyTransaction(txn.id)
                homeInspectedTxn = null
            },
            onRequestDelete = {
                homeDeletingTxn = txn
                homeInspectedTxn = null
            }
        )
    }

    homeEditingTxn?.let { txn ->
        EditTransactionSheet(
            txn = txn,
            onDismiss = { homeEditingTxn = null },
            onSave = { amount, cat, merch, desc, ref, dateText ->
                dashboardViewModel.editTransaction(txn, amount, cat, merch, desc, ref, dateText)
                homeEditingTxn = null
            }
        )
    }

    homeDeletingTxn?.let { txn ->
        DeleteTransactionDialog(
            txn = txn,
            onDismiss = { homeDeletingTxn = null },
            onConfirmDelete = {
                dashboardViewModel.deleteTransaction(txn.id)
                homeDeletingTxn = null
            }
        )
    }
}
