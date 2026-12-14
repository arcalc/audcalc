package com.arcalc.audcalc.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import com.arcalc.audcalc.model.AudioRepositoryConfig
import com.arcalc.audcalc.model.LibraryTab
import com.arcalc.audcalc.model.NatureSoundType
import com.arcalc.audcalc.model.SeekBarStyle
import com.arcalc.audcalc.model.TrackSortOrder
import com.arcalc.audcalc.model.VisualizerStyle
import org.json.JSONObject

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

    private val _hasCompletedInitialSetup = MutableStateFlow(prefs.getBoolean("initial_setup_done", false))
    val hasCompletedInitialSetup: StateFlow<Boolean> = _hasCompletedInitialSetup.asStateFlow()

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

    private val _pitchShift = MutableStateFlow(prefs.getFloat("pitch_shift", 1.0f).coerceIn(0.8f, 1.2f))
    val pitchShift: StateFlow<Float> = _pitchShift.asStateFlow()

    private val _audioFocusDucking = MutableStateFlow(prefs.getBoolean("audio_focus_ducking", true))
    val audioFocusDucking: StateFlow<Boolean> = _audioFocusDucking.asStateFlow()

    private val _defaultStreamMode = MutableStateFlow(prefs.getString("default_stream_mode", "audio") ?: "audio")
    val defaultStreamMode: StateFlow<String> = _defaultStreamMode.asStateFlow()

    private val _hideVideos = MutableStateFlow(prefs.getBoolean("hide_videos", false))
    val hideVideos: StateFlow<Boolean> = _hideVideos.asStateFlow()

    // Strict No-Auto-Play on Search by default
    private val _autoPlayOnSearch = MutableStateFlow(prefs.getBoolean("auto_play_on_search", false))
    val autoPlayOnSearch: StateFlow<Boolean> = _autoPlayOnSearch.asStateFlow()

    private val _liveSearchSuggestionsEnabled = MutableStateFlow(prefs.getBoolean("live_search_suggestions", true))
    val liveSearchSuggestionsEnabled: StateFlow<Boolean> = _liveSearchSuggestionsEnabled.asStateFlow()

    private val _searchHistoryEnabled = MutableStateFlow(prefs.getBoolean("search_history_enabled", true))
    val searchHistoryEnabled: StateFlow<Boolean> = _searchHistoryEnabled.asStateFlow()

    private val _whatsNewSeenVersion = MutableStateFlow(prefs.getString("whats_new_seen", "") ?: "")
    val whatsNewSeenVersion: StateFlow<String> = _whatsNewSeenVersion.asStateFlow()

    private val _themeMode = MutableStateFlow(prefs.getString("theme_mode", "system") ?: "system")
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _dynamicCoverTintEnabled = MutableStateFlow(prefs.getBoolean("dynamic_cover_tint", true))
    val dynamicCoverTintEnabled: StateFlow<Boolean> = _dynamicCoverTintEnabled.asStateFlow()

    private val _dynamicCoverTintIntensity = MutableStateFlow(prefs.getFloat("dynamic_cover_tint_intensity", 0.65f).coerceIn(0f, 1f))
    val dynamicCoverTintIntensity: StateFlow<Float> = _dynamicCoverTintIntensity.asStateFlow()

    private val _fontScaleMode = MutableStateFlow(prefs.getString("font_scale_mode", "normal") ?: "normal")
    val fontScaleMode: StateFlow<String> = _fontScaleMode.asStateFlow()

    private val _cornerStyle = MutableStateFlow(prefs.getString("corner_style", "rounded") ?: "rounded")
    val cornerStyle: StateFlow<String> = _cornerStyle.asStateFlow()

    private val _glassBlurEnabled = MutableStateFlow(prefs.getBoolean("glass_blur", true))
    val glassBlurEnabled: StateFlow<Boolean> = _glassBlurEnabled.asStateFlow()

    private val _miniPlayerStyle = MutableStateFlow(prefs.getString("mini_player_style", "docked") ?: "docked")
    val miniPlayerStyle: StateFlow<String> = _miniPlayerStyle.asStateFlow()

    private val _coverQualityMode = MutableStateFlow(prefs.getString("cover_quality_mode", "ultra_hd") ?: "ultra_hd")
    val coverQualityMode: StateFlow<String> = _coverQualityMode.asStateFlow()

    private val _seekSkipSeconds = MutableStateFlow(prefs.getInt("seek_skip_sec", 10).coerceIn(5, 30))
    val seekSkipSeconds: StateFlow<Int> = _seekSkipSeconds.asStateFlow()

    private val _autoResumePosition = MutableStateFlow(prefs.getBoolean("auto_resume_position", true))
    val autoResumePosition: StateFlow<Boolean> = _autoResumePosition.asStateFlow()

    private val _gaplessPlayback = MutableStateFlow(prefs.getBoolean("gapless_playback", true))
    val gaplessPlayback: StateFlow<Boolean> = _gaplessPlayback.asStateFlow()

    private val _keepScreenOn = MutableStateFlow(prefs.getBoolean("keep_screen_on", false))
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    private val _swipeGesturesEnabled = MutableStateFlow(prefs.getBoolean("swipe_gestures", true))
    val swipeGesturesEnabled: StateFlow<Boolean> = _swipeGesturesEnabled.asStateFlow()

    private val _swipeDownMinimizeEnabled = MutableStateFlow(prefs.getBoolean("swipe_down_minimize", true))
    val swipeDownMinimizeEnabled: StateFlow<Boolean> = _swipeDownMinimizeEnabled.asStateFlow()

    private val _eightDRotationSpeed = MutableStateFlow(prefs.getFloat("eight_d_speed", 1.0f).coerceIn(0.4f, 2.5f))
    val eightDRotationSpeed: StateFlow<Float> = _eightDRotationSpeed.asStateFlow()

    private val _bassBoostPercent = MutableStateFlow(prefs.getInt("bass_boost_pct", 0).coerceIn(0, 100))
    val bassBoostPercent: StateFlow<Int> = _bassBoostPercent.asStateFlow()

    private val _vocalClarityBoost = MutableStateFlow(prefs.getBoolean("vocal_clarity_boost", false))
    val vocalClarityBoost: StateFlow<Boolean> = _vocalClarityBoost.asStateFlow()

    // v4.0 UI & Library Customization
    private val _tabOrder = MutableStateFlow(loadTabOrder())
    val tabOrder: StateFlow<List<LibraryTab>> = _tabOrder.asStateFlow()

    private val _hiddenTabs = MutableStateFlow(loadStringList("hidden_tabs").toSet())
    val hiddenTabs: StateFlow<Set<String>> = _hiddenTabs.asStateFlow()

    private val _seekBarStyle = MutableStateFlow(SeekBarStyle.fromKey(prefs.getString("seek_bar_style", "regular") ?: "regular"))
    val seekBarStyle: StateFlow<SeekBarStyle> = _seekBarStyle.asStateFlow()

    private val _showLyricsInPlayer = MutableStateFlow(prefs.getBoolean("show_lyrics_in_player", true))
    val showLyricsInPlayer: StateFlow<Boolean> = _showLyricsInPlayer.asStateFlow()

    private val _visualizerStyle = MutableStateFlow(VisualizerStyle.fromKey(prefs.getString("visualizer_style", "wave") ?: "wave"))
    val visualizerStyle: StateFlow<VisualizerStyle> = _visualizerStyle.asStateFlow()

    private val _visualizerSensitivity = MutableStateFlow(prefs.getFloat("visualizer_sensitivity", 1.0f).coerceIn(0.4f, 2.0f))
    val visualizerSensitivity: StateFlow<Float> = _visualizerSensitivity.asStateFlow()

    // v4.0 Audiophile DSP & Nature Sounds
    private val _trebleBoostPercent = MutableStateFlow(prefs.getInt("treble_boost_pct", 0).coerceIn(0, 100))
    val trebleBoostPercent: StateFlow<Int> = _trebleBoostPercent.asStateFlow()

    private val _volumeBoosterPercent = MutableStateFlow(prefs.getInt("volume_booster_pct", 0).coerceIn(0, 100))
    val volumeBoosterPercent: StateFlow<Int> = _volumeBoosterPercent.asStateFlow()

    private val _natureSoundType = MutableStateFlow(NatureSoundType.fromKey(prefs.getString("nature_sound_type", "off") ?: "off"))
    val natureSoundType: StateFlow<NatureSoundType> = _natureSoundType.asStateFlow()

    private val _natureSoundVolume = MutableStateFlow(prefs.getFloat("nature_sound_vol", 0.35f).coerceIn(0f, 1f))
    val natureSoundVolume: StateFlow<Float> = _natureSoundVolume.asStateFlow()

    // v4.0 Local Folders & Short Audio Filter
    private val _includedFolders = MutableStateFlow(loadStringList("included_folders"))
    val includedFolders: StateFlow<List<String>> = _includedFolders.asStateFlow()

    private val _excludedFolders = MutableStateFlow(loadStringList("excluded_folders"))
    val excludedFolders: StateFlow<List<String>> = _excludedFolders.asStateFlow()

    private val _minAudioDurationSec = MutableStateFlow(prefs.getInt("min_audio_duration_sec", 0).coerceIn(0, 300))
    val minAudioDurationSec: StateFlow<Int> = _minAudioDurationSec.asStateFlow()

    private val _trackSortOrder = MutableStateFlow(TrackSortOrder.fromKey(prefs.getString("track_sort_order", "date_added") ?: "date_added"))
    val trackSortOrder: StateFlow<TrackSortOrder> = _trackSortOrder.asStateFlow()

    // v4.0 Repositories & Sources Manager
    private val _repositories = MutableStateFlow(loadRepositories())
    val repositories: StateFlow<List<AudioRepositoryConfig>> = _repositories.asStateFlow()


    private val _defaultRiwayah = MutableStateFlow(prefs.getString("default_riwayah", "hafs") ?: "hafs")
    val defaultRiwayah: StateFlow<String> = _defaultRiwayah.asStateFlow()

    private val _featuredRecitersEnabled = MutableStateFlow(prefs.getBoolean("featured_reciters_enabled", true))
    val featuredRecitersEnabled: StateFlow<Boolean> = _featuredRecitersEnabled.asStateFlow()

    private val _quranFontSizeSp = MutableStateFlow(prefs.getInt("quran_font_sp", 22).coerceIn(16, 34))
    val quranFontSizeSp: StateFlow<Int> = _quranFontSizeSp.asStateFlow()

    private val _showTafsirMuyassar = MutableStateFlow(prefs.getBoolean("show_tafsir_muyassar", true))
    val showTafsirMuyassar: StateFlow<Boolean> = _showTafsirMuyassar.asStateFlow()

    private val _showEnglishTranslation = MutableStateFlow(prefs.getBoolean("show_en_translation", true))
    val showEnglishTranslation: StateFlow<Boolean> = _showEnglishTranslation.asStateFlow()

    private val _autoScrollLyrics = MutableStateFlow(prefs.getBoolean("auto_scroll_lyrics", true))
    val autoScrollLyrics: StateFlow<Boolean> = _autoScrollLyrics.asStateFlow()

    private val _defaultDownloadFormat = MutableStateFlow(prefs.getString("default_dl_format", "m4a") ?: "m4a")
    val defaultDownloadFormat: StateFlow<String> = _defaultDownloadFormat.asStateFlow()

    private val _maxConcurrentDownloads = MutableStateFlow(prefs.getInt("max_concurrent_dl", 2).coerceIn(1, 5))
    val maxConcurrentDownloads: StateFlow<Int> = _maxConcurrentDownloads.asStateFlow()

    private val _customBlockedTerms = MutableStateFlow(loadStringList("custom_blocked_terms"))
    val customBlockedTerms: StateFlow<List<String>> = _customBlockedTerms.asStateFlow()

    fun setHasCompletedInitialSetup(done: Boolean) {
        _hasCompletedInitialSetup.value = done
        prefs.edit().putBoolean("initial_setup_done", done).apply()
    }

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

    fun setPitchShift(pitch: Float) {
        val clamped = pitch.coerceIn(0.8f, 1.2f)
        _pitchShift.value = clamped
        prefs.edit().putFloat("pitch_shift", clamped).apply()
    }

    fun setAudioFocusDucking(enabled: Boolean) {
        _audioFocusDucking.value = enabled
        prefs.edit().putBoolean("audio_focus_ducking", enabled).apply()
    }

    fun setDefaultStreamMode(mode: String) {
        val clean = if (mode == "video") "video" else "audio"
        _defaultStreamMode.value = clean
        prefs.edit().putString("default_stream_mode", clean).apply()
    }

    fun setHideVideos(enabled: Boolean) {
        _hideVideos.value = enabled
        prefs.edit().putBoolean("hide_videos", enabled).apply()
    }

    fun setAutoPlayOnSearch(enabled: Boolean) {
        _autoPlayOnSearch.value = enabled
        prefs.edit().putBoolean("auto_play_on_search", enabled).apply()
    }

    fun setLiveSearchSuggestionsEnabled(enabled: Boolean) {
        _liveSearchSuggestionsEnabled.value = enabled
        prefs.edit().putBoolean("live_search_suggestions", enabled).apply()
    }

    fun setSearchHistoryEnabled(enabled: Boolean) {
        _searchHistoryEnabled.value = enabled
        prefs.edit().putBoolean("search_history_enabled", enabled).apply()
    }

    fun markWhatsNewSeen(version: String) {
        _whatsNewSeenVersion.value = version
        prefs.edit().putString("whats_new_seen", version).apply()
    }

    fun setThemeMode(mode: String) {
        _themeMode.value = mode
        prefs.edit().putString("theme_mode", mode).apply()
    }

    fun setDynamicCoverTintEnabled(enabled: Boolean) {
        _dynamicCoverTintEnabled.value = enabled
        prefs.edit().putBoolean("dynamic_cover_tint", enabled).apply()
    }

    fun setDynamicCoverTintIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0f, 1f)
        _dynamicCoverTintIntensity.value = clamped
        prefs.edit().putFloat("dynamic_cover_tint_intensity", clamped).apply()
    }

    fun setFontScaleMode(mode: String) {
        _fontScaleMode.value = mode
        prefs.edit().putString("font_scale_mode", mode).apply()
    }

    fun setCornerStyle(style: String) {
        _cornerStyle.value = style
        prefs.edit().putString("corner_style", style).apply()
    }

    fun setGlassBlurEnabled(enabled: Boolean) {
        _glassBlurEnabled.value = enabled
        prefs.edit().putBoolean("glass_blur", enabled).apply()
    }

    fun setMiniPlayerStyle(style: String) {
        _miniPlayerStyle.value = style
        prefs.edit().putString("mini_player_style", style).apply()
    }

    fun setCoverQualityMode(mode: String) {
        _coverQualityMode.value = mode
        prefs.edit().putString("cover_quality_mode", mode).apply()
    }

    fun setSeekSkipSeconds(sec: Int) {
        val clamped = sec.coerceIn(5, 30)
        _seekSkipSeconds.value = clamped
        prefs.edit().putInt("seek_skip_sec", clamped).apply()
    }

    fun setAutoResumePosition(enabled: Boolean) {
        _autoResumePosition.value = enabled
        prefs.edit().putBoolean("auto_resume_position", enabled).apply()
    }

    fun setGaplessPlayback(enabled: Boolean) {
        _gaplessPlayback.value = enabled
        prefs.edit().putBoolean("gapless_playback", enabled).apply()
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _keepScreenOn.value = enabled
        prefs.edit().putBoolean("keep_screen_on", enabled).apply()
    }

    fun setSwipeGesturesEnabled(enabled: Boolean) {
        _swipeGesturesEnabled.value = enabled
        prefs.edit().putBoolean("swipe_gestures", enabled).apply()
    }

    fun setSwipeDownMinimizeEnabled(enabled: Boolean) {
        _swipeDownMinimizeEnabled.value = enabled
        prefs.edit().putBoolean("swipe_down_minimize", enabled).apply()
    }

    fun setEightDRotationSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.4f, 2.5f)
        _eightDRotationSpeed.value = clamped
        prefs.edit().putFloat("eight_d_speed", clamped).apply()
    }

    fun setBassBoostPercent(pct: Int) {
        val clamped = pct.coerceIn(0, 100)
        _bassBoostPercent.value = clamped
        prefs.edit().putInt("bass_boost_pct", clamped).apply()
    }

    fun setVocalClarityBoost(enabled: Boolean) {
        _vocalClarityBoost.value = enabled
        prefs.edit().putBoolean("vocal_clarity_boost", enabled).apply()
    }

    fun setDefaultRiwayah(riwayah: String) {
        val clean = if (riwayah == "warsh") "warsh" else "hafs"
        _defaultRiwayah.value = clean
        prefs.edit().putString("default_riwayah", clean).apply()
    }

    fun setFeaturedRecitersEnabled(enabled: Boolean) {
        _featuredRecitersEnabled.value = enabled
        prefs.edit().putBoolean("featured_reciters_enabled", enabled).apply()
    }

    fun setQuranFontSizeSp(sp: Int) {
        val clamped = sp.coerceIn(16, 34)
        _quranFontSizeSp.value = clamped
        prefs.edit().putInt("quran_font_sp", clamped).apply()
    }

    fun setShowTafsirMuyassar(enabled: Boolean) {
        _showTafsirMuyassar.value = enabled
        prefs.edit().putBoolean("show_tafsir_muyassar", enabled).apply()
    }

    fun setShowEnglishTranslation(enabled: Boolean) {
        _showEnglishTranslation.value = enabled
        prefs.edit().putBoolean("show_en_translation", enabled).apply()
    }

    fun setAutoScrollLyrics(enabled: Boolean) {
        _autoScrollLyrics.value = enabled
        prefs.edit().putBoolean("auto_scroll_lyrics", enabled).apply()
    }

    fun setDefaultDownloadFormat(fmt: String) {
        _defaultDownloadFormat.value = fmt
        prefs.edit().putString("default_dl_format", fmt).apply()
    }

    fun setMaxConcurrentDownloads(count: Int) {
        val clamped = count.coerceIn(1, 5)
        _maxConcurrentDownloads.value = clamped
        prefs.edit().putInt("max_concurrent_dl", clamped).apply()
    }

    fun setCustomBlockedTerms(terms: List<String>) {
        val clean = terms.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        _customBlockedTerms.value = clean
        val arr = JSONArray()
        clean.forEach { arr.put(it) }
        prefs.edit().putString("custom_blocked_terms", arr.toString()).apply()
    }


    // v4.0 Setters
    fun setTabOrder(order: List<LibraryTab>) {
        val full = (order + LibraryTab.defaultOrder).distinct()
        _tabOrder.value = full
        prefs.edit().putString("tab_order", JSONArray(full.map { it.key }).toString()).apply()
    }

    fun setTabVisible(tab: LibraryTab, visible: Boolean) {
        val next = _hiddenTabs.value.toMutableSet()
        if (visible) next.remove(tab.key) else if (tab != LibraryTab.HOME) next.add(tab.key)
        _hiddenTabs.value = next
        prefs.edit().putString("hidden_tabs", JSONArray(next.toList()).toString()).apply()
    }

    fun setSeekBarStyle(style: SeekBarStyle) {
        _seekBarStyle.value = style
        prefs.edit().putString("seek_bar_style", style.key).apply()
    }

    fun setShowLyricsInPlayer(show: Boolean) {
        _showLyricsInPlayer.value = show
        prefs.edit().putBoolean("show_lyrics_in_player", show).apply()
    }

    fun setVisualizerStyle(style: VisualizerStyle) {
        _visualizerStyle.value = style
        prefs.edit().putString("visualizer_style", style.key).apply()
    }

    fun setVisualizerSensitivity(sens: Float) {
        val clamped = sens.coerceIn(0.4f, 2.0f)
        _visualizerSensitivity.value = clamped
        prefs.edit().putFloat("visualizer_sensitivity", clamped).apply()
    }

    fun setTrebleBoostPercent(pct: Int) {
        val clamped = pct.coerceIn(0, 100)
        _trebleBoostPercent.value = clamped
        prefs.edit().putInt("treble_boost_pct", clamped).apply()
    }

    fun setVolumeBoosterPercent(pct: Int) {
        val clamped = pct.coerceIn(0, 100)
        _volumeBoosterPercent.value = clamped
        prefs.edit().putInt("volume_booster_pct", clamped).apply()
    }

    fun setNatureSoundType(type: NatureSoundType) {
        _natureSoundType.value = type
        prefs.edit().putString("nature_sound_type", type.key).apply()
    }

    fun setNatureSoundVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1f)
        _natureSoundVolume.value = clamped
        prefs.edit().putFloat("nature_sound_vol", clamped).apply()
    }

    fun setIncludedFolders(folders: List<String>) {
        val clean = folders.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        _includedFolders.value = clean
        prefs.edit().putString("included_folders", JSONArray(clean).toString()).apply()
    }

    fun setExcludedFolders(folders: List<String>) {
        val clean = folders.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        _excludedFolders.value = clean
        prefs.edit().putString("excluded_folders", JSONArray(clean).toString()).apply()
    }

    fun setMinAudioDurationSec(sec: Int) {
        val clamped = sec.coerceIn(0, 300)
        _minAudioDurationSec.value = clamped
        prefs.edit().putInt("min_audio_duration_sec", clamped).apply()
    }

    fun setTrackSortOrder(order: TrackSortOrder) {
        _trackSortOrder.value = order
        prefs.edit().putString("track_sort_order", order.key).apply()
    }

    fun setRepositories(repos: List<AudioRepositoryConfig>) {
        val sorted = repos.mapIndexed { idx, r -> r.copy(priority = idx) }
        _repositories.value = sorted
        val arr = JSONArray()
        sorted.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("repositories_json", arr.toString()).apply()
    }

    fun getSuggestionEtag(key: String): String = prefs.getString("etag_$key", "") ?: ""
    fun setSuggestionEtag(key: String, etag: String) {
        prefs.edit().putString("etag_$key", etag).apply()
    }

    private fun loadTabOrder(): List<LibraryTab> {
        val keys = loadStringList("tab_order")
        val parsed = keys.mapNotNull { LibraryTab.fromKey(it) }
        return (parsed + LibraryTab.defaultOrder).distinct()
    }

    private fun loadRepositories(): List<AudioRepositoryConfig> {
        val raw = prefs.getString("repositories_json", null) ?: return AudioRepositoryConfig.defaults()
        return runCatching {
            val arr = JSONArray(raw)
            val list = List(arr.length()) { i -> AudioRepositoryConfig.fromJson(arr.getJSONObject(i)) }
            list.ifEmpty { AudioRepositoryConfig.defaults() }
        }.getOrDefault(AudioRepositoryConfig.defaults())
    }

    private fun loadStringList(key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.optString(i).trim() }.filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
    }

    private fun loadGains(): List<Double> {
        val raw = prefs.getString("eq_gains", null) ?: return List(10) { 0.0 }
        return runCatching {
            val arr = JSONArray(raw)
            List(10) { i -> arr.optDouble(i, 0.0).coerceIn(-12.0, 12.0) }
        }.getOrDefault(List(10) { 0.0 })
    }
}
