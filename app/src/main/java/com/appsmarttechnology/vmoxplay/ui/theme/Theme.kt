package com.appsmarttechnology.vmoxplay.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val VMOXColorScheme = darkColorScheme(
    primary = Color(0xFF68D8D0),
    onPrimary = Color(0xFF071116),
    secondary = Color(0xFF9AB4C8),
    onSecondary = Color(0xFF101923),
    background = Color(0xFF080B12),
    onBackground = Color(0xFFF4F7FB),
    surface = Color(0xFF101521),
    onSurface = Color(0xFFF4F7FB),
    surfaceVariant = Color(0xFF192333),
    onSurfaceVariant = Color(0xFFB7C1D0)
)

@Composable
fun VMOXPLAYTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VMOXColorScheme,
        typography = Typography,
        content = content
    )
}
