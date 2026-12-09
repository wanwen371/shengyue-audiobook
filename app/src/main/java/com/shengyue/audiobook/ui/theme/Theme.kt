package com.shengyue.audiobook.ui.theme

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
import android.os.Build

/**
 * ShengYue design tokens — "夜间书房 / 书脊索引".
 *
 * The interface borrows from a private reading room: cool paper, ink, pine
 * green and a single brass accent. Book rows use a vertical "spine" strip to
 * encode state, while hairline rules replace heavy cards. The result is calm,
 * editorial and deliberately different from a generic rounded-card app.
 */
object ShengYueTokens {
    // Light
    val Canvas = Color(0xFFF5F6F2)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceAlt = Color(0xFFEDF1EC)
    val Ink = Color(0xFF18211D)
    val MutedInk = Color(0xFF5F6B65)
    val Pine = Color(0xFF1F5A4B)
    val PineSoft = Color(0xFFDDEBE5)
    val Brass = Color(0xFFB07D32)
    val BrassSoft = Color(0xFFF2E5CF)
    val Line = Color(0xFFDDE2DE)

    // Dark
    val NightCanvas = Color(0xFF0E1412)
    val NightSurface = Color(0xFF151D19)
    val NightSurfaceAlt = Color(0xFF1C2722)
    val NightInk = Color(0xFFE8EEE9)
    val NightMuted = Color(0xFFA2AFA8)
    val NightPine = Color(0xFF8CC7B4)
    val NightPineSoft = Color(0xFF203A32)
    val NightBrass = Color(0xFFDFB26F)
    val NightLine = Color(0xFF2B3832)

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
    onPrimaryContainer = Color(0xFF12332A),
    secondary = Color(0xFF8A5A1E),
    onSecondary = Color.White,
    secondaryContainer = ShengYueTokens.BrassSoft,
    onSecondaryContainer = Color(0xFF43290E),
    background = ShengYueTokens.Canvas,
    onBackground = ShengYueTokens.Ink,
    surface = ShengYueTokens.Surface,
    onSurface = ShengYueTokens.Ink,
    surfaceVariant = ShengYueTokens.SurfaceAlt,
    onSurfaceVariant = ShengYueTokens.MutedInk,
    outline = Color(0xFF7C8982),
    error = Color(0xFFB3261E),
    onError = Color.White,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F9F5),
    surfaceContainer = Color(0xFFF0F3EE),
    surfaceContainerHigh = Color(0xFFE9EDE7),
    surfaceContainerHighest = Color(0xFFE2E7E1),
    outlineVariant = Color(0xFFC0CAC3),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    inverseSurface = Color(0xFF2D322F),
    inverseOnSurface = Color(0xFFF0F1EC),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = ShengYueTokens.NightPine,
    onPrimary = Color(0xFF0B2A24),
    primaryContainer = ShengYueTokens.NightPineSoft,
    onPrimaryContainer = Color(0xFFD8E9E2),
    secondary = ShengYueTokens.NightBrass,
    onSecondary = Color(0xFF3A2508),
    secondaryContainer = Color(0xFF533B1B),
    onSecondaryContainer = Color(0xFFF5E3CD),
    background = ShengYueTokens.NightCanvas,
    onBackground = ShengYueTokens.NightInk,
    surface = ShengYueTokens.NightSurface,
    onSurface = ShengYueTokens.NightInk,
    surfaceVariant = ShengYueTokens.NightSurfaceAlt,
    onSurfaceVariant = ShengYueTokens.NightMuted,
    outline = Color(0xFF5C6B63),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    surfaceContainerLowest = Color(0xFF0A0F0D),
    surfaceContainerLow = Color(0xFF111815),
    surfaceContainer = Color(0xFF19211D),
    surfaceContainerHigh = Color(0xFF202A24),
    surfaceContainerHighest = Color(0xFF28332C),
    outlineVariant = Color(0xFF2B3832),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE2E3DE),
    inverseOnSurface = Color(0xFF2F312E),
    scrim = Color(0xFF000000),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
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
