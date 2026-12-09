package com.arcalc.audcalc.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arcalc.audcalc.data.PlaylistEntity
import com.arcalc.audcalc.data.PlaylistSerializer
import com.arcalc.audcalc.data.SpatialMode
import com.arcalc.audcalc.model.DownloadState
import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.theme.ThemeManager
import kotlinx.coroutines.launch


// Shared UI helpers for audcalc screens
@Composable
fun TrackListView(
    tracks: List<Track>,
    currentUid: String?,
    favUids: Set<String>,
    strings: AppStrings,
    onPlayAt: (Int, Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onSaveToPlaylist: (Track) -> Unit,
    onDownloadFormat: (Track, String) -> Unit
) {
    if (tracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(strings.noResults, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 84.dp)
        ) {
            itemsIndexed(tracks, key = { idx, t -> "${t.uid}_$idx" }) { idx, track ->
                TrackItemCard(
                    track = track,
                    isPlaying = currentUid == track.uid,
                    isFavorite = favUids.contains(track.uid),
                    strings = strings,
                    onPlay = { onPlayAt(idx, track) },
                    onPlayNext = { onPlayNext(track) },
                    onAddToQueue = { onAddToQueue(track) },
                    onToggleFavorite = { onToggleFavorite(track) },
                    onSaveToPlaylist = { onSaveToPlaylist(track) },
                    onDownloadFormat = { fmt -> onDownloadFormat(track, fmt) }
                )
            }
        }
    }
}

