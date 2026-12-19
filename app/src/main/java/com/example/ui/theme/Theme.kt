package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = BrandIndigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = BrandPurple,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF3B0764),
    tertiary = BrandBlue,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = Color(0xFFE2E8F0),
    error = StatusRedAccent,
    onError = Color.White,
    errorContainer = StatusRedBgLight,
    onErrorContainer = StatusRedTextLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = BrandBlueDark,
    onPrimary = Color(0xFF0A1931),
    primaryContainer = Color(0xFF1E2B58),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = BrandPurpleDark,
    onSecondary = Color(0xFF211044),
    secondaryContainer = Color(0xFF311E5E),
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF082F49),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = Color(0xFF1E2A45),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = StatusRedBgDark,
    onErrorContainer = StatusRedTextDark,
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Immutable
data class ExtendedColors(
    val isDark: Boolean,
    val headerGradient: Brush,
    val greenBg: Color,
    val greenText: Color,
    val yellowBg: Color,
    val yellowText: Color,
    val redBg: Color,
    val redText: Color,
    val grayBg: Color,
    val grayText: Color,
    val cardBorder: Color,
)

private val LightExtendedColors = ExtendedColors(
    isDark = false,
    headerGradient = Brush.linearGradient(listOf(BrandBlue, BrandIndigo, BrandPurple)),
    greenBg = StatusGreenBgLight,
    greenText = StatusGreenTextLight,
    yellowBg = StatusYellowBgLight,
    yellowText = StatusYellowTextLight,
    redBg = StatusRedBgLight,
    redText = StatusRedTextLight,
    grayBg = StatusGrayBgLight,
    grayText = StatusGrayTextLight,
    cardBorder = Color(0xFFE2E8F0),
)

private val DarkExtendedColors = ExtendedColors(
    isDark = true,
    headerGradient = Brush.linearGradient(listOf(Color(0xFF1D4ED8), Color(0xFF4338CA), Color(0xFF6D28D9))),
    greenBg = StatusGreenBgDark,
    greenText = StatusGreenTextDark,
    yellowBg = StatusYellowBgDark,
    yellowText = StatusYellowTextDark,
    redBg = StatusRedBgDark,
    redText = StatusRedTextDark,
    grayBg = StatusGrayBgDark,
    grayText = StatusGrayTextDark,
    cardBorder = Color(0xFF263352),
)

val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }

val MaterialTheme.extColors: ExtendedColors
    @Composable get() = LocalExtendedColors.current

@Composable
fun ClassManagementTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalExtendedColors provides extColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content,
        )
    }
}
