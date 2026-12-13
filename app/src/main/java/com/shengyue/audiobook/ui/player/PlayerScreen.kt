package com.shengyue.audiobook.ui.player

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shengyue.audiobook.data.db.BookFileEntity
import com.shengyue.audiobook.data.db.BookmarkEntity
import com.shengyue.audiobook.data.db.ChapterEntity
import com.shengyue.audiobook.data.db.CharacterEntity
import com.shengyue.audiobook.playback.PlayerController
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.ui.library.Cover
import com.shengyue.audiobook.util.AudioFormats
import com.shengyue.audiobook.util.SrtParser
import com.shengyue.audiobook.util.SubtitleCue
import com.shengyue.audiobook.util.TimeFormat
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** 松手后等播放器回报新位置的容差：轮询粒度 400ms，留两次采样的余量。 */
private const val SEEK_SETTLE_TOLERANCE_MS = 1_200L

/** 松手后最多压住本地预览值的时长：seek 被拒/缓冲中时不至于让滑块停在错误位置。 */
private const val SEEK_SETTLE_TIMEOUT_MS = 1_500L

/** 播放器大封面边长上限（视觉规范 §6：封面 1:1，最大 360dp）。 */
private val CoverMaxSide = 360.dp

/** 内容最大宽度（视觉规范 §3：书库与播放器 1200dp）。超宽窗口下控制区不能被拉成一整屏。 */
private val ContentMaxWidth = 1200.dp

/**
 * 弹层内滚动区的高度上限。
 *
 * 七个弹层原先都写死 400/380/300/420dp。横屏（约 360dp 高）或 200% 字体下，标题 + 按钮
 * 已占掉大半高度，固定高度会让列表溢出 AlertDialog 可视区，最底部的档位被裁掉、点不到。
 * 这里按弹层实际可用高度收缩，[ratio] 是留给标题与按钮的余量。
 */
@Composable
private fun DialogScrollHeight(fixedMax: Dp, ratio: Float, content: @Composable (Dp) -> Unit) {
    BoxWithConstraints {
        // 约束可能无界（弹层正文放在可滚动的父容器里时 maxHeight 为 Infinity），
        // 无界时直接用固定上限，避免 Infinity * ratio 再次得到 Infinity。
        val limit = if (maxHeight.value == Float.POSITIVE_INFINITY) fixedMax else minOf(fixedMax, maxHeight * ratio)
        content(limit)
    }
}

/**
 * 倍速统一两位小数。
 *
 * 之前 Chip 用 `%.2fx`（1.00x）而速度弹层的预设按钮用 Float 默认字符串（1.0x），
 * 同一屏幕上并存两种写法。统一到本函数，顺带把 0.75 → 0.75x、3 → 3.00x 固定下来。
 */
private fun formatSpeed(speed: Float): String = String.format(Locale.ROOT, "%.2fx", speed)

/**
 * 睡眠定时 Chip 文案。
 *
 * 原来只有一个「定时中」，用户开了 60 分钟定时后完全不知道还剩多久。
 * 这里按 [PlayerUiState.sleepEndAt] 的三种取值分别处理：
 *  - 0：未开启；
 *  - -1：END_OF_FILE_SENTINEL，「本集播完」型定时，没有墙钟截止时刻；
 *  - >0：墙钟截止时刻，换算成剩余分钟（位置每 400ms 刷新，倒计时自然跟着走）。
 */
private fun sleepChipLabel(sleepEndAt: Long): String = when {
    sleepEndAt == 0L -> "定时"
    sleepEndAt < 0L -> "本集后停"
    else -> {
        val remainingMinutes = (sleepEndAt - System.currentTimeMillis()) / 60_000L
        when {
            remainingMinutes <= 0L -> "本集后停"
            else -> "剩 $remainingMinutes 分"
        }
    }
}

/**
 * 播放回调集合。
 *
 * 为什么要打包 + `@Immutable` + `remember(player)`：
 * 这些 lambda 都捕获了 `PlayerController`（普通类，Compose 判定为 unstable），
 * 直接以 13 个参数往下传时，每次重组都会重建全部 lambda，子 Composable 的入参
 * 永远"变了"，跳过重组失效——拆分本身也就白拆。用 remember 固定成同一实例后，
 * 未变化的子树才能真正跳过重组。
 */
@Immutable
private class PlayerActions(
    val seek: (Long) -> Unit,
    val playPause: () -> Unit,
    val rewind: () -> Unit,
    val forward: () -> Unit,
    val previous: () -> Unit,
    val next: () -> Unit,
    val speed: () -> Unit,
    val sleep: () -> Unit,
    val bookmarks: () -> Unit,
    val chapters: () -> Unit,
    val equalizer: () -> Unit,
    val characters: () -> Unit,
    val subtitles: () -> Unit,
)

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
    // 弹层开关与「字幕开关」用 rememberSaveable：旋转屏幕（配置变更）后不丢。
    // 之前全部是 remember，转屏后正在编辑的书签/人物文字会被清空，字幕开关被重置回默认值。
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    var showSleep by rememberSaveable { mutableStateOf(false) }
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var showBookmarks by rememberSaveable { mutableStateOf(false) }
    var showCharacters by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var showAddBookmark by rememberSaveable { mutableStateOf(false) }
    var showSubtitles by rememberSaveable { mutableStateOf(true) }
    var showToolsSheet by rememberSaveable { mutableStateOf(false) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val book = state.book
    val hasManualCover = book?.coverUri?.contains("/covers/book_") == true
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::setCover)
    }
    val pickCover = { coverPicker.launch(arrayOf("image/*")) }
    // 进度条必须按「当前文件」的时长算比例，不能用整本书的总时长：
    // 一本 30 集的书用总时长做分母，滑块永远停在 3% 左右，看起来像坏了。
    // 优先级：播放器上报（prepare 后最准）→ 导入时记下的本文件时长 → 单文件书的总时长。
    val currentFileDuration = state.files.getOrNull(playerState.fileIndex)?.durationMs ?: 0L
    val duration = playerState.durationMs.takeIf { it > 0 }
        ?: currentFileDuration.takeIf { it > 0 }
        ?: book?.totalDurationMs?.takeIf { state.files.size <= 1 }
        ?: 0L

    // 章节表必须先剔除越界行。重扫后文件数可能变少（删掉了某一集），chapters 里仍留着
    // 指向已不存在文件的 fileIndex；章节弹层点下去 seekToItem 会把越界集号静默夹到最后一集，
    // 表现为「点第 30 章跳到了第 10 集」。文件表还没加载完（空）时不能过滤，否则章节全被隐藏。
    val chapters = remember(state.chapters, state.files.size) {
        visibleChapters(state.chapters, state.files.size)
    }
    // 章节先按文件过滤，再找「最后一个已经开始」的章节。
    // 原来直接在整个章节表上用 firstOrNull{ startMs <= position }，同一文件有多章（CUE）时
    // 永远返回第一章，章节标题不会随播放推进。
    val fileChapters = remember(chapters, playerState.fileIndex) {
        chapters.filter { it.fileIndex == playerState.fileIndex }
    }
    val currentChapter = fileChapters.lastOrNull { it.startMs <= playerState.positionMs }
        ?: fileChapters.firstOrNull()

    val currentCue = if (showSubtitles) SrtParser.cueAt(state.subtitles, playerState.positionMs) else null
    // 「确认加载完且没有 cue」才判定为无字幕，避免加载过程中把按钮闪成"无字幕"。
    // 无字幕的提示放在 Chip 上而不是常驻面板里：绝大多数书没有 .srt，
    // 常驻一个灰色空面板会把播放页撑长、也违背"不为了好看而加东西"的约束。
    val subtitleMissing = showSubtitles && state.subtitlesLoaded && state.subtitles.isEmpty()

    val statusMessage = when {
        !playerState.connected -> "正在连接播放服务…"
        book != null && state.files.isEmpty() -> "没有可播放的音频文件"
        else -> null
    }

    // 回调只依赖 player 与几个 setter，用 player 做 key 固定下来：
    // 否则每 400ms 重组都会重建 13 个 lambda，下游子 Composable 永远无法跳过重组。
    val actions = remember(player, viewModel) {
        PlayerActions(
            seek = { player.seekTo(it) },
            playPause = { player.playPause() },
            rewind = { player.rewind(15_000) },
            forward = { player.forward(30_000) },
            previous = { player.previous() },
            next = { player.next() },
            speed = { showSpeed = true },
            sleep = { showSleep = true },
            bookmarks = { showBookmarks = true },
            chapters = { showChapters = true },
            equalizer = { showEqualizer = true },
            characters = { showCharacters = true },
            subtitles = { showSubtitles = !showSubtitles },
        )
    }

    // edge-to-edge：根布局必须 safeDrawingPadding，否则状态栏压返回键、手势条压底栏（视觉规范 §6）
    //
    // 必须显式提供 LocalContentColor：这个页面的根节点是 Box 而不是 Surface/Scaffold，
    // 而只有 Surface 会按容器色推导 ContentColor。缺了它，所有没有显式写 color 的 Text
    // 会落到 LocalContentColor 的默认值 Color.Black —— 浅色主题下黑字配浅底看不出问题，
    // 深色主题下就是黑字配黑底（书名、时间、章节名几乎不可见），属于真实的对比度缺陷。
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        ) {
        val wide = maxWidth >= 768.dp && maxHeight >= 560.dp
        // 视觉规范 §3 的 gutter 断点：<768 → 20dp，768–1024 → 32dp，>1024 → 48dp
        val gutter = when {
            maxWidth > 1024.dp -> 48.dp
            maxWidth >= 768.dp -> 32.dp
            else -> 20.dp
        }
        // 宽屏左右两栏权重 0.9 : 1.1，扣掉两侧 gutter 和 48dp 栏间距后左栏约占 45%
        val wideCoverSide = minOf((maxWidth - gutter * 2 - 48.dp) * 0.45f, CoverMaxSide)
        val compactCoverSide = minOf((maxWidth - gutter * 2) * 0.54f, maxHeight * 0.29f, 220.dp).coerceAtLeast(144.dp)

        // 视觉规范 §3：播放器内容最大 1200dp 并居中。不限制时超宽窗口（桌面模式/折叠屏展开）
        // 会把控制区拉满整屏，时间标签被推到屏幕两端。
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxHeight().widthIn(max = ContentMaxWidth).fillMaxWidth()) {
            PlayerTopBar(
                gutter = gutter,
                title = book?.title.orEmpty(),
                onBack = onBack,
                onAddBookmark = { showAddBookmark = true },
                menuOpen = menuOpen,
                onMenuToggle = { menuOpen = !menuOpen },
                onMenuDismiss = { menuOpen = false },
                showCoverAction = !hasManualCover,
                onPickCover = { menuOpen = false; pickCover() },
                onMarkFinished = { viewModel.markFinished(); menuOpen = false },
                onOpenSettings = { onOpenSettings(); menuOpen = false },
            )
            if (wide) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = gutter, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(0.9f), horizontalAlignment = Alignment.CenterHorizontally) {
                        PlayerCover(book?.coverUri, book?.title.orEmpty(), Modifier.size(wideCoverSide), onClick = if (hasManualCover) null else pickCover)
                        Spacer(Modifier.height(16.dp))
                        AcousticWaveform(playing = playerState.playing)
                    }
                    PlayerControls(
                        // 高度不够（如 200% 字体缩放）时右栏可滚动，避免底部 Chip 被裁掉
                        modifier = Modifier.weight(1.1f).verticalScroll(rememberScrollState()),
                        bookTitle = book?.title.orEmpty(),
                        author = book?.author.orEmpty(),
                        chapter = currentChapter?.let { chapterDisplayTitle(it.title) } ?: playerState.title,
                        playerState = playerState,
                        duration = duration,
                        bookmarkCount = state.bookmarks.size,
                        currentCue = currentCue,
                        subtitleMissing = subtitleMissing,
                        statusMessage = statusMessage,
                        playError = playerState.error,
                        subtitlesOn = showSubtitles,
                        compact = false,
                        onOpenTools = { showToolsSheet = true },
                        actions = actions,
                    )
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(4.dp))
                    PlayerCover(book?.coverUri, book?.title.orEmpty(), Modifier.size(compactCoverSide), onClick = if (hasManualCover) null else pickCover)
                    Spacer(Modifier.height(10.dp))
                    AcousticWaveform(playing = playerState.playing)
                    Spacer(Modifier.height(10.dp))
                    PlayerControls(
                        modifier = Modifier.fillMaxWidth(),
                        bookTitle = book?.title.orEmpty(),
                        author = book?.author.orEmpty(),
                        chapter = currentChapter?.let { chapterDisplayTitle(it.title) } ?: playerState.title,
                        playerState = playerState,
                        duration = duration,
                        bookmarkCount = state.bookmarks.size,
                        currentCue = currentCue,
                        subtitleMissing = subtitleMissing,
                        statusMessage = statusMessage,
                        playError = playerState.error,
                        subtitlesOn = showSubtitles,
                        compact = true,
                        onOpenTools = { showToolsSheet = true },
                        actions = actions,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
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
            defaultMinutes = state.sleepMinutes,
            onDismiss = { showSleep = false },
            onSelect = { minutes, endOfFile -> player.setSleepTimer(minutes, endOfFile); showSleep = false },
            onStop = { player.stopSleepTimer(); showSleep = false },
        )
    }
    if (showChapters) {
        ChaptersDialog(
            chapters = chapters,
            currentFile = playerState.fileIndex,
            positionMs = playerState.positionMs,
            files = state.files,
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
    if (showToolsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showToolsSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "声学与辅助",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                ToolSheetRow(
                    icon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(20.dp)) },
                    title = "均衡器与音量增强",
                    subtitle = "5 段频率调节",
                    onClick = { showToolsSheet = false; actions.equalizer() },
                )
                ToolSheetRow(
                    icon = { Icon(Icons.Rounded.Groups, null, Modifier.size(20.dp)) },
                    title = "人物表",
                    subtitle = "记录书中的角色与关系",
                    onClick = { showToolsSheet = false; actions.characters() },
                )
                ToolSheetRow(
                    icon = { Icon(Icons.Rounded.Subtitles, null, Modifier.size(20.dp)) },
                    title = "字幕与文稿",
                    subtitle = when {
                        !showSubtitles -> "已关闭 · 点击开启"
                        subtitleMissing -> "当前音频暂无内嵌或同名字幕"
                        else -> "已开启 · 随播放同步显示"
                    },
                    onClick = { actions.subtitles() },
                )
            }
        }
    }
}

/**
 * 播放器封面：装饰性图片，书名已由下方标题朗读，所以清空语义避免 TalkBack 重复播报（视觉规范 §8）。
 * 圆角只用 6dp——Cover 内部已经 clip 了 6dp，外层再套 10dp 会出现规范 §4 禁止的「双圆角」。
 * 阴影颜色按规范 §5 的 cover 档 rgba(0,0,0,.22)：默认 M3 阴影带色调，在冷纸底上会发灰。
 *
 * 入参只取 String：BookEntity 定义在 data 包、未标 @Immutable，Compose 会把它当 unstable，
 * 直接传实体会让这个 Composable 完全无法跳过重组（每 400ms 重绘一次封面）。
 */
@Composable
private fun PlayerCover(coverUri: String?, title: String, modifier: Modifier, onClick: (() -> Unit)?) {
    val shadowColor = Color.Black.copy(alpha = 0.22f)
    val baseModifier = modifier.shadow(
        elevation = 20.dp,
        shape = RoundedCornerShape(6.dp),
        ambientColor = shadowColor,
        spotColor = shadowColor,
    )
    Cover(
        coverUri = coverUri,
        title = title,
        modifier = (if (onClick != null) baseModifier.clickable(onClickLabel = "更换封面", onClick = onClick) else baseModifier)
            .clearAndSetSemantics { },
    )
}

@Composable
private fun PlayerTopBar(
    gutter: Dp,
    title: String,
    onBack: () -> Unit,
    onAddBookmark: () -> Unit,
    menuOpen: Boolean,
    onMenuToggle: () -> Unit,
    onMenuDismiss: () -> Unit,
    showCoverAction: Boolean,
    onPickCover: () -> Unit,
    onMarkFinished: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        // gutter 与正文同源：原来这里写死 16dp，≥768dp 时返回箭头与封面左沿会差 12–32dp
        Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            // RTL 支持：返回箭头用 AutoMirrored（视觉规范 §9）
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回")
        }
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
            // onDismiss 必须显式置 false：原来的 onMenuToggle 在"已经关闭"时会把菜单重新打开
            DropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
                if (showCoverAction) {
                    DropdownMenuItem(
                        text = { Text("设置封面") },
                        leadingIcon = { Icon(Icons.Rounded.Image, null) },
                        onClick = onPickCover,
                    )
                }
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

/**
 * 播放控制区。
 *
 * 拆成 Header / Progress / Transport / QuickActions / Subtitle 几个子 Composable，
 * 是为了把 400ms 的进度刷新限制在 ProgressSection：父级重组时其余子树的入参没有变化，
 * Compose 会跳过它们的重组与测量（原来整块控制区每个 tick 都重组一遍）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerControls(
    modifier: Modifier,
    bookTitle: String,
    author: String,
    chapter: String,
    playerState: PlayerUiState,
    duration: Long,
    bookmarkCount: Int,
    currentCue: SubtitleCue?,
    subtitleMissing: Boolean,
    statusMessage: String?,
    playError: String?,
    subtitlesOn: Boolean,
    compact: Boolean,
    onOpenTools: () -> Unit,
    actions: PlayerActions,
) {
    // 只看连接状态：playBook 之前 itemCount 短暂为 0，用 itemCount 判断会让按钮闪一下变灰。
    // 未加载时点播放键本身是空操作（PlayPauseAction 对空队列直接返回），不会出错。
    val canControl = playerState.connected
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PlayerHeader(bookTitle = bookTitle, author = author, chapter = chapter, compact = compact)
        if (statusMessage != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                statusMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        // 播放错误条：文件被删/权限失效/解码失败时 ExoPlayer 只会停下，此前界面毫无反馈，
        // 用户以为「点了没反应」，只能反复重试。这里用 errorContainer 底色 + 错误色文字，
        // 同时把整条设为 liveRegion，读屏用户也能立刻知道失败原因。
        if (!playError.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    playError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
        }
        Spacer(Modifier.height(if (compact) 10.dp else 24.dp))
        ProgressSection(
            positionMs = playerState.positionMs,
            durationMs = duration,
            enabled = canControl && duration > 0,
            onSeek = actions.seek,
        )
        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        TransportRow(
            playing = playerState.playing,
            enabled = canControl,
            compact = compact,
            onPlayPause = actions.playPause,
            onRewind = actions.rewind,
            onForward = actions.forward,
            onPrev = actions.previous,
            onNext = actions.next,
        )
        Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
        QuickActionsRow(
            speed = playerState.speed,
            sleepLabel = sleepChipLabel(playerState.sleepEndAt),
            bookmarkCount = bookmarkCount,
            onSpeed = actions.speed,
            onSleep = actions.sleep,
            onBookmarks = actions.bookmarks,
            onChapters = actions.chapters,
            onOpenTools = onOpenTools,
        )
        SubtitlePanel(cueText = currentCue?.text)
    }
}

@Composable
private fun PlayerHeader(bookTitle: String, author: String, chapter: String, compact: Boolean) {
    if (bookTitle.isNotBlank()) {
        Text(
            bookTitle,
            // 视觉规范 §2 把「播放器书名」定为 Title Large（20/28 衬线）。原来用 26sp/34sp，
            // 200% 字体缩放下变成 52/68sp，两行就吃掉半屏。
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (author.isNotBlank()) {
        Spacer(Modifier.height(8.dp))
        Text(
            author,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (chapter.isNotBlank()) {
        Spacer(Modifier.height(4.dp))
        Text(
            chapter,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 进度条。
 *
 * 拖动期间只更新本地预览值，`onValueChangeFinished` 才真正 seek（视觉规范 §6）。
 * 此前「拖到一半跳回去」有两个原因，在这里一并修掉：
 *  1. 拖动中被 400ms 轮询回来的 positionMs 覆盖 → 现在拖动期间显示值只取本地 fraction，
 *     与 playerState 完全解耦。
 *  2. 松手瞬间就把预览值清成 null，而轮询还没回报新位置 → 滑块会闪回旧位置再跳过去。
 *     现在松手后保留 pendingSeek 压住显示值，直到播放器回报的位置追上目标或超时。
 * 预览值用 Float 分数而不是换算回毫秒：长音频（十几小时）用 Long↔Float 往返会被量化，
 * 拖动时能看到滑块轻微抖动。
 */
@Composable
private fun ProgressSection(
    positionMs: Long,
    durationMs: Long,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var pendingSeekMs by remember { mutableStateOf<Long?>(null) }
    val latestPosition by rememberUpdatedState(positionMs)

    // 只以 pendingSeekMs 为 key：位置每 400ms 变化时若参与 key，这个等待会被反复重启、超时永不生效
    LaunchedEffect(pendingSeekMs) {
        val target = pendingSeekMs ?: return@LaunchedEffect
        val deadline = SystemClock.elapsedRealtime() + SEEK_SETTLE_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline &&
            kotlin.math.abs(latestPosition - target) > SEEK_SETTLE_TOLERANCE_MS
        ) {
            delay(100L)
        }
        pendingSeekMs = null
    }

    val durationFraction = if (durationMs > 0) (positionMs.toFloat() / durationMs) else 0f
    val pendingFraction = pendingSeekMs?.let { if (durationMs > 0) it.toFloat() / durationMs else 0f }
    val fraction = (dragFraction ?: pendingFraction ?: durationFraction).coerceIn(0f, 1f)
    val shownPositionMs = if (durationMs > 0) (fraction * durationMs).toLong() else 0L

    Slider(
        value = fraction,
        onValueChange = { dragFraction = it },
        onValueChangeFinished = {
            val target = dragFraction
            dragFraction = null
            if (target != null && durationMs > 0) {
                val targetMs = (target * durationMs).toLong()
                pendingSeekMs = targetMs
                onSeek(targetMs)
            }
        },
        enabled = enabled,
        colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.primary,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        // 语义标签：TalkBack 只念「滑块」时用户不知道这是播放进度
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "播放进度" },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(TimeFormat.format(shownPositionMs), style = MaterialTheme.typography.labelSmall)
        Text(TimeFormat.format(durationMs), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TransportRow(
    playing: Boolean,
    enabled: Boolean,
    compact: Boolean = false,
    onPlayPause: () -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 图标尺寸走视觉规范 §9 的阶梯：feature 32dp / hero play 40dp
        IconButton(onClick = onRewind, enabled = enabled) {
            Icon(Icons.Rounded.FastRewind, "后退 15 秒", Modifier.size(32.dp))
        }
        IconButton(onClick = onPrev, enabled = enabled) {
            Icon(Icons.Rounded.SkipPrevious, "上一文件", Modifier.size(32.dp))
        }
        FilledIconButton(onClick = onPlayPause, enabled = enabled, modifier = Modifier.size(if (compact) 68.dp else 76.dp), shape = CircleShape) {
            Icon(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                // contentDescription 必须随状态变化（视觉规范 §8）
                if (playing) "暂停" else "播放",
                modifier = Modifier.size(if (compact) 36.dp else 40.dp),
            )
        }
        IconButton(onClick = onNext, enabled = enabled) {
            Icon(Icons.Rounded.SkipNext, "下一文件", Modifier.size(32.dp))
        }
        IconButton(onClick = onForward, enabled = enabled) {
            Icon(Icons.Rounded.FastForward, "前进 30 秒", Modifier.size(32.dp))
        }
    }
}

@Composable
private fun AcousticWaveform(playing: Boolean) {
    val heights = listOf(0.45f, 0.75f, 1.0f, 0.6f, 0.9f, 0.55f, 0.7f)
    val transition = rememberInfiniteTransition(label = "waveform")
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(18.dp),
    ) {
        heights.forEachIndexed { idx, peak ->
            val factor by transition.animateFloat(
                initialValue = 0.28f,
                targetValue = peak,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 520 + idx * 90),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar-$idx",
            )
            val ratio = if (playing) factor else 0.25f
            Box(
                Modifier
                    .width(3.dp)
                    .height(16.dp * ratio)
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = if (playing) 0.85f else 0.35f),
                    ),
            )
        }
    }
}

@Composable
private fun QuickActionsRow(
    speed: Float,
    sleepLabel: String,
    bookmarkCount: Int,
    onSpeed: () -> Unit,
    onSleep: () -> Unit,
    onBookmarks: () -> Unit,
    onChapters: () -> Unit,
    onOpenTools: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DockActionTile(
                modifier = Modifier.weight(1f),
                icon = { Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) },
                value = formatSpeed(speed),
                label = "语速",
                onClick = onSpeed,
            )
            DockActionTile(
                modifier = Modifier.weight(1f),
                icon = { Icon(Icons.Rounded.Bedtime, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) },
                value = sleepLabel,
                label = "定时",
                onClick = onSleep,
            )
            DockActionTile(
                modifier = Modifier.weight(1f),
                icon = { Icon(Icons.Rounded.Bookmark, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) },
                value = "$bookmarkCount",
                label = "书签",
                onClick = onBookmarks,
            )
            DockActionTile(
                modifier = Modifier.weight(1f),
                icon = { Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) },
                value = "目录",
                label = "章节",
                onClick = onChapters,
            )
        }
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = onOpenTools,
            modifier = Modifier.defaultMinSize(minHeight = 36.dp),
        ) {
            Text(
                "均衡器 · 人物 · 字幕",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Rounded.KeyboardArrowUp,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DockActionTile(
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    value: String,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.defaultMinSize(minHeight = 54.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            icon()
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ToolSheetRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SubtitlePanel(cueText: String?) {
    // 只在真有字幕时出现：没有 .srt 是常态，常驻空面板会把播放页撑长
    if (cueText.isNullOrBlank()) return
    Spacer(Modifier.height(16.dp))
    Surface(
        // 字幕面板：surfaceContainerHigh + 16dp（视觉规范 §1 分层 / §4 圆角）
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = cueText,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                // 字幕换来换去但读屏不播报，等于字幕对 TalkBack 用户不存在。
                // 用 Polite：等当前播报结束再插入，不会打断书名/按钮的朗读。
                .semantics { liveRegion = LiveRegionMode.Polite },
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedDialog(current: Float, onDismiss: () -> Unit, onSelect: (Float) -> Unit) {
    // rememberSaveable：转屏后不丢用户已经拖到的倍速
    var value by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("播放速度") },
        text = {
            Column {
                Text(formatSpeed(value), style = MaterialTheme.typography.headlineMedium)
                Slider(
                    value = value,
                    onValueChange = { value = (it * 20).toInt() / 20f },
                    valueRange = 0.5f..3f,
                    steps = 49,
                    modifier = Modifier.semantics { contentDescription = "播放速度" },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 4) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f).forEach { preset ->
                        TextButton(onClick = { value = preset }) {
                            // 与 Chip/顶部大数字同一套格式（formatSpeed），原来这里用 Float 默认
                            // 字符串表示：Chip 显示 1.00x、预设按钮显示 1.0x，同一屏两套写法。
                            Text(formatSpeed(preset))
                        }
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
    defaultMinutes: Int,
    onDismiss: () -> Unit,
    onSelect: (Int, Boolean) -> Unit,
    onStop: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("睡眠定时") },
        text = {
            DialogScrollHeight(fixedMax = 420.dp, ratio = 0.6f) { limit ->
            Column(Modifier.heightIn(max = limit).verticalScroll(rememberScrollState())) {
                Text("到点后声音会慢慢淡出并暂停播放。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                // 设置页「默认时长」的消费点：默认档置顶并标「默认」，避免它排在列表中间被忽略。
                // 默认值不在固定档位里（例如设置页存了 25 分钟）时也照样出现在第一位，
                // 否则「设置页选 25 分钟 → 播放页根本没有这一档」又是一次可写不可感。
                val presets = (listOf(defaultMinutes) + listOf(5, 10, 15, 20, 30, 45, 60, 90))
                    .filter { it > 0 }
                    .distinct()
                presets.forEach { minutes ->
                    DropdownMenuItem(
                        text = { Text(if (minutes == defaultMinutes) "$minutes 分钟（默认）" else "$minutes 分钟") },
                        onClick = { onSelect(minutes, false) },
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (defaultMinutes < 0) "本章/本文件结束时（默认）" else "本章/本文件结束时") },
                    onClick = { onSelect(-1, true) },
                )
                if (active) {
                    DropdownMenuItem(
                        text = { Text("关闭定时") },
                        leadingIcon = { Icon(Icons.Rounded.Bedtime, null) },
                        onClick = onStop,
                    )
                }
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
    positionMs: Long,
    files: List<BookFileEntity>,
    onDismiss: () -> Unit,
    onSelect: (ChapterEntity) -> Unit,
) {
    // 位置每 400ms 变一次，这里不做 remember（否则每次重建 remember 槽）；
    // 线性扫描 1000 章也只有千次整数比较，远低于一次布局测量的开销。
    val currentIndex = currentChapterIndex(chapters, currentFile, positionMs)
    // 首帧就落在当前章节上（第一项可见项直接设成目标），避免"先看到第 1 章再跳过去"的闪动。
    // 目标取 currentIndex - 1：保留一行上文，否则当前章贴着顶边，看不出前后还有别的章节。
    val initialIndex = (currentIndex - 1).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    // 打开弹层就把当前章节滚到可见位置，然后继续跟随播放推进。
    // 旧实现里 LazyColumn 永远从第 0 项开始，听 30 集的书要往下翻几十屏才能找到自己在听哪一章。
    // 用户一旦手动拖动列表就停止跟随：正在浏览后文时被「拽回」当前章会让人没法选。
    var autoFollow by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            // 只有手指拖动才会产生 DragInteraction；程序化 scrollToItem 不会，因此不会误判
            if (interaction is DragInteraction.Start) autoFollow = false
        }
    }
    // 只有「章节真的换了」（currentIndex 这个 Int 变化）才滚动。
    // positionMs 每 400ms 变一次，但如果没有跨章，currentIndex 不变，这个 effect 不会重启，
    // 因此不会给列表发无效滚动指令，也不会把用户的手动浏览拽回去。
    LaunchedEffect(currentIndex, autoFollow) {
        if (autoFollow && currentIndex >= 0) listState.scrollToItem((currentIndex - 1).coerceAtLeast(0))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            // 标题带上进度，用户不用先滚一遍才知道章节总数
            Text(if (chapters.isEmpty()) "章节" else "章节 · 共 ${chapters.size} 章")
        },
        text = {
            if (chapters.isEmpty()) {
                // 空状态：原来这里是一个全空的对话框，用户会以为界面卡住了
                Text(
                    "这本书还没有章节信息。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                DialogScrollHeight(fixedMax = 400.dp, ratio = 0.7f) { limit ->
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = limit), state = listState) {
                    itemsIndexed(
                        items = chapters,
                        // key 用数据库主键：重扫/章节表刷新时列表锚点才不会错位（位置会串行）
                        key = { _, chapter -> chapter.id },
                    ) { index, chapter ->
                        val isCurrent = index == currentIndex
                        ChapterRow(
                            chapter = chapter,
                            isCurrent = isCurrent,
                            showFile = files.size > 1,
                            lengthMs = chapterLengthMs(
                                chapters,
                                index,
                                files.getOrNull(chapter.fileIndex)?.durationMs ?: 0L,
                            ),
                            onClick = { onSelect(chapter) },
                        )
                    }
                }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/**
 * 章节行。
 *
 * 「当前章节」必须只标一条：旧代码按 `chapter.fileIndex == currentFile` 打播放图标，
 * CUE 切章时同一个文件的几十章全都带图标，等于没有标。
 * 高亮同时用「图标 + 主色标题 + 正在播放标签」三重编码，不依赖单一颜色（色弱可用）。
 */
@Composable
private fun ChapterRow(
    chapter: ChapterEntity,
    isCurrent: Boolean,
    showFile: Boolean,
    lengthMs: Long,
    onClick: () -> Unit,
) {
    val meta = buildString {
        // 多文件书里必须带文件号：同名章节（每集都有「第 1 章」）否则无法区分
        if (showFile) append("文件 ${chapter.fileIndex + 1}")
        // 起点只在 CUE 切章（startMs > 0）时才有意义；无 CUE 时恒为 0，不显示
        if (chapter.startMs > 0) {
            if (isNotEmpty()) append(" · ")
            append(TimeFormat.format(chapter.startMs))
        }
        // 章长比起点更有用：选章时关心的是"这章还有多久"
        if (lengthMs > 0) {
            if (isNotEmpty()) append(" · ")
            append("本章 ${TimeFormat.format(lengthMs)}")
        }
        if (isCurrent) {
            if (isNotEmpty()) append(" · ")
            append("正在播放")
        }
    }
    DropdownMenuItem(
        text = {
            Column {
                Text(
                    // 无 CUE 时章节标题是文件名，带扩展名会直接暴露成 UI 文案（第10集.wav）
                    chapterDisplayTitle(chapter.title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else null,
                )
                if (meta.isNotEmpty()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        onClick = onClick,
        trailingIcon = if (isCurrent) {
            { Icon(Icons.Rounded.PlayArrow, null) }
        } else null,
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
                DialogScrollHeight(fixedMax = 380.dp, ratio = 0.6f) { limit ->
                LazyColumn(Modifier.heightIn(max = limit)) {
                    items(bookmarks) { bookmark ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DropdownMenuItem(
                                modifier = Modifier.weight(1f),
                                text = {
                                    Column {
                                        Text(bookmark.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        // 备注此前可录入、可落库，但列表只渲染标题：用户以为自己没保存成功。
                                        // 显示两行足够，长备注留给后续详情页，不在列表里撑高行。
                                        if (bookmark.note.isNotBlank()) {
                                            Text(
                                                bookmark.note,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text("文件 ${bookmark.fileIndex + 1} · ${TimeFormat.format(bookmark.positionMs)}", style = MaterialTheme.typography.bodySmall)
                                    }
                                },
                                onClick = { onSelect(bookmark) },
                            )
                            IconButton(onClick = { onDelete(bookmark) }) {
                                // 多个"删除"按钮会让 TalkBack 用户无法区分，带上书名
                                Icon(Icons.Rounded.Delete, "删除书签 ${bookmark.title}")
                            }
                        }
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
    // 用户输了一半遇到转屏不能丢（rememberSaveable）
    var title by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加书签") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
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
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("人物表") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("姓名") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            // 姓名为空时 addCharacter 会直接 return，原来仍会清空输入框，用户白输入一段备注
                            if (name.isNotBlank()) {
                                onAdd(name, description)
                                name = ""
                                description = ""
                            }
                        },
                    ) { Text("添加") }
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("备注") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                if (characters.isEmpty()) {
                    Text(
                        "还没有人物。可以在上面添加姓名和备注。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    DialogScrollHeight(fixedMax = 300.dp, ratio = 0.5f) { limit ->
                    LazyColumn(Modifier.heightIn(max = limit)) {
                        items(characters) { character ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(character.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (character.description.isNotBlank()) {
                                        Text(character.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                IconButton(onClick = { onDelete(character) }) {
                                    Icon(Icons.Rounded.Delete, "删除人物 ${character.name}")
                                }
                            }
                        }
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
    // 拖动时只改本地值、松手才提交：原来 onValueChange 每移动一像素就写一次 DataStore，
    // 一次拖动产生上百次磁盘写入，回读刷新还会把滑块拽回去。
    // 提交后本地值必须继续压住显示，直到 DataStore 回读的新值真的到达——
    // 否则中间那几帧会拿旧的 bands 重绘，滑块表现为"松手弹回原位再跳过去"。
    var pendingBand by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var pendingBoost by remember { mutableStateOf<Int?>(null) }
    // 拖动中不能被"回读超时"清掉本地值，否则用户拖到一半松手停顿超过 1.5s，
    // 滑块会突然跳回旧值。只有松手之后才允许进入等待回读的逻辑。
    var dragging by remember { mutableStateOf(false) }

    // 松手后：回读追上就清掉本地值；超过 1.5s 仍未追上（写入被夹取到别的值）也强制清掉，
    // 否则本地值会永久压住真实值，滑块看起来"卡住了"。
    LaunchedEffect(bands, pendingBand, dragging) {
        val pending = pendingBand ?: return@LaunchedEffect
        if (dragging) return@LaunchedEffect
        val deadline = SystemClock.elapsedRealtime() + 1_500L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (bands.getOrElse(pending.first) { 0 } == pending.second) break
            delay(100L)
        }
        pendingBand = null
    }
    LaunchedEffect(boost, pendingBoost, dragging) {
        val pending = pendingBoost ?: return@LaunchedEffect
        if (dragging) return@LaunchedEffect
        val deadline = SystemClock.elapsedRealtime() + 1_500L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (boost == pending) break
            delay(100L)
        }
        pendingBoost = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("均衡器") },
        text = {
            Column {
                listOf("60 Hz", "230 Hz", "910 Hz", "4 kHz", "14 kHz").forEachIndexed { index, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.width(64.dp), style = MaterialTheme.typography.labelSmall)
                        val bandValue = pendingBand?.takeIf { it.first == index }?.second
                            ?: bands.getOrElse(index) { 0 }
                        Slider(
                            value = bandValue.toFloat(),
                            onValueChange = {
                                dragging = true
                                pendingBand = index to it.roundToInt()
                            },
                            onValueChangeFinished = {
                                dragging = false
                                pendingBand?.takeIf { it.first == index }?.let { onBandChange(index, it.second) }
                            },
                            valueRange = -15f..15f,
                            steps = 29,
                            modifier = Modifier.weight(1f).semantics { contentDescription = "$label 频段" },
                        )
                        Text("$bandValue", Modifier.width(36.dp), textAlign = TextAlign.End)
                    }
                }
                Spacer(Modifier.height(8.dp))
                val boostValue = pendingBoost ?: boost
                Text("音量增强：+$boostValue dB", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = boostValue.toFloat(),
                    onValueChange = {
                        dragging = true
                        pendingBoost = it.roundToInt()
                    },
                    onValueChangeFinished = {
                        dragging = false
                        pendingBoost?.let(onBoostChange)
                    },
                    valueRange = 0f..15f,
                    steps = 14,
                    modifier = Modifier.semantics { contentDescription = "音量增强" },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
    )
}
