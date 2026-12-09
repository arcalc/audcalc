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


@Composable
fun LibraryScreen(
    vm: AudcalcViewModel,
    strings: AppStrings,
    initialTab: Int = 0,
    onSaveToPlaylist: (Track) -> Unit
) {
    val context = LocalContext.current

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 4)) }
    val favorites by vm.favorites.collectAsState()
    val favUids by vm.favoriteUids.collectAsState()
    val playlists by vm.playlists.collectAsState()
    val history by vm.history.collectAsState()
    val localTracks by vm.localTracks.collectAsState()
    val currentTrack by vm.playback.currentTrack.collectAsState()

    var openedPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var openedPlaylistTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull().orEmpty()
            if (content.isNotBlank()) {
                vm.importM3uPlaylist("Imported M3U", content)
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri: Uri? ->
        if (uri != null && openedPlaylistTracks.isNotEmpty()) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(PlaylistSerializer.exportM3u8(openedPlaylistTracks))
                }
            }
        }
    }

    LaunchedEffect(openedPlaylist) {
        val pl = openedPlaylist
        openedPlaylistTracks = if (pl != null) vm.getPlaylistTracks(pl.id) else emptyList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val tabs = listOf(strings.favorites, strings.playlists, strings.recentlyPlayed, strings.localMedia, strings.downloadsTab)
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = {
                        selectedTab = index
                        if (index != 1) openedPlaylist = null
                    },
                    text = { Text(title) }
                )
            }
        }

        when (selectedTab) {
            0 -> TrackListView(
                tracks = favorites,
                currentUid = currentTrack?.uid,
                favUids = favUids,
                strings = strings,
                onPlayAt = { idx, t -> vm.playback.playTrack(t, favorites, idx) },
                onPlayNext = { vm.playback.playNext(it) },
                onAddToQueue = { vm.playback.addToQueue(it) },
                onToggleFavorite = { vm.toggleFavorite(it) },
                onSaveToPlaylist = onSaveToPlaylist,
                onDownloadFormat = { t, fmt -> vm.downloader.enqueue(t, fmt) }
            )

            1 -> {
                val pl = openedPlaylist
                if (pl == null) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(onClick = { showNewPlaylistDialog = true }) {
                                Icon(Icons.Default.Add, null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.newPlaylist)
                            }
                            OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                                Icon(Icons.Default.FileOpen, null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.importM3u)
                            }
                        }
                        LazyColumn(contentPadding = PaddingValues(bottom = 84.dp)) {
                            items(playlists, key = { it.id }) { item ->
                                ListItem(
                                    headlineContent = { Text(item.name, fontWeight = FontWeight.SemiBold) },
                                    leadingContent = { Icon(Icons.Default.QueueMusic, null) },
                                    trailingContent = {
                                        IconButton(onClick = { vm.deletePlaylist(item.id) }) {
                                            Icon(Icons.Default.DeleteOutline, null)
                                        }
                                    },
                                    modifier = Modifier.clickable { openedPlaylist = item }
                                )
                            }
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { openedPlaylist = null }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                            }
                            Text(
                                pl.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                if (openedPlaylistTracks.isNotEmpty()) {
                                    vm.playback.playTrack(openedPlaylistTracks.first(), openedPlaylistTracks, 0)
                                }
                            }) {
                                Text(strings.playNow)
                            }
                            TextButton(onClick = { exportLauncher.launch("${pl.name}.m3u8") }) {
                                Text(strings.exportM3u)
                            }
                        }
                        TrackListView(
                            tracks = openedPlaylistTracks,
                            currentUid = currentTrack?.uid,
                            favUids = favUids,
                            strings = strings,
                            onPlayAt = { idx, t -> vm.playback.playTrack(t, openedPlaylistTracks, idx) },
                            onPlayNext = { vm.playback.playNext(it) },
                            onAddToQueue = { vm.playback.addToQueue(it) },
                            onToggleFavorite = { vm.toggleFavorite(it) },
                            onSaveToPlaylist = onSaveToPlaylist,
                            onDownloadFormat = { t, fmt -> vm.downloader.enqueue(t, fmt) }
                        )
                    }
                }
            }

            2 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (history.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { vm.clearHistory() }) {
                                Text(strings.clearHistory)
                            }
                        }
                    }
                    TrackListView(
                        tracks = history,
                        currentUid = currentTrack?.uid,
                        favUids = favUids,
                        strings = strings,
                        onPlayAt = { idx, t -> vm.playback.playTrack(t, history, idx) },
                        onPlayNext = { vm.playback.playNext(it) },
                        onAddToQueue = { vm.playback.addToQueue(it) },
                        onToggleFavorite = { vm.toggleFavorite(it) },
                        onSaveToPlaylist = onSaveToPlaylist,
                        onDownloadFormat = { t, fmt -> vm.downloader.enqueue(t, fmt) }
                    )
                }
            }

            3 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Button(onClick = { vm.scanLocalMedia() }) {
                            Icon(Icons.Default.Refresh, null)
                            Spacer(Modifier.width(6.dp))
                            Text(strings.scanLocal)
                        }
                        AssistChip(onClick = {}, label = { Text(strings.localOfflineBadge) })
                    }
                    TrackListView(
                        tracks = localTracks,
                        currentUid = currentTrack?.uid,
                        favUids = favUids,
                        strings = strings,
                        onPlayAt = { idx, t -> vm.playback.playTrack(t, localTracks, idx) },
                        onPlayNext = { vm.playback.playNext(it) },
                        onAddToQueue = { vm.playback.addToQueue(it) },
                        onToggleFavorite = { vm.toggleFavorite(it) },
                        onSaveToPlaylist = onSaveToPlaylist,
                        onDownloadFormat = { t, fmt -> vm.downloader.enqueue(t, fmt) }
                    )
                }
            }
            4 -> DownloadsScreen(vm, strings)
        }
    }

    if (showNewPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showNewPlaylistDialog = false },
            title = { Text(strings.newPlaylist) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newPlaylistName.trim()
                    if (name.isNotEmpty()) {
                        vm.createPlaylist(name)
                        newPlaylistName = ""
                        showNewPlaylistDialog = false
                    }
                }) { Text(strings.ok) }
            },
            dismissButton = {
                TextButton(onClick = { showNewPlaylistDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

