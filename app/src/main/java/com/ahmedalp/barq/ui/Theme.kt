package com.ahmedalp.barq.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** The desktop app's palettes (dlm/ui/theme.py). */
object BarqColors {
    val Accent = Color(0xFF4F8CFF)
    val Violet = Color(0xFF7C4DFF)
    val Cyan = Color(0xFF5EE7FF)
    val Ok = Color(0xFF3ECF8E)
    val Warn = Color(0xFFF5B544)
    val Err = Color(0xFFFF5D6C)
    val Gradient = Brush.linearGradient(listOf(Color(0xFF4F8CFF), Color(0xFF7C4DFF)))
    val BoltGradient = Brush.linearGradient(listOf(Cyan, Accent, Color(0xFF8B5CFF)))
}

private val Dark = darkColorScheme(
    primary = Color(0xFF4F8CFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2A3550),
    onPrimaryContainer = Color(0xFFE6E8EE),
    secondary = Color(0xFF7C4DFF),
    secondaryContainer = Color(0xFF2E2850),
    onSecondaryContainer = Color(0xFFE6E8EE),
    background = Color(0xFF14161B),
    onBackground = Color(0xFFE6E8EE),
    surface = Color(0xFF14161B),
    onSurface = Color(0xFFE6E8EE),
    surfaceVariant = Color(0xFF22262F),
    onSurfaceVariant = Color(0xFF8B93A5),
    surfaceContainerLowest = Color(0xFF101216),
    surfaceContainerLow = Color(0xFF181B21),
    surfaceContainer = Color(0xFF1B1E25),
    surfaceContainerHigh = Color(0xFF22262F),
    surfaceContainerHighest = Color(0xFF2A2F3A),
    outline = Color(0xFF2C313C),
    outlineVariant = Color(0xFF262B35),
    error = Color(0xFFFF5D6C),
)

private val Light = lightColorScheme(
    primary = Color(0xFF2F6FEF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE6FF),
    onPrimaryContainer = Color(0xFF1D2230),
    secondary = Color(0xFF6A3DF0),
    secondaryContainer = Color(0xFFE6DEFF),
    background = Color(0xFFF4F6FA),
    onBackground = Color(0xFF1D2230),
    surface = Color(0xFFF4F6FA),
    onSurface = Color(0xFF1D2230),
    surfaceVariant = Color(0xFFF0F2F7),
    onSurfaceVariant = Color(0xFF6B7385),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFBFD),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF0F2F7),
    surfaceContainerHighest = Color(0xFFE4E8F0),
    outline = Color(0xFFDFE3EB),
    outlineVariant = Color(0xFFE8EBF1),
    error = Color(0xFFE5484D),
)

val LocalDark = staticCompositionLocalOf { true }

@Composable
fun BarqTheme(theme: String, content: @Composable () -> Unit) {
    val dark = when (theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
