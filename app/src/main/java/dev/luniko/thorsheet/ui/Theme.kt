package dev.luniko.thorsheet.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Dark parchment, so the bottom panel sits comfortably under Archivist's sheet. */
private val Colors = darkColorScheme(
    primary = Color(0xFFC9A86A),
    onPrimary = Color(0xFF1A1714),
    secondary = Color(0xFF8C6A3A),
    onSecondary = Color(0xFFF2E6CE),
    tertiary = Color(0xFF7FA37A),
    background = Color(0xFF1A1714),
    onBackground = Color(0xFFF2E6CE),
    surface = Color(0xFF221E1A),
    onSurface = Color(0xFFF2E6CE),
    surfaceVariant = Color(0xFF2E2822),
    onSurfaceVariant = Color(0xFFD8C8A8),
    surfaceContainer = Color(0xFF2A241F),
    surfaceContainerHigh = Color(0xFF332C25),
    outline = Color(0xFF6B5A42),
    error = Color(0xFFE07A5F),
)

val Crit = Color(0xFF7FA37A)
val Fumble = Color(0xFFE07A5F)

@Composable
fun ThorTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, content = content)
