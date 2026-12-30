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
    val card: Color,
    val button: Color,
    val accent: Color,
    val onAccent: Color,
    val warning: Color,
    val bar: Color,
    val barLine: Color,
    val barRule: Color,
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
    card = LightCard,
    button = LightButton,
    accent = LightAccent,
    onAccent = LightOnAccent,
    warning = LightWarning,
    bar = LightBar,
    barLine = LightBarLine,
    barRule = LightBarRule,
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
    card = DarkCard,
    button = DarkButton,
    accent = DarkAccent,
    onAccent = DarkOnAccent,
    warning = DarkWarning,
    bar = DarkBar,
    barLine = DarkBarLine,
    barRule = DarkBarRule,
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
    onPrimaryContainer = Color(0xFF001E3A),
    secondary = TilePrograms,
    onSecondary = Color.White,
    tertiary = LightWarning,
    onTertiary = Color.White,
    background = LightBack,
    onBackground = LightInk,
    surface = LightBack,
    onSurface = LightInk,
    surfaceVariant = LightCard,
    onSurfaceVariant = LightFaint,
    outline = LightBarLine,
    outlineVariant = LightBarRule,
    error = Color(0xFFB3261E),
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkAccent,
    onPrimary = DarkOnAccent,
    primaryContainer = Color(0xFF004C7A),
    onPrimaryContainer = Color(0xFFD4F1FF),
    secondary = Color(0xFF53C996),
    onSecondary = Color(0xFF003821),
    tertiary = DarkWarning,
    onTertiary = Color(0xFF3E2200),
    background = DarkBack,
    onBackground = DarkInk,
    surface = DarkBack,
    onSurface = DarkInk,
    surfaceVariant = DarkCard,
    onSurfaceVariant = DarkFaint,
    outline = DarkBarLine,
    outlineVariant = DarkBarRule,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

private val PocketNtShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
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
