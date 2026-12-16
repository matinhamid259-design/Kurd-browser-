package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.downloads.RealDownloadManager
import com.example.localization.LocalBrowserStrings
import com.example.storage.DownloadEntity
import com.example.storage.DownloadStatus
import com.example.ui.components.BrowserIcons
import com.example.ui.theme.LocalBrowserThemeConfig
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    downloads: List<DownloadEntity>,
    onBack: () -> Unit,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onOpen: (DownloadEntity) -> Unit,
    onDelete: (DownloadEntity) -> Unit
) {
    BackHandler { onBack() }
    val strings = LocalBrowserStrings.current
    val themeConfig = LocalBrowserThemeConfig.current

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(strings.downloads) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("downloads_back_btn")) {
                        Icon(BrowserIcons.back(themeConfig.iconStyle), contentDescription = strings.back)
                    }
                }
            )
        }
    ) { innerPadding ->
        if (downloads.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))
                Text(strings.noDownloads, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                items(downloads, key = { it.id }) { item ->
                    val status = DownloadStatus.entries.firstOrNull { it.name == item.status } ?: DownloadStatus.PENDING
                    val statusLabel = when (status) {
                        DownloadStatus.PENDING, DownloadStatus.DOWNLOADING -> strings.statusDownloading
                        DownloadStatus.PAUSED -> strings.downloadPaused
                        DownloadStatus.COMPLETED -> strings.downloadCompleted
                        DownloadStatus.FAILED -> strings.downloadFailed
                        DownloadStatus.CANCELLED -> strings.downloadCancelled
                    }

                    Card(
                        onClick = {
                            if (status == DownloadStatus.COMPLETED) onOpen(item)
                        },
                        enabled = status == DownloadStatus.COMPLETED,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            disabledContentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.fileName,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sizeLabel = if (item.totalBytes > 0L) {
                                        "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)}"
                                    } else {
                                        formatBytes(item.downloadedBytes)
                                    }
                                    Text(
                                        text = "$statusLabel • $sizeLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    color = if (status == DownloadStatus.FAILED) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            if (status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PAUSED) {
                                Spacer(modifier = Modifier.height(8.dp))
                                if (item.totalBytes > 0L) {
                                    val progress = (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }

                            if (!item.errorMessage.isNullOrBlank() && status == DownloadStatus.FAILED) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = item.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                when (status) {
                                    DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> {
                                        IconButton(onClick = { onPause(item.id) }) {
                                            Icon(Icons.Rounded.Pause, contentDescription = strings.pause)
                                        }
                                        IconButton(onClick = { onCancel(item.id) }) {
                                            Icon(Icons.Rounded.Cancel, contentDescription = strings.cancel)
                                        }
                                    }
                                    DownloadStatus.PAUSED -> {
                                        IconButton(onClick = { onResume(item.id) }) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = strings.resume)
                                        }
                                        IconButton(onClick = { onCancel(item.id) }) {
                                            Icon(Icons.Rounded.Cancel, contentDescription = strings.cancel)
                                        }
                                    }
                                    DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                                        IconButton(onClick = { onResume(item.id) }) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = strings.retry)
                                        }
                                        IconButton(onClick = { onDelete(item) }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete)
                                        }
                                    }
                                    DownloadStatus.COMPLETED -> {
                                        val isApk = RealDownloadManager.isApkFile(item.fileName, item.mimeType)
                                        FilledTonalButton(
                                            onClick = { onOpen(item) },
                                            modifier = Modifier.testTag("download_open_btn_${item.id}")
                                        ) {
                                            Icon(
                                                imageVector = if (isApk) Icons.Rounded.Download else Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = null
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isApk) strings.installApp else strings.openFile)
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                        IconButton(onClick = { onDelete(item) }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
