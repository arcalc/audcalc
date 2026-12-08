package com.arcalc.audcalc.tile

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.arcalc.audcalc.AudcalcApp
import com.arcalc.audcalc.MainActivity
import com.arcalc.audcalc.R

class PlaybackTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? AudcalcApp
        if (app != null && app.playback.currentTrack.value != null) {
            app.playback.togglePlayPause()
            updateTile()
        } else {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val app = applicationContext as? AudcalcApp
        val track = app?.playback?.currentTrack?.value
        val playing = app?.playback?.isPlaying?.value == true
        tile.label = track?.title ?: getString(R.string.tile_playback_label)
        tile.state = when {
            track == null -> Tile.STATE_INACTIVE
            playing -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }
}
