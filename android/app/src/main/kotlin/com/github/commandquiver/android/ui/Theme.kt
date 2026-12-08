package com.github.commandquiver.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colori dei badge di tipo, gli stessi del desktop (blu prompt, verde comando in `styles.py`). */
@Immutable
data class TypeColors(
    val promptBackground: Color,
    val promptText: Color,
    val shellBackground: Color,
    val shellText: Color,
    val codeBackground: Color,
    val codeText: Color,
)

private val LightTypeColors = TypeColors(
    promptBackground = Color(0xFFDCE8FA), promptText = Color(0xFF1D5AA6),
    shellBackground = Color(0xFFDCF0E3), shellText = Color(0xFF1A6B42),
    codeBackground = Color(0xFF1F2329), codeText = Color(0xFFE6EDF3),
)

private val DarkTypeColors = TypeColors(
    promptBackground = Color(0xFF1C3354), promptText = Color(0xFFA8C8FF),
    shellBackground = Color(0xFF16382A), shellText = Color(0xFF8FDCAE),
    codeBackground = Color(0xFF0E1116), codeText = Color(0xFFE6EDF3),
)

val LocalTypeColors = staticCompositionLocalOf { LightTypeColors }

// Palette fissa al posto dei colori dinamici del sistema: la stessa app su ogni telefono, legata al PC
private val LightColors = lightColorScheme(
    primary = Color(0xFF1F5BA6), onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E5F6), onPrimaryContainer = Color(0xFF0B2D57),
    secondaryContainer = Color(0xFFD8E5F6), onSecondaryContainer = Color(0xFF0B2D57),
    tertiary = Color(0xFF75546F), error = Color(0xFFBA1A1A),
    background = Color(0xFFFAFAF8), surface = Color(0xFFFAFAF8),
    surfaceContainerLowest = Color.White, surfaceContainerHigh = Color(0xFFEDEEF1),
    surfaceContainerHighest = Color(0xFFE6E7EB), outlineVariant = Color(0xFFDFE1E6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA8C8FF), onPrimary = Color(0xFF0B2D57),
    primaryContainer = Color(0xFF1C3D6B), onPrimaryContainer = Color(0xFFD8E5F6),
    secondaryContainer = Color(0xFF1C3D6B), onSecondaryContainer = Color(0xFFD8E5F6),
    tertiary = Color(0xFFE3BADA), error = Color(0xFFFFB4AB),
    background = Color(0xFF121316), surface = Color(0xFF121316),
    surfaceContainerLowest = Color(0xFF1A1C20), surfaceContainerHigh = Color(0xFF26282D),
    surfaceContainerHighest = Color(0xFF2E3036), outlineVariant = Color(0xFF3A3D44),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    androidx.compose.runtime.CompositionLocalProvider(LocalTypeColors provides if (dark) DarkTypeColors else LightTypeColors) {
        MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
    }
}
