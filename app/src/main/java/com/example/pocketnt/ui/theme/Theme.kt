package com.example.pocketnt.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class PocketNtColors(
    val isDark: Boolean,
    val ink: Color,
    val faint: Color,
    val back: Color,
    val backdropTop: Color,
    val backdropBottom: Color,
    val card: Color,
    val cardElevated: Color,
    val cardBorder: Color,
    val subtleFill: Color,
    val button: Color,
    val accent: Color,
    val accentSecondary: Color,
    val onAccent: Color,
    val warning: Color,
    val success: Color,
    val successContainer: Color,
    val bar: Color,
    val barLine: Color,
    val barRule: Color,
    val barTile: Color,
    val barTileActive: Color,
    val logInk: Color,
    val starCard: Color,
    val star: Color,
    val starInk: Color
)

private val LightPocketNtColors = PocketNtColors(
    isDark = false,
    ink = LightInk,
    faint = LightFaint,
    back = LightBack,
    backdropTop = LightBackdropTop,
    backdropBottom = LightBackdropBottom,
    card = LightCard,
    cardElevated = LightCardElevated,
    cardBorder = LightCardBorder,
    subtleFill = LightSubtleFill,
    button = LightButton,
    accent = LightAccent,
    accentSecondary = LightAccentSecondary,
    onAccent = LightOnAccent,
    warning = LightWarning,
    success = LightSuccess,
    successContainer = LightSuccessContainer,
    bar = LightBar,
    barLine = LightBarLine,
    barRule = LightBarRule,
    barTile = LightBarTile,
    barTileActive = LightBarTileActive,
    logInk = LightLogInk,
    starCard = LightStarCard,
    star = StarGold,
    starInk = StarInk
)

private val DarkPocketNtColors = PocketNtColors(
    isDark = true,
    ink = DarkInk,
    faint = DarkFaint,
    back = DarkBack,
    backdropTop = DarkBackdropTop,
    backdropBottom = DarkBackdropBottom,
    card = DarkCard,
    cardElevated = DarkCardElevated,
    cardBorder = DarkCardBorder,
    subtleFill = DarkSubtleFill,
    button = DarkButton,
    accent = DarkAccent,
    accentSecondary = DarkAccentSecondary,
    onAccent = DarkOnAccent,
    warning = DarkWarning,
    success = DarkSuccess,
    successContainer = DarkSuccessContainer,
    bar = DarkBar,
    barLine = DarkBarLine,
    barRule = DarkBarRule,
    barTile = DarkBarTile,
    barTileActive = DarkBarTileActive,
    logInk = DarkLogInk,
    starCard = DarkStarCard,
    star = StarGold,
    starInk = StarInk
)

val LocalPocketNtColors = staticCompositionLocalOf { LightPocketNtColors }

private val LightColorScheme = lightColorScheme(
    primary = LightAccent,
    onPrimary = LightOnAccent,
    primaryContainer = Color(0xFFD6E9FF),
    onPrimaryContainer = Color(0xFF001C36),
    secondary = LightAccentSecondary,
    onSecondary = Color.White,
    tertiary = LightWarning,
    onTertiary = Color.White,
    background = LightBack,
    onBackground = LightInk,
    surface = LightCardElevated,
    onSurface = LightInk,
    surfaceVariant = Color(0xFFEBEBEB),
    onSurfaceVariant = LightFaint,
    outline = LightBarLine,
    outlineVariant = LightBarRule,
    error = Color(0xFFC42B1C),
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkAccent,
    onPrimary = DarkOnAccent,
    primaryContainer = Color(0xFF00476F),
    onPrimaryContainer = Color(0xFFD6F1FF),
    secondary = DarkAccentSecondary,
    onSecondary = DarkOnAccent,
    tertiary = DarkWarning,
    onTertiary = Color(0xFF2B2300),
    background = DarkBack,
    onBackground = DarkInk,
    surface = DarkCardElevated,
    onSurface = DarkInk,
    surfaceVariant = Color(0xFF333333),
    onSurfaceVariant = DarkFaint,
    outline = DarkBarLine,
    outlineVariant = DarkBarRule,
    error = Color(0xFFFF99A4),
    onError = Color(0xFF440B10)
)

// Crisp WinUI 3 corner radii: 4dp small controls, 8dp cards/buttons, 12dp dialogs/flyouts
private val PocketNtShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

@Composable
fun PocketNtTheme(
    themeMode: Int = 0, // 0 = auto, 1 = light, 2 = dark
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val palette = if (useDark) DarkPocketNtColors else LightPocketNtColors
    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme

    CompositionLocalProvider(LocalPocketNtColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PocketNtTypography,
            shapes = PocketNtShapes,
            content = content
        )
    }
}
