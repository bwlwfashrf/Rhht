package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.ThemeMode

private val DarkColors = darkColorScheme(
    primary = VermilionDark,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = VermilionContainerDark,
    onPrimaryContainer = Color(0xFFFFDAD4),
    secondary = JadeDark,
    onSecondary = Color(0xFF002D27),
    secondaryContainer = JadeContainerDark,
    onSecondaryContainer = Color(0xFFB5F2E8),
    tertiary = AmberDark,
    onTertiary = Color(0xFF2D1E00),
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = Color(0xFFFFE5B8),
    background = InkBackgroundDark,
    onBackground = InkOnSurfaceDark,
    surface = InkSurfaceDark,
    onSurface = InkOnSurfaceDark,
    surfaceVariant = InkSurfaceElevatedDark,
    onSurfaceVariant = InkOnSurfaceMutedDark,
    surfaceContainerLowest = Color(0xFF0A0C0F),
    surfaceContainerLow = InkSurfaceDark,
    surfaceContainer = InkSurfaceElevatedDark,
    surfaceContainerHigh = InkSurfaceHighDark,
    surfaceContainerHighest = Color(0xFF2E3643),
    outline = InkOutlineDark,
    outlineVariant = Color(0xFF262D38),
    error = StatusErrorDark,
    onError = Color(0xFF3E0000)
)

private val LightColors = lightColorScheme(
    primary = VermilionLight,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = VermilionContainerLight,
    onPrimaryContainer = Color(0xFF410903),
    secondary = JadeLight,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = JadeContainerLight,
    onSecondaryContainer = Color(0xFF00201B),
    tertiary = AmberLight,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = Color(0xFF311E00),
    background = WashiBackgroundLight,
    onBackground = WashiOnSurfaceLight,
    surface = WashiSurfaceLight,
    onSurface = WashiOnSurfaceLight,
    surfaceVariant = WashiSurfaceElevatedLight,
    onSurfaceVariant = WashiOnSurfaceMutedLight,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = WashiBackgroundLight,
    surfaceContainer = WashiSurfaceElevatedLight,
    surfaceContainerHigh = WashiSurfaceHighLight,
    surfaceContainerHighest = Color(0xFFDDD4C6),
    outline = WashiOutlineLight,
    outlineVariant = Color(0xFFE6DED2),
    error = StatusErrorLight,
    onError = Color(0xFFFFFFFF)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TarjumanTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (isDark) DarkColors else LightColors

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
