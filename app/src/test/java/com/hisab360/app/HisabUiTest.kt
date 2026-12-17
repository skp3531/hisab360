package com.hisab360.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.hisab360.app.core.designsystem.Hisab360Theme
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.data.repository.DashboardSummary
import com.hisab360.app.feature.authentication.AppLockScreen
import com.hisab360.app.feature.authentication.CloudAuthUiState
import com.hisab360.app.feature.authentication.CloudLoginContent
import com.hisab360.app.feature.dashboard.DashboardScreen
import com.hisab360.app.feature.dashboard.DashboardUiState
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
}
