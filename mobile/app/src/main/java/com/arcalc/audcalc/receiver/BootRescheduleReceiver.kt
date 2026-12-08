package com.arcalc.audcalc.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.arcalc.audcalc.widget.MusicWidgetProvider
import com.arcalc.audcalc.widget.PlaylistWidgetProvider

class BootRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            MusicWidgetProvider.refreshAll(context)
            PlaylistWidgetProvider.refreshAll(context)
        }
    }
}
