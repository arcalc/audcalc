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
            put("version", "3.0.0")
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
                put("eightDRotationSpeed", settings.eightDRotationSpeed.value.toDouble())
                put("bassBoostPercent", settings.bassBoostPercent.value)
                put("vocalClarityBoost", settings.vocalClarityBoost.value)
                put("quranFontSizeSp", settings.quranFontSizeSp.value)
                put("showTafsirMuyassar", settings.showTafsirMuyassar.value)
                put("showEnglishTranslation", settings.showEnglishTranslation.value)
                put("autoScrollLyrics", settings.autoScrollLyrics.value)
                put("defaultDownloadFormat", settings.defaultDownloadFormat.value)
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
            val eqG = st.optJSONArray("eqGains")
            if (eqG != null) {
                val list = List(10) { idx -> eqG.optDouble(idx, 0.0) }
                settings.setEq(st.optString("eqPreset", "Flat"), list, st.optDouble("eqPreamp", 0.0))
            }
        }
        true
    }
}
