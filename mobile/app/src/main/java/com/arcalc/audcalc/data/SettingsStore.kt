package com.arcalc.audcalc.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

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

    private fun loadGains(): List<Double> {
        val raw = prefs.getString("eq_gains", null) ?: return List(10) { 0.0 }
        return runCatching {
            val arr = JSONArray(raw)
            List(10) { i -> arr.optDouble(i, 0.0).coerceIn(-12.0, 12.0) }
        }.getOrDefault(List(10) { 0.0 })
    }
}
