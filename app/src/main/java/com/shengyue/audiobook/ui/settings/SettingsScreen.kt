package com.shengyue.audiobook.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

@OptIn(ExperimentalLayoutApi::class)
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

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (maxWidth < 768.dp) 20.dp else if (maxWidth > 1024.dp) 48.dp else 32.dp
        Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = side, end = side, top = 12.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "返回") }
                        Column(Modifier.weight(1f)) {
                            Text("设置", style = MaterialTheme.typography.headlineMedium)
                            Text("播放、书库与外观", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                item {
                    SettingsSection("书库") {
                        Text(
                            "已索引 $bookCount 本书",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        roots.forEach { uri ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
                        TextButton(onClick = { picker.launch(null) }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("添加根文件夹")
                        }
                    }
                }

                item {
                    SettingsSection("播放") {
                        SettingLabel("默认播放速度", "%.2fx".format(defaultSpeed))
                        Slider(
                            value = defaultSpeed,
                            onValueChange = { viewModel.setDefaultSpeed((it * 20).toInt() / 20f) },
                            valueRange = 0.5f..3f,
                            steps = 49,
                        )
                        SwitchRow("跳过静音", "自动跳过朗读中的长停顿", skipSilence, viewModel::setSkipSilence)
                        SettingLabel("暂停后自动回退", when (autoRewind) { "off" -> "关闭"; "small" -> "小"; else -> "标准" })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                            listOf("off" to "关闭", "small" to "小", "medium" to "标准").forEach { (value, label) ->
                                FilterChip(selected = autoRewind == value, onClick = { viewModel.setAutoRewind(value) }, label = { Text(label) })
                            }
                        }
                    }
                }

                item {
                    SettingsSection("音效") {
                        SettingLabel("音量增强", "+$volumeBoost dB")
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
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }

                item {
                    SettingsSection("睡眠定时") {
                        SettingLabel("默认时长", if (sleepMinutes < 0) "本章结束" else "$sleepMinutes 分钟")
                        TextButton(onClick = { showSleepPicker = true }) { Text("修改默认值") }
                        SwitchRow("淡出", "最后 30 秒逐渐降低音量", fadeOut, viewModel::setFadeOut)
                        SwitchRow("摇动重置", "检测到晃动时重新计时（实验功能）", shakeToReset, viewModel::setShakeToReset)
                    }
                }

                item {
                    SettingsSection("外观") {
                        SettingLabel("主题", when (theme) { "light" -> "浅色"; "dark" -> "深色"; else -> "跟随系统" })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                            listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (value, label) ->
                                FilterChip(selected = theme == value, onClick = { viewModel.setTheme(value) }, label = { Text(label) })
                            }
                        }
                        SwitchRow("动态取色", "Android 12+ 使用系统壁纸配色", dynamicColor, viewModel::setDynamicColor)
                    }
                }

                item {
                    SettingsSection("统计") {
                        SettingLabel("累计收听", TimeFormat.format(totalListenedMs))
                        TextButton(onClick = { showClearStats = true }) { Text("清空统计") }
                    }
                }

                item {
                    SettingsSection("关于") {
                        Text("声阅有声书 1.0.0", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "现代重制版：Kotlin + Jetpack Compose + Media3。音频与阅读数据仅保存在本机，不上传服务器。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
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
            confirmButton = { Button(onClick = { viewModel.clearStats(); showClearStats = false }) { Text("清空") } },
            dismissButton = { TextButton(onClick = { showClearStats = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Column(content = content)
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    }
}

@Composable
private fun SettingLabel(title: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun prettyFolder(uri: String): String {
    val decoded = Uri.decode(uri)
    val part = decoded.substringAfterLast("tree/").substringAfterLast(":")
    return part.ifBlank { decoded.take(48) }
}

