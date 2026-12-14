package com.arcalc.audcalc.model

import com.arcalc.audcalc.providers.ArtworkResolver
import org.json.JSONArray
import org.json.JSONObject

enum class Source(val key: String, val badge: String, val displayName: String) {
    YouTube("youtube", "YT", "YouTube"),
    YouTubeMusic("youtubemusic", "YTM", "YouTube Music"),
    SoundCloud("soundcloud", "SC", "SoundCloud"),
    Spotify("spotify", "SP", "Spotify"),
    ArchiveOrg("archiveorg", "IA", "Archive.org"),
    MP3Quran("mp3quran", "MQ", "MP3Quran"),
    QuranicAudio("quranicaudio", "QA", "Quranicaudio"),
    Islamway("islamway", "IW", "Islamway"),
    CustomRepo("custom", "RSS", "Custom Source"),
    Local("local", "LOC", "Local");

    companion object {
        fun fromKey(key: String): Source = entries.firstOrNull { it.key == key } ?: Local
    }
}

enum class RepeatMode { OFF, ONE, ALL }

enum class SeekBarStyle(val key: String, val labelEn: String, val labelAr: String) {
    REGULAR("regular", "Regular Slider", "شريط عادي"),
    WAVEFORM("waveform", "Waveform", "موجة صوتية"),
    PILL("pill", "Thick Pill", "شريط عريض"),
    SEGMENTED("segmented", "Segmented", "مقسّم");

    companion object {
        fun fromKey(k: String): SeekBarStyle = entries.firstOrNull { it.key == k } ?: REGULAR
    }
}

enum class VisualizerStyle(val key: String, val labelEn: String, val labelAr: String) {
    WAVE("wave", "Wave", "موجة"),
    BARS("bars", "Bars", "أعمدة"),
    RING("ring", "Ring", "حلقة"),
    SPECTRUM("spectrum", "Spectrum", "طيف");

    companion object {
        fun fromKey(k: String): VisualizerStyle = entries.firstOrNull { it.key == k } ?: WAVE
    }
}

enum class NatureSoundType(val key: String, val labelEn: String, val labelAr: String) {
    OFF("off", "Off", "إيقاف"),
    RAIN("rain", "Rain", "مطر"),
    WIND("wind", "Wind", "رياح"),
    BIRDS("birds", "Birds", "عصافير"),
    CRICKETS("crickets", "Night Crickets", "هدوء الليل");

    companion object {
        fun fromKey(k: String): NatureSoundType = entries.firstOrNull { it.key == k } ?: OFF
    }
}

enum class LibraryTab(val key: String, val titleEn: String, val titleAr: String) {
    HOME("home", "Home", "الرئيسية"),
    TRACKS("tracks", "Tracks", "المقاطع"),
    FOLDERS("folders", "Folders", "المجلدات"),
    ALBUMS("albums", "Albums", "الألبومات"),
    ARTISTS("artists", "Artists / Reciters", "القراء والفنانون"),
    TAGS("tags", "Tags", "الوسوم"),
    MOODS("moods", "Moods", "الحالات"),
    GENRES("genres", "Genres", "التصنيفات"),
    PLAYLISTS("playlists", "Playlists", "القوائم"),
    FAVORITES("favorites", "Favorites", "المفضلة");

    companion object {
        fun fromKey(k: String): LibraryTab? = entries.firstOrNull { it.key == k }
        val defaultOrder: List<LibraryTab> = entries.toList()
    }
}

enum class TrackSortOrder(val key: String, val labelEn: String, val labelAr: String) {
    DATE_ADDED("date_added", "Date Added", "تاريخ الإضافة"),
    DATE_MODIFIED("date_modified", "Date Modified", "تاريخ التعديل"),
    TITLE("title", "Title", "العنوان"),
    DURATION("duration", "Duration", "المدة"),
    ARTIST("artist", "Artist / Reciter", "القارئ / المنشئ"),
    FOLDER("folder", "Folder", "المجلد"),
    GENRE("genre", "Genre", "التصنيف"),
    TAGS("tags", "Tags", "الوسوم"),
    MOODS("moods", "Moods", "الحالات");

    companion object {
        fun fromKey(k: String): TrackSortOrder = entries.firstOrNull { it.key == k } ?: DATE_ADDED
    }
}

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
    val channelHandle: String = "",
    val folderPath: String = "",
    val genre: String = "",
    val tags: List<String> = emptyList(),
    val mood: String = "",
    val dateAddedSec: Long = 0L,
    val dateModifiedSec: Long = 0L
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
        if (folderPath.isNotEmpty()) put("folderPath", folderPath)
        if (genre.isNotEmpty()) put("genre", genre)
        if (tags.isNotEmpty()) put("tags", JSONArray(tags))
        if (mood.isNotEmpty()) put("mood", mood)
        if (dateAddedSec > 0L) put("dateAddedSec", dateAddedSec)
        if (dateModifiedSec > 0L) put("dateModifiedSec", dateModifiedSec)
    }

    companion object {
        fun fromJson(o: JSONObject): Track {
            val tagArr = o.optJSONArray("tags")
            val tagsList = buildList {
                if (tagArr != null) {
                    for (i in 0 until tagArr.length()) {
                        val t = tagArr.optString(i).trim()
                        if (t.isNotEmpty()) add(t)
                    }
                }
            }
            return Track(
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
                channelHandle = o.optString("channelHandle"),
                folderPath = o.optString("folderPath"),
                genre = o.optString("genre"),
                tags = tagsList,
                mood = o.optString("mood"),
                dateAddedSec = o.optLong("dateAddedSec", 0L),
                dateModifiedSec = o.optLong("dateModifiedSec", 0L)
            )
        }
    }
}

data class AudioRepositoryConfig(
    val id: String,
    val name: String,
    val type: String, // "archiveorg", "mp3quran", "quranicaudio", "islamway", "youtube", "youtubemusic", "soundcloud", "spotify", "custom_rss", "custom_json"
    val endpoint: String = "",
    val collectionId: String = "",
    val enabled: Boolean = true,
    val priority: Int = 0,
    val preferredFormats: List<String> = listOf("FLAC", "OPUS", "M4A", "MP3"),
    val isBuiltIn: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("type", type)
        put("endpoint", endpoint)
        put("collectionId", collectionId)
        put("enabled", enabled)
        put("priority", priority)
        put("preferredFormats", JSONArray(preferredFormats))
        put("isBuiltIn", isBuiltIn)
    }

    companion object {
        fun fromJson(o: JSONObject): AudioRepositoryConfig {
            val fmtArr = o.optJSONArray("preferredFormats")
            val fmts = buildList {
                if (fmtArr != null) {
                    for (i in 0 until fmtArr.length()) {
                        val s = fmtArr.optString(i).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }.ifEmpty { listOf("FLAC", "OPUS", "M4A", "MP3") }
            return AudioRepositoryConfig(
                id = o.optString("id"),
                name = o.optString("name"),
                type = o.optString("type"),
                endpoint = o.optString("endpoint"),
                collectionId = o.optString("collectionId"),
                enabled = o.optBoolean("enabled", true),
                priority = o.optInt("priority", 0),
                preferredFormats = fmts,
                isBuiltIn = o.optBoolean("isBuiltIn", false)
            )
        }

        fun defaults(): List<AudioRepositoryConfig> = listOf(
            AudioRepositoryConfig("archiveorg", "Archive.org Audio", "archiveorg", "https://archive.org", "", true, 0, listOf("FLAC", "OPUS", "M4A", "MP3"), true),
            AudioRepositoryConfig("mp3quran", "MP3Quran API v3", "mp3quran", "https://www.mp3quran.net/api/v3", "", true, 1, listOf("MP3"), true),
            AudioRepositoryConfig("quranicaudio", "Quranicaudio.com", "quranicaudio", "https://quranicaudio.com/api", "", true, 2, listOf("MP3"), true),
            AudioRepositoryConfig("islamway", "Islamway Audio", "islamway", "https://ar.islamway.net", "", true, 3, listOf("MP3", "M4A"), true),
            AudioRepositoryConfig("youtube", "YouTube (Original Audio)", "youtube", "https://www.youtube.com", "", true, 4, listOf("OPUS", "M4A", "MP3"), true),
            AudioRepositoryConfig("youtubemusic", "YouTube Music", "youtubemusic", "https://music.youtube.com", "", true, 5, listOf("OPUS", "M4A"), true),
            AudioRepositoryConfig("soundcloud", "SoundCloud", "soundcloud", "https://soundcloud.com", "", true, 6, listOf("OPUS", "MP3"), true),
            AudioRepositoryConfig("spotify", "Spotify Metadata", "spotify", "https://api.spotify.com", "", true, 7, listOf("OPUS", "M4A"), true)
        )
    }
}

data class SuggestionPlaylistRef(
    val id: String,
    val title: String,
    val titleEn: String,
    val url: String,
    val source: Source
)

data class SuggestionBundle(
    val type: String,
    val playlists: List<SuggestionPlaylistRef>,
    val items: List<Track>
)

data class AbLoopRange(
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val enabled: Boolean = false
) {
    val isValid: Boolean get() = endMs > startMs && startMs >= 0L
}

data class QueueSession(
    val id: String,
    val name: String,
    val tracks: List<Track> = emptyList(),
    val currentIndex: Int = -1
)

data class MostPlayedEntry(
    val track: Track,
    val playCount: Int,
    val lastPlayedAt: Long
)

data class FolderInfo(
    val path: String,
    val name: String,
    val trackCount: Int,
    val totalDurationMs: Long,
    val isIncluded: Boolean = true,
    val isExcluded: Boolean = false
)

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
