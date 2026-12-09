package com.arcalc.audcalc.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

enum class SpatialMode(val key: String) {
    OFF("off"),
    SURROUND("surround"),
    EIGHT_D("8d");

    companion object {
        fun fromKey(k: String): SpatialMode = entries.firstOrNull { it.key == k } ?: OFF
    }
}

enum class PlayerDesign(val key: String) {
    CLASSIC("classic"),
    RING("ring"),
    FULL_ART("full_art"),
    RECORD("record"),
    CASSETTE("cassette"),
    VIDEO_ART("video_art"),
    VINTAGE_RADIO("vintage_radio");

    companion object {
        fun fromKey(k: String): PlayerDesign = entries.firstOrNull { it.key == k } ?: CLASSIC
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("audcalc_prefs", Context.MODE_PRIVATE)

    private val _themeId = MutableStateFlow(prefs.getString("theme_id", "warm-parchment") ?: "warm-parchment")
    val themeId: StateFlow<String> = _themeId.asStateFlow()

    private val _language = MutableStateFlow(prefs.getString("language", "en") ?: "en")
    val language: StateFlow<String> = _language.asStateFlow()

    private val _eqPreset = MutableStateFlow(prefs.getString("eq_preset", "Flat") ?: "Flat")
    val eqPreset: StateFlow<String> = _eqPreset.asStateFlow()

    private val _eqGains = MutableStateFlow(loadGains())
    val eqGains: StateFlow<List<Double>> = _eqGains.asStateFlow()

    private val _eqPreamp = MutableStateFlow(prefs.getFloat("eq_preamp", 0f).toDouble())
    val eqPreamp: StateFlow<Double> = _eqPreamp.asStateFlow()

    private val _spotifyClientId = MutableStateFlow(prefs.getString("sp_id", "") ?: "")
    val spotifyClientId: StateFlow<String> = _spotifyClientId.asStateFlow()

    private val _spotifyClientSecret = MutableStateFlow(prefs.getString("sp_secret", "") ?: "")
    val spotifyClientSecret: StateFlow<String> = _spotifyClientSecret.asStateFlow()

    private val _spatialMode = MutableStateFlow(
        SpatialMode.fromKey(prefs.getString("spatial_mode", "off") ?: "off")
    )
    val spatialMode: StateFlow<SpatialMode> = _spatialMode.asStateFlow()

    private val _vintageRadioMode = MutableStateFlow(prefs.getBoolean("vintage_radio", false))
    val vintageRadioMode: StateFlow<Boolean> = _vintageRadioMode.asStateFlow()

    private val _playerDesign = MutableStateFlow(
        PlayerDesign.fromKey(
            prefs.getString("player_design", if (prefs.getBoolean("vintage_radio", false)) "vintage_radio" else "classic")
                ?: "classic"
        )
    )
    val playerDesign: StateFlow<PlayerDesign> = _playerDesign.asStateFlow()

    private val _crossfadeSec = MutableStateFlow(prefs.getInt("crossfade_sec", 0).coerceIn(0, 12))
    val crossfadeSec: StateFlow<Int> = _crossfadeSec.asStateFlow()

    private val _loudnessNorm = MutableStateFlow(prefs.getBoolean("loudness_norm", true))
    val loudnessNorm: StateFlow<Boolean> = _loudnessNorm.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(prefs.getFloat("playback_speed", 1.0f).coerceIn(0.5f, 2.0f))
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _hideVideos = MutableStateFlow(prefs.getBoolean("hide_videos", false))
    val hideVideos: StateFlow<Boolean> = _hideVideos.asStateFlow()

    private val _whatsNewSeenVersion = MutableStateFlow(prefs.getString("whats_new_seen", "") ?: "")
    val whatsNewSeenVersion: StateFlow<String> = _whatsNewSeenVersion.asStateFlow()

    fun setThemeId(id: String) {
        _themeId.value = id
        prefs.edit().putString("theme_id", id).apply()
    }

    fun setLanguage(lang: String) {
        val norm = if (lang == "ar") "ar" else "en"
        _language.value = norm
        prefs.edit().putString("language", norm).apply()
    }

    fun setEq(preset: String, gains: List<Double>, preamp: Double) {
        _eqPreset.value = preset
        val clamped = List(10) { i -> (gains.getOrNull(i) ?: 0.0).coerceIn(-12.0, 12.0) }
        _eqGains.value = clamped
        val clampedPreamp = preamp.coerceIn(-12.0, 12.0)
        _eqPreamp.value = clampedPreamp
        val arr = JSONArray()
        clamped.forEach { arr.put(it) }
        prefs.edit()
            .putString("eq_preset", preset)
            .putString("eq_gains", arr.toString())
            .putFloat("eq_preamp", clampedPreamp.toFloat())
            .apply()
    }

    fun setSpotifyCredentials(id: String, secret: String) {
        _spotifyClientId.value = id.trim()
        _spotifyClientSecret.value = secret.trim()
        prefs.edit()
            .putString("sp_id", id.trim())
            .putString("sp_secret", secret.trim())
            .apply()
    }

    fun setSpatialMode(mode: SpatialMode) {
        _spatialMode.value = mode
        prefs.edit().putString("spatial_mode", mode.key).apply()
    }

    fun setVintageRadioMode(enabled: Boolean) {
        _vintageRadioMode.value = enabled
        prefs.edit().putBoolean("vintage_radio", enabled).apply()
        if (enabled) {
            setPlayerDesign(PlayerDesign.VINTAGE_RADIO)
        } else if (_playerDesign.value == PlayerDesign.VINTAGE_RADIO) {
            setPlayerDesign(PlayerDesign.CLASSIC)
        }
    }

    fun setPlayerDesign(design: PlayerDesign) {
        _playerDesign.value = design
        val isVintage = design == PlayerDesign.VINTAGE_RADIO
        _vintageRadioMode.value = isVintage
        prefs.edit()
            .putString("player_design", design.key)
            .putBoolean("vintage_radio", isVintage)
            .apply()
    }

    fun setCrossfadeSec(sec: Int) {
        val clamped = sec.coerceIn(0, 12)
        _crossfadeSec.value = clamped
        prefs.edit().putInt("crossfade_sec", clamped).apply()
    }

    fun setLoudnessNorm(enabled: Boolean) {
        _loudnessNorm.value = enabled
        prefs.edit().putBoolean("loudness_norm", enabled).apply()
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _playbackSpeed.value = clamped
        prefs.edit().putFloat("playback_speed", clamped).apply()
    }

    fun setHideVideos(enabled: Boolean) {
        _hideVideos.value = enabled
        prefs.edit().putBoolean("hide_videos", enabled).apply()
    }

    fun markWhatsNewSeen(version: String) {
        _whatsNewSeenVersion.value = version
        prefs.edit().putString("whats_new_seen", version).apply()
    }

    private fun loadGains(): List<Double> {
        val raw = prefs.getString("eq_gains", null) ?: return List(10) { 0.0 }
        return runCatching {
            val arr = JSONArray(raw)
            List(10) { i -> arr.optDouble(i, 0.0).coerceIn(-12.0, 12.0) }
        }.getOrDefault(List(10) { 0.0 })
    }
}
