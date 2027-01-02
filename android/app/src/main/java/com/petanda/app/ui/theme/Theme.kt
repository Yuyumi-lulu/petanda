package com.petanda.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF3B5BFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6EBFF),
    onPrimaryContainer = Color(0xFF172554),
    secondary = Color(0xFF4F46E5),
    tertiary = Color(0xFF0D9488),
    background = Color(0xFFF8F7F4),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF0EEE9),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF64748B),
    error = Color(0xFFE11D48),
    errorContainer = Color(0xFFFFF1F2),
    outline = Color(0xFFECEAE4),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6B84FF),
    onPrimary = Color(0xFF0B0F1A),
    primaryContainer = Color(0xFF1E2B57),
    onPrimaryContainer = Color(0xFFDBE4FF),
    secondary = Color(0xFF94A3B8),
    tertiary = Color(0xFF2DD4BF),
    background = Color(0xFF0B0F1A),
    surface = Color(0xFF131A2A),
    surfaceVariant = Color(0xFF1B2438),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFFB7185),
    errorContainer = Color(0xFF3D1926),
    outline = Color(0xFF1F2A40),
)

fun parseHexColor(hex: String, fallback: Color = Color(0xFF3B5BFF)): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(fallback)
}

fun timeOfDayHeroBrush(minuteOfDay: Int, isDark: Boolean): Brush {
    return when {
        minuteOfDay in 300..719 -> {
            // Morning warm sky
            if (isDark) {
                Brush.linearGradient(listOf(Color(0xFF1E2A4A), Color(0xFF3B2C4A)))
            } else {
                Brush.linearGradient(listOf(Color(0xFF2548E6), Color(0xFF5B7BFF)))
            }
        }
        minuteOfDay in 720..1049 -> {
            // Crisp afternoon azure
            if (isDark) {
                Brush.linearGradient(listOf(Color(0xFF12304A), Color(0xFF1E2952)))
            } else {
                Brush.linearGradient(listOf(Color(0xFF0F6FE0), Color(0xFF3B5BFF)))
            }
        }
        else -> {
            // Evening deep indigo-violet
            if (isDark) {
                Brush.linearGradient(listOf(Color(0xFF191936), Color(0xFF2E1E4A)))
            } else {
                Brush.linearGradient(listOf(Color(0xFF2B2D70), Color(0xFF553C9A)))
            }
        }
    }
}

fun timeOfDayGreeting(minuteOfDay: Int): String = when (minuteOfDay) {
    in 300..719 -> "Good morning"
    in 720..1049 -> "Good afternoon"
    in 1050..1319 -> "Good evening"
    else -> "Late night"
}

@Composable
fun PetandaTheme(
    themeMode: String = "system",
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content,
    )
}
