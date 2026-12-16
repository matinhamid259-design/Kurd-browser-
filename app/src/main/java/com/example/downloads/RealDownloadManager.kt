package com.example.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.storage.BrowserRepository
import com.example.storage.DownloadEntity
import com.example.storage.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class RealDownloadManager(
    private val context: Context,
    private val repository: BrowserRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeJobs = ConcurrentHashMap<Long, Job>()

    init {
        ensureNotificationChannel()
    }

    fun enqueueDownload(
        url: String,
        userAgent: String? = null,
        contentDisposition: String? = null,
        mimeType: String? = null,
        contentLength: Long = -1L
    ) {
        val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            .ifBlank { "download_${System.currentTimeMillis()}" }
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() }
            ?: guessMimeFromFilename(guessedName)

        scope.launch {
            val id = repository.insertDownload(
                DownloadEntity(
                    url = url,
                    fileName = guessedName,
                    mimeType = resolvedMime,
                    totalBytes = contentLength,
                    downloadedBytes = 0L,
                    status = DownloadStatus.PENDING.name
                )
            )
            startOrResumeJob(id, userAgent)
        }
    }

    fun pauseDownload(downloadId: Long) {
        activeJobs[downloadId]?.cancel()
        activeJobs.remove(downloadId)
        scope.launch {
            val current = repository.getDownload(downloadId) ?: return@launch
            if (current.status == DownloadStatus.DOWNLOADING.name || current.status == DownloadStatus.PENDING.name) {
                repository.updateDownload(
                    current.copy(
                        status = DownloadStatus.PAUSED.name,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun resumeDownload(downloadId: Long) {
        if (activeJobs.containsKey(downloadId)) return
        scope.launch {
            startOrResumeJob(downloadId, null)
        }
    }

    fun cancelDownload(downloadId: Long) {
        activeJobs[downloadId]?.cancel()
        activeJobs.remove(downloadId)
        scope.launch {
            val current = repository.getDownload(downloadId) ?: return@launch
            current.filePath?.let { path ->
                runCatching { File(path).delete() }
            }
            repository.updateDownload(
                current.copy(
                    status = DownloadStatus.CANCELLED.name,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteDownloadRecord(download: DownloadEntity) {
        activeJobs[download.id]?.cancel()
        activeJobs.remove(download.id)
        scope.launch {
            download.filePath?.let { runCatching { File(it).delete() } }
            repository.deleteDownload(download.id)
        }
    }

    private fun startOrResumeJob(downloadId: Long, userAgent: String?) {
        val job = scope.launch {
            val entity = repository.getDownload(downloadId) ?: return@launch
            val tempDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "kurd_downloads")
            if (!tempDir.exists()) tempDir.mkdirs()

            val existingFile = entity.filePath?.let { File(it) }
            val targetFile = if (existingFile != null && (existingFile.parentFile?.exists() == true || existingFile.parentFile?.mkdirs() == true)) {
                existingFile
            } else {
                uniqueFile(tempDir, entity.fileName)
            }
            var existingBytes = if (targetFile.exists()) targetFile.length() else 0L

            repository.updateDownload(
                entity.copy(
                    status = DownloadStatus.DOWNLOADING.name,
                    filePath = targetFile.absolutePath,
                    downloadedBytes = existingBytes,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis()
                )
            )

            try {
                val requestBuilder = Request.Builder().url(entity.url)
                if (!userAgent.isNullOrBlank()) {
                    requestBuilder.header("User-Agent", userAgent)
                }
                if (existingBytes > 0L) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                }

                client.newCall(requestBuilder.build()).execute().use { response ->
                    val supportsRangeResume = response.code == 206 && existingBytes > 0L
                    if (!response.isSuccessful && response.code != 206) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    if (!supportsRangeResume && existingBytes > 0L) {
                        // Server restarted full stream from byte 0
                        existingBytes = 0L
                        if (targetFile.exists()) targetFile.delete()
                    }

                    val body = response.body ?: throw IllegalStateException("Empty response body")
                    val contentLength = body.contentLength()
                    val totalBytes = when {
                        supportsRangeResume && contentLength > 0L -> existingBytes + contentLength
                        contentLength > 0L -> contentLength
                        entity.totalBytes > 0L -> entity.totalBytes
                        else -> -1L
                    }

                    val responseMime = response.header("Content-Type")?.substringBefore(';')?.trim()
                    val effectiveMime = responseMime?.takeIf { it.isNotBlank() } ?: entity.mimeType

                    var downloaded = existingBytes
                    RandomAccessFile(targetFile, "rw").use { raf ->
                        raf.seek(existingBytes)
                        body.byteStream().use { input ->
                            val buffer = ByteArray(16 * 1024)
                            var lastUpdate = System.currentTimeMillis()
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                raf.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastUpdate >= 250L) {
                                    lastUpdate = now
                                    repository.updateDownload(
                                        entity.copy(
                                            status = DownloadStatus.DOWNLOADING.name,
                                            fileName = targetFile.name,
                                            mimeType = effectiveMime,
                                            totalBytes = totalBytes,
                                            downloadedBytes = downloaded,
                                            filePath = targetFile.absolutePath,
                                            updatedAt = now
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Export after RandomAccessFile is closed so all bytes are flushed on Android 9+ filesystems.
                    val exportedUri = exportToPublicDownloadsIfSupported(targetFile, effectiveMime)
                    val finalUri = exportedUri ?: runCatching {
                        FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            targetFile
                        ).toString()
                    }.getOrNull()

                    repository.updateDownload(
                        entity.copy(
                            status = DownloadStatus.COMPLETED.name,
                            fileName = targetFile.name,
                            mimeType = effectiveMime,
                            totalBytes = if (totalBytes > 0L) totalBytes else downloaded,
                            downloadedBytes = downloaded,
                            filePath = targetFile.absolutePath,
                            localUri = finalUri,
                            errorMessage = null,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    notifyDownloadCompleted(targetFile.name)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val latest = repository.getDownload(downloadId)
                if (latest != null && latest.status != DownloadStatus.PAUSED.name && latest.status != DownloadStatus.CANCELLED.name) {
                    repository.updateDownload(
                        latest.copy(
                            status = DownloadStatus.FAILED.name,
                            downloadedBytes = if (targetFile.exists()) targetFile.length() else latest.downloadedBytes,
                            filePath = targetFile.absolutePath,
                            errorMessage = e.localizedMessage ?: "Download interrupted",
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            } finally {
                activeJobs.remove(downloadId)
            }
        }
        activeJobs[downloadId] = job
    }

    private fun exportToPublicDownloadsIfSupported(file: File, mimeType: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/KURD Browser")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { input ->
                    input.copyTo(output)
                }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun openDownloadedFile(download: DownloadEntity): Boolean {
        val mime = download.mimeType.ifBlank { "*/*" }
        val candidates = buildList<Uri> {
            if (!download.localUri.isNullOrBlank()) {
                runCatching { Uri.parse(download.localUri) }.getOrNull()?.let { add(it) }
            }
            if (!download.filePath.isNullOrBlank()) {
                val file = File(download.filePath)
                if (file.exists()) {
                    runCatching {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    }.getOrNull()?.let { add(it) }
                }
            }
        }
        for (uri in candidates) {
            val opened = runCatching {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
            }.isSuccess
            if (opened) return true
        }
        return false
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun guessMimeFromFilename(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "KURD Browser Downloads",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun notifyDownloadCompleted(fileName: String) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText("$fileName downloaded")
                .setAutoCancel(true)
                .build()
            nm.notify(fileName.hashCode(), notification)
        } catch (_: SecurityException) {
            // User declined POST_NOTIFICATIONS — browsing & downloads continue normally.
        } catch (_: RuntimeException) {
            // OEM notification throttling or unavailable notification service on older ROMs.
        }
    }

    companion object {
        private const val CHANNEL_ID = "kurd_downloads"
    }
}
