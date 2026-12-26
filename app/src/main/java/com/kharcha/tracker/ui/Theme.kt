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
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kharcha.tracker.data.AppPrefs

/** Static Material 3 scheme from a green seed (matches the launcher icon); used when dynamic color is off or unavailable. */
private val DarkColors = darkColorScheme(
    primary = Color(0xFF4DDCC6), onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF0F3B37), onPrimaryContainer = Color(0xFF8CF2DF),
    secondary = Color(0xFFFFB95C), onSecondary = Color(0xFF442B00),
    secondaryContainer = Color(0xFF4A3410), onSecondaryContainer = Color(0xFFFFDDB0),
    tertiary = Color(0xFFF2771C), onTertiary = Color(0xFF3A1A00),
    tertiaryContainer = Color(0xFF5A2D06), onTertiaryContainer = Color(0xFFFFDCC2),
    error = Color(0xFFFFB4A8), onError = Color(0xFF690005),
    errorContainer = Color(0xFF5C2A24), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0B1415), onBackground = Color(0xFFE3EEEC),
    surface = Color(0xFF0B1415), onSurface = Color(0xFFE3EEEC),
    surfaceVariant = Color(0xFF1B2729), onSurfaceVariant = Color(0xFFA9B9B7),
    outline = Color(0xFF6F8280), outlineVariant = Color(0xFF263436),
    inverseSurface = Color(0xFFE3EEEC), inverseOnSurface = Color(0xFF1B2729), inversePrimary = Color(0xFF006B5E),
    surfaceDim = Color(0xFF0B1415), surfaceBright = Color(0xFF2A3A3C),
    surfaceContainerLowest = Color(0xFF081011), surfaceContainerLow = Color(0xFF0F1A1B),
    surfaceContainer = Color(0xFF121E20), surfaceContainerHigh = Color(0xFF1A2829), surfaceContainerHighest = Color(0xFF233335),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF006B5E), onPrimary = Color.White,
    primaryContainer = Color(0xFFB4F1E6), onPrimaryContainer = Color(0xFF00201B),
    secondary = Color(0xFF8A5100), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDDB0), onSecondaryContainer = Color(0xFF2C1700),
    tertiary = Color(0xFFB34E00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDCC2), onTertiaryContainer = Color(0xFF3A1A00),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF3FAF8), onBackground = Color(0xFF111D1C),
    surface = Color(0xFFF3FAF8), onSurface = Color(0xFF111D1C),
    surfaceVariant = Color(0xFFDAE5E2), onSurfaceVariant = Color(0xFF3E4947),
    outline = Color(0xFF6F7977), outlineVariant = Color(0xFFBEC9C6),
    inverseSurface = Color(0xFF263031), inverseOnSurface = Color(0xFFE9F3F0), inversePrimary = Color(0xFF4DDCC6),
    surfaceDim = Color(0xFFD3DBD9), surfaceBright = Color(0xFFF3FAF8),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEDF5F3),
    surfaceContainer = Color(0xFFE7F0EE), surfaceContainerHigh = Color(0xFFE1EAE8), surfaceContainerHighest = Color(0xFFDBE4E2),
)

/** Semantic "good" color for income / savings; stays green under dynamic color so meaning never changes. */
val ColorScheme.income: Color get() = if (background.luminance() < 0.5f) Color(0xFF62E58B) else Color(0xFF1B6B3A)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp),
)

@Composable
fun KharchaTheme(prefs: AppPrefs? = null, content: @Composable () -> Unit) {
    val mode = prefs?.theme?.collectAsState()?.value ?: "dark"
    val useDynamic = prefs?.dynamicColor?.collectAsState()?.value ?: false
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val scheme: ColorScheme = when {
        useDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = scheme, shapes = AppShapes, content = content)
}
