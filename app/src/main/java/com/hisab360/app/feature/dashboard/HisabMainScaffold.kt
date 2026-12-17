package com.hisab360.app.feature.dashboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.navigation.HisabRoute
import com.hisab360.app.core.navigation.HisabTab
import com.hisab360.app.feature.accounts.AccountsScreen
import com.hisab360.app.feature.budgets.BudgetsScreen
import com.hisab360.app.feature.importstatement.StatementImportScreen
import com.hisab360.app.feature.loans.EmisScreen
import com.hisab360.app.feature.reports.ReportsScreen
import com.hisab360.app.feature.settings.CloudSyncScreen
import com.hisab360.app.feature.settings.MoreScreen
import com.hisab360.app.feature.settings.SecuritySettingsScreen
import com.hisab360.app.feature.settings.SmsSettingsScreen
import com.hisab360.app.feature.transactions.ActivityScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HisabMainScaffold(
    dashboardViewModel: DashboardViewModel = hiltViewModel()
) {
    val navController = rememberNavController()
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route
    val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()

    var showFabMenu by remember { mutableStateOf(false) }
    var activeEntryType by remember { mutableStateOf<TransactionType?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(dashboardState.feedbackMessage) {
        dashboardState.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            dashboardViewModel.clearMessages()
        }
    }

    val isMainTab = HisabTab.entries.any { it.route == currentRoute }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (isMainTab) {
                TopAppBar(
                    title = {
                        Column {
                            Text("Hisab 360", fontWeight = FontWeight.Bold)
                            Text(
                                "Your Money. One Dashboard.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (isMainTab) {
                NavigationBar {
                    HisabTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            HisabTab.Home -> Icons.Outlined.Home
                            HisabTab.Activity -> Icons.AutoMirrored.Outlined.ReceiptLong
                            HisabTab.Accounts -> Icons.Outlined.AccountBalanceWallet
                            HisabTab.Emis -> Icons.Outlined.EventRepeat
                            HisabTab.More -> Icons.Outlined.Apps
                        }
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (isMainTab) {
                Box {
                    FloatingActionButton(
                        onClick = { showFabMenu = true },
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Quick Add")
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
                            TransactionType.CREDIT_CARD_PAYMENT to "Record Credit Card Payment",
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
                    onOpenEmis = { navController.navigate(HisabTab.Emis.route) },
                    onOpenAccounts = { navController.navigate(HisabTab.Accounts.route) },
                    onQuickAddExpense = { activeEntryType = TransactionType.EXPENSE }
                )
            }
            composable(HisabTab.Activity.route) {
                ActivityScreen(
                    onOpenStatementImport = { navController.navigate(HisabRoute.ImportStatement.route) }
                )
            }
            composable(HisabTab.Accounts.route) {
                AccountsScreen()
            }
            composable(HisabTab.Emis.route) {
                EmisScreen()
            }
            composable(HisabTab.More.route) {
                MoreScreen(
                    onOpenBudgets = { navController.navigate(HisabRoute.Budgets.route) },
                    onOpenReports = { navController.navigate(HisabRoute.Reports.route) },
                    onOpenImport = { navController.navigate(HisabRoute.ImportStatement.route) },
                    onOpenCloudSync = { navController.navigate(HisabRoute.CloudSync.route) },
                    onOpenSecurity = { navController.navigate(HisabRoute.SecuritySettings.route) },
                    onOpenSmsSettings = { navController.navigate(HisabRoute.SmsSettings.route) }
                )
            }
            composable(HisabRoute.Budgets.route) {
                BudgetsScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.Reports.route) {
                ReportsScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.ImportStatement.route) {
                StatementImportScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.CloudSync.route) {
                CloudSyncScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.SecuritySettings.route) {
                SecuritySettingsScreen(onBack = { navController.popBackStack() })
            }
            composable(HisabRoute.SmsSettings.route) {
                SmsSettingsScreen(onBack = { navController.popBackStack() })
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
            onSubmit = { type, amount, srcAcc, destAcc, cardId, loanId, cat, merch, desc, method, upiId, ref, dateMs ->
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
                    onSuccess = { activeEntryType = null }
                )
            }
        )
    }
}
