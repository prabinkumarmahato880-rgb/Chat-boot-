package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.model.ThemeMode

private val SmartDarkColorScheme = darkColorScheme(
    primary = CyanGlow,
    onPrimary = Color(0xFF042F3D),
    primaryContainer = Color(0xFF0E3A4D),
    onPrimaryContainer = Color(0xFFA5F3FC),
    secondary = IndigoSoft,
    onSecondary = Color(0xFF1E1B4B),
    secondaryContainer = Color(0xFF2E2A6E),
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = VioletSpark,
    onTertiary = Color(0xFF2E1065),
    background = ObsidianBg,
    onBackground = IceText,
    surface = ObsidianSurface,
    onSurface = IceText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = MutedSlateText,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = SlateBorder,
    outlineVariant = Color(0xFF1E293B),
    error = CoralError,
    onError = Color.White
)

private val SmartLightColorScheme = lightColorScheme(
    primary = CyanDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFFAFE),
    onPrimaryContainer = Color(0xFF083344),
    secondary = IndigoElectric,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF1E1B4B),
    tertiary = Color(0xFF7C3AED),
    onTertiary = Color.White,
    background = DaylightBg,
    onBackground = InkText,
    surface = DaylightSurface,
    onSurface = InkText,
    surfaceVariant = DaylightSurfaceHigh,
    onSurfaceVariant = MutedInkText,
    surfaceContainerLow = DaylightSurface,
    surfaceContainer = DaylightSurfaceHigh,
    surfaceContainerHigh = DaylightSurfaceHighest,
    outline = DaylightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFE11D48),
    onError = Color.White
)

@Composable
fun SmartAITheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (isDark) SmartDarkColorScheme else SmartLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SmartAITypography,
        content = content
    )
}
