// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object FreeEliteColors {
    val BgCanvas = Color(0xFF0A0D12)
    val SurfaceDark = Color(0xFF121720)
    val SurfaceElevated = Color(0xFF19202C)
    val SurfaceCard = Color(0xFF212A39)
    val BorderSubtle = Color(0xFF2B3547)
    val BorderStrong = Color(0xFF3E4C63)

    val TextPrimary = Color(0xFFF3F6FB)
    val TextSecondary = Color(0xFFA0AEC0)
    val TextMuted = Color(0xFF6B788E)

    val AccentCyan = Color(0xFF38BDF8)
    val AccentGreen = Color(0xFF4ADE80)
    val AccentAmber = Color(0xFFF59E0B)
    val AccentCoral = Color(0xFFFB7185)
    val AccentViolet = Color(0xFFA78BFA)

    val CurveScale = AccentCyan
    val CurveX = AccentCoral
    val CurveY = AccentGreen
    val CurveRotation = AccentAmber
    val CurveOpacity = AccentViolet
    val CurveEffect = Color(0xFF2DD4BF)

    val PlayheadRed = Color(0xFFEF4444)
    val BeatGold = Color(0xFFFBBF24)
    val SnapGuide = Color(0xFF22D3EE)
    val ReferenceOverlay = Color(0xFF94A3B8)
}

object TouchTarget {
    val MinSize = 48.dp
    val HandleVisualRadius = 6.dp // 12dp diameter visual handle inside 48dp hit target
    val KeyNodeVisualRadius = 5.5.dp // 11dp diamond/circle visual node inside 48dp hit target
}

private val DarkColors = darkColorScheme(
    primary = FreeEliteColors.AccentCyan,
    onPrimary = Color(0xFF06131D),
    secondary = FreeEliteColors.AccentGreen,
    onSecondary = Color(0xFF061C0E),
    tertiary = FreeEliteColors.AccentAmber,
    onTertiary = Color(0xFF1D1202),
    background = FreeEliteColors.BgCanvas,
    onBackground = FreeEliteColors.TextPrimary,
    surface = FreeEliteColors.SurfaceDark,
    onSurface = FreeEliteColors.TextPrimary,
    surfaceVariant = FreeEliteColors.SurfaceElevated,
    onSurfaceVariant = FreeEliteColors.TextSecondary,
    outline = FreeEliteColors.BorderSubtle,
    error = FreeEliteColors.AccentCoral,
)

private val EditorTypography = Typography(
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 13.sp,
    ),
)

@Composable
fun FreeEliteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = EditorTypography,
        content = content,
    )
}
