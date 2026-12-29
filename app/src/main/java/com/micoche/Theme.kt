package com.micoche

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF1F4E79),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1F4E79),
    onPrimaryContainer = Color.White,
    secondaryContainer = Color(0xFFD3E3F3),
    onSecondaryContainer = Color(0xFF0F2C47),
    background = Color(0xFFF5F7FA),
    onBackground = Color(0xFF15212C),
    surface = Color(0xFFF5F7FA),
    onSurface = Color(0xFF15212C),
    onSurfaceVariant = Color(0xFF52606D),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE8EDF2),
    outline = Color(0xFF7C8A97),
    outlineVariant = Color(0xFFD5DCE3),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FC1EE),
    onPrimary = Color(0xFF06243D),
    primaryContainer = Color(0xFF1F4E79),
    onPrimaryContainer = Color.White,
    secondaryContainer = Color(0xFF274460),
    onSecondaryContainer = Color(0xFFD3E3F3),
    background = Color(0xFF0F161D),
    onBackground = Color(0xFFE6ECF2),
    surface = Color(0xFF0F161D),
    onSurface = Color(0xFFE6ECF2),
    onSurfaceVariant = Color(0xFFA9B6C2),
    surfaceContainerLow = Color(0xFF19232D),
    surfaceContainer = Color(0xFF19232D),
    surfaceContainerHigh = Color(0xFF212D39),
    surfaceContainerHighest = Color(0xFF2A3743),
    outline = Color(0xFF7C8A97),
    outlineVariant = Color(0xFF33414E),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(if (isSystemInDarkTheme()) Dark else Light, content = content)
}
