package com.arcalc.audcalc.providers

import android.content.ContentUris
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.util.Locale
import android.provider.MediaStore
import android.util.Base64
import com.arcalc.audcalc.AudcalcApp
import com.arcalc.audcalc.data.SettingsStore
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamExtractor
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.StreamInfo
import com.arcalc.audcalc.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs


data class PlaylistExtractionResult(
    val title: String,
    val coverUrl: String,
    val cleanTracks: List<Track>,
    val blockedCount: Int,
    val sourceUrl: String
)

class StreamProviders(
    private val context: Context,
    private val settings: SettingsStore
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val fastHttp = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    @Volatile private var scClientId: String = ""
    @Volatile private var spToken: String = ""
    @Volatile private var spTokenExpiry: Long = 0L

    private val ua = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

    suspend fun search(query: String, sources: List<Source>, limitPerSource: Int = 12): List<Track> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            val lists = coroutineScope {
                sources.distinct().map { src ->
                    async {
                        runCatching {
                            when (src) {
                                Source.YouTube -> searchInnertube(trimmed, isMusic = false, limitPerSource)
                                Source.YouTubeMusic -> searchInnertube(trimmed, isMusic = true, limitPerSource)
                                Source.SoundCloud -> searchSoundCloud(trimmed, limitPerSource)
                                Source.Spotify -> searchSpotify(trimmed, limitPerSource)
                                Source.ArchiveOrg -> {
                                    val col = settings.repositories.value.firstOrNull { it.type == "archiveorg" && it.enabled }?.collectionId.orEmpty()
                                    ArchiveOrgProvider.search(trimmed, col, limitPerSource)
                                }
                                Source.MP3Quran, Source.QuranicAudio -> {
                                    val reciters = QuranApiProvider.searchReciters(QuranApiProvider.featuredReciters, trimmed)
                                    reciters.take(4).map { QuranApiProvider.surahTrack(it, QuranApiProvider.all114Surahs.first()) }
                                }
                                Source.Islamway, Source.CustomRepo -> emptyList()
                                Source.Local -> emptyList()
                            }
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll()
            }
            // Interleave rank-by-rank & apply mandatory ContentFilter
            val merged = mutableListOf<Track>()
            val seen = HashSet<String>()
            val maxLen = lists.maxOfOrNull { it.size } ?: 0
            for (rank in 0 until maxLen) {
                for (list in lists) {
                    if (rank < list.size) {
                        val t = list[rank]
                        if (seen.add(t.uid)) merged.add(t)
                    }
                }
            }
            ContentFilter.filterTracks(merged)
        }

    suspend fun resolveStream(track: Track, wantVideo: Boolean): StreamInfo? = withContext(Dispatchers.IO) {
        val rawUrl = track.webUrl.ifBlank { track.id }
        if (track.source == Source.Local ||
            rawUrl.startsWith("content://") ||
            rawUrl.startsWith("file://") ||
            rawUrl.startsWith("/")
        ) {
            return@withContext StreamInfo(
                videoUrl = if (track.hasVideo) rawUrl else "",
                audioUrl = rawUrl,
                durationMs = track.durationMs,
                isLive = track.isLive
            )
        }
        if (rawUrl.endsWith(".mp3", true) || rawUrl.endsWith(".m4a", true) || rawUrl.endsWith(".ogg", true) || rawUrl.endsWith(".flac", true) || rawUrl.endsWith(".opus", true)) {
            return@withContext StreamInfo(
                videoUrl = "",
                audioUrl = rawUrl,
                headers = mapOf("User-Agent" to ua),
                durationMs = track.durationMs,
                isLive = track.isLive
            )
        }
        when (track.source) {
            Source.YouTube, Source.YouTubeMusic -> {
                val ytUrl = track.webUrl.ifBlank { "https://www.youtube.com/watch?v=${track.id}" }
                resolveViaNewPipe(ytUrl, isYouTube = true, wantVideo = wantVideo)
                    ?: resolveInnertubePlayer(track.id, wantVideo)
                    ?: resolveViaYoutubeDl(ytUrl, wantVideo)
            }
            Source.SoundCloud -> {
                val scUrl = track.webUrl.ifBlank { rawUrl }
                resolveViaNewPipe(scUrl, isYouTube = false, wantVideo = false)
                    ?: resolveSoundCloudStream(scUrl)
                    ?: resolveViaYoutubeDl(scUrl, wantVideo = false)
            }
            Source.Spotify -> resolveSpotifyBridge(track, wantVideo)
            Source.ArchiveOrg -> {
                val fmts = settings.repositories.value.firstOrNull { it.type == "archiveorg" }?.preferredFormats
                    ?: listOf("FLAC", "OPUS", "M4A", "MP3")
                ArchiveOrgProvider.resolveStream(track.id, fmts)
            }
            Source.MP3Quran, Source.QuranicAudio, Source.Islamway, Source.CustomRepo -> {
                if (rawUrl.startsWith("http")) StreamInfo(audioUrl = rawUrl, headers = mapOf("User-Agent" to ua), durationMs = track.durationMs)
                else null
            }
            Source.Local -> null
        }
    }

    suspend fun fetchLyricsOrDescription(track: Track): String = withContext(Dispatchers.IO) {
        if (track.source != Source.YouTube && track.source != Source.YouTubeMusic) {
            return@withContext ""
        }
        runCatching {
            val bodyJson = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB")
                        put("clientVersion", "2.20240726.00.00")
                        put("hl", "en")
                    })
                })
                put("videoId", track.id)
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                .header("User-Agent", ua)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val raw = http.newCall(req).execute().use { it.body?.string().orEmpty() }
            val root = JSONObject(raw)
            val desc = root.optJSONObject("videoDetails")?.optString("shortDescription").orEmpty()
            val tracks = root.optJSONObject("captions")
                ?.optJSONObject("playerCaptionsTracklistRenderer")
                ?.optJSONArray("captionTracks")
            if (tracks != null && tracks.length() > 0) {
                var subUrl = ""
                for (i in 0 until tracks.length()) {
                    val obj = tracks.getJSONObject(i)
                    val lang = obj.optString("languageCode")
                    if (lang == "ar" || lang.startsWith("en")) {
                        subUrl = obj.optString("baseUrl") + "&fmt=vtt"
                        break
                    }
                }
                if (subUrl.isBlank()) subUrl = tracks.getJSONObject(0).optString("baseUrl") + "&fmt=vtt"
                val vtt = http.newCall(Request.Builder().url(subUrl).build()).execute().use { it.body?.string().orEmpty() }
                val lrc = vttToLrc(vtt)
                if (lrc.isNotBlank()) return@withContext lrc
            }
            desc
        }.getOrDefault("")
    }

    fun scanLocalMedia(): List<Track> {
        val out = mutableListOf<Track>()
        val audioProj = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION
        )
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            audioProj,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 5000",
            null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString()
                val t = Track(
                    id = "aud_$id",
                    source = Source.Local,
                    title = c.getString(titleCol) ?: "Audio $id",
                    artist = c.getString(artistCol) ?: "",
                    album = c.getString(albumCol) ?: "",
                    durationMs = c.getLong(durCol),
                    webUrl = uri,
                    hasVideo = false
                )
                if (!ContentFilter.isMusicTrack(t, allowLocalBypass = true)) out.add(t)
            }
        }
        val videoProj = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION
        )
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            videoProj,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id).toString()
                val t = Track(
                    id = "vid_$id",
                    source = Source.Local,
                    title = c.getString(titleCol) ?: "Video $id",
                    durationMs = c.getLong(durCol),
                    webUrl = uri,
                    hasVideo = true
                )
                if (!ContentFilter.isMusicTrack(t, allowLocalBypass = true)) out.add(t)
            }
        }
        return out
    }

    private fun searchInnertube(query: String, isMusic: Boolean, limit: Int): List<Track> {
        val url = if (isMusic) "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
        else "https://www.youtube.com/youtubei/v1/search?prettyPrint=false"
        val payload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", if (isMusic) "WEB_REMIX" else "WEB")
                    put("clientVersion", if (isMusic) "1.20240724.01.00" else "2.20240726.00.00")
                    put("hl", "en")
                })
            })
            put("query", query)
        }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val body = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val root = JSONObject(body)
        val out = mutableListOf<Track>()
        collectYtTracks(root.opt("contents"), isMusic, out, limit)
        return out
    }

    private fun collectYtTracks(node: Any?, isMusic: Boolean, out: MutableList<Track>, limit: Int) {
        if (out.size >= limit || node == null) return
        when (node) {
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectYtTracks(node.get(i), isMusic, out, limit)
                    if (out.size >= limit) return
                }
            }
            is JSONObject -> {
                if (!isMusic && node.has("videoRenderer")) {
                    val vr = node.getJSONObject("videoRenderer")
                    val id = vr.optString("videoId")
                    val title = runsText(vr.optJSONObject("title"))
                    if (id.length == 11 && title.isNotBlank()) {
                        var artist = runsText(vr.optJSONObject("ownerText"))
                        var cat = ""
                        if (artist.endsWith(" - Topic")) {
                            cat = "Music"
                            artist = artist.removeSuffix(" - Topic").trim()
                        }
                        out.add(
                            Track(
                                id = id,
                                source = Source.YouTube,
                                title = title,
                                artist = artist,
                                category = cat,
                                durationMs = parseColonDuration(runsText(vr.optJSONObject("lengthText"))),
                                webUrl = "https://www.youtube.com/watch?v=$id",
                                coverUrl = ArtworkResolver.upgradeArtworkUrl("https://i.ytimg.com/vi/$id/maxresdefault.jpg"),
                                hasVideo = true
                            )
                        )
                    }
                    return
                }
                if (isMusic && node.has("musicResponsiveListItemRenderer")) {
                    val mr = node.getJSONObject("musicResponsiveListItemRenderer")
                    val id = mr.optJSONObject("playlistItemData")?.optString("videoId").orEmpty()
                    val cols = mr.optJSONArray("flexColumns")
                    val title = if (cols != null && cols.length() > 0) flexColText(cols.getJSONObject(0)) else ""
                    if (id.length == 11 && title.isNotBlank()) {
                        val meta = if (cols != null && cols.length() > 1) flexColText(cols.getJSONObject(1)) else ""
                        val parts = meta.split(" • ")
                        val artist = parts.firstOrNull()?.trim().orEmpty()
                        val dur = parts.firstNotNullOfOrNull { p -> parseColonDuration(p).takeIf { it > 0 } } ?: 0L
                        out.add(
                            Track(
                                id = id,
                                source = Source.YouTubeMusic,
                                title = title,
                                artist = artist,
                                durationMs = dur,
                                webUrl = "https://music.youtube.com/watch?v=$id",
                                coverUrl = ArtworkResolver.upgradeArtworkUrl("https://i.ytimg.com/vi/$id/maxresdefault.jpg"),
                                hasVideo = true
                            )
                        )
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectYtTracks(node.opt(keys.next()), isMusic, out, limit)
                    if (out.size >= limit) return
                }
            }
        }
    }

    private data class InnertubeClientSpec(
        val clientName: String,
        val clientVersion: String,
        val userAgent: String,
        val extraFields: Map<String, Any> = emptyMap()
    )

    private val innertubeClients = listOf(
        InnertubeClientSpec(
            clientName = "IOS",
            clientVersion = "19.29.1",
            userAgent = "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X)",
            extraFields = mapOf("deviceMake" to "Apple", "deviceModel" to "iPhone16,2", "osName" to "iOS", "osVersion" to "17.5.1")
        ),
        InnertubeClientSpec(
            clientName = "ANDROID_VR",
            clientVersion = "1.56.21",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.56.21 (Linux; U; Android 12L; Quest 3 Build/SQ3A.220605.009.A1) gzip",
            extraFields = mapOf("androidSdkVersion" to 32, "deviceMake" to "Oculus", "deviceModel" to "Quest 3")
        ),
        InnertubeClientSpec(
            clientName = "TVHTML5",
            clientVersion = "7.20240724.13.00",
            userAgent = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"
        ),
        InnertubeClientSpec(
            clientName = "ANDROID",
            clientVersion = "19.29.37",
            userAgent = "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip",
            extraFields = mapOf("androidSdkVersion" to 34)
        )
    )

    private val unhealthyHosts = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val pipedInstances = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://pipedapi.tokhmi.xyz"
    )
    private val invidiousInstances = listOf(
        "https://inv.nadeko.net",
        "https://yewtu.be",
        "https://invidious.fdn.fr"
    )

    private fun pipedPoolOrder(): List<String> {
        val now = System.currentTimeMillis()
        return pipedInstances.sortedBy { unhealthyHosts[it]?.takeIf { ts -> now - ts < 180_000L } ?: 0L }
    }

    private fun invidiousPoolOrder(): List<String> {
        val now = System.currentTimeMillis()
        return invidiousInstances.sortedBy { unhealthyHosts[it]?.takeIf { ts -> now - ts < 180_000L } ?: 0L }
    }

    private fun searchViaNewPipe(query: String, isYouTube: Boolean, limit: Int): List<Track> {
        return runCatching {
            val service = if (isYouTube) ServiceList.YouTube else ServiceList.SoundCloud
            val extractor = service.getSearchExtractor(query)
            extractor.fetchPage()
            val out = mutableListOf<Track>()
            for (item in extractor.initialPage.items) {
                if (item is StreamInfoItem) {
                    val url = item.url.orEmpty()
                    val title = item.name.orEmpty().trim()
                    if (url.isBlank() || title.isBlank()) continue
                    val id = if (isYouTube) {
                        Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.getOrNull(1)
                            ?: url.substringAfterLast('/').take(24)
                    } else {
                        "sc_${abs(url.hashCode())}"
                    }
                    out.add(
                        Track(
                            id = id,
                            source = if (isYouTube) Source.YouTube else Source.SoundCloud,
                            title = title,
                            artist = item.uploaderName.orEmpty().trim(),
                            durationMs = if (item.duration > 0L) item.duration * 1000L else 0L,
                            webUrl = url,
                            coverUrl = ArtworkResolver.upgradeArtworkUrl(item.thumbnails.maxByOrNull { it.width * it.height }?.url ?: item.thumbnails.firstOrNull()?.url),
                            hasVideo = isYouTube
                        )
                    )
                    if (out.size >= limit) break
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun searchViaYoutubeDl(searchSpec: String, source: Source, limit: Int): List<Track> {
        if (!AudcalcApp.isYoutubeDlReady) return emptyList()
        return runCatching {
            val req = YoutubeDLRequest(searchSpec).apply {
                addOption("--dump-json")
                addOption("--flat-playlist")
                addOption("--no-warnings")
                addOption("--ignore-errors")
            }
            val resp = YoutubeDL.getInstance().execute(req)
            val lines = resp.out.orEmpty().lines()
            val out = mutableListOf<Track>()
            for (line in lines) {
                val trimmed = line.trim()
                if (!trimmed.startsWith("{")) continue
                val o = runCatching { JSONObject(trimmed) }.getOrNull() ?: continue
                val id = o.optString("id").trim()
                val title = o.optString("title").trim()
                val webUrl = o.optString("webpage_url").ifBlank { o.optString("url") }.trim()
                if (title.isBlank() || webUrl.isBlank()) continue
                val artist = o.optString("uploader").ifBlank { o.optString("channel") }.trim()
                val durMs = (o.optDouble("duration", 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                val cover = ArtworkResolver.upgradeArtworkUrl(o.optString("thumbnail").trim())
                out.add(
                    Track(
                        id = id.ifBlank { "${source.key}_${abs(webUrl.hashCode())}" },
                        source = source,
                        title = title,
                        artist = artist,
                        durationMs = durMs,
                        webUrl = webUrl,
                        coverUrl = cover,
                        hasVideo = (source == Source.YouTube || source == Source.YouTubeMusic)
                    )
                )
                if (out.size >= limit) break
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun isDubbedNewPipeAudio(stream: AudioStream): Boolean {
        val type = runCatching { stream.audioTrackType }.getOrNull()
        if (type == AudioTrackType.DUBBED || type == AudioTrackType.DESCRIPTIVE) return true
        val id = runCatching { stream.audioTrackId }.getOrNull().orEmpty().lowercase()
        val name = runCatching { stream.audioTrackName }.getOrNull().orEmpty().lowercase()
        return id.contains("dubbed") ||
            name.contains("dubbed") ||
            name.contains("auto-dubbed") ||
            name.contains("translated") ||
            name.contains("مدبلج")
    }

    private fun isDubbedText(text: String): Boolean {
        val low = text.lowercase()
        return low.contains("dubbed") ||
            low.contains("auto-dubbed") ||
            low.contains("translated") ||
            low.contains("مدبلج") ||
            low.contains("descriptive")
    }

    private fun resolveViaNewPipe(url: String, isYouTube: Boolean, wantVideo: Boolean): StreamInfo? {
        if (url.isBlank()) return null
        val hdrs = if (isYouTube) {
            mapOf("User-Agent" to ua)
        } else {
            mapOf(
                "User-Agent" to ua,
                "Referer" to "https://soundcloud.com/",
                "Origin" to "https://soundcloud.com"
            )
        }
        return runCatching {
            val service = if (isYouTube) ServiceList.YouTube else ServiceList.SoundCloud
            val extractor: StreamExtractor = service.getStreamExtractor(url)
            extractor.fetchPage()

            val isLive = extractor.streamType == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM ||
                extractor.streamType == org.schabi.newpipe.extractor.stream.StreamType.AUDIO_LIVE_STREAM
            val hls = runCatching { extractor.hlsUrl }.getOrDefault("")
            if (isLive && hls.isNotBlank()) {
                return@runCatching StreamInfo(
                    videoUrl = hls,
                    audioUrl = hls,
                    headers = hdrs,
                    durationMs = 0L,
                    isLive = true
                )
            }

            val validAudio = extractor.audioStreams
                .filter { it.isUrl && it.content.isNotBlank() }
            val nonDubbedAudio = validAudio.filterNot { isDubbedNewPipeAudio(it) }
            val originalAudio = nonDubbedAudio.filter { stream ->
                val t = runCatching { stream.audioTrackType }.getOrNull()
                val tid = runCatching { stream.audioTrackId }.getOrNull()
                t == AudioTrackType.ORIGINAL || tid.isNullOrBlank()
            }
            val bestAudio = (originalAudio.ifEmpty { nonDubbedAudio }.ifEmpty { validAudio })
                .maxByOrNull { it.averageBitrate }
                ?.content
                .orEmpty()

            var bestVideo = ""
            if (wantVideo) {
                bestVideo = extractor.videoStreams
                    .filter { it.isUrl && it.content.isNotBlank() && it.height in 1..1080 }
                    .maxByOrNull { it.height }
                    ?.content
                    .orEmpty()
            }

            val finalAudio = bestAudio.ifBlank { bestVideo }.ifBlank { hls }
            if (finalAudio.isBlank() && bestVideo.isBlank()) return@runCatching null
            val durMs = (extractor.length.coerceAtLeast(0L)) * 1000L
            StreamInfo(
                videoUrl = bestVideo,
                audioUrl = finalAudio,
                headers = hdrs,
                durationMs = durMs,
                isLive = isLive
            )
        }.getOrNull()?.takeIf { it.isValid }
    }

    private fun resolveViaYoutubeDl(url: String, wantVideo: Boolean): StreamInfo? {
        if (url.isBlank() || !AudcalcApp.isYoutubeDlReady) return null
        return runCatching {
            val req = YoutubeDLRequest(url).apply {
                addOption("--extractor-args", "youtube:player_client=ios,android_vr,web")
                addOption(
                    "-f",
                    if (wantVideo) {
                        "best[height<=1080][format_note!*=dubbed][format_note!*=Dubbed]/best[height<=1080]/bestaudio[format_note!*=dubbed][format_note!*=Dubbed]/bestaudio/best"
                    } else {
                        "bestaudio[format_note!*=dubbed][format_note!*=Dubbed]/bestaudio/best"
                    }
                )
                addOption("--no-playlist")
                addOption("--no-warnings")
            }
            val info = YoutubeDL.getInstance().getInfo(req)
            val streamUrl = info.url.orEmpty()
            if (streamUrl.isBlank()) return@runCatching null
            val hdrs = HashMap<String, String>()
            info.httpHeaders?.forEach { (k, v) ->
                if (!k.isNullOrBlank() && !v.isNullOrBlank()) hdrs[k] = v
            }
            if (!hdrs.containsKey("User-Agent")) hdrs["User-Agent"] = ua
            if (url.contains("soundcloud.com", ignoreCase = true)) {
                hdrs.putIfAbsent("Referer", "https://soundcloud.com/")
                hdrs.putIfAbsent("Origin", "https://soundcloud.com")
            }
            StreamInfo(
                videoUrl = if (wantVideo) streamUrl else "",
                audioUrl = streamUrl,
                headers = hdrs,
                durationMs = (info.duration.coerceAtLeast(0)) * 1000L,
                isLive = false
            )
        }.getOrNull()?.takeIf { it.isValid }
    }

    private fun resolveInnertubePlayer(videoId: String, wantVideo: Boolean): StreamInfo? {
        for (spec in innertubeClients) {
            val info = runCatching { tryInnertubeClient(videoId, wantVideo, spec) }.getOrNull()
            if (info != null && info.isValid) return info
        }
        // Fallback to healthy Piped / Invidious instances
        resolveViaPiped(videoId, wantVideo)?.let { return it }
        resolveViaInvidious(videoId, wantVideo)?.let { return it }
        return null
    }

    private fun tryInnertubeClient(videoId: String, wantVideo: Boolean, spec: InnertubeClientSpec): StreamInfo? {
        val clientObj = JSONObject().apply {
            put("clientName", spec.clientName)
            put("clientVersion", spec.clientVersion)
            put("hl", "en")
            put("gl", "US")
            spec.extraFields.forEach { (k, v) -> put(k, v) }
        }
        val payload = JSONObject().apply {
            put("context", JSONObject().apply { put("client", clientObj) })
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", spec.userAgent)
            .header("Origin", "https://www.youtube.com")
            .header("Referer", "https://www.youtube.com/watch?v=$videoId")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val raw = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        val root = JSONObject(raw)
        val status = root.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
        if (status == "LOGIN_REQUIRED" || status == "UNPLAYABLE" || status == "ERROR") {
            return null
        }
        val details = root.optJSONObject("videoDetails")
        val isLive = details?.optBoolean("isLiveContent", false) == true
        val durMs = (details?.optLong("lengthSeconds", 0L) ?: 0L) * 1000L
        val streaming = root.optJSONObject("streamingData") ?: return null
        val hdrs = mapOf(
            "User-Agent" to spec.userAgent,
            "Origin" to "https://www.youtube.com",
            "Referer" to "https://www.youtube.com/watch?v=$videoId"
        )
        val hlsUrl = streaming.optString("hlsManifestUrl")
        if (isLive && hlsUrl.isNotBlank()) {
            return StreamInfo(videoUrl = hlsUrl, audioUrl = hlsUrl, headers = hdrs, durationMs = 0L, isLive = true)
        }

        val adaptive = streaming.optJSONArray("adaptiveFormats")
        val muxed = streaming.optJSONArray("formats")
        var bestAudio = ""
        var bestAudioBr = -1
        var bestVideo = ""
        var bestVideoH = -1

        var fallbackAudio = ""
        var fallbackAudioBr = -1
        if (adaptive != null) {
            for (i in 0 until adaptive.length()) {
                val f = adaptive.getJSONObject(i)
                val u = f.optString("url")
                if (u.isBlank()) continue
                val mime = f.optString("mimeType")
                val br = f.optInt("bitrate", 0)
                if (mime.startsWith("audio/")) {
                    val audioTrack = f.optJSONObject("audioTrack")
                    val trackName = audioTrack?.optString("displayName").orEmpty()
                    val trackId = audioTrack?.optString("id").orEmpty()
                    val isDefault = audioTrack?.optBoolean("audioIsDefault", true) ?: true
                    if (isDubbedText(trackName) || isDubbedText(trackId)) continue
                    if (!isDefault) {
                        if (br > fallbackAudioBr) {
                            fallbackAudioBr = br
                            fallbackAudio = u
                        }
                        continue
                    }
                    if (br > bestAudioBr) {
                        bestAudioBr = br
                        bestAudio = u
                    }
                } else if (wantVideo && mime.startsWith("video/")) {
                    val h = f.optInt("height", 0)
                    if (h in 1..1080 && h > bestVideoH) {
                        bestVideoH = h
                        bestVideo = u
                    }
                }
            }
        }
        if (muxed != null) {
            for (i in 0 until muxed.length()) {
                val f = muxed.getJSONObject(i)
                val u = f.optString("url")
                if (u.isBlank()) continue
                if (bestAudio.isBlank()) bestAudio = u
                if (wantVideo && bestVideo.isBlank()) bestVideo = u
            }
        }
        if (bestAudio.isBlank()) bestAudio = fallbackAudio
        if (bestAudio.isBlank() && bestVideo.isBlank()) return null
        return StreamInfo(
            videoUrl = bestVideo,
            audioUrl = bestAudio.ifBlank { bestVideo },
            headers = hdrs,
            durationMs = durMs,
            isLive = isLive
        )
    }

    private fun resolveViaPiped(videoId: String, wantVideo: Boolean): StreamInfo? {
        val hosts = pipedPoolOrder()
        for (host in hosts) {
            val info = runCatching {
                val req = Request.Builder()
                    .url("$host/streams/$videoId")
                    .header("User-Agent", ua)
                    .build()
                val raw = fastHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    resp.body?.string().orEmpty()
                }
                val root = JSONObject(raw)
                val durMs = root.optLong("duration", 0L) * 1000L
                val isLive = root.optBoolean("livestream", false)
                val hls = root.optString("hls")
                if (isLive && hls.isNotBlank()) {
                    return@runCatching StreamInfo(videoUrl = hls, audioUrl = hls, headers = mapOf("User-Agent" to ua), durationMs = 0L, isLive = true)
                }
                var bestAudio = ""
                var bestBr = -1
                val audioStreams = root.optJSONArray("audioStreams")
                var fallbackPipedAudio = ""
                var fallbackPipedBr = -1
                if (audioStreams != null) {
                    for (i in 0 until audioStreams.length()) {
                        val s = audioStreams.getJSONObject(i)
                        val u = s.optString("url")
                        val br = s.optInt("bitrate", 0)
                        if (u.isBlank()) continue
                        val tType = s.optString("audioTrackType")
                        val tName = s.optString("audioTrackName")
                        val tId = s.optString("audioTrackId")
                        if (tType.equals("DUBBED", true) || tType.equals("DESCRIPTIVE", true) ||
                            isDubbedText(tName) || isDubbedText(tId)
                        ) {
                            continue
                        }
                        val isOrig = tType.equals("ORIGINAL", true) || (tType.isBlank() && tId.isBlank())
                        if (isOrig) {
                            if (br > bestBr) {
                                bestBr = br
                                bestAudio = u
                            }
                        } else if (br > fallbackPipedBr) {
                            fallbackPipedBr = br
                            fallbackPipedAudio = u
                        }
                    }
                }
                if (bestAudio.isBlank()) bestAudio = fallbackPipedAudio
                var bestVideo = ""
                if (wantVideo) {
                    val videoStreams = root.optJSONArray("videoStreams")
                    if (videoStreams != null) {
                        for (i in 0 until videoStreams.length()) {
                            val s = videoStreams.getJSONObject(i)
                            if (s.optBoolean("videoOnly", false)) continue
                            val u = s.optString("url")
                            if (u.isNotBlank()) {
                                bestVideo = u
                                break
                            }
                        }
                    }
                }
                if (bestAudio.isBlank() && bestVideo.isBlank()) null
                else StreamInfo(
                    videoUrl = bestVideo,
                    audioUrl = bestAudio.ifBlank { bestVideo },
                    headers = mapOf("User-Agent" to ua),
                    durationMs = durMs,
                    isLive = isLive
                )
            }.getOrNull()
            if (info != null && info.isValid) return info
        }
        return null
    }

    private fun resolveViaInvidious(videoId: String, wantVideo: Boolean): StreamInfo? {
        val hosts = invidiousPoolOrder()
        for (host in hosts) {
            val info = runCatching {
                val req = Request.Builder()
                    .url("$host/api/v1/videos/$videoId")
                    .header("User-Agent", ua)
                    .build()
                val raw = fastHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    resp.body?.string().orEmpty()
                }
                val root = JSONObject(raw)
                val durMs = root.optLong("lengthSeconds", 0L) * 1000L
                val isLive = root.optBoolean("liveNow", false)
                val adaptive = root.optJSONArray("adaptiveFormats")
                var bestAudio = ""
                var bestBr = -1
                var fallbackInvAudio = ""
                var fallbackInvBr = -1
                if (adaptive != null) {
                    for (i in 0 until adaptive.length()) {
                        val f = adaptive.getJSONObject(i)
                        val type = f.optString("type")
                        val u = f.optString("url")
                        val br = f.optInt("bitrate", 0)
                        if (u.isBlank() || !type.startsWith("audio/")) continue
                        val atObj = f.optJSONObject("audioTrack")
                        val tName = atObj?.optString("displayName") ?: f.optString("audioTrackName")
                        val tId = atObj?.optString("id") ?: f.optString("audioTrackId")
                        val tType = f.optString("audioTrackType")
                        val isDef = atObj?.optBoolean("audioIsDefault", true) ?: true
                        if (tType.equals("DUBBED", true) || tType.equals("DESCRIPTIVE", true) ||
                            isDubbedText(tName) || isDubbedText(tId)
                        ) {
                            continue
                        }
                        if (isDef) {
                            if (br > bestBr) {
                                bestBr = br
                                bestAudio = u
                            }
                        } else if (br > fallbackInvBr) {
                            fallbackInvBr = br
                            fallbackInvAudio = u
                        }
                    }
                }
                if (bestAudio.isBlank()) bestAudio = fallbackInvAudio
                var bestVideo = ""
                if (wantVideo) {
                    val fmts = root.optJSONArray("formatStreams")
                    if (fmts != null && fmts.length() > 0) {
                        bestVideo = fmts.getJSONObject(0).optString("url")
                    }
                }
                if (bestAudio.isBlank() && bestVideo.isBlank()) null
                else StreamInfo(
                    videoUrl = bestVideo,
                    audioUrl = bestAudio.ifBlank { bestVideo },
                    headers = mapOf("User-Agent" to ua),
                    durationMs = durMs,
                    isLive = isLive
                )
            }.getOrNull()
            if (info != null && info.isValid) return info
        }
        return null
    }

    private fun ensureSoundCloudClientId(): String {
        if (scClientId.isNotBlank()) return scClientId
        val html = runCatching {
            http.newCall(
                Request.Builder().url("https://soundcloud.com/").header("User-Agent", ua).build()
            ).execute().use { it.body?.string().orEmpty() }
        }.getOrDefault("")
        if (html.isBlank()) return ""
        val scriptUrls = Regex("""https://a-v2\.sndcdn\.com/assets/[A-Za-z0-9\-_]+\.js""")
            .findAll(html)
            .map { it.value }
            .toList()
            .takeLast(6)
            .reversed()
        val cidRegex = Regex("""client_id\s*[:=]\s*["']([A-Za-z0-9]{24,40})["']""")
        for (scriptUrl in scriptUrls) {
            val js = runCatching {
                http.newCall(Request.Builder().url(scriptUrl).header("User-Agent", ua).build())
                    .execute().use { it.body?.string().orEmpty() }
            }.getOrDefault("")
            val cid = cidRegex.find(js)?.groupValues?.getOrNull(1).orEmpty()
            if (cid.isNotBlank()) {
                scClientId = cid
                return cid
            }
        }
        return ""
    }

    private fun searchSoundCloud(query: String, limit: Int): List<Track> {
        // Tier 1: NewPipeExtractor SoundCloud
        val npResults = searchViaNewPipe(query, isYouTube = false, limit = limit)
        if (npResults.isNotEmpty()) return npResults

        // Tier 2: SoundCloud API v2 with scraped client_id
        val apiResults = runCatching { searchSoundCloudApiV2(query, limit) }.getOrDefault(emptyList())
        if (apiResults.isNotEmpty()) return apiResults

        // Tier 3: youtubedl-android scsearch
        return searchViaYoutubeDl("scsearch${limit.coerceIn(1, 15)}:$query", Source.SoundCloud, limit)
    }

    private fun searchSoundCloudApiV2(query: String, limit: Int): List<Track> {
        val cid = ensureSoundCloudClientId()
        if (cid.isBlank()) return emptyList()
        val enc = URLEncoder.encode(query, "UTF-8")
        val url = "https://api-v2.soundcloud.com/search/tracks?q=$enc&client_id=$cid&limit=$limit"
        val raw = http.newCall(
            Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .header("Referer", "https://soundcloud.com/")
                .build()
        ).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) scClientId = ""
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val col = JSONObject(raw).optJSONArray("collection") ?: return emptyList()
        val out = mutableListOf<Track>()
        for (i in 0 until col.length()) {
            val o = col.getJSONObject(i)
            val id = o.optLong("id", 0L)
            val title = o.optString("title").trim()
            val perm = o.optString("permalink_url")
            if (id <= 0L || title.isBlank() || perm.isBlank()) continue
            out.add(
                Track(
                    id = id.toString(),
                    source = Source.SoundCloud,
                    title = title,
                    artist = o.optJSONObject("user")?.optString("username").orEmpty(),
                    category = o.optString("genre"),
                    durationMs = o.optLong("duration", 0L),
                    webUrl = perm,
                    coverUrl = ArtworkResolver.upgradeArtworkUrl(o.optString("artwork_url")),
                    hasVideo = false
                )
            )
        }
        return out
    }

    private fun resolveSoundCloudStream(permalink: String): StreamInfo? {
        val cid = ensureSoundCloudClientId()
        if (cid.isBlank() || permalink.isBlank()) return null
        val enc = URLEncoder.encode(permalink, "UTF-8")
        val resolveUrl = "https://api-v2.soundcloud.com/resolve?url=$enc&client_id=$cid"
        val raw = http.newCall(
            Request.Builder()
                .url(resolveUrl)
                .header("User-Agent", ua)
                .header("Referer", "https://soundcloud.com/")
                .build()
        ).execute().use {
            if (it.code == 401 || it.code == 403) scClientId = ""
            if (!it.isSuccessful) return null
            it.body?.string().orEmpty()
        }
        val root = JSONObject(raw)
        val transcodings = root.optJSONObject("media")?.optJSONArray("transcodings") ?: return null
        var progressiveUrl = ""
        var hlsUrl = ""
        for (i in 0 until transcodings.length()) {
            val tr = transcodings.getJSONObject(i)
            val proto = tr.optJSONObject("format")?.optString("protocol").orEmpty()
            val tUrl = tr.optString("url")
            if (tUrl.isBlank()) continue
            if (proto == "progressive" && progressiveUrl.isBlank()) {
                progressiveUrl = tUrl
            } else if (proto == "hls" && hlsUrl.isBlank()) {
                hlsUrl = tUrl
            }
        }
        val chosenUrl = progressiveUrl.ifBlank { hlsUrl }
        if (chosenUrl.isBlank()) return null
        val sep = if (chosenUrl.contains("?")) "&" else "?"
        val streamJson = http.newCall(
            Request.Builder()
                .url("$chosenUrl${sep}client_id=$cid")
                .header("User-Agent", ua)
                .header("Referer", "https://soundcloud.com/")
                .build()
        ).execute().use {
            if (!it.isSuccessful) return null
            it.body?.string().orEmpty()
        }
        val finalUrl = JSONObject(streamJson).optString("url")
        if (finalUrl.isBlank()) return null
        return StreamInfo(
            audioUrl = finalUrl,
            headers = mapOf(
                "User-Agent" to ua,
                "Referer" to "https://soundcloud.com/",
                "Origin" to "https://soundcloud.com"
            ),
            durationMs = root.optLong("duration", 0L)
        )
    }

    private fun searchSpotify(query: String, limit: Int): List<Track> {
        val out = mutableListOf<Track>()

        // Tier 1: Official Spotify Web API (when optional keys are configured)
        val id = settings.spotifyClientId.value
        val secret = settings.spotifyClientSecret.value
        if (id.isNotBlank() && secret.isNotBlank()) {
            val now = System.currentTimeMillis() / 1000L
            if (spToken.isBlank() || now >= spTokenExpiry - 60) {
                val creds = Base64.encodeToString("$id:$secret".toByteArray(), Base64.NO_WRAP)
                val req = Request.Builder()
                    .url("https://accounts.spotify.com/api/token")
                    .header("Authorization", "Basic $creds")
                    .post("grant_type=client_credentials".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                    .build()
                runCatching {
                    http.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val o = JSONObject(resp.body?.string().orEmpty())
                            spToken = o.optString("access_token")
                            spTokenExpiry = now + o.optLong("expires_in", 3600L)
                        }
                    }
                }
            }
            if (spToken.isNotBlank()) {
                val enc = URLEncoder.encode(query, "UTF-8")
                val req = Request.Builder()
                    .url("https://api.spotify.com/v1/search?q=$enc&type=track,episode&limit=$limit")
                    .header("Authorization", "Bearer $spToken")
                    .build()
                val raw = runCatching {
                    http.newCall(req).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
                }.getOrDefault("")
                if (raw.isNotBlank()) {
                    val items = JSONObject(raw).optJSONObject("tracks")?.optJSONArray("items")
                    if (items != null) {
                        for (i in 0 until items.length()) {
                            val it = items.getJSONObject(i)
                            val alb = it.optJSONObject("album")
                            val imgs = alb?.optJSONArray("images")
                            val cover = ArtworkResolver.upgradeArtworkUrl(if (imgs != null && imgs.length() > 0) imgs.getJSONObject(0).optString("url") else "")
                            val arts = it.optJSONArray("artists")
                            val artist = if (arts != null && arts.length() > 0) arts.getJSONObject(0).optString("name") else ""
                            out.add(
                                Track(
                                    id = it.optString("id"),
                                    source = Source.Spotify,
                                    title = it.optString("name"),
                                    artist = artist,
                                    album = alb?.optString("name").orEmpty(),
                                    durationMs = it.optLong("duration_ms", 0L),
                                    webUrl = "https://open.spotify.com/track/${it.optString("id")}",
                                    coverUrl = cover,
                                    hasVideo = false
                                )
                            )
                        }
                        if (out.isNotEmpty()) return out
                    }
                }
            }
        }

        // Tier 2: Spotify public oEmbed endpoint when a Spotify URL is pasted
        if (query.contains("open.spotify.com", ignoreCase = true)) {
            runCatching {
                val enc = URLEncoder.encode(query.trim(), "UTF-8")
                val raw = fastHttp.newCall(
                    Request.Builder().url("https://open.spotify.com/oembed?url=$enc").header("User-Agent", ua).build()
                ).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
                if (raw.isNotBlank()) {
                    val o = JSONObject(raw)
                    val title = o.optString("title").trim()
                    if (title.isNotBlank()) {
                        out.add(
                            Track(
                                id = "sp_${abs(query.hashCode())}",
                                source = Source.Spotify,
                                title = title,
                                artist = o.optString("author_name").ifBlank { "Spotify" },
                                webUrl = query.trim(),
                                coverUrl = ArtworkResolver.upgradeArtworkUrl(o.optString("thumbnail_url")),
                                hasVideo = false
                            )
                        )
                        return out
                    }
                }
            }
        }

        // Tier 3: QuranApiProvider matching for Quran reciters / Surahs
        val quranMatches = matchQuranForSpotify(query, limit)
        out.addAll(quranMatches)

        // Tier 4: Public catalog metadata fallbacks (iTunes all-media + Deezer)
        if (out.size < limit) {
            val enc = URLEncoder.encode(query, "UTF-8")
            runCatching {
                val raw = fastHttp.newCall(
                    Request.Builder()
                        .url("https://itunes.apple.com/search?term=$enc&media=all&limit=$limit")
                        .header("User-Agent", ua)
                        .build()
                ).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
                if (raw.isNotBlank()) {
                    val res = JSONObject(raw).optJSONArray("results")
                    if (res != null) {
                        for (i in 0 until res.length()) {
                            val o = res.getJSONObject(i)
                            val tid = o.optLong("trackId", o.optLong("collectionId", 0L))
                            val title = o.optString("trackName").ifBlank { o.optString("collectionName") }.trim()
                            if (tid <= 0L || title.isBlank()) continue
                            out.add(
                                Track(
                                    id = "sp_$tid",
                                    source = Source.Spotify,
                                    title = title,
                                    artist = o.optString("artistName").trim(),
                                    album = o.optString("collectionName").trim(),
                                    category = o.optString("primaryGenreName").trim(),
                                    durationMs = o.optLong("trackTimeMillis", 0L),
                                    coverUrl = ArtworkResolver.upgradeArtworkUrl(o.optString("artworkUrl100")),
                                    webUrl = "https://open.spotify.com/search/${URLEncoder.encode(title, "UTF-8")}",
                                    hasVideo = false
                                )
                            )
                            if (out.size >= limit) break
                        }
                    }
                }
            }
        }

        if (out.size < limit) {
            val enc = URLEncoder.encode(query, "UTF-8")
            runCatching {
                val raw = fastHttp.newCall(
                    Request.Builder()
                        .url("https://api.deezer.com/search?q=$enc&limit=$limit")
                        .header("User-Agent", ua)
                        .build()
                ).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
                if (raw.isNotBlank()) {
                    val data = JSONObject(raw).optJSONArray("data")
                    if (data != null) {
                        for (i in 0 until data.length()) {
                            val o = data.getJSONObject(i)
                            val tid = o.optLong("id", 0L)
                            val title = o.optString("title").trim()
                            if (tid <= 0L || title.isBlank()) continue
                            val artist = o.optJSONObject("artist")?.optString("name").orEmpty().trim()
                            val album = o.optJSONObject("album")?.optString("title").orEmpty().trim()
                            val albObj = o.optJSONObject("album")
                            val cover = ArtworkResolver.upgradeArtworkUrl(albObj?.optString("cover_xl").orEmpty().ifBlank { albObj?.optString("cover_big").orEmpty() })
                            out.add(
                                Track(
                                    id = "sp_dz_$tid",
                                    source = Source.Spotify,
                                    title = title,
                                    artist = artist,
                                    album = album,
                                    durationMs = o.optLong("duration", 0L) * 1000L,
                                    coverUrl = cover,
                                    webUrl = "https://open.spotify.com/search/${URLEncoder.encode("$title $artist", "UTF-8")}",
                                    hasVideo = false
                                )
                            )
                            if (out.size >= limit) break
                        }
                    }
                }
            }
        }

        return out.distinctBy { it.uid }.take(limit)
    }

    private fun matchQuranForSpotify(query: String, limit: Int): List<Track> {
        val qNorm = normalizeArabic(query)
        if (qNorm.length < 2) return emptyList()
        val matchedReciter = QuranApiProvider.featuredReciters.firstOrNull { r ->
            normalizeArabic(r.nameAr).contains(qNorm) ||
                qNorm.contains(normalizeArabic(r.nameAr)) ||
                r.nameEn.contains(query, ignoreCase = true)
        }
        val matchedSurahs = QuranApiProvider.all114Surahs.filter { s ->
            normalizeArabic(s.nameAr).contains(qNorm) ||
                qNorm.contains(normalizeArabic(s.nameAr)) ||
                s.nameEn.contains(query, ignoreCase = true)
        }
        val isAr = settings.language.value == "ar"
        val out = mutableListOf<Track>()
        if (matchedReciter != null) {
            val surahs = if (matchedSurahs.isNotEmpty()) matchedSurahs else QuranApiProvider.all114Surahs.take(limit)
            for (s in surahs) {
                val mp3 = QuranApiProvider.surahAudioUrl(matchedReciter.serverUrl, s.number)
                out.add(
                    Track(
                        id = "sp_q_${matchedReciter.id}_${s.number}",
                        source = Source.Spotify,
                        title = if (isAr) "سورة ${s.nameAr}" else "Surah ${s.nameEn} (${s.nameAr})",
                        artist = if (isAr) matchedReciter.nameAr else matchedReciter.nameEn,
                        album = "${matchedReciter.riwayah} • ${matchedReciter.style}",
                        category = "Quran",
                        webUrl = mp3,
                        hasVideo = false
                    )
                )
                if (out.size >= limit) break
            }
        } else if (matchedSurahs.isNotEmpty()) {
            val defaultReciter = QuranApiProvider.featuredReciters.first()
            for (s in matchedSurahs.take(limit)) {
                val mp3 = QuranApiProvider.surahAudioUrl(defaultReciter.serverUrl, s.number)
                out.add(
                    Track(
                        id = "sp_q_${defaultReciter.id}_${s.number}",
                        source = Source.Spotify,
                        title = if (isAr) "سورة ${s.nameAr}" else "Surah ${s.nameEn} (${s.nameAr})",
                        artist = if (isAr) defaultReciter.nameAr else defaultReciter.nameEn,
                        album = "${defaultReciter.riwayah} • ${defaultReciter.style}",
                        category = "Quran",
                        webUrl = mp3,
                        hasVideo = false
                    )
                )
            }
        }
        return out
    }

    private fun normalizeArabic(input: String): String {
        return input
            .replace(Regex("""[\u064B-\u065F\u0670]"""), "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .trim()
            .lowercase()
    }

    private fun resolveSpotifyBridge(track: Track, wantVideo: Boolean): StreamInfo? {
        // 1. Direct Quran MP3 match check
        val titleNorm = normalizeArabic(track.title)
        val artistNorm = normalizeArabic(track.artist)
        val matchedReciter = QuranApiProvider.featuredReciters.firstOrNull { r ->
            val rAr = normalizeArabic(r.nameAr)
            artistNorm.contains(rAr) || rAr.contains(artistNorm.ifBlank { "___" }) ||
                r.nameEn.equals(track.artist, ignoreCase = true)
        }
        val matchedSurah = QuranApiProvider.all114Surahs.firstOrNull { s ->
            val sAr = normalizeArabic(s.nameAr)
            titleNorm.contains(sAr) || titleNorm.contains(s.nameEn.lowercase())
        }
        if (matchedReciter != null && matchedSurah != null) {
            return StreamInfo(
                audioUrl = QuranApiProvider.surahAudioUrl(matchedReciter.serverUrl, matchedSurah.number),
                headers = mapOf("User-Agent" to ua),
                durationMs = track.durationMs
            )
        }

        // 2. Build bridge search query (using oEmbed if title is missing)
        var q = "${track.title} ${track.artist}".trim()
        if (q.isBlank() && track.webUrl.contains("open.spotify.com", ignoreCase = true)) {
            runCatching {
                val enc = URLEncoder.encode(track.webUrl, "UTF-8")
                val raw = fastHttp.newCall(
                    Request.Builder().url("https://open.spotify.com/oembed?url=$enc").header("User-Agent", ua).build()
                ).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
                if (raw.isNotBlank()) q = JSONObject(raw).optString("title").trim()
            }
        }
        if (q.isBlank()) return null

        // 3. Search via NewPipeExtractor (YouTube + SoundCloud) and Innertube
        val ytNewPipe = searchViaNewPipe(q, isYouTube = true, limit = 5)
        val ytInnertube = runCatching { searchInnertube(q, isMusic = false, limit = 6) }.getOrDefault(emptyList())
        val scNewPipe = searchViaNewPipe(q, isYouTube = false, limit = 4)
        val candidates = ytNewPipe + ytInnertube + scNewPipe

        val best = candidates.maxByOrNull { c ->
            val durDiff = abs(c.durationMs - track.durationMs)
            val titleMatch = if (c.title.contains(track.title, true)) 0.6 else 0.2
            val durScore = if (track.durationMs > 0 && durDiff < 8000) 0.4 else 0.1
            titleMatch + durScore
        }

        if (best != null) {
            if (best.source == Source.SoundCloud) {
                resolveViaNewPipe(best.webUrl, isYouTube = false, wantVideo = false)
                    ?: resolveSoundCloudStream(best.webUrl)
                    ?: resolveViaYoutubeDl(best.webUrl, wantVideo = false)
            } else {
                val ytUrl = best.webUrl.ifBlank { "https://www.youtube.com/watch?v=${best.id}" }
                resolveViaNewPipe(ytUrl, isYouTube = true, wantVideo = wantVideo)
                    ?: resolveInnertubePlayer(best.id, wantVideo)
                    ?: resolveViaYoutubeDl(ytUrl, wantVideo)
            }?.let { return it }
        }

        // 4. Final fallback via youtubedl-android ytsearch1 / scsearch1
        return resolveViaYoutubeDl("ytsearch1:$q", wantVideo)
            ?: resolveViaYoutubeDl("scsearch1:$q", wantVideo = false)
    }

    private fun runsText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotEmpty()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) append(runs.getJSONObject(i).optString("text"))
        }.trim()
    }

    private fun flexColText(col: JSONObject): String =
        runsText(col.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text"))

    private fun parseColonDuration(text: String): Long {
        val parts = text.trim().split(':')
        if (parts.size !in 2..3) return 0L
        var secs = 0L
        for (p in parts) {
            val v = p.toLongOrNull() ?: return 0L
            secs = secs * 60L + v
        }
        return secs * 1000L
    }

    private fun vttToLrc(vtt: String): String {
        val out = mutableListOf<String>()
        var stamp = ""
        var prev = ""
        val tsRe = Regex("""^(?:(\d{2}):)?(\d{2}):(\d{2})[.,](\d{2,3})\s*-->""")
        val tagRe = Regex("""<[^>]+>""")
        for (raw in vtt.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("WEBVTT") || line.startsWith("Kind:") || line.startsWith("Language:")) continue
            val m = tsRe.find(line)
            if (m != null) {
                val hh = m.groupValues[1].toIntOrNull() ?: 0
                val mm = hh * 60 + m.groupValues[2].toInt()
                val ss = m.groupValues[3].toInt()
                val cs = m.groupValues[4].take(2).padEnd(2, '0')
                stamp = "[%02d:%02d.%s]".format(mm, ss, cs)
                continue
            }
            if (line.toIntOrNull() != null) continue
            val clean = line.replace(tagRe, "").trim()
            if (clean.isNotEmpty() && clean != prev) {
                out.add(if (stamp.isEmpty()) clean else "$stamp $clean")
                prev = clean
            }
        }
        return out.joinToString("\n")
    }

    suspend fun fetchTrendingPermissible(isArabic: Boolean): List<Track> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext QuranCatalog.fallbackTrending
        val country = Locale.getDefault().country.ifBlank { if (isArabic) "EG" else "US" }
        val q = if (isArabic) "تلاوة قرآن كريم بودكاست محاضرات $country" else "Quran recitation podcast lecture $country"
        runCatching {
            val payload = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB")
                        put("clientVersion", "2.20240726.00.00")
                        put("hl", if (isArabic) "ar" else "en")
                        put("gl", country)
                    })
                })
                put("query", q)
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                .header("User-Agent", ua)
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val body = fastHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext QuranCatalog.fallbackTrending
                resp.body?.string().orEmpty()
            }
            val out = mutableListOf<Track>()
            collectYtTracks(JSONObject(body).opt("contents"), isMusic = false, out = out, limit = 24)
            val clean = ContentFilter.filterTracks(out).take(20)
            if (clean.isEmpty()) QuranCatalog.fallbackTrending else clean
        }.getOrDefault(QuranCatalog.fallbackTrending)
    }

    fun selectCleanCoverUrl(candidates: List<String>, titles: List<String>): String {
        val noisy = Regex("""\b(fan\s*edit|lyric|amv|nightcore|sped\s*up|slowed)\b""", RegexOption.IGNORE_CASE)
        for (i in candidates.indices) {
            val url = candidates[i]
            val title = titles.getOrNull(i).orEmpty()
            if (url.isNotBlank() && !noisy.containsMatchIn(title)) return url
        }
        return candidates.firstOrNull { it.isNotBlank() }.orEmpty()
    }

    fun isPlaylistUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        if (lower.contains("open.spotify.com/") && (lower.contains("/playlist/") || lower.contains("/album/"))) return true
        if (lower.startsWith("spotify:playlist:") || lower.startsWith("spotify:album:")) return true
        if (lower.contains("soundcloud.com/") && lower.contains("/sets/")) return true
        if ((lower.contains("youtube.com/") || lower.contains("youtu.be/") || lower.contains("music.youtube.com/")) &&
            (lower.contains("/playlist?") || (lower.contains("list=") && !lower.contains("watch?v=")))
        ) {
            return true
        }
        return false
    }

    private fun resolveRedirects(url: String): String = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", ua).build()
        fastHttp.newCall(req).execute().use { resp -> resp.request.url.toString() }
    }.getOrDefault(url)

    suspend fun resolveSingleSharedUrl(rawUrl: String): Track? = withContext(Dispatchers.IO) {
        val url = if (rawUrl.contains("on.soundcloud.com", ignoreCase = true)) resolveRedirects(rawUrl) else rawUrl
        val lower = url.lowercase(Locale.ROOT)
        // 1. Spotify track
        val spMatch = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?track/([A-Za-z0-9]+)""").find(url)
        if (spMatch != null) {
            val id = spMatch.groupValues[1]
            val embed = fetchSpotifyEmbedTracks("track", id).firstOrNull()
            if (embed != null) return@withContext embed
            val oembed = runCatching {
                val req = Request.Builder()
                    .url("https://open.spotify.com/oembed?url=${URLEncoder.encode(url, "UTF-8")}")
                    .header("User-Agent", ua)
                    .build()
                http.newCall(req).execute().use { r -> if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()) else null }
            }.getOrNull()
            val title = oembed?.optString("title").orEmpty().trim()
            if (title.isNotBlank()) {
                return@withContext Track(
                    id = id,
                    source = Source.Spotify,
                    title = title,
                    artist = oembed?.optString("author_name").orEmpty().trim(),
                    webUrl = url,
                    coverUrl = ArtworkResolver.upgradeArtworkUrl(oembed?.optString("thumbnail_url").orEmpty())
                )
            }
        }
        // 2. YouTube / YouTube Music / SoundCloud via NewPipe StreamInfo
        val isSc = lower.contains("soundcloud.com")
        val service = if (isSc) ServiceList.SoundCloud else ServiceList.YouTube
        val npTrack = runCatching {
            val info = org.schabi.newpipe.extractor.stream.StreamInfo.getInfo(service, url)
            val title = info.name.orEmpty().trim()
            if (title.isBlank()) return@runCatching null
            val vidId = if (isSc) {
                "sc_${abs(url.hashCode())}"
            } else {
                Regex("""(?:[?&]v=|youtu\.be/)([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.getOrNull(1)
                    ?: info.id.orEmpty().ifBlank { "yt_${abs(url.hashCode())}" }
            }
            Track(
                id = vidId,
                source = if (isSc) Source.SoundCloud else if (lower.contains("music.youtube.com")) Source.YouTubeMusic else Source.YouTube,
                title = title,
                artist = info.uploaderName.orEmpty().trim(),
                durationMs = if (info.duration > 0L) info.duration * 1000L else 0L,
                webUrl = info.url.orEmpty().ifBlank { url },
                coverUrl = ArtworkResolver.upgradeArtworkUrl(
                    info.thumbnails.maxByOrNull { it.width * it.height }?.url ?: info.thumbnails.firstOrNull()?.url
                ),
                hasVideo = !isSc,
                channelId = info.uploaderUrl.orEmpty().substringAfterLast('/')
            )
        }.getOrNull()
        if (npTrack != null) return@withContext npTrack

        // 3. Fallback via yt-dlp --dump-json --no-playlist
        if (AudcalcApp.isYoutubeDlReady) {
            return@withContext runCatching {
                val req = YoutubeDLRequest(url).apply {
                    addOption("--dump-json")
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                }
                val resp = YoutubeDL.getInstance().execute(req)
                val line = resp.out.orEmpty().lines().firstOrNull { it.trim().startsWith("{") } ?: return@runCatching null
                val o = JSONObject(line)
                val title = o.optString("title").trim()
                if (title.isBlank()) return@runCatching null
                Track(
                    id = o.optString("id").ifBlank { "dl_${abs(url.hashCode())}" },
                    source = if (isSc) Source.SoundCloud else Source.YouTube,
                    title = title,
                    artist = o.optString("uploader").ifBlank { o.optString("channel") }.trim(),
                    durationMs = o.optLong("duration", 0L) * 1000L,
                    webUrl = o.optString("webpage_url").ifBlank { url },
                    coverUrl = ArtworkResolver.upgradeArtworkUrl(o.optString("thumbnail")),
                    hasVideo = !isSc,
                    channelId = o.optString("channel_id")
                )
            }.getOrNull()
        }
        null
    }

    suspend fun extractPlaylist(rawUrl: String): PlaylistExtractionResult? = withContext(Dispatchers.IO) {
        val url = if (rawUrl.contains("on.soundcloud.com", ignoreCase = true)) resolveRedirects(rawUrl) else rawUrl
        val lower = url.lowercase(Locale.ROOT)

        // 1. Spotify playlist or album
        val spMatch = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?(playlist|album)/([A-Za-z0-9]+)""").find(url)
            ?: Regex("""spotify:(playlist|album):([A-Za-z0-9]+)""").find(url)
        if (spMatch != null) {
            val kind = spMatch.groupValues[1]
            val id = spMatch.groupValues[2]
            val rawTracks = fetchSpotifyEmbedTracks(kind, id)
            if (rawTracks.isNotEmpty()) {
                val clean = ContentFilter.filterTracks(rawTracks)
                val blocked = (rawTracks.size - clean.size).coerceAtLeast(0)
                return@withContext PlaylistExtractionResult(
                    title = rawTracks.firstOrNull()?.album?.ifBlank { "Spotify $kind" } ?: "Spotify $kind",
                    coverUrl = rawTracks.firstOrNull()?.coverUrl.orEmpty(),
                    cleanTracks = clean,
                    blockedCount = blocked,
                    sourceUrl = url
                )
            }
        }

        // 2. YouTube / SoundCloud via NewPipe PlaylistInfo
        val isSc = lower.contains("soundcloud.com")
        val service = if (isSc) ServiceList.SoundCloud else ServiceList.YouTube
        val npResult = runCatching {
            val info = PlaylistInfo.getInfo(service, url)
            val raw = mutableListOf<Track>()
            for (item in info.relatedItems) {
                val itemUrl = item.url.orEmpty()
                val title = item.name.orEmpty().trim()
                if (itemUrl.isBlank() || title.isBlank()) continue
                val id = if (isSc) {
                    "sc_${abs(itemUrl.hashCode())}"
                } else {
                    Regex("""(?:[?&]v=|youtu\.be/)([A-Za-z0-9_-]{11})""").find(itemUrl)?.groupValues?.getOrNull(1)
                        ?: itemUrl.substringAfterLast('/').take(24)
                }
                raw.add(
                    Track(
                        id = id,
                        source = if (isSc) Source.SoundCloud else Source.YouTube,
                        title = title,
                        artist = item.uploaderName.orEmpty().trim(),
                        durationMs = if (item.duration > 0L) item.duration * 1000L else 0L,
                        webUrl = itemUrl,
                        coverUrl = ArtworkResolver.upgradeArtworkUrl(
                            item.thumbnails.maxByOrNull { it.width * it.height }?.url ?: item.thumbnails.firstOrNull()?.url
                        ),
                        hasVideo = !isSc,
                        channelId = item.uploaderUrl.orEmpty().substringAfterLast('/')
                    )
                )
            }
            if (raw.isEmpty()) return@runCatching null
            val clean = ContentFilter.filterTracks(raw)
            PlaylistExtractionResult(
                title = info.name.orEmpty().ifBlank { "Playlist" },
                coverUrl = ArtworkResolver.upgradeArtworkUrl(
                    info.thumbnails.maxByOrNull { it.width * it.height }?.url ?: clean.firstOrNull()?.coverUrl
                ),
                cleanTracks = clean,
                blockedCount = (raw.size - clean.size).coerceAtLeast(0),
                sourceUrl = url
            )
        }.getOrNull()
        if (npResult != null) return@withContext npResult

        // 3. Fallback via yt-dlp --dump-single-json --flat-playlist
        if (AudcalcApp.isYoutubeDlReady) {
            return@withContext runCatching {
                val req = YoutubeDLRequest(url).apply {
                    addOption("--dump-single-json")
                    addOption("--flat-playlist")
                    addOption("--no-warnings")
                    addOption("--ignore-errors")
                }
                val resp = YoutubeDL.getInstance().execute(req)
                val root = JSONObject(resp.out.orEmpty())
                val entries = root.optJSONArray("entries") ?: return@runCatching null
                val raw = mutableListOf<Track>()
                for (i in 0 until entries.length()) {
                    val o = entries.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val title = o.optString("title").trim()
                    val webUrl = o.optString("webpage_url").ifBlank { o.optString("url") }.trim()
                    if (title.isBlank() || webUrl.isBlank()) continue
                    raw.add(
                        Track(
                            id = id.ifBlank { "pl_${abs(webUrl.hashCode())}" },
                            source = if (isSc) Source.SoundCloud else Source.YouTube,
                            title = title,
                            artist = o.optString("uploader").ifBlank { o.optString("channel") }.trim(),
                            durationMs = o.optLong("duration", 0L) * 1000L,
                            webUrl = if (webUrl.startsWith("http")) webUrl else "https://www.youtube.com/watch?v=$id",
                            coverUrl = ArtworkResolver.upgradeArtworkUrl(o.optString("thumbnail")),
                            hasVideo = !isSc,
                            channelId = o.optString("channel_id")
                        )
                    )
                }
                if (raw.isEmpty()) return@runCatching null
                val clean = ContentFilter.filterTracks(raw)
                PlaylistExtractionResult(
                    title = root.optString("title").ifBlank { "Playlist" },
                    coverUrl = ArtworkResolver.upgradeArtworkUrl(root.optString("thumbnail").ifBlank { clean.firstOrNull()?.coverUrl.orEmpty() }),
                    cleanTracks = clean,
                    blockedCount = (raw.size - clean.size).coerceAtLeast(0),
                    sourceUrl = url
                )
            }.getOrNull()
        }
        null
    }

    private fun fetchSpotifyEmbedTracks(kind: String, id: String): List<Track> = runCatching {
        val req = Request.Builder()
            .url("https://open.spotify.com/embed/$kind/$id")
            .header("User-Agent", ua)
            .build()
        val html = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching emptyList()
            resp.body?.string().orEmpty()
        }
        val m = Regex("""<script[^>]*id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL).find(html)
            ?: return@runCatching emptyList()
        val root = JSONObject(m.groupValues[1])
        val entity = root.optJSONObject("props")
            ?.optJSONObject("pageProps")
            ?.optJSONObject("state")
            ?.optJSONObject("data")
            ?.optJSONObject("entity") ?: return@runCatching emptyList()
        val entityTitle = entity.optString("title").ifBlank { entity.optString("name") }.trim()
        val cover = ArtworkResolver.upgradeArtworkUrl(
            entity.optJSONObject("visualIdentity")
                ?.optJSONArray("image")
                ?.optJSONObject(0)
                ?.optString("url")
                .orEmpty()
        )
        val out = mutableListOf<Track>()
        if (kind == "track") {
            val artists = entity.optJSONArray("artists")
            val artistName = buildString {
                if (artists != null) {
                    for (i in 0 until artists.length()) {
                        val name = artists.optJSONObject(i)?.optString("name").orEmpty().trim()
                        if (name.isNotEmpty()) {
                            if (isNotEmpty()) append(", ")
                            append(name)
                        }
                    }
                }
            }
            if (entityTitle.isNotBlank()) {
                out.add(
                    Track(
                        id = id,
                        source = Source.Spotify,
                        title = entityTitle,
                        artist = artistName,
                        durationMs = entity.optLong("duration", 0L),
                        webUrl = "https://open.spotify.com/track/$id",
                        coverUrl = cover
                    )
                )
            }
            return@runCatching out
        }
        val trackList = entity.optJSONArray("trackList") ?: return@runCatching emptyList()
        for (i in 0 until trackList.length()) {
            val item = trackList.optJSONObject(i) ?: continue
            val tTitle = item.optString("title").trim()
            val uri = item.optString("uri").trim()
            val tId = uri.substringAfterLast(':').ifBlank { "sp_${abs(tTitle.hashCode())}" }
            if (tTitle.isBlank()) continue
            out.add(
                Track(
                    id = tId,
                    source = Source.Spotify,
                    title = tTitle,
                    artist = item.optString("subtitle").trim(),
                    album = entityTitle,
                    durationMs = item.optLong("duration", 0L),
                    webUrl = "https://open.spotify.com/track/$tId",
                    coverUrl = cover
                )
            )
        }
        out
    }.getOrDefault(emptyList())

}
