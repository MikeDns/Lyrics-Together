package com.lyricpilote.app.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils

enum class Mode(val label: String) { SYSTEM("Automatique"), LIGHT("Clair"), DARK("Sombre") }

/** Sans teinte propre : la couleur vient de la pochette en cours, ou du fond d'écran du téléphone. */
enum class Palette(val label: String, val seed: Color? = null) {
    COVER("Pochette"), PHONE("Téléphone"),
    BLUE("Outremer", Color(0xFF2440C4)), LAGOON("Lagon", Color(0xFF00808A)), FOREST("Forêt", Color(0xFF2B7A3D)),
    SAFFRON("Safran", Color(0xFFC98A00)), CORAL("Corail", Color(0xFFD9492F)), GARNET("Grenat", Color(0xFFA3143C)), PLUM("Prune", Color(0xFF7E3A9E)),
    INK("Encre", Color(0xFF6B6B6B)),
}

data class Look(val mode: Mode = Mode.SYSTEM, val palette: Palette = Palette.COVER, val black: Boolean = false)

val LocalDark = staticCompositionLocalOf { false }

/** Même teinte, vivacité et clarté choisies : la clarté seule garantit la lisibilité, quelle que soit la pochette. */
class Tones(seed: Color) {
    private val hct = FloatArray(3).also { ColorUtils.colorToM3HCT(seed.toArgb(), it) }
    private val gray = hct[1] < 8f
    fun of(chroma: Float, tone: Float) = Color(ColorUtils.M3HCTToColor(hct[0], if (gray) 0f else chroma, tone))
}

fun schemeOf(seed: Color, dark: Boolean, black: Boolean): ColorScheme = Tones(seed).run {
    if (dark) darkColorScheme(
        primary = of(44f, 80f), onPrimary = of(40f, 20f), primaryContainer = of(40f, 30f), onPrimaryContainer = of(30f, 92f),
        secondaryContainer = of(22f, 30f), onSecondaryContainer = of(12f, 92f), secondary = of(20f, 80f), onSecondary = of(16f, 20f),
        background = if (black) Color.Black else of(8f, 6f), surface = if (black) Color.Black else of(8f, 6f), onBackground = of(3f, 93f), onSurface = of(3f, 93f),
        surfaceVariant = of(10f, 22f), onSurfaceVariant = of(8f, 76f), outline = of(8f, 60f), outlineVariant = of(10f, 28f),
        surfaceContainerLowest = of(6f, 4f), surfaceContainerLow = of(9f, 10f), surfaceContainer = of(9f, 12f), surfaceContainerHigh = of(10f, 16f), surfaceContainerHighest = of(11f, 22f),
    ) else lightColorScheme(
        primary = of(52f, 40f), onPrimary = Color.White, primaryContainer = of(32f, 90f), onPrimaryContainer = of(40f, 14f),
        secondaryContainer = of(18f, 90f), onSecondaryContainer = of(18f, 14f), secondary = of(20f, 40f), onSecondary = Color.White,
        background = of(3f, 99f), surface = of(3f, 99f), onBackground = of(4f, 10f), onSurface = of(4f, 10f),
        surfaceVariant = of(8f, 91f), onSurfaceVariant = of(9f, 36f), outline = of(8f, 50f), outlineVariant = of(8f, 84f),
        surfaceContainerLowest = Color.White, surfaceContainerLow = of(5f, 97f), surfaceContainer = of(6f, 95f), surfaceContainerHigh = of(7f, 93f), surfaceContainerHighest = of(8f, 90f),
    )
}

private fun TextStyle.tight() = copy(letterSpacing = 0.sp)
private val Type = Typography().run {
    copy(titleLarge = titleLarge.tight(), titleMedium = titleMedium.tight(), titleSmall = titleSmall.tight(), bodyLarge = bodyLarge.tight(),
        bodyMedium = bodyMedium.tight(), bodySmall = bodySmall.tight(), labelLarge = labelLarge.tight())
}

@Composable
fun AppTheme(ui: UiState, actions: Actions, content: @Composable () -> Unit) {
    val look = ui.look
    val dark = when (look.mode) { Mode.SYSTEM -> isSystemInDarkTheme(); Mode.LIGHT -> false; Mode.DARK -> true }
    val cover = rememberTint(rememberArt(ui.current.takeIf { look.palette == Palette.COVER }, actions, keep = true))
    val phone = Build.VERSION.SDK_INT >= 31 && (look.palette == Palette.PHONE || look.palette == Palette.COVER && cover == null)
    // D'un morceau à l'autre, l'appli glisse d'une couleur à la suivante.
    val seed by animateColorAsState(look.palette.seed ?: cover ?: Palette.BLUE.seed!!, tween(700), label = "teinte")
    val context = LocalContext.current
    val colors = if (phone && Build.VERSION.SDK_INT >= 31) remember(dark, look.black, context) {
        if (dark) dynamicDarkColorScheme(context).let { if (look.black) it.copy(background = Color.Black, surface = Color.Black) else it } else dynamicLightColorScheme(context)
    } else remember(seed, dark, look.black) { schemeOf(seed, dark, look.black) }
    MaterialTheme(colors, typography = Type) { CompositionLocalProvider(LocalContentColor provides colors.onBackground, LocalDark provides dark, content = content) }
}
