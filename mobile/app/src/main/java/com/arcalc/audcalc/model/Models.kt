package com.arcalc.audcalc.model

import com.arcalc.audcalc.providers.ArtworkResolver
import org.json.JSONObject

enum class Source(val key: String, val badge: String, val displayName: String) {
    YouTube("youtube", "YT", "YouTube"),
    YouTubeMusic("youtubemusic", "YTM", "YouTube Music"),
    SoundCloud("soundcloud", "SC", "SoundCloud"),
    Spotify("spotify", "SP", "Spotify"),
    Local("local", "LOC", "Local");

    companion object {
        fun fromKey(key: String): Source = entries.firstOrNull { it.key == key } ?: Local
    }
}

enum class RepeatMode { OFF, ONE, ALL }

data class Track(
    val id: String,
    val source: Source,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val category: String = "",
    val isrc: String = "",
    val durationMs: Long = 0L,
    val webUrl: String = "",
    val coverUrl: String = "",
    val hasVideo: Boolean = false,
    val isLive: Boolean = false,
    val channelId: String = "",
    val channelHandle: String = ""
) {
    val uid: String get() = "${source.key}:$id"

    fun durationText(): String {
        if (isLive) return "LIVE"
        val total = (durationMs / 1000L).coerceAtLeast(0L)
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("source", source.key)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("category", category)
        put("isrc", isrc)
        put("durationMs", durationMs)
        put("webUrl", webUrl)
        put("coverUrl", coverUrl)
        put("hasVideo", hasVideo)
        put("isLive", isLive)
        if (channelId.isNotEmpty()) put("channelId", channelId)
        if (channelHandle.isNotEmpty()) put("channelHandle", channelHandle)
    }

    companion object {
        fun fromJson(o: JSONObject): Track = Track(
            id = o.optString("id"),
            source = Source.fromKey(o.optString("source")),
            title = o.optString("title"),
            artist = o.optString("artist"),
            album = o.optString("album"),
            category = o.optString("category"),
            isrc = o.optString("isrc"),
            durationMs = o.optLong("durationMs", 0L),
            webUrl = o.optString("webUrl"),
            coverUrl = ArtworkResolver.upgradeArtworkUrl(o.optString("coverUrl")),
            hasVideo = o.optBoolean("hasVideo", false),
            isLive = o.optBoolean("isLive", false),
            channelId = o.optString("channelId"),
            channelHandle = o.optString("channelHandle")
        )
    }
}

data class StreamInfo(
    val videoUrl: String = "",
    val audioUrl: String = "",
    val headers: Map<String, String> = emptyMap(),
    val durationMs: Long = 0L,
    val isLive: Boolean = false
) {
    val hasVideo: Boolean get() = videoUrl.isNotEmpty()
    val hasAudio: Boolean get() = audioUrl.isNotEmpty()
    val isValid: Boolean get() = hasVideo || hasAudio
}

data class LyricLine(
    val timeMs: Long,
    val text: String
)

enum class DownloadState { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

data class DownloadItem(
    val id: Int,
    val track: Track,
    val formatKey: String,
    val state: DownloadState = DownloadState.QUEUED,
    val percent: Int = 0,
    val speedBps: Double = -1.0,
    val etaSec: Long = -1L,
    val filePath: String = "",
    val error: String = ""
)

data class ThemeDefinition(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val bgPrimary: String,
    val bgSecondary: String,
    val bgElevated: String,
    val bgInput: String,
    val textPrimary: String,
    val textSecondary: String,
    val textMuted: String,
    val accent: String,
    val accentHover: String,
    val accentText: String,
    val border: String,
    val borderFocus: String,
    val success: String,
    val warning: String,
    val error: String
)
