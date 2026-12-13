package com.shengyue.audiobook.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.shengyue.audiobook.R
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookState
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.util.TimeFormat
import kotlinx.coroutines.flow.StateFlow

private val LibraryMaxWidth = 1200.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    importStateFlow: StateFlow<ImportUiState>,
    playerState: PlayerUiState,
    onOpenBook: (BookEntity) -> Unit,
    onOpenPlayer: () -> Unit,
    onPlayPause: () -> Unit,
    onSettings: () -> Unit,
    onImportRoot: (Uri) -> Unit,
    onRemoveRoot: (String) -> Unit,
    onOpenImport: () -> Unit,
    onCloseImport: () -> Unit,
    onScan: () -> Unit,
    onCancelImport: () -> Unit,
    onQuery: (String) -> Unit,
    onTab: (LibraryTab) -> Unit,
    onMarkState: (BookEntity, BookState) -> Unit,
    onDeleteBook: (BookEntity) -> Unit,
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(onImportRoot)
    }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    val showSearch = searchVisible || state.query.isNotBlank()
    var pendingDelete by remember { mutableStateOf<BookEntity?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 768.dp
        val desktop = maxWidth > 1024.dp
        val sidePadding = if (compact) 20.dp else if (desktop) 48.dp else 32.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (playerState.bookId != 0L) {
                    MiniPlayer(playerState = playerState, onOpen = onOpenPlayer, onPlayPause = onPlayPause)
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                LibraryHeader(
                    totalBooks = state.totalBooks,
                    showSearch = showSearch,
                    onToggleSearch = {
                        if (showSearch) {
                            onQuery("")
                            searchVisible = false
                        } else {
                            searchVisible = true
                        }
                    },
                    onImport = onOpenImport,
                    onSettings = onSettings,
                    sidePadding = sidePadding,
                )
                AnimatedVisibility(visible = showSearch) {
                    SearchField(
                        query = state.query,
                        onQuery = onQuery,
                        modifier = Modifier.padding(horizontal = sidePadding, vertical = 8.dp),
                    )
                }

                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = LibraryMaxWidth).fillMaxSize()) {
                        when {
                            !state.loaded -> Unit

                            state.roots.isEmpty() && state.totalBooks == 0 && !state.scanning ->
                                EmptyLibrary(onImport = onOpenImport)

                            else -> {
                                if (playerState.bookId != 0L && !showSearch && !state.scanning && state.totalBooks > 0) {
                                    NowPlayingSpotlightCard(
                                        playerState = playerState,
                                        onOpen = onOpenPlayer,
                                        onPlayPause = onPlayPause,
                                        modifier = Modifier.padding(horizontal = sidePadding, vertical = 6.dp),
                                    )
                                }

                                LibraryTabs(
                                    selected = state.tab,
                                    onTab = onTab,
                                    modifier = Modifier.padding(horizontal = sidePadding),
                                )
                                when {
                                    state.scanning -> ScanningState(importStateFlow, sidePadding)

                                    state.totalBooks == 0 -> NoBooksFoundState(onOpenImport = onOpenImport)

                                    state.books.isEmpty() && state.query.isNotBlank() -> NoResultState(
                                        query = state.query,
                                        onClear = { onQuery("") },
                                    )

                                    state.books.isEmpty() -> EmptyCategoryState(onOpenImport = onOpenImport)

                                    else -> BookGrid(
                                        books = state.books,
                                        duplicateTitles = state.duplicateTitles,
                                        compact = compact,
                                        desktop = desktop,
                                        sidePadding = sidePadding,
                                        onOpenBook = onOpenBook,
                                        onMarkState = onMarkState,
                                        onRequestDelete = { pendingDelete = it },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        LibraryImportOverlay(
            flow = importStateFlow,
            roots = state.roots,
            onPickFolder = { picker.launch(null) },
            onRemoveRoot = onRemoveRoot,
            onCancel = onCancelImport,
            onClose = onCloseImport,
            onRescan = onScan,
        )

        pendingDelete?.let { book ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("从书库移除？") },
                text = {
                    Text(
                        "「${book.title}」会从书库列表里移除，音频文件本身不会被删除，下次扫描可以重新导入。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingDelete = null
                        onDeleteBook(book)
                    }) {
                        Text("移除", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) { Text("取消") }
                },
            )
        }
    }
}

@Composable
private fun LibraryHeader(
    totalBooks: Int,
    showSearch: Boolean,
    onToggleSearch: () -> Unit,
    onImport: () -> Unit,
    onSettings: () -> Unit,
    sidePadding: Dp,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = sidePadding, end = sidePadding, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "声阅",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                if (totalBooks > 0) "$totalBooks 本书 · 私人听书室" else "把书架装进口袋",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onToggleSearch) {
            Icon(
                if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                if (showSearch) "关闭搜索" else "搜索",
            )
        }
        FilledTonalButton(
            onClick = onImport,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.heightIn(min = 36.dp),
        ) {
            Icon(Icons.Rounded.Upload, null, Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("导入", style = MaterialTheme.typography.labelMedium)
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Rounded.Settings, "设置")
        }
    }
}

/**
 * v3 Spotlight Card: Pins the active audiobook with a warm-paper surface,
 * remaining chapter time, and immediate circular Play/Pause control.
 */
@Composable
private fun NowPlayingSpotlightCard(
    playerState: PlayerUiState,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = if (playerState.durationMs > 0) {
        (playerState.positionMs.toFloat() / playerState.durationMs).coerceIn(0f, 1f)
    } else 0f
    val remainingMs = (playerState.durationMs - playerState.positionMs).coerceAtLeast(0L)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (playerState.playing) "正在收听" else "上次听到",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (playerState.durationMs > 0) {
                    Text(
                        "本章还剩 ${TimeFormat.format(remainingMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClickLabel = "打开播放器", onClick = onOpen),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(
                        playerState.coverUri,
                        playerState.bookTitle.ifBlank { "书" },
                        Modifier.size(width = 48.dp, height = 64.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            playerState.bookTitle.ifBlank { playerState.title },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (playerState.title.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                playerState.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                FilledIconButton(
                    onClick = onPlayPause,
                    shape = CircleShape,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        if (playerState.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (playerState.playing) "暂停" else "播放",
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            if (playerState.durationMs > 0) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    TextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text("搜索书名、作者或文件夹") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryTabs(selected: LibraryTab, onTab: (LibraryTab) -> Unit, modifier: Modifier = Modifier) {
    PrimaryTabRow(
        selectedTabIndex = selected.ordinal,
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.primary,
        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
    ) {
        listOf(
            LibraryTab.ALL to "全部",
            LibraryTab.NEW to "未开始",
            LibraryTab.STARTED to "在听",
            LibraryTab.FINISHED to "已听完",
        ).forEach { (tab, label) ->
            Tab(
                selected = selected == tab,
                onClick = { onTab(tab) },
                text = { Text(label, style = MaterialTheme.typography.labelLarge) },
            )
        }
    }
}

@Composable
private fun BookGrid(
    books: List<BookEntity>,
    duplicateTitles: Set<String>,
    compact: Boolean,
    desktop: Boolean,
    sidePadding: Dp,
    onOpenBook: (BookEntity) -> Unit,
    onMarkState: (BookEntity, BookState) -> Unit,
    onRequestDelete: (BookEntity) -> Unit,
) {
    val columns = when {
        compact -> 1
        desktop -> 3
        else -> 2
    }
    if (compact) {
        LazyColumn(
            contentPadding = PaddingValues(start = sidePadding, end = sidePadding, top = 8.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(books, key = { it.id }, contentType = { "book-row" }) { book ->
                BookListRow(
                    book = book,
                    showPathHint = book.title in duplicateTitles,
                    onClick = onOpenBook,
                    onMarkState = onMarkState,
                    onRequestDelete = onRequestDelete,
                )
            }
            item(key = "colophon", contentType = "colophon") {
                LibraryColophonFooter()
            }
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = sidePadding, end = sidePadding, top = 8.dp, bottom = 112.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(books, key = { it.id }, contentType = { "book-card" }) { book ->
            BookGridCard(
                book = book,
                showPathHint = book.title in duplicateTitles,
                onClick = onOpenBook,
                onMarkState = onMarkState,
                onRequestDelete = onRequestDelete,
            )
        }
        item(span = { GridItemSpan(columns) }, key = "colophon", contentType = "colophon") {
            LibraryColophonFooter()
        }
    }
}

@Composable
private fun LibraryColophonFooter() {
    Text(
        "深夜适合长书。把文件夹加进来，它会一直在。",
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Serif),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 12.dp),
    )
}

@Composable
private fun BookListRow(
    book: BookEntity,
    showPathHint: Boolean,
    onClick: (BookEntity) -> Unit,
    onMarkState: (BookEntity, BookState) -> Unit,
    onRequestDelete: (BookEntity) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .combinedClickable(
                    onClickLabel = "打开",
                    onLongClickLabel = "更多操作",
                    onClick = { onClick(book) },
                    onLongClick = { menuOpen = true },
                )
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(72.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(stateColor(book.state)),
            )
            Spacer(Modifier.width(14.dp))
            Cover(book.coverUri, book.title, Modifier.size(width = 54.dp, height = 72.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (book.author.isNotBlank()) {
                    Text(
                        book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showPathHint) {
                    Text(
                        pathHint(book),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${stateLabel(book.state)} · ${book.fileCount} 个文件 · ${TimeFormat.format(book.totalDurationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (book.state == BookState.STARTED) {
                    Spacer(Modifier.height(8.dp))
                    BookProgressBar(book)
                }
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.MoreVert, "更多操作")
            }
            BookMenu(menuOpen, { menuOpen = false }, book, onMarkState, onRequestDelete)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun BookGridCard(
    book: BookEntity,
    showPathHint: Boolean,
    onClick: (BookEntity) -> Unit,
    onMarkState: (BookEntity, BookState) -> Unit,
    onRequestDelete: (BookEntity) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClickLabel = "打开",
                    onLongClickLabel = "更多操作",
                    onClick = { onClick(book) },
                    onLongClick = { menuOpen = true },
                )
                .padding(top = 12.dp),
        ) {
            Box {
                Cover(book.coverUri, book.title, Modifier.fillMaxWidth().aspectRatio(1f))
                Box(
                    Modifier
                        .padding(12.dp)
                        .width(4.dp)
                        .height(32.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(stateColor(book.state)),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                book.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${book.author.ifBlank { "未知作者" }} · ${book.fileCount} 个文件 · ${TimeFormat.format(book.totalDurationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showPathHint) {
                Text(
                    pathHint(book),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (book.state == BookState.STARTED) {
                Spacer(Modifier.height(8.dp))
                BookProgressBar(book)
            }
        }
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stateLabel(book.state),
                style = MaterialTheme.typography.labelSmall,
                color = stateColor(book.state),
            )
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Rounded.MoreVert, "更多操作", Modifier.size(20.dp))
                }
                BookMenu(menuOpen, { menuOpen = false }, book, onMarkState, onRequestDelete)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun BookMenu(
    expanded: Boolean,
    dismiss: () -> Unit,
    book: BookEntity,
    onMarkState: (BookEntity, BookState) -> Unit,
    onRequestDelete: (BookEntity) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = dismiss) {
        DropdownMenuItem(
            text = { Text("标记为未开始") },
            enabled = book.state != BookState.NEW,
            onClick = { dismiss(); onMarkState(book, BookState.NEW) },
        )
        DropdownMenuItem(
            text = { Text("标记为在听") },
            enabled = book.state != BookState.STARTED,
            onClick = { dismiss(); onMarkState(book, BookState.STARTED) },
        )
        DropdownMenuItem(
            text = { Text("标记为已听完") },
            enabled = book.state != BookState.FINISHED,
            leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) },
            onClick = { dismiss(); onMarkState(book, BookState.FINISHED) },
        )
        DropdownMenuItem(
            text = { Text("从书库移除", color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
            onClick = { dismiss(); onRequestDelete(book) },
        )
    }
}

@Composable
private fun LibraryImportOverlay(
    flow: StateFlow<ImportUiState>,
    roots: Set<String>,
    onPickFolder: () -> Unit,
    onRemoveRoot: (String) -> Unit,
    onCancel: () -> Unit,
    onClose: () -> Unit,
    onRescan: () -> Unit,
) {
    val state by flow.collectAsStateWithLifecycle()
    if (state.visible) {
        ImportDialog(
            state = state,
            roots = roots,
            onPickFolder = onPickFolder,
            onRemoveRoot = onRemoveRoot,
            onCancel = onCancel,
            onClose = onClose,
            onRescan = onRescan,
        )
    }
}

@Composable
private fun ScanningState(flow: StateFlow<ImportUiState>, sidePadding: Dp) {
    val state by flow.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(horizontal = sidePadding, vertical = 16.dp)) {
        val track = MaterialTheme.colorScheme.outlineVariant
        if (state.totalFiles > 0) {
            LinearProgressIndicator(
                progress = { (state.processedFiles.toFloat() / state.totalFiles).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                trackColor = track,
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp), trackColor = track)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            phaseLabel(state.phase),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            scanDetailText(state),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BookProgressBar(book: BookEntity) {
    val percent = (bookProgress(book) * 100).toInt()
    LinearProgressIndicator(
        progress = { bookProgress(book) },
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .semantics { contentDescription = "已听 $percent%" },
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(104.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.AutoMirrored.Rounded.LibraryBooks,
                    null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("建立你的有声书库", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(
            "选择一个存放有声书的根文件夹。每本书放在独立子文件夹中，支持 mp3、m4a、m4b、flac、opus 等格式。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onImport, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Rounded.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("选择书库文件夹", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun NoBooksFoundState(onOpenImport: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "这个文件夹里没有找到有声书",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "每本书应放在独立子文件夹中，文件夹里需要有 mp3、m4a、m4b、flac 或 opus 文件。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 360.dp).padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onOpenImport, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("重新选择文件夹")
            }
        }
    }
}

@Composable
private fun EmptyCategoryState(onOpenImport: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "这个分类还没有书",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onOpenImport, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("导入有声书")
            }
        }
    }
}

@Composable
private fun NoResultState(query: String, onClear: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "没有找到「$query」",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onClear, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("清空搜索")
            }
        }
    }
}

@Composable
fun Cover(coverUri: String?, title: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (coverUri != null) {
            AsyncImage(
                model = coverUri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_book_cover),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.72f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            )
        }
    }
}

/**
 * v3 Floating Pill MiniPlayer: Elevated warm-paper pill with bottom progress line
 * and a circular primary Play/Pause button.
 */
@Composable
private fun MiniPlayer(playerState: PlayerUiState, onOpen: () -> Unit, onPlayPause: () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 86.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (dark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
            shadowElevation = if (dark) 0.dp else 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClickLabel = "打开播放器", onClick = onOpen)
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(
                            playerState.coverUri,
                            playerState.bookTitle.ifBlank { "书" },
                            Modifier.size(width = 36.dp, height = 48.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                playerState.bookTitle.ifBlank { playerState.title },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                playerState.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = onPlayPause,
                        shape = CircleShape,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            if (playerState.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (playerState.playing) "暂停" else "播放",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = {
                        if (playerState.durationMs > 0) {
                            (playerState.positionMs.toFloat() / playerState.durationMs).coerceIn(0f, 1f)
                        } else 0f
                    },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}

@Composable
private fun stateColor(state: BookState): Color = when (state) {
    BookState.NEW -> MaterialTheme.colorScheme.secondary
    BookState.STARTED -> MaterialTheme.colorScheme.primary
    BookState.FINISHED -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun stateLabel(state: BookState): String = when (state) {
    BookState.NEW -> "未开始"
    BookState.STARTED -> "在听"
    BookState.FINISHED -> "已听完"
}

private fun pathHint(book: BookEntity): String {
    val decoded = runCatching { Uri.decode(book.uri) }.getOrDefault(book.uri)
    val path = decoded.substringAfterLast("/document/").substringAfterLast(':')
    val parent = path.substringBeforeLast('/', "")
    return "同名 · ${parent.ifBlank { book.folderName }}"
}

private fun bookProgress(book: BookEntity): Float {
    if (book.totalDurationMs <= 0 || book.fileCount <= 0) return 0f
    val perFile = book.currentFileIndex.toFloat() / book.fileCount
    val withinFile = book.currentPositionMs.toFloat() / book.totalDurationMs
    return (perFile + withinFile).coerceIn(0f, 1f)
}

internal fun scanDetailText(state: ImportUiState): String {
    val files = if (state.totalFiles > 0) {
        "${state.processedFiles}/${state.totalFiles} 个文件"
    } else {
        "已发现 ${state.filesFound} 个文件"
    }
    val books = "已发现 ${state.booksFound} 本书"
    val elapsed = String.format(java.util.Locale.US, "%.1f 秒", state.elapsedMs / 1000.0)
    return "$files · $books · ${formatBytes(state.bytesFound)} · $elapsed"
}

internal fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(java.util.Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(java.util.Locale.US, "%.1f MB", mb)
    return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
}

internal fun phaseLabel(phase: com.shengyue.audiobook.data.repository.ImportPhase): String = when (phase) {
    com.shengyue.audiobook.data.repository.ImportPhase.DISCOVERING -> "正在扫描目录"
    com.shengyue.audiobook.data.repository.ImportPhase.READING -> "正在解析元数据"
    com.shengyue.audiobook.data.repository.ImportPhase.SAVING -> "正在写入书库"
    com.shengyue.audiobook.data.repository.ImportPhase.DONE -> "完成"
}
