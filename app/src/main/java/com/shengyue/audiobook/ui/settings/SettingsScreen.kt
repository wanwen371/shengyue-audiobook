package com.shengyue.audiobook.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shengyue.audiobook.util.TimeFormat

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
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
    val shakeToReset by viewModel.shakeToReset.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val roots by viewModel.roots.collectAsStateWithLifecycle()
    val totalListenedMs by viewModel.totalListenedMs.collectAsStateWithLifecycle()
    val bookCount by viewModel.bookCount.collectAsStateWithLifecycle()

    var showSleepPicker by remember { mutableStateOf(false) }
    var showClearStats by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::addRoot)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("设置", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "返回") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SectionCard("书库") {
                    Text("已索引 $bookCount 本书", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    roots.forEach { uri ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                prettyFolder(uri),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(onClick = { viewModel.removeRoot(uri) }) { Icon(Icons.Rounded.Delete, "移除") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = { picker.launch(null) }, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text("添加根文件夹")
                    }
                }
            }
            item {
                SectionCard("播放") {
                    Text("默认速度：${"%.2f".format(defaultSpeed)}x", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = defaultSpeed,
                        onValueChange = { viewModel.setDefaultSpeed((it * 20).toInt() / 20f) },
                        valueRange = 0.5f..3f,
                        steps = 49,
                    )
                    SwitchRow("跳过静音", "自动跳过朗读中的长停顿", skipSilence, viewModel::setSkipSilence)
                    SwitchRow("充电时保持屏幕常亮", "开车时方便查看，但可能损伤 AMOLED 屏幕", keepScreenOn, viewModel::setKeepScreenOn)
                    Spacer(Modifier.height(8.dp))
                    Text("暂停后自动回退", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("off" to "关闭", "small" to "小", "medium" to "标准").forEach { (value, label) ->
                            FilterChip(value == autoRewind, label) { viewModel.setAutoRewind(value) }
                        }
                    }
                }
            }
            item {
                SectionCard("音效") {
                    Text("音量增强：+$volumeBoost dB", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = volumeBoost.toFloat(),
                        onValueChange = { viewModel.setVolumeBoost(it.toInt()) },
                        valueRange = 0f..15f,
                        steps = 14,
                    )
                    Text(
                        "均衡器可在播放页点击「均衡器」调整 5 段频率。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                SectionCard("睡眠定时") {
                    Text("默认时长：${if (sleepMinutes < 0) "本章结束" else "$sleepMinutes 分钟"}", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { showSleepPicker = true }) { Text("修改默认值") }
                    SwitchRow("淡出", "最后 30 秒逐渐降低音量", fadeOut, viewModel::setFadeOut)
                    SwitchRow("摇动重置", "检测到晃动时重新计时（实验功能）", shakeToReset, viewModel::setShakeToReset)
                }
            }
            item {
                SectionCard("外观") {
                    Text("主题", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (value, label) ->
                            FilterChip(value == theme, label) { viewModel.setTheme(value) }
                        }
                    }
                    SwitchRow("动态取色", "Android 12+ 使用系统壁纸配色", dynamicColor, viewModel::setDynamicColor)
                }
            }
            item {
                SectionCard("统计") {
                    Text("累计收听：${TimeFormat.format(totalListenedMs)}", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { showClearStats = true }) { Text("清空统计") }
                }
            }
            item {
                SectionCard("关于") {
                    Text("声阅有声书 1.0.0", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "现代重制版：Kotlin + Jetpack Compose + Media3。所有音频与阅读数据保存在本机，不上传服务器。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showSleepPicker) {
        AlertDialog(
            onDismissRequest = { showSleepPicker = false },
            title = { Text("默认睡眠时长") },
            text = {
                Column {
                    listOf(-1, 5, 10, 15, 20, 30, 45, 60, 90).forEach { minutes ->
                        TextButton(onClick = { viewModel.setSleepMinutes(minutes); showSleepPicker = false }) {
                            Text(if (minutes < 0) "本章/本文件结束" else "$minutes 分钟")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSleepPicker = false }) { Text("取消") } },
        )
    }
    if (showClearStats) {
        AlertDialog(
            onDismissRequest = { showClearStats = false },
            title = { Text("清空统计？") },
            text = { Text("这会删除全部收听时长记录，但不会影响书库和播放进度。") },
            confirmButton = {
                Button(onClick = { viewModel.clearStats(); showClearStats = false }) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { showClearStats = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun FilterChip(selected: Boolean, label: String, onClick: () -> Unit) {
    androidx.compose.material3.FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

private fun prettyFolder(uri: String): String {
    val decoded = Uri.decode(uri)
    val part = decoded.substringAfterLast("tree/").substringAfterLast(":")
    return part.ifBlank { decoded.take(48) }
}
