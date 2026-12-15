package com.example.tabs

import android.graphics.Bitmap
import com.example.search.UrlResolver
import java.util.UUID

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val url: String = UrlResolver.HOME_URL,
    val isPrivate: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val desktopMode: Boolean = false,
    val faviconUrl: String? = null,
    val faviconBitmap: Bitmap? = null,
    val previewBitmap: Bitmap? = null,
    val groupId: String? = null,
    val groupName: String? = null,
    val blockedAdsCount: Int = 0,
    val isSuspended: Boolean = false,
    val lastAccessedAt: Long = System.currentTimeMillis(),
    val lastSearchUrl: String? = null
) {
    val isHome: Boolean
        get() = url == UrlResolver.HOME_URL || url.isBlank()

    val isKurdSearch: Boolean
        get() = UrlResolver.isKurdSearchUrl(url)
}

data class ClosedTabRecord(
    val title: String,
    val url: String,
    val groupId: String?,
    val groupName: String?,
    val desktopMode: Boolean
)
