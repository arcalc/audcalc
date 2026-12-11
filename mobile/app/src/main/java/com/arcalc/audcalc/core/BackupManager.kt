package com.arcalc.audcalc.core

import com.arcalc.audcalc.data.AppDatabase
import com.arcalc.audcalc.data.FavoriteEntity
import com.arcalc.audcalc.data.HistoryEntity
import com.arcalc.audcalc.data.PlaybackPositionEntity
import com.arcalc.audcalc.data.PlayerDesign
import com.arcalc.audcalc.data.PlaylistEntity
import com.arcalc.audcalc.data.PlaylistTrackEntity
import com.arcalc.audcalc.data.SettingsStore
import com.arcalc.audcalc.data.SpatialMode
import com.arcalc.audcalc.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

object BackupManager {

    suspend fun exportJson(db: AppDatabase, settings: SettingsStore): String = withContext(Dispatchers.IO) {
        val dao = db.dao()
        val root = JSONObject().apply {
            put("format", "audcalc-backup")
            put("version", "3.7.0")
            put("exportedAt", Instant.now().toString())

            val favArr = JSONArray()
            dao.getFavoritesSnapshot().forEach { fav ->
                AppDatabase.trackFromJsonString(fav.trackJson)?.let { favArr.put(it.toJson()) }
            }
            put("favorites", favArr)

            val histArr = JSONArray()
            dao.getHistorySnapshot().forEach { hist ->
                AppDatabase.trackFromJsonString(hist.trackJson)?.let { histArr.put(it.toJson()) }
            }
            put("history", histArr)

            val plArr = JSONArray()
            dao.getPlaylistsSnapshot().forEach { pl ->
                val tracksArr = JSONArray()
                dao.getPlaylistTracks(pl.id).forEach { pt ->
                    AppDatabase.trackFromJsonString(pt.trackJson)?.let { tracksArr.put(it.toJson()) }
                }
                plArr.put(JSONObject().apply {
                    put("name", pl.name)
                    put("tracks", tracksArr)
                })
            }
            put("playlists", plArr)

            val posArr = JSONArray()
            dao.getAllPlaybackPositions().forEach { pos ->
                posArr.put(JSONObject().apply {
                    put("uid", pos.uid)
                    put("positionMs", pos.positionMs)
                    put("durationMs", pos.durationMs)
                    put("updatedAt", pos.updatedAt)
                })
            }
            put("positions", posArr)

            put("settings", JSONObject().apply {
                put("themeId", settings.themeId.value)
                put("language", settings.language.value)
                put("playerDesign", settings.playerDesign.value.key)
                put("spatialMode", settings.spatialMode.value.key)
                put("crossfadeSec", settings.crossfadeSec.value)
                put("loudnessNorm", settings.loudnessNorm.value)
                put("playbackSpeed", settings.playbackSpeed.value.toDouble())
                put("pitchShift", settings.pitchShift.value.toDouble())
                put("audioFocusDucking", settings.audioFocusDucking.value)
                put("defaultStreamMode", settings.defaultStreamMode.value)
                put("eqPreset", settings.eqPreset.value)
                put("eqGains", JSONArray(settings.eqGains.value))
                put("eqPreamp", settings.eqPreamp.value)
                put("themeMode", settings.themeMode.value)
                put("dynamicCoverTintEnabled", settings.dynamicCoverTintEnabled.value)
                put("dynamicCoverTintIntensity", settings.dynamicCoverTintIntensity.value.toDouble())
                put("fontScaleMode", settings.fontScaleMode.value)
                put("cornerStyle", settings.cornerStyle.value)
                put("glassBlurEnabled", settings.glassBlurEnabled.value)
                put("miniPlayerStyle", settings.miniPlayerStyle.value)
                put("coverQualityMode", settings.coverQualityMode.value)
                put("seekSkipSeconds", settings.seekSkipSeconds.value)
                put("autoResumePosition", settings.autoResumePosition.value)
                put("gaplessPlayback", settings.gaplessPlayback.value)
                put("keepScreenOn", settings.keepScreenOn.value)
                put("swipeGesturesEnabled", settings.swipeGesturesEnabled.value)
                put("swipeDownMinimizeEnabled", settings.swipeDownMinimizeEnabled.value)
                put("eightDRotationSpeed", settings.eightDRotationSpeed.value.toDouble())
                put("bassBoostPercent", settings.bassBoostPercent.value)
                put("vocalClarityBoost", settings.vocalClarityBoost.value)
                put("defaultRiwayah", settings.defaultRiwayah.value)
                put("featuredRecitersEnabled", settings.featuredRecitersEnabled.value)
                put("quranFontSizeSp", settings.quranFontSizeSp.value)
                put("showTafsirMuyassar", settings.showTafsirMuyassar.value)
                put("showEnglishTranslation", settings.showEnglishTranslation.value)
                put("autoScrollLyrics", settings.autoScrollLyrics.value)
                put("liveSearchSuggestionsEnabled", settings.liveSearchSuggestionsEnabled.value)
                put("searchHistoryEnabled", settings.searchHistoryEnabled.value)
                put("defaultDownloadFormat", settings.defaultDownloadFormat.value)
                put("maxConcurrentDownloads", settings.maxConcurrentDownloads.value)
                put("customBlockedTerms", JSONArray(settings.customBlockedTerms.value))
            })
        }
        root.toString(2)
    }

    suspend fun importJson(raw: String, db: AppDatabase, settings: SettingsStore): Boolean = withContext(Dispatchers.IO) {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext false
        if (root.optString("format") != "audcalc-backup") return@withContext false

        val dao = db.dao()
        val now = System.currentTimeMillis()

        val favArr = root.optJSONArray("favorites")
        if (favArr != null) {
            for (i in 0 until favArr.length()) {
                val t = Track.fromJson(favArr.getJSONObject(i))
                if (t.id.isNotBlank() && t.title.isNotBlank()) {
                    dao.insertFavorite(FavoriteEntity(t.uid, t.toJson().toString(), now))
                }
            }
        }

        val histArr = root.optJSONArray("history")
        if (histArr != null) {
            for (i in histArr.length() - 1 downTo 0) {
                val t = Track.fromJson(histArr.getJSONObject(i))
                if (t.id.isNotBlank() && t.title.isNotBlank()) {
                    dao.insertHistory(HistoryEntity(uid = t.uid, trackJson = t.toJson().toString(), playedAt = now))
                }
            }
        }

        val plArr = root.optJSONArray("playlists")
        if (plArr != null) {
            for (i in 0 until plArr.length()) {
                val po = plArr.getJSONObject(i)
                val name = po.optString("name").trim()
                if (name.isBlank()) continue
                val pid = dao.insertPlaylist(PlaylistEntity(name = name, createdAt = now))
                val tracksArr = po.optJSONArray("tracks") ?: continue
                for (j in 0 until tracksArr.length()) {
                    val t = Track.fromJson(tracksArr.getJSONObject(j))
                    if (t.id.isNotBlank() && t.title.isNotBlank()) {
                        dao.insertPlaylistTrack(
                            PlaylistTrackEntity(
                                playlistId = pid,
                                position = j,
                                uid = t.uid,
                                trackJson = t.toJson().toString()
                            )
                        )
                    }
                }
            }
        }

        val posArr = root.optJSONArray("positions")
        if (posArr != null) {
            for (i in 0 until posArr.length()) {
                val p = posArr.getJSONObject(i)
                val uid = p.optString("uid")
                if (uid.isNotBlank()) {
                    dao.upsertPlaybackPosition(
                        PlaybackPositionEntity(
                            uid = uid,
                            positionMs = p.optLong("positionMs", 0L),
                            durationMs = p.optLong("durationMs", 0L),
                            updatedAt = p.optLong("updatedAt", now)
                        )
                    )
                }
            }
        }

        val st = root.optJSONObject("settings")
        if (st != null) {
            st.optString("themeId").takeIf { it.isNotBlank() }?.let { settings.setThemeId(it) }
            st.optString("language").takeIf { it.isNotBlank() }?.let { settings.setLanguage(it) }
            st.optString("playerDesign").takeIf { it.isNotBlank() }?.let { settings.setPlayerDesign(PlayerDesign.fromKey(it)) }
            st.optString("spatialMode").takeIf { it.isNotBlank() }?.let { settings.setSpatialMode(SpatialMode.fromKey(it)) }
            if (st.has("crossfadeSec")) settings.setCrossfadeSec(st.optInt("crossfadeSec", 0))
            if (st.has("loudnessNorm")) settings.setLoudnessNorm(st.optBoolean("loudnessNorm", true))
            if (st.has("playbackSpeed")) settings.setPlaybackSpeed(st.optDouble("playbackSpeed", 1.0).toFloat())
            if (st.has("pitchShift")) settings.setPitchShift(st.optDouble("pitchShift", 1.0).toFloat())
            if (st.has("audioFocusDucking")) settings.setAudioFocusDucking(st.optBoolean("audioFocusDucking", true))
            st.optString("defaultStreamMode").takeIf { it.isNotBlank() }?.let { settings.setDefaultStreamMode(it) }
            st.optString("themeMode").takeIf { it.isNotBlank() }?.let { settings.setThemeMode(it) }
            if (st.has("dynamicCoverTintEnabled")) settings.setDynamicCoverTintEnabled(st.optBoolean("dynamicCoverTintEnabled", true))
            if (st.has("dynamicCoverTintIntensity")) settings.setDynamicCoverTintIntensity(st.optDouble("dynamicCoverTintIntensity", 0.65).toFloat())
            st.optString("fontScaleMode").takeIf { it.isNotBlank() }?.let { settings.setFontScaleMode(it) }
            st.optString("cornerStyle").takeIf { it.isNotBlank() }?.let { settings.setCornerStyle(it) }
            if (st.has("glassBlurEnabled")) settings.setGlassBlurEnabled(st.optBoolean("glassBlurEnabled", true))
            st.optString("miniPlayerStyle").takeIf { it.isNotBlank() }?.let { settings.setMiniPlayerStyle(it) }
            st.optString("coverQualityMode").takeIf { it.isNotBlank() }?.let { settings.setCoverQualityMode(it) }
            if (st.has("seekSkipSeconds")) settings.setSeekSkipSeconds(st.optInt("seekSkipSeconds", 10))
            if (st.has("autoResumePosition")) settings.setAutoResumePosition(st.optBoolean("autoResumePosition", true))
            if (st.has("gaplessPlayback")) settings.setGaplessPlayback(st.optBoolean("gaplessPlayback", true))
            if (st.has("keepScreenOn")) settings.setKeepScreenOn(st.optBoolean("keepScreenOn", false))
            if (st.has("swipeGesturesEnabled")) settings.setSwipeGesturesEnabled(st.optBoolean("swipeGesturesEnabled", true))
            if (st.has("swipeDownMinimizeEnabled")) settings.setSwipeDownMinimizeEnabled(st.optBoolean("swipeDownMinimizeEnabled", true))
            if (st.has("eightDRotationSpeed")) settings.setEightDRotationSpeed(st.optDouble("eightDRotationSpeed", 1.0).toFloat())
            if (st.has("bassBoostPercent")) settings.setBassBoostPercent(st.optInt("bassBoostPercent", 0))
            if (st.has("vocalClarityBoost")) settings.setVocalClarityBoost(st.optBoolean("vocalClarityBoost", false))
            st.optString("defaultRiwayah").takeIf { it.isNotBlank() }?.let { settings.setDefaultRiwayah(it) }
            if (st.has("featuredRecitersEnabled")) settings.setFeaturedRecitersEnabled(st.optBoolean("featuredRecitersEnabled", true))
            if (st.has("quranFontSizeSp")) settings.setQuranFontSizeSp(st.optInt("quranFontSizeSp", 22))
            if (st.has("showTafsirMuyassar")) settings.setShowTafsirMuyassar(st.optBoolean("showTafsirMuyassar", true))
            if (st.has("showEnglishTranslation")) settings.setShowEnglishTranslation(st.optBoolean("showEnglishTranslation", true))
            if (st.has("autoScrollLyrics")) settings.setAutoScrollLyrics(st.optBoolean("autoScrollLyrics", true))
            if (st.has("liveSearchSuggestionsEnabled")) settings.setLiveSearchSuggestionsEnabled(st.optBoolean("liveSearchSuggestionsEnabled", true))
            if (st.has("searchHistoryEnabled")) settings.setSearchHistoryEnabled(st.optBoolean("searchHistoryEnabled", true))
            st.optString("defaultDownloadFormat").takeIf { it.isNotBlank() }?.let { settings.setDefaultDownloadFormat(it) }
            if (st.has("maxConcurrentDownloads")) settings.setMaxConcurrentDownloads(st.optInt("maxConcurrentDownloads", 2))
            val customTerms = st.optJSONArray("customBlockedTerms")
            if (customTerms != null) {
                settings.setCustomBlockedTerms(List(customTerms.length()) { idx -> customTerms.optString(idx) })
            }
            val eqG = st.optJSONArray("eqGains")
            if (eqG != null) {
                val list = List(10) { idx -> eqG.optDouble(idx, 0.0) }
                settings.setEq(st.optString("eqPreset", "Flat"), list, st.optDouble("eqPreamp", 0.0))
            }
        }
        true
    }
}
