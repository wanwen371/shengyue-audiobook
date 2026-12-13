package com.shengyue.audiobook.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ShengYue design tokens v3 — "温润纸感 × 声学秩序".
 *
 * Warm rice-paper canvas (#F5F3EC), deep pine green (#1B5E4B), warm charcoal ink (#17181A),
 * and brass accent (#B07D32). Dark mode shifts to warm ink-pine (#121614) with elevated
 * card surfaces (#1A201D) and celadon-pine (#4DB092).
 */
object ShengYueTokens {
    // Light (Warm Rice Paper)
    val Canvas = Color(0xFFF5F3EC)
    val Surface = Color(0xFFFAF8F3)
    val SurfaceAlt = Color(0xFFECE8DD)
    val Ink = Color(0xFF17181A)
    val MutedInk = Color(0xFF666862)
    val Pine = Color(0xFF1B5E4B)
    val PineSoft = Color(0xFFDCEAE4)
    val Brass = Color(0xFFB07D32)
    val BrassSoft = Color(0xFFF3E6D0)
    val Line = Color(0xFFE2DDD1)

    // Dark (Warm Ink-Pine Night Reading)
    val NightCanvas = Color(0xFF121614)
    val NightSurface = Color(0xFF1A201D)
    val NightSurfaceAlt = Color(0xFF232B27)
    val NightInk = Color(0xFFECEAE2)
    val NightMuted = Color(0xFF9EA39C)
    val NightPine = Color(0xFF4DB092)
    val NightPineSoft = Color(0xFF1E3A31)
    val NightBrass = Color(0xFFDFB26F)
    val NightLine = Color(0xFF2B342F)

    const val Space1 = 4
    const val Space2 = 8
    const val Space3 = 12
    const val Space4 = 16
    const val Space5 = 24
    const val Space6 = 32
    const val Space7 = 48
    const val Space8 = 64
}

private val LightColors = lightColorScheme(
    primary = ShengYueTokens.Pine,
    onPrimary = Color.White,
    primaryContainer = ShengYueTokens.PineSoft,
    onPrimaryContainer = Color(0xFF10352A),
    inversePrimary = ShengYueTokens.NightPine,
    secondary = Color(0xFF8A5A1E),
    onSecondary = Color.White,
    secondaryContainer = ShengYueTokens.BrassSoft,
    onSecondaryContainer = Color(0xFF43290E),
    tertiary = Color(0xFF1F5FA8),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD7E5F7),
    onTertiaryContainer = Color(0xFF0B2B4D),
    background = ShengYueTokens.Canvas,
    onBackground = ShengYueTokens.Ink,
    surface = ShengYueTokens.Surface,
    onSurface = ShengYueTokens.Ink,
    surfaceVariant = ShengYueTokens.SurfaceAlt,
    onSurfaceVariant = ShengYueTokens.MutedInk,
    surfaceTint = ShengYueTokens.Pine,
    surfaceDim = Color(0xFFE3DFD3),
    surfaceBright = Color(0xFFFDFCF8),
    outline = Color(0xFF868880),
    outlineVariant = ShengYueTokens.Line,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF8F3),
    surfaceContainer = Color(0xFFF2EFE6),
    surfaceContainerHigh = Color(0xFFEBE7DC),
    surfaceContainerHighest = Color(0xFFE3DFD2),
    inverseSurface = Color(0xFF2B2D2A),
    inverseOnSurface = Color(0xFFF3F1EA),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = ShengYueTokens.NightPine,
    onPrimary = Color(0xFF0A261E),
    primaryContainer = ShengYueTokens.NightPineSoft,
    onPrimaryContainer = Color(0xFFD6EDE5),
    inversePrimary = ShengYueTokens.Pine,
    secondary = ShengYueTokens.NightBrass,
    onSecondary = Color(0xFF3A2508),
    secondaryContainer = Color(0xFF533B1B),
    onSecondaryContainer = Color(0xFFF5E3CD),
    tertiary = Color(0xFF9BC7FF),
    onTertiary = Color(0xFF00305F),
    tertiaryContainer = Color(0xFF1B4380),
    onTertiaryContainer = Color(0xFFD7E5F7),
    background = ShengYueTokens.NightCanvas,
    onBackground = ShengYueTokens.NightInk,
    surface = ShengYueTokens.NightSurface,
    onSurface = ShengYueTokens.NightInk,
    surfaceVariant = ShengYueTokens.NightSurfaceAlt,
    onSurfaceVariant = ShengYueTokens.NightMuted,
    surfaceTint = ShengYueTokens.NightPine,
    surfaceDim = Color(0xFF0C0F0E),
    surfaceBright = Color(0xFF313A35),
    outline = Color(0xFF626C66),
    outlineVariant = ShengYueTokens.NightLine,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainerLowest = Color(0xFF0E1210),
    surfaceContainerLow = Color(0xFF171C19),
    surfaceContainer = Color(0xFF1E2521),
    surfaceContainerHigh = Color(0xFF252E29),
    surfaceContainerHighest = Color(0xFF2D3731),
    inverseSurface = Color(0xFFE5E3DB),
    inverseOnSurface = Color(0xFF262927),
    scrim = Color(0xFF000000),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 42.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 34.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun ShengYueTheme(
    theme: String = "system",
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
