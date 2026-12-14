package com.arcalc.audcalc.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arcalc.audcalc.providers.FeaturedReciter
import com.arcalc.audcalc.providers.QuranApiProvider

@Composable
fun QuranAudioScreen(vm: AudcalcViewModel, strings: AppStrings) {
    val isAr = strings.isRtl
    val reciters by vm.filteredReciters.collectAsState()
    val query by vm.sheikhSearchQuery.collectAsState()
    val riwayahFilter by vm.riwayahFilter.collectAsState()
    val currentTrack by vm.playback.currentTrack.collectAsState()

    var selectedReciter by remember { mutableStateOf<FeaturedReciter?>(null) }
    var surahFilter by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (isAr) "القرآن الكريم (صوتي بالكامل)" else "Holy Quran (Audio-Only)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (isAr) "${reciters.size} قارئ متاح • تشغيل مستمر • تحميل المصحف كامل"
                    else "${reciters.size} Reciters • Continuous Playback • Full Mushaf Download",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { vm.refreshLiveReciters() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Reciters")
            }
        }

        Spacer(Modifier.height(10.dp))

        if (selectedReciter == null) {
            // Search Any Sheikh / Reciter
            OutlinedTextField(
                value = query,
                onValueChange = { vm.setSheikhSearchQuery(it) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { vm.setSheikhSearchQuery("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                },
                placeholder = {
                    Text(if (isAr) "ابحث عن أي شيخ أو قارئ أو رواية..." else "Search any Sheikh, Reciter, or Riwayah...")
                }
            )

            Spacer(Modifier.height(10.dp))

            // Riwayah filter chips
            val riwayat = listOf("All", "Hafs", "Warsh", "Qalun", "Shu'bah", "Al-Duri")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                riwayat.forEach { riw ->
                    FilterChip(
                        selected = riwayahFilter == riw,
                        onClick = { vm.setRiwayahFilter(riw) },
                        label = { Text(riw) }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(reciters, key = { it.id }) { reciter ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedReciter = reciter },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (isAr) reciter.nameAr else reciter.nameEn,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${reciter.riwayah} • ${reciter.style}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = { vm.playReciterContinuous(reciter, 0) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play All")
                            }
                            IconButton(onClick = { vm.downloadFullMushaf(reciter) }) {
                                Icon(Icons.Default.Download, contentDescription = "Download Full Mushaf")
                            }
                        }
                    }
                }
            }
        } else {
            val reciter = selectedReciter!!
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedReciter = null; surahFilter = "" }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isAr) reciter.nameAr else reciter.nameEn,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${reciter.riwayah} • 114 ${if (isAr) "سورة" else "Surahs"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                FilledTonalButton(onClick = { vm.playReciterContinuous(reciter, 0) }) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isAr) "تشغيل الكل" else "Play All")
                }
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = { vm.downloadFullMushaf(reciter) }) {
                    Icon(Icons.Default.Download, contentDescription = "Download Full Mushaf")
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = surahFilter,
                onValueChange = { surahFilter = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text(if (isAr) "ابحث عن سورة..." else "Filter Surah...") }
            )
            Spacer(Modifier.height(8.dp))

            val surahs = remember(surahFilter) {
                val q = surahFilter.trim().lowercase()
                if (q.isEmpty()) QuranApiProvider.all114Surahs
                else QuranApiProvider.all114Surahs.filter {
                    it.nameAr.contains(q) || it.nameEn.lowercase().contains(q) || it.number.toString() == q
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(surahs, key = { it.number }) { surah ->
                    val track = remember(reciter.id, surah.number) {
                        QuranApiProvider.surahTrack(reciter, surah)
                    }
                    val isPlaying = currentTrack?.uid == track.uid
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.playReciterContinuous(reciter, surah.number - 1) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "%03d".format(surah.number),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "سورة ${surah.nameAr} — ${surah.nameEn}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "${surah.revelationType} • ${surah.ayahs} Ayahs",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { vm.downloader.enqueue(track, "mp3") }) {
                                Icon(Icons.Default.Download, contentDescription = "Download Surah")
                            }
                        }
                    }
                }
            }
        }
    }
}
