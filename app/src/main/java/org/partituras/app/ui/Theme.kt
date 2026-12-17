package org.partituras.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val Ink = Color(0xFF173451)
internal val Muted = Color(0xFF657789)
internal val Cloud = Color(0xFFF4F7FA)
internal val Accent = Color(0xFF007D86)
internal val Border = Color(0xFFE0E7EE)

private val colors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5F2F1),
    onPrimaryContainer = Ink,
    secondary = Ink,
    onSecondary = Color.White,
    background = Cloud,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    onSurfaceVariant = Muted,
    outline = Border
)

@Composable
fun PartiturasTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
