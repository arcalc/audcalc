package com.arcalc.audcalc.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.arcalc.audcalc.model.RepeatMode
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.player.EqAudioEngine
import com.arcalc.audcalc.theme.ThemeManager

fun formatTimeMs(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
fun TrackItemCard(
    track: Track,
    isPlaying: Boolean,
    isFavorite: Boolean,
    strings: AppStrings,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSaveToPlaylist: () -> Unit,
    onDownloadFormat: (String) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var downloadDialog by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clickable { onPlay() },
        colors = CardDefaults.cardColors(
            containerColor = if (isPlaying) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (track.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = track.coverUrl,
                        contentDescription = track.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = if (track.hasVideo) Icons.Default.Videocam else Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = track.source.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = buildString {
                            if (track.artist.isNotBlank()) append(track.artist)
                            if (track.durationMs > 0L || track.isLive) {
                                if (isNotEmpty()) append(" • ")
                                append(track.durationText())
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isFavorite) strings.removeFromFavorites else strings.addToFavorites,
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = null)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(strings.playNow) },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                        onClick = {
                            menuExpanded = false
                            onPlay()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.playNext) },
                        leadingIcon = { Icon(Icons.Default.PlaylistPlay, null) },
                        onClick = {
                            menuExpanded = false
                            onPlayNext()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.addToQueue) },
                        leadingIcon = { Icon(Icons.Default.AddToQueue, null) },
                        onClick = {
                            menuExpanded = false
                            onAddToQueue()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.saveToPlaylist) },
                        leadingIcon = { Icon(Icons.Default.PlaylistAdd, null) },
                        onClick = {
                            menuExpanded = false
                            onSaveToPlaylist()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.download) },
                        leadingIcon = { Icon(Icons.Default.Download, null) },
                        onClick = {
                            menuExpanded = false
                            downloadDialog = true
                        }
                    )
                }
            }
        }
    }

    if (downloadDialog) {
        val formats = listOf("m4a", "mp3", "opus", "flac", "mp4")
        AlertDialog(
            onDismissRequest = { downloadDialog = false },
            title = { Text(strings.download) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    formats.forEach { fmt ->
                        OutlinedButton(
                            onClick = {
                                downloadDialog = false
                                onDownloadFormat(fmt)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(fmt.uppercase())
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { downloadDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
fun MiniPlayerBar(
    track: Track,
    isPlaying: Boolean,
    isLoading: Boolean,
    positionMs: Long,
    durationMs: Long,
    queueCount: Int,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenQueue: () -> Unit
) {
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenNowPlaying() }
    ) {
        Column {
            val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    if (track.coverUrl.isNotBlank()) {
                        AsyncImage(
                            model = track.coverUrl,
                            contentDescription = track.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist.ifBlank { track.source.displayName },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = onTogglePlay) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = null
                        )
                    }
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = null)
                }
                BadgedBox(
                    badge = {
                        if (queueCount > 0) {
                            Badge { Text(queueCount.toString()) }
                        }
                    }
                ) {
                    IconButton(onClick = onOpenQueue) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null)
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun NowPlayingDialog(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onEnterPip: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEq: () -> Unit,
    onDismiss: () -> Unit
) {
    val track by vm.playback.currentTrack.collectAsState()
    val isPlaying by vm.playback.isPlaying.collectAsState()
    val isLoading by vm.playback.isLoading.collectAsState()
    val pos by vm.playback.positionMs.collectAsState()
    val dur by vm.playback.durationMs.collectAsState()
    val speed by vm.playback.speed.collectAsState()
    val repeatMode by vm.playback.repeatMode.collectAsState()
    val shuffle by vm.playback.shuffle.collectAsState()
    val videoMode by vm.playback.videoMode.collectAsState()
    val sleepSec by vm.playback.sleepRemainingSec.collectAsState()
    val player by vm.playback.player.collectAsState()
    val favUids by vm.favoriteUids.collectAsState()
    val lyricsLines by vm.lyricsLines.collectAsState()
    val lyricsRaw by vm.lyricsRawText.collectAsState()
    val lyricsLoading by vm.lyricsLoading.collectAsState()
    val theme by vm.activeTheme.collectAsState()

    var showLyrics by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }

    val activeTrack = track ?: return

    LaunchedEffect(activeTrack.uid) {
        vm.resetLyricsState()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = ThemeManager.parseColor(theme.bgPrimary, MaterialTheme.colorScheme.background)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = strings.close)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = !videoMode,
                            onClick = { vm.playback.setVideoMode(false) },
                            label = { Text(strings.audioOnly) }
                        )
                        Spacer(Modifier.width(6.dp))
                        FilterChip(
                            selected = videoMode,
                            onClick = { vm.playback.setVideoMode(true) },
                            label = { Text(strings.videoMode) }
                        )
                        if (videoMode) {
                            IconButton(onClick = onEnterPip) {
                                Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP")
                            }
                        }
                    }
                    IconButton(onClick = onOpenQueue) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = strings.queueTitle)
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (videoMode && player != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    useController = false
                                    this.player = player
                                }
                            },
                            update = { view ->
                                if (view.player !== player) view.player = player
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(250.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (activeTrack.coverUrl.isNotBlank()) {
                            AsyncImage(
                                model = activeTrack.coverUrl,
                                contentDescription = activeTrack.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                Icons.Default.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(72.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    text = activeTrack.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = activeTrack.artist.ifBlank { activeTrack.source.displayName },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(16.dp))

                val safeDur = dur.coerceAtLeast(1L)
                Slider(
                    value = (pos.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { frac -> vm.playback.seekTo((frac * safeDur).toLong()) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatTimeMs(pos), style = MaterialTheme.typography.labelSmall)
                    Text(formatTimeMs(dur), style = MaterialTheme.typography.labelSmall)
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { vm.playback.toggleShuffle() }) {
                        Icon(
                            Icons.Default.Shuffle,
                            contentDescription = null,
                            tint = if (shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { vm.playback.playPreviousInList() }) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = null, modifier = Modifier.size(34.dp))
                    }
                    FilledIconButton(
                        onClick = { vm.playback.togglePlayPause() },
                        modifier = Modifier.size(62.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    IconButton(onClick = { vm.playback.playNextInList() }) {
                        Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(34.dp))
                    }
                    IconButton(onClick = { vm.playback.cycleRepeatMode() }) {
                        Icon(
                            imageVector = if (repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            contentDescription = null,
                            tint = if (repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isFav = favUids.contains(activeTrack.uid)
                    AssistChip(
                        onClick = { vm.toggleFavorite(activeTrack) },
                        label = { Text(if (isFav) strings.removeFromFavorites else strings.addToFavorites) },
                        leadingIcon = {
                            Icon(
                                if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                    AssistChip(
                        onClick = { showSpeedDialog = true },
                        label = { Text("${strings.speed}: ${speed}x") },
                        leadingIcon = { Icon(Icons.Default.Speed, null, modifier = Modifier.size(18.dp)) }
                    )
                    AssistChip(
                        onClick = { showSleepDialog = true },
                        label = {
                            Text(
                                if (sleepSec != null) "${strings.sleepTimer}: ${(sleepSec!! / 60) + 1}m"
                                else strings.sleepTimer
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Bedtime, null, modifier = Modifier.size(18.dp)) }
                    )
                    AssistChip(
                        onClick = onOpenEq,
                        label = { Text(strings.equalizer) },
                        leadingIcon = { Icon(Icons.Default.Tune, null, modifier = Modifier.size(18.dp)) }
                    )
                    AssistChip(
                        onClick = {
                            showLyrics = !showLyrics
                            if (showLyrics && lyricsRaw.isBlank()) vm.loadLyricsForCurrentTrack()
                        },
                        label = { Text(strings.lyrics) },
                        leadingIcon = { Icon(Icons.Default.Subtitles, null, modifier = Modifier.size(18.dp)) }
                    )
                }

                if (showLyrics) {
                    Spacer(Modifier.height(12.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(strings.lyrics, fontWeight = FontWeight.Bold)
                                TextButton(onClick = { vm.loadLyricsForCurrentTrack() }) {
                                    Text(strings.loadLyrics)
                                }
                            }
                            if (lyricsLoading) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            } else if (lyricsLines.isNotEmpty()) {
                                lyricsLines.forEachIndexed { idx, line ->
                                    val nextTime = lyricsLines.getOrNull(idx + 1)?.timeMs ?: Long.MAX_VALUE
                                    val active = pos in line.timeMs until nextTime
                                    Text(
                                        text = line.text,
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { vm.playback.seekTo(line.timeMs) }
                                            .padding(vertical = 4.dp)
                                    )
                                }
                            } else if (lyricsRaw.isNotBlank()) {
                                Text(lyricsRaw, style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text(strings.noResults, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpeedDialog) {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text(strings.speed) },
            text = {
                Column {
                    speeds.forEach { sp ->
                        TextButton(
                            onClick = {
                                vm.playback.setSpeed(sp)
                                showSpeedDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${sp}x", fontWeight = if (sp == speed) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedDialog = false }) { Text(strings.close) }
            }
        )
    }

    if (showSleepDialog) {
        val options = listOf(0, 15, 30, 45, 60, 90)
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = { Text(strings.sleepTimer) },
            text = {
                Column {
                    options.forEach { mins ->
                        TextButton(
                            onClick = {
                                if (mins == 0) vm.playback.cancelSleepTimer()
                                else vm.playback.startSleepTimer(mins)
                                showSleepDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (mins == 0) strings.reset else "$mins min")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepDialog = false }) { Text(strings.close) }
            }
        )
    }
}

@Composable
fun QueueDialog(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onDismiss: () -> Unit
) {
    val queue by vm.playback.queue.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.queueTitle)
                if (queue.isNotEmpty()) {
                    TextButton(onClick = { vm.playback.clearQueue() }) {
                        Text(strings.clearQueue)
                    }
                }
            }
        },
        text = {
            if (queue.isEmpty()) {
                Text(strings.noResults)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    itemsIndexed(queue) { index, track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    vm.playback.removeFromQueue(index)
                                    vm.playback.playTrack(track)
                                    onDismiss()
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    track.artist.ifBlank { track.source.displayName },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            if (index > 0) {
                                IconButton(onClick = { vm.playback.moveQueueItem(index, index - 1) }) {
                                    Icon(Icons.Default.KeyboardArrowUp, null)
                                }
                            }
                            if (index < queue.lastIndex) {
                                IconButton(onClick = { vm.playback.moveQueueItem(index, index + 1) }) {
                                    Icon(Icons.Default.KeyboardArrowDown, null)
                                }
                            }
                            IconButton(onClick = { vm.playback.removeFromQueue(index) }) {
                                Icon(Icons.Default.Close, null)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.close) }
        }
    )
}

@Composable
fun EqualizerDialog(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onDismiss: () -> Unit
) {
    val preset by vm.settings.eqPreset.collectAsState()
    val gains by vm.settings.eqGains.collectAsState()
    val preamp by vm.settings.eqPreamp.collectAsState()
    val labels = listOf("32Hz", "64Hz", "125Hz", "250Hz", "500Hz", "1kHz", "2kHz", "4kHz", "8kHz", "16kHz")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.equalizer)
                TextButton(onClick = { vm.resetEq() }) { Text(strings.reset) }
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EqPresets.presets.keys.forEach { name ->
                        FilterChip(
                            selected = preset == name,
                            onClick = { vm.applyEqPreset(name) },
                            label = { Text(name) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("${strings.preamp}: ${"%.1f".format(preamp)} dB", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = preamp.toFloat(),
                    onValueChange = { vm.updatePreamp(it.toDouble()) },
                    valueRange = -12f..12f
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                EqAudioEngine.bandFrequenciesHz.indices.forEach { idx ->
                    val g = gains.getOrElse(idx) { 0.0 }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            labels[idx],
                            modifier = Modifier.width(54.dp),
                            style = MaterialTheme.typography.labelSmall
                        )
                        Slider(
                            value = g.toFloat(),
                            onValueChange = { vm.updateEqBand(idx, it.toDouble()) },
                            valueRange = -12f..12f,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${"%.1f".format(g)}",
                            modifier = Modifier.width(38.dp),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.close) }
        }
    )
}
