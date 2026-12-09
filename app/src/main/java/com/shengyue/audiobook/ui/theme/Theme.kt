package com.shengyue.audiobook.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.material3.Typography

private val Paper = Color(0xFFFBF7F1)
private val Ink = Color(0xFF25221E)
private val Forest = Color(0xFF2F5D50)
private val ForestLight = Color(0xFF8FB9AA)
private val Amber = Color(0xFFC98B4B)
private val Sand = Color(0xFFF0E6D8)
private val Night = Color(0xFF141816)
private val NightCard = Color(0xFF1D2421)
private val NightText = Color(0xFFE9E4DA)

private val LightScheme = lightColorScheme(
    primary = Forest,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E9E2),
    onPrimaryContainer = Color(0xFF12332A),
    secondary = Amber,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF5E3CD),
    onSecondaryContainer = Color(0xFF43290E),
    background = Paper,
    onBackground = Ink,
    surface = Color(0xFFFFFCF8),
    onSurface = Ink,
    surfaceVariant = Sand,
    onSurfaceVariant = Color(0xFF5B554C),
    outline = Color(0xFF8D857A),
)

private val DarkScheme = darkColorScheme(
    primary = ForestLight,
    onPrimary = Color(0xFF0D2A22),
    primaryContainer = Color(0xFF24483D),
    onPrimaryContainer = Color(0xFFD8E9E2),
    secondary = Color(0xFFE0B57E),
    onSecondary = Color(0xFF3A2508),
    secondaryContainer = Color(0xFF533B1B),
    onSecondaryContainer = Color(0xFFF5E3CD),
    background = Night,
    onBackground = NightText,
    surface = NightCard,
    onSurface = NightText,
    surfaceVariant = Color(0xFF2A332E),
    onSurfaceVariant = Color(0xFFC3BDB2),
    outline = Color(0xFF8D877C),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp),
)

@Composable
fun ShengYueTheme(
    theme: String = "system",
    dynamicColor: Boolean = true,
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
        dark -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}
