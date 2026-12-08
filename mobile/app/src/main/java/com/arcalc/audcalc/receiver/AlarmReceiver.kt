package com.arcalc.audcalc.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.arcalc.audcalc.AudcalcApp

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? AudcalcApp ?: return
        if (intent?.action == "com.arcalc.audcalc.ACTION_SLEEP_STOP") {
            app.playback.pauseFromExternal()
        }
    }
}
