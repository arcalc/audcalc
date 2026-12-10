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
    val spatialMode by vm.settings.spatialMode.collectAsState()
    val vintageRadio by vm.settings.vintageRadioMode.collectAsState()
    val playerDesign by vm.settings.playerDesign.collectAsState()
    val loopAMs by vm.playback.loopAMs.collectAsState()
    val loopBMs by vm.playback.loopBMs.collectAsState()
    val hideVideos by vm.settings.hideVideos.collectAsState()
    val seekSkipSec by vm.settings.seekSkipSeconds.collectAsState()

    var showLyrics by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSpatialDialog by remember { mutableStateOf(false) }
    var stageGestureOverlay by remember { mutableStateOf<String?>(null) }
    val haptic = LocalHapticFeedback.current

    val activeTrack = track ?: return

    LaunchedEffect(stageGestureOverlay) {
        if (stageGestureOverlay != null) {
            delay(750L)
            stageGestureOverlay = null
        }
    }

    LaunchedEffect(activeTrack.uid) {
        vm.resetLyricsState()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = ThemeManager.parseColor(theme.bgPrimary, MaterialTheme.colorScheme.background),
            contentColor = MaterialTheme.colorScheme.onBackground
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            var totalY = 0f
                            detectVerticalDragGestures(
                                onDragStart = { totalY = 0f },
                                onDragEnd = {
                                    if (totalY > 90f) onDismiss()
                                    totalY = 0f
                                },
                                onDragCancel = { totalY = 0f }
                            ) { _, dragAmount ->
                                totalY += dragAmount
                            }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = strings.close, tint = MaterialTheme.colorScheme.onBackground)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!hideVideos) {
                            FilterChip(
                                selected = !videoMode && !vintageRadio,
                                onClick = {
                                    vm.settings.setVintageRadioMode(false)
                                    vm.playback.setVideoMode(false)
                                },
                                label = { Text(strings.audioOnly) }
                            )
                            Spacer(Modifier.width(6.dp))
                            FilterChip(
                                selected = videoMode && !vintageRadio,
                                onClick = {
                                    vm.settings.setVintageRadioMode(false)
                                    vm.playback.setVideoMode(true)
                                },
                                label = { Text(strings.videoMode) }
                            )
                        }
                        IconButton(onClick = {
                            vm.settings.setVintageRadioMode(!vintageRadio)
                            if (!vintageRadio) vm.playback.setVideoMode(false)
                        }) {
                            Icon(
                                Icons.Default.Radio,
                                contentDescription = strings.vintageRadio,
                                tint = if (vintageRadio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                            )
                        }
                        if (videoMode && !vintageRadio) {
                            IconButton(onClick = onEnterPip) {
                                Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP", tint = MaterialTheme.colorScheme.onBackground)
                            }
                        }
                    }
                    IconButton(onClick = onOpenQueue) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = strings.queueTitle, tint = MaterialTheme.colorScheme.onBackground)
                    }
                }

                Spacer(Modifier.height(12.dp))

                val coverAccent = rememberCoverAccentColor(
                    activeTrack.coverUrl,
                    MaterialTheme.colorScheme.primary,
                    theme.isDark
                )

                // 7 Selectable Now-Playing Designs Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val designLabels = listOf(
                        PlayerDesign.CLASSIC to (if (strings.isArabic) "كلاسيكي" else "Classic"),
                        PlayerDesign.RING to (if (strings.isArabic) "حلقة" else "Ring"),
                        PlayerDesign.FULL_ART to (if (strings.isArabic) "غلاف كامل" else "Full Art"),
                        PlayerDesign.RECORD to (if (strings.isArabic) "أسطوانة" else "Record"),
                        PlayerDesign.CASSETTE to (if (strings.isArabic) "كاسيت" else "Cassette"),
                        PlayerDesign.VIDEO_ART to (if (strings.isArabic) "فيديو" else "Video Art"),
                        PlayerDesign.VINTAGE_RADIO to (if (strings.isArabic) "راديو" else "Radio")
                    )
                    designLabels.forEach { (d, label) ->
                        FilterChip(
                            selected = playerDesign == d,
                            onClick = {
                                vm.setPlayerDesign(d)
                                if (d == PlayerDesign.VIDEO_ART && !hideVideos) {
                                    vm.playback.setVideoMode(true)
                                } else if (d == PlayerDesign.VINTAGE_RADIO) {
                                    vm.playback.setVideoMode(false)
                                }
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                val spinTransition = rememberInfiniteTransition(label = "discSpin")
                val discAngle by spinTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(14000, easing = LinearEasing),
                        repeatMode = AnimRepeatMode.Restart
                    ),
                    label = "discAngle"
                )
                val effectiveAngle = if (isPlaying) discAngle else 0f
                val isVintageActive = vintageRadio || playerDesign == PlayerDesign.VINTAGE_RADIO

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(activeTrack.uid, isVintageActive) {
                            if (!isVintageActive) {
                                var totalX = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { totalX = 0f },
                                    onDragCancel = { totalX = 0f },
                                    onDragEnd = {
                                        if (totalX < -90f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            vm.playback.playNextInList()
                                        } else if (totalX > 90f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            vm.playback.playPreviousInList()
                                        }
                                        totalX = 0f
                                    }
                                ) { _, dragAmount ->
                                    totalX += dragAmount
                                }
                            }
                        }
                        .pointerInput(activeTrack.uid) {
                            detectTapGestures(
                                onDoubleTap = { offset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val curPos = vm.playback.positionMs.value
                                    val curDur = vm.playback.durationMs.value
                                    val curPlaying = vm.playback.isPlaying.value
                                    val skipMs = seekSkipSec * 1000L
                                    when {
                                        offset.x < w * 0.33f -> {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.playback.seekTo((curPos - skipMs).coerceAtLeast(0L))
                                            stageGestureOverlay = "-${seekSkipSec}s"
                                        }
                                        offset.x > w * 0.67f -> {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val maxDur = if (curDur > 0L) curDur else Long.MAX_VALUE
                                            vm.playback.seekTo((curPos + skipMs).coerceAtMost(maxDur))
                                            stageGestureOverlay = "+${seekSkipSec}s"
                                        }
                                        else -> {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.playback.togglePlayPause()
                                            stageGestureOverlay = if (curPlaying) "II" else "▶"
                                        }
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                if (vintageRadio || playerDesign == PlayerDesign.VINTAGE_RADIO) {
                    VintageRadioCabinet(
                        track = activeTrack,
                        isPlaying = isPlaying,
                        posMs = pos,
                        durMs = dur,
                        onSeek = { vm.playback.seekTo(it) },
                        onTogglePlay = { vm.playback.togglePlayPause() }
                    )
                } else if ((videoMode || playerDesign == PlayerDesign.VIDEO_ART) && player != null && !hideVideos) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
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
                    when (playerDesign) {
                        PlayerDesign.RING -> {
                            val progress = (pos.toFloat() / dur.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                            Box(modifier = Modifier.size(256.dp), contentAlignment = Alignment.Center) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val stroke = 8.dp.toPx()
                                    drawArc(
                                        color = coverAccent.copy(alpha = 0.2f),
                                        startAngle = 0f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                                    )
                                    drawArc(
                                        color = coverAccent,
                                        startAngle = -90f,
                                        sweepAngle = 360f * progress,
                                        useCenter = false,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                                    )
                                }
                                Surface(
                                    modifier = Modifier.size(218.dp),
                                    shape = CircleShape,
                                    shadowElevation = 6.dp
                                ) {
                                    if (activeTrack.coverUrl.isNotBlank()) {
                                        HighResCoverImage(
                                            url = activeTrack.coverUrl,
                                            contentDescription = activeTrack.title,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(Modifier.fillMaxSize().background(coverAccent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.GraphicEq, null, Modifier.size(64.dp), tint = coverAccent)
                                        }
                                    }
                                }
                            }
                        }
                        PlayerDesign.FULL_ART -> {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(310.dp),
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(1.5.dp, coverAccent.copy(alpha = 0.5f)),
                                shadowElevation = 10.dp
                            ) {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
                                    if (activeTrack.coverUrl.isNotBlank()) {
                                        HighResCoverImage(
                                            url = activeTrack.coverUrl,
                                            contentDescription = activeTrack.title,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Default.GraphicEq, null, Modifier.size(84.dp).align(Alignment.Center), tint = coverAccent)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Brush.verticalGradient(listOf(Color.Transparent, coverAccent.copy(alpha = 0.32f))))
                                    )
                                }
                            }
                        }
                        PlayerDesign.RECORD -> {
                            Box(
                                modifier = Modifier
                                    .size(252.dp)
                                    .rotate(effectiveAngle)
                                    .clip(CircleShape)
                                    .background(Color(0xFF151518)),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    listOf(0.88f, 0.75f, 0.62f).forEach { r ->
                                        drawCircle(
                                            color = Color.White.copy(alpha = 0.08f),
                                            radius = size.minDimension * 0.5f * r,
                                            style = Stroke(width = 1.5f)
                                        )
                                    }
                                }
                                Surface(modifier = Modifier.size(112.dp), shape = CircleShape) {
                                    if (activeTrack.coverUrl.isNotBlank()) {
                                        HighResCoverImage(
                                            url = activeTrack.coverUrl,
                                            contentDescription = activeTrack.title,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(Modifier.fillMaxSize().background(coverAccent), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Album, null, Modifier.size(44.dp), tint = Color.White)
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.background)
                                )
                            }
                        }
                        PlayerDesign.CASSETTE -> {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(206.dp),
                                shape = RoundedCornerShape(18.dp),
                                color = Color(0xFF1E2026),
                                border = BorderStroke(2.dp, coverAccent.copy(alpha = 0.78f)),
                                shadowElevation = 8.dp
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(14.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Surface(
                                        color = coverAccent.copy(alpha = 0.22f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (activeTrack.coverUrl.isNotBlank()) {
                                                HighResCoverImage(
                                                    url = activeTrack.coverUrl,
                                                    contentDescription = activeTrack.title,
                                                    modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                                                )
                                                Spacer(Modifier.width(8.dp))
                                            }
                                            Text(
                                                text = activeTrack.title,
                                                color = Color.White,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    Surface(
                                        color = Color(0xFF0E1014),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            repeat(2) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(52.dp)
                                                        .rotate(effectiveAngle)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFF1F242D)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                                        drawCircle(color = coverAccent, radius = size.minDimension * 0.42f, style = Stroke(width = 3f))
                                                        for (spoke in 0 until 6) {
                                                            val rad = Math.toRadians((spoke * 60).toDouble())
                                                            val r1 = size.minDimension * 0.16f
                                                            val r2 = size.minDimension * 0.38f
                                                            drawLine(
                                                                color = Color.White.copy(alpha = 0.85f),
                                                                start = Offset(center.x + (kotlin.math.cos(rad) * r1).toFloat(), center.y + (kotlin.math.sin(rad) * r1).toFloat()),
                                                                end = Offset(center.x + (kotlin.math.cos(rad) * r2).toFloat(), center.y + (kotlin.math.sin(rad) * r2).toFloat()),
                                                                strokeWidth = 2.5f
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Text(
                                        text = "AUDCALC C-90 • ${formatTimeMs(pos)} / ${formatTimeMs(dur)}",
                                        color = Color(0xFFCBD5E1),
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                        else -> {
                            // CLASSIC & fallback
                            Surface(
                                modifier = Modifier.size(250.dp),
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, coverAccent.copy(alpha = 0.55f)),
                                shadowElevation = 6.dp
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (activeTrack.coverUrl.isNotBlank()) {
                                        HighResCoverImage(
                                            url = activeTrack.coverUrl,
                                            contentDescription = activeTrack.title,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(Color.Transparent, coverAccent.copy(alpha = 0.25f))
                                                    )
                                                )
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.GraphicEq,
                                            contentDescription = null,
                                            modifier = Modifier.size(72.dp),
                                            tint = coverAccent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = stageGestureOverlay != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Text(
                            text = stageGestureOverlay.orEmpty(),
                            color = Color.White,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                        )
                    }
                }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = activeTrack.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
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

                Spacer(Modifier.height(8.dp))

                if (!vintageRadio) {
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
                        Text(formatTimeMs(pos), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatTimeMs(dur), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                            Icon(Icons.Default.SkipPrevious, contentDescription = null, modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onBackground)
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
                            Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onBackground)
                        }
                        IconButton(onClick = { vm.playback.cycleRepeatMode() }) {
                            Icon(
                                imageVector = if (repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                contentDescription = null,
                                tint = if (repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Balanced 5-icon quick-action bar (fits 100% inside screen width without clipping)
                val isFav = favUids.contains(activeTrack.uid)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        val allStyles = PlayerDesign.entries
                        val next = allStyles[(allStyles.indexOf(playerDesign) + 1) % allStyles.size]
                        vm.settings.setPlayerDesign(next)
                    }) {
                        Icon(Icons.Default.Style, contentDescription = strings.playerDesign, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onOpenQueue) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = strings.queueTitle, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onOpenEq) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = strings.equalizer,
                            tint = if (spatialMode != SpatialMode.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = {
                        showLyrics = !showLyrics
                        if (showLyrics && lyricsRaw.isBlank()) vm.loadLyricsForCurrentTrack()
                    }) {
                        Icon(
                            Icons.Default.Subtitles,
                            contentDescription = strings.lyrics,
                            tint = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { vm.toggleFavorite(activeTrack) }) {
                        Icon(
                            if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (isFav) strings.removeFromFavorites else strings.addToFavorites,
                            tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Compact pill row: 3D Sound / Speed / A-B Loop / Sleep Timer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = { showSpatialDialog = true },
                        label = {
                            val label = when (spatialMode) {
                                SpatialMode.OFF -> strings.spatialOff
                                SpatialMode.SURROUND -> strings.spatialSurround
                                SpatialMode.EIGHT_D -> strings.spatial8D
                            }
                            Text("${strings.spatialSound}: $label", maxLines = 1)
                        },
                        leadingIcon = { Icon(Icons.Default.SurroundSound, null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { showSpeedDialog = true },
                        label = { Text("${speed}x", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Default.Speed, null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = {
                            when {
                                loopAMs == null -> vm.playback.setLoopA()
                                loopBMs == null -> vm.playback.setLoopB()
                                else -> vm.playback.clearLoopAB()
                            }
                        },
                        label = {
                            val abText = when {
                                loopAMs == null -> strings.abLoop
                                loopBMs == null -> "A=${formatTimeMs(loopAMs!!)} → B"
                                else -> "A-B ${formatTimeMs(loopAMs!!)}-${formatTimeMs(loopBMs!!)} ✕"
                            }
                            Text(abText, maxLines = 1)
                        },
                        leadingIcon = { Icon(Icons.Default.Repeat, null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { showSleepDialog = true },
                        label = {
                            Text(
                                if (sleepSec != null) "${(sleepSec!! / 60) + 1}m"
                                else strings.sleepTimer,
                                maxLines = 1
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Bedtime, null, modifier = Modifier.size(16.dp)) }
                    )
                }

                if (showLyrics) {
                    Spacer(Modifier.height(12.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(strings.lyrics, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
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
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { vm.playback.seekTo(line.timeMs) }
                                            .padding(vertical = 4.dp)
                                    )
                                }
                            } else if (lyricsRaw.isNotBlank()) {
                                Text(lyricsRaw, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            } else {
                                Text(strings.noResults, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpatialDialog) {
        AlertDialog(
            onDismissRequest = { showSpatialDialog = false },
            title = { Text(strings.spatialSound) },
            text = {
                Column {
                    listOf(
                        SpatialMode.OFF to strings.spatialOff,
                        SpatialMode.SURROUND to strings.spatialSurround,
                        SpatialMode.EIGHT_D to strings.spatial8D
                    ).forEach { (mode, label) ->
                        TextButton(
                            onClick = {
                                vm.setSpatialMode(mode)
                                showSpatialDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label, fontWeight = if (mode == spatialMode) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpatialDialog = false }) { Text(strings.close) }
            }
        )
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
private fun VintageRadioCabinet(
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
