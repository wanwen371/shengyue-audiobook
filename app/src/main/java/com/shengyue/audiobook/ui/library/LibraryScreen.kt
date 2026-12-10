package com.shengyue.audiobook.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.shengyue.audiobook.R
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookState
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.ui.theme.ShengYueTokens
import com.shengyue.audiobook.util.TimeFormat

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
    var searchVisible by remember { mutableStateOf(false) }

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
                    bookCount = state.books.size,
                    showSearch = searchVisible,
                    onToggleSearch = { searchVisible = !searchVisible },
                    onImport = onOpenImport,
                    onSettings = onSettings,
                    sidePadding = sidePadding,
                )
                AnimatedVisibility(visible = searchVisible) {
                    SearchField(
                        query = state.query,
                        onQuery = onQuery,
                        modifier = Modifier.padding(horizontal = sidePadding, vertical = 8.dp),
                    )
                }

                if (state.roots.isEmpty() && state.books.isEmpty()) {
                    EmptyLibrary(onImport = onOpenImport)
                } else {
                    LibraryTabs(
                        selected = state.tab,
                        onTab = onTab,
                        modifier = Modifier.padding(horizontal = sidePadding),
                    )
                    if (state.books.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "这个分类还没有书",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(12.dp))
                                TextButton(onClick = onOpenImport) { Text("导入有声书") }
                            }
                        }
                    } else {
                        BookGrid(
                            books = state.books,
                            compact = compact,
                            desktop = desktop,
                            sidePadding = sidePadding,
                            onOpenBook = onOpenBook,
                            onMarkState = onMarkState,
                            onDeleteBook = onDeleteBook,
                        )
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
    }
}

@Composable
private fun LibraryHeader(
    bookCount: Int,
    showSearch: Boolean,
    onToggleSearch: () -> Unit,
    onImport: () -> Unit,
    onSettings: () -> Unit,
    sidePadding: androidx.compose.ui.unit.Dp,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = sidePadding, end = sidePadding, top = 28.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("声阅", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
            Text(
                if (bookCount > 0) "$bookCount 本书 · 私人听书室" else "把书架装进口袋",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onToggleSearch) {
            Icon(if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search, "搜索")
        }
        TextButton(onClick = onImport) {
            Icon(Icons.Rounded.Upload, null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("导入", style = MaterialTheme.typography.labelLarge)
        }
        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "设置") }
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
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
        shape = RoundedCornerShape(10.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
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
        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline) },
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
    compact: Boolean,
    desktop: Boolean,
    sidePadding: androidx.compose.ui.unit.Dp,
    onOpenBook: (BookEntity) -> Unit,
    onMarkState: (BookEntity, BookState) -> Unit,
    onDeleteBook: (BookEntity) -> Unit,
) {
    val columns = when {
        compact -> 1
        desktop -> 3
        else -> 2
    }
    if (compact) {
        LazyColumn(
            contentPadding = PaddingValues(start = sidePadding, end = sidePadding, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(books, key = { it.id }) { book ->
                BookListRow(book, onOpenBook, onMarkState, onDeleteBook)
            }
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = sidePadding, end = sidePadding, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(books, key = { it.id }) { book ->
            if (compact) {
                BookListRow(book, onOpenBook, onMarkState, onDeleteBook)
            } else {
                BookGridCard(book, onOpenBook, onMarkState, onDeleteBook)
            }
        }
    }
}

@Composable
private fun BookListRow(
    book: BookEntity,
    onClick: (BookEntity) -> Unit,
    onMarkState: (BookEntity, BookState) -> Unit,
    onDelete: (BookEntity) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onClick(book) }, onLongClick = { menuOpen = true }).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(72.dp).clip(RoundedCornerShape(2.dp)).background(stateColor(book.state)))
        Spacer(Modifier.width(14.dp))
        Cover(book.coverUri, book.title, Modifier.size(width = 54.dp, height = 72.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (book.author.isNotBlank()) {
                Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "${stateLabel(book.state)} · ${book.fileCount} 个文件 · ${TimeFormat.format(book.totalDurationMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (book.state == BookState.STARTED) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { bookProgress(book) },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, "更多") }
            BookMenu(menuOpen, { menuOpen = false }, book, onMarkState, onDelete)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
}

@Composable
private fun BookGridCard(
    book: BookEntity,
    onClick: (BookEntity) -> Unit,
    onMarkState: (BookEntity, BookState) -> Unit,
    onDelete: (BookEntity) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onClick(book) }, onLongClick = { menuOpen = true }).padding(top = 12.dp),
    ) {
        Box {
            Cover(book.coverUri, book.title, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)))
            Box(
                Modifier
                    .padding(12.dp)
                    .width(4.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(stateColor(book.state))
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "${book.author.ifBlank { "未知作者" }} · ${book.fileCount} 个文件 · ${TimeFormat.format(book.totalDurationMs)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (book.state == BookState.STARTED) {
            LinearProgressIndicator(
                progress = { bookProgress(book) },
                modifier = Modifier.fillMaxWidth().height(2.dp).padding(top = 6.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stateLabel(book.state), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.MoreVert, "更多", Modifier.size(18.dp)) }
                BookMenu(menuOpen, { menuOpen = false }, book, onMarkState, onDelete)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    }
}

@Composable
private fun BookMenu(
    expanded: Boolean,
    dismiss: () -> Unit,
    book: BookEntity,
    onMarkState: (BookEntity, BookState) -> Unit,
    onDelete: (BookEntity) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = dismiss) {
        DropdownMenuItem(text = { Text("标记为未开始") }, onClick = { dismiss(); onMarkState(book, BookState.NEW) })
        DropdownMenuItem(text = { Text("标记为在听") }, onClick = { dismiss(); onMarkState(book, BookState.STARTED) })
        DropdownMenuItem(
            text = { Text("标记为已听完") },
            leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) },
            onClick = { dismiss(); onMarkState(book, BookState.FINISHED) },
        )
        DropdownMenuItem(
            text = { Text("从书库移除") },
            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
            onClick = { dismiss(); onDelete(book) },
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
private fun ScanStrip(state: ImportUiState, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        LinearProgressIndicator(
            progress = {
                if (state.totalFiles == 0) 0f
                else (state.processedFiles.toFloat() / state.totalFiles).coerceIn(0f, 1f)
            },
            modifier = Modifier.fillMaxWidth().height(2.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "${phaseLabel(state.phase)} · ${state.currentName} · ${state.processedFiles}/${state.totalFiles} 文件",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(104.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.LibraryBooks, null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Spacer(Modifier.height(28.dp))
        Text("建立你的有声书库", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(10.dp))
        Text(
            "选择一个存放有声书的根文件夹。每本书放在独立子文件夹中，支持 mp3、m4a、m4b、flac、opus 等格式。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(420.dp),
        )
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onImport) {
            Icon(Icons.Rounded.Add, null)
            Spacer(Modifier.width(6.dp))
            Text("选择书库文件夹", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun Cover(coverUri: String?, title: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (coverUri != null) {
            AsyncImage(
                model = coverUri,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_book_cover),
                contentDescription = title.ifBlank { "默认封面" },
                modifier = Modifier.fillMaxSize(0.72f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            )
        }
    }
}

@Composable
private fun MiniPlayer(playerState: PlayerUiState, onOpen: () -> Unit, onPlayPause: () -> Unit) {
    // 背景必须铺到屏幕最底部，否则导航条那 24dp 会露出页面底色，看起来像"没有贴底"。
    // 所以 navigationBarsPadding 只加在内容上（Column），不加在 Surface 上：
    // 加在 Surface 上会让整个面板被向上推，底部反而空出一条。
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding()) {
            LinearProgressIndicator(
                progress = {
                    if (playerState.durationMs > 0) (playerState.positionMs.toFloat() / playerState.durationMs).coerceIn(0f, 1f) else 0f
                },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            // 父 Row 不再整体 clickable：否则 IconButton 外侧的内边距命中区会落到父级，
            // 被判定为“打开播放器”，而 PlayerViewModel 自动起播会立刻改变播放状态。
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 只有左侧信息区（封面/书名/文件名）可点开播放器。
                Row(
                    modifier = Modifier.weight(1f).clickable(onClick = onOpen).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(null, playerState.bookTitle.ifBlank { "书" }, Modifier.size(width = 36.dp, height = 48.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            playerState.bookTitle.ifBlank { playerState.title },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            playerState.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // 播放按钮独立在可点区域之外，命中区不再与标题区重叠。
                // minimumInteractiveComponentSize 只扩展命中区域、不改变 30dp 视觉尺寸。
                IconButton(
                    onClick = onPlayPause,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        if (playerState.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        "播放/暂停",
                        modifier = Modifier.size(30.dp),
                    )
                }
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

private fun bookProgress(book: BookEntity): Float {
    if (book.totalDurationMs <= 0 || book.fileCount <= 0) return 0f
    return ((book.currentFileIndex.toFloat() + book.currentPositionMs.toFloat() / book.totalDurationMs) / book.fileCount)
        .coerceIn(0f, 1f)
}

internal fun phaseLabel(phase: com.shengyue.audiobook.data.repository.ImportPhase): String = when (phase) {
    com.shengyue.audiobook.data.repository.ImportPhase.DISCOVERING -> "正在扫描目录"
    com.shengyue.audiobook.data.repository.ImportPhase.READING -> "正在解析元数据"
    com.shengyue.audiobook.data.repository.ImportPhase.SAVING -> "正在写入书库"
    com.shengyue.audiobook.data.repository.ImportPhase.DONE -> "完成"
}
