package com.hisab360.app.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class HisabSemanticColors(
    val background: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentContainer: Color,
    val income: Color,
    val incomeBg: Color,
    val expense: Color,
    val expenseBg: Color,
    val warning: Color,
    val warningBg: Color,
    val border: Color,
    val heroCardBackground: Color,
    val isDark: Boolean
)

private val LightSemanticColors = HisabSemanticColors(
    background = BackgroundLight,
    surface = SurfaceLight,
    surfaceMuted = SurfaceVariantLight,
    textPrimary = TextPrimaryLight,
    textSecondary = TextSecondaryLight,
    accent = PrimaryAccentLight,
    accentContainer = AccentContainerLight,
    income = IncomeGreen,
    incomeBg = IncomeGreenBg,
    expense = ExpenseRed,
    expenseBg = ExpenseRedBg,
    warning = WarningAmber,
    warningBg = WarningAmberBg,
    border = OutlineLight,
    heroCardBackground = NavyPrimary,
    isDark = false
)

private val DarkSemanticColors = HisabSemanticColors(
    background = BackgroundDark,
    surface = SurfaceDark,
    surfaceMuted = SurfaceVariantDark,
    textPrimary = TextPrimaryDark,
    textSecondary = TextSecondaryDark,
    accent = EmeraldAccent,
    accentContainer = AccentContainerDark,
    income = EmeraldAccent,
    incomeBg = Color(0xFF064E3B),
    expense = Color(0xFFF87171),
    expenseBg = Color(0xFF450A0A),
    warning = Color(0xFFFBBF24),
    warningBg = Color(0xFF451A03),
    border = OutlineDark,
    heroCardBackground = Color(0xFF0E2744),
    isDark = true
)

private val LocalHisabColors = staticCompositionLocalOf { LightSemanticColors }

object HisabTheme {
    val colors: HisabSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalHisabColors.current
}

private val LightColors = lightColorScheme(
    primary = PrimaryAccentLight,
    onPrimary = Color.White,
    primaryContainer = AccentContainerLight,
    onPrimaryContainer = PrimaryAccentLight,
    secondary = PrimaryAccentLight,
    onSecondary = Color.White,
    secondaryContainer = AccentContainerLight,
    onSecondaryContainer = PrimaryAccentLight,
    tertiary = NavyPrimary,
    onTertiary = Color.White,
    background = BackgroundLight,
    onBackground = TextPrimaryLight,
    surface = SurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = TextSecondaryLight,
    outline = OutlineLight,
    error = ExpenseRed,
    onError = Color.White,
    errorContainer = ExpenseRedBg,
    onErrorContainer = ExpenseRed
)

private val DarkColors = darkColorScheme(
    primary = EmeraldAccent,
    onPrimary = Color(0xFF032318),
    primaryContainer = AccentContainerDark,
    onPrimaryContainer = AccentContainerLight,
    secondary = EmeraldAccent,
    onSecondary = Color(0xFF032318),
    secondaryContainer = AccentContainerDark,
    onSecondaryContainer = AccentContainerLight,
    tertiary = Color(0xFF60A5FA),
    background = BackgroundDark,
    onBackground = TextPrimaryDark,
    surface = SurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = OutlineDark,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

@Composable
fun Hisab360Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors
    CompositionLocalProvider(LocalHisabColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HisabTypography,
            shapes = HisabShapes,
            content = content
        )
    }
}
