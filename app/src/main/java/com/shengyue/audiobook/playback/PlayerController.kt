package com.shengyue.audiobook.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /** playBook 幂等窗口：记录上一次真正起播的书籍与时间戳。 */
    private var lastPlayBookId = 0L
    private var lastPlayBookAt = 0L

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
            ticker = scope.launch {
                while (true) {
                    delay(400)
                    controller?.let { publish(it) }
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
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = player.duration.coerceAtLeast(0),
            speed = player.playbackParameters.speed,
            itemCount = player.mediaItemCount,
            sleepEndAt = sleepEndAt,
        )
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

    fun playBook(book: BookEntity, files: List<BookFileEntity>, startFileIndex: Int = book.currentFileIndex, startPositionMs: Long = book.currentPositionMs): Boolean {
        val c = controller ?: return false
        if (files.isEmpty()) return false
        // 请求级幂等：双击书卡或两个 PlayerViewModel 同时起播时，只允许一次真正 setMediaItems，
        // 否则先 setMediaItems+play 的实例会被后来的实例重置队列，听感上就是“从头重启”。
        val now = android.os.SystemClock.elapsedRealtime()
        if (book.id == lastPlayBookId && now - lastPlayBookAt < 800L) return false
        lastPlayBookId = book.id
        lastPlayBookAt = now
        val items = files.map { file ->
            MediaItem.Builder()
                .setUri(file.uri)
                .setMediaId("${book.id}:${file.index}")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(file.name)
                        .setArtist(book.author)
                        .setAlbumTitle(book.title)
                        .build()
                )
                .build()
        }
        val index = startFileIndex.coerceIn(0, items.lastIndex)
        c.setMediaItems(items, index, startPositionMs)
        c.setPlaybackSpeed(book.playbackSpeed.coerceIn(0.5f, 3.0f))
        c.prepare()
        c.play()
        // 返回 true 表示本次真正发起了起播；调用方据此决定是否置“只自动起播一次”门闩。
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
        val count = c.mediaItemCount
        // 空队列时 (count - 1) 是 -1，coerceIn(0, -1) 会抛 IllegalArgumentException：
        // 书刚被删除 / 文件列表为空时点章节或书签就会直接崩。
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
    }
}
