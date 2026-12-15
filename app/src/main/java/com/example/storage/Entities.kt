package com.example.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val folderName: String = "General",
    val faviconUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val faviconUrl: String? = null,
    val visitedAt: Long = System.currentTimeMillis()
)

enum class DownloadStatus {
    PENDING, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELLED
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val url: String,
    val fileName: String,
    val mimeType: String = "application/octet-stream",
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: String = DownloadStatus.PENDING.name,
    val localUri: String? = null,
    val filePath: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class PermissionDecision {
    ALLOW, ASK, BLOCK
}

enum class SitePermissionType {
    CAMERA, MICROPHONE, LOCATION, NOTIFICATIONS
}

@Entity(tableName = "site_permissions", primaryKeys = ["origin", "permissionType"])
data class SitePermissionEntity(
    val origin: String,
    val permissionType: String,
    val decision: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_tabs")
data class SavedTabEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val groupId: String? = null,
    val groupName: String? = null,
    val orderIndex: Int = 0,
    val isActive: Boolean = false,
    val desktopMode: Boolean = false,
    val lastAccessedAt: Long = System.currentTimeMillis()
)
