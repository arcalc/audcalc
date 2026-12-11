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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.arcalc.audcalc.providers.BlocklistStatus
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
import com.arcalc.audcalc.data.PlayerDesign
import com.arcalc.audcalc.data.PlaylistEntity
import com.arcalc.audcalc.data.PlaylistSerializer
import com.arcalc.audcalc.data.SpatialMode
import com.arcalc.audcalc.model.DownloadState
import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.theme.ThemeManager
import kotlinx.coroutines.launch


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
    val autoPlayOnSearch by vm.autoPlayOnSearch.collectAsState()
    val blocklistStatus by vm.blocklistStatus.collectAsState()
    val isSyncingBlocklist by vm.isSyncingBlocklist.collectAsState()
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
                            "audcalc Mobile v3.5.0",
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(strings.autoPlayFirstResult, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            strings.autoPlayFirstResultDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoPlayOnSearch,
                        onCheckedChange = { vm.setAutoPlayOnSearch(it) }
                    )
                }
            }
        }

        CustomizationSection(vm = vm, strings = strings)

        // Backup & Restore (.audcalc-backup.json)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(strings.backupRestore, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { backupExportLauncher.launch("audcalc-v3.5.0.audcalc-backup.json") },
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

        // Content Filtering & Live GitHub Blocklist Sync
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(strings.contentFiltering, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    strings.blocklistStatusFormat.format(blocklistStatus.version, blocklistStatus.blockedChannelCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(strings.musicBlockedNotice, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = { vm.syncBlocklistNow() },
                    enabled = !isSyncingBlocklist,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isSyncingBlocklist) strings.syncingBlocklist else strings.syncBlocklistNow)
                }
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