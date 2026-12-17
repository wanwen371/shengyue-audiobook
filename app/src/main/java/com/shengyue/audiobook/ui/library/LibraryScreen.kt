package com.shengyue.audiobook.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.shengyue.audiobook.R
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookState
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.ui.theme.NotchedRail
import com.shengyue.audiobook.ui.theme.OnyxCapsuleButton
import com.shengyue.audiobook.ui.theme.OnyxPillTag
import com.shengyue.audiobook.ui.theme.OnyxPoster
import com.shengyue.audiobook.ui.theme.OnyxSmallDisc
import com.shengyue.audiobook.ui.theme.OnyxTokens
import com.shengyue.audiobook.util.TimeFormat
import kotlinx.coroutines.flow.StateFlow

private val LibraryMaxWidth = 1200.dp

/**
 * Onyx Chapters **Queue / Library** screen:
 * Pinned top Now Bar (#17171A, mini notched rail) -> Overview Header (32sp ExtraBold + 40dp discs)
 * -> Bare Media Rows with 16:9 posters on true black #000000. Only the active row sits on #17171A.
 * Zero dividers, zero shadows, white is the only chrome accent.
 */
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
        val sidePadding = if (compact) OnyxTokens.TextMargin else if (desktop) 48.dp else 32.dp

        Scaffold(
            containerColor = OnyxTokens.Page,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                // Pinned top Now Bar (Onyx Chapters Queue archetype)
                if (playerState.bookId != 0L && !state.scanning) {
                    val activeBook = state.books.firstOrNull { it.id == playerState.bookId }
                    val activeCoverUri = activeBook?.coverUri ?: playerState.coverUri
                    OnyxNowBar(
                        playerState = playerState,
                        coverUri = activeCoverUri,
                        onOpen = onOpenPlayer,
                        onPlayPause = onPlayPause,
                        modifier = Modifier.padding(horizontal = OnyxTokens.SurfaceInset, vertical = 6.dp),
                    )
                }

                // Overview Header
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
                        modifier = Modifier.padding(horizontal = OnyxTokens.SurfaceInset, vertical = 6.dp),
                    )
                }

                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = LibraryMaxWidth).fillMaxSize()) {
                        when {
                            !state.loaded -> Unit

                            state.roots.isEmpty() && state.totalBooks == 0 && !state.scanning ->
                                EmptyLibrary(onImport = onOpenImport)

                            state.scanning -> ScanningState(importStateFlow, sidePadding)

                            state.totalBooks == 0 -> NoBooksFoundState(onOpenImport = onOpenImport)

                            state.books.isEmpty() && state.query.isNotBlank() -> NoResultState(
                                query = state.query,
                                onClear = { onQuery("") },
                            )

                            else -> BookGrid(
                                books = state.books,
                                activeBookId = playerState.bookId,
                                progressByBookId = state.progressByBookId,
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
                containerColor = OnyxTokens.Sheet,
                titleContentColor = OnyxTokens.Ink,
                textContentColor = OnyxTokens.Ink2,
                title = { Text("从书库移除？", fontWeight = FontWeight.ExtraBold) },
                text = {
                    Text(
                        "「${book.title}」会从书库列表里移除，音频文件本身不会被删除，下次扫描可以重新导入。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingDelete = null
                            onDeleteBook(book)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = OnyxTokens.White,
                            contentColor = OnyxTokens.OnWhite,
                        ),
                    ) { Text("移除", fontWeight = FontWeight.ExtraBold) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text("取消", color = OnyxTokens.Ink2, fontWeight = FontWeight.Bold)
                    }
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
            .padding(start = sidePadding, end = sidePadding, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "声阅",
                color = OnyxTokens.Ink,
                fontSize = OnyxTokens.PageTitleSize,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 36.sp,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (totalBooks > 0) "$totalBooks 本书 · 私人听书室" else "把书架装进口袋",
                color = OnyxTokens.Ink3,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OnyxSmallDisc(
                onClick = onToggleSearch,
                contentDescription = if (showSearch) "关闭搜索" else "搜索",
                size = OnyxTokens.HeaderDisc,
                containerColor = if (showSearch) OnyxTokens.White else OnyxTokens.Key,
                contentColor = if (showSearch) OnyxTokens.OnWhite else OnyxTokens.White,
            ) {
                Icon(if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search, null, Modifier.size(18.dp))
            }
            OnyxSmallDisc(
                onClick = onImport,
                contentDescription = "导入有声书",
                size = OnyxTokens.HeaderDisc,
            ) {
                Icon(Icons.Rounded.Upload, null, Modifier.size(18.dp))
            }
            OnyxSmallDisc(
                onClick = onSettings,
                contentDescription = "设置",
                size = OnyxTokens.HeaderDisc,
            ) {
                Icon(Icons.Rounded.Settings, null, Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Onyx Chapters **Now Bar**:
 * `#17171A`, `20.dp` radius, 78×44 16:9 poster, bold title/chapter, 38dp white play disc,
 * and 3dp mini Notched Rail along the bottom.
 */
@Composable
private fun OnyxNowBar(
    playerState: PlayerUiState,
    coverUri: String?,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = if (playerState.durationMs > 0L) {
        (playerState.positionMs.toFloat() / playerState.durationMs).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnyxTokens.RadiusNowBar))
            .background(OnyxTokens.Sheet)
            .clickable(onClickLabel = "打开播放器", onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OnyxPoster(
                coverUri = coverUri,
                title = playerState.bookTitle.ifBlank { playerState.title },
                seed = playerState.bookId,
                radius = OnyxTokens.RadiusThumbNow,
                modifier = Modifier.size(width = 78.dp, height = 44.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    playerState.bookTitle.ifBlank { playerState.title },
                    color = OnyxTokens.Ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (playerState.title.isNotBlank()) {
                    Text(
                        playerState.title,
                        color = OnyxTokens.Ink2,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            OnyxSmallDisc(
                onClick = onPlayPause,
                contentDescription = if (playerState.playing) "暂停" else "播放",
                size = OnyxTokens.SmallDisc,
                containerColor = OnyxTokens.White,
                contentColor = OnyxTokens.OnWhite,
            ) {
                Icon(
                    if (playerState.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        NotchedRail(
            progress = progress,
            segments = 6,
            height = OnyxTokens.RailMiniHeight,
            gap = OnyxTokens.RailMiniGap,
        )
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    TextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text("搜索书名、作者或文件夹", color = OnyxTokens.Ink3, fontSize = 15.sp) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = OnyxTokens.Ink3, modifier = Modifier.size(18.dp)) },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(CircleShape),
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = OnyxTokens.Sheet,
            unfocusedContainerColor = OnyxTokens.Sheet,
            focusedTextColor = OnyxTokens.Ink,
            unfocusedTextColor = OnyxTokens.Ink,
            cursorColor = OnyxTokens.White,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun BookGrid(
    books: List<BookEntity>,
    activeBookId: Long,
    progressByBookId: Map<Long, Float>,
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
            contentPadding = PaddingValues(start = OnyxTokens.StageInset, end = OnyxTokens.StageInset, top = 4.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(books, key = { _, b -> b.id }, contentType = { _, _ -> "book-row" }) { idx, book ->
                val isCurrent = if (activeBookId != 0L) book.id == activeBookId else idx == 0 && book.state == BookState.STARTED
                OnyxMediaRow(
                    book = book,
                    highlighted = isCurrent,
                    progress = progressByBookId[book.id] ?: 0f,
                    showPathHint = book.title in duplicateTitles,
                    onClick = onOpenBook,
                    onMarkState = onMarkState,
                    onRequestDelete = onRequestDelete,
                )
            }
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = sidePadding, end = sidePadding, top = 8.dp, bottom = 112.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(books, key = { _, b -> b.id }, contentType = { _, _ -> "book-card" }) { idx, book ->
            val isCurrent = if (activeBookId != 0L) book.id == activeBookId else idx == 0 && book.state == BookState.STARTED
            BookGridCard(
                book = book,
                highlighted = isCurrent,
                progress = progressByBookId[book.id] ?: 0f,
                showPathHint = book.title in duplicateTitles,
                onClick = onOpenBook,
                onMarkState = onMarkState,
                onRequestDelete = onRequestDelete,
            )
        }
    }
}

/**
 * Onyx Chapters **Media Row**:
 * 132×74 16:9 poster with duration badge, bold title, uppercase/tracked author, meta line,
 * optional Pill Tag ("在听") ONLY on the highlighted #17171A row. Zero dividers.
 */
@Composable
private fun OnyxMediaRow(
    book: BookEntity,
    highlighted: Boolean,
    progress: Float,
    showPathHint: Boolean,
    onClick: (BookEntity) -> Unit,
    onMarkState: (BookEntity, BookState) -> Unit,
    onRequestDelete: (BookEntity) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val rowBg = if (highlighted) OnyxTokens.Sheet else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnyxTokens.RadiusRow))
            .background(rowBg)
            .combinedClickable(
                onClickLabel = "打开",
                onLongClickLabel = "更多操作",
                onClick = { onClick(book) },
                onLongClick = { menuOpen = true },
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnyxPoster(
            coverUri = book.coverUri,
            title = book.title,
            seed = book.id,
            badge = TimeFormat.format(book.totalDurationMs),
            radius = OnyxTokens.RadiusThumb,
            modifier = Modifier.size(width = 132.dp, height = 74.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                book.title,
                color = if (book.state == BookState.NEW && !highlighted) OnyxTokens.Ink2 else OnyxTokens.Ink,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 20.sp,
            )
            if (book.author.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    book.author,
                    color = OnyxTokens.Ink2,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (highlighted) {
                    OnyxPillTag(if (book.state == BookState.FINISHED) "已听完" else "在听")
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    if (showPathHint) pathHint(book) else "${book.fileCount} 集 · ${stateLabel(book.state)}",
                    color = OnyxTokens.Ink3,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (book.state == BookState.STARTED) {
                Spacer(Modifier.height(7.dp))
                NotchedRail(
                    progress = progress,
                    segments = 5,
                    height = OnyxTokens.RailMiniHeight,
                    gap = OnyxTokens.RailMiniGap,
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Box {
            if (book.state == BookState.FINISHED && !highlighted) {
                Box(
                    modifier = Modifier
                        .size(OnyxTokens.StatusDisc)
                        .clip(CircleShape)
                        .background(OnyxTokens.White)
                        .clickable { menuOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Check, "已听完", tint = OnyxTokens.OnWhite, modifier = Modifier.size(16.dp))
                }
            } else {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, "更多操作", tint = OnyxTokens.Lift, modifier = Modifier.size(20.dp))
                }
            }
            BookMenu(menuOpen, { menuOpen = false }, book, onMarkState, onRequestDelete)
        }
    }
}

@Composable
private fun BookGridCard(
    book: BookEntity,
    highlighted: Boolean,
    progress: Float,
    showPathHint: Boolean,
    onClick: (BookEntity) -> Unit,
    onMarkState: (BookEntity, BookState) -> Unit,
    onRequestDelete: (BookEntity) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnyxTokens.RadiusRow))
            .background(if (highlighted) OnyxTokens.Sheet else Color.Transparent)
            .combinedClickable(
                onClickLabel = "打开",
                onLongClickLabel = "更多操作",
                onClick = { onClick(book) },
                onLongClick = { menuOpen = true },
            )
            .padding(10.dp),
    ) {
        OnyxPoster(
            coverUri = book.coverUri,
            title = book.title,
            seed = book.id,
            badge = TimeFormat.format(book.totalDurationMs),
            radius = OnyxTokens.RadiusThumb,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                book.title,
                color = OnyxTokens.Ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.MoreVert, "更多操作", tint = OnyxTokens.Lift, modifier = Modifier.size(18.dp))
                }
                BookMenu(menuOpen, { menuOpen = false }, book, onMarkState, onRequestDelete)
            }
        }
        Text(
            if (showPathHint) pathHint(book) else "${book.author.ifBlank { "本地有声书" }} · ${book.fileCount} 集",
            color = OnyxTokens.Ink3,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (book.state == BookState.STARTED) {
            Spacer(Modifier.height(8.dp))
            NotchedRail(
                progress = progress,
                segments = 5,
                height = OnyxTokens.RailMiniHeight,
                gap = OnyxTokens.RailMiniGap,
            )
        }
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
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = dismiss,
        containerColor = OnyxTokens.Sheet,
    ) {
        DropdownMenuItem(
            text = { Text("标记为未开始", color = OnyxTokens.Ink) },
            enabled = book.state != BookState.NEW,
            onClick = { dismiss(); onMarkState(book, BookState.NEW) },
        )
        DropdownMenuItem(
            text = { Text("标记为在听", color = OnyxTokens.Ink) },
            enabled = book.state != BookState.STARTED,
            onClick = { dismiss(); onMarkState(book, BookState.STARTED) },
        )
        DropdownMenuItem(
            text = { Text("标记为已听完", color = OnyxTokens.Ink) },
            enabled = book.state != BookState.FINISHED,
            leadingIcon = { Icon(Icons.Rounded.CheckCircle, null, tint = OnyxTokens.White) },
            onClick = { dismiss(); onMarkState(book, BookState.FINISHED) },
        )
        DropdownMenuItem(
            text = { Text("从书库移除", color = OnyxTokens.Ink2) },
            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = OnyxTokens.Ink2) },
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
    val progress = if (state.totalFiles > 0) (state.processedFiles.toFloat() / state.totalFiles).coerceIn(0f, 1f) else 0.15f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = sidePadding, vertical = 20.dp),
    ) {
        NotchedRail(progress = progress, segments = 7)
        Spacer(Modifier.height(14.dp))
        Text(
            phaseLabel(state.phase),
            color = OnyxTokens.Ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            scanDetailText(state),
            color = OnyxTokens.Ink3,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OnyxPoster(
            coverUri = null,
            title = "声阅",
            seed = 1L,
            radius = OnyxTokens.RadiusStage,
            modifier = Modifier.size(width = 220.dp, height = 124.dp),
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "建立你的有声书库",
            color = OnyxTokens.Ink,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "选择一个存放有声书的根文件夹。每本书放在独立子文件夹中，支持 mp3、m4a、m4b、flac、opus 等格式。",
            color = OnyxTokens.Ink3,
            fontSize = 13.5.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp),
        )
        Spacer(Modifier.height(24.dp))
        OnyxCapsuleButton(
            text = "选择书库文件夹",
            onClick = onImport,
            leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
        )
    }
}

@Composable
private fun NoBooksFoundState(onOpenImport: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
            Text(
                "这个文件夹里没有找到有声书",
                color = OnyxTokens.Ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "每本书应放在独立子文件夹中，文件夹里需要有 mp3、m4a、m4b、flac 或 opus 文件。",
                color = OnyxTokens.Ink3,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            OnyxCapsuleButton(text = "重新选择文件夹", onClick = onOpenImport)
        }
    }
}

@Composable
private fun NoResultState(query: String, onClear: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "没有找到「$query」",
                color = OnyxTokens.Ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            OnyxCapsuleButton(text = "清空搜索", onClick = onClear, primary = false)
        }
    }
}

/** Kept for compatibility with PlayerScreen / external callers. */
@Composable
fun Cover(coverUri: String?, title: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(OnyxTokens.RadiusThumb)
    Box(
        modifier = modifier
            .clip(shape)
            .clipToBounds()
            .background(OnyxTokens.Key),
        contentAlignment = Alignment.Center,
    ) {
        if (coverUri != null) {
            AsyncImage(
                model = coverUri,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .clipToBounds(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_book_cover),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.72f),
                tint = OnyxTokens.Ink3,
            )
        }
    }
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
