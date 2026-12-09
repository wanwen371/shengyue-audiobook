package com.shengyue.audiobook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shengyue.audiobook.data.repository.ImportPhase
import java.util.Locale

@Composable
fun ImportDialog(
    state: ImportUiState,
    roots: Set<String>,
    onPickFolder: () -> Unit,
    onRemoveRoot: (String) -> Unit,
    onCancel: () -> Unit,
    onClose: () -> Unit,
    onRescan: () -> Unit,
) {
    BoxWithConstraints {
        val width = minOf(maxWidth - 32.dp, 680.dp)
        Dialog(
            onDismissRequest = { if (!state.isImporting) onClose() },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier.width(width),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 24.dp,
            ) {
                Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("导入有声书", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "选择根文件夹；扫描在后台进行，可随时取消。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = onClose, enabled = !state.isImporting) {
                            Icon(Icons.Rounded.Close, "关闭")
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    Text("已添加的根文件夹", style = MaterialTheme.typography.titleMedium)
                    if (roots.isEmpty()) {
                        Text(
                            "还没有根文件夹。每本书应放在独立子文件夹中。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        roots.forEach { uri ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    prettyFolder(uri),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(onClick = { onRemoveRoot(uri) }, enabled = !state.isImporting) {
                                    Icon(Icons.Rounded.Delete, "移除", Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onPickFolder, enabled = !state.isImporting, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("添加文件夹")
                    }

                    if (state.isImporting) {
                        Spacer(Modifier.height(20.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(16.dp))
                        Text(phaseLabel(state.phase), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        val progress = if (state.totalFiles == 0) 0f else (state.processedFiles.toFloat() / state.totalFiles).coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (state.currentName.isBlank()) "正在准备…" else "当前：${state.currentName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${state.processedFiles}/${state.totalFiles} 个文件 · 已发现 ${state.booksFound} 本书 · ${formatBytes(state.bytesFound)} · ${state.elapsedMs / 1000.0}s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(10.dp)) {
                            Icon(Icons.Rounded.Cancel, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("取消导入")
                        }
                    } else if (state.resultText != null) {
                        Spacer(Modifier.height(20.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(state.resultText, style = MaterialTheme.typography.bodyLarge)
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onClose, shape = RoundedCornerShape(10.dp)) { Text("完成") }
                            TextButton(onClick = onRescan) { Text("重新扫描") }
                        }
                    } else {
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = onRescan, enabled = roots.isNotEmpty(), shape = RoundedCornerShape(10.dp)) { Text("开始扫描") }
                        if (roots.isEmpty()) {
                            Text(
                                "请先添加一个根文件夹。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }

                    state.error?.let { error ->
                        Spacer(Modifier.height(14.dp))
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

private fun prettyFolder(uri: String): String {
    val decoded = android.net.Uri.decode(uri)
    val part = decoded.substringAfterLast("tree/").substringAfterLast(":")
    return part.ifBlank { decoded.take(60) }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
