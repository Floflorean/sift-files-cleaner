package com.saulo.siftfiles.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkFallbackScheme = darkColorScheme(
    primary = Color(0xFF4D8BFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1D3557),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    background = Color(0xFF141517),
    onBackground = Color(0xFFF2F4F8),
    surface = Color(0xFF1B1D21),
    onSurface = Color(0xFFF2F4F8),
    surfaceVariant = Color(0xFF23262C),
    onSurfaceVariant = Color(0xFF9AA2B1),
    outline = Color(0xFF2E333C),
    error = Color(0xFFF87171),
    onError = Color(0xFF1F0808),
    errorContainer = Color(0xFF451A1A),
    onErrorContainer = Color(0xFFFECACA)
)

private val LightFallbackScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF475569),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF111318),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111318),
    surfaceVariant = Color(0xFFEFF2F7),
    onSurfaceVariant = Color(0xFF5A6270),
    outline = Color(0xFFE2E6EE),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

val KeepGreen = Color(0xFF10B981)
val TrashRed = Color(0xFFEF4444)

@Composable
fun SiftFilesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = remember(darkTheme, dynamicColor, context) {
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            darkTheme -> DarkFallbackScheme
            else -> LightFallbackScheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
