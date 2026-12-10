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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun CustomizationSection(
    vm: AudcalcViewModel,
    strings: AppStrings
) {
    val context = LocalContext.current
    val isAr = strings.isArabic

    val themeMode by vm.settings.themeMode.collectAsState()
    val tintEnabled by vm.settings.dynamicCoverTintEnabled.collectAsState()
    val tintIntensity by vm.settings.dynamicCoverTintIntensity.collectAsState()
    val fontScale by vm.settings.fontScaleMode.collectAsState()
    val cornerStyle by vm.settings.cornerStyle.collectAsState()
    val glassBlur by vm.settings.glassBlurEnabled.collectAsState()
    val miniStyle by vm.settings.miniPlayerStyle.collectAsState()

    val coverQuality by vm.settings.coverQualityMode.collectAsState()
    val seekSkip by vm.settings.seekSkipSeconds.collectAsState()
    val autoResume by vm.settings.autoResumePosition.collectAsState()
    val gapless by vm.settings.gaplessPlayback.collectAsState()
    val keepScreenOn by vm.settings.keepScreenOn.collectAsState()
    val swipeGestures by vm.settings.swipeGesturesEnabled.collectAsState()

    val eightDSpeed by vm.settings.eightDRotationSpeed.collectAsState()
    val bassBoost by vm.settings.bassBoostPercent.collectAsState()
    val vocalClarity by vm.settings.vocalClarityBoost.collectAsState()

    val quranFontSp by vm.settings.quranFontSizeSp.collectAsState()
    val showTafsir by vm.settings.showTafsirMuyassar.collectAsState()
    val showEnTrans by vm.settings.showEnglishTranslation.collectAsState()
    val autoScrollLyrics by vm.settings.autoScrollLyrics.collectAsState()
    val defaultDlFmt by vm.settings.defaultDownloadFormat.collectAsState()
    val customBlocked by vm.settings.customBlockedTerms.collectAsState()

    var newBlockedTerm by remember { mutableStateOf("") }
    var cacheSizeLabel by remember { mutableStateOf(vm.computeCacheSizeLabel()) }

    // 1. Appearance & Look & Feel
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (isAr) "المظهر والتصميم المتقدم" else "Appearance & Layout",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                if (isAr) "وضع السطوع" else "Theme Mode",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                    FilterChip(
                        selected = themeMode == k,
                        onClick = { vm.settings.setThemeMode(k) },
                        label = { Text(label) }
                    )
                }
            }

            SettingSwitchRow(
                label = if (isAr) "تلوين ديناميكي من الغلاف" else "Dynamic Cover-Art Tinting",
                checked = tintEnabled,
                onCheckedChange = { vm.settings.setDynamicCoverTintEnabled(it) }
            )
            if (tintEnabled) {
                Text(
                    if (isAr) "شدة التلوين: ${(tintIntensity * 100).toInt()}%" else "Tint Intensity: ${(tintIntensity * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = tintIntensity,
                    onValueChange = { vm.settings.setDynamicCoverTintIntensity(it) },
                    valueRange = 0f..1f
                )
            }

            Text(
                if (isAr) "حجم الخط" else "Font Scale",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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

            Text(
                if (isAr) "زوايا البطاقات" else "Corner Radius Style",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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

            SettingSwitchRow(
                label = if (isAr) "تأثير الزجاج والتمويه" else "Glassmorphism / Blur",
                checked = glassBlur,
                onCheckedChange = { vm.settings.setGlassBlurEnabled(it) }
            )

            Text(
                if (isAr) "نمط المشغّل المصغّر" else "Mini-Player Style",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    }

    // 2. Player, Artwork & Gestures
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (isAr) "المشغّل والدقة والإيماءات" else "Player, Artwork & Gestures",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                if (isAr) "جودة صور الأغلفة" else "Cover Art Resolution Mode",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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

            Text(
                if (isAr) "مدة التقديم والترجيع" else "Seek Skip Duration",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 10, 15, 30).forEach { sec ->
                    FilterChip(selected = seekSkip == sec, onClick = { vm.settings.setSeekSkipSeconds(sec) }, label = { Text("${sec}s") })
                }
            }

            SettingSwitchRow(
                label = if (isAr) "استئناف موضع التشغيل تلقائياً" else "Auto-resume saved position",
                checked = autoResume,
                onCheckedChange = { vm.settings.setAutoResumePosition(it) }
            )
            SettingSwitchRow(
                label = if (isAr) "تشغيل متواصل بدون فجوات" else "Gapless Playback",
                checked = gapless,
                onCheckedChange = { vm.settings.setGaplessPlayback(it) }
            )
            SettingSwitchRow(
                label = if (isAr) "إبقاء الشاشة مضاءة أثناء التشغيل" else "Keep Screen On while playing",
                checked = keepScreenOn,
                onCheckedChange = { vm.settings.setKeepScreenOn(it) }
            )
            SettingSwitchRow(
                label = if (isAr) "تفعيل إيماءات السحب والنقر" else "Enable Swipe & Tap Gestures",
                checked = swipeGestures,
                onCheckedChange = { vm.settings.setSwipeGesturesEnabled(it) }
            )
        }
    }

    // 3. Audio & DSP Engine
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (isAr) "معالج الصوت المتقدم (DSP)" else "Audio & DSP Engine",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                if (isAr) "سرعة دوران 8D: ${"%.1f".format(eightDSpeed)}x" else "8D Rotation Speed: ${"%.1f".format(eightDSpeed)}x",
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = eightDSpeed,
                onValueChange = { vm.settings.setEightDRotationSpeed(it) },
                valueRange = 0.4f..2.5f
            )
            Text(
                if (isAr) "تعزيز الجهير (Bass Boost): $bassBoost%" else "Bass Boost: $bassBoost%",
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = bassBoost.toFloat(),
                onValueChange = { vm.settings.setBassBoostPercent(it.toInt()) },
                valueRange = 0f..100f
            )
            SettingSwitchRow(
                label = if (isAr) "تعزيز وضوح الصوت والتجويد" else "Tajweed / Vocal Clarity Boost",
                checked = vocalClarity,
                onCheckedChange = { vm.settings.setVocalClarityBoost(it) }
            )
        }
    }

    // 4. Mushaf, Custom Blocked Terms & Storage
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (isAr) "المصحف والحظر المخصص والتخزين" else "Mushaf, Custom Filter & Storage",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                if (isAr) "حجم خط القرآن: ${quranFontSp}sp" else "Quran Font Size: ${quranFontSp}sp",
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = quranFontSp.toFloat(),
                onValueChange = { vm.settings.setQuranFontSizeSp(it.toInt()) },
                valueRange = 16f..34f
            )
            SettingSwitchRow(
                label = if (isAr) "عرض التفسير الميسّر" else "Show Tafsir Al-Muyassar",
                checked = showTafsir,
                onCheckedChange = { vm.settings.setShowTafsirMuyassar(it) }
            )
            SettingSwitchRow(
                label = if (isAr) "عرض الترجمة الإنجليزية" else "Show English Translation",
                checked = showEnTrans,
                onCheckedChange = { vm.settings.setShowEnglishTranslation(it) }
            )
            SettingSwitchRow(
                label = if (isAr) "تمرير الكلمات تلقائياً" else "Auto-scroll synced lyrics",
                checked = autoScrollLyrics,
                onCheckedChange = { vm.settings.setAutoScrollLyrics(it) }
            )

            Text(
                if (isAr) "صيغة التنزيل الافتراضية" else "Default Download Format",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("mp3" to "MP3 320k", "m4a" to "M4A", "opus" to "OPUS", "flac" to "FLAC", "mp4" to "MP4 HD")
                    .forEach { (k, label) ->
                        FilterChip(selected = defaultDlFmt == k, onClick = { vm.settings.setDefaultDownloadFormat(k) }, label = { Text(label) })
                    }
            }

            // Custom Blocked Words & Channels Manager
            Text(
                if (isAr) "كلمات وقنوات محظورة مخصصة" else "Custom Blocked Words & Channels",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newBlockedTerm,
                    onValueChange = { newBlockedTerm = it },
                    placeholder = { Text(if (isAr) "أضف كلمة أو قناة..." else "Add word or channel...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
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
                    Toast.makeText(
                        context,
                        if (isAr) "تم مسح الذاكرة المؤقتة" else "Cache cleared",
                        Toast.LENGTH_SHORT
                    ).show()
                }) {
                    Text(if (isAr) "مسح الكاش" else "Clear Cache")
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
