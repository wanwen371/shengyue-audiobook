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

/**
 * 语义色必须补全：M3 组件（Surface 的 tonal elevation、Snackbar、BottomSheet 等）
 * 会读 tertiary / inversePrimary / surfaceTint / surfaceDim / surfaceBright。
 * 这些角色如果不显式赋值，会落回 M3 基线调色板（一组偏紫的默认色），
 * 在松绿/黄铜的配色里非常突兀——这是此前深色下"某些控件颜色不对"的根因。
 */
private val LightColors = lightColorScheme(
    primary = ShengYueTokens.Pine,
    onPrimary = Color.White,
    primaryContainer = ShengYueTokens.PineSoft,
    onPrimaryContainer = Color(0xFF12332A),
    inversePrimary = ShengYueTokens.NightPine,
    secondary = Color(0xFF8A5A1E),
    onSecondary = Color.White,
    secondaryContainer = ShengYueTokens.BrassSoft,
    onSecondaryContainer = Color(0xFF43290E),
    // 信息色（视觉规范 §1：信息 #1F5FA8）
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
    surfaceDim = Color(0xFFDCE2DC),
    surfaceBright = Color(0xFFFBFDF9),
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
    inversePrimary = Color(0xFF1F5A4B),
    secondary = ShengYueTokens.NightBrass,
    onSecondary = Color(0xFF3A2508),
    secondaryContainer = Color(0xFF533B1B),
    onSecondaryContainer = Color(0xFFF5E3CD),
    // 深色下的信息色（视觉规范 §1：信息 #9BC7FF），保证与深色底 ≥ 4.5:1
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
    surfaceDim = Color(0xFF0A0F0D),
    surfaceBright = Color(0xFF323C37),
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
    // 中文标题不加负字距（视觉规范 §2）：原来的 -0.4sp / -0.2sp 用在中文上会让字挤在一起。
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
    // titleSmall 原来没定义，落到 M3 默认值（与自定义字阶的行高不一致）；
    // 人物表这类列表项标题用它，显式定义后整页行高才统一在 4dp 栅格上。
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    // 视觉规范 §2：最小字号 12sp，原 11sp 在 200% 字体缩放下最容易裁切
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
)

/** 圆角只用视觉规范 §4 的档位：6 缩略图 / 10 按钮 Chip / 16 字幕面板 / 24 Dialog。 */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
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
