package com.lyricpilote.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = Color(0xFF1F5FA8), secondaryContainer = Color(0xFFDCE6F2), onSecondaryContainer = Color(0xFF16283C),
    background = Color.White, surface = Color.White, onBackground = Color(0xFF17181A), onSurface = Color(0xFF17181A),
    surfaceVariant = Color(0xFFE9EAEC), onSurfaceVariant = Color(0xFF5C5F64), outlineVariant = Color(0xFFDFE1E4),
    surfaceContainerLow = Color(0xFFF6F6F7), surfaceContainer = Color(0xFFF1F2F3), surfaceContainerHigh = Color(0xFFECEDEF), surfaceContainerHighest = Color(0xFFE6E8EA),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9CC4F0), secondaryContainer = Color(0xFF2B3B4D), onSecondaryContainer = Color(0xFFDCE8F6),
    background = Color.Black, surface = Color.Black, onBackground = Color(0xFFF1F1F2), onSurface = Color(0xFFF1F1F2),
    surfaceVariant = Color(0xFF2A2B2D), onSurfaceVariant = Color(0xFFA9ACB1), outlineVariant = Color(0xFF313235),
    surfaceContainerLow = Color(0xFF151617), surfaceContainer = Color(0xFF1B1C1E), surfaceContainerHigh = Color(0xFF232426), surfaceContainerHighest = Color(0xFF2B2C2F),
)

private fun TextStyle.tight() = copy(letterSpacing = 0.sp)
private val Type = Typography().run {
    copy(titleLarge = titleLarge.tight(), titleMedium = titleMedium.tight(), titleSmall = titleSmall.tight(), bodyLarge = bodyLarge.tight(),
        bodyMedium = bodyMedium.tight(), bodySmall = bodySmall.tight(), labelLarge = labelLarge.tight())
}

/** Police et couleurs du téléphone quand il en propose (Android 12 et plus), sur fond blanc ou noir. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (Build.VERSION.SDK_INT >= 31) {
        val c = LocalContext.current
        if (dark) dynamicDarkColorScheme(c).copy(background = Color.Black, surface = Color.Black)
        else dynamicLightColorScheme(c).copy(background = Color.White, surface = Color.White)
    } else if (dark) Dark else Light
    MaterialTheme(colors, typography = Type) { CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content) }
}
