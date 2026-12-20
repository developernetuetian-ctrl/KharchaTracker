package com.kharcha.tracker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kharcha.tracker.data.AppPrefs

/** Palette taken from the design mock: near-black surfaces, lavender accent, salmon caption, deep-red FAB. */
private val DarkColors = darkColorScheme(
    primary = Color(0xFFB9C3FF), onPrimary = Color(0xFF0B1B6B),
    primaryContainer = Color(0xFF2A3A8C), onPrimaryContainer = Color(0xFFDDE1FF),
    secondary = Color(0xFFC8C6C5), onSecondary = Color(0xFF303030),
    secondaryContainer = Color(0xFF474746), onSecondaryContainer = Color(0xFFE5E2E1),
    tertiary = Color(0xFFFFB4A8), onTertiary = Color(0xFF561E16),
    background = Color(0xFF131313), onBackground = Color(0xFFE5E2E1),
    surface = Color(0xFF131313), onSurface = Color(0xFFE5E2E1),
    surfaceVariant = Color(0xFF2A2A2A), onSurfaceVariant = Color(0xFFC6C6C6),
    surfaceContainerLow = Color(0xFF1B1B1B), surfaceContainer = Color(0xFF1F1F1F),
    surfaceContainerHigh = Color(0xFF2A2A2A), surfaceContainerHighest = Color(0xFF353535),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFFA80000), onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8E8E8E), outlineVariant = Color(0xFF444444),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF3B4A9C), onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE1FF), onPrimaryContainer = Color(0xFF0B1B6B),
    secondary = Color(0xFF5E5E5E), secondaryContainer = Color(0xFFE3E2E2),
    tertiary = Color(0xFFB3261E),
    background = Color(0xFFFAF9F9), onBackground = Color(0xFF1B1B1B),
    surface = Color(0xFFFAF9F9), onSurface = Color(0xFF1B1B1B),
    surfaceVariant = Color(0xFFE3E2E2), onSurfaceVariant = Color(0xFF444444),
    surfaceContainerLow = Color(0xFFF3F2F2), surfaceContainer = Color(0xFFEDECEC),
    surfaceContainerHigh = Color(0xFFE7E6E6), surfaceContainerHighest = Color(0xFFE1E0E0),
    error = Color(0xFFB3261E), errorContainer = Color(0xFFA80000), onErrorContainer = Color.White,
)

val HeroGradientTop = Color(0xFFE4E2E1)
val HeroGradientBottom = Color(0xFFA9A7A6)
val HeroInk = Color(0xFF1A1A1A)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp),
)

@Composable
fun KharchaTheme(prefs: AppPrefs? = null, content: @Composable () -> Unit) {
    val mode = prefs?.theme?.collectAsState()?.value ?: "system"
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val scheme: ColorScheme = if (dark) DarkColors else LightColors
    MaterialTheme(colorScheme = scheme, shapes = AppShapes, content = content)
}
