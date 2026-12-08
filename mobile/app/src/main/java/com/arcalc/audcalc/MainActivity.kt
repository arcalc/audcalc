package com.arcalc.audcalc

import android.Manifest
import android.app.PictureInPictureParams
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.theme.ThemeManager
import com.arcalc.audcalc.ui.*

class MainActivity : ComponentActivity() {
    private val vm: AudcalcViewModel by viewModels()
    private var inPipModeState = mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNeededPermissions()

        setContent {
            val theme by vm.activeTheme.collectAsState()
            val lang by vm.settings.language.collectAsState()
            val strings = remember(lang) { stringsFor(lang) }
            val layoutDir = if (strings.isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
            val isPip by inPipModeState

            CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                MaterialTheme(colorScheme = ThemeManager.toColorScheme(theme)) {
                    if (isPip) {
                        PipVideoOverlay(vm)
                    } else {
                        AudcalcRootScreen(
                            vm = vm,
                            strings = strings,
                            onEnterPip = { enterVideoPip() }
                        )
                    }
                }
            }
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
    onEnterPip: () -> Unit
) {
    var selectedNav by remember { mutableIntStateOf(0) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    var trackToSavePlaylist by remember { mutableStateOf<Track?>(null) }

    val currentTrack by vm.playback.currentTrack.collectAsState()
    val isPlaying by vm.playback.isPlaying.collectAsState()
    val isLoading by vm.playback.isLoading.collectAsState()
    val pos by vm.playback.positionMs.collectAsState()
    val dur by vm.playback.durationMs.collectAsState()
    val queue by vm.playback.queue.collectAsState()
    val playbackError by vm.playback.error.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(playbackError) {
        val err = playbackError ?: return@LaunchedEffect
        val msg = if (err == "MUSIC_BLOCKED") strings.musicBlockedNotice else err
        snackbarHostState.showSnackbar(msg)
        vm.playback.clearError()
    }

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
                                "v2.7.0",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                },
                actions = {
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
                        onOpenNowPlaying = { showNowPlaying = true },
                        onOpenQueue = { showQueue = true }
                    )
                }
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedNav == 0,
                        onClick = { selectedNav = 0 },
                        icon = { Icon(Icons.Default.Search, null) },
                        label = { Text(strings.searchTab) }
                    )
                    NavigationBarItem(
                        selected = selectedNav == 1,
                        onClick = { selectedNav = 1 },
                        icon = { Icon(Icons.Default.LibraryMusic, null) },
                        label = { Text(strings.libraryTab) }
                    )
                    NavigationBarItem(
                        selected = selectedNav == 2,
                        onClick = { selectedNav = 2 },
                        icon = { Icon(Icons.Default.Download, null) },
                        label = { Text(strings.downloadsTab) }
                    )
                    NavigationBarItem(
                        selected = selectedNav == 3,
                        onClick = { selectedNav = 3 },
                        icon = { Icon(Icons.Default.Settings, null) },
                        label = { Text(strings.settingsTab) }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedNav) {
                0 -> SearchScreen(vm, strings) { trackToSavePlaylist = it }
                1 -> LibraryScreen(vm, strings) { trackToSavePlaylist = it }
                2 -> DownloadsScreen(vm, strings)
                3 -> SettingsScreen(vm, strings) { showEq = true }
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
            onDismiss = { showNowPlaying = false }
        )
    }

    if (showQueue) {
        QueueDialog(
            vm = vm,
            strings = strings,
            onDismiss = { showQueue = false }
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
