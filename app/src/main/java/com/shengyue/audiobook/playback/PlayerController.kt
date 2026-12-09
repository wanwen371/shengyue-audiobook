package com.shengyue.audiobook.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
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

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /** playBook 幂等窗口：记录上一次真正起播的书籍与时间戳。 */
    private var lastPlayBookId = 0L
    private var lastPlayBookAt = 0L

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            controller?.let { publish(it) }
        }
    }

    suspend fun connect() {
        if (controller != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future: ListenableFuture<MediaController> = MediaController.Builder(appContext, token).buildAsync()
        val c = suspendCancellableCoroutine { cont ->
            future.addListener({
                runCatching { future.get() }
                    .onSuccess { cont.resume(it) }
                    .onFailure { cont.resumeWith(Result.failure(it)) }
            }, appContext.mainExecutor)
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

    fun release() {
        ticker?.cancel()
        ticker = null
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        _state.value = PlayerUiState()
    }

    private fun publish(player: Player) {
        val mediaId = player.currentMediaItem?.mediaId
        val bookId = mediaId?.substringBefore(':')?.toLongOrNull() ?: 0L
        val index = mediaId?.substringAfter(':')?.toIntOrNull() ?: 0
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
            sleepEndAt = _state.value.sleepEndAt,
        )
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
        controller?.seekTo(index.coerceIn(0, (controller?.mediaItemCount ?: 1) - 1), positionMs)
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
        val args = Bundle().apply {
            putInt(PlaybackService.EXTRA_SLEEP_MINUTES, minutes)
            putBoolean(PlaybackService.EXTRA_SLEEP_END_OF_FILE, endOfFile)
        }
        c.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_SLEEP_START, Bundle.EMPTY), args)
        _state.value = _state.value.copy(
            sleepEndAt = if (endOfFile) -1 else System.currentTimeMillis() + minutes * 60_000L,
        )
    }

    fun stopSleepTimer() {
        controller?.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_SLEEP_STOP, Bundle.EMPTY), Bundle.EMPTY)
        _state.value = _state.value.copy(sleepEndAt = 0)
    }
}
