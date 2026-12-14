package com.arcalc.audcalc.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import coil.compose.AsyncImage
import com.arcalc.audcalc.model.LibraryTab
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.model.TrackSortOrder
import com.arcalc.audcalc.providers.QuranApiProvider

@Composable
fun HomeScreen(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onOpenTab: (Int) -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    val isAr = strings.isRtl
    val tabOrder by vm.settings.tabOrder.collectAsState()
    val hiddenTabs by vm.settings.hiddenTabs.collectAsState()
    val visibleTabs = remember(tabOrder, hiddenTabs) {
        tabOrder.filter { it == LibraryTab.HOME || !hiddenTabs.contains(it.key) }
    }
    var activeTab by remember { mutableStateOf(LibraryTab.HOME) }
    if (activeTab !in visibleTabs) activeTab = LibraryTab.HOME

    val localTracks by vm.filteredLocalTracks.collectAsState()
    val folders by vm.localFolders.collectAsState()
    val reciters by vm.liveReciters.collectAsState()
    val history by vm.history.collectAsState()
    val mostPlayed by vm.mostPlayed.collectAsState()
    val quranSuggestions by vm.quranSuggestions.collectAsState()
    val lecturesSuggestions by vm.lecturesSuggestions.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val playlists by vm.playlists.collectAsState()
    val currentTrack by vm.playback.currentTrack.collectAsState()
    val sortOrder by vm.settings.trackSortOrder.collectAsState()
    val minDurationSec by vm.settings.minAudioDurationSec.collectAsState()

    var showFullHistory by remember { mutableStateOf(false) }
    var showFullAnalytics by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Nyx-inspired Top Scrollable Category Tab Bar
        ScrollableTabRow(
            selectedTabIndex = visibleTabs.indexOf(activeTab).coerceAtLeast(0),
            edgePadding = 12.dp,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            divider = {}
        ) {
            visibleTabs.forEach { tab ->
                Tab(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    text = {
                        Text(
                            if (isAr) tab.titleAr else tab.titleEn,
                            fontWeight = if (activeTab == tab) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                )
            }
        }

        if (showFullHistory) {
            FullHistoryOverlay(
                history = history,
                isAr = isAr,
                onBack = { showFullHistory = false },
                onPlay = { list, idx -> vm.playback.playList(list, idx) },
                onClear = { vm.clearHistory() }
            )
            return
        }

        if (showFullAnalytics) {
            FullAnalyticsOverlay(
                mostPlayed = mostPlayed,
                isAr = isAr,
                onBack = { showFullAnalytics = false },
                onPlay = { list, idx -> vm.playback.playList(list, idx) }
            )
            return
        }

        when (activeTab) {
            LibraryTab.HOME -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // 3 Top Hero Stat Cards: TRACKS, FOLDERS, RECITERS / ARTISTS
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HeroStatCard(
                                label = if (isAr) "المقاطع" else "TRACKS",
                                count = localTracks.size,
                                icon = Icons.Default.MusicNote,
                                modifier = Modifier.weight(1f),
                                onClick = { activeTab = LibraryTab.TRACKS }
                            )
                            HeroStatCard(
                                label = if (isAr) "المجلدات" else "FOLDERS",
                                count = folders.size,
                                icon = Icons.Default.Folder,
                                modifier = Modifier.weight(1f),
                                onClick = { activeTab = LibraryTab.FOLDERS }
                            )
                            HeroStatCard(
                                label = if (isAr) "القراء" else "RECITERS",
                                count = reciters.size,
                                icon = Icons.Default.RecordVoiceOver,
                                modifier = Modifier.weight(1f),
                                onClick = { activeTab = LibraryTab.ARTISTS }
                            )
                        }
                    }

                    // History Carousel + Arrow Button
                    item {
                        SectionHeaderRow(
                            title = if (isAr) "سجل التشغيل" else "History",
                            actionIcon = Icons.AutoMirrored.Filled.ArrowForward,
                            onAction = { showFullHistory = true }
                        )
                        Spacer(Modifier.height(8.dp))
                        if (history.isEmpty()) {
                            Text(
                                if (isAr) "لم تستمع إلى أي مقطع بعد" else "No playback history yet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                itemsIndexed(history.take(15)) { idx, track ->
                                    SquareArtworkCard(
                                        track = track,
                                        isPlaying = currentTrack?.uid == track.uid,
                                        onClick = { vm.playback.playList(history, idx) }
                                    )
                                }
                            }
                        }
                    }

                    // Most Played Ranked List + Arrow Button
                    item {
                        SectionHeaderRow(
                            title = if (isAr) "الأكثر تشغيلاً" else "Most Played",
                            actionIcon = Icons.AutoMirrored.Filled.ArrowForward,
                            onAction = { showFullAnalytics = true }
                        )
                        Spacer(Modifier.height(8.dp))
                        if (mostPlayed.isEmpty()) {
                            Text(
                                if (isAr) "ستظهر المقاطع الأكثر تشغيلاً هنا" else "Your top played tracks will appear here",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                mostPlayed.take(5).forEachIndexed { idx, entry ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { vm.playback.playList(mostPlayed.map { it.track }, idx) },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "#${idx + 1}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.width(30.dp)
                                            )
                                            AsyncImage(
                                                model = entry.track.coverUrl,
                                                contentDescription = null,
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentScale = ContentScale.Crop
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(entry.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                                Text(entry.track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            AssistChip(
                                                onClick = { vm.playback.playList(mostPlayed.map { it.track }, idx) },
                                                label = {
                                                    Text(
                                                        if (isAr) "${entry.playCount} مرة" else "${entry.playCount} Times",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Mandatory Repository-Driven Randomized Quran Suggestions
                    item {
                        SectionHeaderRow(
                            title = if (isAr) "اقتراحات القرآن الكريم" else "Quran Suggestions",
                            actionIcon = Icons.Default.Shuffle,
                            onAction = { vm.shuffleSuggestions() }
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(quranSuggestions) { idx, track ->
                                SquareArtworkCard(
                                    track = track,
                                    isPlaying = currentTrack?.uid == track.uid,
                                    onClick = { vm.playback.playList(quranSuggestions, idx) }
                                )
                            }
                        }
                    }

                    // Mandatory Repository-Driven Randomized Lectures Suggestions
                    item {
                        SectionHeaderRow(
                            title = if (isAr) "اقتراحات المحاضرات والدروس" else "Lectures Suggestions",
                            actionIcon = Icons.Default.Shuffle,
                            onAction = { vm.shuffleSuggestions() }
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(lecturesSuggestions) { idx, track ->
                                SquareArtworkCard(
                                    track = track,
                                    isPlaying = currentTrack?.uid == track.uid,
                                    onClick = { vm.playback.playList(lecturesSuggestions, idx) }
                                )
                            }
                        }
                    }

                    // Featured Quran Reciters Shelf
                    item {
                        SectionHeaderRow(
                            title = if (isAr) "قرّاء القرآن الكريم" else "Featured Quran Reciters",
                            actionIcon = Icons.AutoMirrored.Filled.ArrowForward,
                            onAction = { onOpenTab(1) }
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(QuranApiProvider.featuredReciters.take(10)) { rec ->
                                ElevatedCard(
                                    modifier = Modifier
                                        .width(156.dp)
                                        .clickable { vm.playReciterContinuous(rec, 0) },
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            if (isAr) rec.nameAr else rec.nameEn,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            rec.riwayah,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LibraryTab.TRACKS -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TrackSortOrder.entries.forEach { order ->
                            FilterChip(
                                selected = sortOrder == order,
                                onClick = { vm.settings.setTrackSortOrder(order) },
                                label = { Text(if (isAr) order.labelAr else order.labelEn) }
                            )
                        }
                    }
                    TrackListView(
                        tracks = localTracks,
                        currentUid = currentTrack?.uid,
                        favUids = favorites.map { it.uid }.toSet(),
                        strings = strings,
                        onPlayAt = { idx, _ -> vm.playback.playList(localTracks, idx) },
                        onPlayNext = { vm.playback.playNext(it) },
                        onAddToQueue = { vm.playback.addToQueue(it) },
                        onToggleFavorite = { vm.toggleFavorite(it) },
                        onSaveToPlaylist = {},
                        onDownloadFormat = { t, fmt -> vm.downloader.enqueue(t, fmt) }
                    )
                }
            }

            LibraryTab.FOLDERS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    if (isAr) "إخفاء الصوتيات الأقل من $minDurationSec ثانية"
                                    else "Hiding audio shorter than ${minDurationSec}s",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                TextButton(onClick = onOpenSettings) {
                                    Text(if (isAr) "تعديل" else "Configure")
                                }
                            }
                        }
                    }
                    items(folders, key = { it.path }) { folder ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (folder.isExcluded) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folder.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${folder.trackCount} ${if (isAr) "مقطع" else "tracks"} • ${folder.path}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { vm.toggleFolderExclusion(folder.path) }) {
                                    Icon(
                                        if (folder.isExcluded) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = "Include/Exclude Folder"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LibraryTab.FAVORITES -> {
                TrackListView(
                    tracks = favorites,
                    currentUid = currentTrack?.uid,
                    favUids = favorites.map { it.uid }.toSet(),
                    strings = strings,
                    onPlayAt = { idx, _ -> vm.playback.playList(favorites, idx) },
                    onPlayNext = { vm.playback.playNext(it) },
                    onAddToQueue = { vm.playback.addToQueue(it) },
                    onToggleFavorite = { vm.toggleFavorite(it) },
                    onSaveToPlaylist = {},
                    onDownloadFormat = { t, fmt -> vm.downloader.enqueue(t, fmt) }
                )
            }

            LibraryTab.ARTISTS -> {
                QuranAudioScreen(vm, strings)
            }

            LibraryTab.ALBUMS, LibraryTab.TAGS, LibraryTab.MOODS, LibraryTab.GENRES, LibraryTab.PLAYLISTS -> {
                val grouped: Map<String, List<Track>> = remember(activeTab, localTracks, playlists) {
                    when (activeTab) {
                        LibraryTab.ALBUMS -> localTracks.groupBy { it.album.ifBlank { "Unknown Album" } }
                        LibraryTab.GENRES -> localTracks.groupBy { it.genre.ifBlank { it.category.ifBlank { "Audio" } } }
                        LibraryTab.MOODS -> localTracks.groupBy { it.mood.ifBlank { "Calm / Reflective" } }
                        LibraryTab.TAGS -> localTracks.groupBy { it.tags.firstOrNull() ?: "Untagged" }
                        LibraryTab.PLAYLISTS -> playlists.associate { it.name to emptyList() }
                        else -> emptyMap()
                    }
                }
                if (grouped.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(strings.noResults, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(grouped.entries.toList(), key = { it.key }) { (groupName, tracks) ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (tracks.isNotEmpty()) vm.playback.playList(tracks, 0)
                                    },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(groupName, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${tracks.size} ${if (isAr) "مقطع" else "tracks"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStatCard(
    label: String,
    count: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(count.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton(onClick = onAction, modifier = Modifier.size(32.dp)) {
            Icon(actionIcon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SquareArtworkCard(
    track: Track,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(134.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(134.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = track.coverUrl,
                contentDescription = track.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
            ) {
                Text(
                    track.source.badge,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            if (isPlaying) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FullHistoryOverlay(
    history: List<Track>,
    isAr: Boolean,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onClear: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                Text(if (isAr) "سجل التشغيل الكامل" else "Playback History", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onClear) { Text(if (isAr) "مسح" else "Clear") }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(history) { idx, t ->
                ListItem(
                    headlineContent = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(t.artist, maxLines = 1) },
                    leadingContent = {
                        AsyncImage(model = t.coverUrl, contentDescription = null, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                    },
                    modifier = Modifier.clickable { onPlay(history, idx) }
                )
            }
        }
    }
}

@Composable
private fun FullAnalyticsOverlay(
    mostPlayed: List<com.arcalc.audcalc.model.MostPlayedEntry>,
    isAr: Boolean,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
            Text(if (isAr) "إحصائيات الاستماع" else "Listening Analytics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(mostPlayed) { idx, entry ->
                ListItem(
                    headlineContent = { Text(entry.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(entry.track.artist, maxLines = 1) },
                    trailingContent = {
                        Text(if (isAr) "${entry.playCount} مرة" else "${entry.playCount} Times", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable { onPlay(mostPlayed.map { it.track }, idx) }
                )
            }
        }
    }
}
