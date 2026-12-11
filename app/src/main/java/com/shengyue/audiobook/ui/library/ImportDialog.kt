package com.shengyue.audiobook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * 导入弹窗。
 *
 * 结构固定为 **Header + 可滚动正文 + Footer**（视觉规范 §6）：
 * 原来整个 Column 一起 verticalScroll，导入进行中「取消导入」按钮会跟着正文滚出可视区，
 * 用户就没法取消了。现在取消/完成按钮钉在底部，永远看得见、点得到。
 */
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
        // 规范 §6：min(maxWidth - 32dp, 680dp)。
        // 只做上限裁剪，不再补下限——补下限会在极窄屏上算出比屏幕还宽的弹窗，直接横向溢出。
        val width = (maxWidth - 32.dp).coerceAtMost(680.dp)
        // 正文最大高度按可用高度取一半：小屏 + 200% 字体缩放时，Header/Footer 也不会被顶出屏幕。
        val bodyMaxHeight = (maxHeight * 0.45f).coerceIn(96.dp, 420.dp)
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
                Column(Modifier.padding(24.dp)) {
                    ImportHeader(state, onClose)

                    Spacer(Modifier.height(20.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(16.dp))

                    // 正文区：固定上限 + 内部滚动。不能用 weight——外层 Column 高度是不定的，
                    // 无界约束下带 weight 的子项会被压成 0 高，弹窗内容直接消失。
                    Column(
                        Modifier
                            .heightIn(max = bodyMaxHeight)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        RootSection(state, roots, onPickFolder, onRemoveRoot)
                        ImportBody(state, roots)
                    }

                    Spacer(Modifier.height(20.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(16.dp))
                    ImportFooter(state, roots, onCancel, onClose, onRescan)
                }
            }
        }
    }
}

@Composable
private fun ImportHeader(state: ImportUiState, onClose: () -> Unit) {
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
}

@Composable
private fun RootSection(
    state: ImportUiState,
    roots: Set<String>,
    onPickFolder: () -> Unit,
    onRemoveRoot: (String) -> Unit,
) {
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
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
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
                IconButton(
                    onClick = { onRemoveRoot(uri) },
                    enabled = !state.isImporting,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.Delete, "移除根文件夹", Modifier.size(20.dp))
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = onPickFolder,
        enabled = !state.isImporting,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.minimumInteractiveComponentSize(),
    ) {
        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("添加文件夹")
    }
}

/** 正文里随状态变化的部分：进度 / 结果 / 空态提示。按钮一律放到 Footer。 */
@Composable
private fun ImportBody(state: ImportUiState, roots: Set<String>) {
    when {
        state.isImporting -> ImportProgress(state)

        state.resultText != null -> {
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    // 取消不是「成功」：绿勾会让用户以为导入跑完了（原来 cancel 后复用 CheckCircle）。
                    if (state.cancelled) Icons.Rounded.Cancel else Icons.Rounded.CheckCircle,
                    null,
                    tint = if (state.cancelled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    state.resultText,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }

        else -> {
            if (roots.isEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "请先添加一个根文件夹，然后才能开始扫描。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.height(16.dp))
                Text(
                    "点击下方「开始扫描」读取文件夹里的音频。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    state.error?.let { error ->
        Spacer(Modifier.height(12.dp))
        Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun ImportProgress(state: ImportUiState) {
    Spacer(Modifier.height(16.dp))
    Text(
        phaseLabel(state.phase),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    Spacer(Modifier.height(12.dp))
    // 确定进度：processed/total 已知就用 determinate（规范要求「进度条是否确定进度」）；
    // totalFiles 还是 0（DISCOVERING 阶段）时退回 indeterminate，别显示一条假的 0% 死条。
    val determined = state.totalFiles > 0
    if (determined) {
        LinearProgressIndicator(
            progress = { (state.processedFiles.toFloat() / state.totalFiles).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    } else {
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(4.dp),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    }
    Spacer(Modifier.height(12.dp))
    Text(
        if (state.currentName.isBlank()) "正在准备…" else "当前：${state.currentName}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        scanDetailText(state),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Footer：随状态给唯一的主动作，且导入中永远是「取消导入」。 */
@Composable
private fun ImportFooter(
    state: ImportUiState,
    roots: Set<String>,
    onCancel: () -> Unit,
    onClose: () -> Unit,
    onRescan: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            state.isImporting -> {
                OutlinedButton(
                    onClick = onCancel,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.Cancel, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("取消导入")
                }
            }

            state.resultText != null -> {
                Button(
                    onClick = onClose,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) { Text("完成") }
                TextButton(
                    onClick = onRescan,
                    enabled = roots.isNotEmpty(),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("重新扫描")
                }
            }

            else -> {
                Button(
                    onClick = onRescan,
                    enabled = roots.isNotEmpty(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) { Text("开始扫描") }
                TextButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Text("关闭")
                }
            }
        }
    }
}

/**
 * SAF tree URI → 用户看得懂的路径。
 *
 * `content://com.android.externalstorage.documents/tree/primary%3AAudiobooks/document/primary%3AAudiobooks`
 * 先解码，再取 `tree/` 之后的部分（不是 `document/`——根目录的 documentId 和 treeId 通常相同，
 * 但有些提供方两者不同，取 tree 段更稳）。
 */
private fun prettyFolder(uri: String): String {
    val decoded = runCatching { android.net.Uri.decode(uri) }.getOrDefault(uri)
    val part = decoded.substringAfterLast("tree/").substringAfterLast(':')
    return part.ifBlank { decoded.take(60) }
}
