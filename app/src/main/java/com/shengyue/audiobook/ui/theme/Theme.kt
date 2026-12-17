package com.shengyue.audiobook.ui.theme

import android.os.Build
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
import androidx.compose.ui.unit.sp

/**
 * Legacy alias kept so any external references continue to compile cleanly.
 * All authoritative values now live in [OnyxTokens].
 */
object ShengYueTokens {
    val Canvas = OnyxTokens.Page
    val Surface = OnyxTokens.Sheet
    val SurfaceAlt = OnyxTokens.Key
    val Ink = OnyxTokens.Ink
    val MutedInk = OnyxTokens.Ink3
    val Pine = OnyxTokens.White
    val PineSoft = OnyxTokens.Lift
    val Brass = OnyxTokens.Ink2
    val Line = OnyxTokens.CapsuleEdge
}

private val OnyxDarkColors = darkColorScheme(
    primary = OnyxTokens.White,
    onPrimary = OnyxTokens.OnWhite,
    primaryContainer = OnyxTokens.Lift,
    onPrimaryContainer = OnyxTokens.Ink,
    inversePrimary = OnyxTokens.OnWhite,
    secondary = OnyxTokens.Ink2,
    onSecondary = OnyxTokens.OnWhite,
    secondaryContainer = OnyxTokens.Key,
    onSecondaryContainer = OnyxTokens.Ink,
    tertiary = OnyxTokens.Ink2,
    onTertiary = OnyxTokens.OnWhite,
    tertiaryContainer = OnyxTokens.Sheet,
    onTertiaryContainer = OnyxTokens.Ink,
    background = OnyxTokens.Page,
    onBackground = OnyxTokens.Ink,
    surface = OnyxTokens.Sheet,
    onSurface = OnyxTokens.Ink,
    surfaceVariant = OnyxTokens.Key,
    onSurfaceVariant = OnyxTokens.Ink3,
    surfaceTint = Color.Transparent,
    surfaceDim = OnyxTokens.Page,
    surfaceBright = OnyxTokens.Lift,
    outline = OnyxTokens.Lift,
    outlineVariant = OnyxTokens.CapsuleEdge,
    error = OnyxTokens.Ink,
    onError = OnyxTokens.OnWhite,
    errorContainer = OnyxTokens.Key,
    onErrorContainer = OnyxTokens.Ink,
    surfaceContainerLowest = OnyxTokens.Page,
    surfaceContainerLow = OnyxTokens.Sheet,
    surfaceContainer = OnyxTokens.Sheet,
    surfaceContainerHigh = OnyxTokens.Key,
    surfaceContainerHighest = OnyxTokens.Lift,
    inverseSurface = OnyxTokens.White,
    inverseOnSurface = OnyxTokens.OnWhite,
    scrim = OnyxTokens.ScrimModal,
)

private val OnyxLightColors = lightColorScheme(
    primary = OnyxTokens.LightInk,
    onPrimary = Color.White,
    primaryContainer = OnyxTokens.LightKey,
    onPrimaryContainer = OnyxTokens.LightInk,
    inversePrimary = OnyxTokens.White,
    secondary = OnyxTokens.LightInk2,
    onSecondary = Color.White,
    secondaryContainer = OnyxTokens.LightKey,
    onSecondaryContainer = OnyxTokens.LightInk,
    background = OnyxTokens.LightPage,
    onBackground = OnyxTokens.LightInk,
    surface = OnyxTokens.LightSheet,
    onSurface = OnyxTokens.LightInk,
    surfaceVariant = OnyxTokens.LightKey,
    onSurfaceVariant = OnyxTokens.LightInk3,
    surfaceTint = Color.Transparent,
    outline = OnyxTokens.LightLift,
    outlineVariant = OnyxTokens.LightKey,
    surfaceContainerLowest = OnyxTokens.LightSheet,
    surfaceContainerLow = OnyxTokens.LightSheet,
    surfaceContainer = OnyxTokens.LightKey,
    surfaceContainerHigh = OnyxTokens.LightKey,
    surfaceContainerHighest = OnyxTokens.LightLift,
    scrim = OnyxTokens.ScrimModal,
)

/**
 * Onyx Chapters typography: one grotesk sans-serif set Heavy/Bold.
 * Digits use tabular figures (`tnum`) throughout.
 */
private val OnyxTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp,
        lineHeight = 37.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 31.sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.5.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.5.sp,
        fontFeatureSettings = "tnum",
    ),
)

private val OnyxShapes = Shapes(
    extraSmall = RoundedCornerShape(OnyxTokens.RadiusBadge),
    small = RoundedCornerShape(OnyxTokens.RadiusKey),
    medium = RoundedCornerShape(OnyxTokens.RadiusRow),
    large = RoundedCornerShape(OnyxTokens.RadiusTile),
    extraLarge = RoundedCornerShape(OnyxTokens.RadiusCard),
)

@Composable
fun ShengYueTheme(
    theme: String = "dark",
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    // Onyx Chapters is dark-first (true black #000000).
    // "light" explicitly opts into the secondary light palette; "system" defaults to true-black dark mode.
    val dark = when (theme) {
        "light" -> false
        else -> true
    }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> OnyxDarkColors
        else -> OnyxLightColors
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = OnyxTypography,
        shapes = OnyxShapes,
        content = content,
    )
}
