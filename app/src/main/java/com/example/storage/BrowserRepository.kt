package com.example.storage

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

class BrowserRepository(private val db: KurdBrowserDatabase) {
    private val bookmarkDao = db.bookmarkDao()
    private val historyDao = db.historyDao()
    private val downloadDao = db.downloadDao()
    private val permissionDao = db.sitePermissionDao()
    private val savedTabDao = db.savedTabDao()

    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeBookmarks()
    val bookmarkFolders: Flow<List<String>> = bookmarkDao.observeFolders()
    val history: Flow<List<HistoryEntity>> = historyDao.observeHistory()
    val recentSites: Flow<List<HistoryEntity>> = historyDao.observeRecentUnique()
    val downloads: Flow<List<DownloadEntity>> = downloadDao.observeDownloads()
    val sitePermissions: Flow<List<SitePermissionEntity>> = permissionDao.observePermissions()

    fun observeIsBookmarked(url: String): Flow<Boolean> = bookmarkDao.observeIsBookmarked(url)

    suspend fun getAllBookmarksSnapshot(): List<BookmarkEntity> = bookmarkDao.getAllBookmarks()

    suspend fun addOrUpdateBookmark(title: String, url: String, folderName: String, faviconUrl: String?) {
        val existing = bookmarkDao.getByUrl(url)
        if (existing != null) {
            bookmarkDao.update(
                existing.copy(
                    title = title.ifBlank { existing.title },
                    folderName = folderName.ifBlank { "General" },
                    faviconUrl = faviconUrl ?: existing.faviconUrl
                )
            )
        } else {
            bookmarkDao.insert(
                BookmarkEntity(
                    title = title.ifBlank { url },
                    url = url,
                    folderName = folderName.ifBlank { "General" },
                    faviconUrl = faviconUrl
                )
            )
        }
    }

    suspend fun updateBookmark(bookmark: BookmarkEntity) {
        bookmarkDao.update(bookmark)
    }

    suspend fun deleteBookmarkById(id: Long) = bookmarkDao.deleteById(id)

    suspend fun deleteBookmarkByUrl(url: String) = bookmarkDao.deleteByUrl(url)

    suspend fun recordHistoryVisit(title: String, url: String, faviconUrl: String?) {
        if (url.isBlank() || url == "kurd://home" || url.startsWith("about:")) return
        historyDao.insert(
            HistoryEntity(
                title = title.ifBlank { url },
                url = url,
                faviconUrl = faviconUrl
            )
        )
    }

    suspend fun deleteHistoryItems(ids: List<Long>) {
        if (ids.isNotEmpty()) historyDao.deleteByIds(ids)
    }

    suspend fun clearAllHistory() = historyDao.clearAll()

    suspend fun getDownload(id: Long): DownloadEntity? = downloadDao.getById(id)
    suspend fun insertDownload(download: DownloadEntity): Long = downloadDao.insert(download)
    suspend fun updateDownload(download: DownloadEntity) = downloadDao.update(download)
    suspend fun deleteDownload(id: Long) = downloadDao.deleteById(id)

    suspend fun getSitePermission(origin: String, type: SitePermissionType): PermissionDecision? {
        val row = permissionDao.getPermission(origin, type.name) ?: return null
        return PermissionDecision.entries.firstOrNull { it.name == row.decision }
    }

    suspend fun setSitePermission(origin: String, type: SitePermissionType, decision: PermissionDecision) {
        permissionDao.upsert(
            SitePermissionEntity(
                origin = origin,
                permissionType = type.name,
                decision = decision.name
            )
        )
    }

    suspend fun revokeSitePermission(origin: String, type: String) {
        permissionDao.delete(origin, type)
    }

    suspend fun getSavedTabs(): List<SavedTabEntity> = savedTabDao.getSavedTabs()

    suspend fun replaceSavedTabs(tabs: List<SavedTabEntity>) {
        db.withTransaction {
            savedTabDao.clearAll()
            if (tabs.isNotEmpty()) {
                savedTabDao.insertAll(tabs)
            }
        }
    }
}
