package com.shengyue.audiobook.ui.player

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shengyue.audiobook.data.db.BookFileEntity
import com.shengyue.audiobook.data.db.BookmarkEntity
import com.shengyue.audiobook.data.db.ChapterEntity
import com.shengyue.audiobook.data.db.CharacterEntity
import com.shengyue.audiobook.playback.PlayerController
import com.shengyue.audiobook.playback.PlayerUiState
import com.shengyue.audiobook.ui.theme.NotchedRail
import com.shengyue.audiobook.ui.theme.OnyxDottedSpeedCapsule
import com.shengyue.audiobook.ui.theme.OnyxPoster
import com.shengyue.audiobook.ui.theme.OnyxSmallDisc
import com.shengyue.audiobook.ui.theme.OnyxSquareKey
import com.shengyue.audiobook.ui.theme.OnyxTokens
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

/** 内容最大宽度：超宽窗口下控制区居中不拉满整屏。 */
private val ContentMaxWidth = 1200.dp

@Composable
private fun DialogScrollHeight(fixedMax: Dp, ratio: Float, content: @Composable (Dp) -> Unit) {
    BoxWithConstraints {
        val limit = if (maxHeight.value == Float.POSITIVE_INFINITY) fixedMax else minOf(fixedMax, maxHeight * ratio)
        content(limit)
    }
}

private fun formatSpeed(speed: Float): String = String.format(Locale.ROOT, "%.2fx", speed)

private fun sleepChipLabel(sleepEndAt: Long): String = when {
    sleepEndAt == 0L -> "定时"
    sleepEndAt < 0L -> "本集停"
    else -> {
        val remainingMinutes = (sleepEndAt - System.currentTimeMillis()) / 60_000L
        when {
            remainingMinutes <= 0L -> "即将停"
            else -> "${remainingMinutes}分"
        }
    }
}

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

/**
 * Onyx Chapters — **Focus Deck** archetype.
 * True-black `#000000` canvas, centred 38dp header discs, 16:9 Stage Poster (24dp radius),
 * centred stage title, interactive **Notched Rail**, part navigator, dotted speed capsule + 3 square keys,
 * 58/84/58 primary disc row (play/pause in pure white), and `#17171A` bottom drawer peek.
 */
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

    val currentFileDuration = state.files.getOrNull(playerState.fileIndex)?.durationMs ?: 0L
    val duration = playerState.durationMs.takeIf { it > 0 }
        ?: currentFileDuration.takeIf { it > 0 }
        ?: book?.totalDurationMs?.takeIf { state.files.size <= 1 }
        ?: 0L

    val chapters = remember(state.chapters, state.files.size) {
        visibleChapters(state.chapters, state.files.size)
    }
    val fileChapters = remember(chapters, playerState.fileIndex) {
        chapters.filter { it.fileIndex == playerState.fileIndex }
    }
    val currentChapter = fileChapters.lastOrNull { it.startMs <= playerState.positionMs }
        ?: fileChapters.firstOrNull()
    val chapterTitle = currentChapter?.let { chapterDisplayTitle(it.title) }
        ?: playerState.title.ifBlank { "第 ${playerState.fileIndex + 1} 章" }

    val currentCue = if (showSubtitles) SrtParser.cueAt(state.subtitles, playerState.positionMs) else null
    val subtitleMissing = showSubtitles && state.subtitlesLoaded && state.subtitles.isEmpty()

    val statusMessage = when {
        !playerState.connected -> "正在连接播放服务…"
        book != null && state.files.isEmpty() -> "没有可播放的音频文件"
        else -> null
    }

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

    val stageBadge = remember(playerState.playing, chapters.size, playerState.fileIndex) {
        val label = if (chapters.size > 1) "${playerState.fileIndex + 1}/${chapters.size}" else "在听"
        if (playerState.playing) "● $label" else label
    }

    CompositionLocalProvider(LocalContentColor provides OnyxTokens.Ink) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(OnyxTokens.Page),
        ) {
            val wide = maxWidth >= 768.dp && maxHeight >= 560.dp
            val gutter = when {
                maxWidth > 1024.dp -> 48.dp
                maxWidth >= 768.dp -> 32.dp
                else -> 20.dp
            }

            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .fillMaxHeight()
                        .widthIn(max = ContentMaxWidth)
                        .fillMaxWidth(),
                ) {
                    PlayerTopBar(
                        gutter = gutter,
                        title = if (book?.title.isNullOrBlank()) "正在播放" else "在听",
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
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = gutter)
                                .padding(top = 12.dp, bottom = 96.dp),
                            horizontalArrangement = Arrangement.spacedBy(48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier.weight(1.05f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                StagePoster(
                                    coverUri = book?.coverUri,
                                    title = book?.title.orEmpty(),
                                    seed = book?.id ?: 0L,
                                    liveBadge = stageBadge,
                                    showCoverAction = !hasManualCover,
                                    onPickCover = pickCover,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f),
                                )
                                Spacer(Modifier.height(14.dp))
                                AcousticWaveform(playing = playerState.playing)
                            }
                            PlayerControls(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                bookTitle = book?.title.orEmpty(),
                                author = book?.author.orEmpty(),
                                chapter = chapterTitle,
                                playerState = playerState,
                                duration = duration,
                                bookmarkCount = state.bookmarks.size,
                                currentCue = currentCue,
                                statusMessage = statusMessage,
                                playError = playerState.error,
                                compact = false,
                                onOpenTools = { showToolsSheet = true },
                                actions = actions,
                            )
                        }
                    } else {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 96.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.height(4.dp))
                            // Stage poster spans width minus 16dp total (8dp inset each side)
                            StagePoster(
                                coverUri = book?.coverUri,
                                title = book?.title.orEmpty(),
                                seed = book?.id ?: 0L,
                                liveBadge = stageBadge,
                                showCoverAction = !hasManualCover,
                                onPickCover = pickCover,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = OnyxTokens.StageInset)
                                    .aspectRatio(16f / 9f),
                            )
                            Spacer(Modifier.height(16.dp))
                            PlayerControls(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = gutter),
                                bookTitle = book?.title.orEmpty(),
                                author = book?.author.orEmpty(),
                                chapter = chapterTitle,
                                playerState = playerState,
                                duration = duration,
                                bookmarkCount = state.bookmarks.size,
                                currentCue = currentCue,
                                statusMessage = statusMessage,
                                playError = playerState.error,
                                compact = true,
                                onOpenTools = { showToolsSheet = true },
                                actions = actions,
                            )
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
            containerColor = OnyxTokens.Sheet,
            contentColor = OnyxTokens.Ink,
            shape = RoundedCornerShape(topStart = OnyxTokens.RadiusCard, topEnd = OnyxTokens.RadiusCard),
            dragHandle = {
                Box(
                    Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .size(width = 38.dp, height = 5.dp)
                        .clip(CircleShape)
                        .background(OnyxTokens.Lift),
                )
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "声学与辅助",
                    style = MaterialTheme.typography.titleLarge,
                    color = OnyxTokens.Ink,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                ToolSheetRow(
                    icon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(20.dp), tint = OnyxTokens.Ink) },
                    title = "均衡器与音量增强",
                    subtitle = "5 段频率调节",
                    onClick = { showToolsSheet = false; actions.equalizer() },
                )
                ToolSheetRow(
                    icon = { Icon(Icons.Rounded.Groups, null, Modifier.size(20.dp), tint = OnyxTokens.Ink) },
                    title = "人物表",
                    subtitle = "记录书中的角色与关系",
                    onClick = { showToolsSheet = false; actions.characters() },
                )
                ToolSheetRow(
                    icon = { Icon(Icons.Rounded.Subtitles, null, Modifier.size(20.dp), tint = OnyxTokens.Ink) },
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
 * 16:9 Stage Poster (`24dp` continuous corner radius), zero shadow, strictly flat.
 * Bottom-left live pill on `#000000` 48% scrim; optional top-right cover picker button.
 */
@Composable
private fun StagePoster(
    coverUri: String?,
    title: String,
    seed: Long,
    liveBadge: String,
    showCoverAction: Boolean,
    onPickCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(OnyxTokens.RadiusStage))
            .let { if (showCoverAction) it.clickable(onClickLabel = "更换封面", onClick = onPickCover) else it },
    ) {
        OnyxPoster(
            coverUri = coverUri,
            title = title,
            seed = seed,
            radius = OnyxTokens.RadiusStage,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
                .clip(CircleShape)
                .background(OnyxTokens.ScrimStageBadge)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = liveBadge,
                color = OnyxTokens.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            )
        }
        if (showCoverAction) {
            OnyxSmallDisc(
                onClick = onPickCover,
                contentDescription = "更换封面",
                size = 34.dp,
                containerColor = OnyxTokens.ScrimStageBtn,
                contentColor = OnyxTokens.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
            ) {
                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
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
        Modifier
            .fillMaxWidth()
            .padding(horizontal = gutter, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnyxSmallDisc(
            onClick = onBack,
            contentDescription = "返回",
            size = OnyxTokens.SmallDisc,
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        Text(
            title,
            color = OnyxTokens.Ink2,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OnyxSmallDisc(
                onClick = onAddBookmark,
                contentDescription = "添加书签",
                size = OnyxTokens.SmallDisc,
            ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Box {
                OnyxSmallDisc(
                    onClick = onMenuToggle,
                    contentDescription = "更多",
                    size = OnyxTokens.SmallDisc,
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = onMenuDismiss,
                    containerColor = OnyxTokens.Sheet,
                ) {
                    if (showCoverAction) {
                        DropdownMenuItem(
                            text = { Text("设置封面", color = OnyxTokens.Ink) },
                            leadingIcon = { Icon(Icons.Rounded.Image, null, tint = OnyxTokens.Ink2) },
                            onClick = onPickCover,
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("标记为已听完", color = OnyxTokens.Ink) },
                        leadingIcon = { Icon(Icons.Rounded.CheckCircle, null, tint = OnyxTokens.Ink2) },
                        onClick = onMarkFinished,
                    )
                    DropdownMenuItem(
                        text = { Text("播放设置", color = OnyxTokens.Ink) },
                        onClick = onOpenSettings,
                    )
                }
            }
        }
    }
}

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
    statusMessage: String?,
    playError: String?,
    compact: Boolean,
    onOpenTools: () -> Unit,
    actions: PlayerActions,
) {
    val canControl = playerState.connected
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // Stage Title & Author
        if (bookTitle.isNotBlank()) {
            Text(
                bookTitle,
                color = OnyxTokens.Ink,
                fontSize = OnyxTokens.StageTitleSize,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (author.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                author,
                color = OnyxTokens.Ink2,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (statusMessage != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                statusMessage,
                style = MaterialTheme.typography.labelSmall,
                color = OnyxTokens.Ink3,
                textAlign = TextAlign.Center,
            )
        }

        if (!playError.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Surface(
                color = OnyxTokens.Sheet,
                shape = RoundedCornerShape(OnyxTokens.RadiusKey),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    playError,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFF8A80),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
        }

        Spacer(Modifier.height(if (compact) 16.dp else 22.dp))

        // Interactive Notched Rail with timestamps
        ProgressSection(
            positionMs = playerState.positionMs,
            durationMs = duration,
            enabled = canControl && duration > 0,
            onSeek = actions.seek,
        )

        Spacer(Modifier.height(if (compact) 14.dp else 18.dp))

        // Part Navigator: « / current chapter / »
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OnyxSmallDisc(
                onClick = actions.previous,
                contentDescription = "上一文件",
                size = OnyxTokens.SmallDisc,
                enabled = canControl,
            ) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Text(
                text = chapter,
                color = OnyxTokens.Ink,
                fontSize = OnyxTokens.PartNameSize,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            OnyxSmallDisc(
                onClick = actions.next,
                contentDescription = "下一文件",
                size = OnyxTokens.SmallDisc,
                enabled = canControl,
            ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(Modifier.height(if (compact) 16.dp else 20.dp))

        // Dotted Speed Capsule + 3 Square Keys (定时 · 书签 · 章节)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                OnyxDottedSpeedCapsule(
                    speed = playerState.speed,
                    onClick = actions.speed,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "语速 ${formatSpeed(playerState.speed)}",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OnyxTokens.Ink3,
                    maxLines = 1,
                )
            }
            OnyxSquareKey(
                onClick = actions.sleep,
                contentDescription = "睡眠定时",
                active = playerState.sleepEndAt != 0L,
                caption = sleepChipLabel(playerState.sleepEndAt),
            ) {
                Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            OnyxSquareKey(
                onClick = actions.bookmarks,
                contentDescription = "书签",
                caption = if (bookmarkCount > 0) "书签 $bookmarkCount" else "书签",
            ) {
                Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            OnyxSquareKey(
                onClick = actions.chapters,
                contentDescription = "章节目录",
                caption = "章节",
            ) {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(Modifier.height(if (compact) 20.dp else 24.dp))

        // Primary Disc Row: 58dp rewind / 74–84dp pure white Play-Pause / 58dp forward
        TransportRow(
            playing = playerState.playing,
            enabled = canControl,
            compact = compact,
            onPlayPause = actions.playPause,
            onRewind = actions.rewind,
            onForward = actions.forward,
        )

        SubtitlePanel(cueText = currentCue?.text)

        Spacer(Modifier.height(if (compact) 20.dp else 24.dp))

        // Bottom Drawer Peek (`#17171A`, 30dp top corners, 38×5 handle)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OnyxTokens.RadiusCard))
                .background(OnyxTokens.Sheet)
                .clickable(role = Role.Button, onClick = onOpenTools)
                .padding(top = 10.dp, bottom = 14.dp, start = 20.dp, end = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(width = 38.dp, height = 5.dp)
                        .clip(CircleShape)
                        .background(OnyxTokens.Lift),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "均衡器 · 人物 · 字幕",
                    color = OnyxTokens.Ink2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/**
 * Interactive **Notched Rail** preserving drag preview & anti-bounce seek settle logic.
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

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        NotchedRail(
            progress = fraction,
            segments = 6,
            height = OnyxTokens.RailHeight,
            gap = OnyxTokens.RailGap,
            showKnob = true,
            reachedColor = OnyxTokens.White,
            restColor = OnyxTokens.Lift,
        )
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
                thumbColor = Color.Transparent,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
                disabledThumbColor = Color.Transparent,
                disabledActiveTrackColor = Color.Transparent,
                disabledInactiveTrackColor = Color.Transparent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .alpha(0f)
                .semantics { contentDescription = "播放进度" },
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            TimeFormat.format(shownPositionMs),
            color = OnyxTokens.Ink3,
            fontSize = 12.sp,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        )
        Text(
            TimeFormat.format(durationMs),
            color = OnyxTokens.Ink3,
            fontSize = 12.sp,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        )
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
) {
    val primarySize = if (compact) OnyxTokens.PrimaryDiscCompact else OnyxTokens.PrimaryDisc
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnyxSmallDisc(
            onClick = onRewind,
            contentDescription = "后退 15 秒",
            size = OnyxTokens.FlankDisc,
            containerColor = OnyxTokens.Key,
            contentColor = OnyxTokens.White,
            enabled = enabled,
        ) {
            Icon(Icons.Rounded.FastRewind, contentDescription = null, modifier = Modifier.size(28.dp))
        }
        OnyxSmallDisc(
            onClick = onPlayPause,
            contentDescription = if (playing) "暂停" else "播放",
            size = primarySize,
            containerColor = OnyxTokens.White,
            contentColor = OnyxTokens.OnWhite,
            enabled = enabled,
        ) {
            Icon(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(if (compact) 36.dp else 42.dp),
            )
        }
        OnyxSmallDisc(
            onClick = onForward,
            contentDescription = "前进 30 秒",
            size = OnyxTokens.FlankDisc,
            containerColor = OnyxTokens.Key,
            contentColor = OnyxTokens.White,
            enabled = enabled,
        ) {
            Icon(Icons.Rounded.FastForward, contentDescription = null, modifier = Modifier.size(28.dp))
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
                    .background(OnyxTokens.White.copy(alpha = if (playing) 0.90f else 0.28f)),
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
        shape = RoundedCornerShape(OnyxTokens.RadiusStepRow),
        color = OnyxTokens.Key,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = OnyxTokens.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = OnyxTokens.Ink2, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
private fun SubtitlePanel(cueText: String?) {
    if (cueText.isNullOrBlank()) return
    Spacer(Modifier.height(16.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OnyxTokens.RadiusStepRow))
            .background(OnyxTokens.Sheet),
    ) {
        Text(
            text = cueText,
            style = MaterialTheme.typography.bodyLarge,
            color = OnyxTokens.Ink,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun onyxConfirmColors() = ButtonDefaults.buttonColors(
    containerColor = OnyxTokens.White,
    contentColor = OnyxTokens.OnWhite,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedDialog(current: Float, onDismiss: () -> Unit, onSelect: (Float) -> Unit) {
    var value by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OnyxTokens.Sheet,
        titleContentColor = OnyxTokens.Ink,
        textContentColor = OnyxTokens.Ink2,
        title = { Text("播放速度") },
        text = {
            Column {
                Text(
                    formatSpeed(value),
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                    color = OnyxTokens.Ink,
                )
                Slider(
                    value = value,
                    onValueChange = { value = (it * 20).toInt() / 20f },
                    valueRange = 0.5f..3f,
                    steps = 49,
                    colors = SliderDefaults.colors(
                        thumbColor = OnyxTokens.White,
                        activeTrackColor = OnyxTokens.White,
                        inactiveTrackColor = OnyxTokens.Lift,
                    ),
                    modifier = Modifier.semantics { contentDescription = "播放速度" },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 4) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f).forEach { preset ->
                        TextButton(onClick = { value = preset }) {
                            Text(formatSpeed(preset), color = if (kotlin.math.abs(value - preset) < 0.01f) OnyxTokens.Ink else OnyxTokens.Ink2)
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onSelect(value) }, colors = onyxConfirmColors()) { Text("确定", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = OnyxTokens.Ink2) } },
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
        containerColor = OnyxTokens.Sheet,
        titleContentColor = OnyxTokens.Ink,
        textContentColor = OnyxTokens.Ink2,
        title = { Text("睡眠定时") },
        text = {
            DialogScrollHeight(fixedMax = 420.dp, ratio = 0.6f) { limit ->
                Column(Modifier.heightIn(max = limit).verticalScroll(rememberScrollState())) {
                    Text("到点后声音会慢慢淡出并暂停播放。", style = MaterialTheme.typography.bodySmall, color = OnyxTokens.Ink3)
                    Spacer(Modifier.height(8.dp))
                    val presets = (listOf(defaultMinutes) + listOf(5, 10, 15, 20, 30, 45, 60, 90))
                        .filter { it > 0 }
                        .distinct()
                    presets.forEach { minutes ->
                        DropdownMenuItem(
                            text = { Text(if (minutes == defaultMinutes) "$minutes 分钟（默认）" else "$minutes 分钟", color = OnyxTokens.Ink) },
                            onClick = { onSelect(minutes, false) },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (defaultMinutes < 0) "本章/本文件结束时（默认）" else "本章/本文件结束时", color = OnyxTokens.Ink) },
                        onClick = { onSelect(-1, true) },
                    )
                    if (active) {
                        DropdownMenuItem(
                            text = { Text("关闭定时", color = OnyxTokens.Ink) },
                            leadingIcon = { Icon(Icons.Rounded.Bedtime, null, tint = OnyxTokens.Ink) },
                            onClick = onStop,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = OnyxTokens.Ink) } },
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
    val currentIndex = currentChapterIndex(chapters, currentFile, positionMs)
    val initialIndex = (currentIndex - 1).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    var autoFollow by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) autoFollow = false
        }
    }
    LaunchedEffect(currentIndex, autoFollow) {
        if (autoFollow && currentIndex >= 0) listState.scrollToItem((currentIndex - 1).coerceAtLeast(0))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OnyxTokens.Sheet,
        titleContentColor = OnyxTokens.Ink,
        textContentColor = OnyxTokens.Ink2,
        title = {
            Text(if (chapters.isEmpty()) "章节" else "章节 · 共 ${chapters.size} 章")
        },
        text = {
            if (chapters.isEmpty()) {
                Text(
                    "这本书还没有章节信息。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnyxTokens.Ink3,
                )
            } else {
                DialogScrollHeight(fixedMax = 400.dp, ratio = 0.7f) { limit ->
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = limit), state = listState) {
                        itemsIndexed(
                            items = chapters,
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
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = OnyxTokens.Ink) } },
    )
}

@Composable
private fun ChapterRow(
    chapter: ChapterEntity,
    isCurrent: Boolean,
    showFile: Boolean,
    lengthMs: Long,
    onClick: () -> Unit,
) {
    val meta = buildString {
        if (showFile) append("文件 ${chapter.fileIndex + 1}")
        if (chapter.startMs > 0) {
            if (isNotEmpty()) append(" · ")
            append(TimeFormat.format(chapter.startMs))
        }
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
                    chapterDisplayTitle(chapter.title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isCurrent) OnyxTokens.White else OnyxTokens.Ink2,
                    fontWeight = if (isCurrent) FontWeight.Bold else null,
                )
                if (meta.isNotEmpty()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isCurrent) OnyxTokens.Ink else OnyxTokens.Ink3,
                    )
                }
            }
        },
        onClick = onClick,
        trailingIcon = if (isCurrent) {
            { Icon(Icons.Rounded.PlayArrow, null, tint = OnyxTokens.White) }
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
        containerColor = OnyxTokens.Sheet,
        titleContentColor = OnyxTokens.Ink,
        textContentColor = OnyxTokens.Ink2,
        title = { Text("书签") },
        text = {
            if (bookmarks.isEmpty()) {
                Text("还没有书签。播放时点击书签按钮即可添加。", color = OnyxTokens.Ink3)
            } else {
                DialogScrollHeight(fixedMax = 380.dp, ratio = 0.6f) { limit ->
                    LazyColumn(Modifier.heightIn(max = limit)) {
                        items(bookmarks) { bookmark ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DropdownMenuItem(
                                    modifier = Modifier.weight(1f),
                                    text = {
                                        Column {
                                            Text(bookmark.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = OnyxTokens.Ink)
                                            if (bookmark.note.isNotBlank()) {
                                                Text(
                                                    bookmark.note,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = OnyxTokens.Ink2,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Text(
                                                "文件 ${bookmark.fileIndex + 1} · ${TimeFormat.format(bookmark.positionMs)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = OnyxTokens.Ink3,
                                            )
                                        }
                                    },
                                    onClick = { onSelect(bookmark) },
                                )
                                IconButton(onClick = { onDelete(bookmark) }) {
                                    Icon(Icons.Rounded.Delete, "删除书签 ${bookmark.title}", tint = OnyxTokens.Ink3)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onAdd) { Text("添加书签", color = OnyxTokens.Ink) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭", color = OnyxTokens.Ink2) } },
    )
}

@Composable
private fun AddBookmarkDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OnyxTokens.Sheet,
        titleContentColor = OnyxTokens.Ink,
        textContentColor = OnyxTokens.Ink2,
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
        confirmButton = { Button(onClick = { onAdd(title, note) }, colors = onyxConfirmColors()) { Text("保存", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = OnyxTokens.Ink2) } },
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
        containerColor = OnyxTokens.Sheet,
        titleContentColor = OnyxTokens.Ink,
        textContentColor = OnyxTokens.Ink2,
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
                            if (name.isNotBlank()) {
                                onAdd(name, description)
                                name = ""
                                description = ""
                            }
                        },
                        colors = onyxConfirmColors(),
                    ) { Text("添加", fontWeight = FontWeight.Bold) }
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
                        color = OnyxTokens.Ink3,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    DialogScrollHeight(fixedMax = 300.dp, ratio = 0.5f) { limit ->
                        LazyColumn(Modifier.heightIn(max = limit)) {
                            items(characters) { character ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(character.name, style = MaterialTheme.typography.titleSmall, color = OnyxTokens.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (character.description.isNotBlank()) {
                                            Text(character.description, style = MaterialTheme.typography.bodySmall, color = OnyxTokens.Ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    IconButton(onClick = { onDelete(character) }) {
                                        Icon(Icons.Rounded.Delete, "删除人物 ${character.name}", tint = OnyxTokens.Ink3)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = OnyxTokens.Ink) } },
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
    var pendingBand by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var pendingBoost by remember { mutableStateOf<Int?>(null) }
    var dragging by remember { mutableStateOf(false) }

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
        containerColor = OnyxTokens.Sheet,
        titleContentColor = OnyxTokens.Ink,
        textContentColor = OnyxTokens.Ink2,
        title = { Text("均衡器") },
        text = {
            Column {
                listOf("60 Hz", "230 Hz", "910 Hz", "4 kHz", "14 kHz").forEachIndexed { index, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.width(64.dp), style = MaterialTheme.typography.labelSmall, color = OnyxTokens.Ink2)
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
                            colors = SliderDefaults.colors(
                                thumbColor = OnyxTokens.White,
                                activeTrackColor = OnyxTokens.White,
                                inactiveTrackColor = OnyxTokens.Lift,
                            ),
                            modifier = Modifier.weight(1f).semantics { contentDescription = "$label 频段" },
                        )
                        Text("$bandValue", Modifier.width(36.dp), textAlign = TextAlign.End, color = OnyxTokens.Ink)
                    }
                }
                Spacer(Modifier.height(8.dp))
                val boostValue = pendingBoost ?: boost
                Text("音量增强：+$boostValue dB", style = MaterialTheme.typography.labelMedium, color = OnyxTokens.Ink)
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
                    colors = SliderDefaults.colors(
                        thumbColor = OnyxTokens.White,
                        activeTrackColor = OnyxTokens.White,
                        inactiveTrackColor = OnyxTokens.Lift,
                    ),
                    modifier = Modifier.semantics { contentDescription = "音量增强" },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成", color = OnyxTokens.Ink) } },
    )
}
