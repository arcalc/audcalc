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
import org.schabi.newpipe.extractor.stream.StreamExtractor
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
        if (rawUrl.endsWith(".mp3", true) || rawUrl.endsWith(".m4a", true) || rawUrl.endsWith(".ogg", true)) {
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
                resolveSoundCloudStream(scUrl)
                    ?: resolveViaNewPipe(scUrl, isYouTube = false, wantVideo = false)
                    ?: resolveViaYoutubeDl(scUrl, wantVideo = false)
            }
            Source.Spotify -> resolveSpotifyBridge(track, wantVideo)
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
                                coverUrl = "https://i.ytimg.com/vi/$id/mqdefault.jpg",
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
                                coverUrl = "https://i.ytimg.com/vi/$id/mqdefault.jpg",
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

    private fun resolveViaNewPipe(url: String, isYouTube: Boolean, wantVideo: Boolean): StreamInfo? {
        if (url.isBlank()) return null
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
                    headers = mapOf("User-Agent" to ua),
                    durationMs = 0L,
                    isLive = true
                )
            }

            val bestAudio = extractor.audioStreams
                .filter { !it.isUrl.not() && it.content.isNotBlank() }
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

            if (bestAudio.isBlank() && bestVideo.isBlank()) return@runCatching null
            val durMs = (extractor.length.coerceAtLeast(0L)) * 1000L
            StreamInfo(
                videoUrl = bestVideo,
                audioUrl = bestAudio.ifBlank { bestVideo },
                headers = mapOf("User-Agent" to ua),
                durationMs = durMs,
                isLive = isLive
            )
        }.getOrNull()?.takeIf { it.isValid }
    }

    private fun resolveViaYoutubeDl(url: String, wantVideo: Boolean): StreamInfo? {
        if (url.isBlank() || !AudcalcApp.isYoutubeDlReady) return null
        return runCatching {
            val req = YoutubeDLRequest(url).apply {
                addOption("-f", if (wantVideo) "best[height<=1080]/bestaudio/best" else "bestaudio/best")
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

        if (adaptive != null) {
            for (i in 0 until adaptive.length()) {
                val f = adaptive.getJSONObject(i)
                val u = f.optString("url")
                if (u.isBlank()) continue
                val mime = f.optString("mimeType")
                val br = f.optInt("bitrate", 0)
                if (mime.startsWith("audio/") && br > bestAudioBr) {
                    bestAudioBr = br
                    bestAudio = u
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
                if (audioStreams != null) {
                    for (i in 0 until audioStreams.length()) {
                        val s = audioStreams.getJSONObject(i)
                        val u = s.optString("url")
                        val br = s.optInt("bitrate", 0)
                        if (u.isNotBlank() && br > bestBr) {
                            bestBr = br
                            bestAudio = u
                        }
                    }
                }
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
                if (adaptive != null) {
                    for (i in 0 until adaptive.length()) {
                        val f = adaptive.getJSONObject(i)
                        val type = f.optString("type")
                        val u = f.optString("url")
                        val br = f.optInt("bitrate", 0)
                        if (u.isNotBlank() && type.startsWith("audio/") && br > bestBr) {
                            bestBr = br
                            bestAudio = u
                        }
                    }
                }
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
        val html = http.newCall(
            Request.Builder().url("https://soundcloud.com/").header("User-Agent", ua).build()
        ).execute().use { it.body?.string().orEmpty() }
        val scriptUrl = Regex("""https://a-v2\.sndcdn\.com/assets/[A-Za-z0-9\-_]+\.js""")
            .findAll(html).lastOrNull()?.value ?: return ""
        val js = http.newCall(Request.Builder().url(scriptUrl).build()).execute().use { it.body?.string().orEmpty() }
        val cid = Regex("client_id\\s*:\\s*\"([A-Za-z0-9]{24,40})\"").find(js)?.groupValues?.getOrNull(1).orEmpty()
        scClientId = cid
        return cid
    }

    private fun searchSoundCloud(query: String, limit: Int): List<Track> {
        val cid = ensureSoundCloudClientId()
        if (cid.isBlank()) return emptyList()
        val enc = URLEncoder.encode(query, "UTF-8")
        val url = "https://api-v2.soundcloud.com/search/tracks?q=$enc&client_id=$cid&limit=$limit"
        val raw = http.newCall(Request.Builder().url(url).header("User-Agent", ua).build()).execute().use { resp ->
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
                    coverUrl = o.optString("artwork_url").replace("-large.", "-t500x500."),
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
        val raw = http.newCall(Request.Builder().url(resolveUrl).header("User-Agent", ua).build()).execute().use {
            if (!it.isSuccessful) return null
            it.body?.string().orEmpty()
        }
        val transcodings = JSONObject(raw).optJSONObject("media")?.optJSONArray("transcodings") ?: return null
        var chosenUrl = ""
        for (i in 0 until transcodings.length()) {
            val tr = transcodings.getJSONObject(i)
            val proto = tr.optJSONObject("format")?.optString("protocol")
            if (proto == "progressive") {
                chosenUrl = tr.optString("url")
                break
            }
            if (chosenUrl.isBlank()) chosenUrl = tr.optString("url")
        }
        if (chosenUrl.isBlank()) return null
        val streamJson = http.newCall(
            Request.Builder().url("$chosenUrl?client_id=$cid").header("User-Agent", ua).build()
        ).execute().use {
            if (!it.isSuccessful) return null
            it.body?.string().orEmpty()
        }
        val finalUrl = JSONObject(streamJson).optString("url")
        if (finalUrl.isBlank()) return null
        return StreamInfo(audioUrl = finalUrl)
    }

    private fun searchSpotify(query: String, limit: Int): List<Track> {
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
                    .url("https://api.spotify.com/v1/search?q=$enc&type=track&limit=$limit")
                    .header("Authorization", "Bearer $spToken")
                    .build()
                val raw = runCatching {
                    http.newCall(req).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
                }.getOrDefault("")
                if (raw.isNotBlank()) {
                    val items = JSONObject(raw).optJSONObject("tracks")?.optJSONArray("items")
                    if (items != null) {
                        val out = mutableListOf<Track>()
                        for (i in 0 until items.length()) {
                            val it = items.getJSONObject(i)
                            val alb = it.optJSONObject("album")
                            val imgs = alb?.optJSONArray("images")
                            val cover = if (imgs != null && imgs.length() > 0) imgs.getJSONObject(0).optString("url") else ""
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
                                    hasVideo = true
                                )
                            )
                        }
                        if (out.isNotEmpty()) return out
                    }
                }
            }
        }
        // Zero-config public fallback
        val enc = URLEncoder.encode(query, "UTF-8")
        val raw = http.newCall(
            Request.Builder().url("https://itunes.apple.com/search?term=$enc&entity=song&limit=$limit").build()
        ).execute().use {
            if (!it.isSuccessful) return emptyList()
            it.body?.string().orEmpty()
        }
        val res = JSONObject(raw).optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<Track>()
        for (i in 0 until res.length()) {
            val o = res.getJSONObject(i)
            val tid = o.optLong("trackId", 0L)
            val title = o.optString("trackName").trim()
            if (tid <= 0L || title.isBlank()) continue
            out.add(
                Track(
                    id = "sp_$tid",
                    source = Source.Spotify,
                    title = title,
                    artist = o.optString("artistName").trim(),
                    album = o.optString("collectionName").trim(),
                    durationMs = o.optLong("trackTimeMillis", 0L),
                    coverUrl = o.optString("artworkUrl100").replace("100x100bb", "600x600bb"),
                    webUrl = "https://open.spotify.com/search/${URLEncoder.encode(title, "UTF-8")}",
                    hasVideo = true
                )
            )
        }
        return out
    }

    private fun resolveSpotifyBridge(track: Track, wantVideo: Boolean): StreamInfo? {
        var q = "${track.artist} ${track.title}".trim()
        if (q.isBlank() && track.webUrl.contains("open.spotify.com")) {
            runCatching {
                val enc = URLEncoder.encode(track.webUrl, "UTF-8")
                val raw = fastHttp.newCall(
                    Request.Builder().url("https://open.spotify.com/oembed?url=$enc").build()
                ).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
                if (raw.isNotBlank()) q = JSONObject(raw).optString("title").trim()
            }
        }
        if (q.isBlank()) return null
        val candidates = searchInnertube(q, isMusic = !wantVideo, limit = 6) +
            searchInnertube(q, isMusic = false, limit = 6)
        val best = candidates.maxByOrNull { c ->
            val durDiff = abs(c.durationMs - track.durationMs)
            val titleMatch = if (c.title.contains(track.title, true)) 0.6 else 0.2
            val durScore = if (track.durationMs > 0 && durDiff < 8000) 0.4 else 0.1
            titleMatch + durScore
        } ?: return null
        val ytUrl = best.webUrl.ifBlank { "https://www.youtube.com/watch?v=${best.id}" }
        return resolveViaNewPipe(ytUrl, isYouTube = true, wantVideo = wantVideo)
            ?: resolveInnertubePlayer(best.id, wantVideo)
            ?: resolveViaYoutubeDl(ytUrl, wantVideo)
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
}