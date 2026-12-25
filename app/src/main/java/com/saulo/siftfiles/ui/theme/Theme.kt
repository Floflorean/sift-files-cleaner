package com.saulo.siftfiles.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

val TabularStyle = TextStyle(fontFeatureSettings = "tnum")

val KeepGreen = Color(0xFF34D399)
val TrashRed = Color(0xFFFB7185)

@Immutable
data class SiftFilesColors(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceCard: Color,
    val surfaceHigh: Color,
    val floatingPillBg: Color,
    val navIndicator: Color,
    val navIcon: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentSolid: Color,
    val onAccentSolid: Color,
    val accentSoft: Color,
    val accentOnSoft: Color,
    val green: Color,
    val coral: Color,
    val coralSoft: Color
)

private val AmoledPalette = SiftFilesColors(
    isDark = true,
    bg = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceCard = Color(0xFF0F1215),
    surfaceHigh = Color(0xFF171B20),
    floatingPillBg = Color(0xFF1A1D21).copy(alpha = 0.96f),
    navIndicator = Color.White.copy(alpha = 0.14f),
    navIcon = Color.White,
    divider = Color.White.copy(alpha = 0.08f),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFF949BA3),
    textTertiary = Color(0xFF6E7680),
    accent = Color(0xFF4D8BFF),
    accentSolid = Color(0xFF2563EB),
    onAccentSolid = Color(0xFFFFFFFF),
    accentSoft = Color(0xFF102240),
    accentOnSoft = Color(0xFFD6E4FF),
    green = KeepGreen,
    coral = TrashRed,
    coralSoft = Color(0xFF2D0F16)
)

private val LightPalette = SiftFilesColors(
    isDark = false,
    bg = Color(0xFFF5F5F7),
    surface = Color(0xFFFFFFFF),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFEFEFF3),
    floatingPillBg = Color(0xFFFFFFFF).copy(alpha = 0.96f),
    navIndicator = Color.Black.copy(alpha = 0.08f),
    navIcon = Color(0xFF111113),
    divider = Color.Black.copy(alpha = 0.08f),
    textPrimary = Color(0xFF111113),
    textSecondary = Color(0xFF63636A),
    textTertiary = Color(0xFF76767D),
    accent = Color(0xFF2563EB),
    accentSolid = Color(0xFF2563EB),
    onAccentSolid = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFDBEAFE),
    accentOnSoft = Color(0xFF1E3A8A),
    green = Color(0xFF059669),
    coral = Color(0xFFE11D48),
    coralSoft = Color(0xFFFFE4E6)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF4D8BFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF102240),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFF949BA3),
    onSecondary = Color(0xFF111318),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF171B20),
    onSurfaceVariant = Color(0xFF949BA3),
    surfaceContainerLow = Color(0xFF0F1215),
    surfaceContainer = Color(0xFF0F1215),
    surfaceContainerHigh = Color(0xFF171B20),
    outline = Color(0x29FFFFFF),
    outlineVariant = Color(0x14FFFFFF),
    error = TrashRed
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF63636A),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF5F5F7),
    onBackground = Color(0xFF111113),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111113),
    surfaceVariant = Color(0xFFEFEFF3),
    onSurfaceVariant = Color(0xFF63636A),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF5F5F7),
    surfaceContainerHigh = Color(0xFFEFEFF3),
    outline = Color(0x29000000),
    outlineVariant = Color(0x14000000),
    error = Color(0xFFE11D48)
)

val LocalSiftFilesColors = staticCompositionLocalOf { AmoledPalette }

object SiftFilesTheme {
    val colors: SiftFilesColors
        @Composable
        @ReadOnlyComposable
        get() = LocalSiftFilesColors.current
}

@Composable
fun SiftFilesTheme(
    darkAmoled: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = if (darkAmoled) AmoledPalette else LightPalette
    val scheme = if (darkAmoled) DarkScheme else LightScheme

    CompositionLocalProvider(LocalSiftFilesColors provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}
