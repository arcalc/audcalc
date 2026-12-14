package com.arcalc.audcalc.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.arcalc.audcalc.AudcalcApp
import com.arcalc.audcalc.BuildConfig
import com.arcalc.audcalc.core.BackupManager
import com.arcalc.audcalc.data.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import com.arcalc.audcalc.model.*
import com.arcalc.audcalc.player.EqAudioEngine
import com.arcalc.audcalc.providers.BlocklistStatus
import com.arcalc.audcalc.providers.PlaylistExtractionResult
import com.arcalc.audcalc.providers.ContentFilter
import com.arcalc.audcalc.providers.SearchSuggestionsProvider
import com.arcalc.audcalc.providers.QuranCatalog
import com.arcalc.audcalc.providers.FeaturedReciter
import com.arcalc.audcalc.providers.QuranApiProvider
import com.arcalc.audcalc.providers.QuranReciter
import com.arcalc.audcalc.providers.ArchiveOrgProvider
import com.arcalc.audcalc.providers.SuggestionsSyncManager
import com.arcalc.audcalc.player.NatureSoundEngine
import com.arcalc.audcalc.theme.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchFilter { ALL, QURAN, ARCHIVE_ORG, YOUTUBE, SOUNDCLOUD, SPOTIFY, LOCAL }

object EqPresets {
    val presets: Map<String, List<Double>> = linkedMapOf(
        "Flat" to listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
        "Podcast / Voice" to listOf(-4.0, -2.0, 0.0, 2.0, 4.0, 4.0, 3.0, 1.0, -1.0, -2.0),
        "Vocal Clarity" to listOf(-2.0, -1.0, 0.0, 1.5, 3.5, 4.0, 3.0, 1.5, 0.0, -1.0),
        "Bass Boost" to listOf(6.0, 5.0, 4.0, 2.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
        "Treble Boost" to listOf(0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 2.5, 4.0, 5.0, 5.5),
        "Acoustic" to listOf(2.0, 1.5, 1.0, 0.5, 1.5, 1.5, 2.0, 2.5, 2.0, 1.0),
        "Classical" to listOf(3.0, 2.0, 1.0, 0.0, -1.0, -1.0, 0.0, 1.5, 2.5, 3.0),
        "Warm Lounge" to listOf(3.5, 3.0, 2.0, 0.5, -0.5, 0.0, 0.5, 1.0, 1.5, 1.0)
    )
}

class AudcalcViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AudcalcApp
    val settings = app.settings
    val db = app.database
    val providers = app.providers
    val playback = app.playback
    val downloader = app.downloader

    // Home: Trending 20 (instant pre-seeded Quran fallback + non-blocking fast online enrichment)
    private val _trendingTracks = MutableStateFlow(QuranCatalog.fallbackTrending)
    val trendingTracks: StateFlow<List<Track>> = _trendingTracks.asStateFlow()

    private val _selectedReciter = MutableStateFlow<QuranReciter?>(null)
    val selectedReciter: StateFlow<QuranReciter?> = _selectedReciter.asStateFlow()

    private val _reciterTracks = MutableStateFlow<List<Track>>(emptyList())
    val reciterTracks: StateFlow<List<Track>> = _reciterTracks.asStateFlow()

    private val _reciterLoading = MutableStateFlow(false)
    val reciterLoading: StateFlow<Boolean> = _reciterLoading.asStateFlow()

    private val _ratingPromptDismissedThisLaunch = MutableStateFlow(false)
    val ratingPromptDismissedThisLaunch: StateFlow<Boolean> = _ratingPromptDismissedThisLaunch.asStateFlow()

    // Search state (NO auto-search on typing; only explicit executeSearch or provider tab switch with query)
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(SearchFilter.ALL)
    val selectedFilter: StateFlow<SearchFilter> = _selectedFilter.asStateFlow()

    private val _selectedSource = MutableStateFlow<Source?>(null) // null = All
    val selectedSource: StateFlow<Source?> = _selectedSource.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _hasSearched = MutableStateFlow(false)
    val hasSearched: StateFlow<Boolean> = _hasSearched.asStateFlow()

    private var lastSearchedQuery: String = ""
    private val searchedFiltersForQuery = mutableSetOf<SearchFilter>()

    private val _allSearchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults: StateFlow<List<Track>> = combine(_allSearchResults, _selectedFilter) { all, filter ->
        filterTracksFor(all, filter)
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private fun filterTracksFor(all: List<Track>, filter: SearchFilter): List<Track> = when (filter) {
        SearchFilter.ALL -> all
        SearchFilter.QURAN -> all.filter {
            it.category.equals("Quran", ignoreCase = true) ||
                it.id.startsWith("quran_") ||
                it.title.contains("سورة") ||
                it.title.contains("Surah", ignoreCase = true)
        }
        SearchFilter.ARCHIVE_ORG -> all.filter { it.source == Source.ArchiveOrg }
        SearchFilter.YOUTUBE -> all.filter { it.source == Source.YouTube || it.source == Source.YouTubeMusic }
        SearchFilter.SOUNDCLOUD -> all.filter { it.source == Source.SoundCloud }
        SearchFilter.SPOTIFY -> all.filter { it.source == Source.Spotify }
        SearchFilter.LOCAL -> all.filter { it.source == Source.Local }
    }

    private val _searchNotice = MutableStateFlow<String?>(null)
    val searchNotice: StateFlow<String?> = _searchNotice.asStateFlow()

    private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val searchSuggestions: StateFlow<List<String>> = _searchSuggestions.asStateFlow()
    private var suggestionJob: Job? = null

    val blocklistStatus: StateFlow<BlocklistStatus> = ContentFilter.status
    val autoPlayOnSearch: StateFlow<Boolean> = settings.autoPlayOnSearch
    private val _isSyncingBlocklist = MutableStateFlow(false)
    val isSyncingBlocklist: StateFlow<Boolean> = _isSyncingBlocklist.asStateFlow()

    fun syncBlocklistNow() {
        if (_isSyncingBlocklist.value) return
        _isSyncingBlocklist.value = true
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { ContentFilter.syncRemoteBlocklist(app, force = true) }
            _isSyncingBlocklist.value = false
        }
    }

    fun setAutoPlayOnSearch(enabled: Boolean) {
        settings.setAutoPlayOnSearch(enabled)
    }

    fun addCustomBlockedTerm(term: String) {
        val updated = (settings.customBlockedTerms.value + term.trim()).distinct()
        settings.setCustomBlockedTerms(updated)
        ContentFilter.setCustomBlockedTerms(updated)
    }

    fun removeCustomBlockedTerm(term: String) {
        val updated = settings.customBlockedTerms.value.filterNot { it.equals(term, ignoreCase = true) }
        settings.setCustomBlockedTerms(updated)
        ContentFilter.setCustomBlockedTerms(updated)
    }

    fun computeCacheSizeLabel(): String {
        val imgDir = app.cacheDir.resolve("image_cache")
        val totalBytes = imgDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val mb = totalBytes / (1024.0 * 1024.0)
        return "%.1f MB".format(mb)
    }

    fun clearCoverAndStreamCache() {
        runCatching {
            app.cacheDir.resolve("image_cache").deleteRecursively()
        }
    }

    private var searchJob: Job? = null

    val searchHistory: StateFlow<List<SearchHistoryEntity>> = db.dao()
        .observeSearchHistory()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // Library flows
    val favorites: StateFlow<List<Track>> = db.dao().observeFavorites()
        .map { list -> list.mapNotNull { AppDatabase.trackFromJsonString(it.trackJson) } }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val favoriteUids: StateFlow<Set<String>> = favorites
        .map { list -> list.map { it.uid }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptySet())

    val playlists: StateFlow<List<PlaylistEntity>> = db.dao().observePlaylists()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val history: StateFlow<List<Track>> = db.dao().observeHistory()
        .map { list ->
            val seen = HashSet<String>()
            list.mapNotNull { AppDatabase.trackFromJsonString(it.trackJson) }
                .filter { seen.add(it.uid) }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _localTracks = MutableStateFlow<List<Track>>(emptyList())
    val localTracks: StateFlow<List<Track>> = _localTracks.asStateFlow()

    // Lyrics
    private val _lyricsLines = MutableStateFlow<List<LyricLine>>(emptyList())
    val lyricsLines: StateFlow<List<LyricLine>> = _lyricsLines.asStateFlow()

    private val _lyricsRawText = MutableStateFlow("")
    val lyricsRawText: StateFlow<String> = _lyricsRawText.asStateFlow()

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading.asStateFlow()

    // Themes
    private val _allThemes = MutableStateFlow(ThemeManager.loadAllThemes(application))
    val allThemes: StateFlow<List<ThemeDefinition>> = _allThemes.asStateFlow()

    val activeTheme: StateFlow<ThemeDefinition> = combine(settings.themeId, _allThemes) { id, list ->
        list.firstOrNull { it.id == id } ?: list.first()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeManager.builtInThemes.first())

    init {
        refreshTrendingAsync()
    }

    fun refreshTrendingAsync() {
        viewModelScope.launch {
            val isAr = settings.language.value == "ar"
            val list = providers.fetchTrendingPermissible(isAr)
            if (list.isNotEmpty()) {
                _trendingTracks.value = list
            }
        }
    }

    fun openReciter(reciter: FeaturedReciter) = openReciter(reciter.toQuranReciter())

    fun openReciter(reciter: QuranReciter) {
        _selectedReciter.value = reciter
        val isAr = settings.language.value == "ar"
        val seeded = QuranCatalog.buildSurahTracks(reciter, isAr)
        _reciterTracks.value = seeded
        if (seeded.isEmpty() && providers.isNetworkAvailable()) {
            _reciterLoading.value = true
            viewModelScope.launch {
                val online = providers.search("تلاوة ${reciter.nameAr}", listOf(Source.YouTube), limitPerSource = 15)
                _reciterTracks.value = online
                _reciterLoading.value = false
            }
        }
    }

    fun closeReciter() {
        _selectedReciter.value = null
        _reciterTracks.value = emptyList()
    }

    fun playWithMatchedQueue(track: Track, contextList: List<Track>, startIndex: Int) {
        val hideVids = settings.hideVideos.value
        val filteredList = if (hideVids) {
            // Even with Hide Videos enabled, keep a full audio mix instead of a single track
            contextList.map { it.copy(hasVideo = false) }
        } else {
            contextList
        }
        if (hideVids) playback.setVideoMode(false)
        playback.playTrack(track, filteredList, startIndex, allowLocalBypass = (track.source == Source.Local))
    }

    fun updateSearchQueryText(text: String) {
        _searchQuery.value = text
        suggestionJob?.cancel()
        if (text.isBlank()) {
            searchJob?.cancel()
            _isSearching.value = false
            _hasSearched.value = false
            _allSearchResults.value = emptyList()
            _searchNotice.value = null
            _searchSuggestions.value = emptyList()
            lastSearchedQuery = ""
            searchedFiltersForQuery.clear()
        } else {
            _hasSearched.value = false
            val qTrim = text.trim()
            if (qTrim.length >= 2 && settings.liveSearchSuggestionsEnabled.value) {
                suggestionJob = viewModelScope.launch {
                    delay(250L)
                    val hist = searchHistory.value.map { it.query }
                    val isAr = settings.language.value == "ar"
                    _searchSuggestions.value = SearchSuggestionsProvider.fetchSuggestions(qTrim, hist, isAr)
                }
            } else {
                _searchSuggestions.value = emptyList()
            }
        }
    }

    fun selectSearchFilter(filter: SearchFilter) {
        _selectedFilter.value = filter
        _selectedSource.value = when (filter) {
            SearchFilter.YOUTUBE -> Source.YouTube
            SearchFilter.SOUNDCLOUD -> Source.SoundCloud
            SearchFilter.SPOTIFY -> Source.Spotify
            SearchFilter.LOCAL -> Source.Local
            else -> null
        }
        val q = _searchQuery.value.trim()
        if (q.isNotEmpty()) {
            val sameQuery = q.equals(lastSearchedQuery, ignoreCase = true)
            val alreadySearchedFilter = sameQuery && (searchedFiltersForQuery.contains(filter) || searchedFiltersForQuery.contains(SearchFilter.ALL))
            val hasCachedResults = filterTracksFor(_allSearchResults.value, filter).isNotEmpty()
            if (!alreadySearchedFilter && !hasCachedResults) {
                executeSearch(_searchQuery.value)
            }
        }
    }

    fun selectSourceFilter(source: Source?) {
        val mapped = when (source) {
            Source.YouTube, Source.YouTubeMusic -> SearchFilter.YOUTUBE
            Source.SoundCloud -> SearchFilter.SOUNDCLOUD
            Source.Spotify -> SearchFilter.SPOTIFY
            Source.Local -> SearchFilter.LOCAL
            Source.ArchiveOrg, Source.MP3Quran, Source.QuranicAudio, Source.Islamway, Source.CustomRepo, null -> SearchFilter.ALL
        }
        selectSearchFilter(mapped)
    }

    fun executeSearch(explicitQuery: String = _searchQuery.value) {
        val q = explicitQuery.trim()
        _searchQuery.value = explicitQuery
        if (q.isEmpty()) {
            _hasSearched.value = false
            return
        }

        if (providers.isPlaylistUrl(q)) {
            openPlaylistUrl(q)
            return
        }
        searchJob?.cancel()
        suggestionJob?.cancel()
        _searchSuggestions.value = emptyList()
        _hasSearched.value = true
        if (ContentFilter.isMusicQuery(q)) {
            _isSearching.value = false
            _allSearchResults.value = emptyList()
            _searchNotice.value = "MUSIC_BLOCKED"
            return
        }

        val sameQuery = q.equals(lastSearchedQuery, ignoreCase = true)
        if (!sameQuery) {
            lastSearchedQuery = q
            searchedFiltersForQuery.clear()
            _allSearchResults.value = emptyList()
        }

        _searchNotice.value = null
        _isSearching.value = true

        searchJob = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val existing = db.dao().findSearchQuery(q)
                db.dao().upsertSearchQuery(
                    SearchHistoryEntity(
                        id = existing?.id ?: 0,
                        query = q,
                        updatedAt = System.currentTimeMillis(),
                        useCount = (existing?.useCount ?: 0) + 1
                    )
                )
                db.dao().trimSearchHistory()
            }

            val activeFilter = _selectedFilter.value
            if (activeFilter == SearchFilter.LOCAL) {
                val localMatches = withContext(Dispatchers.IO) {
                    val scanned = providers.scanLocalMedia()
                    _localTracks.value = scanned
                    scanned.filter { it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true) }
                }
                searchedFiltersForQuery.add(SearchFilter.LOCAL)
                mergeSearchResults(localMatches)
                _isSearching.value = false
                maybeAutoPlayFirstResult(localMatches)
                return@launch
            }

            if (activeFilter == SearchFilter.QURAN) {
                val isAr = settings.language.value == "ar"
                val quranMatches = withContext(Dispatchers.IO) {
                    val reciterPool = QuranApiProvider.featuredReciters.flatMap { r ->
                        QuranCatalog.buildSurahTracks(r.toQuranReciter(), isAr)
                    }
                    val direct = (reciterPool + QuranCatalog.fallbackTrending).filter { t ->
                        t.title.contains(q, ignoreCase = true) || t.artist.contains(q, ignoreCase = true)
                    }.distinctBy { it.uid }
                    if (direct.isNotEmpty() || !providers.isNetworkAvailable()) direct
                    else providers.search("قرآن $q", listOf(Source.YouTube), limitPerSource = 12)
                        .map { it.copy(category = "Quran") }
                }
                searchedFiltersForQuery.add(SearchFilter.QURAN)
                mergeSearchResults(quranMatches)
                _isSearching.value = false
                maybeAutoPlayFirstResult(quranMatches)
                return@launch
            }

            if (!providers.isNetworkAvailable()) {
                _searchNotice.value = "OFFLINE_SEARCH"
                val offlineMatches = searchOfflineCatalog(q)
                _allSearchResults.value = offlineMatches
                _isSearching.value = false
                maybeAutoPlayFirstResult(offlineMatches)
                return@launch
            }

            val sources = when (activeFilter) {
                SearchFilter.YOUTUBE -> listOf(Source.YouTube, Source.YouTubeMusic)
                SearchFilter.SOUNDCLOUD -> listOf(Source.SoundCloud)
                SearchFilter.SPOTIFY -> listOf(Source.Spotify)
                else -> listOf(Source.YouTube, Source.SoundCloud, Source.Spotify)
            }
            val rawResults = providers.search(q, sources, limitPerSource = 14)
            val normalized = if (settings.hideVideos.value) {
                rawResults.map { it.copy(hasVideo = false) }
            } else {
                rawResults
            }
            searchedFiltersForQuery.add(activeFilter)
            mergeSearchResults(normalized)
            _isSearching.value = false
            maybeAutoPlayFirstResult(normalized)
        }
    }

    private fun maybeAutoPlayFirstResult(candidates: List<Track>) {
        if (!settings.autoPlayOnSearch.value) return
        val clean = candidates.filterNot { ContentFilter.isMusicTrack(it, allowLocalBypass = (it.source == Source.Local)) }
        val first = clean.firstOrNull() ?: return
        playWithMatchedQueue(first, clean, 0)
    }

    private fun mergeSearchResults(incoming: List<Track>) {
        if (incoming.isEmpty()) return
        val existing = _allSearchResults.value
        val seen = HashSet<String>()
        val merged = mutableListOf<Track>()
        for (t in incoming) {
            if (seen.add(t.uid)) merged.add(t)
        }
        for (t in existing) {
            if (seen.add(t.uid)) merged.add(t)
        }
        _allSearchResults.value = merged
    }

    private suspend fun searchOfflineCatalog(query: String): List<Track> = withContext(Dispatchers.IO) {
        val qLower = query.lowercase()
        val seen = HashSet<String>()
        val pool = mutableListOf<Track>()

        val local = providers.scanLocalMedia()
        _localTracks.value = local
        pool.addAll(local)

        db.dao().getFavoritesSnapshot().mapNotNullTo(pool) { AppDatabase.trackFromJsonString(it.trackJson) }
        db.dao().getHistorySnapshot().mapNotNullTo(pool) { AppDatabase.trackFromJsonString(it.trackJson) }
        pool.addAll(QuranCatalog.fallbackTrending)

        pool.filter { t ->
            seen.add(t.uid) &&
                (t.title.contains(qLower, ignoreCase = true) || t.artist.contains(qLower, ignoreCase = true))
        }
    }

    fun handleSharedOrDeepLink(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        if (clean.startsWith("audcalc://home/quran")) return "HOME_QURAN"
        if (clean.startsWith("audcalc://search")) return "SEARCH"
        val urlMatch = Regex("""https?://\S+""", RegexOption.IGNORE_CASE).find(clean)?.value
            ?.trimEnd(',', '.', ')', ']', '"', '\'')
        if (!urlMatch.isNullOrBlank()) {
            handleSharedUrl(urlMatch)
            return "SHARED_URL"
        }
        return null
    }

    fun handleSharedUrl(url: String) {
        val clean = url.trim()
        if (clean.isBlank()) return
        if (providers.isPlaylistUrl(clean)) {
            openPlaylistUrl(clean)
            return
        }
        viewModelScope.launch {
            _isLoadingPlaylist.value = true
            val track = providers.resolveSingleSharedUrl(clean)
            _isLoadingPlaylist.value = false
            if (track == null) {
                _searchQuery.value = clean
                executeSearch(clean)
                return@launch
            }
            if (ContentFilter.isBlockedTrack(track) || ContentFilter.isMusicQuery(track.title)) {
                _shareMessage.value = "MUSIC_BLOCKED"
                return@launch
            }
            playback.playTrack(track, listOf(track), 0)
        }
    }

    fun openPlaylistUrl(url: String) {
        viewModelScope.launch {
            _isLoadingPlaylist.value = true
            val result = providers.extractPlaylist(url)
            _isLoadingPlaylist.value = false
            if (result == null) {
                _shareMessage.value = "PLAYLIST_LOAD_FAILED"
            } else if (result.cleanTracks.isEmpty()) {
                _shareMessage.value = "MUSIC_BLOCKED"
            } else {
                _pendingPlaylist.value = result
            }
        }
    }

    fun dismissPendingPlaylist() {
        _pendingPlaylist.value = null
    }

    fun clearShareMessage() {
        _shareMessage.value = null
    }

    fun downloadPlaylistTracks(tracks: List<Track>, formatKey: String, playlistTitle: String) {
        downloader.enqueueBatch(tracks, formatKey, playlistTitle)
    }

    fun playPlaylistTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        playWithMatchedQueue(tracks.first(), tracks, 0)
    }

    fun savePlaylistToLibrary(name: String, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val cleanName = name.trim().ifBlank { "Playlist" }
        viewModelScope.launch(Dispatchers.IO) {
            val pid = db.dao().insertPlaylist(PlaylistEntity(name = cleanName, createdAt = System.currentTimeMillis()))
            tracks.forEachIndexed { idx, t ->
                db.dao().insertPlaylistTrack(
                    PlaylistTrackEntity(
                        playlistId = pid,
                        uid = t.uid,
                        position = idx,
                        trackJson = t.toJson().toString()
                    )
                )
            }
        }
    }

    fun deleteSearchHistoryItem(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.dao().deleteSearchQuery(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            db.dao().clearSearchHistory()
        }
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch(Dispatchers.IO) {
            if (db.dao().isFavorite(track.uid)) {
                db.dao().deleteFavorite(track.uid)
            } else {
                db.dao().insertFavorite(
                    FavoriteEntity(
                        uid = track.uid,
                        trackJson = track.toJson().toString(),
                        addedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun createPlaylist(name: String, initialTrack: Track? = null) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val id = db.dao().insertPlaylist(PlaylistEntity(name = clean, createdAt = System.currentTimeMillis()))
            if (initialTrack != null && !ContentFilter.isBlockedTrack(initialTrack)) {
                db.dao().insertPlaylistTrack(
                    PlaylistTrackEntity(
                        playlistId = id,
                        position = 0,
                        uid = initialTrack.uid,
                        trackJson = initialTrack.toJson().toString()
                    )
                )
            }
        }
    }

    fun renamePlaylist(id: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.dao().renamePlaylist(id, clean)
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.dao().deletePlaylistTracks(id)
            db.dao().deletePlaylist(id)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: Track) {
        if (ContentFilter.isBlockedTrack(track)) return
        viewModelScope.launch(Dispatchers.IO) {
            val nextPos = db.dao().maxPlaylistPosition(playlistId) + 1
            db.dao().insertPlaylistTrack(
                PlaylistTrackEntity(
                    playlistId = playlistId,
                    position = nextPos,
                    uid = track.uid,
                    trackJson = track.toJson().toString()
                )
            )
        }
    }

    suspend fun getPlaylistTracks(playlistId: Long): List<Track> = withContext(Dispatchers.IO) {
        db.dao().getPlaylistTracks(playlistId)
            .mapNotNull { AppDatabase.trackFromJsonString(it.trackJson) }
            .filterNot { ContentFilter.isMusicTrack(it, allowLocalBypass = (it.source == Source.Local)) }
    }

    fun importM3uPlaylist(name: String, m3uContent: String) {
        val tracks = ContentFilter.filterTracks(PlaylistSerializer.importM3u8(m3uContent))
        if (tracks.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val id = db.dao().insertPlaylist(
                PlaylistEntity(name = name.ifBlank { "Imported Playlist" }, createdAt = System.currentTimeMillis())
            )
            tracks.forEachIndexed { idx, t ->
                db.dao().insertPlaylistTrack(
                    PlaylistTrackEntity(
                        playlistId = id,
                        position = idx,
                        uid = t.uid,
                        trackJson = t.toJson().toString()
                    )
                )
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            db.dao().clearHistory()
        }
    }

    fun scanLocalMedia() {
        viewModelScope.launch(Dispatchers.IO) {
            _localTracks.value = providers.scanLocalMedia()
        }
    }

    fun loadLyricsForCurrentTrack() {
        val track = playback.currentTrack.value ?: return
        _lyricsLoading.value = true
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { db.dao().getLyrics(track.uid) }
            val text = if (!cached.isNullOrBlank()) {
                cached
            } else {
                val fetched = providers.fetchLyricsOrDescription(track)
                if (fetched.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        db.dao().putLyrics(LyricsEntity(track.uid, fetched, System.currentTimeMillis()))
                    }
                }
                fetched
            }
            _lyricsRawText.value = text
            _lyricsLines.value = parseLrcLines(text)
            _lyricsLoading.value = false
        }
    }

    fun resetLyricsState() {
        _lyricsLines.value = emptyList()
        _lyricsRawText.value = ""
    }

    private fun parseLrcLines(text: String): List<LyricLine> {
        val rx = Regex("""^\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]\s*(.*)$""")
        val out = mutableListOf<LyricLine>()
        for (line in text.lines()) {
            val m = rx.matchEntire(line.trim()) ?: continue
            val min = m.groupValues[1].toLongOrNull() ?: 0L
            val sec = m.groupValues[2].toLongOrNull() ?: 0L
            val msPart = m.groupValues[3]
            val ms = when (msPart.length) {
                1 -> (msPart.toLongOrNull() ?: 0L) * 100L
                2 -> (msPart.toLongOrNull() ?: 0L) * 10L
                3 -> msPart.toLongOrNull() ?: 0L
                else -> 0L
            }
            val txt = m.groupValues[4].trim()
            if (txt.isNotEmpty()) {
                out.add(LyricLine(timeMs = min * 60_000L + sec * 1_000L + ms, text = txt))
            }
        }
        return out
    }

    fun setSpatialMode(mode: SpatialMode) {
        settings.setSpatialMode(mode)
        EqAudioEngine.applySpatial(mode)
    }

    fun dismissRatingPromptThisLaunch() {
        _ratingPromptDismissedThisLaunch.value = true
    }

    fun shouldShowWhatsNew(): Boolean = settings.whatsNewSeenVersion.value != BuildConfig.VERSION_NAME

    fun markWhatsNewSeen() {
        settings.markWhatsNewSeen(BuildConfig.VERSION_NAME)
    }

    // EQ
    fun applyEqPreset(name: String) {
        val gains = EqPresets.presets[name] ?: return
        val preamp = settings.eqPreamp.value
        settings.setEq(name, gains, preamp)
        EqAudioEngine.apply(gains, preamp)
    }

    fun updateEqBand(index: Int, gainDb: Double) {
        val list = settings.eqGains.value.toMutableList()
        if (index in 0 until 10) {
            list[index] = gainDb.coerceIn(-12.0, 12.0)
            val preamp = settings.eqPreamp.value
            settings.setEq("Custom", list, preamp)
            EqAudioEngine.apply(list, preamp)
        }
    }

    fun updatePreamp(preampDb: Double) {
        val gains = settings.eqGains.value
        val preset = settings.eqPreset.value
        settings.setEq(preset, gains, preampDb)
        EqAudioEngine.apply(gains, preampDb)
    }

    fun resetEq() {
        val flat = List(10) { 0.0 }
        settings.setEq("Flat", flat, 0.0)
        EqAudioEngine.apply(flat, 0.0)
    }

    fun importCustomTheme(jsonText: String): Boolean {
        val imported = ThemeManager.importCustomThemeJson(app, jsonText) ?: return false
        _allThemes.value = ThemeManager.loadAllThemes(app)
        settings.setThemeId(imported.id)
        return true
    }

    fun setPlayerDesign(design: PlayerDesign) {
        settings.setPlayerDesign(design)
    }

    fun setCrossfadeSec(sec: Int) {
        settings.setCrossfadeSec(sec)
    }

    fun setLoudnessNorm(enabled: Boolean) {
        settings.setLoudnessNorm(enabled)
        EqAudioEngine.applyLoudnessNorm(enabled)
    }

    fun setPlaybackSpeed(speed: Float) {
        settings.setPlaybackSpeed(speed)
        playback.setSpeed(speed)
    }

    suspend fun exportBackupJson(): String = BackupManager.exportJson(db, settings)

    suspend fun importBackupJson(raw: String): Boolean = BackupManager.importJson(raw, db, settings)

    private val natureSoundEngine = NatureSoundEngine(viewModelScope)

    // v4.0 Mandatory Repository-Driven Randomized Suggestions
    private val _quranSuggestions = MutableStateFlow<List<Track>>(emptyList())
    val quranSuggestions: StateFlow<List<Track>> = _quranSuggestions.asStateFlow()

    private val _lecturesSuggestions = MutableStateFlow<List<Track>>(emptyList())
    val lecturesSuggestions: StateFlow<List<Track>> = _lecturesSuggestions.asStateFlow()

    // v4.0 Audio-Only Quran & Hundreds of Reciters Search
    private val _liveReciters = MutableStateFlow(QuranApiProvider.featuredReciters)
    val liveReciters: StateFlow<List<FeaturedReciter>> = _liveReciters.asStateFlow()

    private val _sheikhSearchQuery = MutableStateFlow("")
    val sheikhSearchQuery: StateFlow<String> = _sheikhSearchQuery.asStateFlow()

    private val _riwayahFilter = MutableStateFlow("All")
    val riwayahFilter: StateFlow<String> = _riwayahFilter.asStateFlow()

    val filteredReciters: StateFlow<List<FeaturedReciter>> = combine(
        _liveReciters, _sheikhSearchQuery, _riwayahFilter
    ) { reciters, q, riw ->
        QuranApiProvider.searchReciters(reciters, q, riw)
    }.stateIn(viewModelScope, SharingStarted.Lazily, QuranApiProvider.featuredReciters)

    // v4.0 Most Played Analytics
    val mostPlayed: StateFlow<List<MostPlayedEntry>> = db.dao().observeMostPlayed()
        .map { rows ->
            rows.mapNotNull { row ->
                AppDatabase.trackFromJsonString(row.trackJson)?.let {
                    MostPlayedEntry(it, row.playCount, row.lastPlayedAt)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // v4.0 Local Media, Folders & Min-Duration Filter
    private val _rawLocalTracks = MutableStateFlow<List<Track>>(emptyList())
    val filteredLocalTracks: StateFlow<List<Track>> = combine(
        _rawLocalTracks,
        settings.includedFolders,
        settings.excludedFolders,
        settings.minAudioDurationSec,
        settings.trackSortOrder
    ) { tracks, inc, exc, minSec, sortOrder ->
        val minMs = minSec * 1000L
        val filtered = tracks.filter { t ->
            val durOk = minMs <= 0L || t.durationMs >= minMs
            val folder = t.folderPath.ifBlank { t.album }
            val incOk = inc.isEmpty() || inc.any { folder.startsWith(it, ignoreCase = true) }
            val excOk = exc.none { folder.startsWith(it, ignoreCase = true) }
            durOk && incOk && excOk
        }
        when (sortOrder) {
            TrackSortOrder.DATE_ADDED -> filtered.sortedByDescending { it.dateAddedSec }
            TrackSortOrder.DATE_MODIFIED -> filtered.sortedByDescending { it.dateModifiedSec }
            TrackSortOrder.TITLE -> filtered.sortedBy { it.title.lowercase() }
            TrackSortOrder.DURATION -> filtered.sortedByDescending { it.durationMs }
            TrackSortOrder.ARTIST -> filtered.sortedBy { it.artist.lowercase() }
            TrackSortOrder.FOLDER -> filtered.sortedBy { it.folderPath.lowercase() }
            TrackSortOrder.GENRE -> filtered.sortedBy { it.genre.lowercase() }
            TrackSortOrder.TAGS -> filtered.sortedBy { it.tags.firstOrNull().orEmpty().lowercase() }
            TrackSortOrder.MOODS -> filtered.sortedBy { it.mood.lowercase() }
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val localFolders: StateFlow<List<FolderInfo>> = combine(
        _rawLocalTracks, settings.includedFolders, settings.excludedFolders
    ) { tracks, inc, exc ->
        tracks.groupBy { it.folderPath.ifBlank { "Music" } }
            .map { (path, list) ->
                FolderInfo(
                    path = path,
                    name = path.trimEnd('/').substringAfterLast('/').ifBlank { path },
                    trackCount = list.size,
                    totalDurationMs = list.sumOf { it.durationMs },
                    isIncluded = inc.isEmpty() || inc.any { path.startsWith(it, ignoreCase = true) },
                    isExcluded = exc.any { path.startsWith(it, ignoreCase = true) }
                )
            }
            .sortedByDescending { it.trackCount }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // v4.0 Multiple Independent Queues (Musicolet-style)
    private val _queueSessions = MutableStateFlow(listOf(QueueSession("default", "Main Queue")))
    val queueSessions: StateFlow<List<QueueSession>> = _queueSessions.asStateFlow()
    private val _activeQueueId = MutableStateFlow("default")
    val activeQueueId: StateFlow<String> = _activeQueueId.asStateFlow()

    init {
        initV4Features()
    }

    private fun initV4Features() {
        val localQ = SuggestionsSyncManager.loadLocalOrAsset(app, "quran", "quran_suggestions.json")
        val localL = SuggestionsSyncManager.loadLocalOrAsset(app, "lectures", "lectures_suggestions.json")
        _quranSuggestions.value = localQ.items.shuffled()
        _lecturesSuggestions.value = localL.items.shuffled()
        SuggestionsSyncManager.scheduleMandatorySync(app)
        viewModelScope.launch {
            val (qBundle, lBundle) = SuggestionsSyncManager.syncAllWithEtag(app, settings)
            if (qBundle.items.isNotEmpty()) _quranSuggestions.value = qBundle.items.shuffled()
            if (lBundle.items.isNotEmpty()) _lecturesSuggestions.value = lBundle.items.shuffled()
        }
        viewModelScope.launch(Dispatchers.IO) {
            _rawLocalTracks.value = providers.scanLocalMedia()
            val allRec = QuranApiProvider.fetchAllQuranReciters()
            if (allRec.isNotEmpty()) _liveReciters.value = allRec
        }
        viewModelScope.launch {
            combine(settings.natureSoundType, settings.natureSoundVolume) { t, v -> t to v }
                .collect { (t, v) -> natureSoundEngine.update(t, v) }
        }
    }

    private val _pendingPlaylist = MutableStateFlow<PlaylistExtractionResult?>(null)
    val pendingPlaylist: StateFlow<PlaylistExtractionResult?> = _pendingPlaylist.asStateFlow()

    private val _isLoadingPlaylist = MutableStateFlow(false)
    val isLoadingPlaylist: StateFlow<Boolean> = _isLoadingPlaylist.asStateFlow()

    private val _shareMessage = MutableStateFlow<String?>(null)
    val shareMessage: StateFlow<String?> = _shareMessage.asStateFlow()

    private val _updateStatus = MutableStateFlow<String?>(null)
    val updateStatus: StateFlow<String?> = _updateStatus.asStateFlow()

    private val _updateDownloadUrl = MutableStateFlow<String?>(null)
    val updateDownloadUrl: StateFlow<String?> = _updateDownloadUrl.asStateFlow()

    fun shuffleSuggestions() {
        _quranSuggestions.value = _quranSuggestions.value.shuffled()
        _lecturesSuggestions.value = _lecturesSuggestions.value.shuffled()
    }

    fun setSheikhSearchQuery(q: String) {
        _sheikhSearchQuery.value = q
    }

    fun setRiwayahFilter(riw: String) {
        _riwayahFilter.value = riw
    }

    fun refreshLiveReciters() {
        viewModelScope.launch {
            _liveReciters.value = QuranApiProvider.fetchAllQuranReciters()
        }
    }

    fun playReciterContinuous(reciter: FeaturedReciter, startSurahIndex: Int = 0) {
        val tracks = QuranApiProvider.allSurahTracks(reciter)
        if (tracks.isNotEmpty()) {
            playback.playList(tracks, startSurahIndex.coerceIn(0, tracks.lastIndex))
        }
    }

    fun downloadFullMushaf(reciter: FeaturedReciter) {
        val tracks = QuranApiProvider.allSurahTracks(reciter)
        downloader.enqueueBatch(tracks, "mp3", reciter.nameAr)
    }

    fun rescanLocalLibrary() {
        viewModelScope.launch(Dispatchers.IO) {
            _rawLocalTracks.value = providers.scanLocalMedia()
        }
    }

    fun toggleFolderExclusion(folderPath: String) {
        val cur = settings.excludedFolders.value.toMutableList()
        if (cur.any { it.equals(folderPath, ignoreCase = true) }) {
            cur.removeAll { it.equals(folderPath, ignoreCase = true) }
        } else {
            cur.add(folderPath)
        }
        settings.setExcludedFolders(cur)
    }

    fun createQueueSession(name: String) {
        val id = "q_${System.currentTimeMillis()}"
        _queueSessions.value = _queueSessions.value + QueueSession(id, name.ifBlank { "Queue ${_queueSessions.value.size + 1}" })
        _activeQueueId.value = id
    }

    fun switchQueueSession(id: String) {
        val target = _queueSessions.value.firstOrNull { it.id == id } ?: return
        _activeQueueId.value = id
        if (target.tracks.isNotEmpty()) {
            playback.playList(target.tracks, target.currentIndex.coerceAtLeast(0))
        }
    }

    fun toggleRepository(id: String) {
        val next = settings.repositories.value.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        settings.setRepositories(next)
    }

    fun addCustomRepository(name: String, type: String, endpoint: String, collectionId: String) {
        val repo = AudioRepositoryConfig(
            id = "custom_${System.currentTimeMillis()}",
            name = name.trim(),
            type = type,
            endpoint = endpoint.trim(),
            collectionId = collectionId.trim(),
            enabled = true,
            priority = settings.repositories.value.size,
            isBuiltIn = false
        )
        settings.setRepositories(settings.repositories.value + repo)
    }

    fun removeRepository(id: String) {
        settings.setRepositories(settings.repositories.value.filterNot { it.id == id && !it.isBuiltIn })
    }

    fun moveRepository(index: Int, delta: Int) {
        val list = settings.repositories.value.toMutableList()
        val target = index + delta
        if (index in list.indices && target in list.indices) {
            val item = list.removeAt(index)
            list.add(target, item)
            settings.setRepositories(list)
        }
    }

    suspend fun testRepository(repo: AudioRepositoryConfig): Boolean = when (repo.type) {
        "archiveorg" -> ArchiveOrgProvider.testConnectivity()
        "mp3quran" -> ArchiveOrgProvider.testConnectivity("https://www.mp3quran.net/api/v3/reciters?language=ar")
        "quranicaudio" -> ArchiveOrgProvider.testConnectivity("https://quranicaudio.com/api/qaris")
        else -> ArchiveOrgProvider.testConnectivity(repo.endpoint.ifBlank { "https://archive.org" })
    }


    fun startRadioForCurrentTrack() {
        val current = playback.currentTrack.value ?: return
        val seedQuery = current.artist.ifBlank { current.title }.trim()
        if (seedQuery.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val targetSource = if (current.source == Source.Local) Source.YouTube else current.source
            val candidates = runCatching {
                providers.search(
                    query = seedQuery,
                    sources = listOf(targetSource),
                    limitPerSource = 15
                )
            }.getOrDefault(emptyList())
                .filter { it.uid != current.uid && !ContentFilter.isBlockedTrack(it) }
                .take(15)
            candidates.forEach { playback.addToQueue(it) }
        }
    }

    fun blockChannelOrTrack(track: Track) {
        val term = track.artist.ifBlank { track.title }.trim()
        if (term.isNotEmpty()) {
            addCustomBlockedTerm(term)
        }
        playback.playNextInList()
    }

    fun checkGitHubUpdate() {
        _updateStatus.value = "Checking..."
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val client = OkHttpClient()
                val req = Request.Builder()
                    .url("https://api.github.com/repos/arcalc/audcalc/releases/latest")
                    .header("User-Agent", "audcalc/4.0.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        _updateStatus.value = "HTTP ${resp.code}"
                        return@launch
                    }
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val tag = root.optString("tag_name").trim()
                    val assets = root.optJSONArray("assets")
                    var apkUrl: String? = null
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            val name = a.optString("name")
                            if (name.endsWith(".apk", true)) {
                                apkUrl = a.optString("browser_download_url")
                                break
                            }
                        }
                    }
                    val cleanTag = tag.removePrefix("v")
                    if (cleanTag.isNotBlank() && cleanTag != BuildConfig.VERSION_NAME) {
                        _updateStatus.value = "New release available: $tag"
                        _updateDownloadUrl.value = apkUrl ?: root.optString("html_url")
                    } else {
                        _updateStatus.value = "Up to date (v${BuildConfig.VERSION_NAME})"
                        _updateDownloadUrl.value = null
                    }
                }
            }.onFailure {
                _updateStatus.value = "Check failed: ${it.localizedMessage}"
            }
        }
    }
}
