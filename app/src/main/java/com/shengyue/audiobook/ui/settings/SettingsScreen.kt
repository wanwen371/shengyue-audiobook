package com.shengyue.audiobook.ui.settings

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shengyue.audiobook.BuildConfig
import com.shengyue.audiobook.ui.theme.OnyxCapsuleButton
import com.shengyue.audiobook.ui.theme.OnyxSmallDisc
import com.shengyue.audiobook.ui.theme.OnyxTokens
import com.shengyue.audiobook.util.TimeFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Onyx Chapters Settings screen:
 * True black #000000 canvas, #17171A sheet groups, #2E2E31 discs/keys, pure white active state.
 * Zero borders, zero shadows, zero colored chrome. Preserves every original setting.
 */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
    val defaultSpeed by viewModel.defaultSpeed.collectAsStateWithLifecycle()
    val skipSilence by viewModel.skipSilence.collectAsStateWithLifecycle()
    val autoRewind by viewModel.autoRewind.collectAsStateWithLifecycle()
    val volumeBoost by viewModel.volumeBoost.collectAsStateWithLifecycle()
    val sleepMinutes by viewModel.sleepMinutes.collectAsStateWithLifecycle()
    val fadeOut by viewModel.fadeOut.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val roots by viewModel.roots.collectAsStateWithLifecycle()
    val totalListenedMs by viewModel.totalListenedMs.collectAsStateWithLifecycle()
    val bookCount by viewModel.bookCount.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()

    var showSleepPicker by remember { mutableStateOf(false) }
    var showCoverManager by remember { mutableStateOf(false) }
    var pickingBookId by remember { mutableStateOf<Long?>(null) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val targetId = pickingBookId
        pickingBookId = null
        if (uri != null && targetId != null) {
            viewModel.setBookCover(targetId, uri)
        }
    }
    var showClearStats by remember { mutableStateOf(false) }
    var pendingRemoveRoot by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::addRoot)
    }

    val snackbar = remember { SnackbarHostState() }
    val message by viewModel.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val dynamicColorAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (maxWidth < 768.dp) OnyxTokens.SurfaceInset else if (maxWidth > 1024.dp) 48.dp else 32.dp
        Scaffold(
            containerColor = OnyxTokens.Page,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight(),
                    contentPadding = PaddingValues(start = side, end = side, top = 8.dp, bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // Centred Header
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        ) {
                            OnyxSmallDisc(onClick = onBack, contentDescription = "返回") {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(18.dp))
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "设置",
                                    color = OnyxTokens.Ink,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.semantics { heading() },
                                )
                                Text(
                                    "播放、书库与外观",
                                    color = OnyxTokens.Ink3,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Spacer(Modifier.size(40.dp))
                        }
                    }

                    // 书库
                    item {
                        SettingsSection("书库") {
                            Text(
                                "已索引 $bookCount 本书",
                                color = OnyxTokens.Ink3,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            if (roots.isEmpty()) {
                                Text(
                                    "尚未添加根文件夹。添加后会扫描其中的音频文件。",
                                    color = OnyxTokens.Ink3,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(bottom = 10.dp),
                                )
                            }
                            roots.forEach { uri ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        prettyFolder(uri),
                                        modifier = Modifier.weight(1f),
                                        color = OnyxTokens.Ink,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    OnyxSmallDisc(
                                        onClick = { pendingRemoveRoot = uri },
                                        contentDescription = "移除 ${prettyFolder(uri)}",
                                        size = 34.dp,
                                    ) {
                                        Icon(Icons.Rounded.Delete, null, Modifier.size(16.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            OnyxCapsuleButton(
                                text = "添加根文件夹",
                                onClick = { picker.launch(null) },
                                primary = false,
                                leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)) },
                            )
                            if (books.isNotEmpty()) {
                                val customCount = books.count { it.coverUri?.contains("/covers/book_") == true }
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(OnyxTokens.RadiusKey))
                                        .background(OnyxTokens.Key)
                                        .clickable { showCoverManager = true }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp), tint = OnyxTokens.White)
                                    Spacer(Modifier.width(10.dp))
                                    Text("管理书籍封面", color = OnyxTokens.Ink, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    Text(
                                        if (customCount > 0) "已自定义 $customCount 本" else "更换/恢复",
                                        color = OnyxTokens.Ink2,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    // 播放
                    item {
                        SettingsSection("播放") {
                            SettingSlider(
                                title = "默认播放速度",
                                stored = defaultSpeed,
                                valueRange = 0.5f..3f,
                                steps = 49,
                                formatValue = { String.format(Locale.US, "%.2fx", it) },
                                onCommit = { viewModel.setDefaultSpeed((it * 20).roundToInt() / 20f) },
                            )
                            SwitchRow("跳过静音", "自动跳过朗读中的长停顿", skipSilence, viewModel::setSkipSilence)
                            SettingLabel("暂停后自动回退", when (autoRewind) { "off" -> "关闭"; "small" -> "小"; else -> "标准" })
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                            ) {
                                listOf("off" to "关闭", "small" to "小", "medium" to "标准").forEach { (value, label) ->
                                    OnyxChoicePill(
                                        label = label,
                                        selected = autoRewind == value,
                                        onClick = { viewModel.setAutoRewind(value) },
                                    )
                                }
                            }
                            SwitchRow("保持屏幕常亮", "播放过程中不让屏幕自动熄灭", keepScreenOn, viewModel::setKeepScreenOn)
                        }
                    }

                    // 音效
                    item {
                        SettingsSection("音效") {
                            SettingSlider(
                                title = "音量增强",
                                stored = volumeBoost.toFloat(),
                                valueRange = 0f..15f,
                                steps = 14,
                                formatValue = { "+${it.roundToInt()} dB" },
                                onCommit = { viewModel.setVolumeBoost(it.roundToInt()) },
                            )
                            Text(
                                "均衡器可在播放页打开「均衡器」调整 5 段频率。",
                                color = OnyxTokens.Ink3,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }

                    // 睡眠定时
                    item {
                        SettingsSection("睡眠定时") {
                            SettingLabel("默认时长", if (sleepMinutes < 0) "本章结束" else "$sleepMinutes 分钟")
                            Spacer(Modifier.height(8.dp))
                            OnyxCapsuleButton(
                                text = "修改默认值",
                                onClick = { showSleepPicker = true },
                                primary = false,
                            )
                            Spacer(Modifier.height(6.dp))
                            SwitchRow("淡出", "最后 30 秒逐渐降低音量", fadeOut, viewModel::setFadeOut)
                        }
                    }

                    // 外观
                    item {
                        SettingsSection("外观") {
                            SettingLabel("主题", when (theme) { "light" -> "浅色"; "dark" -> "深色"; else -> "纯黑（默认）" })
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                            ) {
                                listOf("system" to "纯黑", "dark" to "深色", "light" to "浅色").forEach { (value, label) ->
                                    OnyxChoicePill(
                                        label = label,
                                        selected = theme == value,
                                        onClick = { viewModel.setTheme(value) },
                                    )
                                }
                            }
                            SwitchRow(
                                title = "动态取色",
                                subtitle = if (dynamicColorAvailable) {
                                    "Android 12+ 使用系统壁纸配色"
                                } else {
                                    "需要 Android 12 及以上系统，当前设备不支持"
                                },
                                checked = dynamicColor && dynamicColorAvailable,
                                enabled = dynamicColorAvailable,
                                onChange = viewModel::setDynamicColor,
                            )
                        }
                    }

                    // 统计
                    item {
                        SettingsSection("统计") {
                            SettingLabel("累计收听", TimeFormat.format(totalListenedMs))
                            Spacer(Modifier.height(10.dp))
                            OnyxCapsuleButton(
                                text = "清空统计",
                                onClick = { showClearStats = true },
                                primary = false,
                            )
                        }
                    }

                    // 关于
                    item {
                        SettingsSection("关于") {
                            Text(
                                "声阅有声书 ${BuildConfig.VERSION_NAME}",
                                color = OnyxTokens.Ink,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                "阿尔法测试版 · Alpha · Onyx Chapters",
                                color = OnyxTokens.Ink2,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            Text(
                                "当前处于阿尔法测试阶段，功能与数据格式可能发生变更，请勿用于生产环境或唯一数据副本。",
                                color = OnyxTokens.Ink3,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                            Text(
                                "Kotlin + Jetpack Compose + Media3。音频与阅读数据仅保存在本机，不上传服务器。",
                                color = OnyxTokens.Ink3,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSleepPicker) {
        AlertDialog(
            onDismissRequest = { showSleepPicker = false },
            containerColor = OnyxTokens.Sheet,
            titleContentColor = OnyxTokens.Ink,
            title = { Text("默认睡眠时长", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    listOf(-1, 5, 10, 15, 20, 30, 45, 60, 90).forEach { minutes ->
                        TextButton(onClick = { viewModel.setSleepMinutes(minutes); showSleepPicker = false }) {
                            Text(
                                if (minutes < 0) "本章/本文件结束" else "$minutes 分钟",
                                color = if (minutes == sleepMinutes) OnyxTokens.Ink else OnyxTokens.Ink2,
                                fontWeight = if (minutes == sleepMinutes) FontWeight.ExtraBold else FontWeight.Medium,
                            )
                            if (minutes == sleepMinutes) {
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Rounded.Check, contentDescription = "当前默认值", tint = OnyxTokens.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepPicker = false }) {
                    Text("取消", color = OnyxTokens.Ink2, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    if (showClearStats) {
        AlertDialog(
            onDismissRequest = { showClearStats = false },
            containerColor = OnyxTokens.Sheet,
            titleContentColor = OnyxTokens.Ink,
            textContentColor = OnyxTokens.Ink2,
            title = { Text("清空统计？", fontWeight = FontWeight.ExtraBold) },
            text = { Text("这会删除全部收听时长记录，但不会影响书库和播放进度。") },
            confirmButton = {
                Button(
                    onClick = { viewModel.clearStats(); showClearStats = false },
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxTokens.White, contentColor = OnyxTokens.OnWhite),
                ) { Text("清空", fontWeight = FontWeight.ExtraBold) }
            },
            dismissButton = {
                TextButton(onClick = { showClearStats = false }) {
                    Text("取消", color = OnyxTokens.Ink2, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    pendingRemoveRoot?.let { root ->
        AlertDialog(
            onDismissRequest = { pendingRemoveRoot = null },
            containerColor = OnyxTokens.Sheet,
            titleContentColor = OnyxTokens.Ink,
            textContentColor = OnyxTokens.Ink2,
            title = { Text("移除根文件夹？", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text("「${prettyFolder(root)}」会从书库移除，其下的书籍、播放进度与书签一并删除，此操作不可撤销。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeRoot(root)
                        pendingRemoveRoot = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = OnyxTokens.White, contentColor = OnyxTokens.OnWhite),
                ) { Text("移除", fontWeight = FontWeight.ExtraBold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveRoot = null }) {
                    Text("取消", color = OnyxTokens.Ink2, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    if (showCoverManager) {
        AlertDialog(
            onDismissRequest = { showCoverManager = false },
            containerColor = OnyxTokens.Sheet,
            titleContentColor = OnyxTokens.Ink,
            title = { Text("管理书籍封面", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    books.forEach { book ->
                        val isCustom = book.coverUri?.contains("/covers/book_") == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(OnyxTokens.RadiusKey))
                                .background(OnyxTokens.Key)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    book.title,
                                    color = OnyxTokens.Ink,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    if (isCustom) "已手动设置封面" else "几何海报封面",
                                    color = OnyxTokens.Ink3,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            if (isCustom) {
                                TextButton(onClick = { viewModel.clearBookCover(book.id) }) {
                                    Text("恢复", color = OnyxTokens.Ink2, fontWeight = FontWeight.Bold)
                                }
                            }
                            TextButton(onClick = {
                                pickingBookId = book.id
                                coverPicker.launch(arrayOf("image/*"))
                            }) {
                                Text(if (isCustom) "更换" else "选图", color = OnyxTokens.Ink, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCoverManager = false }) {
                    Text("完成", color = OnyxTokens.Ink, fontWeight = FontWeight.ExtraBold)
                }
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            title,
            color = OnyxTokens.Ink3,
            fontSize = OnyxTokens.CapsLabelSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = OnyxTokens.CapsTracking,
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .semantics { heading() },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OnyxTokens.RadiusTile))
                .background(OnyxTokens.Sheet)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            content = content,
        )
    }
}

@Composable
private fun OnyxChoicePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(if (selected) OnyxTokens.White else OnyxTokens.Key)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) OnyxTokens.OnWhite else OnyxTokens.Ink,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SettingLabel(title: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = OnyxTokens.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(
            value,
            color = OnyxTokens.Ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun SettingSlider(
    title: String,
    stored: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    formatValue: (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    var draft by remember(stored) { mutableStateOf(stored) }
    SettingLabel(title, formatValue(draft))
    Slider(
        value = draft,
        onValueChange = { draft = it },
        onValueChangeFinished = { onCommit(draft) },
        valueRange = valueRange,
        steps = steps,
        colors = SliderDefaults.colors(
            thumbColor = OnyxTokens.White,
            activeTrackColor = OnyxTokens.White,
            inactiveTrackColor = OnyxTokens.Lift,
        ),
        modifier = Modifier.semantics { contentDescription = title },
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) OnyxTokens.Ink else OnyxTokens.Ink3, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = OnyxTokens.Ink3, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnyxTokens.OnWhite,
                checkedTrackColor = OnyxTokens.White,
                uncheckedThumbColor = OnyxTokens.Ink2,
                uncheckedTrackColor = OnyxTokens.Key,
                uncheckedBorderColor = OnyxTokens.Lift,
            ),
        )
    }
}

private fun prettyFolder(uri: String): String {
    val decoded = Uri.decode(uri)
    val part = decoded.substringAfterLast("tree/").substringAfterLast(":")
    return part.ifBlank { decoded.take(48) }
}
