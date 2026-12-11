package com.arcalc.audcalc.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.providers.PlaylistExtractionResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDownloadSheet(
    playlist: PlaylistExtractionResult,
    strings: AppStrings,
    defaultFormat: String,
    onDismiss: () -> Unit,
    onDownloadSelected: (List<Track>, String) -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onSaveToLibrary: (String, List<Track>) -> Unit
) {
    val context = LocalContext.current
    val isAr = strings.isArabic
    val selectedIds = remember(playlist.sourceUrl) {
        mutableStateListOf<String>().apply { addAll(playlist.cleanTracks.map { it.uid }) }
    }
    var selectedFormat by remember(defaultFormat) { mutableStateOf(defaultFormat.lowercase().ifBlank { "mp3" }) }

    val selectedTracks = remember(selectedIds.size, playlist.cleanTracks) {
        playlist.cleanTracks.filter { selectedIds.contains(it.uid) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header with thumbnail, title, clean track count & filtered count
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (playlist.coverUrl.isNotBlank()) {
                        HighResCoverImage(
                            url = playlist.coverUrl,
                            contentDescription = playlist.title,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Default.PlaylistPlay, contentDescription = null, modifier = Modifier.size(32.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isAr) {
                            "${playlist.cleanTracks.size} مقطع متاح" +
                                if (playlist.blockedCount > 0) " • تم استبعاد ${playlist.blockedCount} مقطع محظور" else ""
                        } else {
                            "${playlist.cleanTracks.size} clean tracks" +
                                if (playlist.blockedCount > 0) " • ${playlist.blockedCount} blocked filtered" else ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Format picker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "mp3" to "MP3 320kbps",
                    "m4a" to "M4A / AAC",
                    "opus" to "OPUS",
                    "flac" to "FLAC",
                    "mp4" to "MP4 HD"
                ).forEach { (fmt, label) ->
                    FilterChip(
                        selected = selectedFormat == fmt,
                        onClick = { selectedFormat = fmt },
                        label = { Text(label) }
                    )
                }
            }

            // Select All / Deselect All
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isAr) "المحدد: ${selectedTracks.size} / ${playlist.cleanTracks.size}"
                    else "Selected: ${selectedTracks.size} / ${playlist.cleanTracks.size}",
                    style = MaterialTheme.typography.labelLarge
                )
                TextButton(onClick = {
                    if (selectedIds.size == playlist.cleanTracks.size) {
                        selectedIds.clear()
                    } else {
                        selectedIds.clear()
                        selectedIds.addAll(playlist.cleanTracks.map { it.uid })
                    }
                }) {
                    Text(
                        if (selectedIds.size == playlist.cleanTracks.size) {
                            if (isAr) "إلغاء الكل" else "Deselect All"
                        } else {
                            if (isAr) "تحديد الكل" else "Select All"
                        }
                    )
                }
            }

            // Track list with checkboxes
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(playlist.cleanTracks, key = { idx, t -> "${t.uid}_$idx" }) { _, track ->
                    val checked = selectedIds.contains(track.uid)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (checked) selectedIds.remove(track.uid) else selectedIds.add(track.uid)
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                if (isChecked) {
                                    if (!selectedIds.contains(track.uid)) selectedIds.add(track.uid)
                                } else {
                                    selectedIds.remove(track.uid)
                                }
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    if (track.artist.isNotBlank()) append(track.artist)
                                    if (track.durationMs > 0L) {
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
                }
            }

            // 3 Action Buttons: Download Playlist, Play All, Save to Library
            Button(
                onClick = {
                    if (selectedTracks.isNotEmpty()) {
                        onDownloadSelected(selectedTracks, selectedFormat)
                        Toast.makeText(
                            context,
                            if (isAr) "بدء تحميل ${selectedTracks.size} مقطع" else "Downloading ${selectedTracks.size} tracks",
                            Toast.LENGTH_SHORT
                        ).show()
                        onDismiss()
                    }
                },
                enabled = selectedTracks.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (isAr) "تحميل القائمة (${selectedTracks.size})" else "Download Playlist (${selectedTracks.size})")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (selectedTracks.isNotEmpty()) {
                            onPlayAll(selectedTracks)
                            onDismiss()
                        }
                    },
                    enabled = selectedTracks.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "تشغيل الكل" else "Play All", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        if (selectedTracks.isNotEmpty()) {
                            onSaveToLibrary(playlist.title, selectedTracks)
                            Toast.makeText(
                                context,
                                if (isAr) "تم الحفظ في المكتبة" else "Saved to Library",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    enabled = selectedTracks.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.LibraryAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "حفظ في المكتبة" else "Save to Library", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
