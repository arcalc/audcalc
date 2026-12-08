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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PlaylistWidgetProvider : AppWidgetProvider() {

    companion object {
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, PlaylistWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                for (id in ids) updateWidget(context, mgr, id)
            }
        }

        fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_playlist)
            val openIntent = PendingIntent.getActivity(
                context,
                10,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.playlist_widget_root, openIntent)

            val app = context.applicationContext as? AudcalcApp
            if (app != null) {
                app.appScope.launch(Dispatchers.IO) {
                    val names = runCatching {
                        app.database.dao().getPlaylistNamesSnapshot(4)
                    }.getOrDefault(emptyList())
                    val body = if (names.isEmpty()) {
                        context.getString(R.string.widget_playlist_hint)
                    } else {
                        names.joinToString("\n") { "• $it" }
                    }
                    views.setTextViewText(R.id.playlist_widget_body, body)
                    mgr.updateAppWidget(widgetId, views)
                }
            } else {
                mgr.updateAppWidget(widgetId, views)
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) updateWidget(context, appWidgetManager, id)
    }
}
