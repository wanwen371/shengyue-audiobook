package com.shengyue.audiobook.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.shengyue.audiobook.R
import com.shengyue.audiobook.playback.PlaybackService

/** Home-screen control: play/pause, rewind 15 s and forward 30 s. */
class PlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_player)
            views.setOnClickPendingIntent(R.id.widgetPlayPause, servicePending(context, PlaybackService.ACTION_PLAY_PAUSE, 1))
            views.setOnClickPendingIntent(R.id.widgetRewind, servicePending(context, PlaybackService.ACTION_REWIND, 2))
            views.setOnClickPendingIntent(R.id.widgetForward, servicePending(context, PlaybackService.ACTION_FORWARD, 3))
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (open != null) {
                views.setOnClickPendingIntent(
                    R.id.widgetTitle,
                    PendingIntent.getActivity(context, 4, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
            }
            appWidgetManager.updateAppWidget(id, views)
        }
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

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                PlayerWidgetProvider().onUpdate(context, manager, ids)
            }
        }
    }
}
