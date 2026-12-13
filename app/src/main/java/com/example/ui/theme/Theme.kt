package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.model.AccentPalette
import com.example.model.ThemeMode

private val FerroxDarkColorScheme = darkColorScheme(
    primary = CopperPrimaryDark,
    onPrimary = OnCopperDark,
    primaryContainer = CopperContainerDark,
    onPrimaryContainer = OnCopperContainerDark,
    secondary = TealSecondaryDark,
    onSecondary = OnTealDark,
    secondaryContainer = TealContainerDark,
    onSecondaryContainer = OnTealContainerDark,
    tertiary = AmberTertiaryDark,
    onTertiary = OnAmberDark,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = OnAmberContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = ErrorDark,
    errorContainer = ErrorContainerDark
)

private val FerroxLightColorScheme = lightColorScheme(
    primary = CopperPrimaryLight,
    onPrimary = OnCopperLight,
    primaryContainer = CopperContainerLight,
    onPrimaryContainer = OnCopperContainerLight,
    secondary = TealSecondaryLight,
    onSecondary = OnTealLight,
    secondaryContainer = TealContainerLight,
    onSecondaryContainer = OnTealContainerLight,
    tertiary = AmberTertiaryLight,
    onTertiary = OnAmberLight,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = OnAmberContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = ErrorLight,
    errorContainer = ErrorContainerLight
)

private fun buildColorScheme(isDark: Boolean, palette: AccentPalette): ColorScheme {
    val base = if (isDark) FerroxDarkColorScheme else FerroxLightColorScheme
    return when (palette) {
        AccentPalette.COPPER -> base
        AccentPalette.EMERALD -> if (isDark) {
            base.copy(
                primary = EmeraldPrimaryDark,
                onPrimary = OnEmeraldDark,
                primaryContainer = EmeraldContainerDark,
                onPrimaryContainer = OnEmeraldContainerDark
            )
        } else {
            base.copy(
                primary = EmeraldPrimaryLight,
                onPrimary = OnCopperLight,
                primaryContainer = EmeraldContainerLight,
                onPrimaryContainer = OnEmeraldContainerLight
            )
        }
        AccentPalette.COBALT -> if (isDark) {
            base.copy(
                primary = CobaltPrimaryDark,
                onPrimary = OnCobaltDark,
                primaryContainer = CobaltContainerDark,
                onPrimaryContainer = OnCobaltContainerDark
            )
        } else {
            base.copy(
                primary = CobaltPrimaryLight,
                onPrimary = OnCopperLight,
                primaryContainer = CobaltContainerLight,
                onPrimaryContainer = OnCobaltContainerLight
            )
        }
        AccentPalette.OLED_BLACK -> if (isDark) {
            base.copy(
                background = OledBackgroundDark,
                surface = OledBackgroundDark,
                surfaceContainerLowest = OledSurfaceContainerLowest,
                surfaceContainerLow = OledSurfaceContainerLow,
                surfaceContainer = OledSurfaceContainer,
                surfaceContainerHigh = OledSurfaceContainerHigh,
                surfaceContainerHighest = OledSurfaceContainerHighest
            )
        } else {
            base
        }
    }
}

val FerroxShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FerroxTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accentPalette: AccentPalette = AccentPalette.COPPER,
    content: @Composable () -> Unit
) {
    val isDark = when {
        accentPalette == AccentPalette.OLED_BLACK && themeMode != ThemeMode.LIGHT -> true
        themeMode == ThemeMode.SYSTEM -> isSystemInDarkTheme()
        themeMode == ThemeMode.LIGHT -> false
        else -> true
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    MaterialTheme(
        colorScheme = buildColorScheme(isDark = isDark, palette = accentPalette),
        typography = FerroxTypography,
        shapes = FerroxShapes,
        content = content
    )
}
