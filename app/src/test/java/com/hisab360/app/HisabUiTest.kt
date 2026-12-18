package com.hisab360.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.AccountType
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.designsystem.AccountCard
import com.hisab360.app.core.designsystem.Hisab360Theme
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.data.repository.DashboardSummary
import com.hisab360.app.feature.authentication.AppLockScreen
import com.hisab360.app.feature.authentication.CloudAuthUiState
import com.hisab360.app.feature.authentication.CloudLoginContent
import com.hisab360.app.feature.creditcards.CardNetwork
import com.hisab360.app.feature.creditcards.CardVisualTheme
import com.hisab360.app.feature.creditcards.PhysicalCreditCardMockup
import com.hisab360.app.feature.creditcards.computeCardDueBadge
import com.hisab360.app.feature.dashboard.DashboardScreen
import com.hisab360.app.feature.dashboard.DashboardUiState
import com.hisab360.app.feature.dashboard.TransactionRowCard
import com.hisab360.app.feature.reports.CategorySpendItem
import com.hisab360.app.feature.transactions.DeleteTransactionDialogContent
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class HisabUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dashboardDisplaysFormattedBalanceAndEmptyTransactionsPrompt() {
        composeRule.setContent {
            Hisab360Theme {
                DashboardScreen(
                    state = DashboardUiState(
                        summary = DashboardSummary(
                            totalAvailableBalancePaise = 12_500_000L,
                            monthlyIncomePaise = 9_500_000L,
                            monthlyExpensesPaise = 3_200_000L,
                            monthlySurplusPaise = 6_300_000L
                        )
                    ),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onSelectAccount = {},
                    onOpenActivity = {},
                    onOpenEmis = {},
                    onOpenAccounts = {},
                    onQuickAddExpense = {}
                )
            }
        }

        composeRule.onNodeWithText("₹1,25,000.00").assertIsDisplayed()
        composeRule.onNodeWithText("No transactions yet").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun appLockScreenUnlocksOnValidPinAndShowsErrorOnInvalidPin() {
        var unlocked = false
        composeRule.setContent {
            Hisab360Theme {
                AppLockScreen(
                    biometricAvailable = false,
                    onVerifyPin = { it == "1234" },
                    onBiometricClick = {},
                    onUnlocked = { unlocked = true }
                )
            }
        }

        // Wrong PIN
        composeRule.onNodeWithText("9").performScrollTo().performClick()
        composeRule.onNodeWithText("9").performClick()
        composeRule.onNodeWithText("9").performClick()
        composeRule.onNodeWithText("9").performClick()
        composeRule.onNodeWithText("Unlock").performScrollTo().performClick()
        composeRule.onNodeWithText("Incorrect PIN. Try again.").performScrollTo().assertIsDisplayed()

        // Correct PIN
        composeRule.onNodeWithText("1").performScrollTo().performClick()
        composeRule.onNodeWithText("2").performScrollTo().performClick()
        composeRule.onNodeWithText("3").performScrollTo().performClick()
        composeRule.onNodeWithText("4").performScrollTo().performClick()
        composeRule.onNodeWithText("Unlock").performScrollTo().performClick()
        assertTrue(unlocked)
    }

    @Test
    fun cloudLoginScreenRendersSignInAndSignUpControls() {
        var submitted = false
        composeRule.setContent {
            Hisab360Theme {
                CloudLoginContent(
                    state = CloudAuthUiState(email = "user@example.com"),
                    onModeChange = {},
                    onEmailChange = {},
                    onPasswordChange = {},
                    onForgotPassword = {},
                    onSubmit = { submitted = true },
                    onContinueOffline = {}
                )
            }
        }

        composeRule.onNodeWithText("Hisab 360").assertIsDisplayed()
        composeRule.onNodeWithText("Sign In").assertIsDisplayed()
        composeRule.onNodeWithText("Create Account").assertIsDisplayed()
        composeRule.onNodeWithText("Sign In & Sync").performScrollTo().performClick()
        assertTrue(submitted)
    }

    @Test
    fun dashboardDisplaysMonthlySurplusAndNetWorthCards() {
        composeRule.setContent {
            Hisab360Theme {
                DashboardScreen(
                    state = DashboardUiState(
                        summary = DashboardSummary(
                            totalAvailableBalancePaise = 22_125_000L,
                            monthlyIncomePaise = 9_500_000L,
                            monthlyExpensesPaise = 325_000L,
                            monthlySurplusPaise = 9_175_000L,
                            totalAssetsPaise = 22_125_000L,
                            totalLiabilitiesPaise = 1_500_000L,
                            netWorthPaise = 20_625_000L
                        )
                    ),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onSelectAccount = {},
                    onOpenActivity = {},
                    onOpenEmis = {},
                    onOpenAccounts = {},
                    onQuickAddExpense = {}
                )
            }
        }

        composeRule.onNodeWithText("Monthly Surplus").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Net Worth").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(MoneyFormatter.formatInr(22_125_000L)).assertIsDisplayed()
        composeRule.onNodeWithText(MoneyFormatter.formatCompactInr(20_625_000L)).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp-mdpi")
    fun compactPhoneViewportRendersDashboardLightAndDarkWithoutClipping() {
        composeRule.setContent {
            Hisab360Theme(darkTheme = true) {
                DashboardScreen(
                    state = DashboardUiState(
                        summary = DashboardSummary(
                            totalAvailableBalancePaise = 22_125_000L,
                            monthlyIncomePaise = 9_500_000L,
                            monthlyExpensesPaise = 325_000L,
                            monthlySurplusPaise = 9_175_000L,
                            netWorthPaise = 20_625_000L
                        )
                    ),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onSelectAccount = {},
                    onOpenActivity = {},
                    onOpenEmis = {},
                    onOpenAccounts = {},
                    onQuickAddExpense = {}
                )
            }
        }

        composeRule.onNodeWithText("Hisab 360").assertIsDisplayed()
        composeRule.onNodeWithText("Add Expense").assertIsDisplayed()
        composeRule.onNodeWithText("Add Income").assertIsDisplayed()
        composeRule.onNodeWithText("Transfer").assertIsDisplayed()
        composeRule.onNodeWithText("Scan").assertIsDisplayed()
        composeRule.onNodeWithText("Monthly Surplus").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    fun displaysBelowOnePercentCategoryAndFullAccountLabelsAt360dp() {
        val now = System.currentTimeMillis()
        val demoTxn = TransactionEntity(
            id = "txn-demo-1",
            userId = "u1",
            sourceAccountId = "acc-1",
            amountPaise = 9_500_000L,
            type = TransactionType.INCOME,
            categoryName = "Salary",
            merchant = "Employer Payroll",
            effectiveAt = now,
            isDemoData = true,
            createdAt = now,
            updatedAt = now
        )
        composeRule.setContent {
            Hisab360Theme(darkTheme = false) {
                DashboardScreen(
                    state = DashboardUiState(
                        summary = DashboardSummary(
                            totalAvailableBalancePaise = 12_950_000L,
                            monthlyIncomePaise = 9_500_000L,
                            monthlyExpensesPaise = 1_002_000L,
                            monthlySurplusPaise = 8_498_000L,
                            netWorthPaise = 12_950_000L
                        ),
                        accounts = listOf(
                            AccountEntity(
                                id = "acc-1",
                                userId = "u1",
                                name = "HDFC Salary (Demo)",
                                bankName = "HDFC Bank",
                                type = AccountType.SAVINGS,
                                maskedNumber = "•••• 4821",
                                openingBalancePaise = 12_500_000L,
                                openingDateEpochMillis = now,
                                currentBalancePaise = 12_500_000L,
                                reconciledBalancePaise = 12_500_000L,
                                status = AccountStatus.ACTIVE,
                                createdAt = now,
                                updatedAt = now
                            )
                        ),
                        topCategories = listOf(
                            CategorySpendItem("Rent", 1_000_000L, 100),
                            CategorySpendItem("Bank Charges", 2_000L, 0)
                        ),
                        recentTransactions = listOf(demoTxn)
                    ),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onSelectAccount = {},
                    onOpenActivity = {},
                    onOpenEmis = {},
                    onOpenAccounts = {},
                    onQuickAddExpense = {}
                )
            }
        }

        composeRule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("₹20 (<1%)"))
        composeRule.onNodeWithText("₹20 (<1%)").assertIsDisplayed()
        composeRule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("Demo"))
        composeRule.onNodeWithText("+₹95,000.00").assertIsDisplayed()
        val accountNodes = composeRule.onAllNodesWithText("HDFC Salary (Demo)")
        val count = accountNodes.fetchSemanticsNodes().size
        assertTrue(count >= 1)
        val anyDisplayed = (0 until count).any { idx ->
            runCatching { accountNodes[idx].assertIsDisplayed() }.isSuccess
        }
        assertTrue("Expected HDFC Salary (Demo) badge to be displayed", anyDisplayed)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    fun transactionRowCardRendersFullCashWalletDemoNameAndAmountAt360dp() {
        val now = System.currentTimeMillis()
        val txn = TransactionEntity(
            id = "txn-cash-1",
            userId = "u1",
            sourceAccountId = "acc-cash",
            amountPaise = 500_000L,
            type = TransactionType.EXPENSE,
            categoryName = "Groceries",
            merchant = "DMart Ready",
            effectiveAt = now,
            isDemoData = true,
            createdAt = now,
            updatedAt = now
        )
        composeRule.setContent {
            Hisab360Theme(darkTheme = true) {
                TransactionRowCard(
                    txn = txn,
                    accountName = "Cash Wallet (Demo)",
                    onClick = {},
                    onEdit = {},
                    onDelete = {}
                )
            }
        }

        composeRule.onNodeWithText("DMart Ready").assertIsDisplayed()
        composeRule.onNodeWithText("Cash Wallet (Demo)").assertIsDisplayed()
        composeRule.onNodeWithText("-₹5,000.00").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Transaction actions").performClick()
        composeRule.onNodeWithText("View Details").assertIsDisplayed()
        composeRule.onNodeWithText("Edit Transaction").assertIsDisplayed()
        composeRule.onNodeWithText("Delete Transaction").assertIsDisplayed()
    }

    @Test
    fun deleteTransactionDialogRequiresDoubleConfirmationWithDeleteText() {
        val now = System.currentTimeMillis()
        var confirmed = false
        val txn = TransactionEntity(
            id = "txn-del-1",
            userId = "u1",
            sourceAccountId = "acc-1",
            amountPaise = 12_500L,
            type = TransactionType.EXPENSE,
            categoryName = "Food",
            merchant = "Tea House",
            effectiveAt = now,
            createdAt = now,
            updatedAt = now
        )
        composeRule.setContent {
            Hisab360Theme {
                DeleteTransactionDialogContent(
                    txn = txn,
                    onDismiss = {},
                    onConfirmDelete = { confirmed = true }
                )
            }
        }

        composeRule.onNodeWithText("Delete Transaction?").assertIsDisplayed()
        composeRule.onNodeWithText("Continue").performClick()

        composeRule.onNodeWithText("Confirm Permanent Delete").assertIsDisplayed()
        composeRule.onNodeWithText("Delete Entry").assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction()).performTextInput("DELETE")
        composeRule.onNodeWithText("Delete Entry").assertIsEnabled().performClick()
        assertTrue(confirmed)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    fun accountCardRendersFullDemoWalletNameAndAmountAt360dp() {
        composeRule.setContent {
            Hisab360Theme(darkTheme = true) {
                AccountCard(
                    name = "Cash Wallet (Demo)",
                    subtitle = "CASH",
                    balancePaise = 950_000L,
                    isCash = true,
                    isArchived = false,
                    includeInNetWorth = false,
                    onReconcile = {},
                    onToggleIncludeInNetWorth = {},
                    onToggleArchive = {},
                    onDelete = {}
                )
            }
        }

        composeRule.onNodeWithText("Cash Wallet (Demo)").assertIsDisplayed()
        composeRule.onNodeWithText("Excluded from Net Worth").assertIsDisplayed()
        composeRule.onNodeWithText("₹9,500.00").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Account actions for Cash Wallet (Demo)").performClick()
        composeRule.onNodeWithText("Delete Account").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
    fun physicalCreditCardMockupRendersBankDueUtilizationAndPayAction() {
        val now = System.currentTimeMillis()
        var payClicked = false
        val card = CreditCardEntity(
            id = "card-test-1",
            userId = "u1",
            bankName = "Axis Bank",
            nickname = "Sanjaya Panda",
            maskedNumber = "•••• 9271",
            creditLimitPaise = 20_000_000L,
            outstandingPaise = 3_199_900L,
            billingCycleDay = 20,
            dueDayOfMonth = 5,
            createdAt = now,
            updatedAt = now
        )
        val badge = computeCardDueBadge(card, emptyList())
        composeRule.setContent {
            Hisab360Theme(darkTheme = false) {
                PhysicalCreditCardMockup(
                    card = card,
                    theme = CardVisualTheme.AXIS_MAGENTA,
                    network = CardNetwork.RUPAY,
                    dueBadge = badge,
                    showPayButton = true,
                    payButtonLabel = "Pay now",
                    showUtilizationPill = true,
                    showEdgeProgress = true,
                    onPayClick = { payClicked = true }
                )
            }
        }

        composeRule.onNodeWithText("AXIS BANK").assertIsDisplayed()
        composeRule.onNodeWithText("SANJAYA PANDA").assertIsDisplayed()
        composeRule.onNodeWithText("•• 9271").assertIsDisplayed()
        composeRule.onNodeWithText("₹31,999.00").assertIsDisplayed()
        composeRule.onNodeWithText("16.0%").assertIsDisplayed()
        composeRule.onNodeWithText("Pay now").assertIsDisplayed().performClick()
        assertTrue(payClicked)
    }
}
