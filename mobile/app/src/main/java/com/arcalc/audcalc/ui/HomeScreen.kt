package com.arcalc.audcalc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.providers.QuranCatalog
import com.arcalc.audcalc.providers.QuranReciter

@Composable
fun HomeScreen(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onNavigateToSearch: () -> Unit = {},
    onSaveToPlaylist: (Track) -> Unit
) {
    val selectedReciter by vm.selectedReciter.collectAsState()
    val reciterTracks by vm.reciterTracks.collectAsState()
    val reciterLoading by vm.reciterLoading.collectAsState()
    val trending by vm.trendingTracks.collectAsState()
    val currentTrack by vm.playback.currentTrack.collectAsState()
    val isPlaying by vm.playback.isPlaying.collectAsState()
    val favUids by vm.favoriteUids.collectAsState()
    val ratingDismissed by vm.ratingPromptDismissedThisLaunch.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val uriHandler = LocalUriHandler.current
    val focusManager = LocalFocusManager.current

    var showWhatsNew by remember { mutableStateOf(vm.shouldShowWhatsNew()) }

    val activeReciter = selectedReciter
    if (activeReciter != null) {
        ReciterSurahsView(
            reciter = activeReciter,
            tracks = reciterTracks,
            loading = reciterLoading,
            currentUid = currentTrack?.uid,
            favUids = favUids,
            strings = strings,
            onBack = { vm.closeReciter() },
            onPlayAll = {
                if (reciterTracks.isNotEmpty()) {
                    vm.playWithMatchedQueue(reciterTracks.first(), reciterTracks, 0)
                }
            },
            onPlayTrack = { idx, t -> vm.playWithMatchedQueue(t, reciterTracks, idx) },
            onPlayNext = { vm.playback.playNext(it) },
            onAddToQueue = { vm.playback.addToQueue(it) },
            onToggleFavorite = { vm.toggleFavorite(it) },
            onSaveToPlaylist = onSaveToPlaylist,
            onDownloadFormat = { t, fmt -> vm.downloader.enqueue(t, fmt) }
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { vm.updateSearchQueryText(it) },
                placeholder = { Text(strings.searchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focusManager.clearFocus()
                    vm.executeSearch()
                    onNavigateToSearch()
                }),
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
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
                    onNavigateToSearch()
                },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
            ) {
                Icon(Icons.Default.Search, contentDescription = strings.searchButton)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 84.dp)
        ) {
        if (showWhatsNew) {
            item {
                val pages = if (strings.isArabic) {
                    listOf(
                        "كبار قراء القرآن" to "تشغيل فوري وسريع لسور القرآن بأصوات 12 قارئاً مع متابعة تلقائية.",
                        "المصحف المرتّل و7 تصاميم للمشغّل" to "تصفح 114 سورة و30 جزءاً مع التفسير، و7 تصاميم للمشغّل وتلوين تلقائي من الغلاف.",
                        "حظر ذكي للموسيقى وبحث دون إنترنت" to "حظر شامل للموسيقى مع الحفاظ على القرآن والمحاضرات والبحث في الملفات المحفوظة."
                    )
                } else {
                    listOf(
                        "Featured Quran Reciters" to "Instant Surah playback from 12 renowned reciters right on the Home screen.",
                        "Full Mushaf & 7 Player Designs" to "Browse 114 Surahs & 30 Juz' with Tafsir, plus 7 Now-Playing designs & Palette colors.",
                        "Smart Filter & Offline Search" to "Strong music blocking with Quran/podcast protection plus instant offline file search."
                    )
                }
                val pagerState = rememberPagerState(pageCount = { pages.size })
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.whatsNewTitle, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            TextButton(onClick = {
                                showWhatsNew = false
                                vm.markWhatsNewSeen()
                            }) {
                                Text(strings.gotIt)
                            }
                        }
                        HorizontalPager(state = pagerState) { page ->
                            val (title, body) = pages[page]
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            repeat(pages.size) { i ->
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .size(if (pagerState.currentPage == i) 8.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (pagerState.currentPage == i) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Featured Quran Reciters Horizontal Shelf
        item {
            Text(
                text = strings.featuredReciters,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(QuranCatalog.reciters, key = { it.id }) { reciter ->
                    Card(
                        modifier = Modifier
                            .width(168.dp)
                            .clickable { vm.openReciter(reciter) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    modifier = Modifier.size(38.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        val tracks = QuranCatalog.buildSurahTracks(reciter, strings.isArabic)
                                        if (tracks.isNotEmpty()) {
                                            vm.playWithMatchedQueue(tracks.first(), tracks, 0)
                                        } else {
                                            vm.openReciter(reciter)
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = strings.playNow, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Text(
                                text = if (strings.isArabic) reciter.nameAr else reciter.nameEn,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (strings.isArabic) reciter.styleAr else reciter.styleEn,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Non-intrusive rating prompt (at most once per launch, NEVER while audio is playing)
        if (!ratingDismissed && !isPlaying) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.rateAppTitle, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text(strings.rateAppBody, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = {
                            vm.dismissRatingPromptThisLaunch()
                            uriHandler.openUri("https://github.com/arcalc/audcalc")
                        }) {
                            Text("GitHub")
                        }
                        IconButton(onClick = { vm.dismissRatingPromptThisLaunch() }) {
                            Icon(Icons.Default.Close, null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Trending 20 (Permissible)
        item {
            Text(
                text = strings.trendingTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        itemsIndexed(trending, key = { idx, t -> "${t.uid}_$idx" }) { idx, track ->
            TrackItemCard(
                track = track,
                isPlaying = currentTrack?.uid == track.uid,
                isFavorite = favUids.contains(track.uid),
                strings = strings,
                onPlay = { vm.playWithMatchedQueue(track, trending, idx) },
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

@Composable
private fun ReciterSurahsView(
    reciter: QuranReciter,
    tracks: List<Track>,
    loading: Boolean,
    currentUid: String?,
    favUids: Set<String>,
    strings: AppStrings,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onPlayTrack: (Int, Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onSaveToPlaylist: (Track) -> Unit,
    onDownloadFormat: (Track, String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (strings.isArabic) reciter.nameAr else reciter.nameEn,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (strings.isArabic) reciter.styleAr else reciter.styleEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(onClick = onPlayAll, enabled = tracks.isNotEmpty()) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(4.dp))
                Text(strings.playNow)
            }
        }
        if (loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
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
                    onPlay = { onPlayTrack(idx, track) },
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
