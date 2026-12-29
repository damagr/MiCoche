package com.micoche

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Fondo del garaje mientras carga: el mismo que el de su página. */
val Garage3d = Color(0xFF171513)

private val Light = lightColorScheme(
    primary = Color(0xFFA8482A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFA8482A),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFA8482A),
    secondaryContainer = Color(0xFFF6DFD4),
    onSecondaryContainer = Color(0xFF4A1D0E),
    background = Color(0xFFFAF8F4),
    onBackground = Color(0xFF231F1B),
    surface = Color(0xFFFAF8F4),
    onSurface = Color(0xFF231F1B),
    onSurfaceVariant = Color(0xFF675F55),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF2EEE7),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFEAE5DC),
    outline = Color(0xFF8C8276),
    outlineVariant = Color(0xFFDAD3C8),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFE08262),
    onPrimary = Color(0xFF2B0F05),
    primaryContainer = Color(0xFFE08262),
    onPrimaryContainer = Color(0xFF2B0F05),
    secondary = Color(0xFFE08262),
    secondaryContainer = Color(0xFF45291F),
    onSecondaryContainer = Color(0xFFFFDDD0),
    background = Garage3d,
    onBackground = Color(0xFFF3EEE6),
    surface = Garage3d,
    onSurface = Color(0xFFF3EEE6),
    onSurfaceVariant = Color(0xFFB3AA9D),
    surfaceContainerLow = Color(0xFF1F1D1A),
    surfaceContainer = Color(0xFF1F1D1A),
    surfaceContainerHigh = Color(0xFF2A2723),
    surfaceContainerHighest = Color(0xFF353029),
    outline = Color(0xFF8C8276),
    outlineVariant = Color(0xFF47413A),
)

@OptIn(ExperimentalTextApi::class)
private val Mono = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.Bold).map {
        Font(R.font.jetbrains_mono, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    },
)

// Una letra monoespaciada ocupa más a lo ancho: los tamaños son algo menores que los de Material.
private fun mono(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Mono, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val AppTypography = Typography(
    displaySmall = mono(34, 42, FontWeight.Bold),
    headlineLarge = mono(28, 36, FontWeight.Bold),
    headlineMedium = mono(25, 32, FontWeight.Bold),
    headlineSmall = mono(21, 28, FontWeight.Bold),
    titleLarge = mono(18, 26, FontWeight.Bold),
    titleMedium = mono(15, 22, FontWeight.Bold),
    titleSmall = mono(13, 20, FontWeight.Medium),
    bodyLarge = mono(15, 23),
    bodyMedium = mono(13, 20),
    bodySmall = mono(12, 17),
    labelLarge = mono(14, 20, FontWeight.Medium),
    labelMedium = mono(10, 14, FontWeight.Medium),
    labelSmall = mono(10, 14, FontWeight.Medium),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(10.dp),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(if (isSystemInDarkTheme()) Dark else Light, shapes = AppShapes, typography = AppTypography, content = content)
}
