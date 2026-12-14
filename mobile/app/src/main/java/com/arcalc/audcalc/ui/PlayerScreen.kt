package com.arcalc.audcalc.ui

import android.content.Intent
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.arcalc.audcalc.data.PlayerDesign
import com.arcalc.audcalc.data.SpatialMode
import com.arcalc.audcalc.model.NatureSoundType
import com.arcalc.audcalc.model.RepeatMode
import com.arcalc.audcalc.model.Track
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun NowPlayingDialog(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onEnterPip: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEq: () -> Unit,
    onAddToPlaylist: (Track) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val track by vm.playback.currentTrack.collectAsState()
    val isPlaying by vm.playback.isPlaying.collectAsState()
    val isLoading by vm.playback.isLoading.collectAsState()
    val pos by vm.playback.positionMs.collectAsState()
    val dur by vm.playback.durationMs.collectAsState()
    val speed by vm.playback.speed.collectAsState()
    val pitchShift by vm.settings.pitchShift.collectAsState()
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
    val showLyricsEnabled by vm.settings.showLyricsInPlayer.collectAsState()
    val natureSoundType by vm.settings.natureSoundType.collectAsState()
    val swipeGesturesEnabled by vm.settings.swipeGesturesEnabled.collectAsState()
    val swipeDownMinimize by vm.settings.swipeDownMinimizeEnabled.collectAsState()
    val dynamicTintEnabled by vm.settings.dynamicCoverTintEnabled.collectAsState()
    val dynamicTintIntensity by vm.settings.dynamicCoverTintIntensity.collectAsState()
    val defaultDlFmt by vm.settings.defaultDownloadFormat.collectAsState()

    var showLyrics by remember { mutableStateOf(false) }
    var showActionSheet by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showTempoPitchDialog by remember { mutableStateOf(false) }
    var showSpatialDialog by remember { mutableStateOf(false) }
    var showDetailsDialog by remember { mutableStateOf(false) }
    var showSignalPathDialog by remember { mutableStateOf(false) }
    var showOutputDialog by remember { mutableStateOf(false) }
    var stageGestureOverlay by remember { mutableStateOf<String?>(null) }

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

    val coverAccent = rememberCoverAccentColor(
        activeTrack.coverUrl,
        MaterialTheme.colorScheme.primary,
        theme.isDark
    )
    val baseBg = MaterialTheme.colorScheme.background
    val tintAlpha = if (dynamicTintEnabled) (0.28f * dynamicTintIntensity).coerceIn(0.05f, 0.42f) else 0f
    val canvasBrush = Brush.verticalGradient(
        colors = listOf(
            coverAccent.copy(alpha = tintAlpha),
            baseBg,
            MaterialTheme.colorScheme.surfaceContainerLow
        )
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = baseBg,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(canvasBrush)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Top header bar (swipe down to minimize)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(swipeDownMinimize) {
                                if (swipeDownMinimize) {
                                    var totalY = 0f
                                    detectVerticalDragGestures(
                                        onDragStart = { totalY = 0f },
                                        onDragEnd = {
                                            if (totalY > 85f) onDismiss()
                                            totalY = 0f
                                        },
                                        onDragCancel = { totalY = 0f }
                                    ) { _, dragAmount -> totalY += dragAmount }
                                }
                            },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = strings.close,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        // Audio / Video / PiP pill toggle
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!hideVideos) {
                                    FilterChip(
                                        selected = !videoMode && !vintageRadio,
                                        onClick = {
                                            vm.settings.setVintageRadioMode(false)
                                            vm.playback.setVideoMode(false)
                                        },
                                        label = { Text(strings.audioOnly, style = MaterialTheme.typography.labelSmall) }
                                    )
                                    FilterChip(
                                        selected = videoMode && !vintageRadio,
                                        onClick = {
                                            vm.settings.setVintageRadioMode(false)
                                            vm.playback.setVideoMode(true)
                                        },
                                        label = { Text(strings.videoMode, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                if (videoMode && !vintageRadio) {
                                    IconButton(onClick = onEnterPip, modifier = Modifier.size(32.dp)) {
                                        Icon(
                                            Icons.Default.PictureInPictureAlt,
                                            contentDescription = "PiP",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        IconButton(onClick = onOpenQueue) {
                            Icon(
                                Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = strings.queueTitle,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    // 7 Player Designs Switcher Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            PlayerDesign.CLASSIC to (if (strings.isArabic) "كلاسيكي" else "Classic"),
                            PlayerDesign.RING to (if (strings.isArabic) "حلقة" else "Ring"),
                            PlayerDesign.FULL_ART to (if (strings.isArabic) "غلاف كامل" else "Full Art"),
                            PlayerDesign.RECORD to (if (strings.isArabic) "أسطوانة" else "Record"),
                            PlayerDesign.CASSETTE to (if (strings.isArabic) "كاسيت" else "Cassette"),
                            PlayerDesign.VIDEO_ART to (if (strings.isArabic) "فيديو" else "Video Art"),
                            PlayerDesign.VINTAGE_RADIO to (if (strings.isArabic) "راديو" else "Radio")
                        ).forEach { (d, label) ->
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

                    Spacer(Modifier.height(14.dp))

                    // Artwork / Video / Radio Stage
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
                            .pointerInput(activeTrack.uid, isVintageActive, swipeGesturesEnabled) {
                                if (!isVintageActive && swipeGesturesEnabled) {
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
                                    ) { _, dragAmount -> totalX += dragAmount }
                                }
                            }
                            .pointerInput(activeTrack.uid, swipeGesturesEnabled) {
                                if (swipeGesturesEnabled) {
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
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isVintageActive) {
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
                                    .clip(RoundedCornerShape(24.dp))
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
                            PlayerDesignStage(
                                playerDesign = playerDesign,
                                track = activeTrack,
                                coverAccent = coverAccent,
                                pos = pos,
                                dur = dur,
                                effectiveAngle = effectiveAngle
                            )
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

                    Spacer(Modifier.height(18.dp))

                    // Title + Reciter/Artist + Source Badge
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = activeTrack.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = activeTrack.artist.ifBlank { activeTrack.source.displayName },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                color = coverAccent.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = activeTrack.source.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = coverAccent,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Row of 5 circular tinted icon pills: Queue, Audio Output/Cast, Sleep Timer, Favorite, More ⋮
                    val isFav = favUids.contains(activeTrack.uid)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TintedPillIconButton(
                            icon = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = strings.queueTitle,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            onClick = onOpenQueue
                        )
                        TintedPillIconButton(
                            icon = Icons.Default.Speaker,
                            contentDescription = if (strings.isArabic) "مخرج الصوت" else "Audio Output",
                            tint = if (spatialMode != SpatialMode.OFF) coverAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = if (spatialMode != SpatialMode.OFF) coverAccent.copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            onClick = { showOutputDialog = true }
                        )
                        TintedPillIconButton(
                            icon = Icons.Default.Bedtime,
                            contentDescription = strings.sleepTimer,
                            tint = if (sleepSec != null) coverAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = if (sleepSec != null) coverAccent.copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            onClick = { showSleepDialog = true }
                        )
                        TintedPillIconButton(
                            icon = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (isFav) strings.removeFromFavorites else strings.addToFavorites,
                            tint = if (isFav) coverAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = if (isFav) coverAccent.copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            onClick = { vm.toggleFavorite(activeTrack) }
                        )
                        TintedPillIconButton(
                            icon = Icons.Default.MoreVert,
                            contentDescription = if (strings.isArabic) "المزيد" else "More",
                            tint = MaterialTheme.colorScheme.onSurface,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            onClick = { showActionSheet = true }
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    // Material 3 Thick Pill Progress Bar + Timestamps
                    if (!isVintageActive) {
                        val safeDur = dur.coerceAtLeast(1L)
                        val progressFraction = (pos.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
                        Slider(
                            value = progressFraction,
                            onValueChange = { frac -> vm.playback.seekTo((frac * safeDur).toLong()) },
                            colors = SliderDefaults.colors(
                                thumbColor = coverAccent,
                                activeTrackColor = coverAccent,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                formatTimeMs(pos),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                formatTimeMs(dur),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        // Floating Pill Transport Dock (Shuffle, Previous, Play/Pause, Next, Repeat)
                        Surface(
                            shape = RoundedCornerShape(36.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                            tonalElevation = 4.dp,
                            shadowElevation = 6.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { vm.playback.toggleShuffle() }) {
                                    Icon(
                                        Icons.Default.Shuffle,
                                        contentDescription = null,
                                        tint = if (shuffle) coverAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { vm.playback.playPreviousInList() }) {
                                    Icon(
                                        Icons.Default.SkipPrevious,
                                        contentDescription = null,
                                        modifier = Modifier.size(34.dp),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                FilledIconButton(
                                    onClick = { vm.playback.togglePlayPause() },
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = coverAccent,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.size(64.dp)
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
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }
                                IconButton(onClick = { vm.playback.playNextInList() }) {
                                    Icon(
                                        Icons.Default.SkipNext,
                                        contentDescription = null,
                                        modifier = Modifier.size(34.dp),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                IconButton(onClick = { vm.playback.cycleRepeatMode() }) {
                                    Icon(
                                        imageVector = if (repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                        contentDescription = null,
                                        tint = if (repeatMode != RepeatMode.OFF) coverAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Compact quick-status chips: Spatial / Speed / A-B Loop / Sleep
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
                            onClick = { showTempoPitchDialog = true },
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
                        if (showLyricsEnabled) {
                            AssistChip(
                                onClick = {
                                    showLyrics = !showLyrics
                                    if (showLyrics && lyricsRaw.isBlank()) vm.loadLyricsForCurrentTrack()
                                },
                                label = { Text(strings.lyrics, maxLines = 1) },
                                leadingIcon = { Icon(Icons.Default.Subtitles, null, modifier = Modifier.size(16.dp)) }
                            )
                        }
                        AssistChip(
                            onClick = {
                                val next = NatureSoundType.entries[(natureSoundType.ordinal + 1) % NatureSoundType.entries.size]
                                vm.settings.setNatureSoundType(next)
                            },
                            label = { Text(if (strings.isRtl) natureSoundType.labelAr else "Nature: ${natureSoundType.labelEn}", maxLines = 1) },
                            leadingIcon = { Icon(Icons.Default.Forest, null, modifier = Modifier.size(16.dp)) }
                        )
                    }

                    if (showLyricsEnabled && showLyrics) {
                        Spacer(Modifier.height(12.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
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
                                            color = if (active) coverAccent else MaterialTheme.colorScheme.onSurface,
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
    }

    if (showActionSheet) {
        PlayerActionSheet(
            track = activeTrack,
            strings = strings,
            onDismiss = { showActionSheet = false },
            onStartRadio = {
                vm.startRadioForCurrentTrack()
                Toast.makeText(
                    context,
                    if (strings.isArabic) "تم تشغيل راديو مشابه" else "Radio queue started",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onAddToQueue = {
                vm.playback.addToQueue(activeTrack)
                Toast.makeText(context, strings.addToQueue, Toast.LENGTH_SHORT).show()
            },
            onAddToPlaylist = { onAddToPlaylist(activeTrack) },
            onDownload = {
                vm.downloader.enqueue(activeTrack, defaultDlFmt)
                Toast.makeText(context, "${strings.download}: ${defaultDlFmt.uppercase()}", Toast.LENGTH_SHORT).show()
            },
            onAddToLibrary = {
                if (!favUids.contains(activeTrack.uid)) vm.toggleFavorite(activeTrack)
                Toast.makeText(context, strings.addToFavorites, Toast.LENGTH_SHORT).show()
            },
            onViewChannel = {
                val query = activeTrack.artist.ifBlank { activeTrack.title }
                vm.updateSearchQueryText(query)
                vm.executeSearch(query)
                onDismiss()
            },
            onViewAlbumOrSurah = {
                val query = activeTrack.album.ifBlank { activeTrack.title }
                vm.updateSearchQueryText(query)
                vm.executeSearch(query)
                onDismiss()
            },
            onShare = {
                val shareUrl = activeTrack.webUrl
                val text = buildString {
                    append(activeTrack.title)
                    if (activeTrack.artist.isNotBlank()) append(" — ${activeTrack.artist}")
                    if (shareUrl.isNotBlank()) append("\n$shareUrl")
                }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                context.startActivity(Intent.createChooser(intent, if (strings.isArabic) "مشاركة" else "Share"))
            },
            onToggleLyricsOrMushaf = {
                showLyrics = !showLyrics
                if (showLyrics && lyricsRaw.isBlank()) vm.loadLyricsForCurrentTrack()
            },
            onShowDetails = { showDetailsDialog = true },
            onOpenSleepTimer = { showSleepDialog = true },
            onOpenEqualizer = onOpenEq,
            onOpenTempoAndPitch = { showTempoPitchDialog = true },
            onShowSignalPath = { showSignalPathDialog = true },
            onOpenSpatialAudio = { showSpatialDialog = true },
            onBlockChannelOrTrack = {
                vm.blockChannelOrTrack(activeTrack)
                Toast.makeText(
                    context,
                    if (strings.isArabic) "تم حظر القناة / المقطع وتخطيه" else "Blocked & skipped",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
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

    if (showTempoPitchDialog) {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        AlertDialog(
            onDismissRequest = { showTempoPitchDialog = false },
            title = { Text(if (strings.isArabic) "السرعة والنغمة" else "Tempo & Pitch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${strings.speed}: ${speed}x", fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        speeds.forEach { sp ->
                            FilterChip(
                                selected = speed == sp,
                                onClick = { vm.setPlaybackSpeed(sp) },
                                label = { Text("${sp}x") }
                            )
                        }
                    }
                    Text(
                        if (strings.isArabic) "طبقة الصوت (Pitch): ${"%.2f".format(pitchShift)}x"
                        else "Pitch Shift: ${"%.2f".format(pitchShift)}x",
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = pitchShift,
                        onValueChange = { vm.settings.setPitchShift(it) },
                        valueRange = 0.75f..1.25f
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showTempoPitchDialog = false }) { Text(strings.close) }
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

    if (showDetailsDialog) {
        AlertDialog(
            onDismissRequest = { showDetailsDialog = false },
            title = { Text(if (strings.isArabic) "تفاصيل المقطع" else "Track Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${activeTrack.title}", fontWeight = FontWeight.Bold)
                    if (activeTrack.artist.isNotBlank()) Text("${activeTrack.artist}")
                    if (activeTrack.album.isNotBlank()) Text("${activeTrack.album}")
                    Text("Source: ${activeTrack.source.displayName}")
                    Text("Duration: ${activeTrack.durationText()}")
                    if (activeTrack.channelId.isNotBlank()) Text("Channel ID: ${activeTrack.channelId}")
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetailsDialog = false }) { Text(strings.close) }
            }
        )
    }

    if (showSignalPathDialog) {
        AlertDialog(
            onDismissRequest = { showSignalPathDialog = false },
            title = { Text(if (strings.isArabic) "مسار الإشارة الصوتية" else "Audio Signal Path") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Engine: AndroidX Media3 ExoPlayer")
                    Text("Source: ${activeTrack.source.displayName} (No-Dubbing Original Audio)")
                    Text("Spatial Mode: ${spatialMode.key}")
                    Text("Speed / Pitch: ${speed}x / ${"%.2f".format(pitchShift)}x")
                    Text("Equalizer: 10-Band DSP + Loudness Enhancer")
                }
            },
            confirmButton = {
                TextButton(onClick = { showSignalPathDialog = false }) { Text(strings.close) }
            }
        )
    }

    if (showOutputDialog) {
        AlertDialog(
            onDismissRequest = { showOutputDialog = false },
            title = { Text(if (strings.isArabic) "مخرج الصوت والمعالجة" else "Audio Output & DSP") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (strings.isArabic) "المخرجات تتبع نظام أندرويد (سماعة / بلوتوث / مكبر الصوت)."
                        else "Audio routing follows active Android output (Speaker / Bluetooth / Wired).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = {
                        showOutputDialog = false
                        showSpatialDialog = true
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(strings.spatialSound)
                    }
                    OutlinedButton(onClick = {
                        showOutputDialog = false
                        onOpenEq()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(strings.equalizer)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOutputDialog = false }) { Text(strings.close) }
            }
        )
    }
}

@Composable
private fun TintedPillIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    containerColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.size(46.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun PlayerDesignStage(
    playerDesign: PlayerDesign,
    track: Track,
    coverAccent: Color,
    pos: Long,
    dur: Long,
    effectiveAngle: Float
) {
    when (playerDesign) {
        PlayerDesign.RING -> {
            val progress = (pos.toFloat() / dur.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            Box(modifier = Modifier.size(264.dp), contentAlignment = Alignment.Center) {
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
                    modifier = Modifier.size(226.dp),
                    shape = CircleShape,
                    shadowElevation = 8.dp
                ) {
                    if (track.coverUrl.isNotBlank()) {
                        HighResCoverImage(
                            url = track.coverUrl,
                            contentDescription = track.title,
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
                    .height(320.dp),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.5.dp, coverAccent.copy(alpha = 0.45f)),
                shadowElevation = 12.dp
            ) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
                    if (track.coverUrl.isNotBlank()) {
                        HighResCoverImage(
                            url = track.coverUrl,
                            contentDescription = track.title,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Default.GraphicEq, null, Modifier.size(84.dp).align(Alignment.Center), tint = coverAccent)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, coverAccent.copy(alpha = 0.28f))))
                    )
                }
            }
        }
        PlayerDesign.RECORD -> {
            Box(
                modifier = Modifier
                    .size(260.dp)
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
                Surface(modifier = Modifier.size(116.dp), shape = CircleShape) {
                    if (track.coverUrl.isNotBlank()) {
                        HighResCoverImage(
                            url = track.coverUrl,
                            contentDescription = track.title,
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
                    .height(214.dp),
                shape = RoundedCornerShape(24.dp),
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
                            if (track.coverUrl.isNotBlank()) {
                                HighResCoverImage(
                                    url = track.coverUrl,
                                    contentDescription = track.title,
                                    modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = track.title,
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
            // CLASSIC & crisp 24dp Material You square artwork stage
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .aspectRatio(1f),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, coverAccent.copy(alpha = 0.45f)),
                shadowElevation = 10.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (track.coverUrl.isNotBlank()) {
                        HighResCoverImage(
                            url = track.coverUrl,
                            contentDescription = track.title,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, coverAccent.copy(alpha = 0.2f))
                                    )
                                )
                        )
                    } else {
                        Icon(
                            Icons.Default.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(84.dp),
                            tint = coverAccent
                        )
                    }
                }
            }
        }
    }
}
