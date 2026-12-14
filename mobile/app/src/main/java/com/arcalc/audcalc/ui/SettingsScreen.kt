package com.arcalc.audcalc.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onOpenSetupWizard: () -> Unit = {},
    onOpenEq: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val uiScope = rememberCoroutineScope()
    val isAr = strings.isArabic

    val blocklistStatus by vm.blocklistStatus.collectAsState()
    val updateStatus by vm.updateStatus.collectAsState()
    val updateDownloadUrl by vm.updateDownloadUrl.collectAsState()
    var showLicensesDialog by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    var expandAppearance by rememberSaveable { mutableStateOf(true) }
    var expandPlayer by rememberSaveable { mutableStateOf(false) }
    var expandAudio by rememberSaveable { mutableStateOf(false) }
    var expandFiltering by rememberSaveable { mutableStateOf(false) }
    var expandMushaf by rememberSaveable { mutableStateOf(false) }
    var expandDownloads by rememberSaveable { mutableStateOf(false) }
    var expandAbout by rememberSaveable { mutableStateOf(true) }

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

    val q = searchQuery.trim().lowercase()
    fun matches(vararg keywords: String): Boolean = q.isBlank() || keywords.any { it.lowercase().contains(q) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Settings Search Filter
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(if (isAr) "ابحث في الإعدادات..." else "Search settings...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = strings.close)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        // 1. Appearance & Themes
        if (matches("appearance", "theme", "language", "font", "corner", "mini", "oled", "المظهر", "الثيم", "اللغة", "الخط")) {
            SettingsCategoryCard(
                title = if (isAr) "المظهر والثيمات" else "Appearance & Themes",
                subtitle = if (isAr) "اللغة، 22 ثيماً، الخط، التلوين الديناميكي" else "Language, 22 themes, font scale, dynamic tint",
                icon = Icons.Default.Palette,
                expanded = expandAppearance || q.isNotBlank(),
                onToggle = { expandAppearance = !expandAppearance }
            ) {
                AppearanceCategoryContent(
                    vm = vm,
                    strings = strings,
                    onOpenSetupWizard = onOpenSetupWizard,
                    onImportThemeJson = { themeImportLauncher.launch(arrayOf("application/json", "*/*")) }
                )
            }
        }

        // 2. Player & Gestures
        if (matches("player", "gesture", "design", "cover", "radio", "seek", "swipe", "المشغل", "الإيماءات", "راديو", "الغلاف")) {
            SettingsCategoryCard(
                title = if (isAr) "المشغل والإيماءات" else "Player & Gestures",
                subtitle = if (isAr) "7 تصميمات، جودة الغلاف، السحب والنقر" else "7 designs, HD artwork, swipe & tap gestures",
                icon = Icons.Default.PlayCircle,
                expanded = expandPlayer || q.isNotBlank(),
                onToggle = { expandPlayer = !expandPlayer }
            ) {
                PlayerGesturesCategoryContent(vm = vm, strings = strings)
            }
        }

        // 3. Audio Engine & DSP
        if (matches("audio", "dsp", "eq", "equalizer", "spatial", "8d", "bass", "crossfade", "pitch", "الصوت", "معادل", "المحيطي")) {
            SettingsCategoryCard(
                title = if (isAr) "محرك الصوت والـ DSP" else "Audio Engine & DSP",
                subtitle = if (isAr) "المعادل 10 نطاقات، 8D، الجهير، التلاشي" else "10-band EQ, 3D/8D spatial, bass boost, pitch",
                icon = Icons.Default.Tune,
                expanded = expandAudio || q.isNotBlank(),
                onToggle = { expandAudio = !expandAudio }
            ) {
                AudioDspCategoryContent(vm = vm, strings = strings, onOpenEq = onOpenEq)
            }
        }

        V4SettingsSection(vm = vm, strings = strings)

        // 4. Search & Content Filtering
        if (matches("search", "filter", "block", "channel", "spotify", "video", "البحث", "تصفية", "حظر", "الفيديو")) {
            SettingsCategoryCard(
                title = if (isAr) "البحث وتصفية المحتوى" else "Search & Content Filtering",
                subtitle = if (isAr) "حظر الموسيقى التلقائي، قوائم مخصصة، البحث" else "Auto hourly blocklist, search behavior, custom terms",
                icon = Icons.Default.Shield,
                expanded = expandFiltering || q.isNotBlank(),
                onToggle = { expandFiltering = !expandFiltering }
            ) {
                SearchFilterCategoryContent(vm = vm, strings = strings, blocklistStatus = blocklistStatus)
            }
        }

        // 5. Mushaf & Recitations
        if (matches("mushaf", "quran", "reciter", "tafsir", "riwayah", "lyrics", "المصحف", "القرآن", "التلاوات", "التفسير")) {
            SettingsCategoryCard(
                title = if (isAr) "المصحف والتلاوات" else "Mushaf & Recitations",
                subtitle = if (isAr) "الرواية، القرّاء المميزون، التفسير وحجم الخط" else "Riwayah, featured reciters, Tafsir, Quran font",
                icon = Icons.Default.MenuBook,
                expanded = expandMushaf || q.isNotBlank(),
                onToggle = { expandMushaf = !expandMushaf }
            ) {
                MushafCategoryContent(vm = vm, strings = strings)
            }
        }

        // 6. Downloads, Storage & Backup
        if (matches("download", "storage", "cache", "backup", "restore", "التحميلات", "التخزين", "النسخ", "الكاش")) {
            SettingsCategoryCard(
                title = if (isAr) "التحميلات والتخزين والنسخ الاحتياطي" else "Downloads, Storage & Backup",
                subtitle = if (isAr) "صيغة التنزيل، الكاش، .audcalc-backup.json" else "Download format, cache, .audcalc-backup.json",
                icon = Icons.Default.Download,
                expanded = expandDownloads || q.isNotBlank(),
                onToggle = { expandDownloads = !expandDownloads }
            ) {
                DownloadsBackupCategoryContent(
                    vm = vm,
                    strings = strings,
                    onExportBackup = { backupExportLauncher.launch("audcalc-v3.7.0.audcalc-backup.json") },
                    onImportBackup = { backupImportLauncher.launch(arrayOf("application/json", "*/*")) }
                )
            }
        }

        // 7. About & Developer
        if (matches("about", "developer", "arcalc", "mahmoud", "update", "license", "حول", "المطور", "التحديث")) {
            val devUrl = "https://arcalc.github.io/arcalc/"
            SettingsCategoryCard(
                title = if (isAr) "حول التطبيق والمطور" else "About & Developer",
                subtitle = "audcalc Mobile v3.7.0 • mahmoud elsheikh (arcalc)",
                icon = Icons.Default.Info,
                expanded = expandAbout || q.isNotBlank(),
                onToggle = { expandAbout = !expandAbout }
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.aboutDeveloper, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    "audcalc Mobile v3.7.0",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                Icon(Icons.Default.ContentCopy, contentDescription = strings.copyLink, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }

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
                TextButton(onClick = { showLicensesDialog = false }) { Text(strings.close) }
            }
        )
    }
}