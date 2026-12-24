package ua.zt.svitlo.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ua.zt.svitlo.data.model.AccentPalette
import ua.zt.svitlo.data.model.ThemeMode

/**
 * Спокійні семантичні та структурні токени:
 * нейтральні графітові поверхні, тонкі hairline-межі та стримані кольори стану світла.
 */
@Immutable
data class SvitloExtendedColors(
    val isDark: Boolean,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val powerOn: Color,
    val powerOnTint: Color,
    val powerOff: Color,
    val powerOffTint: Color,
    val powerMaybe: Color,
    val powerMaybeTint: Color
)

private val LightExtendedColors = SvitloExtendedColors(
    isDark = false,
    hairline = Color(0x14141518),       // 8% primary
    textPrimary = Color(0xFF141518),
    textSecondary = Color(0xFF555963),
    textMuted = Color(0xFF767C88),
    powerOn = Color(0xFF168A5B),
    powerOnTint = Color(0x1A168A5B),
    powerOff = Color(0xFFD6383E),
    powerOffTint = Color(0x1AD6383E),
    powerMaybe = Color(0xFFC47A12),
    powerMaybeTint = Color(0x1FC47A12)
)

private val DarkExtendedColors = SvitloExtendedColors(
    isDark = true,
    hairline = Color(0x14F2F4F7),       // 8% primary
    textPrimary = Color(0xFFF2F4F7),
    textSecondary = Color(0xFFA2A8B4),
    textMuted = Color(0xFF7A818F),
    powerOn = Color(0xFF4CC38A),
    powerOnTint = Color(0x244CC38A),
    powerOff = Color(0xFFE55358),
    powerOffTint = Color(0x24E55358),
    powerMaybe = Color(0xFFF0B44A),
    powerMaybeTint = Color(0x24F0B44A)
)

val LocalSvitloColors = staticCompositionLocalOf { LightExtendedColors }

/**
 * Колір для прев'ю-кружечка палітри в меню налаштувань.
 */
fun AccentPalette.swatchColor(isDark: Boolean): Color = when (this) {
    AccentPalette.DYNAMIC -> if (isDark) Color(0xFF8AB4F8) else Color(0xFF2B6CB0)
    AccentPalette.BLUE -> if (isDark) Color(0xFF74A9FF) else Color(0xFF1A65DB)
    AccentPalette.VIOLET -> if (isDark) Color(0xFFB394FF) else Color(0xFF6E44D9)
    AccentPalette.EMERALD -> if (isDark) Color(0xFF53CE96) else Color(0xFF137E52)
    AccentPalette.AMBER -> if (isDark) Color(0xFFF2AD54) else Color(0xFFB8620B)
    AccentPalette.ROSE -> if (isDark) Color(0xFFF08792) else Color(0xFFC93C4B)
    AccentPalette.GRAPHITE -> if (isDark) Color(0xFFD0D5DD) else Color(0xFF2B2F36)
}

private fun buildColorScheme(palette: AccentPalette, dark: Boolean): ColorScheme {
    if (!dark) {
        val (primary, onPrimary, primaryContainer, onPrimaryContainer) = when (palette) {
            AccentPalette.BLUE, AccentPalette.DYNAMIC ->
                QuadColor(Color(0xFF1A65DB), Color.White, Color(0xFFE5EEFF), Color(0xFF0A2E6E))
            AccentPalette.VIOLET ->
                QuadColor(Color(0xFF6E44D9), Color.White, Color(0xFFEEE8FF), Color(0xFF2A1466))
            AccentPalette.EMERALD ->
                QuadColor(Color(0xFF137E52), Color.White, Color(0xFFE1F5EC), Color(0xFF073A25))
            AccentPalette.AMBER ->
                QuadColor(Color(0xFFB8620B), Color.White, Color(0xFFFFEEDB), Color(0xFF4C2500))
            AccentPalette.ROSE ->
                QuadColor(Color(0xFFC93C4B), Color.White, Color(0xFFFFE6E9), Color(0xFF5B0F19))
            AccentPalette.GRAPHITE ->
                QuadColor(Color(0xFF23262C), Color.White, Color(0xFFE8EAEE), Color(0xFF14161A))
        }
        return lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = primary,
            onSecondary = onPrimary,
            secondaryContainer = primaryContainer,
            onSecondaryContainer = onPrimaryContainer,
            background = Color(0xFFF6F7F9),
            onBackground = Color(0xFF141518),
            surface = Color(0xFFF6F7F9),
            onSurface = Color(0xFF141518),
            surfaceVariant = Color(0xFFECEEF2),
            onSurfaceVariant = Color(0xFF555963),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFFFFFF),
            surfaceContainer = Color(0xFFF1F2F6),
            surfaceContainerHigh = Color(0xFFEAECEF),
            outline = Color(0xFFD5D8DF),
            outlineVariant = Color(0x14141518),
            error = Color(0xFFC62E35),
            onError = Color.White,
            errorContainer = Color(0xFFFCE8E8),
            onErrorContainer = Color(0xFF5C1115)
        )
    } else {
        val (primary, onPrimary, primaryContainer, onPrimaryContainer) = when (palette) {
            AccentPalette.BLUE, AccentPalette.DYNAMIC ->
                QuadColor(Color(0xFF74A9FF), Color(0xFF08224D), Color(0xFF1A2D4D), Color(0xFFD4E4FF))
            AccentPalette.VIOLET ->
                QuadColor(Color(0xFFB394FF), Color(0xFF220E54), Color(0xFF2D204C), Color(0xFFE5DBFF))
            AccentPalette.EMERALD ->
                QuadColor(Color(0xFF53CE96), Color(0xFF052E1C), Color(0xFF143527), Color(0xFFC8F3DF))
            AccentPalette.AMBER ->
                QuadColor(Color(0xFFF2AD54), Color(0xFF3A1C00), Color(0xFF3E2912), Color(0xFFFFE1BC))
            AccentPalette.ROSE ->
                QuadColor(Color(0xFFF08792), Color(0xFF4A0A14), Color(0xFF421C22), Color(0xFFFFD8DC))
            AccentPalette.GRAPHITE ->
                QuadColor(Color(0xFFE4E7EC), Color(0xFF14161A), Color(0xFF282C34), Color(0xFFF2F4F7))
        }
        return darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = primary,
            onSecondary = onPrimary,
            secondaryContainer = primaryContainer,
            onSecondaryContainer = onPrimaryContainer,
            background = Color(0xFF0B0C0F),
            onBackground = Color(0xFFF2F4F7),
            surface = Color(0xFF0B0C0F),
            onSurface = Color(0xFFF2F4F7),
            surfaceVariant = Color(0xFF1D2026),
            onSurfaceVariant = Color(0xFFA2A8B4),
            surfaceContainerLowest = Color(0xFF0F1115),
            surfaceContainerLow = Color(0xFF15171C),
            surfaceContainer = Color(0xFF1A1D23),
            surfaceContainerHigh = Color(0xFF22262E),
            outline = Color(0xFF363B45),
            outlineVariant = Color(0x14F2F4F7),
            error = Color(0xFFEC6B70),
            onError = Color(0xFF3B080B),
            errorContainer = Color(0xFF39181B),
            onErrorContainer = Color(0xFFFFD6D8)
        )
    }
}

private data class QuadColor(
    val primary: Color,
    val onPrimary: Color,
    val container: Color,
    val onContainer: Color
)

private val SvitloTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 36.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineSmall = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Medium
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun SvitloTheme(
    themeMode: ThemeMode,
    accentPalette: AccentPalette = AccentPalette.DYNAMIC,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val baseScheme = buildColorScheme(accentPalette, darkTheme)

    val colorScheme = if (accentPalette == AccentPalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val sys = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        // Беремо акцент із системної палітри Android (Material You), зберігаючи чисті нейтральні поверхні
        baseScheme.copy(
            primary = sys.primary,
            onPrimary = sys.onPrimary,
            primaryContainer = sys.primaryContainer,
            onPrimaryContainer = sys.onPrimaryContainer,
            secondary = sys.secondary,
            secondaryContainer = sys.secondaryContainer,
            onSecondaryContainer = sys.onSecondaryContainer
        )
    } else {
        baseScheme
    }

    val extended = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalSvitloColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SvitloTypography,
            content = content
        )
    }
}
