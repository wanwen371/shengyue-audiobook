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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.shengyue.audiobook.R
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookState
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.util.TimeFormat
import kotlinx.coroutines.flow.StateFlow

/** 书库内容最大宽度（视觉规范 §3）：平板上不让 3 列卡片拉到整屏宽。 */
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
    // 用 rememberSaveable：关键词存在 ViewModel 里、能扛过配置变更，而 searchVisible 只写在
    // remember 里，旋转屏幕后会归零。两者不同步的结果是——列表仍被关键词过滤，界面上却没有
    // 搜索框可改、可清，用户只会看到「书凭空少了一半」。
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    // 兜底：只要 ViewModel 里还留着过滤词，就把搜索框露出来（覆盖 Activity 重建、返回栈恢复等路径）。
    val showSearch = searchVisible || state.query.isNotBlank()
    // 删除是破坏性操作，先落到这个变量上再弹二次确认（视觉规范 §8）。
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
                        // 收起搜索框时必须清空关键词：否则过滤仍然生效，而界面上没有任何提示，
                        // 用户会以为书丢了。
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

                // 内容整体限宽并居中，平板横屏不再把列表拉到 1280dp 宽。
                // 顺序不能反：widthIn 必须在外层先夹住 maxWidth，fillMaxSize 才会填到 1200dp 而不是整屏。
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = LibraryMaxWidth).fillMaxSize()) {
                        when {
                            // 首帧：Room/DataStore 还没发射过，先留白，避免「建立你的有声书库」闪一下。
                            !state.loaded -> Unit

                            // 完全没有书库：只给引导，不显示页签（没书可筛）。
                            state.roots.isEmpty() && state.totalBooks == 0 && !state.scanning ->
                                EmptyLibrary(onImport = onOpenImport)

                            else -> {
                                LibraryTabs(
                                    selected = state.tab,
                                    onTab = onTab,
                                    modifier = Modifier.padding(horizontal = sidePadding),
                                )
                                when {
                                    // 导入进行中：列表先藏起来（扫描分批写库会让列表不停跳动），
                                    // 给出明确的「正在扫描」状态，而不是「这个分类还没有书」。
                                    state.scanning -> ScanningState(importStateFlow, sidePadding)

                                    // 根目录已配置但一本都没扫到：和「页签为空」是两件事，文案要分开。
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
    sidePadding: androidx.compose.ui.unit.Dp,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = sidePadding, end = sidePadding, top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("声阅", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
            Text(
                // 用过滤前的总数：搜索时标题不该变成「3 本书」。
                if (totalBooks > 0) "$totalBooks 本书 · 私人听书室" else "把书架装进口袋",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onToggleSearch) {
            Icon(if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search, if (showSearch) "关闭搜索" else "搜索")
        }
        TextButton(onClick = onImport, modifier = Modifier.minimumInteractiveComponentSize()) {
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
        // 规范 §6：搜索框底色用 surfaceContainerHigh。surfaceVariant 与页面底色只差 1.05:1，等于看不见。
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
        // 发丝线一律用 outlineVariant（规范 §1/§6），不要拿 outline 调 alpha。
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
    sidePadding: androidx.compose.ui.unit.Dp,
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
            contentPadding = PaddingValues(start = sidePadding, end = sidePadding, top = 8.dp, bottom = 24.dp),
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
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = sidePadding, end = sidePadding, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        // 卡片之间用发丝线分隔（规范 §6）；2dp 只允许出现在发丝线宽和进度条高度上。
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
    }
}

/**
 * 列表行（< 768dp）。
 *
 * 命中区拆成两块：左侧信息区整体可点，右侧「更多」是兄弟节点。
 * 之前父 Row 整体 combinedClickable 包着 IconButton，一是 TalkBack 会把整行合并成一个节点，
 * 更多按钮无法单独聚焦（踩坑记录「mixed 语义」），二是按钮外沿的内边距会落到父级命中区上，
 * 点「更多」的边角会顺带打开这本书。
 */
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
        // 规范 §6：行高 ≥ 96dp（72dp 内容 + 上下各 12dp）。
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
            Spacer(Modifier.width(16.dp))
            Cover(book.coverUri, book.title, Modifier.size(width = 54.dp, height = 72.dp))
            Spacer(Modifier.width(16.dp))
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
                    // 同名文件夹会生成两本一模一样的书（README 已知限制），补一条路径才好区分。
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
                // 上内边距放进可点区内部：放在外层会变成一条点不动的死区，
                // 用户点在卡片上沿会「没反应」。
                .combinedClickable(
                    onClickLabel = "打开",
                    onLongClickLabel = "更多操作",
                    onClick = { onClick(book) },
                    onLongClick = { menuOpen = true },
                )
                .padding(top = 12.dp),
        ) {
            Box {
                // 圆角由 Cover 内部统一 clip(6dp)，外层不再重复 clip——规范 §4 禁止双圆角。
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
        // 状态行（含「更多」）在可点区之外：整张卡片可点，但更多按钮的命中区不和它重叠。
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
        // 当前状态的项置灰：原来三项都可点，点中「标记为未开始」而这本书本来就是未开始时，
        // 菜单关闭、界面毫无变化，用户无法判断是点击没生效还是本来就是这个状态。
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
            // 只发起确认请求，真正删除在确认对话框里执行（规范 §8 二次确认）。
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

/**
 * 书库区域的「扫描中」占位。
 *
 * 自己订阅 importState，而不是让 LibraryScreen 把进度当参数传下来：
 * 进度每 250ms 变一次，参数化会让整页（含列表）跟着重组。
 */
@Composable
private fun ScanningState(flow: StateFlow<ImportUiState>, sidePadding: androidx.compose.ui.unit.Dp) {
    val state by flow.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(horizontal = sidePadding, vertical = 16.dp)) {
        // 与导入弹窗保持一致：文件总数未知（DISCOVERING）时用 indeterminate，
        // 免得画出一条永远停在 0% 的假进度条。
        // 轨道色显式给 outlineVariant：M3 默认轨道是 surfaceVariant，压在页面底色 #F5F6F2
        // 上只有 1.06:1，等于画了一条看不见的轨道，进度条只剩下一根不知道走到哪的绿线。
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

/** 列表里的进度条：统一语义标签，TalkBack 不会只读出一个无名的进度条。 */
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
        // 轨道色统一用 outlineVariant：同一个元素的轨道不能在列表/网格两个断点下换颜色。
        // 原先列表传 surfaceVariant（#EDF1EC）压在页面底色 #F5F6F2 上只有 1.06:1，
        // 轨道几乎看不见，进度条退化成一根无参照的绿线——和规范 §6 里「搜索框底 1.05:1 等于不可见」
        // 是同一类错误。
        trackColor = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    Column(
        // 之前是 width(420.dp)：360dp 的小屏上直接横向溢出，文案被裁掉一半。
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
                    // RTL 支持（视觉规范 §9）：LibraryBooks 有 AutoMirrored 版本，
                    // 直接用 Rounded 版在阿拉伯语等 RTL 语言下书脊方向是反的。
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
            // 居中的空态里，多行正文必须一起居中：默认靠左排会在 360dp 屏 / 200% 字体换行后
            // 出现「标题居中、正文靠左」的错位。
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

/** 有根目录但一本都没扫到：提示可能是根目录选错了，并给重新扫描的出口。 */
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

/** 有根目录但当前页签为空：文案要和「完全没有书库」区分开。 */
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

/** 搜索无结果：必须和「分类为空」区分，并给出清空搜索的出口。 */
@Composable
private fun NoResultState(query: String, onClear: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "没有找到「$query」",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // 关键词可能很长（用户粘一整段进来），必须让它在居中的容器里居中换行。
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onClear, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("清空搜索")
            }
        }
    }
}

/**
 * 书籍封面。
 *
 * [title] 保留在签名里是为了不破坏播放器那边的调用点；但**不再**把它写进 contentDescription。
 * 封面是纯装饰：同一行/同一卡片里已经有一行书名 Text 会被 TalkBack 朗读，
 * 这里再挂一次书名，读屏会把每本书读两遍（规范 §8「纯装饰的封面 contentDescription = null」）。
 */
@Composable
fun Cover(coverUri: String?, title: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (coverUri != null) {
            // 装饰性封面：书名已经由同一行的 Text 朗读，这里再读一遍等于重复播报（规范 §8）。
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

@Composable
private fun MiniPlayer(playerState: PlayerUiState, onOpen: () -> Unit, onPlayPause: () -> Unit) {
    // 背景必须铺到屏幕最底部，否则导航条那 24dp 会露出页面底色，看起来像"没有贴底"。
    // 所以 navigationBarsPadding 只加在内容上（Column），不加在 Surface 上：
    // 加在 Surface 上会让整个面板被向上推，底部反而空出一条。
    // 阴影/底色按视觉规范 §5 分级：层级 1 是「y=2 / blur=8 / 6% 黑」，对应 2dp 高度，
    // 原先写 8dp 是规范值的四倍，面板在浅色页面上压出一圈明显的脏边。
    // 暗色模式不使用黑色阴影（黑底上等同无效），规范要求改用 surfaceContainerHigh 底色
    // + 1dp outlineVariant 描边，否则 #151D19 的迷你播放器与 #0E1412 的页面几乎贴在一起，
    // 用户看不出底部还有一条可点的播放条。
    // 用背景色亮度判断明暗，而不是 isSystemInDarkTheme()：主题可以被设置项强制成浅色/深色，
    // 系统值在这里不代表实际生效的配色。
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        color = if (dark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
        shadowElevation = if (dark) 0.dp else 2.dp,
        border = if (dark) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.navigationBarsPadding()) {
            LinearProgressIndicator(
                progress = {
                    if (playerState.durationMs > 0) (playerState.positionMs.toFloat() / playerState.durationMs).coerceIn(0f, 1f) else 0f
                },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                // 同 BookProgressBar：白色面板上的 surfaceVariant 轨道（#EDF1EC）不可见。
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
            // 父 Row 不再整体 clickable：否则 IconButton 外侧的内边距命中区会落到父级，
            // 被判定为“打开播放器”，而 PlayerViewModel 自动起播会立刻改变播放状态。
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 只有左侧信息区（封面/书名/文件名）可点开播放器。
                Row(
                    modifier = Modifier.weight(1f).clickable(onClickLabel = "打开播放器", onClick = onOpen).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 必须传真实封面：原来硬编码 null，迷你播放器永远显示占位书图标
                    // （台账 B-22「播放条不显示封面」）。coverUri 由 PlayerController 从
                    // MediaMetadata.artworkUri 透传过来。
                    Cover(playerState.coverUri, playerState.bookTitle.ifBlank { "书" }, Modifier.size(width = 36.dp, height = 48.dp))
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
                        // 规范 §8：播放/暂停的 contentDescription 必须随状态变化。
                        if (playerState.playing) "暂停" else "播放",
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }
    }
}

/**
 * 状态色（书脊 + 状态文字共用一套，保证「颜色」这条通道在两个位置一致）。
 *
 * 全部取自主题，不硬编码色值：黄铜=未开始、松绿=在听、灰绿=已读完。
 *
 * 为什么用 `secondary`（#8A5A1E，5.9:1）而不是设计稿里的亮黄铜 #B07D32：
 * 亮黄铜在浅色底上只有 3.32:1，规范 §1 明确它「只能用于图形，不承载文字信息」。
 * 书脊是纯图形，两种都合法；但状态文字必须是 #8A5A1E。
 * 让书脊和文字用同一个色值，用户看到的「黄铜」才不会一个深一个浅。
 *
 * 灰绿 #5F6B65 与松绿 #1F5A4B 色相接近，色盲用户无法只靠这条 4dp 竖条区分「在听 / 已听完」，
 * 所以列表和卡片**同时**输出状态文字（未开始/在听/已听完）——颜色只是辅助通道，不是唯一通道。
 */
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

/**
 * 同名书的路径副标题。
 *
 * book.uri 形如 `content://…/tree/primary%3AMusic/document/primary%3AMusic%2FBooks%2FBook%200`，
 * 解码后取 document 段，去掉最后一段（书名本身）就是父路径。
 */
private fun pathHint(book: BookEntity): String {
    val decoded = runCatching { Uri.decode(book.uri) }.getOrDefault(book.uri)
    val path = decoded.substringAfterLast("/document/").substringAfterLast(':')
    val parent = path.substringBeforeLast('/', "")
    return "同名 · ${parent.ifBlank { book.folderName }}"
}

/**
 * 整本书的收听进度。
 *
 * 原实现是 `(index + positionMs / totalDurationMs) / fileCount`。
 * 问题在第二项：文件内位置被**整本书**的时长归一化，得到的结果又被外层除以 fileCount，
 * 等于把「当前文件内的比例」缩小了 fileCount 倍。
 * 10 个文件的书写到第 1 个文件的一半时，原式给出 0.5%，正确值是 5%。
 *
 * 正确形式：`index / fileCount + positionMs / totalDurationMs`。
 * 推导：文件内比例 = positionMs / (totalDurationMs / fileCount)，
 * 整书进度 = (index + 文件内比例) / fileCount，展开后第二项恰好化简成 positionMs / totalDurationMs。
 * 验证（fileCount=10）：第 1 个文件一半 → 0/10 + 0.05 = 5%；
 * 第 5 个文件一半 → 4/10 + 0.05 = 45%，与直觉一致。
 */
private fun bookProgress(book: BookEntity): Float {
    if (book.totalDurationMs <= 0 || book.fileCount <= 0) return 0f
    val perFile = book.currentFileIndex.toFloat() / book.fileCount
    val withinFile = book.currentPositionMs.toFloat() / book.totalDurationMs
    return (perFile + withinFile).coerceIn(0f, 1f)
}

/** 扫描进度的一行摘要，书库占位和导入弹窗共用同一套文案。 */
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
