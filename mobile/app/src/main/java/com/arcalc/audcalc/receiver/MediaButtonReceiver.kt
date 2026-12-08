package com.arcalc.audcalc.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.KeyEvent
import com.arcalc.audcalc.AudcalcApp

class MediaButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MEDIA_BUTTON) return
        val event: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        }
        if (event == null || event.action != KeyEvent.ACTION_DOWN) return
        val app = context.applicationContext as? AudcalcApp ?: return
        when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> app.playback.togglePlayPause()
            KeyEvent.KEYCODE_MEDIA_PLAY -> app.playback.resumeFromExternal()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> app.playback.pauseFromExternal()
            KeyEvent.KEYCODE_MEDIA_NEXT -> app.playback.playNextInList()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> app.playback.playPreviousInList()
        }
    }
}
