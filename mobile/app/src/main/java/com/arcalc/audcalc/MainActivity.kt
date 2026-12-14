package com.arcalc.audcalc

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.arcalc.audcalc.model.DownloadState
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.theme.ThemeManager
import com.arcalc.audcalc.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class DrawerEntry(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val onClick: () -> Unit
)

class MainActivity : ComponentActivity() {
    private val vm: AudcalcViewModel by viewModels()
    private var inPipModeState = mutableStateOf(false)
    private var pendingNavTarget = mutableStateOf<Int?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val mediaGranted = grants[Manifest.permission.READ_MEDIA_AUDIO] == true ||
            grants[Manifest.permission.READ_MEDIA_VIDEO] == true ||
            grants[Manifest.permission.READ_EXTERNAL_STORAGE] == true
        if (mediaGranted) {
            vm.scanLocalMedia()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNeededPermissions()
        handleIntent(intent)

        setContent {
            val theme by vm.activeTheme.collectAsState()
            val themeMode by vm.settings.themeMode.collectAsState()
            val lang by vm.settings.language.collectAsState()
            val strings = remember(lang) { stringsFor(lang) }
            val layoutDir = if (strings.isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
            val isPip by inPipModeState
            val navTarget by pendingNavTarget

            CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                MaterialTheme(colorScheme = ThemeManager.toColorScheme(theme, themeMode)) {
                    if (isPip) {
                        PipVideoOverlay(vm)
                    } else {
                        AudcalcRootScreen(
                            vm = vm,
                            strings = strings,
                            externalNavTab = navTarget,
                            onExternalNavHandled = { pendingNavTarget.value = null },
                            onEnterPip = { enterVideoPip() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val raw = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            Intent.ACTION_VIEW -> intent.dataString.orEmpty()
            else -> ""
        }
        if (raw.isBlank()) return
        when (vm.handleSharedOrDeepLink(raw)) {
            "HOME_QURAN" -> pendingNavTarget.value = 0
            "SEARCH" -> pendingNavTarget.value = 2
        }
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.POST_NOTIFICATIONS
            perms += Manifest.permission.READ_MEDIA_AUDIO
            perms += Manifest.permission.READ_MEDIA_VIDEO
        } else {
            perms += Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            vm.scanLocalMedia()
        }
    }

    private fun enterVideoPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (vm.playback.videoMode.value && vm.playback.isPlaying.value) {
            enterVideoPip()
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode)
        inPipModeState.value = isInPictureInPictureMode
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PipVideoOverlay(vm: AudcalcViewModel) {
    val player by vm.playback.player.collectAsState()
    Box(modifier = Modifier.fillMaxSize()) {
        if (player != null) {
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
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudcalcRootScreen(
    vm: AudcalcViewModel,
    strings: AppStrings,
    externalNavTab: Int?,
    onExternalNavHandled: () -> Unit,
    onEnterPip: () -> Unit
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 5 })
    var libraryInitialTab by rememberSaveable { mutableIntStateOf(0) }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showEq by rememberSaveable { mutableStateOf(false) }
    var trackToSavePlaylist by remember { mutableStateOf<Track?>(null) }
    val hasCompletedSetup by vm.settings.hasCompletedInitialSetup.collectAsState()
    var showSetupWizard by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(externalNavTab) {
        if (externalNavTab != null) {
            if (externalNavTab == 4) {
                libraryInitialTab = 4
                pagerState.animateScrollToPage(3)
            } else {
                pagerState.animateScrollToPage(externalNavTab.coerceIn(0, 4))
            }
            onExternalNavHandled()
        }
    }

    val currentTrack by vm.playback.currentTrack.collectAsState()
    val isPlaying by vm.playback.isPlaying.collectAsState()
    val isLoading by vm.playback.isLoading.collectAsState()
    val pos by vm.playback.positionMs.collectAsState()
    val dur by vm.playback.durationMs.collectAsState()
    val queue by vm.playback.queue.collectAsState()
    val downloads by vm.downloader.downloads.collectAsState()
    val activeDownloadsCount = downloads.count { it.state == DownloadState.QUEUED || it.state == DownloadState.RUNNING }
    val playbackError by vm.playback.error.collectAsState()
    val playbackNotice by vm.playback.notice.collectAsState()
    val pendingPlaylist by vm.pendingPlaylist.collectAsState()
    val isLoadingPlaylist by vm.isLoadingPlaylist.collectAsState()
    val shareMessage by vm.shareMessage.collectAsState()
    val defaultDlFmt by vm.settings.defaultDownloadFormat.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

    LaunchedEffect(playbackError) {
        val err = playbackError ?: return@LaunchedEffect
        val msg = if (err == "MUSIC_BLOCKED") strings.musicBlockedNotice else err
        snackbarHostState.showSnackbar(msg)
        vm.playback.clearError()
    }

    LaunchedEffect(shareMessage) {
        val msg = shareMessage ?: return@LaunchedEffect
        val text = when (msg) {
            "MUSIC_BLOCKED" -> strings.musicBlockedNotice
            "PLAYLIST_LOAD_FAILED" -> if (strings.isArabic) "تعذّر تحميل قائمة التشغيل" else "Could not load playlist"
            else -> msg
        }
        snackbarHostState.showSnackbar(text)
        vm.clearShareMessage()
    }

    LaunchedEffect(playbackNotice) {
        val n = playbackNotice ?: return@LaunchedEffect
        if (n == "PLAY_NEXT") {
            snackbarHostState.showSnackbar(strings.addedToPlayNext)
        }
        vm.playback.clearNotice()
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("audcalc v4.0", style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    Text("Music-Free • Ad-Free • Open Source", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider()
                val isAr = strings.isRtl
                val drawerItems = listOf(
                    DrawerEntry(if (isAr) "الرئيسية" else "Home", Icons.Default.Home) { uiScope.launch { drawerState.close(); pagerState.animateScrollToPage(0) } },
                    DrawerEntry(if (isAr) "اكتشف (القرآن والدروس)" else "Discover (Quran & Lectures)", Icons.Default.Explore) { uiScope.launch { drawerState.close(); pagerState.animateScrollToPage(1) } },
                    DrawerEntry(if (isAr) "البحث الشامل" else "Search", Icons.Default.Search) { uiScope.launch { drawerState.close(); pagerState.animateScrollToPage(2) } },
                    DrawerEntry(if (isAr) "المكتبة والتنزيلات" else "Offline Downloads & Library", Icons.Default.LibraryMusic) { uiScope.launch { drawerState.close(); pagerState.animateScrollToPage(3) } },
                    DrawerEntry(if (isAr) "قائمة الانتظار" else "Queue", Icons.AutoMirrored.Filled.QueueMusic) { uiScope.launch { drawerState.close(); showQueue = true } },
                    DrawerEntry(if (isAr) "مؤقت النوم والمعادل" else "Sleep Timer & EQ", Icons.Default.GraphicEq) { uiScope.launch { drawerState.close(); showEq = true } },
                    DrawerEntry(if (isAr) "الإعدادات" else "Settings", Icons.Default.Settings) { uiScope.launch { drawerState.close(); pagerState.animateScrollToPage(4) } }
                )
                for (entry in drawerItems) {
                    NavigationDrawerItem(
                        label = { Text(entry.label) },
                        selected = false,
                        onClick = entry.onClick,
                        icon = { Icon(entry.icon, contentDescription = null) },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
            }
        }
    ) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("audcalc", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                "v4.0.0",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                },
                actions = {
                    BadgedBox(
                        badge = {
                            if (activeDownloadsCount > 0) {
                                Badge { Text(activeDownloadsCount.toString()) }
                            }
                        }
                    ) {
                        IconButton(onClick = {
                            libraryInitialTab = 4
                            uiScope.launch { pagerState.animateScrollToPage(3) }
                        }) {
                            Icon(Icons.Default.Download, contentDescription = strings.downloadsTab)
                        }
                    }
                    IconButton(onClick = { showEq = true }) {
                        Icon(Icons.Default.Tune, contentDescription = strings.equalizer)
                    }
                    BadgedBox(
                        badge = {
                            if (queue.isNotEmpty()) {
                                Badge { Text(queue.size.toString()) }
                            }
                        }
                    ) {
                        IconButton(onClick = { showQueue = true }) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = strings.queueTitle)
                        }
                    }
                }
            )
        },
        bottomBar = {
            Column {
                currentTrack?.let { active ->
                    MiniPlayerBar(
                        track = active,
                        isPlaying = isPlaying,
                        isLoading = isLoading,
                        positionMs = pos,
                        durationMs = dur,
                        queueCount = queue.size,
                        onTogglePlay = { vm.playback.togglePlayPause() },
                        onNext = { vm.playback.playNextInList() },
                        onPrevious = { vm.playback.playPreviousInList() },
                        onDismissStop = { vm.playback.stopAndDismiss() },
                        onOpenNowPlaying = { showNowPlaying = true },
                        onOpenQueue = { showQueue = true }
                    )
                }
                NavigationBar {
                    val currentPage = pagerState.currentPage
                    NavigationBarItem(
                        selected = currentPage == 0,
                        onClick = { uiScope.launch { pagerState.animateScrollToPage(0) } },
                        icon = { Icon(Icons.Default.Home, null) },
                        label = { Text(strings.homeTab, maxLines = 1, softWrap = false) }
                    )
                    NavigationBarItem(
                        selected = currentPage == 1,
                        onClick = { uiScope.launch { pagerState.animateScrollToPage(1) } },
                        icon = { Icon(Icons.Default.MenuBook, null) },
                        label = { Text(strings.mushafTab, maxLines = 1, softWrap = false) }
                    )
                    NavigationBarItem(
                        selected = currentPage == 2,
                        onClick = { uiScope.launch { pagerState.animateScrollToPage(2) } },
                        icon = { Icon(Icons.Default.Search, null) },
                        label = { Text(strings.searchTab, maxLines = 1, softWrap = false) }
                    )
                    NavigationBarItem(
                        selected = currentPage == 3,
                        onClick = {
                            libraryInitialTab = 0
                            uiScope.launch { pagerState.animateScrollToPage(3) }
                        },
                        icon = { Icon(Icons.Default.LibraryMusic, null) },
                        label = { Text(strings.libraryTab, maxLines = 1, softWrap = false) }
                    )
                    NavigationBarItem(
                        selected = currentPage == 4,
                        onClick = { uiScope.launch { pagerState.animateScrollToPage(4) } },
                        icon = { Icon(Icons.Default.Settings, null) },
                        label = { Text(strings.settingsTab, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            beyondViewportPageCount = 1
        ) { page ->
            when (page) {
                0 -> HomeScreen(
                    vm = vm,
                    strings = strings,
                    onOpenTab = { idx -> uiScope.launch { pagerState.animateScrollToPage(idx) } },
                    onOpenSettings = { uiScope.launch { pagerState.animateScrollToPage(4) } }
                )
                1 -> QuranAudioScreen(vm, strings)
                2 -> SearchScreen(vm, strings) { track -> trackToSavePlaylist = track }
                3 -> LibraryScreen(vm, strings, initialTab = libraryInitialTab) { track -> trackToSavePlaylist = track }
                4 -> SettingsScreen(vm, strings, onOpenSetupWizard = { showSetupWizard = true }) { showEq = true }
            }
        }
    }
    }

    if (showNowPlaying && currentTrack != null) {
        NowPlayingDialog(
            vm = vm,
            strings = strings,
            onEnterPip = onEnterPip,
            onOpenQueue = { showQueue = true },
            onOpenEq = { showEq = true },
            onAddToPlaylist = { track -> trackToSavePlaylist = track },
            onDismiss = { showNowPlaying = false }
        )
    }

    if (showQueue) {
        QueueDialog(
            vm = vm,
            strings = strings,
            onQueueItemRemovedWithUndo = {
                uiScope.launch {
                    val dismissJob = launch {
                        delay(10_000L)
                        snackbarHostState.currentSnackbarData?.dismiss()
                    }
                    val res = snackbarHostState.showSnackbar(
                        message = strings.removedFromQueue,
                        actionLabel = strings.undo,
                        duration = SnackbarDuration.Indefinite
                    )
                    dismissJob.cancel()
                    if (res == SnackbarResult.ActionPerformed) {
                        vm.playback.undoLastQueueRemoval()
                    }
                }
            },
            onDismiss = { showQueue = false }
        )
    }

    if (!hasCompletedSetup || showSetupWizard) {
        WelcomeSetupDialog(
            vm = vm,
            strings = strings,
            onComplete = { showSetupWizard = false }
        )
    }

    if (isLoadingPlaylist) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Text(if (strings.isArabic) "جاري جلب الرابط..." else "Loading shared link...")
                }
            }
        )
    }

    pendingPlaylist?.let { pl ->
        PlaylistDownloadSheet(
            playlist = pl,
            strings = strings,
            defaultFormat = defaultDlFmt,
            onDismiss = { vm.dismissPendingPlaylist() },
            onDownloadSelected = { selected, fmt -> vm.downloadPlaylistTracks(selected, fmt, pl.title) },
            onPlayAll = { selected -> vm.playPlaylistTracks(selected) },
            onSaveToLibrary = { title, selected -> vm.savePlaylistToLibrary(title, selected) }
        )
    }

    if (showEq) {
        EqualizerDialog(
            vm = vm,
            strings = strings,
            onDismiss = { showEq = false }
        )
    }

    trackToSavePlaylist?.let { pendingTrack ->
        val playlists by vm.playlists.collectAsState()
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { trackToSavePlaylist = null },
            title = { Text(strings.saveToPlaylist) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                        items(playlists, key = { it.id }) { pl ->
                            ListItem(
                                headlineContent = { Text(pl.name) },
                                modifier = Modifier.clickable {
                                    vm.addTrackToPlaylist(pl.id, pendingTrack)
                                    trackToSavePlaylist = null
                                }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(strings.newPlaylist) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newName.trim()
                    if (clean.isNotEmpty()) {
                        vm.createPlaylist(clean, pendingTrack)
                    }
                    trackToSavePlaylist = null
                }) { Text(strings.ok) }
            },
            dismissButton = {
                TextButton(onClick = { trackToSavePlaylist = null }) { Text(strings.cancel) }
            }
        )
    }
}
