package com.shengyue.audiobook.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.shengyue.audiobook.AudiobookApp
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.util.AutoRewind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/**
 * Foreground media service built on Media3's MediaLibraryService.
 *
 * Responsibilities:
 *  - owns ExoPlayer and the media session (notification, lock screen, Bluetooth, Android Auto)
 *  - persists playback progress and listening statistics into Room
 *  - implements the sleep timer with a fade-out ramp, matching the original app's concept
 *  - applies equalizer / volume boost / skip-silence / speed settings
 */
class PlaybackService : MediaLibraryService() {

    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private lateinit var equalizer: EqualizerManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var sleepJob: Job? = null
    private var sleepEndAt = 0L
    private var sleepEndOfFile = false
    private var pausedAt = 0L
    private var sessionStartedAt = 0L
    private var sessionStartPosition = 0L
    private var currentSpeed = 1.0f

    private var skipSilence = false
    private var autoRewindMode = "medium"
    private var fadeOut = true
    private var volumeBoost = 0
    private var eqBands = listOf(0, 0, 0, 0, 0)
    private var eqBalance = 0f

    private val bookId: Long
        get() = currentMediaId()?.substringBefore(':')?.toLongOrNull() ?: 0L

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        equalizer = EqualizerManager(player)
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(openPlayerIntent())
            .build()

        val container = (application as AudiobookApp).container
        scope.launch {
            container.settings.skipSilence.collectLatest {
                skipSilence = it
                player.skipSilenceEnabled = it
            }
        }
        scope.launch {
            container.settings.autoRewind.collectLatest { autoRewindMode = it }
        }
        scope.launch {
            container.settings.fadeOut.collectLatest { fadeOut = it }
        }
        scope.launch {
            container.settings.volumeBoostDb.collectLatest {
                volumeBoost = it
                equalizer.applyBoost(it)
            }
        }
        scope.launch {
            container.settings.equalizerBands.collectLatest {
                eqBands = it
                equalizer.applyBands(it)
            }
        }
        scope.launch {
            container.settings.equalizerBalance.collectLatest {
                eqBalance = it
                equalizer.applyBalance(it)
            }
        }

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                persistProgress()
                sessionStartedAt = System.currentTimeMillis()
                sessionStartPosition = player.currentPosition
            }

            /**
             * 记录当前倍速。
             *
             * 之前 currentSpeed 声明后从未赋值，导致 2× 播放时统计只记一半时长、
             * sessions.speed 恒为 1.0。倍速变化时同步更新即可。
             */
            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                currentSpeed = playbackParameters.speed
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val container = (application as AudiobookApp).container
                if (isPlaying) {
                    currentSpeed = player.playbackParameters.speed
                    maybeAutoRewind()
                    sessionStartedAt = System.currentTimeMillis()
                    sessionStartPosition = player.currentPosition
                } else {
                    pausedAt = System.currentTimeMillis()
                    persistProgress()
                    recordSession()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    persistProgress(finished = true)
                    recordSession()
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                equalizer.ensureAttached()
                equalizer.applyBands(eqBands)
                equalizer.applyBalance(eqBalance)
                equalizer.applyBoost(volumeBoost)
            }
        })

        scope.launch {
            while (true) {
                delay(5_000)
                if (player.isPlaying) {
                    persistProgress()
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.isPlaying) stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        sleepJob?.cancel()
        runCatching { recordSession() }
        equalizer.release()
        session.release()
        player.release()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            // 与 PlayerController 共用 PlayPauseAction：小组件在 ENDED/IDLE 下也能正确重播或 prepare，
            // 不再出现“播完后点小组件播放键没有反应”。
            ACTION_PLAY_PAUSE -> PlayPauseAction.toggle(player)
            ACTION_REWIND -> player.seekTo((player.currentPosition - 15_000).coerceAtLeast(0))
            ACTION_FORWARD -> player.seekTo((player.currentPosition + 30_000).coerceAtMost(player.duration.coerceAtLeast(0)))
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun currentMediaId(): String? = player.currentMediaItem?.mediaId

    private fun maybeAutoRewind() {
        if (pausedAt == 0L) return
        val pauseSeconds = (System.currentTimeMillis() - pausedAt) / 1000
        pausedAt = 0L
        if (pauseSeconds < 1) return
        val seconds = AutoRewind.secondsFor(pauseSeconds, autoRewindMode)
        val target = (player.currentPosition - seconds * 1000L).coerceAtLeast(0)
        player.seekTo(target)
    }

    private fun persistProgress(finished: Boolean = false) {
        val id = bookId
        if (id == 0L) return
        val index = currentMediaId()?.substringAfter(':')?.toIntOrNull() ?: 0
        val position = if (finished) 0L else player.currentPosition
        val container = (application as AudiobookApp).container
        scope.launch(Dispatchers.IO) {
            container.database.bookDao().updateProgress(id, if (finished) 0 else index, position)
            if (finished) container.database.bookDao().updateState(id, com.shengyue.audiobook.data.db.BookState.FINISHED)
        }
    }

    private fun recordSession() {
        val id = bookId
        if (id == 0L || sessionStartedAt == 0L) return
        val listened = ((System.currentTimeMillis() - sessionStartedAt) * currentSpeed).roundToLong()
        val started = sessionStartedAt
        sessionStartedAt = 0L
        val container = (application as AudiobookApp).container
        scope.launch(Dispatchers.IO) {
            container.stats.record(id, started, System.currentTimeMillis(), listened, currentSpeed)
        }
    }

    private fun openPlayerIntent(): PendingIntent {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: Intent()
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    // ---- Sleep timer -------------------------------------------------------

    private fun startSleepTimer(minutes: Int, endOfFile: Boolean) {
        sleepJob?.cancel()
        sleepEndOfFile = endOfFile
        sleepEndAt = if (endOfFile) 0 else System.currentTimeMillis() + minutes * 60_000L
        player.volume = 1f
        sleepJob = scope.launch {
            while (true) {
                delay(500)
                if (sleepEndOfFile) {
                    val duration = player.duration
                    val isLast = player.currentMediaItemIndex == player.mediaItemCount - 1
                    if (isLast && duration > 0 && player.currentPosition >= duration - 800) {
                        finishSleep()
                        return@launch
                    }
                } else {
                    val remaining = sleepEndAt - System.currentTimeMillis()
                    if (remaining <= 0) {
                        finishSleep()
                        return@launch
                    }
                    if (fadeOut && remaining <= 30_000) {
                        player.volume = (remaining / 30_000f).coerceIn(0f, 1f)
                    } else {
                        player.volume = 1f
                    }
                }
            }
        }
    }

    private fun finishSleep() {
        player.pause()
        player.volume = 1f
        sleepEndAt = 0
        sleepEndOfFile = false
        persistProgress()
    }

    private fun stopSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        sleepEndAt = 0
        sleepEndOfFile = false
        player.volume = 1f
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(COMMAND_SLEEP_START, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_SLEEP_STOP, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                COMMAND_SLEEP_START -> {
                    startSleepTimer(args.getInt(EXTRA_SLEEP_MINUTES, 15), args.getBoolean(EXTRA_SLEEP_END_OF_FILE, false))
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                COMMAND_SLEEP_STOP -> {
                    stopSleepTimer()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(MediaMetadata.Builder().setTitle("声阅有声书").setIsBrowsable(true).setIsPlayable(false).build())
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val container = (application as AudiobookApp).container
            return Futures.immediateFuture(
                LibraryResult.ofItemList(childrenFor(container, parentId), params)
            )
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val container = (application as AudiobookApp).container
            val requested = mediaItems.firstOrNull() ?: return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            val expanded = expandBook(container, requested.mediaId)
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(expanded, startIndex.coerceIn(0, expanded.size - 1), startPositionMs)
            )
        }
    }

    private fun childrenFor(container: com.shengyue.audiobook.AppContainer, parentId: String): ImmutableList<MediaItem> {
        val books = kotlinx.coroutines.runBlocking { container.database.bookDao().getAll() }
        val filtered = when (parentId) {
            CATEGORY_NEW -> books.filter { it.state == com.shengyue.audiobook.data.db.BookState.NEW }
            CATEGORY_STARTED -> books.filter { it.state == com.shengyue.audiobook.data.db.BookState.STARTED }
            CATEGORY_FINISHED -> books.filter { it.state == com.shengyue.audiobook.data.db.BookState.FINISHED }
            else -> books
        }
        return ImmutableList.copyOf(filtered.map { book ->
            MediaItem.Builder()
                .setMediaId("book:${book.id}")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(book.title)
                        .setArtist(book.author)
                        .setIsBrowsable(true)
                        .setIsPlayable(true)
                        .build()
                )
                .build()
        })
    }

    private fun expandBook(container: com.shengyue.audiobook.AppContainer, mediaId: String): List<MediaItem> {
        val rawId = mediaId.removePrefix("book:").substringBefore(':').toLongOrNull() ?: return emptyList()
        val book = kotlinx.coroutines.runBlocking { container.database.bookDao().getById(rawId) } ?: return emptyList()
        val files = kotlinx.coroutines.runBlocking { container.database.bookFileDao().getForBook(rawId) }
        return files.map { file ->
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
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.shengyue.audiobook.WIDGET_PLAY_PAUSE"
        const val ACTION_REWIND = "com.shengyue.audiobook.WIDGET_REWIND"
        const val ACTION_FORWARD = "com.shengyue.audiobook.WIDGET_FORWARD"

        const val COMMAND_SLEEP_START = "com.shengyue.audiobook.SLEEP_START"
        const val COMMAND_SLEEP_STOP = "com.shengyue.audiobook.SLEEP_STOP"
        const val EXTRA_SLEEP_MINUTES = "minutes"
        const val EXTRA_SLEEP_END_OF_FILE = "endOfFile"

        const val ROOT_ID = "__ROOT__"
        const val CATEGORY_NEW = "__NEW__"
        const val CATEGORY_STARTED = "__STARTED__"
        const val CATEGORY_FINISHED = "__FINISHED__"
    }
}
