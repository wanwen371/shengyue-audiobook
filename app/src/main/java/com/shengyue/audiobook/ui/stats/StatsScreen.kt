package com.shengyue.audiobook.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shengyue.audiobook.ui.theme.OnyxSmallDisc
import com.shengyue.audiobook.ui.theme.OnyxTokens
import com.shengyue.audiobook.util.TimeFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val StatsMaxWidth = 840.dp

/**
 * Onyx Chapters **Summary** screen archetype:
 * Overview header -> Hero Figure -> 7-day bare bar chart -> Two Stat Tiles -> Step Rows.
 * Zero shadows, zero dividers, zero colored chrome. White marks current/active values.
 */
@Composable
fun StatsScreen(
    state: StatsUiState,
    onClearStats: () -> Unit,
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    val dateRangeText = remember {
        val today = LocalDate.now()
        val start = today.minusDays(6)
        val fmt = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
        "${start.format(fmt)} – ${today.format(fmt)}"
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (maxWidth < 768.dp) OnyxTokens.TextMargin else if (maxWidth > 1024.dp) 48.dp else 32.dp
        val maxBarHeight = if (maxWidth >= 430.dp) 136.dp else 112.dp

        Scaffold(
            containerColor = OnyxTokens.Page,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier.widthIn(max = StatsMaxWidth).fillMaxWidth().fillMaxHeight(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    // 1. Overview Header
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = side),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    "统计",
                                    color = OnyxTokens.Ink,
                                    fontSize = OnyxTokens.PageTitleSize,
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 36.sp,
                                    modifier = Modifier.semantics { heading() },
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    dateRangeText,
                                    color = OnyxTokens.Ink3,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            if (state.totalListenedMs > 0L) {
                                OnyxSmallDisc(
                                    onClick = { showClearConfirm = true },
                                    contentDescription = "清空统计记录",
                                    size = OnyxTokens.HeaderDisc,
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    // 2. Hero Figure (total listened time, bare on true black)
                    item {
                        val totalMinutes = (state.totalListenedMs / 60_000L).coerceAtLeast(0L)
                        val hours = totalMinutes / 60L
                        val mins = totalMinutes % 60L
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = side),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = buildAnnotatedString {
                                        if (hours > 0L) {
                                            withStyle(SpanStyle(color = OnyxTokens.Ink, fontSize = OnyxTokens.HeroFigureSize, fontWeight = FontWeight.ExtraBold)) {
                                                append("$hours")
                                            }
                                            withStyle(SpanStyle(color = OnyxTokens.Ink2, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)) {
                                                append(" 小时 ")
                                            }
                                        }
                                        withStyle(SpanStyle(color = OnyxTokens.Ink, fontSize = OnyxTokens.HeroFigureSize, fontWeight = FontWeight.ExtraBold)) {
                                            append("$mins")
                                        }
                                        withStyle(SpanStyle(color = OnyxTokens.Ink2, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)) {
                                            append(" 分钟")
                                        }
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "累计收听 · 本周 ${formatDurationCompact(state.weekListenedMs)}",
                                color = OnyxTokens.Ink3,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    // 3. Bare 7-Day Bar Chart (no card plate, no axes, no gridlines)
                    item {
                        OnyxWeeklyBarChart(
                            bars = state.weeklyBars,
                            maxBarHeight = maxBarHeight,
                            modifier = Modifier.padding(horizontal = side),
                        )
                    }

                    // 4. Two Stat Tiles (#17171A, 22dp radius, 116dp tall)
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = OnyxTokens.SurfaceInset),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OnyxStatTile(
                                modifier = Modifier.weight(1f),
                                label = "今日收听",
                                value = "${(state.todayListenedMs / 60_000L)}",
                                unit = "分钟",
                                dots = state.weeklyBars.map { it.minutes > 0 },
                            )
                            OnyxStatTile(
                                modifier = Modifier.weight(1f),
                                label = "连续陪伴",
                                value = "${state.streakDays}",
                                unit = "天",
                                dots = List(7) { idx -> idx >= (7 - state.streakDays.coerceIn(0, 7)) },
                            )
                        }
                    }

                    // 5. Section Head + Step Rows (recent sessions)
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = side)
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "最近收听",
                                color = OnyxTokens.Ink,
                                fontSize = OnyxTokens.SectionHeadSize,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                "${state.recentItems.size} 条记录",
                                color = OnyxTokens.Ink3,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    if (state.recentItems.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = OnyxTokens.SurfaceInset)
                                    .clip(RoundedCornerShape(OnyxTokens.RadiusRow))
                                    .background(OnyxTokens.Sheet)
                                    .padding(20.dp),
                            ) {
                                Text(
                                    "还没有收听记录。打开一本书开始听，时间会留在这里。",
                                    color = OnyxTokens.Ink3,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(state.recentItems, key = { _, item -> item.id }) { idx, item ->
                            OnyxSessionStepRow(
                                item = item,
                                highlighted = idx == 0,
                                modifier = Modifier.padding(horizontal = OnyxTokens.SurfaceInset),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = OnyxTokens.Sheet,
            titleContentColor = OnyxTokens.Ink,
            textContentColor = OnyxTokens.Ink2,
            title = { Text("清空统计？", fontWeight = FontWeight.ExtraBold) },
            text = { Text("这会删除全部收听时长记录，但不会影响书库和播放进度。") },
            confirmButton = {
                Button(
                    onClick = { onClearStats(); showClearConfirm = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OnyxTokens.White,
                        contentColor = OnyxTokens.OnWhite,
                    ),
                ) { Text("清空", fontWeight = FontWeight.ExtraBold) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消", color = OnyxTokens.Ink2, fontWeight = FontWeight.Bold)
                }
            },
        )
    }
}

@Composable
private fun OnyxWeeklyBarChart(
    bars: List<DailyListeningBar>,
    maxBarHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    val maxMinutes = (bars.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(1)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(maxBarHeight + 46.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEach { bar ->
            val hasValue = bar.minutes > 0
            val barHeight = if (!hasValue) {
                10.dp
            } else {
                (maxBarHeight * (bar.minutes.toFloat() / maxMinutes)).coerceIn(16.dp, maxBarHeight)
            }
            val barColor = when {
                bar.isToday && hasValue -> OnyxTokens.White
                hasValue -> OnyxTokens.Key
                else -> OnyxTokens.Sheet
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (hasValue) {
                    Text(
                        "${bar.minutes}",
                        color = if (bar.isToday) OnyxTokens.Ink else OnyxTokens.Ink3,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    )
                    Spacer(Modifier.height(7.dp))
                }
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(barHeight)
                        .clip(RoundedCornerShape(if (hasValue) 11.dp else 5.dp))
                        .background(barColor),
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    bar.label,
                    color = if (bar.isToday) OnyxTokens.Ink else OnyxTokens.Ink3,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun OnyxStatTile(
    label: String,
    value: String,
    unit: String,
    dots: List<Boolean>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .height(116.dp)
            .clip(RoundedCornerShape(OnyxTokens.RadiusTile))
            .background(OnyxTokens.Sheet)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            color = OnyxTokens.Ink3,
            fontSize = OnyxTokens.CapsLabelSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = OnyxTokens.CapsTracking,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value,
                color = OnyxTokens.Ink,
                fontSize = OnyxTokens.TileFigureSize,
                fontWeight = FontWeight.ExtraBold,
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                unit,
                color = OnyxTokens.Ink2,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            dots.takeLast(7).forEach { active ->
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (active) OnyxTokens.White else OnyxTokens.Lift),
                )
            }
        }
    }
}

@Composable
private fun OnyxSessionStepRow(
    item: RecentSessionItem,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    val timeText = remember(item.startedAt) {
        val formatter = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.CHINA)
        Instant.ofEpochMilli(item.startedAt).atZone(ZoneId.systemDefault()).format(formatter)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnyxTokens.RadiusStepRow))
            .background(if (highlighted) OnyxTokens.Sheet else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(OnyxTokens.StatusDisc)
                .clip(CircleShape)
                .background(if (highlighted) OnyxTokens.White else OnyxTokens.Key),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = if (highlighted) OnyxTokens.OnWhite else OnyxTokens.White,
                modifier = Modifier.size(14.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.bookTitle,
                color = if (highlighted) OnyxTokens.Ink else OnyxTokens.Ink2,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "$timeText · ${String.format(Locale.ROOT, "%.2fx", item.speed)}",
                color = OnyxTokens.Ink3,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            TimeFormat.format(item.listenedMs),
            color = if (highlighted) OnyxTokens.Ink else OnyxTokens.Ink3,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        )
    }
}

private fun formatDurationCompact(ms: Long): String {
    if (ms <= 0L) return "0 分钟"
    val totalMinutes = ms / 60_000L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L -> "${hours} 小时 ${mins} 分"
        totalMinutes > 0L -> "${totalMinutes} 分钟"
        else -> "${ms / 1000L} 秒"
    }
}
