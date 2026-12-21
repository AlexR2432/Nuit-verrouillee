package com.nuitverrouillee.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.nuitverrouillee.app.data.AppTheme
import com.nuitverrouillee.app.data.SettingsStore

// --- Couleurs fixes (fond, sémantique) : indépendantes du thème choisi. ---
val Ink = Color(0xFF05070B)
val Surface1 = Color(0xFF0E1117)
val Surface2 = Color(0xFF151A22)
val Danger = Color(0xFFE06C6C)
val Warning = Color(0xFFE0B25C)
val Success = Color(0xFF7FBF9A)

/** Palette résolue pour la teinte courante (mode application ou mode verrou). */
data class NightPalette(
    val accent: Color,
    val accentDim: Color,
    val container: Color,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val text: Color,
    val textDim: Color,
    val outline: Color
)

/**
 * Construit les palettes à partir de la teinte choisie (0–359°).
 * Les cadres (`outline`) suivent eux aussi la teinte du thème.
 * En mode verrou : fond noir pur (pixels AMOLED éteints), teinte profonde et peu lumineuse,
 * textes atténués pour ne pas éblouir dans le noir.
 */
private fun paletteFor(hue: Int, lock: Boolean): NightPalette {
    val h = hue.mod(360).toFloat()
    return if (lock) {
        NightPalette(
            accent = Color.hsv(h, 0.38f, 0.66f),
            accentDim = Color.hsv(h, 0.26f, 0.55f),
            container = Color.hsv(h, 0.45f, 0.09f),
            background = Color.Black,
            surface = Color(0xFF060606),
            surfaceVariant = Color.hsv(h, 0.45f, 0.09f),
            text = Color.hsv(h, 0.16f, 0.70f),
            textDim = Color.hsv(h, 0.14f, 0.56f),
            outline = Color.hsv(h, 0.32f, 0.24f)
        )
    } else {
        NightPalette(
            accent = Color.hsv(h, 0.38f, 0.90f),
            accentDim = Color.hsv(h, 0.30f, 0.76f),
            container = Color.hsv(h, 0.45f, 0.23f),
            background = Ink,
            surface = Surface1,
            surfaceVariant = Surface2,
            text = Color(0xFFE6EAF2),
            textDim = Color(0xFFB4BDCC),
            outline = Color.hsv(h, 0.36f, 0.36f)
        )
    }
}

private fun schemeFor(p: NightPalette) = darkColorScheme(
    primary = p.accent,
    onPrimary = Ink,
    primaryContainer = p.container,
    onPrimaryContainer = p.accent,
    secondary = p.accentDim,
    onSecondary = Ink,
    secondaryContainer = p.surfaceVariant,
    onSecondaryContainer = p.accent,
    background = p.background,
    onBackground = p.text,
    surface = p.surface,
    onSurface = p.text,
    surfaceVariant = p.surfaceVariant,
    onSurfaceVariant = p.textDim,
    outline = p.outline,
    outlineVariant = p.outline,
    error = Danger,
    onError = Ink,
    errorContainer = Color(0xFF3A1F1F),
    onErrorContainer = Color(0xFFF3C7C7)
)

val LocalNightPalette = staticCompositionLocalOf { paletteFor(AppTheme.DEFAULT_HUE, lock = false) }

/** Accent principal du thème courant (bleu par défaut). */
val Moon: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalNightPalette.current.accent

/** Accent secondaire, atténué mais lisible sur fond sombre. */
val MoonDim: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalNightPalette.current.accentDim

/**
 * Thème sombre unique, teinté par la ligne de teinte « Apparence » (application immédiate).
 * [lock] = true pour l'écran de verrouillage nocturne : noir pur + teinte très sombre.
 */
@Composable
fun NightTheme(lock: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val settings by store.settings.collectAsState()
    val palette = remember(settings.themeHue, lock) { paletteFor(settings.themeHue, lock) }
    val scheme = remember(palette) { schemeFor(palette) }
    CompositionLocalProvider(LocalNightPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
