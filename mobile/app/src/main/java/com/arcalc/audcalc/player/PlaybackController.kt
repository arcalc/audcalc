package com.arcalc.audcalc.player

import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.arcalc.audcalc.data.AppDatabase
import com.arcalc.audcalc.data.HistoryEntity
import com.arcalc.audcalc.data.TrackStatsEntity
import com.arcalc.audcalc.data.PlaybackPositionEntity
import com.arcalc.audcalc.model.RepeatMode
import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.StreamInfo
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.providers.ArtworkResolver
import com.arcalc.audcalc.providers.ContentFilter
import com.arcalc.audcalc.providers.StreamProviders
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class PlaybackController(
    private val context: Context,
    private val providers: StreamProviders,
    private val db: AppDatabase,
    private val scope: CoroutineScope
) {
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _speed = MutableStateFlow(1.0f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()

    private val _videoMode = MutableStateFlow(false)
    val videoMode: StateFlow<Boolean> = _videoMode.asStateFlow()

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()

    private val _sleepRemainingSec = MutableStateFlow<Long?>(null)
    val sleepRemainingSec: StateFlow<Long?> = _sleepRemainingSec.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun clearNotice() {
        _notice.value = null
    }

    private val _loopAMs = MutableStateFlow<Long?>(null)
    val loopAMs: StateFlow<Long?> = _loopAMs.asStateFlow()

    private val _loopBMs = MutableStateFlow<Long?>(null)
    val loopBMs: StateFlow<Long?> = _loopBMs.asStateFlow()

    private var contextTracks: List<Track> = emptyList()
    private var contextIndex: Int = -1
    private val sessionHistory = ArrayDeque<Track>()
    private var currentStream: StreamInfo? = null
    private var retryRefreshCount = 0
    private var waitingForNetworkResume = false
    private var lastRemovedQueueItem: Pair<Int, Track>? = null

    private val requestCounter = AtomicLong(0L)
    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var sleepJob: Job? = null
    private var stallWatchdogJob: Job? = null
    private var prefetchedTrackUid: String? = null
    private var prefetchedStream: StreamInfo? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (waitingForNetworkResume) {
                waitingForNetworkResume = false
                val track = _currentTrack.value ?: return
                val pos = _positionMs.value.coerceAtLeast(0L)
                scope.launch(Dispatchers.Main.immediate) {
                    resolveAndPlay(track, resumePositionMs = pos, forceRefresh = true, allowLocalBypass = track.source == Source.Local)
                }
            }
        }
    }

    init {
        connectController()
        startPositionTicker()
        registerNetworkCallback()
    }

    private fun registerNetworkCallback() {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, networkCallback)
        }
    }

    private fun connectController() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val mc = runCatching { future.get() }.getOrNull() ?: return@addListener
            _player.value = mc
            mc.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _isPlaying.value = isPlaying
                    if (isPlaying) {
                        stallWatchdogJob?.cancel()
                        waitingForNetworkResume = false
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            _isLoading.value = true
                            startStallWatchdog()
                        }
                        Player.STATE_READY -> {
                            stallWatchdogJob?.cancel()
                            _isLoading.value = false
                            val dur = mc.duration
                            if (dur > 0L) _durationMs.value = dur
                        }
                        Player.STATE_ENDED -> {
                            stallWatchdogJob?.cancel()
                            onTrackEnded()
                        }
                        Player.STATE_IDLE -> {
                            stallWatchdogJob?.cancel()
                            _isLoading.value = false
                        }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    stallWatchdogJob?.cancel()
                    val track = _currentTrack.value
                    if (track != null && track.source != Source.Local && retryRefreshCount < 1) {
                        retryRefreshCount++
                        val resumePos = mc.currentPosition.coerceAtLeast(0L)
                        if (providers.isNetworkAvailable()) {
                            resolveAndPlay(track, resumePositionMs = resumePos, forceRefresh = true, allowLocalBypass = false)
                        } else {
                            waitingForNetworkResume = true
                            _isLoading.value = false
                            _error.value = "Connection lost — will resume when back online"
                        }
                    } else {
                        _isLoading.value = false
                        _error.value = error.localizedMessage ?: "Playback error"
                    }
                }
            })
        }, ContextCompat.getMainExecutor(context))
    }

    private fun startStallWatchdog() {
        stallWatchdogJob?.cancel()
        val track = _currentTrack.value ?: return
        if (track.source == Source.Local) return
        stallWatchdogJob = scope.launch {
            delay(14_000L)
            val p = _player.value ?: return@launch
            if (p.playbackState == Player.STATE_BUFFERING && !p.isPlaying) {
                if (!providers.isNetworkAvailable()) {
                    waitingForNetworkResume = true
                    p.pause()
                    _isLoading.value = false
                    _error.value = "Buffering stalled — check your connection"
                } else if (retryRefreshCount < 1) {
                    retryRefreshCount++
                    resolveAndPlay(track, resumePositionMs = p.currentPosition.coerceAtLeast(0L), forceRefresh = true, allowLocalBypass = false)
                } else {
                    p.pause()
                    _isLoading.value = false
                    _error.value = "Stream stalled — check your connection"
                }
            }
        }
    }

    private fun startPositionTicker() {
        scope.launch {
            var tickCount = 0
            while (isActive) {
                val p = _player.value
                if (p != null && p.isPlaying) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    _positionMs.value = pos
                    val dur = p.duration
                    if (dur > 0L) _durationMs.value = dur

                    val a = _loopAMs.value
                    val b = _loopBMs.value
                    if (a != null && b != null && b > a && pos >= b) {
                        p.seekTo(a)
                        _positionMs.value = a
                    }

                    tickCount++
                    if (tickCount % 10 == 0) {
                        val track = _currentTrack.value
                        if (track != null && (dur >= 180_000L || track.category.equals("Quran", ignoreCase = true))) {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    db.dao().upsertPlaybackPosition(
                                        PlaybackPositionEntity(track.uid, pos, dur, System.currentTimeMillis())
                                    )
                                }
                            }
                        }
                    }
                }
                delay(450L)
            }
        }
    }

    fun setLoopA() {
        val pos = _positionMs.value.coerceAtLeast(0L)
        val b = _loopBMs.value
        if (b != null && pos >= b) _loopBMs.value = null
        _loopAMs.value = pos
    }

    fun setLoopB() {
        val pos = _positionMs.value.coerceAtLeast(0L)
        val a = _loopAMs.value ?: 0L
        if (pos > a + 500L) {
            if (_loopAMs.value == null) _loopAMs.value = 0L
            _loopBMs.value = pos
        }
    }

    fun clearLoopAB() {
        _loopAMs.value = null
        _loopBMs.value = null
    }

    fun playList(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val idx = startIndex.coerceIn(0, tracks.lastIndex)
        playTrack(tracks[idx], contextList = tracks, startIndex = idx)
    }

    fun playTrack(
        track: Track,
        contextList: List<Track>? = null,
        startIndex: Int = -1,
        allowLocalBypass: Boolean = (track.source == Source.Local)
    ) {
        if (ContentFilter.isMusicTrack(track, allowLocalBypass = allowLocalBypass)) {
            _error.value = "MUSIC_BLOCKED"
            return
        }
        _currentTrack.value?.let { prev ->
            if (prev.uid != track.uid && (sessionHistory.lastOrNull()?.uid != prev.uid)) {
                sessionHistory.addLast(prev)
                if (sessionHistory.size > 50) sessionHistory.removeFirst()
            }
        }
        if (contextList != null) {
            contextTracks = contextList.filterNot { ContentFilter.isMusicTrack(it, allowLocalBypass = (it.source == Source.Local)) }
            contextIndex = if (startIndex >= 0 && startIndex < contextTracks.size) {
                startIndex
            } else {
                contextTracks.indexOfFirst { it.uid == track.uid }
            }
        }
        retryRefreshCount = 0
        waitingForNetworkResume = false
        resolveAndPlay(track, resumePositionMs = 0L, forceRefresh = false, allowLocalBypass = allowLocalBypass)
    }

    private fun resolveAndPlay(
        track: Track,
        resumePositionMs: Long,
        forceRefresh: Boolean,
        allowLocalBypass: Boolean
    ) {
        val reqId = requestCounter.incrementAndGet()
        resolveJob?.cancel()
        prefetchJob?.cancel()
        stallWatchdogJob?.cancel()

        // Immediately stop existing playback so user never needs to hit Stop first
        _player.value?.let { p ->
            p.pause()
            p.stop()
            p.clearMediaItems()
        }

        _currentTrack.value = track
        _loopAMs.value = null
        _loopBMs.value = null
        _isLoading.value = true
        _error.value = null
        if (resumePositionMs == 0L) {
            _positionMs.value = 0L
            _durationMs.value = track.durationMs
        }

        resolveJob = scope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val jsonStr = track.toJson().toString()
                db.dao().insertHistory(
                    HistoryEntity(
                        uid = track.uid,
                        trackJson = jsonStr,
                        playedAt = now
                    )
                )
                val existing = db.dao().getTrackStats(track.uid)
                db.dao().upsertTrackStats(
                    TrackStatsEntity(
                        uid = track.uid,
                        trackJson = jsonStr,
                        playCount = (existing?.playCount ?: 0) + 1,
                        lastPlayedAt = now
                    )
                )
            }

            // 1. Local file or SAF content:// URI directly
            val directUri = track.webUrl.ifBlank { track.id }
            if (track.source == Source.Local || directUri.startsWith("content://") || directUri.startsWith("file://") || directUri.startsWith("/")) {
                val resolvedUri = if (directUri.startsWith("/")) Uri.fromFile(File(directUri)).toString() else directUri
                val info = StreamInfo(
                    videoUrl = if (track.hasVideo) resolvedUri else "",
                    audioUrl = resolvedUri,
                    durationMs = track.durationMs
                )
                startMediaPlayer(reqId, track, info, resumePositionMs)
                return@launch
            }

            // 2. Check offline downloaded file
            val localPath = withContext(Dispatchers.IO) {
                db.dao().getDownloadedFile(track.uid)
            }
            if (reqId != requestCounter.get()) return@launch

            if (!localPath.isNullOrBlank() && File(localPath).exists()) {
                val uri = Uri.fromFile(File(localPath)).toString()
                val info = StreamInfo(
                    videoUrl = if (localPath.endsWith(".mp4", true) || localPath.endsWith(".mkv", true)) uri else "",
                    audioUrl = uri,
                    durationMs = track.durationMs
                )
                startMediaPlayer(reqId, track, info, resumePositionMs)
                return@launch
            }

            // 3. Online resolution
            if (!providers.isNetworkAvailable()) {
                waitingForNetworkResume = true
                _isLoading.value = false
                _error.value = "Offline — no downloaded copy found"
                return@launch
            }

            val cached = if (!forceRefresh && prefetchedTrackUid == track.uid) prefetchedStream else null
            val info = cached ?: providers.resolveStream(track, wantVideo = _videoMode.value)
            if (reqId != requestCounter.get()) return@launch

            if (info == null || !info.isValid) {
                _isLoading.value = false
                _error.value = "Could not resolve playable stream"
                return@launch
            }

            startMediaPlayer(reqId, track, info, resumePositionMs)
            if (!allowLocalBypass) prefetchUpcoming()
        }
    }

    private suspend fun startMediaPlayer(
        reqId: Long,
        track: Track,
        info: StreamInfo,
        resumePositionMs: Long
    ) = withContext(Dispatchers.Main) {
        if (reqId != requestCounter.get()) return@withContext
        val p = _player.value ?: return@withContext
        currentStream = info

        val chosenUrl = if (_videoMode.value && info.hasVideo) {
            info.videoUrl
        } else {
            info.audioUrl.ifBlank { info.videoUrl }
        }
        if (chosenUrl.isBlank()) {
            _isLoading.value = false
            _error.value = "No playable URL available"
            return@withContext
        }

        if (chosenUrl.startsWith("http://") || chosenUrl.startsWith("https://")) {
            PlaybackService.updateHttpHeaders(info.headers)
        }

        val uri = if (chosenUrl.startsWith("/")) Uri.fromFile(File(chosenUrl)) else Uri.parse(chosenUrl)
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist.ifBlank { track.source.displayName })
            .setAlbumTitle(track.album)
            .apply {
                val hdCover = ArtworkResolver.upgradeArtworkUrl(track.coverUrl)
                if (hdCover.isNotBlank()) {
                    setArtworkUri(Uri.parse(hdCover))
                }
            }
            .build()

        val isHlsStream = chosenUrl.contains(".m3u8", ignoreCase = true) ||
            chosenUrl.contains("/hls", ignoreCase = true) ||
            chosenUrl.contains("cf-hls-media.sndcdn.com", ignoreCase = true)

        val itemBuilder = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(metadata)
        if (isHlsStream) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val item = itemBuilder.build()

        p.setMediaItem(item)
        p.setPlaybackSpeed(_speed.value)
        p.prepare()
        var effectiveResume = resumePositionMs
        if (effectiveResume <= 0L && (track.category.equals("Quran", ignoreCase = true) || track.durationMs >= 180_000L)) {
            val saved = withContext(Dispatchers.IO) { runCatching { db.dao().getPlaybackPosition(track.uid) }.getOrNull() }
            if (saved != null && saved.positionMs > 10_000L && (saved.durationMs <= 0L || saved.positionMs < (saved.durationMs * 0.92).toLong())) {
                effectiveResume = saved.positionMs
            }
        }
        if (effectiveResume > 0L) {
            p.seekTo(effectiveResume)
        }
        p.play()
    }

    private fun prefetchUpcoming() {
        val next = peekNextTrack() ?: return
        if (next.uid == prefetchedTrackUid || next.source == Source.Local) return
        prefetchJob = scope.launch(Dispatchers.IO) {
            val info = providers.resolveStream(next, wantVideo = _videoMode.value)
            if (info != null && info.isValid) {
                prefetchedTrackUid = next.uid
                prefetchedStream = info
            }
        }
    }

    private fun peekNextTrack(): Track? {
        val q = _queue.value
        if (q.isNotEmpty()) return q.first()
        if (contextTracks.isEmpty()) return null
        val nextIdx = contextIndex + 1
        return when {
            nextIdx in contextTracks.indices -> contextTracks[nextIdx]
            _repeatMode.value == RepeatMode.ALL -> contextTracks.firstOrNull()
            else -> null
        }
    }

    fun togglePlayPause() {
        val p = _player.value ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun pauseFromExternal() {
        _player.value?.pause()
    }

    fun resumeFromExternal() {
        _player.value?.play()
    }

    fun stopAndDismiss() {
        resolveJob?.cancel()
        prefetchJob?.cancel()
        stallWatchdogJob?.cancel()
        _player.value?.let { p ->
            p.pause()
            p.stop()
            p.clearMediaItems()
        }
        _currentTrack.value = null
        _isPlaying.value = false
        _isLoading.value = false
        _positionMs.value = 0L
        _durationMs.value = 0L
        _loopAMs.value = null
        _loopBMs.value = null
        _error.value = null
    }

    fun seekTo(ms: Long) {
        val p = _player.value ?: return
        val clamped = ms.coerceAtLeast(0L)
        p.seekTo(clamped)
        _positionMs.value = clamped
    }

    fun setSpeed(newSpeed: Float) {
        val clamped = newSpeed.coerceIn(0.5f, 2.0f)
        _speed.value = clamped
        _player.value?.setPlaybackSpeed(clamped)
    }

    fun cycleRepeatMode() {
        _repeatMode.value = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
    }

    fun toggleShuffle() {
        _shuffle.value = !_shuffle.value
    }

    fun setVideoMode(enabled: Boolean) {
        if (_videoMode.value == enabled) return
        _videoMode.value = enabled
        val track = _currentTrack.value ?: return
        val pos = _player.value?.currentPosition?.coerceAtLeast(0L) ?: 0L
        resolveAndPlay(track, resumePositionMs = pos, forceRefresh = true, allowLocalBypass = (track.source == Source.Local))
    }

    fun playNextInList() {
        val q = _queue.value
        if (q.isNotEmpty()) {
            val next = q.first()
            _queue.value = q.drop(1)
            playTrack(next, allowLocalBypass = (next.source == Source.Local))
            return
        }
        if (contextTracks.isEmpty()) return
        val nextIdx = if (_shuffle.value && contextTracks.size > 1) {
            val offlineOnly = !providers.isNetworkAvailable()
            val pool = if (offlineOnly) {
                contextTracks.indices.filter { it != contextIndex }
            } else {
                contextTracks.indices.filter { it != contextIndex }
            }
            if (pool.isNotEmpty()) pool.random() else return
        } else {
            val candidate = contextIndex + 1
            if (candidate < contextTracks.size) candidate
            else if (_repeatMode.value == RepeatMode.ALL) 0
            else return
        }
        contextIndex = nextIdx
        val target = contextTracks[nextIdx]
        playTrack(target, contextTracks, nextIdx, allowLocalBypass = (target.source == Source.Local))
    }

    fun playPreviousInList() {
        val p = _player.value
        if (p != null && p.currentPosition > 4000L) {
            p.seekTo(0L)
            return
        }
        // Offline & general history-aware Previous: always step back through sessionHistory first
        if (!providers.isNetworkAvailable() && sessionHistory.isNotEmpty()) {
            val prev = sessionHistory.removeLast()
            resolveAndPlay(prev, resumePositionMs = 0L, forceRefresh = false, allowLocalBypass = (prev.source == Source.Local))
            return
        }
        if (contextTracks.isEmpty()) {
            if (sessionHistory.isNotEmpty()) {
                val prev = sessionHistory.removeLast()
                resolveAndPlay(prev, resumePositionMs = 0L, forceRefresh = false, allowLocalBypass = (prev.source == Source.Local))
            } else {
                p?.seekTo(0L)
            }
            return
        }
        val prevIdx = if (contextIndex - 1 >= 0) contextIndex - 1
        else if (_repeatMode.value == RepeatMode.ALL) contextTracks.lastIndex
        else 0
        contextIndex = prevIdx
        val target = contextTracks[prevIdx]
        playTrack(target, contextTracks, prevIdx, allowLocalBypass = (target.source == Source.Local))
    }

    private fun onTrackEnded() {
        if (_repeatMode.value == RepeatMode.ONE) {
            _player.value?.let {
                it.seekTo(0L)
                it.play()
            }
            return
        }
        playNextInList()
    }

    fun playNext(track: Track) {
        if (ContentFilter.isMusicTrack(track, allowLocalBypass = (track.source == Source.Local))) {
            _error.value = "MUSIC_BLOCKED"
            return
        }
        val updated = _queue.value.toMutableList()
        updated.add(0, track)
        _queue.value = updated
        _notice.value = "PLAY_NEXT"
    }

    fun addToQueue(track: Track) {
        if (ContentFilter.isMusicTrack(track, allowLocalBypass = (track.source == Source.Local))) {
            _error.value = "MUSIC_BLOCKED"
            return
        }
        _queue.value = _queue.value + track
    }

    fun removeFromQueue(index: Int): Track? {
        val q = _queue.value
        if (index in q.indices) {
            val removed = q[index]
            lastRemovedQueueItem = index to removed
            _queue.value = q.toMutableList().apply { removeAt(index) }
            return removed
        }
        return null
    }

    fun undoLastQueueRemoval() {
        val pair = lastRemovedQueueItem ?: return
        lastRemovedQueueItem = null
        val q = _queue.value.toMutableList()
        val idx = pair.first.coerceIn(0, q.size)
        q.add(idx, pair.second)
        _queue.value = q
    }

    fun moveQueueItem(from: Int, to: Int) {
        val q = _queue.value.toMutableList()
        if (from in q.indices && to in q.indices && from != to) {
            val item = q.removeAt(from)
            q.add(to, item)
            _queue.value = q
        }
    }

    fun clearQueue() {
        _queue.value = emptyList()
    }

    fun startSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _sleepRemainingSec.value = null
            return
        }
        sleepJob = scope.launch {
            var remaining = minutes * 60L
            while (remaining > 0 && isActive) {
                _sleepRemainingSec.value = remaining
                delay(1000L)
                remaining--
            }
            if (isActive) {
                _sleepRemainingSec.value = null
                _player.value?.pause()
            }
        }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        _sleepRemainingSec.value = null
    }

    fun clearError() {
        _error.value = null
    }

    fun release() {
        resolveJob?.cancel()
        prefetchJob?.cancel()
        sleepJob?.cancel()
        stallWatchdogJob?.cancel()
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.unregisterNetworkCallback(networkCallback)
        }
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }
}
