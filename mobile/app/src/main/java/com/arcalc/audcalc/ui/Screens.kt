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
fun SearchScreen(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onSaveToPlaylist: (Track) -> Unit
) {
    val query by vm.searchQuery.collectAsState()
    val selectedFilter by vm.selectedFilter.collectAsState()
    val isSearching by vm.isSearching.collectAsState()
    val results by vm.searchResults.collectAsState()
    val notice by vm.searchNotice.collectAsState()
    val history by vm.searchHistory.collectAsState()
    val currentTrack by vm.playback.currentTrack.collectAsState()
    val favUids by vm.favoriteUids.collectAsState()
    val focusManager = LocalFocusManager.current

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { vm.updateSearchQueryText(it) },
                placeholder = { Text(strings.searchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focusManager.clearFocus()
                    vm.executeSearch()
                }),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { vm.updateSearchQueryText("") }) {
                            Icon(Icons.Default.Clear, contentDescription = null)
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    focusManager.clearFocus()
                    vm.executeSearch()
                },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Icon(Icons.Default.Search, contentDescription = strings.searchButton)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val filters = listOf(
                SearchFilter.ALL to strings.allSources,
                SearchFilter.QURAN to strings.quranFilter,
                SearchFilter.YOUTUBE to Source.YouTube.displayName,
                SearchFilter.SOUNDCLOUD to Source.SoundCloud.displayName,
                SearchFilter.SPOTIFY to Source.Spotify.displayName,
                SearchFilter.LOCAL to strings.localFilter
            )
            filters.forEach { (filter, label) ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { vm.selectSearchFilter(filter) },
                    label = { Text(label, maxLines = 1, softWrap = false) }
                )
            }
        }

        if (notice == "MUSIC_BLOCKED") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Text(
                    text = strings.musicBlockedNotice,
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else if (notice == "OFFLINE_SEARCH") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Text(
                    text = strings.offlineSearchNotice,
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        if (isSearching) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (results.isEmpty() && !isSearching) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp)
            ) {
                if (history.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.searchHistoryTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(onClick = { vm.clearSearchHistory() }) {
                                Text(strings.clearHistory)
                            }
                        }
                    }
                    items(history, key = { it.query }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    focusManager.clearFocus()
                                    vm.executeSearch(item.query)
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = item.query,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(onClick = { vm.deleteSearchHistoryItem(item.query) }) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                } else {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(strings.noResults, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 84.dp)
            ) {
                itemsIndexed(results, key = { _, t -> t.uid }) { idx, track ->
                    TrackItemCard(
                        track = track,
                        isPlaying = currentTrack?.uid == track.uid,
                        isFavorite = favUids.contains(track.uid),
                        strings = strings,
                        onPlay = { vm.playWithMatchedQueue(track, results, idx) },
                        onPlayNext = { vm.playback.playNext(track) },
                        onAddToQueue = { vm.playback.addToQueue(track) },
                        onToggleFavorite = { vm.toggleFavorite(track) },
                        onSaveToPlaylist = { onSaveToPlaylist(track) },
                        onDownloadFormat = { fmt -> vm.downloader.enqueue(track, fmt) }
                    )
                }
            }
        }
    }
}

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

@Composable
private fun TrackListView(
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

@Composable
fun DownloadsScreen(
    vm: AudcalcViewModel,
    strings: AppStrings
) {
    val downloads by vm.downloader.downloads.collectAsState()

    if (downloads.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(strings.noResults, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(downloads, key = { it.id }) { item ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${item.formatKey.uppercase()} • ${item.state.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        when (item.state) {
                            DownloadState.RUNNING, DownloadState.QUEUED -> {
                                IconButton(onClick = { vm.downloader.cancel(item.id) }) {
                                    Icon(Icons.Default.Cancel, contentDescription = strings.cancel)
                                }
                            }
                            DownloadState.FAILED, DownloadState.CANCELLED -> {
                                IconButton(onClick = { vm.downloader.retry(item.id) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                }
                                IconButton(onClick = { vm.downloader.remove(item.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null)
                                }
                            }
                            DownloadState.DONE -> {
                                IconButton(onClick = { vm.playback.playTrack(item.track) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = strings.playNow)
                                }
                                IconButton(onClick = { vm.downloader.remove(item.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null)
                                }
                            }
                        }
                    }

                    if (item.state == DownloadState.RUNNING) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (item.percent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        val speedTxt = if (item.speedBps > 0) {
                            if (item.speedBps >= 1_048_576) "%.1f MB/s".format(item.speedBps / 1_048_576.0)
                            else "%.0f KB/s".format(item.speedBps / 1024.0)
                        } else ""
                        val etaTxt = if (item.etaSec >= 0) "${item.etaSec}s" else ""
                        Text(
                            "${item.percent}% $speedTxt $etaTxt".trim(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (item.state == DownloadState.FAILED && item.error.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(item.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onOpenEq: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val themes by vm.allThemes.collectAsState()
    val activeTheme by vm.activeTheme.collectAsState()
    val lang by vm.settings.language.collectAsState()
    val spId by vm.settings.spotifyClientId.collectAsState()
    val spSecret by vm.settings.spotifyClientSecret.collectAsState()

    var spIdInput by remember(spId) { mutableStateOf(spId) }
    var spSecretInput by remember(spSecret) { mutableStateOf(spSecret) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    val uiScope = rememberCoroutineScope()
    val playerDesign by vm.settings.playerDesign.collectAsState()
    val crossfadeSec by vm.settings.crossfadeSec.collectAsState()
    val loudnessNorm by vm.settings.loudnessNorm.collectAsState()
    val updateStatus by vm.updateStatus.collectAsState()
    val updateDownloadUrl by vm.updateDownloadUrl.collectAsState()

    val backupExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            uiScope.launch {
                val json = vm.exportBackupJson()
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                }
                Toast.makeText(context, strings.exportBackup, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            uiScope.launch {
                val json = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull().orEmpty()
                if (json.isNotBlank() && vm.importBackupJson(json)) {
                    Toast.makeText(context, strings.importBackup, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val themeImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val json = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull().orEmpty()
            if (json.isNotBlank()) vm.importCustomTheme(json)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // About & Developer Identity Card
        val devUrl = "https://arcalc.github.io/arcalc/"
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        strings.aboutDeveloper,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            "audcalc Mobile v3.0.0",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "mahmoud elsheikh",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "arcalc",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = devUrl,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { uriHandler.openUri(devUrl) }
                            .padding(vertical = 4.dp)
                    )
                    IconButton(onClick = {
                        clipboard.setText(AnnotatedString(devUrl))
                        Toast.makeText(context, strings.linkCopied, Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = strings.copyLink,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Language
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.language, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = lang == "en",
                        onClick = { vm.settings.setLanguage("en") },
                        label = { Text("English") }
                    )
                    FilterChip(
                        selected = lang == "ar",
                        onClick = { vm.settings.setLanguage("ar") },
                        label = { Text("العربية") }
                    )
                }
            }
        }

        // Player Settings: 3D Spatial Sound, Vintage Radio, Hide Videos
        val spatialMode by vm.settings.spatialMode.collectAsState()
        val vintageRadio by vm.settings.vintageRadioMode.collectAsState()
        val hideVideos by vm.settings.hideVideos.collectAsState()
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(strings.spatialSound, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        SpatialMode.OFF to strings.spatialOff,
                        SpatialMode.SURROUND to strings.spatialSurround,
                        SpatialMode.EIGHT_D to strings.spatial8D
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = spatialMode == mode,
                            onClick = { vm.setSpatialMode(mode) },
                            label = { Text(label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(strings.vintageRadio, style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = vintageRadio,
                        onCheckedChange = { vm.settings.setVintageRadioMode(it) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(strings.hideVideos, style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = hideVideos,
                        onCheckedChange = { vm.settings.setHideVideos(it) }
                    )
                }
            }
        }

        // Equalizer shortcut
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenEq() }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Tune, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(strings.equalizer, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
        }

        // Themes (12 built-in + custom JSON import)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.theme, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = { themeImportLauncher.launch(arrayOf("application/json", "*/*")) }) {
                        Text(strings.importThemeJson)
                    }
                }
                themes.forEach { t ->
                    val selected = t.id == activeTheme.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { vm.settings.setThemeId(t.id) }
                            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(ThemeManager.parseColor(t.bgPrimary))
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(ThemeManager.parseColor(t.accent))
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(t.name, modifier = Modifier.weight(1f), fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        if (selected) {
                            Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        // Optional Spotify Keys
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.spotifyKeys, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = spIdInput,
                    onValueChange = { spIdInput = it },
                    label = { Text("Client ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = spSecretInput,
                    onValueChange = { spSecretInput = it },
                    label = { Text("Client Secret") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { vm.settings.setSpotifyCredentials(spIdInput, spSecretInput) }) {
                    Text(strings.ok)
                }
            }
        }

        // Look & Feel Customizer: Now-Playing Design, Crossfade, Loudness Normalization
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(strings.playerDesign, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        PlayerDesign.CLASSIC to "Classic",
                        PlayerDesign.RING to "Ring",
                        PlayerDesign.FULL_ART to "Full Art",
                        PlayerDesign.RECORD to "Record",
                        PlayerDesign.CASSETTE to "Cassette",
                        PlayerDesign.VIDEO_ART to "Video Art",
                        PlayerDesign.VINTAGE_RADIO to "Radio"
                    ).forEach { (design, label) ->
                        FilterChip(
                            selected = playerDesign == design,
                            onClick = { vm.setPlayerDesign(design) },
                            label = { Text(label) }
                        )
                    }
                }
                Text("${strings.crossfade}: ${crossfadeSec}s", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = crossfadeSec.toFloat(),
                    onValueChange = { vm.setCrossfadeSec(it.toInt()) },
                    valueRange = 0f..12f,
                    steps = 11
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(strings.loudnessNorm, style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = loudnessNorm,
                        onCheckedChange = { vm.setLoudnessNorm(it) }
                    )
                }
            }
        }

        // Backup & Restore (.audcalc-backup.json)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(strings.backupRestore, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { backupExportLauncher.launch("audcalc-v3.0.0.audcalc-backup.json") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(strings.exportBackup, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { backupImportLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(strings.importBackup, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // In-App GitHub Release Updater & Open-Source Licenses
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.checkGitHubUpdate() }, modifier = Modifier.weight(1f)) {
                        Text(strings.checkUpdates, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(onClick = { showLicensesDialog = true }, modifier = Modifier.weight(1f)) {
                        Text(strings.openSourceLicenses, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                updateStatus?.let { status ->
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                updateDownloadUrl?.let { dlUrl ->
                    TextButton(onClick = { uriHandler.openUri(dlUrl) }) {
                        Text("Download APK / Open Release")
                    }
                }
                Text(strings.privacyNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Mandatory Music Filter Notice
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(strings.musicBlockedNotice, style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(Modifier.height(72.dp))
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text(strings.openSourceLicenses) },
            text = {
                Text(
                    "• AndroidX Media3 (ExoPlayer / MediaSession) — Apache 2.0\n" +
                    "• AndroidX Room & Palette — Apache 2.0\n" +
                    "• Square OkHttp — Apache 2.0\n" +
                    "• Coil Compose — Apache 2.0\n" +
                    "• Qt6, libmpv & yt-dlp (Desktop) — LGPL / GPL / Unlicense\n\n" +
                    strings.privacyNotice,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) {
                    Text(strings.close)
                }
            }
        )
    }
}
