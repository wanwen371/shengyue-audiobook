package com.shengyue.audiobook.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.shadow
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

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        val wide = maxWidth >= 768.dp && maxHeight >= 560.dp
        Column(Modifier.fillMaxSize()) {
            PlayerTopBar(
                title = book?.title.orEmpty(),
                onBack = onBack,
                onAddBookmark = { showAddBookmark = true },
                menuOpen = menuOpen,
                onMenuToggle = { menuOpen = !menuOpen },
                onMarkFinished = { viewModel.markFinished(); menuOpen = false },
                onOpenSettings = { onOpenSettings(); menuOpen = false },
            )
            if (wide) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(0.9f), contentAlignment = Alignment.Center) {
                        Cover(
                            book?.coverUri,
                            book?.title ?: "",
                            Modifier.fillMaxWidth(0.92f).height(380.dp)
                                .shadow(24.dp, RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    PlayerControls(
                        modifier = Modifier.weight(1.1f),
                        bookTitle = book?.title.orEmpty(),
                        author = book?.author.orEmpty(),
                        chapter = currentChapter?.title ?: playerState.title,
                        playerState = playerState,
                        duration = duration,
                        bookmarkCount = state.bookmarks.size,
                        currentCue = currentCue,
                        onSeek = { player.seekTo(it) },
                        onPlayPause = { player.playPause() },
                        onRewind = { player.rewind(15_000) },
                        onForward = { player.forward(30_000) },
                        onPrev = { player.previous() },
                        onNext = { player.next() },
                        onSpeed = { showSpeed = true },
                        onSleep = { showSleep = true },
                        onBookmarks = { showBookmarks = true },
                        onChapters = { showChapters = true },
                        onEqualizer = { showEqualizer = true },
                        onCharacters = { showCharacters = true },
                        onSubtitles = { showSubtitles = !showSubtitles },
                        subtitlesOn = showSubtitles,
                        compact = false,
                    )
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(6.dp))
                    Cover(
                        book?.coverUri,
                        book?.title ?: "",
                        Modifier.fillMaxWidth(0.75f).aspectRatio(1f)
                            .shadow(20.dp, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Spacer(Modifier.height(24.dp))
                    PlayerControls(
                        modifier = Modifier.fillMaxWidth(),
                        bookTitle = book?.title.orEmpty(),
                        author = book?.author.orEmpty(),
                        chapter = currentChapter?.title ?: playerState.title,
                        playerState = playerState,
                        duration = duration,
                        bookmarkCount = state.bookmarks.size,
                        currentCue = currentCue,
                        onSeek = { player.seekTo(it) },
                        onPlayPause = { player.playPause() },
                        onRewind = { player.rewind(15_000) },
                        onForward = { player.forward(30_000) },
                        onPrev = { player.previous() },
                        onNext = { player.next() },
                        onSpeed = { showSpeed = true },
                        onSleep = { showSleep = true },
                        onBookmarks = { showBookmarks = true },
                        onChapters = { showChapters = true },
                        onEqualizer = { showEqualizer = true },
                        onCharacters = { showCharacters = true },
                        onSubtitles = { showSubtitles = !showSubtitles },
                        subtitlesOn = showSubtitles,
                        compact = true,
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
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
private fun PlayerTopBar(
    title: String,
    onBack: () -> Unit,
    onAddBookmark: () -> Unit,
    menuOpen: Boolean,
    onMenuToggle: () -> Unit,
    onMarkFinished: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "返回") }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        IconButton(onClick = onAddBookmark) { Icon(Icons.Rounded.BookmarkAdd, "添加书签") }
        Box {
            IconButton(onClick = onMenuToggle) { Icon(Icons.Rounded.MoreVert, "更多") }
            DropdownMenu(expanded = menuOpen, onDismissRequest = onMenuToggle) {
                DropdownMenuItem(
                    text = { Text("标记为已听完") },
                    leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) },
                    onClick = onMarkFinished,
                )
                DropdownMenuItem(text = { Text("播放设置") }, onClick = onOpenSettings)
            }
        }
    }
}

@Composable
private fun PlayerControls(
    modifier: Modifier,
    bookTitle: String,
    author: String,
    chapter: String,
    playerState: PlayerUiState,
    duration: Long,
    bookmarkCount: Int,
    currentCue: com.shengyue.audiobook.util.SubtitleCue?,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSpeed: () -> Unit,
    onSleep: () -> Unit,
    onBookmarks: () -> Unit,
    onChapters: () -> Unit,
    onEqualizer: () -> Unit,
    onCharacters: () -> Unit,
    onSubtitles: () -> Unit,
    subtitlesOn: Boolean,
    compact: Boolean,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            bookTitle,
            style = if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (author.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            chapter,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(18.dp))
        var dragPosition by remember { mutableStateOf<Long?>(null) }
        val shownPosition = dragPosition ?: playerState.positionMs
        Slider(
            value = if (duration > 0) (shownPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            onValueChange = { fraction -> dragPosition = (fraction * duration).toLong() },
            onValueChangeFinished = {
                dragPosition?.let(onSeek)
                dragPosition = null
            },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(TimeFormat.format(shownPosition), style = MaterialTheme.typography.labelSmall)
            Text(TimeFormat.format(duration), style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onRewind) { Icon(Icons.Rounded.FastRewind, "后退15秒", Modifier.size(30.dp)) }
            IconButton(onClick = onPrev) { Icon(Icons.Rounded.SkipPrevious, "上一文件", Modifier.size(30.dp)) }
            FilledIconButton(onClick = onPlayPause, modifier = Modifier.size(76.dp), shape = CircleShape) {
                Icon(
                    if (playerState.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    "播放/暂停",
                    modifier = Modifier.size(42.dp),
                )
            }
            IconButton(onClick = onNext) { Icon(Icons.Rounded.SkipNext, "下一文件", Modifier.size(30.dp)) }
            IconButton(onClick = onForward) { Icon(Icons.Rounded.FastForward, "前进30秒", Modifier.size(30.dp)) }
        }
        Spacer(Modifier.height(14.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 4,
        ) {
            ControlChip({ Icon(Icons.Rounded.Speed, null, Modifier.size(17.dp)) }, String.format("%.2fx", playerState.speed), onSpeed)
            ControlChip({ Icon(Icons.Rounded.Bedtime, null, Modifier.size(17.dp)) }, if (playerState.sleepEndAt != 0L) "定时中" else "定时", onSleep)
            ControlChip({ Icon(Icons.Rounded.Bookmark, null, Modifier.size(17.dp)) }, "书签 $bookmarkCount", onBookmarks)
            ControlChip({ Icon(Icons.Rounded.FormatListBulleted, null, Modifier.size(17.dp)) }, "章节", onChapters)
            ControlChip({ Icon(Icons.Rounded.GraphicEq, null, Modifier.size(17.dp)) }, "均衡器", onEqualizer)
            ControlChip({ Icon(Icons.Rounded.Groups, null, Modifier.size(17.dp)) }, "人物", onCharacters)
            ControlChip({ Icon(Icons.Rounded.Subtitles, null, Modifier.size(17.dp)) }, if (subtitlesOn) "字幕开" else "字幕关", onSubtitles)
        }
        if (currentCue != null) {
            Spacer(Modifier.height(16.dp))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    currentCue.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ControlChip(icon: @Composable () -> Unit, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = 4) {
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
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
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
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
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
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(bookmarks) { bookmark ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DropdownMenuItem(
                                modifier = Modifier.weight(1f),
                                text = {
                                    Column {
                                        Text(bookmark.title, maxLines = 1)
                                        Text("文件 ${bookmark.fileIndex + 1} · ${TimeFormat.format(bookmark.positionMs)}", style = MaterialTheme.typography.bodySmall)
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
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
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


