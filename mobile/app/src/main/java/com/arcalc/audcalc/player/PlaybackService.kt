package com.arcalc.audcalc.player

import android.content.Intent
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlin.math.roundToInt

object EqAudioEngine {
    val bandFrequenciesHz = floatArrayOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

    @Volatile private var currentSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    @Volatile private var currentGains: List<Double> = List(10) { 0.0 }
    @Volatile private var currentPreamp: Double = 0.0

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var legacyEqualizer: Equalizer? = null

    fun attachAudioSession(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return
        if (sessionId == currentSessionId && (dynamicsProcessing != null || legacyEqualizer != null)) {
            apply(currentGains, currentPreamp)
            return
        }
        release()
        currentSessionId = sessionId
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    1,
                    true,
                    10,
                    false,
                    0,
                    false,
                    0,
                    false
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, sessionId, cfg).apply {
                    enabled = true
                }
            }.onFailure {
                initLegacyEqualizer(sessionId)
            }
        } else {
            initLegacyEqualizer(sessionId)
        }
        apply(currentGains, currentPreamp)
    }

    private fun initLegacyEqualizer(sessionId: Int) {
        runCatching {
            legacyEqualizer = Equalizer(0, sessionId).apply {
                enabled = true
            }
        }
    }

    fun apply(gains: List<Double>, preampDb: Double) {
        currentGains = List(10) { i -> (gains.getOrNull(i) ?: 0.0).coerceIn(-12.0, 12.0) }
        currentPreamp = preampDb.coerceIn(-12.0, 12.0)

        val dp = dynamicsProcessing
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dp != null) {
            runCatching {
                dp.setInputGainAllChannelsTo(currentPreamp.toFloat())
                for (i in 0 until 10) {
                    val band = DynamicsProcessing.EqBand(
                        true,
                        bandFrequenciesHz[i],
                        currentGains[i].toFloat()
                    )
                    dp.setPreEqBandAllChannelsTo(i, band)
                }
            }
            return
        }

        val eq = legacyEqualizer ?: return
        runCatching {
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            for (b in 0 until bands) {
                val centerHz = eq.getCenterFreq(b.toShort()) / 1000f
                var nearestIdx = 0
                var bestDiff = Float.MAX_VALUE
                for (i in bandFrequenciesHz.indices) {
                    val d = kotlin.math.abs(bandFrequenciesHz[i] - centerHz)
                    if (d < bestDiff) {
                        bestDiff = d
                        nearestIdx = i
                    }
                }
                val targetMb = ((currentGains[nearestIdx] + currentPreamp) * 100.0).roundToInt()
                    .coerceIn(minMb, maxMb)
                eq.setBandLevel(b.toShort(), targetMb.toShort())
            }
        }
    }

    fun release() {
        runCatching { dynamicsProcessing?.release() }
        runCatching { legacyEqualizer?.release() }
        dynamicsProcessing = null
        legacyEqualizer = null
        currentSessionId = C.AUDIO_SESSION_ID_UNSET
    }
}

class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                EqAudioEngine.attachAudioSession(audioSessionId)
            }
        })

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player != null && !player.playWhenReady) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        EqAudioEngine.release()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
