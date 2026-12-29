package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class FieldworkPalette(
    val bgBase: Color = Color(0xFF0A0A0B),
    val bgSurface: Color = Color(0xFF121214),
    val bgElevated: Color = Color(0xFF1A1A1D),
    val bgHighlight: Color = Color(0xFF232429),
    val borderSubtle: Color = Color(0xFF26272C),
    val borderStrong: Color = Color(0xFF3A3C44),
    val textPrimary: Color = Color(0xFFE3E4E6),
    val textSecondary: Color = Color(0xFFB9BEC6),
    val textMuted: Color = Color(0xFF8C929C),
    val accentAmber: Color = Color(0xFFC8A36A),
    val accentAmberSoft: Color = Color(0x26C8A36A),
    val statusVerified: Color = Color(0xFF7CB98F),
    val statusVerifiedSoft: Color = Color(0x227CB98F),
    val statusSuspect: Color = Color(0xFFD9A659),
    val statusSuspectSoft: Color = Color(0x24D9A659),
    val statusDanger: Color = Color(0xFFC97A7E),
    val statusDangerSoft: Color = Color(0x24C97A7E),
    val orbWeb: Color = Color(0xFFD6D9DD),
    val orbAcademic: Color = Color(0xFFA8C5D1),
    val orbCommunity: Color = Color(0xFFC8A36A),
    val orbDeep: Color = Color(0xFF8E95A0),
    val orbDark: Color = Color(0xFFC97A7E),
    val orbOsint: Color = Color(0xFF7CB98F),
)

val LocalFieldworkPalette = staticCompositionLocalOf { FieldworkPalette() }

private val DarkPalette = FieldworkPalette()

private val FieldworkColorScheme = darkColorScheme(
    primary = DarkPalette.accentAmber,
    onPrimary = DarkPalette.bgBase,
    primaryContainer = DarkPalette.accentAmberSoft,
    onPrimaryContainer = DarkPalette.accentAmber,
    secondary = DarkPalette.textSecondary,
    onSecondary = DarkPalette.bgBase,
    secondaryContainer = DarkPalette.bgElevated,
    onSecondaryContainer = DarkPalette.textPrimary,
    tertiary = DarkPalette.statusVerified,
    onTertiary = DarkPalette.bgBase,
    background = DarkPalette.bgBase,
    onBackground = DarkPalette.textPrimary,
    surface = DarkPalette.bgSurface,
    onSurface = DarkPalette.textPrimary,
    surfaceVariant = DarkPalette.bgElevated,
    onSurfaceVariant = DarkPalette.textSecondary,
    outline = DarkPalette.borderStrong,
    outlineVariant = DarkPalette.borderSubtle,
    error = DarkPalette.statusDanger,
    onError = DarkPalette.bgBase,
)

private val FieldworkShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

@Composable
fun FieldworkTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFieldworkPalette provides DarkPalette) {
        MaterialTheme(
            colorScheme = FieldworkColorScheme,
            typography = FieldworkTypography,
            shapes = FieldworkShapes,
            content = content,
        )
    }
}
