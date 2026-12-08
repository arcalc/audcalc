package com.arcalc.audcalc.player

import android.content.Intent
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.arcalc.audcalc.data.SpatialMode
import com.arcalc.audcalc.widget.MusicWidgetProvider
import kotlinx.coroutines.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object EqAudioEngine {
    val bandFrequenciesHz = floatArrayOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

    @Volatile private var currentSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    @Volatile private var currentGains: List<Double> = List(10) { 0.0 }
    @Volatile private var currentPreamp: Double = 0.0
    @Volatile private var currentSpatial: SpatialMode = SpatialMode.OFF

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var legacyEqualizer: Equalizer? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null
    private var eightDJob: Job? = null
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun attachAudioSession(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return
        if (sessionId == currentSessionId && (dynamicsProcessing != null || legacyEqualizer != null)) {
            apply(currentGains, currentPreamp)
            applySpatial(currentSpatial)
            return
        }
        releaseEffectsOnly()
        currentSessionId = sessionId
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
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

        runCatching {
            @Suppress("DEPRECATION")
            virtualizer = Virtualizer(0, sessionId).apply { enabled = false }
        }
        runCatching {
            reverb = PresetReverb(0, sessionId).apply { enabled = false }
        }

        apply(currentGains, currentPreamp)
        applySpatial(currentSpatial)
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

    fun applySpatial(mode: SpatialMode) {
        currentSpatial = mode
        eightDJob?.cancel()
        eightDJob = null

        when (mode) {
            SpatialMode.OFF -> {
                runCatching { virtualizer?.enabled = false }
                runCatching { reverb?.enabled = false }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    runCatching { dynamicsProcessing?.setInputGainAllChannelsTo(currentPreamp.toFloat()) }
                }
            }
            SpatialMode.SURROUND -> {
                runCatching {
                    virtualizer?.apply {
                        if (strengthSupported) setStrength(650.toShort())
                        enabled = true
                    }
                }
                runCatching {
                    reverb?.apply {
                        preset = PresetReverb.PRESET_SMALLROOM
                        enabled = true
                    }
                }
            }
            SpatialMode.EIGHT_D -> {
                runCatching {
                    virtualizer?.apply {
                        if (strengthSupported) setStrength(900.toShort())
                        enabled = true
                    }
                }
                runCatching {
                    reverb?.apply {
                        preset = PresetReverb.PRESET_MEDIUMHALL
                        enabled = true
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    eightDJob = engineScope.launch {
                        var angle = 0.0
                        while (isActive) {
                            val dp = dynamicsProcessing
                            if (dp != null) {
                                runCatching {
                                    val leftOffset = (sin(angle) * 4.5).toFloat()
                                    val rightOffset = (cos(angle) * 4.5).toFloat()
                                    dp.setInputGainbyChannel(0, currentPreamp.toFloat() + leftOffset)
                                    dp.setInputGainbyChannel(1, currentPreamp.toFloat() + rightOffset)
                                }
                            }
                            angle = (angle + 0.12) % (2.0 * PI)
                            delay(120L)
                        }
                    }
                }
            }
        }
    }

    private fun releaseEffectsOnly() {
        eightDJob?.cancel()
        eightDJob = null
        runCatching { dynamicsProcessing?.release() }
        runCatching { legacyEqualizer?.release() }
        runCatching { virtualizer?.release() }
        runCatching { reverb?.release() }
        dynamicsProcessing = null
        legacyEqualizer = null
        virtualizer = null
        reverb = null
    }

    fun release() {
        releaseEffectsOnly()
        currentSessionId = C.AUDIO_SESSION_ID_UNSET
    }
}

class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    companion object {
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

        @Volatile
        private var httpFactory: DefaultHttpDataSource.Factory? = null

        @OptIn(UnstableApi::class)
        fun updateHttpHeaders(headers: Map<String, String>) {
            val factory = httpFactory ?: return
            val props = HashMap<String, String>()
            headers.forEach { (k, v) ->
                if (!k.equals("User-Agent", ignoreCase = true) && v.isNotBlank()) {
                    props[k] = v
                }
            }
            val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
                ?.ifBlank { DEFAULT_UA } ?: DEFAULT_UA
            factory.setUserAgent(ua)
            factory.setDefaultRequestProperties(props)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(12_000, 50_000, 1_500, 3_000)
            .build()

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(DEFAULT_UA)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)
        httpFactory = http

        val dataSourceFactory = DefaultDataSource.Factory(this, http)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                EqAudioEngine.attachAudioSession(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                MusicWidgetProvider.refreshAll(this@PlaybackService)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                MusicWidgetProvider.refreshAll(this@PlaybackService)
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
        httpFactory = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
