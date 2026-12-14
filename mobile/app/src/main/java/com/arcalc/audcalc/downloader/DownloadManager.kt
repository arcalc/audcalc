package com.arcalc.audcalc.downloader

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.arcalc.audcalc.AudcalcApp
import com.arcalc.audcalc.data.AppDatabase
import com.arcalc.audcalc.data.DownloadRecordEntity
import com.arcalc.audcalc.model.DownloadItem
import com.arcalc.audcalc.model.DownloadState
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.providers.ContentFilter
import com.arcalc.audcalc.providers.StreamProviders
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class DownloadManager(
    private val context: Context,
    private val providers: StreamProviders,
    private val db: AppDatabase,
    private val scope: CoroutineScope
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val nextId = AtomicInteger(1)
    private val jobs = ConcurrentHashMap<Int, Job>()
    private val retryCounts = ConcurrentHashMap<Int, Int>()

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    companion object {
        private const val CHANNEL_ID = "audcalc_downloads"
        private const val MAX_AUTO_RETRIES = 3
    }

    init {
        ensureNotificationChannel()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Downloads",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun downloadsDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        return File(base, "audcalc").apply { mkdirs() }
    }

    fun enqueue(track: Track, formatKey: String): Int? {
        if (ContentFilter.isBlockedTrack(track)) return null
        val id = nextId.getAndIncrement()
        retryCounts[id] = 0
        val item = DownloadItem(
            id = id,
            track = track,
            formatKey = formatKey.lowercase(),
            state = DownloadState.QUEUED
        )
        _downloads.value = listOf(item) + _downloads.value
        runCatching { DownloadService.start(context) }
        startJob(item)
        return id
    }


    fun enqueueBatch(tracks: List<Track>, formatKey: String, playlistTitle: String): Int {
        var count = 0
        tracks.forEach { track ->
            if (enqueue(track, formatKey) != null) {
                count++
            }
        }
        if (count > 0) {
            postProgressNotification(
                id = 900_000 + (playlistTitle.hashCode() and 0x7FFF),
                title = "$playlistTitle ($count)",
                percent = 0,
                done = false
            )
        }
        return count
    }

    fun cancel(id: Int) {
        jobs.remove(id)?.cancel()
        retryCounts.remove(id)
        updateItem(id) { it.copy(state = DownloadState.CANCELLED, speedBps = -1.0, etaSec = -1L) }
        cancelNotification(id)
        stopServiceIfIdle()
    }

    fun retry(id: Int) {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return
        if (item.state == DownloadState.RUNNING) return
        retryCounts[id] = 0
        val reset = item.copy(state = DownloadState.QUEUED, percent = 0, error = "", speedBps = -1.0, etaSec = -1L)
        updateItem(id) { reset }
        runCatching { DownloadService.start(context) }
        startJob(reset)
    }

    fun remove(id: Int) {
        jobs.remove(id)?.cancel()
        retryCounts.remove(id)
        _downloads.value = _downloads.value.filterNot { it.id == id }
        cancelNotification(id)
        stopServiceIfIdle()
    }

    private fun stopServiceIfIdle() {
        val active = _downloads.value.any { it.state == DownloadState.RUNNING || it.state == DownloadState.QUEUED }
        if (!active) {
            runCatching { DownloadService.stop(context) }
        }
    }

    private fun startJob(initial: DownloadItem) {
        val job = scope.launch(Dispatchers.IO) {
            updateItem(initial.id) { it.copy(state = DownloadState.RUNNING, error = "") }
            try {
                val wantVideo = initial.formatKey == "mp4"
                val info = providers.resolveStream(initial.track, wantVideo = wantVideo)
                val streamUrl = if (wantVideo) {
                    info?.videoUrl?.ifBlank { info.audioUrl }
                } else {
                    info?.audioUrl?.ifBlank { info.videoUrl }
                }
                if (streamUrl.isNullOrBlank()) {
                    throw IllegalStateException("No downloadable stream URL found")
                }

                val safeTitle = initial.track.title
                    .replace(Regex("""[\\/:*?"<>|]"""), "_")
                    .trim()
                    .take(80)
                    .ifBlank { initial.track.id }
                val ext = when (initial.formatKey) {
                    "mp4" -> "mp4"
                    "mp3" -> "mp3"
                    "opus" -> "opus"
                    "flac" -> "flac"
                    else -> "m4a"
                }
                val outFile = uniqueFile(downloadsDir(), safeTitle, ext)

                val isHls = streamUrl.contains(".m3u8", ignoreCase = true) ||
                    streamUrl.contains("/hls", ignoreCase = true) ||
                    streamUrl.contains("cf-hls-media.sndcdn.com", ignoreCase = true)

                if (isHls && AudcalcApp.isYoutubeDlReady) {
                    val dlReq = YoutubeDLRequest(streamUrl).apply {
                        addOption("--extractor-args", "youtube:player_client=ios,android_vr,web")
                        addOption(
                            "-f",
                            if (wantVideo) {
                                "best[height<=1080][format_note!*=dubbed][format_note!*=Dubbed]/best[height<=1080]/bestaudio[format_note!*=dubbed][format_note!*=Dubbed]/bestaudio/best"
                            } else {
                                "bestaudio[format_note!*=dubbed][format_note!*=Dubbed]/bestaudio/best"
                            }
                        )
                        addOption("-o", outFile.absolutePath)
                        addOption("--no-playlist")
                        addOption("--no-warnings")
                        info?.headers?.forEach { (k, v) ->
                            if (k.isNotBlank() && v.isNotBlank()) {
                                addOption("--add-header", "$k:$v")
                            }
                        }
                    }
                    YoutubeDL.getInstance().execute(dlReq) { progress, etaInSeconds, _ ->
                        val pct = progress.toInt().coerceIn(0, 100)
                        updateItem(initial.id) {
                            it.copy(percent = pct, etaSec = etaInSeconds)
                        }
                        postProgressNotification(initial.id, initial.track.title, pct, false)
                    }
                    if (!outFile.exists() || outFile.length() == 0L) {
                        throw IllegalStateException("HLS download produced empty file")
                    }
                } else {
                    var existingBytes = if (outFile.exists()) outFile.length() else 0L
                    val reqBuilder = Request.Builder().url(streamUrl)
                    info?.headers?.forEach { (k, v) -> reqBuilder.header(k, v) }
                    if (info?.headers?.containsKey("User-Agent") != true) {
                        reqBuilder.header(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
                        )
                    }
                    if (info?.headers?.containsKey("Referer") != true) {
                        reqBuilder.header("Referer", initial.track.webUrl.ifBlank { "https://archive.org/" })
                    }
                    if (existingBytes > 0L) {
                        reqBuilder.header("Range", "bytes=$existingBytes-")
                    }

                    http.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.code == 416) {
                            existingBytes = 0L
                        } else if (!resp.isSuccessful) {
                            val reason = when (resp.code) {
                                403 -> "Access denied or geo-blocked (HTTP 403)"
                                404 -> "Audio file not found (HTTP 404)"
                                429 -> "Rate limited — retrying shortly (HTTP 429)"
                                else -> "HTTP ${resp.code}"
                            }
                            throw IllegalStateException(reason)
                        }
                        val appendMode = resp.code == 206 && existingBytes > 0L
                        val body = resp.body ?: throw IllegalStateException("Empty response body")
                        val contentLen = body.contentLength()
                        val total = if (contentLen > 0L) contentLen + (if (appendMode) existingBytes else 0L) else -1L
                        var downloaded = if (appendMode) existingBytes else 0L
                        val buf = ByteArray(16 * 1024)
                        val startMs = System.currentTimeMillis()
                        var lastNotifyMs = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(outFile, appendMode).use { output ->
                                while (isActive) {
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    output.write(buf, 0, read)
                                    downloaded += read

                                    val now = System.currentTimeMillis()
                                    val elapsedSec = ((now - startMs).coerceAtLeast(250L)) / 1000.0
                                    val speed = downloaded / elapsedSec
                                    val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                                    val eta = if (total > 0L && speed > 0.0) ((total - downloaded) / speed).toLong() else -1L

                                    if (now - lastNotifyMs >= 350L) {
                                        lastNotifyMs = now
                                        updateItem(initial.id) {
                                            it.copy(percent = pct, speedBps = speed, etaSec = eta)
                                        }
                                        postProgressNotification(initial.id, initial.track.title, pct, false)
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isActive) {
                    outFile.delete()
                    return@launch
                }

                db.dao().putDownloadedFile(
                    DownloadRecordEntity(
                        uid = initial.track.uid,
                        filePath = outFile.absolutePath,
                        updatedAt = System.currentTimeMillis()
                    )
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    mirrorToMediaStore(outFile, ext)
                }

                retryCounts.remove(initial.id)
                updateItem(initial.id) {
                    it.copy(
                        state = DownloadState.DONE,
                        percent = 100,
                        speedBps = -1.0,
                        etaSec = 0L,
                        filePath = outFile.absolutePath
                    )
                }
                postProgressNotification(initial.id, initial.track.title, 100, true)
                stopServiceIfIdle()
            } catch (_: CancellationException) {
                updateItem(initial.id) { it.copy(state = DownloadState.CANCELLED, speedBps = -1.0, etaSec = -1L) }
                cancelNotification(initial.id)
                stopServiceIfIdle()
            } catch (t: Throwable) {
                val stillPresent = _downloads.value.any { it.id == initial.id }
                val attempts = retryCounts[initial.id] ?: 0
                if (stillPresent && attempts < MAX_AUTO_RETRIES) {
                    retryCounts[initial.id] = attempts + 1
                    delay(1_500L * (attempts + 1))
                    if (_downloads.value.any { it.id == initial.id }) {
                        val currentItem = _downloads.value.firstOrNull { it.id == initial.id } ?: initial
                        startJob(currentItem.copy(state = DownloadState.QUEUED, percent = 0, error = ""))
                        return@launch
                    }
                }
                updateItem(initial.id) {
                    it.copy(
                        state = DownloadState.FAILED,
                        speedBps = -1.0,
                        etaSec = -1L,
                        error = t.localizedMessage ?: "Download failed"
                    )
                }
                cancelNotification(initial.id)
                stopServiceIfIdle()
            } finally {
                jobs.remove(initial.id)
            }
        }
        jobs[initial.id] = job
    }

    private fun mirrorToMediaStore(sourceFile: File, ext: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val mime = when (ext) {
                "mp4" -> "video/mp4"
                "mp3" -> "audio/mpeg"
                "opus" -> "audio/opus"
                "flac" -> "audio/flac"
                else -> "audio/mp4"
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/audcalc")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
        }
    }

    private fun uniqueFile(dir: File, base: String, ext: String): File {
        var f = File(dir, "$base.$ext")
        var idx = 1
        while (f.exists()) {
            f = File(dir, "$base ($idx).$ext")
            idx++
        }
        return f
    }

    private fun updateItem(id: Int, transform: (DownloadItem) -> DownloadItem) {
        _downloads.value = _downloads.value.map { if (it.id == id) transform(it) else it }
    }

    private fun postProgressNotification(id: Int, title: String, percent: Int, done: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.arcalc.audcalc.R.drawable.ic_stat_audcalc)
            .setContentTitle(title)
            .setOngoing(!done)
            .setOnlyAlertOnce(true)
        if (done) {
            builder.setContentText("Download complete")
                .setProgress(0, 0, false)
        } else {
            builder.setContentText("$percent%")
                .setProgress(100, percent, percent == 0)
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(1000 + id, builder.build())
        }
    }

    private fun cancelNotification(id: Int) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(1000 + id)
        }
    }
}
