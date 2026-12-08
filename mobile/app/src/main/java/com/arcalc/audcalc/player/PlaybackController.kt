package com.arcalc.audcalc.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.arcalc.audcalc.data.AppDatabase
import com.arcalc.audcalc.data.HistoryEntity
import com.arcalc.audcalc.model.RepeatMode
import com.arcalc.audcalc.model.StreamInfo
import com.arcalc.audcalc.model.Track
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

    private var contextTracks: List<Track> = emptyList()
    private var contextIndex: Int = -1
    private var currentStream: StreamInfo? = null
    private var retryRefreshCount = 0

    private val requestCounter = AtomicLong(0L)
    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var sleepJob: Job? = null
    private var prefetchedTrackUid: String? = null
    private var prefetchedStream: StreamInfo? = null

    init {
        connectController()
        startPositionTicker()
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
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> _isLoading.value = true
                        Player.STATE_READY -> {
                            _isLoading.value = false
                            val dur = mc.duration
                            if (dur > 0L) _durationMs.value = dur
                        }
                        Player.STATE_ENDED -> onTrackEnded()
                        Player.STATE_IDLE -> _isLoading.value = false
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    val track = _currentTrack.value
                    if (track != null && retryRefreshCount < 1) {
                        retryRefreshCount++
                        val resumePos = mc.currentPosition.coerceAtLeast(0L)
                        resolveAndPlay(track, resumePositionMs = resumePos, forceRefresh = true)
                    } else {
                        _isLoading.value = false
                        _error.value = error.localizedMessage ?: "Playback error"
                    }
                }
            })
        }, ContextCompat.getMainExecutor(context))
    }

    private fun startPositionTicker() {
        scope.launch {
            while (isActive) {
                val p = _player.value
                if (p != null) {
                    _positionMs.value = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration
                    if (dur > 0L) _durationMs.value = dur
                }
                delay(450L)
            }
        }
    }

    fun playTrack(track: Track, contextList: List<Track>? = null, startIndex: Int = -1) {
        if (ContentFilter.isBlockedTrack(track)) {
            _error.value = "MUSIC_BLOCKED"
            return
        }
        if (contextList != null) {
            contextTracks = contextList.filterNot { ContentFilter.isBlockedTrack(it) }
            contextIndex = if (startIndex >= 0 && startIndex < contextTracks.size) {
                startIndex
            } else {
                contextTracks.indexOfFirst { it.uid == track.uid }
            }
        }
        retryRefreshCount = 0
        resolveAndPlay(track, resumePositionMs = 0L, forceRefresh = false)
    }

    private fun resolveAndPlay(track: Track, resumePositionMs: Long, forceRefresh: Boolean) {
        val reqId = requestCounter.incrementAndGet()
        resolveJob?.cancel()
        prefetchJob?.cancel()

        // Immediately stop existing playback so user never needs to hit Stop first
        _player.value?.let { p ->
            p.pause()
            p.stop()
            p.clearMediaItems()
        }

        _currentTrack.value = track
        _isLoading.value = true
        _error.value = null
        if (resumePositionMs == 0L) {
            _positionMs.value = 0L
            _durationMs.value = track.durationMs
        }

        resolveJob = scope.launch {
            runCatching {
                db.dao().insertHistory(
                    HistoryEntity(
                        uid = track.uid,
                        trackJson = track.toJson().toString(),
                        playedAt = System.currentTimeMillis()
                    )
                )
            }

            // Check offline downloaded file first
            val localPath = withContext(Dispatchers.IO) {
                db.dao().getDownloadedFile(track.uid)
            }
            if (reqId != requestCounter.get()) return@launch

            if (!localPath.isNullOrBlank() && File(localPath).exists()) {
                val uri = Uri.fromFile(File(localPath))
                val info = StreamInfo(
                    videoUrl = if (localPath.endsWith(".mp4", true)) uri.toString() else "",
                    audioUrl = uri.toString(),
                    durationMs = track.durationMs
                )
                startMediaPlayer(reqId, track, info, resumePositionMs)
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
            prefetchUpcoming()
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

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist.ifBlank { track.source.displayName })
            .setAlbumTitle(track.album)
            .apply {
                if (track.coverUrl.isNotBlank()) {
                    setArtworkUri(Uri.parse(track.coverUrl))
                }
            }
            .build()

        val item = MediaItem.Builder()
            .setUri(chosenUrl)
            .setMediaMetadata(metadata)
            .build()

        p.setMediaItem(item)
        p.setPlaybackSpeed(_speed.value)
        p.prepare()
        if (resumePositionMs > 0L) {
            p.seekTo(resumePositionMs)
        }
        p.play()
    }

    private fun prefetchUpcoming() {
        val next = peekNextTrack() ?: return
        if (next.uid == prefetchedTrackUid) return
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
        resolveAndPlay(track, resumePositionMs = pos, forceRefresh = true)
    }

    fun playNextInList() {
        val q = _queue.value
        if (q.isNotEmpty()) {
            val next = q.first()
            _queue.value = q.drop(1)
            playTrack(next)
            return
        }
        if (contextTracks.isEmpty()) return
        val nextIdx = if (_shuffle.value && contextTracks.size > 1) {
            (contextTracks.indices.filter { it != contextIndex }).random()
        } else {
            val candidate = contextIndex + 1
            if (candidate < contextTracks.size) candidate
            else if (_repeatMode.value == RepeatMode.ALL) 0
            else return
        }
        contextIndex = nextIdx
        playTrack(contextTracks[nextIdx], contextTracks, nextIdx)
    }

    fun playPreviousInList() {
        val p = _player.value
        if (p != null && p.currentPosition > 4000L) {
            p.seekTo(0L)
            return
        }
        if (contextTracks.isEmpty()) {
            p?.seekTo(0L)
            return
        }
        val prevIdx = if (contextIndex - 1 >= 0) contextIndex - 1
        else if (_repeatMode.value == RepeatMode.ALL) contextTracks.lastIndex
        else 0
        contextIndex = prevIdx
        playTrack(contextTracks[prevIdx], contextTracks, prevIdx)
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
        if (ContentFilter.isBlockedTrack(track)) {
            _error.value = "MUSIC_BLOCKED"
            return
        }
        val updated = _queue.value.toMutableList()
        updated.add(0, track)
        _queue.value = updated
    }

    fun addToQueue(track: Track) {
        if (ContentFilter.isBlockedTrack(track)) {
            _error.value = "MUSIC_BLOCKED"
            return
        }
        _queue.value = _queue.value + track
    }

    fun removeFromQueue(index: Int) {
        val q = _queue.value
        if (index in q.indices) {
            _queue.value = q.toMutableList().apply { removeAt(index) }
        }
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
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }
}
