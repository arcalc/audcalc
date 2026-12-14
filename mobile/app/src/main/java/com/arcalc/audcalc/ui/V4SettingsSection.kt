package com.arcalc.audcalc.ui

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.arcalc.audcalc.model.LibraryTab
import com.arcalc.audcalc.model.NatureSoundType
import com.arcalc.audcalc.model.SeekBarStyle
import com.arcalc.audcalc.model.VisualizerStyle
import kotlinx.coroutines.launch

@Composable
fun V4SettingsSection(vm: AudcalcViewModel, strings: AppStrings) {
    val isAr = strings.isRtl
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var expRepos by remember { mutableStateOf(false) }
    var expFolders by remember { mutableStateOf(false) }
    var expUiTabs by remember { mutableStateOf(false) }
    var expDspNature by remember { mutableStateOf(false) }

    val repos by vm.settings.repositories.collectAsState()
    val minDur by vm.settings.minAudioDurationSec.collectAsState()
    val excludedFolders by vm.settings.excludedFolders.collectAsState()
    val seekBarStyle by vm.settings.seekBarStyle.collectAsState()
    val showLyrics by vm.settings.showLyricsInPlayer.collectAsState()
    val tabOrder by vm.settings.tabOrder.collectAsState()
    val hiddenTabs by vm.settings.hiddenTabs.collectAsState()
    val visStyle by vm.settings.visualizerStyle.collectAsState()
    val treble by vm.settings.trebleBoostPercent.collectAsState()
    val volBoost by vm.settings.volumeBoosterPercent.collectAsState()
    val natureType by vm.settings.natureSoundType.collectAsState()
    val natureVol by vm.settings.natureSoundVolume.collectAsState()

    var showAddRepo by remember { mutableStateOf(false) }

    // 1. Audio Repositories & Sources Manager
    SettingsCategoryCard(
        title = if (isAr) "إدارة مستودعات ومصادر الصوت" else "Audio Repositories & Sources",
        subtitle = if (isAr) "Archive.org، MP3Quran، Quranicaudio، المصادر المخصصة" else "Archive.org, MP3Quran, Quranicaudio, Custom Feeds",
        icon = Icons.Default.CloudQueue,
        expanded = expRepos,
        onToggle = { expRepos = !expRepos }
    ) {
        repos.forEachIndexed { idx, repo ->
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(repo.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${repo.type} • ${repo.preferredFormats.joinToString("/")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { vm.moveRepository(idx, -1) }, enabled = idx > 0) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Up")
                    }
                    IconButton(onClick = { vm.moveRepository(idx, 1) }, enabled = idx < repos.lastIndex) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Down")
                    }
                    IconButton(onClick = {
                        scope.launch {
                            val ok = vm.testRepository(repo)
                            Toast.makeText(
                                context,
                                if (ok) "${repo.name}: Connected" else "${repo.name}: Unreachable",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }) {
                        Icon(Icons.Default.NetworkCheck, contentDescription = "Test")
                    }
                    if (!repo.isBuiltIn) {
                        IconButton(onClick = { vm.removeRepository(repo.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                    Switch(checked = repo.enabled, onCheckedChange = { vm.toggleRepository(repo.id) })
                }
            }
        }
        Button(onClick = { showAddRepo = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(if (isAr) "إضافة مصدر أو مجموعة Archive.org" else "Add Custom Source / Archive.org Collection")
        }
    }

    // 2. Files & Folder + Short Audio Filter
    SettingsCategoryCard(
        title = if (isAr) "الملفات والمجلدات والفلتر" else "Files & Folder Organization",
        subtitle = if (isAr) "إخفاء الصوتيات القصيرة ($minDur ث) • استبعاد المجلدات" else "Min duration: ${minDur}s • Excluded: ${excludedFolders.size}",
        icon = Icons.Default.FolderOpen,
        expanded = expFolders,
        onToggle = { expFolders = !expFolders }
    ) {
        Text(
            if (isAr) "إخفاء الصوتيات الأقل من: $minDur ثانية" else "Hide Audio Shorter Than: ${minDur}s",
            fontWeight = FontWeight.Medium
        )
        Slider(
            value = minDur.toFloat(),
            onValueChange = { vm.settings.setMinAudioDurationSec(it.toInt()) },
            valueRange = 0f..300f,
            steps = 29
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (isAr) "إعادة فحص مكتبة الصوتيات" else "Rescan Local Audio Library")
            FilledTonalButton(onClick = { vm.rescanLocalLibrary() }) {
                Text(if (isAr) "فحص الآن" else "Rescan")
            }
        }
    }

    // 3. User Interface (Tabs, Seek Bar Style, Lyrics Toggle)
    SettingsCategoryCard(
        title = if (isAr) "تخصيص الواجهة والمشغل" else "User Interface & Seek Bar",
        subtitle = if (isAr) "ترتيب التبويبات • شكل شريط التمرير • إظهار الكلمات" else "Tabs Order • Seek Bar Style • Lyrics Visibility",
        icon = Icons.Default.Tune,
        expanded = expUiTabs,
        onToggle = { expUiTabs = !expUiTabs }
    ) {
        SettingsSwitchLine(
            title = if (isAr) "إظهار الكلمات والملاحظات في المشغل" else "Show Lyrics / Notes in Player",
            checked = showLyrics,
            onCheckedChange = { vm.settings.setShowLyricsInPlayer(it) }
        )
        Text(if (isAr) "شكل شريط التمرير:" else "Seek Bar Style:", fontWeight = FontWeight.Medium)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SeekBarStyle.entries.forEach { st ->
                FilterChip(
                    selected = seekBarStyle == st,
                    onClick = { vm.settings.setSeekBarStyle(st) },
                    label = { Text(if (isAr) st.labelAr else st.labelEn) }
                )
            }
        }
        Text(if (isAr) "التبويبات الظاهرة:" else "Visible Category Tabs:", fontWeight = FontWeight.Medium)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabOrder.filter { it != LibraryTab.HOME }.forEach { tab ->
                val vis = !hiddenTabs.contains(tab.key)
                FilterChip(
                    selected = vis,
                    onClick = { vm.settings.setTabVisible(tab, !vis) },
                    label = { Text(if (isAr) tab.titleAr else tab.titleEn) }
                )
            }
        }
    }

    // 4. Visualizer, Treble/Volume Booster & Nature Sounds
    SettingsCategoryCard(
        title = if (isAr) "المؤثرات الصوتية وأصوات الطبيعة" else "Visualizer, Booster & Nature Sounds",
        subtitle = if (isAr) "التضخيم $volBoost% • أصوات الطبيعة: ${natureType.labelAr}" else "Boost $volBoost% • Nature: ${natureType.labelEn}",
        icon = Icons.Default.GraphicEq,
        expanded = expDspNature,
        onToggle = { expDspNature = !expDspNature }
    ) {
        Text(if (isAr) "تضخيم الترددات العالية (Treble): $treble%" else "Treble Boost: $treble%")
        Slider(value = treble.toFloat(), onValueChange = { vm.settings.setTrebleBoostPercent(it.toInt()) }, valueRange = 0f..100f)

        Text(if (isAr) "مضخم الصوت (Volume Booster): $volBoost%" else "Volume Booster: $volBoost%")
        Slider(value = volBoost.toFloat(), onValueChange = { vm.settings.setVolumeBoosterPercent(it.toInt()) }, valueRange = 0f..100f)

        Text(if (isAr) "نمط المؤثر البصري (Visualizer):" else "Visualizer Style:", fontWeight = FontWeight.Medium)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VisualizerStyle.entries.forEach { v ->
                FilterChip(
                    selected = visStyle == v,
                    onClick = { vm.settings.setVisualizerStyle(v) },
                    label = { Text(if (isAr) v.labelAr else v.labelEn) }
                )
            }
        }

        Text(if (isAr) "أصوات الطبيعة الهادئة (بدون موسيقى):" else "Soothing Nature Ambience (Music-Free):", fontWeight = FontWeight.Medium)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NatureSoundType.entries.forEach { n ->
                FilterChip(
                    selected = natureType == n,
                    onClick = { vm.settings.setNatureSoundType(n) },
                    label = { Text(if (isAr) n.labelAr else n.labelEn) }
                )
            }
        }
        if (natureType != NatureSoundType.OFF) {
            Text(if (isAr) "مستوى صوت الطبيعة: ${(natureVol * 100).toInt()}%" else "Nature Sound Volume: ${(natureVol * 100).toInt()}%")
            Slider(value = natureVol, onValueChange = { vm.settings.setNatureSoundVolume(it) }, valueRange = 0f..1f)
        }
    }

    if (showAddRepo) {
        var rName by remember { mutableStateOf("") }
        var rEndpoint by remember { mutableStateOf("") }
        var rCollection by remember { mutableStateOf("") }
        var rType by remember { mutableStateOf("archiveorg") }
        AlertDialog(
            onDismissRequest = { showAddRepo = false },
            title = { Text(if (isAr) "إضافة مصدر صوتي" else "Add Audio Repository") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = rName, onValueChange = { rName = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(value = rEndpoint, onValueChange = { rEndpoint = it }, label = { Text("Endpoint URL (or https://archive.org)") }, singleLine = true)
                    OutlinedTextField(value = rCollection, onValueChange = { rCollection = it }, label = { Text("Archive.org Collection ID (optional)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("archiveorg", "custom_rss", "custom_json").forEach { t ->
                            FilterChip(selected = rType == t, onClick = { rType = t }, label = { Text(t) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (rName.isNotBlank()) {
                        vm.addCustomRepository(rName, rType, rEndpoint, rCollection)
                        showAddRepo = false
                    }
                }) { Text(if (isAr) "إضافة" else "Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddRepo = false }) { Text(if (isAr) "إلغاء" else "Cancel") }
            }
        )
    }
}
