package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.system.RuntimeAppConfig

val LocalRuntimeAppConfig = staticCompositionLocalOf { RuntimeAppConfig() }

private val LightColorScheme = lightColorScheme(
    primary = MagentaPrimary,
    onPrimary = Color.White,
    primaryContainer = MagentaLightContainer,
    onPrimaryContainer = MagentaDark,
    secondary = FestiveCrimson,
    onSecondary = Color.White,
    secondaryContainer = FestiveGoldSoft,
    onSecondaryContainer = Color(0xFF5D4000),
    tertiary = FestiveGold,
    onTertiary = TextPrimary,
    background = BackgroundSoft,
    onBackground = TextPrimary,
    surface = SurfaceWhite,
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFFF3EEF6),
    onSurfaceVariant = TextSecondary,
    outline = CardBorder,
    error = ErrorRed,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFF472D0),
    onPrimary = Color(0xFF440034),
    primaryContainer = Color(0xFF6B0055),
    onPrimaryContainer = MagentaLightContainer,
    secondary = Color(0xFFFF8A80),
    onSecondary = Color(0xFF490000),
    tertiary = FestiveGold,
    background = DarkSurface,
    onBackground = Color(0xFFF5EFF7),
    surface = DarkSurfaceVariant,
    onSurface = Color(0xFFF5EFF7),
    surfaceVariant = Color(0xFF31273C),
    onSurfaceVariant = Color(0xFFCBC1D6),
    outline = Color(0xFF43374F),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val BlackAmoledColorScheme = darkColorScheme(
    primary = Color(0xFFF472D0),
    onPrimary = Color(0xFF2B0020),
    primaryContainer = Color(0xFF5B0047),
    onPrimaryContainer = Color(0xFFFFD8F0),
    secondary = Color(0xFFFF8A80),
    onSecondary = Color(0xFF490000),
    tertiary = FestiveGold,
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF101014),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF1C1C22),
    onSurfaceVariant = Color(0xFFC8C5D0),
    outline = Color(0xFF2E2E38),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private fun parseHexColorOrNull(hex: String): Color? {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6 && clean.length != 8) return null
    val parsed = clean.toLongOrNull(16) ?: return null
    val argb = if (clean.length == 6) (0xFF000000L or parsed) else parsed
    return Color(argb)
}

private fun buildCustomColorScheme(config: RuntimeAppConfig): ColorScheme {
    val bg = parseHexColorOrNull(config.customBackgroundHex) ?: BackgroundSoft
    val isDarkBg = bg.luminance() < 0.35f
    val defaultSurface = if (isDarkBg) Color(0xFF16161B) else SurfaceWhite
    val surf = parseHexColorOrNull(config.customSurfaceHex) ?: defaultSurface
    val prim = parseHexColorOrNull(config.customPrimaryHex)
        ?: if (isDarkBg) Color(0xFFF472D0) else MagentaPrimary
    val secDark = parseHexColorOrNull(config.customSecondaryHex) ?: Color(0xFFFF8A80)
    val secLight = parseHexColorOrNull(config.customSecondaryHex) ?: FestiveCrimson
    val onBg = if (isDarkBg) Color(0xFFF5F5F5) else TextPrimary
    val onSurf = if (surf.luminance() < 0.35f) Color(0xFFF5F5F5) else TextPrimary
    val onSurfVar = if (surf.luminance() < 0.35f) Color(0xFFC8C5D0) else TextSecondary
    val onPrim = if (prim.luminance() < 0.45f) Color.White else Color(0xFF1A0014)

    return if (isDarkBg) {
        darkColorScheme(
            primary = prim,
            onPrimary = onPrim,
            primaryContainer = prim.copy(alpha = 0.25f),
            onPrimaryContainer = Color(0xFFFFD8F0),
            secondary = secDark,
            onSecondary = Color(0xFF490000),
            tertiary = FestiveGold,
            background = bg,
            onBackground = onBg,
            surface = surf,
            onSurface = onSurf,
            surfaceVariant = surf.copy(alpha = 0.85f),
            onSurfaceVariant = onSurfVar,
            outline = Color(0xFF33333D),
            error = Color(0xFFF87171),
            onError = Color(0xFF450A0A)
        )
    } else {
        lightColorScheme(
            primary = prim,
            onPrimary = onPrim,
            primaryContainer = prim.copy(alpha = 0.14f),
            onPrimaryContainer = MagentaDark,
            secondary = secLight,
            onSecondary = Color.White,
            secondaryContainer = FestiveGoldSoft,
            onSecondaryContainer = Color(0xFF5D4000),
            tertiary = FestiveGold,
            onTertiary = TextPrimary,
            background = bg,
            onBackground = onBg,
            surface = surf,
            onSurface = onSurf,
            surfaceVariant = Color(0xFFF3EEF6),
            onSurfaceVariant = onSurfVar,
            outline = CardBorder,
            error = ErrorRed,
            onError = Color.White
        )
    }
}

@Composable
fun SubhomBazaarTheme(
    darkTheme: Boolean = false,
    runtimeConfig: RuntimeAppConfig = RuntimeAppConfig(),
    content: @Composable () -> Unit
) {
    val colorScheme = when (runtimeConfig.themeMode) {
        "BLACK_AMOLED" -> BlackAmoledColorScheme
        "DARK" -> DarkColorScheme
        "CUSTOM" -> buildCustomColorScheme(runtimeConfig)
        else -> if (darkTheme && isSystemInDarkTheme()) DarkColorScheme else LightColorScheme
    }
    CompositionLocalProvider(LocalRuntimeAppConfig provides runtimeConfig) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
