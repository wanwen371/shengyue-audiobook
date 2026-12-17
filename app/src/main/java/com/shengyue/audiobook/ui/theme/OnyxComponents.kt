package com.shengyue.audiobook.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlin.math.abs

/**
 * The signature **Notched Rail** from Onyx Chapters:
 * A thin line cut into [segments] parts separated by clear gaps.
 * White marks the reached portion; [OnyxTokens.Lift] marks the remainder.
 */
@Composable
fun NotchedRail(
    progress: Float,
    modifier: Modifier = Modifier,
    segments: Int = 6,
    height: Dp = OnyxTokens.RailHeight,
    gap: Dp = OnyxTokens.RailGap,
    showKnob: Boolean = false,
    reachedColor: Color = OnyxTokens.White,
    restColor: Color = OnyxTokens.Lift,
) {
    val safeProgress = progress.coerceIn(0f, 1f)
    val safeSegments = segments.coerceIn(1, 14)
    val boxHeight = if (showKnob) maxOf(height, 16.dp) else height
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(boxHeight),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(boxHeight),
        ) {
            val railH = height.toPx()
            val gapPx = gap.toPx()
            val totalGap = gapPx * (safeSegments - 1)
            val segW = ((size.width - totalGap) / safeSegments).coerceAtLeast(1f)
            val top = (size.height - railH) / 2f
            val corner = CornerRadius(railH / 2f, railH / 2f)
            val fillX = size.width * safeProgress

            for (i in 0 until safeSegments) {
                val x = i * (segW + gapPx)
                drawRoundRect(
                    color = restColor,
                    topLeft = Offset(x, top),
                    size = Size(segW, railH),
                    cornerRadius = corner,
                )
                if (fillX > x) {
                    val drawnW = (fillX - x).coerceAtMost(segW)
                    drawRoundRect(
                        color = reachedColor,
                        topLeft = Offset(x, top),
                        size = Size(drawnW, railH),
                        cornerRadius = if (drawnW >= segW - 0.5f) corner else CornerRadius(railH / 2f, 0f),
                    )
                }
            }

            if (showKnob) {
                val knobRadius = 7.dp.toPx()
                val cx = fillX.coerceIn(knobRadius, size.width - knobRadius)
                drawCircle(
                    color = reachedColor,
                    radius = knobRadius,
                    center = Offset(cx, size.height / 2f),
                )
            }
        }
    }
}

/**
 * Flat 16:9 **Onyx Poster**:
 * Uses the book's real cover image if present (strictly clipped with clipToBounds),
 * otherwise renders a flat saturated diagonal two-stop poster with one big cropped geometric motif.
 */
@Composable
fun OnyxPoster(
    coverUri: String?,
    title: String,
    seed: Long = 0L,
    badge: String? = null,
    radius: Dp = OnyxTokens.RadiusThumb,
    modifier: Modifier = Modifier,
) {
    val palette = remember(seed, title) { OnyxTokens.paletteFor(seed, title) }
    val shape = RoundedCornerShape(radius)
    Box(
        modifier = modifier
            .clip(shape)
            .clipToBounds()
            .background(
                Brush.linearGradient(
                    colors = listOf(palette.topLeft, palette.bottomRight),
                    start = Offset.Zero,
                    end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                ),
            ),
    ) {
        if (!coverUri.isNullOrBlank()) {
            AsyncImage(
                model = coverUri,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .clipToBounds(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                when (palette.motifStyle) {
                    0 -> {
                        // Vermilion: big cropped disc + deep inner disc
                        drawCircle(palette.quiet, radius = h * 0.72f, center = Offset(w * 0.78f, h * 0.85f))
                        drawCircle(palette.motif, radius = h * 0.42f, center = Offset(w * 0.25f, h * 0.28f))
                    }
                    1 -> {
                        // Navy: bold rounded bars (audio rhythm motif)
                        val barW = w * 0.10f
                        val heights = floatArrayOf(0.42f, 0.78f, 0.56f, 0.90f, 0.48f)
                        heights.forEachIndexed { idx, frac ->
                            val x = w * 0.16f + idx * (barW * 1.45f)
                            val bh = h * frac
                            val color = if (idx == 3) palette.motif else palette.quiet
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(x, h - bh),
                                size = Size(barW, bh + h * 0.12f),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                            )
                        }
                    }
                    2 -> {
                        // Teal: diagonal stripes + accent disc
                        for (i in 0..3) {
                            val y = h * (0.18f + i * 0.26f)
                            drawLine(
                                color = if (i == 1) palette.motif else palette.quiet.copy(alpha = 0.75f),
                                start = Offset(-w * 0.1f, y),
                                end = Offset(w * 1.1f, y - h * 0.35f),
                                strokeWidth = h * 0.08f,
                                cap = StrokeCap.Round,
                            )
                        }
                        drawCircle(palette.motif, radius = h * 0.16f, center = Offset(w * 0.72f, h * 0.34f))
                    }
                    3 -> {
                        // Sun: concentric cropped rings from bottom-right corner
                        val center = Offset(w * 0.88f, h * 0.92f)
                        drawCircle(palette.motif, radius = h * 0.95f, center = center, style = Stroke(width = h * 0.11f))
                        drawCircle(palette.motif, radius = h * 0.62f, center = center, style = Stroke(width = h * 0.11f))
                        drawCircle(palette.motif, radius = h * 0.28f, center = center)
                    }
                    4 -> {
                        // Violet: staircase of blocks
                        for (i in 0..3) {
                            val bw = w * 0.28f
                            val bh = h * (0.30f + i * 0.22f)
                            drawRoundRect(
                                color = if (i == 2) palette.motif else palette.motif.copy(alpha = 0.24f + i * 0.12f),
                                topLeft = Offset(i * w * 0.20f, h - bh),
                                size = Size(bw, bh + h * 0.1f),
                                cornerRadius = CornerRadius(h * 0.06f, h * 0.06f),
                            )
                        }
                    }
                    5 -> {
                        // Bone: overlapping discs with one vermilion pop
                        drawCircle(palette.motif, radius = h * 0.56f, center = Offset(w * 0.34f, h * 0.62f))
                        drawCircle(palette.quiet, radius = h * 0.36f, center = Offset(w * 0.68f, h * 0.42f))
                    }
                    else -> {
                        // Pink: bold wave path + disc
                        val path = Path().apply {
                            moveTo(0f, h * 0.68f)
                            cubicTo(w * 0.25f, h * 0.15f, w * 0.55f, h * 1.05f, w, h * 0.38f)
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                        drawPath(path, palette.motif.copy(alpha = 0.85f))
                        drawCircle(palette.quiet, radius = h * 0.18f, center = Offset(w * 0.26f, h * 0.30f))
                    }
                }
            }
        }

        if (!badge.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(OnyxTokens.RadiusBadge))
                    .background(OnyxTokens.ScrimBadge)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Text(
                    text = badge,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

/**
 * 38–40dp circular button in #2E2E31 (or white / scrim). Hit area stays >=44dp.
 */
@Composable
fun OnyxSmallDisc(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = OnyxTokens.SmallDisc,
    containerColor: Color = OnyxTokens.Key,
    contentColor: Color = OnyxTokens.White,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(maxOf(size, 40.dp))
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (enabled) containerColor else containerColor.copy(alpha = 0.4f)),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides if (enabled) contentColor else contentColor.copy(alpha = 0.4f),
                content = content,
            )
        }
    }
}

/**
 * 46×46dp rounded-square tool key (`13.dp` continuous radius) with optional caption below.
 */
@Composable
fun OnyxSquareKey(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    caption: String? = null,
    containerColor: Color = if (active) OnyxTokens.White else OnyxTokens.Key,
    contentColor: Color = if (active) OnyxTokens.OnWhite else OnyxTokens.White,
    icon: @Composable () -> Unit,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(OnyxTokens.SquareKeySize)
                .clip(RoundedCornerShape(OnyxTokens.RadiusKey))
                .background(containerColor)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor, content = icon)
        }
        if (!caption.isNullOrBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = caption,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) OnyxTokens.Ink else OnyxTokens.Ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 46dp Capsule Button — white fill with black bold label by default.
 */
@Composable
fun OnyxCapsuleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val bg = if (primary) OnyxTokens.White else OnyxTokens.Key
    val fg = if (primary) OnyxTokens.OnWhite else OnyxTokens.White
    Row(
        modifier = modifier
            .height(OnyxTokens.CapsuleBtnHeight)
            .clip(CircleShape)
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides fg, content = leadingIcon)
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = text,
            color = fg,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

/**
 * Small white pill tag (e.g. `在听`, `下一章`) — at most one per list.
 */
@Composable
fun OnyxPillTag(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(OnyxTokens.White)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            color = OnyxTokens.OnWhite,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

/**
 * Compact **Dotted Slider** capsule (`#17171A`, 46dp tall) displaying a live value inside a 36dp white knob.
 */
@Composable
fun OnyxDottedSpeedCapsule(
    speed: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fraction = ((speed - 0.5f) / 2.5f).coerceIn(0f, 1f)
    val label = if (abs(speed - speed.toInt()) < 0.01f) "${speed.toInt()}.0" else String.format(java.util.Locale.ROOT, "%.1f", speed)
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(CircleShape)
            .background(OnyxTokens.Sheet)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 6.dp)
            .semantics { contentDescription = "播放语速 $label 倍，点击调整" },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .padding(horizontal = 12.dp),
        ) {
            val dotGap = 7.dp.toPx()
            val count = (size.width / dotGap).toInt().coerceAtLeast(1)
            val cy = size.height / 2f
            val knobX = size.width * fraction
            for (i in 0..count) {
                val x = i * dotGap
                val isMajor = i % 5 == 0
                val r = if (isMajor) 2.0.dp.toPx() else 1.2.dp.toPx()
                val c = if (x <= knobX) OnyxTokens.Ink2 else OnyxTokens.Lift
                drawCircle(color = c, radius = r, center = Offset(x, cy))
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            if (fraction > 0.01f) Spacer(Modifier.weight(fraction.coerceAtLeast(0.01f)))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(OnyxTokens.White),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = OnyxTokens.OnWhite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                )
            }
            if (fraction < 0.99f) Spacer(Modifier.weight((1f - fraction).coerceAtLeast(0.01f)))
        }
    }
}
