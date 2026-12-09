package com.shengyue.audiobook.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shengyue.audiobook.data.db.BookmarkEntity
import com.shengyue.audiobook.data.db.ChapterEntity
import com.shengyue.audiobook.data.db.CharacterEntity
import com.shengyue.audiobook.playback.PlayerController
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.ui.library.Cover
import com.shengyue.audiobook.util.SrtParser
import com.shengyue.audiobook.util.TimeFormat

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    state: PlayerScreenState,
    playerState: PlayerUiState,
    player: PlayerController,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var showSpeed by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showCharacters by remember { mutableStateOf(false) }
    var showEqualizer by remember { mutableStateOf(false) }
    var showAddBookmark by remember { mutableStateOf(false) }
    var showSubtitles by remember { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }

    val book = state.book
    val duration = if (playerState.durationMs > 0) playerState.durationMs else book?.totalDurationMs ?: 0
    val currentChapter = state.chapters.firstOrNull {
        it.fileIndex == playerState.fileIndex && it.startMs <= playerState.positionMs
    } ?: state.chapters.firstOrNull { it.fileIndex == playerState.fileIndex }
    val currentCue = if (showSubtitles) SrtParser.cueAt(state.subtitles, playerState.positionMs) else null

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.background,
                    )
                )
            )
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "返回") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { showAddBookmark = true }) { Icon(Icons.Rounded.BookmarkAdd, "添加书签") }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, "更多") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("标记为已听完") },
                            leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) },
                            onClick = { menuOpen = false; viewModel.markFinished() },
                        )
                        DropdownMenuItem(text = { Text("播放设置") }, onClick = { menuOpen = false; onOpenSettings() })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Cover(
                    book?.coverUri,
                    book?.title ?: "",
                    Modifier.size(250.dp).clip(RoundedCornerShape(24.dp)),
                )
            }
            Spacer(Modifier.height(26.dp))
            Text(
                book?.title ?: "",
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            if (!book?.author.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    book.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                currentChapter?.title ?: playerState.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Slider(
                value = if (duration > 0) (playerState.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onValueChange = { fraction -> player.seekTo((fraction * duration).toLong()) },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(TimeFormat.format(playerState.positionMs), style = MaterialTheme.typography.labelSmall)
                Text(TimeFormat.format(duration), style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { player.rewind(15_000) }) { Icon(Icons.Rounded.FastRewind, "后退15秒", Modifier.size(34.dp)) }
                IconButton(onClick = { player.previous() }) { Icon(Icons.Rounded.SkipPrevious, "上一文件", Modifier.size(32.dp)) }
                FilledIconButton(
                    onClick = { player.playPause() },
                    modifier = Modifier.size(74.dp),
                    shape = CircleShape,
                ) {
                    Icon(
                        if (playerState.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        "播放/暂停",
                        modifier = Modifier.size(42.dp),
                    )
                }
                IconButton(onClick = { player.next() }) { Icon(Icons.Rounded.SkipNext, "下一文件", Modifier.size(32.dp)) }
                IconButton(onClick = { player.forward(30_000) }) { Icon(Icons.Rounded.FastForward, "前进30秒", Modifier.size(34.dp)) }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = 4,
            ) {
                ControlChip(
                    icon = { Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp)) },
                    label = String.format("%.2fx", playerState.speed),
                    onClick = { showSpeed = true },
                )
                ControlChip(
                    icon = { Icon(Icons.Rounded.Bedtime, null, Modifier.size(18.dp)) },
                    label = if (playerState.sleepEndAt != 0L) "定时中" else "定时",
                    onClick = { showSleep = true },
                )
                ControlChip(
                    icon = { Icon(Icons.Rounded.Bookmark, null, Modifier.size(18.dp)) },
                    label = "书签 ${state.bookmarks.size}",
                    onClick = { showBookmarks = true },
                )
                ControlChip(
                    icon = { Icon(Icons.Rounded.FormatListBulleted, null, Modifier.size(18.dp)) },
                    label = "章节",
                    onClick = { showChapters = true },
                )
                ControlChip(
                    icon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(18.dp)) },
                    label = "均衡器",
                    onClick = { showEqualizer = true },
                )
                ControlChip(
                    icon = { Icon(Icons.Rounded.Groups, null, Modifier.size(18.dp)) },
                    label = "人物",
                    onClick = { showCharacters = true },
                )
                ControlChip(
                    icon = { Icon(Icons.Rounded.Subtitles, null, Modifier.size(18.dp)) },
                    label = if (showSubtitles) "字幕开" else "字幕关",
                    onClick = { showSubtitles = !showSubtitles },
                )
            }
            if (currentCue != null) {
                Spacer(Modifier.height(12.dp))
                Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), shape = RoundedCornerShape(12.dp)) {
                    Text(
                        currentCue.text,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }

    if (showSpeed) {
        SpeedDialog(
            current = playerState.speed,
            onDismiss = { showSpeed = false },
            onSelect = { viewModel.setSpeed(it); showSpeed = false },
        )
    }
    if (showSleep) {
        SleepDialog(
            active = playerState.sleepEndAt != 0L,
            onDismiss = { showSleep = false },
            onSelect = { minutes, endOfFile -> player.setSleepTimer(minutes, endOfFile); showSleep = false },
            onStop = { player.stopSleepTimer(); showSleep = false },
        )
    }
    if (showChapters) {
        ChaptersDialog(
            chapters = state.chapters,
            currentFile = playerState.fileIndex,
            onDismiss = { showChapters = false },
            onSelect = { chapter -> player.seekToItem(chapter.fileIndex, chapter.startMs); showChapters = false },
        )
    }
    if (showBookmarks) {
        BookmarksDialog(
            bookmarks = state.bookmarks,
            onDismiss = { showBookmarks = false },
            onSelect = { bookmark -> player.seekToItem(bookmark.fileIndex, bookmark.positionMs); showBookmarks = false },
            onDelete = viewModel::deleteBookmark,
            onAdd = { showBookmarks = false; showAddBookmark = true },
        )
    }
    if (showCharacters) {
        CharactersDialog(
            characters = state.characters,
            onDismiss = { showCharacters = false },
            onAdd = viewModel::addCharacter,
            onDelete = viewModel::deleteCharacter,
        )
    }
    if (showEqualizer) {
        EqualizerDialog(
            bands = state.equalizerBands,
            boost = state.volumeBoostDb,
            onDismiss = { showEqualizer = false },
            onBandChange = viewModel::setEqualizerBand,
            onBoostChange = viewModel::setVolumeBoost,
        )
    }
    if (showAddBookmark) {
        AddBookmarkDialog(
            onDismiss = { showAddBookmark = false },
            onAdd = { title, note -> viewModel.addBookmark(title, note); showAddBookmark = false },
        )
    }
}

@Composable
private fun ControlChip(icon: @Composable () -> Unit, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            icon()
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun SpeedDialog(current: Float, onDismiss: () -> Unit, onSelect: (Float) -> Unit) {
    var value by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("播放速度") },
        text = {
            Column {
                Text(String.format("%.2fx", value), style = MaterialTheme.typography.headlineMedium)
                Slider(
                    value = value,
                    onValueChange = { value = (it * 20).toInt() / 20f },
                    valueRange = 0.5f..3f,
                    steps = 49,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f).forEach { preset ->
                        TextButton(onClick = { value = preset }) { Text("${preset}x") }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onSelect(value) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun SleepDialog(
    active: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Int, Boolean) -> Unit,
    onStop: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("睡眠定时") },
        text = {
            Column {
                Text("到点后声音会慢慢淡出并暂停播放。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                listOf(5, 10, 15, 20, 30, 45, 60, 90).forEach { minutes ->
                    DropdownMenuItem(text = { Text("$minutes 分钟") }, onClick = { onSelect(minutes, false) })
                }
                DropdownMenuItem(text = { Text("本章/本文件结束时") }, onClick = { onSelect(-1, true) })
                if (active) {
                    DropdownMenuItem(
                        text = { Text("关闭定时") },
                        leadingIcon = { Icon(Icons.Rounded.Bedtime, null) },
                        onClick = onStop,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun ChaptersDialog(
    chapters: List<ChapterEntity>,
    currentFile: Int,
    onDismiss: () -> Unit,
    onSelect: (ChapterEntity) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("章节") },
        text = {
            LazyColumn(Modifier.height(400.dp)) {
                items(chapters) { chapter ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(chapter.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (chapter.startMs > 0) {
                                    Text(TimeFormat.format(chapter.startMs), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        },
                        onClick = { onSelect(chapter) },
                        trailingIcon = if (chapter.fileIndex == currentFile) {
                            { Icon(Icons.Rounded.PlayArrow, null) }
                        } else null,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun BookmarksDialog(
    bookmarks: List<BookmarkEntity>,
    onDismiss: () -> Unit,
    onSelect: (BookmarkEntity) -> Unit,
    onDelete: (BookmarkEntity) -> Unit,
    onAdd: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("书签") },
        text = {
            if (bookmarks.isEmpty()) {
                Text("还没有书签。播放时点击书签按钮即可添加。")
            } else {
                LazyColumn(Modifier.height(380.dp)) {
                    items(bookmarks) { bookmark ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DropdownMenuItem(
                                modifier = Modifier.weight(1f),
                                text = {
                                    Column {
                                        Text(bookmark.title, maxLines = 1)
                                        Text(
                                            "文件 ${bookmark.fileIndex + 1} · ${TimeFormat.format(bookmark.positionMs)}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                },
                                onClick = { onSelect(bookmark) },
                            )
                            IconButton(onClick = { onDelete(bookmark) }) { Icon(Icons.Rounded.Delete, "删除") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onAdd) { Text("添加书签") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun AddBookmarkDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加书签") },
        text = {
            Column {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("标题") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("备注") }, minLines = 2)
            }
        },
        confirmButton = { Button(onClick = { onAdd(title, note) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun CharactersDialog(
    characters: List<CharacterEntity>,
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit,
    onDelete: (CharacterEntity) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("人物表") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("姓名") }, singleLine = true, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onAdd(name, description); name = ""; description = "" }) { Text("添加") }
                }
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("备注") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(300.dp)) {
                    items(characters) { character ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(character.name, style = MaterialTheme.typography.titleSmall)
                                if (character.description.isNotBlank()) Text(character.description, style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { onDelete(character) }) { Icon(Icons.Rounded.Delete, "删除") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun EqualizerDialog(
    bands: List<Int>,
    boost: Int,
    onDismiss: () -> Unit,
    onBandChange: (Int, Int) -> Unit,
    onBoostChange: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("均衡器") },
        text = {
            Column {
                listOf("60 Hz", "230 Hz", "910 Hz", "4 kHz", "14 kHz").forEachIndexed { index, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.width(64.dp), style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = (bands.getOrElse(index) { 0 }).toFloat(),
                            onValueChange = { onBandChange(index, it.toInt()) },
                            valueRange = -15f..15f,
                            steps = 29,
                            modifier = Modifier.weight(1f),
                        )
                        Text("${bands.getOrElse(index) { 0 }}", Modifier.width(36.dp), textAlign = TextAlign.End)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("音量增强：+$boost dB", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = boost.toFloat(),
                    onValueChange = { onBoostChange(it.toInt()) },
                    valueRange = 0f..15f,
                    steps = 14,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
    )
}
