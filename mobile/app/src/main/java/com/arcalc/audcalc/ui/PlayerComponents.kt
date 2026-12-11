package com.arcalc.audcalc.ui

import android.content.Context
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import kotlin.math.abs
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import androidx.compose.ui.graphics.FilterQuality
import com.arcalc.audcalc.providers.ArtworkResolver
import com.arcalc.audcalc.data.PlayerDesign
import com.arcalc.audcalc.data.SpatialMode
import com.arcalc.audcalc.model.RepeatMode
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.player.EqAudioEngine
import com.arcalc.audcalc.theme.ThemeManager

@Composable
fun HighResCoverImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val chain = remember(url) { ArtworkResolver.getArtworkFallbackChain(url) }
    var fallbackIdx by remember(url) { mutableIntStateOf(0) }
    val activeUrl = chain.getOrNull(fallbackIdx).orEmpty()

    if (activeUrl.isNotBlank()) {
        val request = remember(activeUrl) {
            ImageRequest.Builder(context)
                .data(activeUrl)
                .size(Size.ORIGINAL)
                .allowHardware(false)
                .crossfade(true)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            filterQuality = FilterQuality.High,
            onError = {
                if (fallbackIdx < chain.lastIndex) {
                    fallbackIdx++
                }
            }
        )
    }
}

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
    val haptic = LocalHapticFeedback.current
    val swipeState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onPlayNext()
            }
            false
        }
    )

    SwipeToDismissBox(
        state = swipeState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.PlaylistPlay,
                        contentDescription = strings.playNext,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = strings.playNext,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    ) {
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
                    HighResCoverImage(
                        url = track.coverUrl,
                        contentDescription = track.title,
                        modifier = Modifier.fillMaxSize()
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
                    Icon(Icons.Default.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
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
    onPrevious: () -> Unit = {},
    onDismissStop: () -> Unit = {},
    onOpenNowPlaying: () -> Unit,
    onOpenQueue: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = (dragX * 0.45f).coerceIn(-120f, 120f)
                translationY = (dragY * 0.45f).coerceIn(-80f, 80f)
            }
            .pointerInput(track.uid) {
                detectDragGestures(
                    onDragStart = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragCancel = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragEnd = {
                        when {
                            dragY < -65f && abs(dragY) > abs(dragX) -> {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenNowPlaying()
                            }
                            dragY > 65f && abs(dragY) > abs(dragX) -> {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onDismissStop()
                            }
                            dragX < -90f && abs(dragX) >= abs(dragY) -> {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onNext()
                            }
                            dragX > 90f && abs(dragX) >= abs(dragY) -> {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onPrevious()
                            }
                        }
                        dragX = 0f
                        dragY = 0f
                    }
                ) { change, dragAmount ->
                    change.consume()
                    dragX += dragAmount.x
                    dragY += dragAmount.y
                }
            }
            .clickable { onOpenNowPlaying() }
    ) {
        Column {
            val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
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
                        HighResCoverImage(
                            url = track.coverUrl,
                            contentDescription = track.title,
                            modifier = Modifier.fillMaxSize()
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
                        color = MaterialTheme.colorScheme.onSurface,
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
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                }
                BadgedBox(
                    badge = {
                        if (queueCount > 0) {
                            Badge { Text(queueCount.toString()) }
                        }
                    }
                ) {
                    IconButton(onClick = onOpenQueue) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
fun rememberCoverAccentColor(coverUrl: String, fallback: Color, isDark: Boolean): Color {
    val context = LocalContext.current
    var accent by remember(coverUrl, fallback) { mutableStateOf(fallback) }
    LaunchedEffect(coverUrl) {
        if (coverUrl.isBlank()) {
            accent = fallback
            return@LaunchedEffect
        }
        val extracted = runCatching {
            val loader = ImageLoader(context)
            val req = ImageRequest.Builder(context).data(ArtworkResolver.upgradeArtworkUrl(coverUrl)).size(Size.ORIGINAL).allowHardware(false).build()
            val res = loader.execute(req)
            val bmp = (res as? SuccessResult)?.drawable?.toBitmap() ?: return@runCatching null
            val palette = Palette.from(bmp).generate()
            val rgb = if (isDark) {
                palette.getLightVibrantColor(palette.getVibrantColor(fallback.toArgb()))
            } else {
                palette.getDarkVibrantColor(palette.getVibrantColor(fallback.toArgb()))
            }
            val c = Color(rgb)
            // Contrast protection against Light/Dark background
            if (isDark && c.luminance() < 0.25f) fallback
            else if (!isDark && c.luminance() > 0.65f) fallback
            else c
        }.getOrNull()
        accent = extracted ?: fallback
    }
    return accent
}

@Composable
fun VintageRadioCabinet(
    track: Track,
    isPlaying: Boolean,
    posMs: Long,
    durMs: Long,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit
) {
    val context = LocalContext.current
    val audioMgr = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val maxVol = remember { (audioMgr?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1) }
    var volFrac by remember {
        mutableFloatStateOf((audioMgr?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7).toFloat() / maxVol.toFloat())
    }
    val safeDur = durMs.coerceAtLeast(1L)
    val frac = (posMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF3E2723),
        border = BorderStroke(3.dp, Color(0xFFD4AF37)),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Glass artwork window
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF1A120E),
                border = BorderStroke(2.dp, Color(0xFFB8942E))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (track.coverUrl.isNotBlank()) {
                        HighResCoverImage(
                            url = track.coverUrl,
                            contentDescription = track.title,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Default.Radio,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = Color(0xFFD4AF37)
                        )
                    }
                }
            }

            // Illuminated frequency dial with moving needle
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFFBF3D5),
                border = BorderStroke(1.5.dp, Color(0xFF8D6E63))
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        listOf("88", "92", "96", "100", "104", "108 MHz").forEach { freq ->
                            Text(freq, style = MaterialTheme.typography.labelSmall, color = Color(0xFF4E342E), fontFamily = FontFamily.Monospace)
                        }
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(20.dp)
                    ) {
                        val needleX = size.width * frac
                        drawLine(
                            color = Color(0xFF8D6E63),
                            start = Offset(0f, size.height / 2f),
                            end = Offset(size.width, size.height / 2f),
                            strokeWidth = 2f
                        )
                        drawLine(
                            color = Color(0xFFB71C1C),
                            start = Offset(needleX, 0f),
                            end = Offset(needleX, size.height),
                            strokeWidth = 5f
                        )
                    }
                    Slider(
                        value = frac,
                        onValueChange = { onSeek((it * safeDur).toLong()) }
                    )
                }
            }

            // Two rotary knobs: Play/Pause + Volume
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .clickable { onTogglePlay() },
                        shape = CircleShape,
                        color = Color(0xFFD4AF37),
                        border = BorderStroke(3.dp, Color(0xFF2B1B12))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color(0xFF2B1B12),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("POWER / PLAY", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBF3D5))
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(150.dp)
                ) {
                    Slider(
                        value = volFrac,
                        onValueChange = { f ->
                            volFrac = f
                            val target = (f * maxVol).toInt().coerceIn(0, maxVol)
                            audioMgr?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                        }
                    )
                    Text("VOLUME ${(volFrac * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBF3D5))
                }
            }
        }
    }
}

@Composable
fun QueueDialog(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onQueueItemRemovedWithUndo: () -> Unit,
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
                    itemsIndexed(queue, key = { idx, t -> "${t.uid}_$idx" }) { index, track ->
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    vm.playback.removeFromQueue(index)
                                    onQueueItemRemovedWithUndo()
                                    true
                                } else {
                                    false
                                }
                            }
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = false,
                            enableDismissFromEndToStart = true,
                            backgroundContent = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.errorContainer)
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface)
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
                                IconButton(onClick = {
                                    vm.playback.removeFromQueue(index)
                                    onQueueItemRemovedWithUndo()
                                }) {
                                    Icon(Icons.Default.Close, null)
                                }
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
