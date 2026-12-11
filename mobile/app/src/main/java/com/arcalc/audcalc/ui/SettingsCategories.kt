package com.arcalc.audcalc.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arcalc.audcalc.data.PlayerDesign
import com.arcalc.audcalc.data.SpatialMode
import com.arcalc.audcalc.providers.BlocklistStatus
import com.arcalc.audcalc.theme.ThemeManager

@Composable
fun SettingsCategoryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
fun SettingsSwitchLine(
    label: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun AppearanceCategoryContent(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onOpenSetupWizard: () -> Unit,
    onImportThemeJson: () -> Unit
) {
    val isAr = strings.isArabic
    val lang by vm.settings.language.collectAsState()
    val themes by vm.allThemes.collectAsState()
    val activeTheme by vm.activeTheme.collectAsState()
    val themeMode by vm.settings.themeMode.collectAsState()
    val tintEnabled by vm.settings.dynamicCoverTintEnabled.collectAsState()
    val tintIntensity by vm.settings.dynamicCoverTintIntensity.collectAsState()
    val fontScale by vm.settings.fontScaleMode.collectAsState()
    val cornerStyle by vm.settings.cornerStyle.collectAsState()
    val glassBlur by vm.settings.glassBlurEnabled.collectAsState()
    val miniStyle by vm.settings.miniPlayerStyle.collectAsState()

    OutlinedButton(
        onClick = onOpenSetupWizard,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (isAr) "معالج إعداد اللغة والثيم" else "Language & Theme Setup Wizard")
    }

    Text(strings.language, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = lang == "en", onClick = { vm.settings.setLanguage("en") }, label = { Text("English") })
        FilterChip(selected = lang == "ar", onClick = { vm.settings.setLanguage("ar") }, label = { Text("العربية") })
    }

    Text(if (isAr) "وضع السطوع" else "Theme Mode", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            "system" to (if (isAr) "النظام" else "System"),
            "dark" to (if (isAr) "داكن" else "Dark"),
            "light" to (if (isAr) "فاتح" else "Light"),
            "oled" to "OLED Black"
        ).forEach { (k, label) ->
            FilterChip(selected = themeMode == k, onClick = { vm.settings.setThemeMode(k) }, label = { Text(label) })
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("${strings.theme} (${themes.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = onImportThemeJson) { Text(strings.importThemeJson) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(ThemeManager.parseColor(t.bgPrimary)))
                Spacer(Modifier.width(6.dp))
                Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(ThemeManager.parseColor(t.accent)))
                Spacer(Modifier.width(10.dp))
                Text(t.name, modifier = Modifier.weight(1f), fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }

    SettingsSwitchLine(
        label = if (isAr) "تلوين ديناميكي من الغلاف" else "Dynamic Cover-Art Tinting",
        checked = tintEnabled,
        onCheckedChange = { vm.settings.setDynamicCoverTintEnabled(it) }
    )
    if (tintEnabled) {
        Text(
            if (isAr) "شدة التلوين: ${(tintIntensity * 100).toInt()}%" else "Tint Intensity: ${(tintIntensity * 100).toInt()}%",
            style = MaterialTheme.typography.bodySmall
        )
        Slider(value = tintIntensity, onValueChange = { vm.settings.setDynamicCoverTintIntensity(it) }, valueRange = 0f..1f)
    }

    Text(if (isAr) "حجم الخط" else "Font Scale", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            "compact" to (if (isAr) "مضغوط" else "Compact"),
            "normal" to (if (isAr) "عادي" else "Normal"),
            "large" to (if (isAr) "كبير" else "Large"),
            "xl" to (if (isAr) "كبير جداً" else "Extra Large")
        ).forEach { (k, label) ->
            FilterChip(selected = fontScale == k, onClick = { vm.settings.setFontScaleMode(k) }, label = { Text(label) })
        }
    }

    Text(if (isAr) "زوايا البطاقات" else "Corner Radius Style", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            "sharp" to (if (isAr) "حاد 8dp" else "Sharp 8dp"),
            "rounded" to (if (isAr) "دائري 16dp" else "Rounded 16dp"),
            "pill" to (if (isAr) "بيضاوي 24dp" else "Pill 24dp")
        ).forEach { (k, label) ->
            FilterChip(selected = cornerStyle == k, onClick = { vm.settings.setCornerStyle(k) }, label = { Text(label) })
        }
    }

    SettingsSwitchLine(
        label = if (isAr) "تأثير الزجاج والتمويه" else "Glassmorphism / Blur",
        checked = glassBlur,
        onCheckedChange = { vm.settings.setGlassBlurEnabled(it) }
    )

    Text(if (isAr) "نمط المشغّل المصغّر" else "Mini-Player Style", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            "floating" to (if (isAr) "عائم" else "Floating Card"),
            "docked" to (if (isAr) "مثبّت" else "Docked Bar"),
            "compact" to (if (isAr) "مضغوط" else "Compact Strip")
        ).forEach { (k, label) ->
            FilterChip(selected = miniStyle == k, onClick = { vm.settings.setMiniPlayerStyle(k) }, label = { Text(label) })
        }
    }
}

@Composable
fun PlayerGesturesCategoryContent(vm: AudcalcViewModel, strings: AppStrings) {
    val isAr = strings.isArabic
    val playerDesign by vm.settings.playerDesign.collectAsState()
    val vintageRadio by vm.settings.vintageRadioMode.collectAsState()
    val coverQuality by vm.settings.coverQualityMode.collectAsState()
    val seekSkip by vm.settings.seekSkipSeconds.collectAsState()
    val autoResume by vm.settings.autoResumePosition.collectAsState()
    val gapless by vm.settings.gaplessPlayback.collectAsState()
    val keepScreenOn by vm.settings.keepScreenOn.collectAsState()
    val swipeGestures by vm.settings.swipeGesturesEnabled.collectAsState()
    val swipeDownMinimize by vm.settings.swipeDownMinimizeEnabled.collectAsState()

    Text(strings.playerDesign, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
            FilterChip(selected = playerDesign == design, onClick = { vm.setPlayerDesign(design) }, label = { Text(label) })
        }
    }

    SettingsSwitchLine(
        label = strings.vintageRadio,
        checked = vintageRadio,
        onCheckedChange = { vm.settings.setVintageRadioMode(it) }
    )

    Text(if (isAr) "جودة صور الأغلفة" else "Cover Art Resolution", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            "ultra_hd" to "Ultra HD (1080p)",
            "balanced" to (if (isAr) "متوازن HD" else "Balanced HD"),
            "data_saver" to (if (isAr) "توفير البيانات" else "Data Saver")
        ).forEach { (k, label) ->
            FilterChip(selected = coverQuality == k, onClick = { vm.settings.setCoverQualityMode(k) }, label = { Text(label) })
        }
    }

    Text(if (isAr) "مدة التقديم والترجيع" else "Seek Skip Duration", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(5, 10, 15, 30).forEach { sec ->
            FilterChip(selected = seekSkip == sec, onClick = { vm.settings.setSeekSkipSeconds(sec) }, label = { Text("${sec}s") })
        }
    }

    SettingsSwitchLine(if (isAr) "استئناف موضع التشغيل تلقائياً" else "Auto-resume saved position", checked = autoResume) {
        vm.settings.setAutoResumePosition(it)
    }
    SettingsSwitchLine(if (isAr) "تشغيل متواصل بدون فجوات" else "Gapless Playback", checked = gapless) {
        vm.settings.setGaplessPlayback(it)
    }
    SettingsSwitchLine(if (isAr) "إبقاء الشاشة مضاءة أثناء التشغيل" else "Keep Screen On while playing", checked = keepScreenOn) {
        vm.settings.setKeepScreenOn(it)
    }
    SettingsSwitchLine(if (isAr) "تفعيل إيماءات السحب والنقر" else "Enable Swipe & Tap Gestures", checked = swipeGestures) {
        vm.settings.setSwipeGesturesEnabled(it)
    }
    SettingsSwitchLine(if (isAr) "السحب للأسفل لتصغير المشغل" else "Swipe Down to Minimize Player", checked = swipeDownMinimize) {
        vm.settings.setSwipeDownMinimizeEnabled(it)
    }
}

@Composable
fun AudioDspCategoryContent(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onOpenEq: () -> Unit
) {
    val isAr = strings.isArabic
    val spatialMode by vm.settings.spatialMode.collectAsState()
    val eightDSpeed by vm.settings.eightDRotationSpeed.collectAsState()
    val bassBoost by vm.settings.bassBoostPercent.collectAsState()
    val vocalClarity by vm.settings.vocalClarityBoost.collectAsState()
    val crossfadeSec by vm.settings.crossfadeSec.collectAsState()
    val loudnessNorm by vm.settings.loudnessNorm.collectAsState()
    val pitchShift by vm.settings.pitchShift.collectAsState()
    val ducking by vm.settings.audioFocusDucking.collectAsState()
    val streamMode by vm.settings.defaultStreamMode.collectAsState()

    OutlinedButton(onClick = onOpenEq, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(strings.equalizer, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }

    Text(strings.spatialSound, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            SpatialMode.OFF to strings.spatialOff,
            SpatialMode.SURROUND to strings.spatialSurround,
            SpatialMode.EIGHT_D to strings.spatial8D
        ).forEach { (mode, label) ->
            FilterChip(selected = spatialMode == mode, onClick = { vm.setSpatialMode(mode) }, label = { Text(label) })
        }
    }

    Text(if (isAr) "سرعة دوران 8D: ${"%.1f".format(eightDSpeed)}x" else "8D Rotation Speed: ${"%.1f".format(eightDSpeed)}x", style = MaterialTheme.typography.bodySmall)
    Slider(value = eightDSpeed, onValueChange = { vm.settings.setEightDRotationSpeed(it) }, valueRange = 0.4f..2.5f)

    Text(if (isAr) "تعزيز الجهير (Bass Boost): $bassBoost%" else "Bass Boost: $bassBoost%", style = MaterialTheme.typography.bodySmall)
    Slider(value = bassBoost.toFloat(), onValueChange = { vm.settings.setBassBoostPercent(it.toInt()) }, valueRange = 0f..100f)

    Text("${strings.crossfade}: ${crossfadeSec}s", style = MaterialTheme.typography.bodySmall)
    Slider(value = crossfadeSec.toFloat(), onValueChange = { vm.setCrossfadeSec(it.toInt()) }, valueRange = 0f..12f, steps = 11)

    Text(if (isAr) "طبقة الصوت (Pitch): ${"%.2f".format(pitchShift)}x" else "Pitch Shift: ${"%.2f".format(pitchShift)}x", style = MaterialTheme.typography.bodySmall)
    Slider(value = pitchShift, onValueChange = { vm.settings.setPitchShift(it) }, valueRange = 0.75f..1.25f)

    Text(if (isAr) "وضع البث الافتراضي" else "Default Stream Mode", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = streamMode == "audio", onClick = { vm.settings.setDefaultStreamMode("audio") }, label = { Text(strings.audioOnly) })
        FilterChip(selected = streamMode == "video", onClick = { vm.settings.setDefaultStreamMode("video") }, label = { Text(strings.videoMode) })
    }

    SettingsSwitchLine(if (isAr) "تعزيز وضوح الصوت والتجويد" else "Tajweed / Vocal Clarity Boost", checked = vocalClarity) {
        vm.settings.setVocalClarityBoost(it)
    }
    SettingsSwitchLine(strings.loudnessNorm, checked = loudnessNorm) {
        vm.setLoudnessNorm(it)
    }
    SettingsSwitchLine(if (isAr) "خفض الصوت تلقائياً للإشعارات" else "Audio Focus Ducking", checked = ducking) {
        vm.settings.setAudioFocusDucking(it)
    }
}

@Composable
fun SearchFilterCategoryContent(
    vm: AudcalcViewModel,
    strings: AppStrings,
    blocklistStatus: BlocklistStatus
) {
    val isAr = strings.isArabic
    val autoPlayOnSearch by vm.autoPlayOnSearch.collectAsState()
    val liveSuggestions by vm.settings.liveSearchSuggestionsEnabled.collectAsState()
    val searchHistoryEnabled by vm.settings.searchHistoryEnabled.collectAsState()
    val hideVideos by vm.settings.hideVideos.collectAsState()
    val customBlocked by vm.settings.customBlockedTerms.collectAsState()
    val spId by vm.settings.spotifyClientId.collectAsState()
    val spSecret by vm.settings.spotifyClientSecret.collectAsState()

    var newBlockedTerm by remember { mutableStateOf("") }
    var spIdInput by remember(spId) { mutableStateOf(spId) }
    var spSecretInput by remember(spSecret) { mutableStateOf(spSecret) }

    SettingsSwitchLine(
        label = strings.autoPlayFirstResult,
        subtitle = strings.autoPlayFirstResultDesc,
        checked = autoPlayOnSearch,
        onCheckedChange = { vm.setAutoPlayOnSearch(it) }
    )
    SettingsSwitchLine(
        label = if (isAr) "اقتراحات البحث الفورية" else "Live Filtered Search Suggestions",
        checked = liveSuggestions,
        onCheckedChange = { vm.settings.setLiveSearchSuggestionsEnabled(it) }
    )
    SettingsSwitchLine(
        label = if (isAr) "حفظ سجل البحث" else "Save Search History",
        checked = searchHistoryEnabled,
        onCheckedChange = { vm.settings.setSearchHistoryEnabled(it) }
    )
    SettingsSwitchLine(
        label = strings.hideVideos,
        checked = hideVideos,
        onCheckedChange = { vm.settings.setHideVideos(it) }
    )

    // Automatic hourly blocklist status (no manual sync button)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    strings.blocklistStatusFormat.format(blocklistStatus.version, blocklistStatus.blockedChannelCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                if (isAr) "يتم التحديث تلقائياً كل ساعة في الخلفية لحماية البحث والتشغيل"
                else "Automatically synced hourly in the background",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(strings.musicBlockedNotice, style = MaterialTheme.typography.bodySmall)
        }
    }

    Text(if (isAr) "كلمات وقنوات محظورة مخصصة" else "Custom Blocked Words & Channels", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = newBlockedTerm,
            onValueChange = { newBlockedTerm = it },
            placeholder = { Text(if (isAr) "أضف كلمة أو قناة..." else "Add word or channel...") },
            singleLine = true,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp)
        )
        Button(onClick = {
            val clean = newBlockedTerm.trim()
            if (clean.isNotEmpty()) {
                vm.addCustomBlockedTerm(clean)
                newBlockedTerm = ""
            }
        }) {
            Text(if (isAr) "إضافة" else "Add")
        }
    }
    if (customBlocked.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            customBlocked.forEach { term ->
                InputChip(
                    selected = true,
                    onClick = { vm.removeCustomBlockedTerm(term) },
                    label = { Text(term) },
                    trailingIcon = { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
        }
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    Text(strings.spotifyKeys, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    OutlinedTextField(value = spIdInput, onValueChange = { spIdInput = it }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = spSecretInput, onValueChange = { spSecretInput = it }, label = { Text("Client Secret") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(onClick = { vm.settings.setSpotifyCredentials(spIdInput, spSecretInput) }) {
        Text(strings.ok)
    }
}

@Composable
fun MushafCategoryContent(vm: AudcalcViewModel, strings: AppStrings) {
    val isAr = strings.isArabic
    val defaultRiwayah by vm.settings.defaultRiwayah.collectAsState()
    val featuredReciters by vm.settings.featuredRecitersEnabled.collectAsState()
    val quranFontSp by vm.settings.quranFontSizeSp.collectAsState()
    val showTafsir by vm.settings.showTafsirMuyassar.collectAsState()
    val showEnTrans by vm.settings.showEnglishTranslation.collectAsState()
    val autoScrollLyrics by vm.settings.autoScrollLyrics.collectAsState()

    Text(if (isAr) "الرواية الافتراضية" else "Default Riwayah", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "hafs" to (if (isAr) "حفص عن عاصم" else "Hafs"),
            "warsh" to (if (isAr) "ورش عن نافع" else "Warsh"),
            "qalun" to (if (isAr) "قالون" else "Qalun")
        ).forEach { (k, label) ->
            FilterChip(selected = defaultRiwayah == k, onClick = { vm.settings.setDefaultRiwayah(k) }, label = { Text(label) })
        }
    }

    SettingsSwitchLine(
        label = if (isAr) "عرض شريط القرّاء المميزين في الرئيسية" else "Show Featured Quran Reciters Shelf",
        checked = featuredReciters,
        onCheckedChange = { vm.settings.setFeaturedRecitersEnabled(it) }
    )

    Text(if (isAr) "حجم خط القرآن: ${quranFontSp}sp" else "Quran Font Size: ${quranFontSp}sp", style = MaterialTheme.typography.bodySmall)
    Slider(value = quranFontSp.toFloat(), onValueChange = { vm.settings.setQuranFontSizeSp(it.toInt()) }, valueRange = 16f..34f)

    SettingsSwitchLine(if (isAr) "عرض التفسير الميسّر" else "Show Tafsir Al-Muyassar", checked = showTafsir) {
        vm.settings.setShowTafsirMuyassar(it)
    }
    SettingsSwitchLine(if (isAr) "عرض الترجمة الإنجليزية" else "Show English Translation", checked = showEnTrans) {
        vm.settings.setShowEnglishTranslation(it)
    }
    SettingsSwitchLine(if (isAr) "تمرير الكلمات تلقائياً" else "Auto-scroll synced lyrics", checked = autoScrollLyrics) {
        vm.settings.setAutoScrollLyrics(it)
    }
}

@Composable
fun DownloadsBackupCategoryContent(
    vm: AudcalcViewModel,
    strings: AppStrings,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val context = LocalContext.current
    val isAr = strings.isArabic
    val defaultDlFmt by vm.settings.defaultDownloadFormat.collectAsState()
    val maxConcurrent by vm.settings.maxConcurrentDownloads.collectAsState()
    var cacheSizeLabel by remember { mutableStateOf(vm.computeCacheSizeLabel()) }

    Text(if (isAr) "صيغة التنزيل الافتراضية" else "Default Download Format", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("mp3" to "MP3 320k", "m4a" to "M4A", "opus" to "OPUS", "flac" to "FLAC", "mp4" to "MP4 HD")
            .forEach { (k, label) ->
                FilterChip(selected = defaultDlFmt == k, onClick = { vm.settings.setDefaultDownloadFormat(k) }, label = { Text(label) })
            }
    }

    Text(if (isAr) "التحميلات المتزامنة القصوى" else "Max Concurrent Downloads", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 2, 3).forEach { count ->
            FilterChip(selected = maxConcurrent == count, onClick = { vm.settings.setMaxConcurrentDownloads(count) }, label = { Text("$count") })
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (isAr) "الذاكرة المؤقتة: $cacheSizeLabel" else "Cache Size: $cacheSizeLabel",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(onClick = {
            vm.clearCoverAndStreamCache()
            cacheSizeLabel = vm.computeCacheSizeLabel()
            Toast.makeText(context, if (isAr) "تم مسح الذاكرة المؤقتة" else "Cache cleared", Toast.LENGTH_SHORT).show()
        }) {
            Text(if (isAr) "مسح الكاش" else "Clear Cache")
        }
    }

    Text(strings.backupRestore, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onExportBackup, modifier = Modifier.weight(1f)) {
            Text(strings.exportBackup, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f)) {
            Text(strings.importBackup, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
