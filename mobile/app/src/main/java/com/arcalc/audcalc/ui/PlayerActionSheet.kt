package com.arcalc.audcalc.ui

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arcalc.audcalc.model.Track

private data class SheetActionItem(
    val icon: ImageVector,
    val label: String,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerActionSheet(
    track: Track,
    strings: AppStrings,
    onDismiss: () -> Unit,
    onStartRadio: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onAddToLibrary: () -> Unit,
    onViewChannel: () -> Unit,
    onViewAlbumOrSurah: () -> Unit,
    onShare: () -> Unit,
    onToggleLyricsOrMushaf: () -> Unit,
    onShowDetails: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenTempoAndPitch: () -> Unit,
    onShowSignalPath: () -> Unit,
    onOpenSpatialAudio: () -> Unit,
    onBlockChannelOrTrack: () -> Unit
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVol = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    var currentVol by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat())
    }
    var mutedBefore by remember { mutableStateOf(currentVol <= 0.01f) }
    var previousVol by remember { mutableFloatStateOf(if (currentVol > 0.05f) currentVol else 0.5f) }

    val isAr = strings.isArabic
    val actions = remember(isAr, track.uid) {
        listOf(
            SheetActionItem(Icons.Default.Radio, if (isAr) "بدء راديو" else "Start Radio") { onDismiss(); onStartRadio() },
            SheetActionItem(Icons.AutoMirrored.Filled.QueueMusic, strings.addToQueue) { onDismiss(); onAddToQueue() },
            SheetActionItem(Icons.AutoMirrored.Filled.PlaylistAdd, strings.saveToPlaylist) { onDismiss(); onAddToPlaylist() },
            SheetActionItem(Icons.Default.Download, strings.download) { onDismiss(); onDownload() },
            SheetActionItem(Icons.Default.LibraryAdd, if (isAr) "إضافة للمكتبة" else "Add to Library") { onDismiss(); onAddToLibrary() },
            SheetActionItem(Icons.Default.Person, if (isAr) "عرض القارئ / القناة" else "View Channel") { onDismiss(); onViewChannel() },
            SheetActionItem(Icons.Default.Album, if (isAr) "عرض السورة / الألبوم" else "View Album") { onDismiss(); onViewAlbumOrSurah() },
            SheetActionItem(Icons.Default.Share, if (isAr) "مشاركة" else "Share") { onDismiss(); onShare() },
            SheetActionItem(Icons.Default.Subtitles, if (isAr) "الكلمات / المصحف" else "Lyrics / Mushaf") { onDismiss(); onToggleLyricsOrMushaf() },
            SheetActionItem(Icons.Default.Info, if (isAr) "التفاصيل" else "Details") { onDismiss(); onShowDetails() },
            SheetActionItem(Icons.Default.Bedtime, strings.sleepTimer) { onDismiss(); onOpenSleepTimer() },
            SheetActionItem(Icons.Default.Tune, strings.equalizer) { onDismiss(); onOpenEqualizer() },
            SheetActionItem(Icons.Default.Speed, if (isAr) "السرعة والنغمة" else "Tempo & Pitch") { onDismiss(); onOpenTempoAndPitch() },
            SheetActionItem(Icons.Default.GraphicEq, if (isAr) "مسار الإشارة" else "Signal Path") { onDismiss(); onShowSignalPath() },
            SheetActionItem(Icons.Default.SurroundSound, strings.spatialSound) { onDismiss(); onOpenSpatialAudio() },
            SheetActionItem(Icons.Default.Block, if (isAr) "حظر القناة / المقطع" else "Block Track", isDestructive = true) {
                onDismiss()
                onBlockChannelOrTrack()
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Inline Volume Pill Slider + Speaker Mute/Unmute
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (mutedBefore || currentVol <= 0.01f) {
                                val restore = previousVol.coerceIn(0.15f, 1f)
                                currentVol = restore
                                mutedBefore = false
                                audioManager.setStreamVolume(
                                    AudioManager.STREAM_MUSIC,
                                    (restore * maxVol).toInt().coerceIn(1, maxVol),
                                    0
                                )
                            } else {
                                previousVol = currentVol
                                currentVol = 0f
                                mutedBefore = true
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (currentVol <= 0.01f) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = currentVol,
                        onValueChange = { frac ->
                            currentVol = frac
                            mutedBefore = frac <= 0.01f
                            if (frac > 0.02f) previousVol = frac
                            audioManager.setStreamVolume(
                                AudioManager.STREAM_MUSIC,
                                (frac * maxVol).toInt().coerceIn(0, maxVol),
                                0
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(currentVol * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(min = 38.dp),
                        textAlign = TextAlign.End
                    )
                }
            }

            // 3-column Action Grid (16 actions)
            val rows = actions.chunked(3)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { item ->
                            val tint = if (item.isDestructive) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface
                            val pillBg = if (item.isDestructive) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                            }
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { item.onClick() },
                                shape = RoundedCornerShape(18.dp),
                                color = pillBg
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = item.label,
                                            tint = tint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tint,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
