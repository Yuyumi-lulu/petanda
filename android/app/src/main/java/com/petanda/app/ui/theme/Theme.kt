package com.petanda.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.petanda.app.data.normalizeThemeId

data class AppThemeSpec(
    val id: String,
    val name: String,
    val tagline: String,
    val isDark: Boolean,
    val isOled: Boolean,
    val colorScheme: ColorScheme,
    val swatchBg: Color,
    val swatchCard: Color,
    val swatchAccent: Color,
    val heroTop: Color,
    val heroBottom: Color,
    val heroBorder: Color,
    val widgetTextColor: Int,
    val widgetMutedColor: Int,
    val widgetAccentColor: Int,
    val widgetDividerColor: Int,
)

private val PureOledScheme = darkColorScheme(
    primary = Color(0xFF6E8BFF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF151E3E),
    onPrimaryContainer = Color(0xFFDBE4FF),
    secondary = Color(0xFF94A3B8),
    tertiary = Color(0xFF2DD4BF),
    background = Color(0xFF000000),
    surface = Color(0xFF0A0A0E),
    surfaceVariant = Color(0xFF12131A),
    onBackground = Color(0xFFF4F6FA),
    onSurface = Color(0xFFF4F6FA),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFFB7185),
    errorContainer = Color(0xFF31121D),
    outline = Color(0xFF20222E),
)

private val CyberOledScheme = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF082F49),
    onPrimaryContainer = Color(0xFFCFFAFE),
    secondary = Color(0xFFE879F9),
    tertiary = Color(0xFF38BDF8),
    background = Color(0xFF000000),
    surface = Color(0xFF090B14),
    surfaceVariant = Color(0xFF111626),
    onBackground = Color(0xFFECFEFF),
    onSurface = Color(0xFFECFEFF),
    onSurfaceVariant = Color(0xFF7DD3FC),
    error = Color(0xFFFB7185),
    errorContainer = Color(0xFF341225),
    outline = Color(0xFF1A2B45),
)

private val EmeraldOledScheme = darkColorScheme(
    primary = Color(0xFF34D399),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF063729),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFF6EE7B7),
    tertiary = Color(0xFF2DD4BF),
    background = Color(0xFF000000),
    surface = Color(0xFF070D0A),
    surfaceVariant = Color(0xFF101A15),
    onBackground = Color(0xFFECFDF5),
    onSurface = Color(0xFFECFDF5),
    onSurfaceVariant = Color(0xFF86EFAC),
    error = Color(0xFFFB7185),
    errorContainer = Color(0xFF30131C),
    outline = Color(0xFF193226),
)

private val DarkScheme = darkColorScheme(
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

private val LightScheme = lightColorScheme(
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

private val SunsetScheme = darkColorScheme(
    primary = Color(0xFFFF8A65),
    onPrimary = Color(0xFF1C0F24),
    primaryContainer = Color(0xFF462238),
    onPrimaryContainer = Color(0xFFFFE5DC),
    secondary = Color(0xFFFDBA74),
    tertiary = Color(0xFFF472B6),
    background = Color(0xFF160E1E),
    surface = Color(0xFF22152E),
    surfaceVariant = Color(0xFF2E1D3D),
    onBackground = Color(0xFFFFF5EE),
    onSurface = Color(0xFFFFF5EE),
    onSurfaceVariant = Color(0xFFD8B8CE),
    error = Color(0xFFFB7185),
    errorContainer = Color(0xFF401627),
    outline = Color(0xFF3D2750),
)

private val MatchaScheme = lightColorScheme(
    primary = Color(0xFF3B7A57),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEEE0),
    onPrimaryContainer = Color(0xFF153624),
    secondary = Color(0xFF52796F),
    tertiary = Color(0xFF65A30D),
    background = Color(0xFFF2F6EE),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE6EFE0),
    onBackground = Color(0xFF1D2C1F),
    onSurface = Color(0xFF1D2C1F),
    onSurfaceVariant = Color(0xFF536A55),
    error = Color(0xFFE11D48),
    errorContainer = Color(0xFFFFF1F2),
    outline = Color(0xFFD7E3CE),
)

private val KopiScheme = lightColorScheme(
    primary = Color(0xFF9A5528),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF2DFCF),
    onPrimaryContainer = Color(0xFF42210B),
    secondary = Color(0xFFC2783B),
    tertiary = Color(0xFF7C4D34),
    background = Color(0xFFF4ECE2),
    surface = Color(0xFFFBF8F3),
    surfaceVariant = Color(0xFFEAE0D2),
    onBackground = Color(0xFF312015),
    onSurface = Color(0xFF312015),
    onSurfaceVariant = Color(0xFF755B48),
    error = Color(0xFFD93838),
    errorContainer = Color(0xFFFDECEC),
    outline = Color(0xFFDDD0BE),
)

private val SakuraScheme = lightColorScheme(
    primary = Color(0xFFD9467A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFCE2EB),
    onPrimaryContainer = Color(0xFF581630),
    secondary = Color(0xFFDB2777),
    tertiary = Color(0xFFEC4899),
    background = Color(0xFFFDF5F7),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF8E8EE),
    onBackground = Color(0xFF321622),
    onSurface = Color(0xFF321622),
    onSurfaceVariant = Color(0xFF7D5364),
    error = Color(0xFFE11D48),
    errorContainer = Color(0xFFFFF1F2),
    outline = Color(0xFFEED6DF),
)

val APP_THEMES: List<AppThemeSpec> = listOf(
    AppThemeSpec(
        id = "oled",
        name = "Pure OLED",
        tagline = "True-black AMOLED",
        isDark = true,
        isOled = true,
        colorScheme = PureOledScheme,
        swatchBg = Color(0xFF000000),
        swatchCard = Color(0xFF10121B),
        swatchAccent = Color(0xFF6E8BFF),
        heroTop = Color(0xFF0C1226),
        heroBottom = Color(0xFF04050B),
        heroBorder = Color(0xFF28355E),
        widgetTextColor = 0xFFF4F6FA.toInt(),
        widgetMutedColor = 0xFF94A3B8.toInt(),
        widgetAccentColor = 0xFF6E8BFF.toInt(),
        widgetDividerColor = 0xFF232634.toInt(),
    ),
    AppThemeSpec(
        id = "cyber",
        name = "Cyber OLED",
        tagline = "Neon cyan & black",
        isDark = true,
        isOled = true,
        colorScheme = CyberOledScheme,
        swatchBg = Color(0xFF000000),
        swatchCard = Color(0xFF0E1424),
        swatchAccent = Color(0xFF22D3EE),
        heroTop = Color(0xFF072133),
        heroBottom = Color(0xFF090616),
        heroBorder = Color(0xFF1B5B78),
        widgetTextColor = 0xFFECFEFF.toInt(),
        widgetMutedColor = 0xFF7DD3FC.toInt(),
        widgetAccentColor = 0xFF22D3EE.toInt(),
        widgetDividerColor = 0xFF164E63.toInt(),
    ),
    AppThemeSpec(
        id = "emerald_oled",
        name = "Emerald OLED",
        tagline = "Mint glow on black",
        isDark = true,
        isOled = true,
        colorScheme = EmeraldOledScheme,
        swatchBg = Color(0xFF000000),
        swatchCard = Color(0xFF0C1712),
        swatchAccent = Color(0xFF34D399),
        heroTop = Color(0xFF072A1E),
        heroBottom = Color(0xFF030806),
        heroBorder = Color(0xFF196146),
        widgetTextColor = 0xFFECFDF5.toInt(),
        widgetMutedColor = 0xFF86EFAC.toInt(),
        widgetAccentColor = 0xFF34D399.toInt(),
        widgetDividerColor = 0xFF065F46.toInt(),
    ),
    AppThemeSpec(
        id = "system",
        name = "Auto System",
        tagline = "Follows your phone",
        isDark = false,
        isOled = false,
        colorScheme = LightScheme,
        swatchBg = Color(0xFFE5E7EB),
        swatchCard = Color(0xFF1E293B),
        swatchAccent = Color(0xFF3B5BFF),
        heroTop = Color(0xFF2548E6),
        heroBottom = Color(0xFF5B7BFF),
        heroBorder = Color(0x33FFFFFF),
        widgetTextColor = 0xFFF1F5F9.toInt(),
        widgetMutedColor = 0xFF94A3B8.toInt(),
        widgetAccentColor = 0xFF6B84FF.toInt(),
        widgetDividerColor = 0xFF24304A.toInt(),
    ),
    AppThemeSpec(
        id = "dark",
        name = "Midnight Ink",
        tagline = "Deep slate indigo",
        isDark = true,
        isOled = false,
        colorScheme = DarkScheme,
        swatchBg = Color(0xFF0B0F1A),
        swatchCard = Color(0xFF162036),
        swatchAccent = Color(0xFF6B84FF),
        heroTop = Color(0xFF1E2A4A),
        heroBottom = Color(0xFF3B2C4A),
        heroBorder = Color(0xFF2F3E68),
        widgetTextColor = 0xFFF1F5F9.toInt(),
        widgetMutedColor = 0xFF94A3B8.toInt(),
        widgetAccentColor = 0xFF6B84FF.toInt(),
        widgetDividerColor = 0xFF24304A.toInt(),
    ),
    AppThemeSpec(
        id = "light",
        name = "Alabaster Studio",
        tagline = "Warm crisp daylight",
        isDark = false,
        isOled = false,
        colorScheme = LightScheme,
        swatchBg = Color(0xFFF8F7F4),
        swatchCard = Color(0xFFFFFFFF),
        swatchAccent = Color(0xFF3B5BFF),
        heroTop = Color(0xFF2548E6),
        heroBottom = Color(0xFF5B7BFF),
        heroBorder = Color(0x28FFFFFF),
        widgetTextColor = 0xFF0F172A.toInt(),
        widgetMutedColor = 0xFF64748B.toInt(),
        widgetAccentColor = 0xFF3B5BFF.toInt(),
        widgetDividerColor = 0xFFE2E0D8.toInt(),
    ),
    AppThemeSpec(
        id = "sunset",
        name = "Sunset Shah Alam",
        tagline = "Plum dusk & coral",
        isDark = true,
        isOled = false,
        colorScheme = SunsetScheme,
        swatchBg = Color(0xFF160E1E),
        swatchCard = Color(0xFF2E1D3D),
        swatchAccent = Color(0xFFFF8A65),
        heroTop = Color(0xFF5C2342),
        heroBottom = Color(0xFF9E4438),
        heroBorder = Color(0xFF7D3B56),
        widgetTextColor = 0xFFFFF5EE.toInt(),
        widgetMutedColor = 0xFFE2B8C8.toInt(),
        widgetAccentColor = 0xFFFF8A65.toInt(),
        widgetDividerColor = 0xFF432856.toInt(),
    ),
    AppThemeSpec(
        id = "matcha",
        name = "Matcha Latte",
        tagline = "Calm sage botanical",
        isDark = false,
        isOled = false,
        colorScheme = MatchaScheme,
        swatchBg = Color(0xFFF2F6EE),
        swatchCard = Color(0xFFFFFFFF),
        swatchAccent = Color(0xFF3B7A57),
        heroTop = Color(0xFF2F6949),
        heroBottom = Color(0xFF57966B),
        heroBorder = Color(0x28FFFFFF),
        widgetTextColor = 0xFF1D2C1F.toInt(),
        widgetMutedColor = 0xFF536A55.toInt(),
        widgetAccentColor = 0xFF3B7A57.toInt(),
        widgetDividerColor = 0xFFD2E0C8.toInt(),
    ),
    AppThemeSpec(
        id = "kopi",
        name = "Kopi Susu",
        tagline = "Warm espresso cream",
        isDark = false,
        isOled = false,
        colorScheme = KopiScheme,
        swatchBg = Color(0xFFF4ECE2),
        swatchCard = Color(0xFFFBF8F3),
        swatchAccent = Color(0xFF9A5528),
        heroTop = Color(0xFF6B3819),
        heroBottom = Color(0xFFAD6532),
        heroBorder = Color(0x28FFFFFF),
        widgetTextColor = 0xFF312015.toInt(),
        widgetMutedColor = 0xFF755B48.toInt(),
        widgetAccentColor = 0xFF9A5528.toInt(),
        widgetDividerColor = 0xFFDECDB8.toInt(),
    ),
    AppThemeSpec(
        id = "sakura",
        name = "Sakura Blush",
        tagline = "Soft rose petal",
        isDark = false,
        isOled = false,
        colorScheme = SakuraScheme,
        swatchBg = Color(0xFFFDF5F7),
        swatchCard = Color(0xFFFFFFFF),
        swatchAccent = Color(0xFFD9467A),
        heroTop = Color(0xFFB83264),
        heroBottom = Color(0xFFE06490),
        heroBorder = Color(0x28FFFFFF),
        widgetTextColor = 0xFF321622.toInt(),
        widgetMutedColor = 0xFF7D5364.toInt(),
        widgetAccentColor = 0xFFD9467A.toInt(),
        widgetDividerColor = 0xFFF1D4DF.toInt(),
    ),
)

val LocalAppThemeSpec = staticCompositionLocalOf {
    APP_THEMES.first { it.id == "light" }
}

fun resolveThemeSpec(themeId: String, systemDark: Boolean): AppThemeSpec {
    val clean = normalizeThemeId(themeId)
    if (clean == "system") {
        return APP_THEMES.first { it.id == if (systemDark) "dark" else "light" }
    }
    return APP_THEMES.firstOrNull { it.id == clean } ?: APP_THEMES.first { it.id == "light" }
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF3B5BFF)): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(fallback)
}

fun themeHeroBrush(spec: AppThemeSpec, minuteOfDay: Int): Brush {
    if (spec.id != "light" && spec.id != "dark" && spec.id != "system") {
        return Brush.linearGradient(listOf(spec.heroTop, spec.heroBottom))
    }
    return timeOfDayHeroBrush(minuteOfDay, spec.isDark)
}

fun timeOfDayHeroBrush(minuteOfDay: Int, isDark: Boolean): Brush {
    return when {
        minuteOfDay in 300..719 -> {
            if (isDark) {
                Brush.linearGradient(listOf(Color(0xFF1E2A4A), Color(0xFF3B2C4A)))
            } else {
                Brush.linearGradient(listOf(Color(0xFF2548E6), Color(0xFF5B7BFF)))
            }
        }
        minuteOfDay in 720..1049 -> {
            if (isDark) {
                Brush.linearGradient(listOf(Color(0xFF12304A), Color(0xFF1E2952)))
            } else {
                Brush.linearGradient(listOf(Color(0xFF0F6FE0), Color(0xFF3B5BFF)))
            }
        }
        else -> {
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
    val systemDark = isSystemInDarkTheme()
    val spec = resolveThemeSpec(themeMode, systemDark)
    CompositionLocalProvider(LocalAppThemeSpec provides spec) {
        MaterialTheme(
            colorScheme = spec.colorScheme,
            content = content,
        )
    }
}
