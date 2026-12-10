package com.arcalc.audcalc.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track

@Composable
fun SearchScreen(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onSaveToPlaylist: (Track) -> Unit
) {
    val query by vm.searchQuery.collectAsState()
    val selectedFilter by vm.selectedFilter.collectAsState()
    val isSearching by vm.isSearching.collectAsState()
    val hasSearched by vm.hasSearched.collectAsState()
    val results by vm.searchResults.collectAsState()
    val notice by vm.searchNotice.collectAsState()
    val history by vm.searchHistory.collectAsState()
    val currentTrack by vm.playback.currentTrack.collectAsState()
    val favUids by vm.favoriteUids.collectAsState()
    val autoPlayOnSearch by vm.settings.autoPlayOnSearch.collectAsState()
    val focusManager = LocalFocusManager.current

    val providerLabel = when (selectedFilter) {
        SearchFilter.ALL -> strings.allSources
        SearchFilter.QURAN -> strings.quranFilter
        SearchFilter.YOUTUBE -> Source.YouTube.displayName
        SearchFilter.SOUNDCLOUD -> Source.SoundCloud.displayName
        SearchFilter.SPOTIFY -> Source.Spotify.displayName
        SearchFilter.LOCAL -> strings.localFilter
    }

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
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                    label = {
                        Text(
                            text = label,
                            maxLines = 1,
                            softWrap = false,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                )
            }
            FilterChip(
                selected = autoPlayOnSearch,
                onClick = { vm.setAutoPlayOnSearch(!autoPlayOnSearch) },
                leadingIcon = {
                    Icon(
                        imageVector = if (autoPlayOnSearch) Icons.Default.PlayCircle else Icons.Default.PauseCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = if (autoPlayOnSearch) strings.autoPlayOn else strings.autoPlayOff,
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            )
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

        when {
            isSearching && results.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = strings.searchingProviderFormat.format(providerLabel),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            query.isBlank() || !hasSearched -> {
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
            }
            results.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Default.SearchOff,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = strings.noResultsOnProviderFormat.format(providerLabel),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (selectedFilter != SearchFilter.ALL) {
                            Button(onClick = {
                                vm.selectSearchFilter(SearchFilter.ALL)
                                vm.executeSearch()
                            }) {
                                Text(strings.searchAllSources)
                            }
                        }
                    }
                }
            }
            else -> {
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
}
