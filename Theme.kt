package com.rl.fastgallery

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private fun buildAmoledScheme(accent: Color): ColorScheme = darkColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = accent.copy(alpha = 0.24f),
    onPrimaryContainer = Color.White,
    secondary = accent.copy(alpha = 0.85f),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1A1A22),
    onSecondaryContainer = Color(0xFFE5E7EB),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF4F4F6),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF4F4F6),
    surfaceVariant = Color(0xFF141418),
    onSurfaceVariant = Color(0xFFA1A1AA),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0B0F),
    surfaceContainer = Color(0xFF111116),
    surfaceContainerHigh = Color(0xFF191920),
    surfaceContainerHighest = Color(0xFF23232C),
    outline = Color(0xFF2D2D36),
    outlineVariant = Color(0xFF1D1D24),
    error = Color(0xFFEF4444),
    onError = Color.White
)

private fun buildDarkScheme(accent: Color): ColorScheme = darkColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = accent.copy(alpha = 0.25f),
    onPrimaryContainer = Color.White,
    secondary = accent.copy(alpha = 0.85f),
    onSecondary = Color.White,
    background = Color(0xFF0F1117),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0F1117),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1D2230),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLow = Color(0xFF151923),
    surfaceContainer = Color(0xFF1A202C),
    surfaceContainerHigh = Color(0xFF222938),
    surfaceContainerHighest = Color(0xFF2A3244),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF242C3D),
    error = Color(0xFFF87171),
    onError = Color.Black
)

private fun buildLightScheme(accent: Color): ColorScheme = lightColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = accent.copy(alpha = 0.14f),
    onPrimaryContainer = Color(0xFF111827),
    secondary = accent,
    onSecondary = Color.White,
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEFF2F7),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLow = Color(0xFFF3F6FA),
    surfaceContainer = Color(0xFFECF0F5),
    surfaceContainerHigh = Color(0xFFE2E8F0),
    surfaceContainerHighest = Color(0xFFD5DDE8),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White
)

@Composable
fun isDarkThemeForSettings(settings: GallerySettings): Boolean {
    return when (settings.themeMode) {
        AppThemeMode.AMOLED, AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
}

@Composable
fun FastGalleryTheme(
    settings: GallerySettings,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isDark = isDarkThemeForSettings(settings)
    val accent = settings.accentPreset.color
    val canDynamic = settings.useDynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = when {
        canDynamic && settings.themeMode == AppThemeMode.AMOLED -> {
            dynamicDarkColorScheme(context).copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color(0xFF0A0A0D),
                surfaceContainer = Color(0xFF121216)
            )
        }
        canDynamic && isDark -> dynamicDarkColorScheme(context)
        canDynamic && !isDark -> dynamicLightColorScheme(context)
        settings.themeMode == AppThemeMode.AMOLED -> buildAmoledScheme(accent)
        isDark -> buildDarkScheme(accent)
        else -> buildLightScheme(accent)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
