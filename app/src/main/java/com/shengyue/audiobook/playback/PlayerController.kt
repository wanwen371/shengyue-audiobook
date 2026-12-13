package com.shengyue.audiobook.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookFileEntity
import com.shengyue.audiobook.util.AudioFormats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

data class PlayerUiState(
    val connected: Boolean = false,
    val playing: Boolean = false,
    val bookId: Long = 0,
    val fileIndex: Int = 0,
    val title: String = "",
    val bookTitle: String = "",
    val artist: String = "",
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1.0f,
    val itemCount: Int = 0,
    val sleepEndAt: Long = 0,
    /** 当前曲目/书籍封面（`MediaMetadata.artworkUri`），无封面时为 null。 */
    val coverUri: String? = null,
    /**
     * 播放错误的可读描述（由 PlaybackService 经会话 extras 上报），正常播放时为 null。
     * 只在拿到新状态时全量覆盖，不需要单独的清除通道。
     */
    val error: String? = null,
)

/**
 * Single owner of the MediaController connection. UI screens observe one
 * state flow instead of each binding to the service independently.
 */
@UnstableApi
class PlayerController(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var ticker: Job? = null

    /** 串行化 connect()：并发调用不能再建出第二个 MediaController（见 connect 注释）。 */
    private val connectMutex = Mutex()

    /** release() 之后到达的 connect 结果必须立刻释放，否则连接永远泄漏。 */
    private var released = false

    /** 断线重连已用次数；连接成功一次即清零（见 handleConnectionLost）。 */
    private var reconnectAttempts = 0

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /** playBook 幂等窗口：记录上一次真正起播的书籍与时间戳。 */
    private var lastPlayBookId = 0L
    private var lastPlayBookAt = 0L
    private var playlistLoadJob: Job? = null
    private var activeBook: BookEntity? = null
    private var activeFiles: List<BookFileEntity> = emptyList()
    private var loadedStartIndex: Int = 0
    private var loadedEndIndex: Int = -1

    /**
     * 「本集播完」定时开启时所在的那一集。
     *
     * sleepEndAt 用 -1 表示“本集播完”模式，但它没有截止时刻可以自己过期；
     * 服务端 finishSleep() 只清自己的字段、不会回调通知控制器，界面就会一直显示“定时中”。
     * 这里记住开启时的集号，一旦集号变了或已经播到本集末尾，就把界面状态归零。
     */
    private var sleepEndOfFileIndex = -1

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            controller?.let { publish(it) }
        }
    }

    suspend fun connect() {
        // 并发调用（Activity 重建、两个 ViewModel 同时读状态）会各自建一个 MediaController：
        // 后建的把 controller 覆盖掉，先建的既没 release 也没人引用，连接与监听器全部泄漏。
        connectMutex.withLock {
            if (controller != null || released) return
            val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
            val future: ListenableFuture<MediaController> = MediaController.Builder(appContext, token).buildAsync()
            val c = suspendCancellableCoroutine { cont ->
                // 协程被取消时把还没完成的连接一起取消；否则 controller 迟到创建后没人持有、也没人释放。
                cont.invokeOnCancellation { future.cancel(true) }
                // Context.getMainExecutor() 是 API 28 才有的；minSdk 是 26，直接用会在 8.0/8.1 上
                // NoSuchMethodError 崩溃，必须走 ContextCompat。
                val mainExecutor = ContextCompat.getMainExecutor(appContext)
                future.addListener({
                    runCatching { future.get() }
                        .onSuccess { cont.resume(it) }
                        .onFailure { cont.resumeWith(Result.failure(it)) }
                }, mainExecutor)
            }
            if (released) {
                c.release()
                return
            }
            controller = c
            c.addListener(listener)
            publish(c)
            // 重连成功：把断开计数清零，否则一次服务重启就会永久吃掉后续的重连额度。
            reconnectAttempts = 0
            if (ticker?.isActive != true) {
                ticker = scope.launch {
                    while (true) {
                        delay(400)
                        val current = controller ?: continue
                        // 服务被系统回收后 MediaController 不会自动重连，controller 字段却仍指向
                        // 这个死连接：之后所有 play/pause 都石沉大海，400ms 轮询还会继续把最后
                        // 一帧状态当成「正在播放」，UI 变成一块假的控制面板。isConnected 为 false
                        // 时立刻降级为「未连接」并做有限次重连。
                        if (!current.isConnected) {
                            handleConnectionLost(current)
                            return@launch
                        }
                        publish(current)
                    }
                }
            }
        }
    }

    fun release() {
        released = true
        ticker?.cancel()
        ticker = null
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        _state.value = PlayerUiState()
    }

    /**
     * 连接已经断开（服务被系统回收 / 进程被杀 / 会话被 release）。
     *
     * 处理成「先降级、再有上限地重连」：
     *  - 必须把状态归零并置 connected=false，否则界面会继续展示最后一帧的播放状态；
     *  - 重连必须有上限。服务反复崩溃时无限重连只会不停创建 binder 代理，
     *    真正需要用户手动重开 App 的场景（例如服务被系统禁用）也会被无限尝试掩盖。
     */
    private fun handleConnectionLost(stale: MediaController) {
        if (controller !== stale) return
        ticker = null
        controller = null
        stale.removeListener(listener)
        runCatching { stale.release() }
        _state.value = PlayerUiState()
        if (released || reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) return
        // 只在「还有界面在观察播放状态」时重连。用户把任务从最近任务划掉时
        // MediaSessionService 会自行 stopSelf，控制器随之断开；此时若无条件重连，
        // MediaController.Builder 会把刚被停掉的服务又拉起来（后台常驻、白白耗电）。
        // 界面侧用 collectAsStateWithLifecycle 收集，Activity 不可见时订阅数就是 0。
        if (_state.subscriptionCount.value <= 0) return
        val delayMs = RECONNECT_BACKOFF_MS[minOf(reconnectAttempts, RECONNECT_BACKOFF_MS.lastIndex)]
        reconnectAttempts++
        scope.launch {
            delay(delayMs)
            if (released || controller != null) return@launch
            try {
                connect()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // connect() 的失败在 MainActivity 侧还有一轮退避重试；这里绝不向上抛，
                // scope 内未捕获的异常会直接把进程带崩。
            }
        }
    }

    private fun publish(player: Player) {
        val mediaId = player.currentMediaItem?.mediaId
        val (bookId, index) = parseMediaId(mediaId)
        val previous = _state.value
        // 睡眠定时的截止状态是本地算出来的，到点要自己归零：
        // 服务端 finishSleep() 只清自己的字段，不会回调通知这里，否则 UI 永远显示“定时中”。
        //  - sleepEndAt > 0：时间型定时，按墙钟过期；
        //  - sleepEndAt == -1：“本集播完”型定时，没有截止时刻，改为按集号/位置判断。
        val sleepExpired = when {
            previous.sleepEndAt > 0 -> System.currentTimeMillis() >= previous.sleepEndAt
            previous.sleepEndAt == END_OF_FILE_SENTINEL -> endOfFileSleepReached(player)
            else -> false
        }
        if (sleepExpired) sleepEndOfFileIndex = -1
        val sleepEndAt = if (sleepExpired) 0L else previous.sleepEndAt
        _state.value = PlayerUiState(
            connected = true,
            // 统一由 PlayPauseAction 判定，避免 App 内与小组件两份逻辑漂移：
            // 缓冲期 isPlaying 为 false 会让图标显示“播放”而实际已发出 play 意图，
            // ENDED/IDLE 时 playWhenReady 仍可能为 true，展示“暂停”会诱导反复点击。
            playing = PlayPauseAction.isPlayIntentActive(player),
            bookId = bookId,
            fileIndex = index,
            title = player.mediaMetadata.title?.toString().orEmpty(),
            bookTitle = player.mediaMetadata.albumTitle?.toString().orEmpty(),
            artist = player.mediaMetadata.artist?.toString().orEmpty(),
            // 封面走 MediaMetadata.artworkUri：迷你播放器/锁屏/小组件都从这里取，
            // PlayerUiState 之前没有这个字段，所以 MiniPlayer 永远只能画占位图标。
            coverUri = player.mediaMetadata.artworkUri?.toString(),
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = player.duration.coerceAtLeast(0),
            speed = player.playbackParameters.speed,
            itemCount = player.mediaItemCount,
            sleepEndAt = sleepEndAt,
            error = readPlaybackError(),
        )
    }

    /**
     * 从会话 extras 读播放错误。
     *
     * 服务侧 [PlaybackService.publishPlaybackError] 只写 extras，不需要自定义命令：
     * 这里每帧（400ms 轮询 + Player 事件）读取一次即可，读取本身不发 IPC，是内存里的 Bundle。
     */
    private fun readPlaybackError(): String? = controller
        ?.let { c -> runCatching { c.sessionExtras.getString(PlaybackService.EXTRA_PLAYBACK_ERROR) }.getOrNull() }
        ?.takeIf { it.isNotBlank() }

    /**
     * 停止播放并清空队列。
     *
     * 用于「正在播放的书被删除」：队列里仍然握着那本书的 mediaId 与 SAF uri，
     * 不清掉的话迷你播放器/通知/车机都会继续指向一本已不存在的书（点进去是空白页）。
     * 调用后 [PlayerUiState.bookId] 归零，界面据此退回「没有正在播放的书」。
     */
    fun stopAndClear() {
        playlistLoadJob?.cancel()
        playlistLoadJob = null
        activeBook = null
        activeFiles = emptyList()
        loadedStartIndex = 0
        loadedEndIndex = -1
        val c = controller
        if (c == null) {
            _state.value = PlayerUiState()
            return
        }
        c.stop()
        c.clearMediaItems()
        _state.value = _state.value.copy(
            playing = false,
            bookId = 0,
            fileIndex = 0,
            title = "",
            bookTitle = "",
            artist = "",
            coverUri = null,
            positionMs = 0,
            durationMs = 0,
            itemCount = 0,
            sleepEndAt = 0,
            error = null,
        )
        sleepEndOfFileIndex = -1
    }

    /**
     * “本集播完”型定时在 UI 侧的哨兵值。
     *
     * 它没有墙钟截止时刻，只能靠集号/位置推断是否已经生效；用 -1 与“未开启(0)”和
     * “时间型(>0)”区分开，[com.shengyue.audiobook.ui.player.PlayerScreen] 的
     * `sleepEndAt != 0L` 判断因此仍然成立，不需要改动 UI。
     */
    private fun endOfFileSleepReached(player: Player): Boolean {
        if (sleepEndOfFileIndex < 0) return false
        if (player.currentMediaItemIndex > sleepEndOfFileIndex) return true
        val duration = player.duration
        return duration > 0 && player.currentPosition >= duration - 800
    }

    /**
     * 与 PlaybackService.parseMediaId 保持同一套约定：
     * 播放列表项是 `"bookId:fileIndex"`，媒体库条目是 `"book:bookId"`。
     * 旧写法 `substringBefore(':')` 对 "book:12" 会得到 0（UI 认为“没有正在播放的书”），
     * 两边解析必须同步，否则显示的集号和落盘的集号会错位。
     */
    private fun parseMediaId(mediaId: String?): Pair<Long, Int> {
        if (mediaId.isNullOrEmpty()) return 0L to 0
        val libraryItem = mediaId.startsWith("book:")
        val body = if (libraryItem) mediaId.removePrefix("book:") else mediaId
        val parts = body.split(':')
        val id = parts.getOrNull(0)?.toLongOrNull() ?: return 0L to 0
        val index = if (libraryItem) 0 else parts.getOrNull(1)?.toIntOrNull() ?: 0
        return id to index
    }

    private fun buildMediaItem(book: BookEntity, file: BookFileEntity): MediaItem =
        MediaItem.Builder()
            .setUri(file.uri)
            .setMediaId("${book.id}:${file.index}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(AudioFormats.displayName(file.name))
                    .setArtist(book.author)
                    .setAlbumTitle(book.title)
                    .setArtworkUri(book.coverUri?.toUri())
                    .build()
            )
            .build()

    fun playBook(book: BookEntity, files: List<BookFileEntity>, startFileIndex: Int = book.currentFileIndex, startPositionMs: Long = book.currentPositionMs): Boolean {
        val c = controller ?: return false
        if (files.isEmpty()) return false
        // 请求级幂等：双击书卡或两个 PlayerViewModel 同时起播时，只允许一次真正 setMediaItems，
        // 否则先 setMediaItems+play 的实例会被后来的实例重置队列，听感上就是“从头重启”。
        val now = android.os.SystemClock.elapsedRealtime()
        if (book.id == lastPlayBookId && now - lastPlayBookAt < 800L) return false
        lastPlayBookId = book.id
        lastPlayBookAt = now

        playlistLoadJob?.cancel()
        activeBook = book
        activeFiles = files

        val index = startFileIndex.coerceIn(0, files.lastIndex)
        if (files.size <= IMMEDIATE_PLAYLIST_THRESHOLD) {
            val items = files.map { buildMediaItem(book, it) }
            loadedStartIndex = 0
            loadedEndIndex = files.lastIndex
            c.setMediaItems(items, index, startPositionMs)
            c.setPlaybackSpeed(book.playbackSpeed.coerceIn(0.5f, 3.0f))
            c.prepare()
            c.play()
            return true
        }

        // 大型有声书（如数千集）：先仅加载当前这一集立即起播，避免主线程/Binder 一次性传输数千个 MediaItem 卡死。
        loadedStartIndex = index
        loadedEndIndex = index
        c.setMediaItems(listOf(buildMediaItem(book, files[index])), 0, startPositionMs)
        c.setPlaybackSpeed(book.playbackSpeed.coerceIn(0.5f, 3.0f))
        c.prepare()
        c.play()

        // 后台分批补齐前后剧集，保证上一集/下一集与自动连播无缝衔接，同时不阻塞主线程。
        playlistLoadJob = scope.launch {
            // 先补紧邻的后 20 集和前 5 集
            val nextEnd = minOf(files.lastIndex, index + 20)
            if (nextEnd > loadedEndIndex) {
                val batch = withContext(Dispatchers.Default) {
                    (loadedEndIndex + 1..nextEnd).map { buildMediaItem(book, files[it]) }
                }
                if (controller === c && activeBook?.id == book.id) {
                    c.addMediaItems(batch)
                    loadedEndIndex = nextEnd
                }
            }
            val prevStart = maxOf(0, index - 5)
            if (prevStart < loadedStartIndex) {
                val batch = withContext(Dispatchers.Default) {
                    (prevStart until loadedStartIndex).map { buildMediaItem(book, files[it]) }
                }
                if (controller === c && activeBook?.id == book.id) {
                    c.addMediaItems(0, batch)
                    loadedStartIndex = prevStart
                }
            }
            // 再分批向后补齐剩余剧集
            while (loadedEndIndex < files.lastIndex) {
                delay(40)
                if (controller !== c || activeBook?.id != book.id) return@launch
                val end = minOf(files.lastIndex, loadedEndIndex + PLAYLIST_BATCH_SIZE)
                val batch = withContext(Dispatchers.Default) {
                    (loadedEndIndex + 1..end).map { buildMediaItem(book, files[it]) }
                }
                if (controller === c && activeBook?.id == book.id) {
                    c.addMediaItems(batch)
                    loadedEndIndex = end
                }
            }
            // 最后分批向前补齐开头剧集
            while (loadedStartIndex > 0) {
                delay(40)
                if (controller !== c || activeBook?.id != book.id) return@launch
                val start = maxOf(0, loadedStartIndex - PLAYLIST_BATCH_SIZE)
                val batch = withContext(Dispatchers.Default) {
                    (start until loadedStartIndex).map { buildMediaItem(book, files[it]) }
                }
                if (controller === c && activeBook?.id == book.id) {
                    c.addMediaItems(0, batch)
                    loadedStartIndex = start
                }
            }
        }
        return true
    }

    fun playPause() {
        val c = controller ?: return
        // 这里不做时间窗去抖：连点“暂停→播放”是合法操作，按时间丢弃会表现为“点了没反应”。
        // 重复播放的真正根因（重复导航 + 重复 playBook）已在导航层与 playBook 幂等层解决。
        // 具体分支与桌面小组件共用 PlayPauseAction，保证两条入口行为一致。
        PlayPauseAction.toggle(c)
    }

    fun play() {
        controller?.play()
    }

    fun pause() {
        controller?.pause()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0))
    }

    fun seekToItem(index: Int, positionMs: Long = 0) {
        val c = controller ?: return
        val files = activeFiles
        val book = activeBook
        if (book != null && files.isNotEmpty() && loadedEndIndex >= loadedStartIndex) {
            val target = index.coerceIn(0, files.lastIndex)
            if (target in loadedStartIndex..loadedEndIndex) {
                c.seekTo(target - loadedStartIndex, positionMs.coerceAtLeast(0))
            } else {
                // 目标章节尚未后台加载到位：以目标集为锚点立即切换并重启分批填充
                lastPlayBookId = 0L
                playBook(book, files, target, positionMs.coerceAtLeast(0))
            }
            return
        }
        val count = c.mediaItemCount
        if (count <= 0) return
        c.seekTo(index.coerceIn(0, count - 1), positionMs.coerceAtLeast(0))
    }

    fun rewind(ms: Long = 15_000) {
        val c = controller ?: return
        c.seekTo((c.currentPosition - ms).coerceAtLeast(0))
    }

    fun forward(ms: Long = 30_000) {
        val c = controller ?: return
        val max = c.duration.coerceAtLeast(0)
        c.seekTo((c.currentPosition + ms).coerceAtMost(if (max > 0) max else Long.MAX_VALUE))
    }

    fun next() = controller?.seekToNextMediaItem()
    fun previous() = controller?.seekToPreviousMediaItem()

    fun updateCoverUri(coverUri: String) {
        activeBook = activeBook?.copy(coverUri = coverUri)
        if (_state.value.bookId != 0L) {
            _state.value = _state.value.copy(coverUri = coverUri)
        }
    }

    fun setSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed.coerceIn(0.5f, 3.0f))
    }

    fun setSleepTimer(minutes: Int, endOfFile: Boolean) {
        val c = controller ?: return
        val command = SessionCommand(PlaybackService.COMMAND_SLEEP_START, Bundle.EMPTY)
        // 命令没被 session 授权时 sendCustomCommand 只会被静默丢弃，UI 却以为已开始计时。
        // 先确认可用再点亮“定时中”，避免出现界面在计时、服务端根本没定时的假状态。
        if (!c.isSessionCommandAvailable(command)) return
        val args = Bundle().apply {
            putInt(PlaybackService.EXTRA_SLEEP_MINUTES, minutes)
            putBoolean(PlaybackService.EXTRA_SLEEP_END_OF_FILE, endOfFile)
        }
        c.sendCustomCommand(command, args)
        sleepEndOfFileIndex = if (endOfFile) c.currentMediaItemIndex else -1
        _state.value = _state.value.copy(
            sleepEndAt = if (endOfFile) END_OF_FILE_SENTINEL else System.currentTimeMillis() + minutes * 60_000L,
        )
    }

    fun stopSleepTimer() {
        val c = controller
        val command = SessionCommand(PlaybackService.COMMAND_SLEEP_STOP, Bundle.EMPTY)
        if (c != null && c.isSessionCommandAvailable(command)) {
            c.sendCustomCommand(command, Bundle.EMPTY)
        }
        sleepEndOfFileIndex = -1
        _state.value = _state.value.copy(sleepEndAt = 0)
    }

    private companion object {
        /** 见 [endOfFileSleepReached]。 */
        const val END_OF_FILE_SENTINEL = -1L

        /** 断线后最多重连次数与退避间隔，避免服务反复崩溃时无限重建 binder 代理。 */
        const val IMMEDIATE_PLAYLIST_THRESHOLD = 40
        const val PLAYLIST_BATCH_SIZE = 100
        const val MAX_RECONNECT_ATTEMPTS = 3
        val RECONNECT_BACKOFF_MS = longArrayOf(500L, 1_000L, 2_000L)
    }
}
