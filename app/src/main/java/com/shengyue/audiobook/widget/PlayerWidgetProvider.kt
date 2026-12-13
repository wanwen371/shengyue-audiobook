package com.shengyue.audiobook.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import com.shengyue.audiobook.AudiobookApp
import com.shengyue.audiobook.R
import com.shengyue.audiobook.playback.PlaybackService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Home-screen control: play/pause, rewind 15 s and forward 30 s.
 *
 * 关于 `PendingIntent.getService`：Android 8+ 的后台服务启动限制有一条豁免——
 * 「用户操作了与本应用相关的 UI 元素（通知、气泡、**小组件**）」会给应用一个临时白名单，
 * 所以这里用 getService 是允许的，不要改成 getForegroundService：
 * 后者要求服务在 5 秒内调用 startForeground，而「暂停状态下点后退」不会起播，
 * 服务不会进前台，改完必然 RemoteServiceException 崩溃。
 *
 * 关于布局限制：RemoteViews 只支持框架内嵌的少数控件（LinearLayout / FrameLayout /
 * RelativeLayout / GridLayout / TextView / ImageView / ImageButton / Button / ProgressBar 等），
 * widget_player.xml 全部落在白名单内；任何自定义 View、ConstraintLayout 或
 * `android:foreground` 之类的新属性都会在桌面侧 inflate 失败，导致整块小组件变空白。
 */
class PlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        // onUpdate 跑在主线程（BroadcastReceiver.onReceive）。RemoteViews 构建本身不贵，
        // 但 getLaunchIntentForPackage 是一次 PackageManager 查询，每个 widget id 各查一遍
        // 就会在主线程上做 N 次 IPC，桌面卡顿时会连累 ANR。挪到后台线程做。
        val pending = goAsync()
        val appContext = context.applicationContext
        submit {
            try {
                updateWidgets(appContext, appWidgetManager, appWidgetIds)
            } finally {
                // 必须在 finally 里 finish：漏掉会让系统等满 10 秒并报
                // "BroadcastReceiver ... did not call finish()"，长期拖累桌面
                pending.finish()
            }
        }
    }

    private fun updateWidgets(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // PendingIntent 只构造一次，所有 widget id 复用。
        // 原来是在 ids.forEach 里逐个构造（N 个 widget × 4 个 PendingIntent），
        // 每次刷新都要多付 N 次 binder 往返；PendingIntent 本身按 requestCode 全局去重，
        // 重复构造没有任何收益。
        val open = openPending(context)
        val playPause = servicePending(context, PlaybackService.ACTION_PLAY_PAUSE, REQUEST_PLAY_PAUSE)
        val rewind = servicePending(context, PlaybackService.ACTION_REWIND, REQUEST_REWIND)
        val forward = servicePending(context, PlaybackService.ACTION_FORWARD, REQUEST_FORWARD)
        val state = readPlayerState(context)
        ids.forEach { id ->
            manager.updateAppWidget(id, buildViews(context, state, open, playPause, rewind, forward))
        }
    }

    private fun buildViews(
        context: Context,
        state: WidgetState,
        open: PendingIntent?,
        playPause: PendingIntent,
        rewind: PendingIntent,
        forward: PendingIntent,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_player)
        // 整块（封面 + 标题 + 四周留白）都能点开 App。
        // 原来只给标题 TextView 设了 PendingIntent，RemoteViews 不会把子控件的点击
        // "继承"给父容器，于是封面和留白是死区：用户点封面毫无反应。
        open?.let {
            views.setOnClickPendingIntent(R.id.widgetRoot, it)
            views.setOnClickPendingIntent(R.id.widgetCover, it)
            views.setOnClickPendingIntent(R.id.widgetTitle, it)
        }
        views.setOnClickPendingIntent(R.id.widgetPlayPause, playPause)
        views.setOnClickPendingIntent(R.id.widgetRewind, rewind)
        views.setOnClickPendingIntent(R.id.widgetForward, forward)
        views.setTextViewText(R.id.widgetTitle, state.title)
        views.setTextViewText(R.id.widgetSubtitle, state.subtitle)
        // 播放中显示暂停图标，否则小组件上永远是「播放」，用户没法判断当前状态
        views.setImageViewResource(
            R.id.widgetPlayPause,
            if (state.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
        )
        // 图标换了但 contentDescription 是布局里的静态文案 "播放/暂停"：
        // TalkBack 用户无法从图标得知当前是「点了会播放」还是「点了会暂停」。
        views.setContentDescription(
            R.id.widgetPlayPause,
            context.getString(if (state.playing) R.string.widget_pause else R.string.widget_play),
        )
        return views
    }

    private fun openPending(context: Context): PendingIntent? {
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        // FLAG_IMMUTABLE 必需：Android 12+ 对可变的 PendingIntent 强制要求显式声明，
        // 且小组件的 Intent 内容由本应用完全决定，没有让外部填充 extra 的需求。
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun servicePending(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, PlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private data class WidgetState(val title: String, val subtitle: String, val playing: Boolean)

    /**
     * 从 App 级 PlayerController 读当前状态。这里只读 `state.value`，不会触发连接，
     * 因此小组件刷新不会把播放服务拉起来。
     */
    private fun readPlayerState(context: Context): WidgetState {
        val fallbackTitle = context.getString(R.string.app_name)
        // 兜底文案走 strings.xml：小组件是系统界面的一部分（无障碍朗读、桌面搜索都会读到），
        // 硬编码字面量一旦要做多语言就漏掉这一处。
        val fallbackSubtitle = context.getString(R.string.widget_hint)
        val container = runCatching { (context.applicationContext as AudiobookApp).container }.getOrNull()
            ?: return WidgetState(fallbackTitle, fallbackSubtitle, false)
        val state = container.player.state.value
        val title = state.title.ifBlank { state.bookTitle }.ifBlank { fallbackTitle }
        // 副标题只在「书名与当前章节不同」时才写书名，避免同一句话重复两遍
        val subtitle = if (state.bookTitle.isNotBlank() && state.bookTitle != title) {
            state.bookTitle
        } else {
            ""
        }
        return WidgetState(title, subtitle, state.playing)
    }

    companion object {
        private const val TAG = "PlayerWidget"
        private const val REQUEST_PLAY_PAUSE = 1
        private const val REQUEST_REWIND = 2
        private const val REQUEST_FORWARD = 3
        private const val REQUEST_OPEN = 4

        /**
         * 唯一的后台线程。小组件刷新是「排队」而不是「并发」：桌面只有一块 RemoteViews，
         * 并发更新除浪费 binder 往返外没有意义，反而会让先后两条状态乱序落地。
         *
         * 原来 onUpdate 与 refresh 各自 new Thread，而 MainActivity 的 LaunchedEffect
         * 会在 playing / title / bookTitle 变化时调用 refresh——切集时几秒内可能连开
         * 好几个线程，属于典型的无界线程创建。改为共用一个单线程执行器。
         */
        private val worker = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "player-widget").apply { isDaemon = true }
        }

        /** 是否已有一次刷新在排队/执行中。 */
        private val refreshQueued = AtomicBoolean(false)
        /** 执行期间又来了刷新请求（状态已更新，跑完这一轮要再来一次）。 */
        private val refreshAgain = AtomicBoolean(false)

        private fun submit(work: () -> Unit) {
            worker.execute {
                runCatching(work).onFailure { Log.w(TAG, "更新小组件失败", it) }
            }
        }

        /**
         * 把当前播放状态推给桌面小组件。
         *
         * 之前这个函数**没有任何调用点**，小组件因此永远显示初始布局：
         * 标题恒为「声阅有声书」、图标恒为「播放」，暂停后也不会变。
         *
         * 可在任意线程调用（通常是主线程 fire-and-forget）：内部只投递任务，不阻塞。
         * 连续调用会自动合并——排队期间的新请求只在当前这轮跑完后补一次，
         * 因此不会丢最终状态，也不会堆出一串重复的 RemoteViews 更新。
         */
        fun refresh(context: Context) {
            val appContext = context.applicationContext
            if (!refreshQueued.compareAndSet(false, true)) {
                // 已有一轮在排队，标记「跑完再补一次」，由下面 finally 消费
                refreshAgain.set(true)
                return
            }
            submit {
                try {
                    do {
                        refreshAgain.set(false)
                        doRefresh(appContext)
                    } while (refreshAgain.get())
                } finally {
                    // 先释放排队标记再检查补刷请求：这两个动作之间进来的请求
                    // 会看到 queued=false 自己排一轮，不会丢。
                    refreshQueued.set(false)
                    if (refreshAgain.getAndSet(false)) refresh(appContext)
                }
            }
        }

        private fun doRefresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidgetProvider::class.java))
            if (ids.isEmpty()) return
            PlayerWidgetProvider().updateWidgets(context, manager, ids)
        }
    }
}
