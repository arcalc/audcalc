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
import com.arcalc.audcalc.data.PlaylistEntity
import com.arcalc.audcalc.data.PlaylistSerializer
import com.arcalc.audcalc.data.SpatialMode
import com.arcalc.audcalc.model.DownloadState
import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track
import com.arcalc.audcalc.theme.ThemeManager
import kotlinx.coroutines.launch


@Composable
fun DownloadsScreen(
    vm: AudcalcViewModel,
    strings: AppStrings
) {
    val downloads by vm.downloader.downloads.collectAsState()

    if (downloads.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(strings.noResults, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(downloads, key = { it.id }) { item ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${item.formatKey.uppercase()} • ${item.state.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        when (item.state) {
                            DownloadState.RUNNING, DownloadState.QUEUED -> {
                                IconButton(onClick = { vm.downloader.cancel(item.id) }) {
                                    Icon(Icons.Default.Cancel, contentDescription = strings.cancel)
                                }
                            }
                            DownloadState.FAILED, DownloadState.CANCELLED -> {
                                IconButton(onClick = { vm.downloader.retry(item.id) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                }
                                IconButton(onClick = { vm.downloader.remove(item.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null)
                                }
                            }
                            DownloadState.DONE -> {
                                IconButton(onClick = { vm.playback.playTrack(item.track) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = strings.playNow)
                                }
                                IconButton(onClick = { vm.downloader.remove(item.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null)
                                }
                            }
                        }
                    }

                    if (item.state == DownloadState.RUNNING) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (item.percent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        val speedTxt = if (item.speedBps > 0) {
                            if (item.speedBps >= 1_048_576) "%.1f MB/s".format(item.speedBps / 1_048_576.0)
                            else "%.0f KB/s".format(item.speedBps / 1024.0)
                        } else ""
                        val etaTxt = if (item.etaSec >= 0) "${item.etaSec}s" else ""
                        Text(
                            "${item.percent}% $speedTxt $etaTxt".trim(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (item.state == DownloadState.FAILED && item.error.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(item.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

