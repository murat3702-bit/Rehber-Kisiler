package com.mb.contact.app.ui

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val OledDarkColors = darkColorScheme(
    primary = Color(0xFF6EE7A0), // vurgu rengine göre AppTheme içinde değiştirilir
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

/** Vurgu rengi seçenekleri (Ayarlar > Tema). Zemin, metin ve yüzey renkleri değişmez. */
enum class AccentColor(val key: String) {
    GREEN("green"), ORANGE("orange"), BLUE("blue");

    companion object {
        fun fromKey(key: String?): AccentColor = entries.firstOrNull { it.key == key } ?: GREEN
    }
}

/** Bir vurgu renginin koyu/açık temadaki tonları. */
class AccentPalette(
    val primary: Color,
    val primaryContainer: Color,
    /** Açık temada harf bandı gibi hafif tonlu yüzey. */
    val tintedContainer: Color,
    /** Sağdaki arama ikonu. */
    val call: Color,
    /** Menü / aksiyon ikonları. */
    val action: Color,
    /** Kişi detayındaki yumuşak ikonlar. */
    val soft: Color,
    /** Arama geçmişindeki giden arama oku. */
    val outgoing: Color
)

fun accentPalette(accent: AccentColor, dark: Boolean): AccentPalette = when (accent) {
    AccentColor.GREEN -> if (dark) AccentPalette(
        Color(0xFF6EE7A0), Color(0xFF0F3D22), Color(0xFF2A2A2C), Color(0xFF4ADE80), Color(0xFF34C759), Color(0xFF58B07C), Color(0xFF34C759)
    ) else AccentPalette(
        Color(0xFF0B6B2E), Color(0xFFCDEBD6), Color(0xFFDDE7DD), Color(0xFF2E7D32), Color(0xFF2E7D32), Color(0xFF3D8B5C), Color(0xFF34C759)
    )
    AccentColor.ORANGE -> if (dark) AccentPalette(
        Color(0xFFFFB066), Color(0xFF4A2A0A), Color(0xFF2A2A2C), Color(0xFFFFA24D), Color(0xFFFF9500), Color(0xFFC98A4B), Color(0xFFFF9500)
    ) else AccentPalette(
        Color(0xFFB34700), Color(0xFFFFDDBF), Color(0xFFEDE4DA), Color(0xFFC25E00), Color(0xFFC25E00), Color(0xFFB5733A), Color(0xFFFF9500)
    )
    AccentColor.BLUE -> if (dark) AccentPalette(
        Color(0xFF8AB4FF), Color(0xFF0F2A4D), Color(0xFF2A2A2C), Color(0xFF6AA9FF), Color(0xFF3D8BFF), Color(0xFF5B8FD6), Color(0xFF3D8BFF)
    ) else AccentPalette(
        Color(0xFF0B57D0), Color(0xFFD3E3FD), Color(0xFFDCE4EE), Color(0xFF1A5FD0), Color(0xFF1A5FD0), Color(0xFF3F6FB5), Color(0xFF3D8BFF)
    )
}

/** Seçili vurgu rengi; [AppTheme] sağlar, ekranlar okuyup anında güncellenir. */
val LocalAccent = staticCompositionLocalOf { AccentColor.GREEN }

@Composable
fun AppTheme(darkTheme: Boolean, accent: AccentColor = AccentColor.GREEN, content: @Composable () -> Unit) {
    val colors = remember(darkTheme, accent) {
        val p = accentPalette(accent, darkTheme)
        if (darkTheme) {
            OledDarkColors.copy(primary = p.primary, primaryContainer = p.primaryContainer)
        } else {
            LightColors.copy(
                primary = p.primary,
                primaryContainer = p.primaryContainer,
                secondaryContainer = p.tintedContainer
            )
        }
    }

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

    CompositionLocalProvider(LocalAccent provides accent) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
