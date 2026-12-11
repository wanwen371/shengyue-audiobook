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

/**
 * Home-screen control: play/pause, rewind 15 s and forward 30 s.
 *
 * 关于 `PendingIntent.getService`：Android 8+ 的后台服务启动限制有一条豁免——
 * 「用户操作了与本应用相关的 UI 元素（通知、气泡、**小组件**）」会给应用一个临时白名单，
 * 所以这里用 getService 是允许的，不要改成 getForegroundService：
 * 后者要求服务在 5 秒内调用 startForeground，而「暂停状态下点后退」不会起播，
 * 服务不会进前台，改完必然 RemoteServiceException 崩溃。
 */
class PlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        // onUpdate 跑在主线程（BroadcastReceiver.onReceive）。RemoteViews 构建本身不贵，
        // 但 getLaunchIntentForPackage 是一次 PackageManager 查询，每个 widget id 各查一遍
        // 就会在主线程上做 N 次 IPC，桌面卡顿时会连累 ANR。挪到后台线程做。
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                updateWidgets(appContext, appWidgetManager, appWidgetIds)
            } catch (error: Exception) {
                Log.w(TAG, "更新小组件失败", error)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun updateWidgets(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // 打开 App 的 Intent 只取一次，所有 widget 共用
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val openPending = open?.let {
            PendingIntent.getActivity(
                context,
                REQUEST_OPEN,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val state = readPlayerState(context)
        ids.forEach { id ->
            val views = buildViews(context, state)
            if (openPending != null) views.setOnClickPendingIntent(R.id.widgetTitle, openPending)
            manager.updateAppWidget(id, views)
        }
    }

    private fun buildViews(context: Context, state: WidgetState): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_player)
        views.setOnClickPendingIntent(R.id.widgetPlayPause, servicePending(context, PlaybackService.ACTION_PLAY_PAUSE, REQUEST_PLAY_PAUSE))
        views.setOnClickPendingIntent(R.id.widgetRewind, servicePending(context, PlaybackService.ACTION_REWIND, REQUEST_REWIND))
        views.setOnClickPendingIntent(R.id.widgetForward, servicePending(context, PlaybackService.ACTION_FORWARD, REQUEST_FORWARD))
        views.setTextViewText(R.id.widgetTitle, state.title)
        views.setTextViewText(R.id.widgetSubtitle, state.subtitle)
        // 播放中显示暂停图标，否则小组件上永远是「播放」，用户没法判断当前状态
        views.setImageViewResource(
            R.id.widgetPlayPause,
            if (state.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
        )
        return views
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
        val container = runCatching { (context.applicationContext as AudiobookApp).container }.getOrNull()
            ?: return WidgetState(fallbackTitle, "轻触打开声阅", false)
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
         * 把当前播放状态推给桌面小组件。
         *
         * 之前这个函数**没有任何调用点**，小组件因此永远显示初始布局：
         * 标题恒为「声阅有声书」、图标恒为「播放」，暂停后也不会变。
         *
         * 必须在后台线程调用（内部会重新走一遍 onUpdate），主线程调用方直接 fire-and-forget 即可。
         */
        fun refresh(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(appContext, PlayerWidgetProvider::class.java))
            if (ids.isEmpty()) return
            Thread {
                runCatching { PlayerWidgetProvider().updateWidgets(appContext, manager, ids) }
                    .onFailure { Log.w(TAG, "刷新小组件失败", it) }
            }.start()
        }
    }
}
