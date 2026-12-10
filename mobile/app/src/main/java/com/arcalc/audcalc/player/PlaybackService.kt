package com.arcalc.audcalc.player

import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.arcalc.audcalc.data.AppDatabase
import com.arcalc.audcalc.data.SettingsStore
import com.arcalc.audcalc.data.SpatialMode
import com.arcalc.audcalc.providers.QuranApiProvider
import com.arcalc.audcalc.widget.MusicWidgetProvider
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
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
    @Volatile private var currentLoudnessNorm: Boolean = true

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var legacyEqualizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var eightDJob: Job? = null
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun attachAudioSession(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return
        if (sessionId == currentSessionId && (dynamicsProcessing != null || legacyEqualizer != null)) {
            apply(currentGains, currentPreamp)
            applySpatial(currentSpatial)
            applyLoudnessNorm(currentLoudnessNorm)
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
            bassBoost = BassBoost(0, sessionId).apply { enabled = false }
        }
        runCatching {
            @Suppress("DEPRECATION")
            virtualizer = Virtualizer(0, sessionId).apply { enabled = false }
        }
        runCatching {
            reverb = PresetReverb(0, sessionId).apply { enabled = false }
        }
        runCatching {
            loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                setTargetGain(320)
                enabled = currentLoudnessNorm
            }
        }

        apply(currentGains, currentPreamp)
        applySpatial(currentSpatial)
        applyLoudnessNorm(currentLoudnessNorm)
    }

    private fun initLegacyEqualizer(sessionId: Int) {
        runCatching {
            legacyEqualizer = Equalizer(0, sessionId).apply {
                enabled = true
            }
        }
    }

    fun applyLoudnessNorm(enabled: Boolean) {
        currentLoudnessNorm = enabled
        runCatching {
            loudnessEnhancer?.apply {
                setTargetGain(if (enabled) 320 else 0)
                this.enabled = enabled
            }
        }
    }

    fun apply(gains: List<Double>, preampDb: Double) {
        currentGains = List(10) { i -> (gains.getOrNull(i) ?: 0.0).coerceIn(-12.0, 12.0) }
        currentPreamp = preampDb.coerceIn(-12.0, 12.0)

        val lowAvg = ((currentGains[0] + currentGains[1]) / 2.0).coerceAtLeast(0.0)
        runCatching {
            bassBoost?.apply {
                val strength = ((lowAvg / 12.0) * 900.0).roundToInt().coerceIn(0, 1000).toShort()
                if (strengthSupported) setStrength(strength)
                enabled = strength > 0
            }
        }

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
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { reverb?.release() }
        runCatching { loudnessEnhancer?.release() }
        dynamicsProcessing = null
        legacyEqualizer = null
        bassBoost = null
        virtualizer = null
        reverb = null
        loudnessEnhancer = null
    }

    fun release() {
        releaseEffectsOnly()
        currentSessionId = C.AUDIO_SESSION_ID_UNSET
    }
}

class PlaybackService : MediaLibraryService() {

    private var mediaLibrarySession: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    private val libraryCallback = object : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId("root")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("audcalc")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val items = when (parentId) {
                "root" -> listOf(
                    browsableItem("favorites", "Favorites"),
                    browsableItem("quran_reciters", "Quran Reciters")
                )
                "quran_reciters" -> QuranApiProvider.featuredReciters.map { r ->
                    browsableItem("reciter:${r.id}", r.nameEn, r.nameAr)
                }
                else -> if (parentId.startsWith("reciter:")) {
                    val rid = parentId.removePrefix("reciter:")
                    val reciter = QuranApiProvider.featuredReciters.firstOrNull { it.id == rid }
                    if (reciter != null) {
                        QuranApiProvider.all114Surahs.take(30).map { s ->
                            val url = QuranApiProvider.surahAudioUrl(reciter.serverUrl, s.number)
                            MediaItem.Builder()
                                .setMediaId("quran_${rid}_${s.number}")
                                .setUri(url)
                                .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle("${s.number}. ${s.nameEn} (${s.nameAr})")
                                        .setArtist(reciter.nameEn)
                                        .setIsBrowsable(false)
                                        .setIsPlayable(true)
                                        .build()
                                )
                                .build()
                        }
                    } else emptyList()
                } else emptyList()
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
        }

        private fun browsableItem(id: String, title: String, subtitle: String? = null): MediaItem =
            MediaItem.Builder()
                .setMediaId(id)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(title)
                        .setSubtitle(subtitle)
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                )
                .build()
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val settings = SettingsStore(this)
        EqAudioEngine.applyLoudnessNorm(settings.loudnessNorm.value)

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
        // Ensure HlsMediaSource.Factory is linked and retained for SoundCloud / live HLS (.m3u8) streams
        HlsMediaSource.Factory(dataSourceFactory).setAllowChunklessPreparation(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val trackSelector = DefaultTrackSelector(this).apply {
            parameters = buildUponParameters()
                .setPreferredAudioRoleFlags(C.ROLE_FLAG_MAIN)
                .setSelectUndeterminedTextLanguage(true)
                .build()
        }

        val player = ExoPlayer.Builder(this)
            .setTrackSelector(trackSelector)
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

        mediaLibrarySession = MediaLibrarySession.Builder(this, player, libraryCallback).build()
        // Keep reference to AppDatabase warm for background queries if needed
        runCatching { AppDatabase.get(this) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaLibrarySession?.player
        if (player != null && !player.playWhenReady) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        EqAudioEngine.release()
        httpFactory = null
        mediaLibrarySession?.run {
            player.release()
            release()
        }
        mediaLibrarySession = null
        super.onDestroy()
    }
}
