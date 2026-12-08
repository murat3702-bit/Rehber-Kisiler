package com.mb.contact.app.ui

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val OledDarkColors = darkColorScheme(
    primary = Color(0xFF6EE7A0),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF0F3D22),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF9CC8FF),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF2A2A2C),
    onSecondaryContainer = Color(0xFFFFFFFF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFFD0D0D0),
    outline = Color(0xFF9A9A9A),
    outlineVariant = Color(0xFF2C2C2E),
    // Menüler, kartlar ve alt çubuk için gerçek siyahtan ayrışan koyu yüzeyler
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF121212),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF242426),
    surfaceContainerHighest = Color(0xFF2C2C2E)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B6B2E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDEBD6),
    onPrimaryContainer = Color(0xFF000000),
    secondary = Color(0xFF0B3D91),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDE7DD),
    onSecondaryContainer = Color(0xFF000000),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFF333333),
    outline = Color(0xFF5F5F5F),
    outlineVariant = Color(0xFFC8C8C8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F5F5),
    surfaceContainer = Color(0xFFEFEFEF),
    surfaceContainerHigh = Color(0xFFE8E8E8),
    surfaceContainerHighest = Color(0xFFE0E0E0)
)

@Composable
fun AppTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val colors = if (darkTheme) OledDarkColors else LightColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colors.background.toArgb()
            // Yüzen kapsül çubuk kullanıldığından sistem gezinme çubuğu zeminle aynı (OLED: #000000).
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(colorScheme = colors, content = content)
}
