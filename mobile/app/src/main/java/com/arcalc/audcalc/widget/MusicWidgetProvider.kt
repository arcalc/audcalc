package com.arcalc.audcalc.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.arcalc.audcalc.AudcalcApp
import com.arcalc.audcalc.MainActivity
import com.arcalc.audcalc.R

class MusicWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET = "com.arcalc.audcalc.WIDGET_ACTION"
        const val EXTRA_CMD = "cmd"
        const val CMD_PREV = "prev"
        const val CMD_TOGGLE = "toggle"
        const val CMD_NEXT = "next"

        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, MusicWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                for (id in ids) updateWidget(context, mgr, id)
            }
        }

        fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_music)
            val app = context.applicationContext as? AudcalcApp
            val track = app?.playback?.currentTrack?.value
            val playing = app?.playback?.isPlaying?.value == true

            views.setTextViewText(R.id.widget_title, track?.title ?: context.getString(R.string.app_name))
            views.setTextViewText(
                R.id.widget_subtitle,
                track?.artist?.ifBlank { track.source.displayName } ?: context.getString(R.string.widget_music_hint)
            )
            views.setImageViewResource(
                R.id.widget_play_pause,
                if (playing) R.drawable.ic_pause else R.drawable.ic_play
            )

            val openIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openIntent)
            views.setOnClickPendingIntent(R.id.widget_prev, cmdPendingIntent(context, 1, CMD_PREV))
            views.setOnClickPendingIntent(R.id.widget_play_pause, cmdPendingIntent(context, 2, CMD_TOGGLE))
            views.setOnClickPendingIntent(R.id.widget_next, cmdPendingIntent(context, 3, CMD_NEXT))

            mgr.updateAppWidget(widgetId, views)
        }

        private fun cmdPendingIntent(context: Context, reqCode: Int, cmd: String): PendingIntent {
            val intent = Intent(context, MusicWidgetProvider::class.java).apply {
                action = ACTION_WIDGET
                putExtra(EXTRA_CMD, cmd)
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) updateWidget(context, appWidgetManager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET) {
            val app = context.applicationContext as? AudcalcApp ?: return
            when (intent.getStringExtra(EXTRA_CMD)) {
                CMD_PREV -> app.playback.playPreviousInList()
                CMD_TOGGLE -> app.playback.togglePlayPause()
                CMD_NEXT -> app.playback.playNextInList()
            }
            refreshAll(context)
        }
    }
}
