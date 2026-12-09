package com.arcalc.audcalc.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arcalc.audcalc.providers.FeaturedReciter
import com.arcalc.audcalc.providers.QuranApiProvider
import com.arcalc.audcalc.providers.SurahMeta

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MushafScreen(
    vm: AudcalcViewModel,
    strings: AppStrings
) {
    val liveReciters by vm.liveReciters.collectAsState()
    val ayahs by vm.surahAyahs.collectAsState()
    val ayahsLoading by vm.ayahsLoading.collectAsState()

    var selectedRiwayah by remember { mutableStateOf("All") }
    var selectedReciter by remember { mutableStateOf(QuranApiProvider.featuredReciters.first()) }
    var browseByJuz by remember { mutableStateOf(false) }
    var searchFilter by remember { mutableStateOf("") }
    var readingSurah by remember { mutableStateOf<SurahMeta?>(null) }

    LaunchedEffect(Unit) {
        vm.refreshLiveReciters()
    }

    val filteredReciters = remember(liveReciters, selectedRiwayah) {
        val base = if (selectedRiwayah == "All") liveReciters
        else liveReciters.filter { it.riwayah.equals(selectedRiwayah, ignoreCase = true) }
        base.take(40)
    }

    val filteredSurahs = remember(searchFilter) {
        val q = searchFilter.trim()
        if (q.isEmpty()) QuranApiProvider.all114Surahs
        else QuranApiProvider.all114Surahs.filter {
            it.nameAr.contains(q) || it.nameEn.contains(q, true) || it.number.toString() == q
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (strings.isArabic) "المصحف المرتّل — 114 سورة • 30 جزءاً"
                else "Holy Mushaf — 114 Surahs • 30 Juz'",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            IconButton(
                onClick = {
                    val tracks = QuranApiProvider.all114Surahs.take(10).map {
                        QuranApiProvider.buildSurahTrack(selectedReciter, it, strings.isArabic)
                    }
                    tracks.forEach { vm.downloader.enqueue(it, "audio:mp3") }
                }
            ) {
                Icon(
                    Icons.Default.DownloadForOffline,
                    contentDescription = if (strings.isArabic) "تنزيل السور" else "Batch Download",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Riwayah filter chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 6.dp)
        ) {
            items(listOf("All", "Hafs", "Warsh", "Qalun")) { riw ->
                FilterChip(
                    selected = selectedRiwayah == riw,
                    onClick = { selectedRiwayah = riw },
                    label = {
                        Text(
                            when (riw) {
                                "Hafs" -> if (strings.isArabic) "حفص" else "Hafs"
                                "Warsh" -> if (strings.isArabic) "ورش" else "Warsh"
                                "Qalun" -> if (strings.isArabic) "قالون" else "Qalun"
                                else -> strings.allSources
                            }
                        )
                    }
                )
            }
        }

        // Reciter selector row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            items(filteredReciters, key = { it.id }) { reciter ->
                val isSelected = reciter.id == selectedReciter.id
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .border(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { selectedReciter = reciter }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = if (strings.isArabic) reciter.nameAr else reciter.nameEn,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${reciter.riwayah} • ${reciter.style}",
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Surah / Juz toggle + filter field
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchFilter,
                onValueChange = { searchFilter = it },
                singleLine = true,
                placeholder = {
                    Text(
                        if (strings.isArabic) "ابحث باسم السورة أو رقمها..." else "Filter Surah name or #...",
                        fontSize = 13.sp
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = !browseByJuz,
                onClick = { browseByJuz = false },
                label = { Text(if (strings.isArabic) "114 سورة" else "Surahs") }
            )
            FilterChip(
                selected = browseByJuz,
                onClick = { browseByJuz = true },
                label = { Text(if (strings.isArabic) "30 جزءاً" else "30 Juz'") }
            )
        }

        Spacer(Modifier.height(8.dp))

        if (browseByJuz) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                items(QuranApiProvider.all30Juz, key = { it.number }) { juz ->
                    val startSurah = QuranApiProvider.all114Surahs.firstOrNull { it.number == juz.startSurah }
                        ?: QuranApiProvider.all114Surahs.first()
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val track = QuranApiProvider.buildSurahTrack(selectedReciter, startSurah, strings.isArabic)
                                val allQueue = QuranApiProvider.all114Surahs.map {
                                    QuranApiProvider.buildSurahTrack(selectedReciter, it, strings.isArabic)
                                }
                                vm.playback.playTrack(track, allQueue, startSurah.number - 1, allowLocalBypass = true)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${juz.number}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (strings.isArabic) juz.nameAr else juz.nameEn,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (strings.isArabic) "يبدأ بسورة ${startSurah.nameAr}"
                                    else "Starts at ${startSurah.nameEn}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                            Icon(Icons.Default.PlayArrow, contentDescription = strings.playNow, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                items(filteredSurahs, key = { it.number }) { surah ->
                    val track = remember(selectedReciter.id, surah.number, strings.isArabic) {
                        QuranApiProvider.buildSurahTrack(selectedReciter, surah, strings.isArabic)
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val allQueue = QuranApiProvider.all114Surahs.map {
                                    QuranApiProvider.buildSurahTrack(selectedReciter, it, strings.isArabic)
                                }
                                vm.playback.playTrack(track, allQueue, surah.number - 1, allowLocalBypass = true)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${surah.number}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (strings.isArabic) "${surah.nameAr} (${surah.nameEn})"
                                    else "${surah.nameEn} • ${surah.nameAr}",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${surah.ayahs} Ayahs • ${surah.revelationType} • Juz' ${surah.juzStart}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            }
                            IconButton(
                                onClick = {
                                    readingSurah = surah
                                    vm.loadSurahAyahs(surah.number)
                                }
                            ) {
                                Icon(Icons.Default.MenuBook, contentDescription = "Ayah & Tafsir", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(
                                onClick = { vm.downloader.enqueue(track, "audio:mp3") }
                            ) {
                                Icon(Icons.Default.Download, contentDescription = strings.download, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }

    // Ayah + Translation + Tafsir Al-Muyassar Reader Modal
    readingSurah?.let { surah ->
        ModalBottomSheet(
            onDismissRequest = { readingSurah = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .heightIn(max = 540.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "سورة ${surah.nameAr} • ${surah.nameEn}",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Button(
                        onClick = {
                            val track = QuranApiProvider.buildSurahTrack(selectedReciter, surah, strings.isArabic)
                            vm.playback.playTrack(track, allowLocalBypass = true)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(strings.playNow)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (ayahsLoading) {
                    Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (ayahs.isEmpty()) {
                    Text(
                        text = if (strings.isArabic) "تعذر تحميل الآيات — تحقق من الاتصال بالإنترنت."
                        else "Could not load Ayahs — check your connection.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(ayahs, key = { it.verseKey }) { ayah ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "${ayah.arabicText} ﴿${ayah.numberInSurah}﴾",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (ayah.translationEn.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(ayah.translationEn, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                    }
                                    if (ayah.tafsirMuyassar.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "التفسير الميسر: ${ayah.tafsirMuyassar}",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
