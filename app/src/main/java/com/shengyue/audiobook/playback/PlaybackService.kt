package com.shengyue.audiobook.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.shengyue.audiobook.AppContainer
import com.shengyue.audiobook.AudiobookApp
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookFileEntity
import com.shengyue.audiobook.data.db.BookState
import com.shengyue.audiobook.util.AudioFormats
import com.shengyue.audiobook.util.AutoRewind
import com.shengyue.audiobook.widget.PlayerWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    /**
     * 服务工作协程的作用域。
     *
     * 注意：它必须在 [onDestroy] 里取消。之前这个 scope 从创建到进程结束都没人取消，
     * 「5 秒轮询」的 while(true) 在服务销毁后仍然活着，既泄漏 Service 实例，
     * 又会继续访问已经 release 的 player。
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * 进度/统计的统一写库线程（单线程）。
     *
     * 之前每条写入都丢给 Dispatchers.IO 的共享线程池，多线程之间不保证顺序：
     * 换集瞬间「新集 0 秒」和「旧集 30 分」两次写在极端情况下可能后发先至，
     * 把刚存好的进度覆盖回去。收敛到单线程后顺序与调用顺序一致。
     */
    private val dbDispatcher = Dispatchers.IO.limitedParallelism(1)

    private var sleepJob: Job? = null
    private var sleepEndAt = 0L
    private var sleepEndOfFile = false

    /** 开启“本集播完”定时时正在播的集号，用于判断这一集是否已经结束。 */
    private var sleepEndOfFileIndex = -1

    private var pausedAt = 0L

    /** 当前这段收听会话属于哪本书；换书/暂停后清零，避免把时长记到下一本书头上。 */
    private var sessionBookId = 0L
    private var sessionStartedAt = 0L
    private var currentSpeed = 1.0f

    /** 最近一次成功取到的播放位置快照，用于换书时落盘“上一本书”的进度（见 persistSnapshotProgress）。 */
    private var lastPersistedBookId = 0L
    private var lastPersistedIndex = 0
    private var lastPersistedPosition = 0L

    /** 上一次推给桌面小组件的信号，用于去重（避免每 5 秒/每次回调都重建 RemoteViews）。 */
    private var lastWidgetSignal: String? = null

    private var autoRewindMode = "medium"
    private var fadeOut = true
    private var volumeBoost = 0
    private var eqBands = listOf(0, 0, 0, 0, 0)
    private var eqBalance = 0f

    private val bookId: Long
        get() = parseMediaId(currentMediaId()).first

    private fun currentMediaId(): String? = player.currentMediaItem?.mediaId

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // 先把上一段收听时长结账再重置起点：旧实现只重置 sessionStartedAt，
            // 每跨一集就把上一整集的时长丢掉（30 集的书能少记十几个小时）。
            recordSession()
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                // 换书时 currentMediaItem 已经指向新队列、currentPosition 也已经是新队列的起点，
                // 此时 persistProgress() 会把新书刚读出来的进度写成 0；改为落盘上一本书的快照。
                persistSnapshotProgress()
            } else {
                // 同一本书内自动换集：新集号 + 0 位置就是正确进度。
                persistProgress()
            }
            // 只有真的在播才开启新会话；暂停状态下换集不应该产生一段“暂停时长”。
            val playing = player.isPlaying
            sessionStartedAt = if (playing) System.currentTimeMillis() else 0L
            sessionBookId = if (playing) bookId else 0L
            refreshWidgetIfNeeded()
        }

        /**
         * 播放失败上报。
         *
         * 文件损坏、SAF 授权失效、解码不支持时 ExoPlayer 只会停下并回调这里；之前完全没接，
         * 界面表现为「点了播放一直没反应」，用户只能反复重试。错误通过
         * [MediaSession.setSessionExtras] 传给控制器：会话 extras 是 Media3 里
         * 「服务 → 所有控制器」的官方单向通道，不需要再定义一套自定义命令。
         */
        override fun onPlayerError(error: PlaybackException) {
            publishPlaybackError(describePlaybackError(error))
            recordSession()
            refreshWidgetIfNeeded()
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
            if (isPlaying) {
                currentSpeed = player.playbackParameters.speed
                maybeAutoRewind()
                sessionBookId = bookId
                sessionStartedAt = System.currentTimeMillis()
            } else {
                // 只有「READY 状态下停住」才算一次真正的暂停（用户点暂停 / 音频焦点被抢占）。
                // 换集瞬间会短暂进入 BUFFERING 且 isPlaying 也变 false，把它当成暂停的话，
                // 每次自动换集后都会莫名其妙回退几秒；ENDED/IDLE 同理不该触发自动回退。
                // 同一个 READY 判据也决定要不要落盘：
                //  - ENDED 时 onPlaybackStateChanged 已经写过「FINISHED + 进度归零」，再写一次会把
                //    进度改成「最后一集 + 文件末尾」，已听完的书重新打开就卡在结尾；
                //  - 刚换队列/还在缓冲时 currentPosition 可能还是 0，写下去会把上次进度清空。
                if (player.playbackState == Player.STATE_READY) {
                    pausedAt = System.currentTimeMillis()
                    persistProgress()
                }
                recordSession()
            }
            refreshWidgetIfNeeded()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                persistProgress(finished = true)
                recordSession()
            } else if (playbackState == Player.STATE_READY) {
                // 能走到 READY 说明当前媒体项已经能正常解码：清掉上一次的错误提示，
                // 否则用户换一集播好了，界面还挂着上一集的「文件已损坏」。
                publishPlaybackError(null)
            }
            refreshWidgetIfNeeded()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            equalizer.ensureAttached()
            equalizer.applyBands(eqBands)
            equalizer.applyBalance(eqBalance)
            equalizer.applyBoost(volumeBoost)
        }
    }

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
            // 有声书是长时间纯音频场景：息屏后 CPU 休眠会拖住音频输出，需要本地唤醒锁
            // （Manifest 已声明 WAKE_LOCK）。缺了它，部分机型锁屏几分钟后播放会停。
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        equalizer = EqualizerManager(player)
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(openPlayerIntent())
            .build()

        val container = (application as AudiobookApp).container
        scope.launch {
            container.settings.skipSilence.collectLatest {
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

        // 正在播放的书被删除时收尾。
        //
        // 删除书籍只会删库里的行，ExoPlayer 队列仍然握着那本书的 mediaId 与 SAF uri：
        // 不处理的话播放器会继续「播放」一本已经不存在的书，迷你播放器 / 通知 / 车机
        // 都指向它（点进去是空白页），进度也会继续写到一个已删除的 id 上。
        // 用 books 表的 Flow 监听而不是 5 秒轮询：删除一定会触发一次发射，代价只是一次
        // 内存里的 id 比对。
        scope.launch {
            container.database.bookDao().observeAll().collect { books ->
                val playingBookId = parseMediaId(currentMediaId()).first
                if (playingBookId != 0L && books.none { it.id == playingBookId }) {
                    player.stop()
                    player.clearMediaItems()
                }
            }
        }

        player.addListener(playerListener)

        scope.launch {
            while (true) {
                delay(5_000)
                // 只在真正出声时定时落盘；暂停/播完分别由 onIsPlayingChanged / onPlaybackStateChanged 处理。
                // 循环本身随 scope 在 onDestroy 取消，不再泄漏。
                if (player.isPlaying) {
                    persistProgress()
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // MediaSessionService 的父类实现已经覆盖两种情况：
        //  - 前台播放中划掉任务 → 保持播放；
        //  - 暂停/缓冲（未真正出声）划掉任务 → 暂停全部播放器并 stopSelf。
        // 之前这里额外调用 stopSelf()，在缓冲期（isPlaying=false 但已进前台）会把前台通知
        // 留在“已请求停止、但仍绑定”的半停止状态，反而清不掉。交给父类即可。
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        sleepJob?.cancel()
        sleepJob = null
        // 先写最后一段进度与统计，再取消 scope。顺序反过来时，onDestroy 里 launch 出去的
        // 协程会随 scope 一起被取消，最多 5 秒的进度和整段听书时长都会丢。
        val shutdownScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        recordSession(shutdownScope)
        // 只在位置可信时写最后一次进度：刚 setMediaItems 还没起播时位置是 0，写了会清空历史进度；
        // ENDED 时进度已被「FINISHED + 归零」写过，再写一次会把已听完的书改回“最后一集末尾”。
        val state = player.playbackState
        if (state == Player.STATE_READY || (state != Player.STATE_ENDED && player.currentPosition > 0L)) {
            persistProgress(targetScope = shutdownScope)
        }
        player.removeListener(playerListener)
        scope.cancel()
        equalizer.release()
        session.release()
        player.release()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            // 与 PlayerController 共用 PlayPauseAction：小组件在 ENDED/IDLE 下也能正确重播或 prepare，
            // 不再出现“播完后点小组件播放键没有反应”。
            ACTION_PLAY_PAUSE -> {
                if (player.mediaItemCount == 0) {
                    // 进程被系统回收后从小组件按播放：服务里的 ExoPlayer 是空队列，
                    // toggle 只会空转（prepare/play 都没有可播内容），这里恢复最近播放的书。
                    resumeLastPlayedBook()
                } else {
                    PlayPauseAction.toggle(player)
                }
            }
            ACTION_REWIND -> if (player.mediaItemCount > 0) {
                player.seekTo((player.currentPosition - 15_000).coerceAtLeast(0))
            }
            ACTION_FORWARD -> if (player.mediaItemCount > 0) {
                // duration 未知时是 C.TIME_UNSET（负数）。之前 coerceAtLeast(0) 会把它变成 0，
                // 「快进 30 秒」直接变成「跳回开头」，缓冲期按一下就会重播。
                val duration = player.duration
                val target = player.currentPosition + 30_000
                player.seekTo(if (duration > 0) target.coerceAtMost(duration) else target)
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    // ---- 错误上报 / 小组件刷新 ---------------------------------------------

    /**
     * 把播放错误写进会话 extras（空值表示清除）。
     *
     * 选 [MediaSession.setSessionExtras] 而不是自定义 SessionCommand：后者要求控制器额外实现
     * [androidx.media3.session.MediaController.Listener] 的 onCustomCommand，服务端还要逐个
     * 控制器下发；extras 是会话级的单向状态，控制器随时 `sessionExtras` 读取，天然可重放
     * （新连上的控制器也能看到最后一次错误）。
     */
    private fun publishPlaybackError(message: String?) {
        val extras = Bundle()
        if (!message.isNullOrBlank()) extras.putString(EXTRA_PLAYBACK_ERROR, message)
        runCatching { session.setSessionExtras(extras) }
    }

    /**
     * 把 [PlaybackException] 翻成一句用户能看懂的话。
     *
     * 这里按 `errorCodeName`（字符串常量名）分支而不是 `errorCode` 的整型常量：Media3 每个版本
     * 都会新增错误码，写死常量名容易随版本漂移，而 errorCodeName 是官方文档化的稳定名字。
     */
    private fun describePlaybackError(error: PlaybackException): String = when (error.errorCodeName) {
        "ERROR_CODE_IO_FILE_NOT_FOUND" -> "音频文件不存在，可能已被删除或移出存储"
        "ERROR_CODE_IO_NO_PERMISSION" -> "无权读取音频文件，存储授权可能已失效，请重新导入"
        "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED",
        "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT" -> "网络连接失败，暂时无法播放"
        "ERROR_CODE_IO_BAD_HTTP_STATUS" -> "音频地址返回错误，暂时无法播放"
        "ERROR_CODE_PARSING_CONTAINER_MALFORMED",
        "ERROR_CODE_PARSING_MANIFEST_MALFORMED" -> "音频文件已损坏，无法解析"
        "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED",
        "ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED" -> "不支持该音频格式"
        "ERROR_CODE_DECODER_INIT_FAILED",
        "ERROR_CODE_DECODING_FAILED",
        "ERROR_CODE_DECODING_FORMAT_UNSUPPORTED",
        "ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES" -> "解码失败，当前设备可能不支持该音频编码"
        else -> "播放失败（${error.errorCodeName}）"
    }

    /**
     * 通知桌面小组件刷新。
     *
     * 小组件读的是 App 级 [com.shengyue.audiobook.playback.PlayerController] 的 StateFlow，
     * 而 MediaController 的回调（publish）比服务侧的 Player.Listener 晚一拍：
     * 立刻刷新会刷出上一帧的标题/播放图标。延迟 300ms 再刷，既能拿到新状态，
     * 又远低于用户可感知的延迟。
     *
     * 去重是必须的：onIsPlayingChanged / onMediaItemTransition / onPlaybackStateChanged
     * 在一次切集里会连着触发，不去重就会在几百毫秒内堆出多轮 RemoteViews 更新。
     */
    private fun refreshWidgetIfNeeded() {
        val key = "${currentMediaId()}|${player.playbackState}|${player.isPlaying}"
        if (key == lastWidgetSignal) return
        lastWidgetSignal = key
        scope.launch {
            delay(300)
            PlayerWidgetProvider.refresh(this@PlaybackService)
        }
    }

    private fun maybeAutoRewind() {
        if (pausedAt == 0L) return
        val pauseSeconds = (System.currentTimeMillis() - pausedAt) / 1000
        pausedAt = 0L
        if (pauseSeconds < 1) return
        val seconds = AutoRewind.secondsFor(pauseSeconds, autoRewindMode)
        val target = (player.currentPosition - seconds * 1000L).coerceAtLeast(0)
        player.seekTo(target)
    }

    private fun persistProgress(finished: Boolean = false, targetScope: CoroutineScope = scope) {
        val mediaId = currentMediaId() ?: return
        val (id, index) = parseMediaId(mediaId)
        if (id == 0L) return
        val position = if (finished) 0L else player.currentPosition.coerceAtLeast(0L)
        // 自动换集瞬间 currentPosition 有可能还是上一集的读数；若它超过本集时长，写进库后
        // 下次恢复播放会被 ExoPlayer 直接顶到文件末尾，表现为「一打开就跳到下一集」。
        val duration = player.duration
        val safePosition = if (finished || duration <= 0) position else position.coerceAtMost(duration)
        if (!finished) {
            lastPersistedBookId = id
            lastPersistedIndex = index
            lastPersistedPosition = safePosition
        }
        val container = (application as AudiobookApp).container
        targetScope.launch(dbDispatcher) {
            if (finished) {
                // 顺序很重要：先标 FINISHED 再清零进度。反过来的话，两条 SQL 之间进程被杀，
                // 书会停在「在听 + 进度 0」，既显示成没听完又会从头开始。
                container.database.bookDao().updateState(id, BookState.FINISHED)
                container.database.bookDao().updateProgress(id, 0, 0L)
            } else {
                container.database.bookDao().updateProgress(id, index, safePosition)
            }
        }
    }

    /**
     * 用「上一次轮询到的位置」落盘。
     *
     * onMediaItemTransition 触发时 player 已经切到新队列，currentPosition 是新队列的起点；
     * 这时调用 persistProgress() 会把新书刚读出的进度写成 0。
     */
    private fun persistSnapshotProgress() {
        val id = lastPersistedBookId
        if (id == 0L) return
        // 同书重播（也是 PLAYLIST_CHANGED）时，快照里的位置是上一轮的旧进度，
        // 写回去会把刚开始的这一轮覆盖成“上次听到的地方”，所以跳过。
        if (id == bookId) return
        val index = lastPersistedIndex
        val position = lastPersistedPosition
        val container = (application as AudiobookApp).container
        scope.launch(dbDispatcher) {
            container.database.bookDao().updateProgress(id, index, position)
        }
    }

    private fun recordSession(targetScope: CoroutineScope = scope) {
        val id = sessionBookId
        if (id == 0L || sessionStartedAt == 0L) return
        val started = sessionStartedAt
        val ended = System.currentTimeMillis()
        // 统计口径是「实际收听时长」，不是「内容时长」：倍速只决定内容推进的快慢，
        // 不应该改变用户真正花掉的时间。旧实现 * currentSpeed 在 0.5× 时会把 10 分钟记成 5 分钟。
        val listened = (ended - started).coerceAtLeast(0L)
        val speed = currentSpeed
        // 先清空会话标记：onIsPlayingChanged(false) 与 STATE_ENDED 会连续回调，
        // 第二次进来时 sessionStartedAt 已为 0，不会重复记一笔。
        sessionStartedAt = 0L
        sessionBookId = 0L
        val container = (application as AudiobookApp).container
        targetScope.launch(dbDispatcher) {
            container.stats.record(id, started, ended, listened, speed)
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

    // ---- 媒体库 / 恢复播放 --------------------------------------------------

    /**
     * 把 suspend 的数据库查询桥接成 Media3 需要的 ListenableFuture。
     *
     * Media3 的 session 回调运行在主线程；这里绝不能用 runBlocking 查库 —— 书库大
     * 或正在导入时数据库被事务占住，主线程会被直接卡到 ANR（Android Auto 浏览书库、
     * 从媒体浏览点播都会走这些回调）。查询真正发生在 Dispatchers.IO 上。
     */
    private fun <T> queryFuture(block: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        val job = scope.launch {
            try {
                future.set(withContext(Dispatchers.IO) { block() })
            } catch (cancel: CancellationException) {
                future.cancel(true)
                throw cancel
            } catch (error: Exception) {
                // 交给 Media3 转成 SessionResult 错误返回给控制器，不要在主线程抛出崩溃。
                future.setException(error)
            }
        }
        // scope 在 onDestroy 被取消时，还没开始执行的协程根本不会进入 try 块，
        // future 就永远不完成，Media3 那边的浏览/点播请求会一直挂着。这里兜底取消。
        job.invokeOnCompletion { cause ->
            if (cause != null && !future.isDone) future.cancel(true)
        }
        return future
    }

    /**
     * 恢复播放的目标：队列 + 起点 + 该书上次的倍速。
     *
     * 倍速必须跟着恢复走：`books.playbackSpeed` 是用户按书设置的，而 ExoPlayer 重建后是 1.0x。
     */
    private data class ResumeTarget(
        val items: MediaSession.MediaItemsWithStartPosition,
        val speed: Float,
    )

    /**
     * 进程被系统回收后（通知栏 / 蓝牙 / 桌面小组件按播放），ExoPlayer 里没有任何媒体项，
     * 单纯 play() 不会有声音。这里取最近播放的一本书，按上次的集号与位置重建队列。
     */
    private suspend fun resolveResumePosition(container: AppContainer): ResumeTarget? {
        val books = container.database.bookDao().getAll()
        val book = books.filter { it.lastPlayedAt > 0L }.maxByOrNull { it.lastPlayedAt } ?: return null
        return resumePositionFor(container, book)
    }

    private suspend fun resumePositionFor(
        container: AppContainer,
        book: BookEntity,
    ): ResumeTarget? {
        val files = container.database.bookFileDao().getForBook(book.id)
        if (files.isEmpty()) return null
        val items = buildMediaItems(book, files)
        // 书在被清空前有 5 个文件、现在只剩 3 个时，历史集号会越界：coerceIn 保证不回退到 -1。
        val index = book.currentFileIndex.coerceIn(0, items.lastIndex)
        return ResumeTarget(
            MediaSession.MediaItemsWithStartPosition(
                items,
                index,
                book.currentPositionMs.coerceAtLeast(0L),
            ),
            book.playbackSpeed,
        )
    }

    private fun resumeLastPlayedBook() {
        val container = (application as AudiobookApp).container
        scope.launch {
            val resume = try {
                withContext(Dispatchers.IO) { resolveResumePosition(container) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            if (resume == null) return@launch
            player.setMediaItems(
                resume.items.mediaItems,
                resume.items.startIndex,
                resume.items.startPositionMs,
            )
            player.setPlaybackSpeed(resume.speed.coerceIn(0.5f, 3.0f))
            player.prepare()
            player.play()
        }
    }

    private fun buildMediaItems(book: BookEntity, files: List<BookFileEntity>): List<MediaItem> = files.map { file ->
        MediaItem.Builder()
            .setUri(file.uri)
            .setMediaId("${book.id}:${file.index}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    // 通知栏/锁屏/车机直接显示这个标题，带 .mp3 后缀很难看（用户已在播放页见过「第10集.wav」）
                    .setTitle(AudioFormats.displayName(file.name))
                    .setArtist(book.author)
                    .setAlbumTitle(book.title)
                    // 锁屏 / 通知 / 车机都只读 artworkUri；没有它这些界面只能显示占位图。
                    .setArtworkUri(book.coverUri?.toUri())
                    // 曲目条目同时是媒体库的可播叶子节点：不标 isPlayable 时，
                    // 部分控制器会把「能播但没有时长/可播标记」的条目灰掉或直接过滤掉。
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()
    }

    // ---- 睡眠定时器 -------------------------------------------------------

    private fun startSleepTimer(minutes: Int, endOfFile: Boolean) {
        sleepJob?.cancel()
        sleepEndOfFile = endOfFile
        // 记住“开始定时时正在播哪一集”。原来判断 currentMediaItemIndex == mediaItemCount-1，
        // 多文件书里只有最后一集才成立，选“本集播完”实际整夜都不会停。
        sleepEndOfFileIndex = if (endOfFile) player.currentMediaItemIndex else -1
        sleepEndAt = if (endOfFile) 0 else System.currentTimeMillis() + minutes * 60_000L
        player.volume = 1f
        sleepJob = scope.launch {
            while (true) {
                delay(500)
                if (sleepEndOfFile) {
                    // 两个判据缺一不可：
                    //  - 位置到达本集末尾（未开自动续播时停在这里）；
                    //  - 集号已经变了（开了自动续播时会瞬间跳到下一集，位置归零，只判位置永远不成立）。
                    val duration = player.duration
                    val reachedEnd = duration > 0 && player.currentPosition >= duration - 800
                    // 只在“往后跳到下一集”时算本集结束；用户自己往回拖不算，避免误停。
                    val movedOn = sleepEndOfFileIndex >= 0 && player.currentMediaItemIndex > sleepEndOfFileIndex
                    if (reachedEnd || movedOn) {
                        finishSleep()
                        return@launch
                    }
                } else {
                    val remaining = sleepEndAt - System.currentTimeMillis()
                    if (remaining <= 0) {
                        finishSleep()
                        return@launch
                    }
                    // 暂停时不要把音量锁在淡出值上：等恢复播放后的下一拍再按剩余时间重算。
                    if (player.isPlaying) {
                        player.volume = if (fadeOut && remaining <= 30_000) {
                            (remaining / 30_000f).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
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
        sleepEndOfFileIndex = -1
        sleepJob = null
        // 已经播到末尾时不要再用“当前位置”覆盖 onPlaybackStateChanged 写下的 FINISHED + 归零。
        if (player.playbackState != Player.STATE_ENDED) persistProgress()
    }

    private fun stopSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        sleepEndAt = 0
        sleepEndOfFile = false
        sleepEndOfFileIndex = -1
        player.volume = 1f
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
            // 睡眠定时是应用私有的会话命令，只授予「自己的控制器」与系统可信控制器。
            // 服务在 Manifest 里是 exported="true"（SystemUI / 蓝牙 / Android Auto 都是别的进程，
            // 不导出它们就看不到这个会话），若不在这里裁剪，任意第三方 App 绑一个 MediaController
            // 就能随时下发 SLEEP_START / SLEEP_STOP，把用户正在听的书静默暂停。
            // 用 packageName 兜底而不只看 isTrusted：isTrusted 的判定依赖 Media3 版本与系统清单，
            // 而「同包控制器」是确定的。
            if (controller.isTrusted || controller.packageName == packageName) {
                commands
                    .add(SessionCommand(COMMAND_SLEEP_START, Bundle.EMPTY))
                    .add(SessionCommand(COMMAND_SLEEP_STOP, Bundle.EMPTY))
            }
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands.build())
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
            // 错误码来自 SessionError，不是 SessionResult：SessionResult 里只有
            // RESULT_SUCCESS，其余全是 SessionError.* 常量。写成 RESULT_ERROR_NOT_SUPPORTED
            // 能编译（都是 Int），但值不对，外部控制器会收到一个未定义的结果码。
            return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem(), params))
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
            return queryFuture {
                LibraryResult.ofItemList(paged(childrenFor(container, parentId), page, pageSize), params)
            }
        }

        /**
         * 单个条目的详情。
         *
         * 之前没实现：书库全是可浏览条目，控制器（Android Auto / Assistant）拿到子项后
         * 会再按 mediaId 回查一次详情，查不到就把它渲染成「未知项目」或直接丢弃。
         * 这里覆盖后，根、分类、书、曲目四级 mediaId 都能解析回同一个条目。
         */
        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val container = (application as AudiobookApp).container
            return queryFuture {
                val item = itemFor(container, mediaId)
                    ?: return@queryFuture LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                // onGetItem 没有 LibraryParams 入参（Media3 1.7 的签名是三元），
                // 因此这里传 null：LibraryResult.ofItem 的第二个参数就是 LibraryParams?。
                LibraryResult.ofItem(item, null)
            }
        }

        /**
         * 媒体搜索入口（Android Auto / Assistant 的「播放某本书」）。
         *
         * Manifest 里挂 MEDIA_PLAY_FROM_SEARCH，但服务端一直没实现 onSearch /
         * onGetSearchResults，语音搜索只会得到「找不到内容」。Media3 的协议是：
         * onSearch 先返回成功，再用 [MediaLibrarySession.notifySearchResultChanged]
         * 告知结果条数，控制器收到通知后才来 onGetSearchResults 取分页数据。
         */
        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            val container = (application as AudiobookApp).container
            scope.launch {
                val count = try {
                    withContext(Dispatchers.IO) { searchBooks(container, query).size }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // 查询失败就按「0 条结果」通知，不要在会话回调里抛异常把 binder 调用打断。
                    0
                }
                session.notifySearchResultChanged(browser, query, count, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        // 注意方法名是单数 onGetSearchResult（Media3 1.7 的 Callback 签名），
        // 写成复数 onGetSearchResults 不会报错、只会变成一个新方法，永远不被调用。
        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val container = (application as AudiobookApp).container
            return queryFuture {
                val items = searchBooks(container, query).map { bookItem(it) }
                LibraryResult.ofItemList(paged(items, page, pageSize), params)
            }
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val container = (application as AudiobookApp).container
            if (mediaItems.isEmpty()) {
                // 空列表走默认实现会返回一个「空队列 + startIndex」的结果，下游 coerceIn 会崩，
                // 这里直接给出可读的错误。
                val failed = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                failed.setException(IllegalArgumentException("媒体项列表为空"))
                return failed
            }
            val requestedStart = startIndex.coerceIn(0, mediaItems.lastIndex)
            return queryFuture {
                val expanded = mutableListOf<MediaItem>()
                var startOffset = 0
                var startPosition = startPositionMs.coerceAtLeast(0L)
                var startSpeed: Float? = null
                // 「只请求了一本书」是媒体库点播的典型形态（车机 / Assistant），这时才把
                // 书籍条目展开成整本书的曲目队列，并允许按用户上次的进度起播。
                val singleBookRequest = mediaItems.size == 1 &&
                    mediaItems[0].mediaId.startsWith(BOOK_ID_PREFIX)
                // 旧实现只展开 mediaItems.first()，再拿外层的 startIndex 去索引展开后的队列：
                // 控制器传多本书、或传已展开的曲目队列时，下标与队列完全对不上
                // （点第 2 本书播出来的是第 1 本的第 N 集）。
                val bookCache = HashMap<Long, BookEntity?>()
                val fileMapCache = HashMap<Long, Map<Int, BookFileEntity>>()
                val fileListCache = HashMap<Long, List<BookFileEntity>>()

                suspend fun cachedBook(id: Long): BookEntity? =
                    if (bookCache.containsKey(id)) bookCache[id]
                    else container.database.bookDao().getById(id).also { bookCache[id] = it }

                suspend fun cachedFiles(id: Long): List<BookFileEntity> =
                    fileListCache.getOrPut(id) { container.database.bookFileDao().getForBook(id) }

                suspend fun cachedFileMap(id: Long): Map<Int, BookFileEntity> =
                    fileMapCache.getOrPut(id) { cachedFiles(id).associateBy { it.index } }

                mediaItems.forEachIndexed { i, item ->
                    val offsetHere = expanded.size
                    if (item.mediaId.startsWith(BOOK_ID_PREFIX)) {
                        val bookId = item.mediaId.removePrefix(BOOK_ID_PREFIX).toLongOrNull()
                        val book = if (bookId == null) null else cachedBook(bookId)
                        val files = if (book == null) emptyList() else cachedFiles(book.id)
                        if (book != null) expanded.addAll(buildMediaItems(book, files))
                        if (i == requestedStart) {
                            startOffset = offsetHere
                            if (book != null && files.isNotEmpty()) {
                                if (singleBookRequest && startPositionMs <= 0L) {
                                    startOffset = offsetHere + book.currentFileIndex.coerceIn(0, files.lastIndex)
                                    startPosition = book.currentPositionMs.coerceAtLeast(0L)
                                }
                                startSpeed = book.playbackSpeed
                            }
                        }
                    } else {
                        val (bookId, fileIndex) = parseMediaId(item.mediaId)
                        val book = if (bookId == 0L) null else cachedBook(bookId)
                        val file = if (book == null) null else cachedFileMap(bookId)[fileIndex]
                        expanded.add(
                            if (book != null && file != null) {
                                buildMediaItems(book, listOf(file)).first()
                            } else {
                                item
                            }
                        )
                        if (i == requestedStart) startOffset = offsetHere
                    }
                }
                if (expanded.isEmpty()) {
                    // 之前 startIndex.coerceIn(0, expanded.size - 1) 在空列表时是 coerceIn(0, -1)，
                    // 直接抛 IllegalArgumentException 崩在 binder 线路上（书被删/没有音频文件时必现）。
                    throw IllegalArgumentException("媒体项无法展开为播放列表: ${mediaItems.first().mediaId}")
                }
                // 车机/Assistant 起播不经过 PlayerController.playBook()，倍速必须在这里补上；
                // 否则带倍速的书从车机播放会退回 1.0x（ExoPlayer 的 playbackParameters 跨
                // setMediaItems 保留，所以这里设置一次即对返回的队列生效）。
                startSpeed?.let { speed ->
                    withContext(Dispatchers.Main.immediate) {
                        runCatching { player.setPlaybackSpeed(speed.coerceIn(0.5f, 3.0f)) }
                    }
                }
                MediaSession.MediaItemsWithStartPosition(
                    expanded,
                    startOffset.coerceIn(0, expanded.lastIndex),
                    startPosition.coerceAtLeast(0L),
                )
            }
        }

        override fun onPlaybackResumption(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val container = (application as AudiobookApp).container
            return queryFuture {
                val target = resolveResumePosition(container)
                    ?: throw IllegalStateException("没有可恢复的播放进度")
                // 恢复播放也要还原倍速，否则进程被回收后重新起播会退回 1.0x。
                withContext(Dispatchers.Main.immediate) {
                    runCatching { player.setPlaybackSpeed(target.speed.coerceIn(0.5f, 3.0f)) }
                }
                target.items
            }
        }
    }

    /**
     * 媒体库目录：根 → 分类 → 书 → 曲目。
     *
     * 旧实现对「不是分类 ID 的父节点」一律返回整个书库（`else -> books`），而书条目又是
     * `isBrowsable = true` 的，于是在车机上点进一本书看到的还是全部书，形成无限递归的目录树，
     * 并且曲目层根本不存在（`CATEGORY_*` 也从未由根节点返回过，注释里说的「分类」是死分支）。
     */
    private suspend fun childrenFor(container: AppContainer, parentId: String): List<MediaItem> {
        return when {
            parentId == ROOT_ID -> listOf(
                categoryItem(CATEGORY_NEW, "未开始"),
                categoryItem(CATEGORY_STARTED, "在听"),
                categoryItem(CATEGORY_FINISHED, "已听完"),
            )
            parentId == CATEGORY_NEW || parentId == CATEGORY_STARTED || parentId == CATEGORY_FINISHED -> {
                val state = when (parentId) {
                    CATEGORY_NEW -> BookState.NEW
                    CATEGORY_STARTED -> BookState.STARTED
                    else -> BookState.FINISHED
                }
                container.database.bookDao().getAll()
                    .filter { it.state == state }
                    .map { bookItem(it) }
            }
            parentId.startsWith(BOOK_ID_PREFIX) -> {
                val bookId = parentId.removePrefix(BOOK_ID_PREFIX).toLongOrNull() ?: return emptyList()
                val book = container.database.bookDao().getById(bookId) ?: return emptyList()
                buildMediaItems(book, container.database.bookFileDao().getForBook(bookId))
            }
            else -> emptyList()
        }
    }

    private fun rootItem(): MediaItem = MediaItem.Builder()
        .setMediaId(ROOT_ID)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("声阅有声书")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build()
        )
        .build()

    private fun categoryItem(categoryId: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(categoryId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build()
        )
        .build()

    private fun bookItem(book: BookEntity): MediaItem = MediaItem.Builder()
        .setMediaId("$BOOK_ID_PREFIX${book.id}")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(book.title)
                .setArtist(book.author)
                .setArtworkUri(book.coverUri?.toUri())
                .setIsBrowsable(true)
                .setIsPlayable(true)
                .build()
        )
        .build()

    /** [MediaLibrarySession.Callback.onGetItem] 的解析：根 / 分类 / 书 / 曲目四种 mediaId 都要能还原。 */
    private suspend fun itemFor(container: AppContainer, mediaId: String): MediaItem? {
        return when {
            mediaId == ROOT_ID -> rootItem()
            mediaId == CATEGORY_NEW -> categoryItem(CATEGORY_NEW, "未开始")
            mediaId == CATEGORY_STARTED -> categoryItem(CATEGORY_STARTED, "在听")
            mediaId == CATEGORY_FINISHED -> categoryItem(CATEGORY_FINISHED, "已听完")
            mediaId.startsWith(BOOK_ID_PREFIX) -> {
                val bookId = mediaId.removePrefix(BOOK_ID_PREFIX).toLongOrNull() ?: return null
                container.database.bookDao().getById(bookId)?.let { bookItem(it) }
            }
            else -> {
                val (bookId, fileIndex) = parseMediaId(mediaId)
                if (bookId == 0L) return null
                val book = container.database.bookDao().getById(bookId) ?: return null
                val file = container.database.bookFileDao().getForBook(bookId)
                    .firstOrNull { it.index == fileIndex } ?: return null
                buildMediaItems(book, listOf(file)).first()
            }
        }
    }

    /** 标题 / 作者包含匹配。书库规模在千级以内，直接内存过滤比给 Room 加 FTS 更划算。 */
    private suspend fun searchBooks(container: AppContainer, query: String): List<BookEntity> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return emptyList()
        return container.database.bookDao().getAll().filter {
            it.title.contains(keyword, ignoreCase = true) || it.author.contains(keyword, ignoreCase = true)
        }
    }

    /**
     * 媒体库分页。
     *
     * Media3 的分页契约：`pageSize == Int.MAX_VALUE` 表示「一次取完」（非分页模式），
     * 否则 `page` 从 0 起、返回 `[page*pageSize, (page+1)*pageSize)` 区间。
     * 旧实现把 page/pageSize 完全忽略，永远返回全量：分页控制器会以为还有更多、
     * 反复用同一批条目续页（在车机上表现为列表项重复或加载不停）。
     */
    private fun paged(items: List<MediaItem>, page: Int, pageSize: Int): ImmutableList<MediaItem> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return ImmutableList.copyOf(items)
        val from = page.coerceAtLeast(0).toLong() * pageSize
        if (from >= items.size) return ImmutableList.of()
        val to = minOf(items.size.toLong(), from + pageSize).toInt()
        return ImmutableList.copyOf(items.subList(from.toInt(), to))
    }

    /**
     * 解析 mediaId：播放列表项是 `"bookId:fileIndex"`，媒体库条目是 `"book:bookId"`。
     *
     * 旧实现一律 substringBefore(':')，遇到媒体库的 "book:12" 会解析成 0（当成“没有书”），
     * 于是从 Android Auto 直接点一本书播放时，进度一条都存不下来。
     */
    private fun parseMediaId(mediaId: String?): Pair<Long, Int> {
        if (mediaId.isNullOrEmpty()) return 0L to 0
        val libraryItem = mediaId.startsWith(BOOK_ID_PREFIX)
        val body = if (libraryItem) mediaId.removePrefix(BOOK_ID_PREFIX) else mediaId
        val parts = body.split(':')
        val id = parts.getOrNull(0)?.toLongOrNull() ?: return 0L to 0
        val index = if (libraryItem) 0 else parts.getOrNull(1)?.toIntOrNull() ?: 0
        return id to index
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.shengyue.audiobook.WIDGET_PLAY_PAUSE"
        const val ACTION_REWIND = "com.shengyue.audiobook.WIDGET_REWIND"
        const val ACTION_FORWARD = "com.shengyue.audiobook.WIDGET_FORWARD"

        const val COMMAND_SLEEP_START = "com.shengyue.audiobook.SLEEP_START"
        const val COMMAND_SLEEP_STOP = "com.shengyue.audiobook.SLEEP_STOP"
        const val EXTRA_PLAYBACK_ERROR = "playbackError"

        const val EXTRA_SLEEP_MINUTES = "minutes"
        const val EXTRA_SLEEP_END_OF_FILE = "endOfFile"

        const val ROOT_ID = "__ROOT__"
        const val CATEGORY_NEW = "__NEW__"
        const val CATEGORY_STARTED = "__STARTED__"
        const val CATEGORY_FINISHED = "__FINISHED__"

        /**
         * 媒体库书籍条目的 mediaId 前缀（`"book:{bookId}"`）。
         *
         * 播放列表项是 `"{bookId}:{fileIndex}"`，两者必须在解析处区分开：把 "book:12"
         * 当成播放列表项会解析出 bookId=0，进度就一条都存不下来。
         */
        const val BOOK_ID_PREFIX = "book:"
    }
}
