package com.example.tabs

import android.graphics.Bitmap
import com.example.search.UrlResolver
import com.example.storage.SavedTabEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

data class TabManagerState(
    val normalTabs: List<BrowserTab> = listOf(BrowserTab()),
    val privateTabs: List<BrowserTab> = emptyList(),
    val activeTabId: String = "",
    val activeSessionIsPrivate: Boolean = false,
    val closedTabs: List<ClosedTabRecord> = emptyList()
) {
    val currentSessionTabs: List<BrowserTab>
        get() = if (activeSessionIsPrivate) privateTabs else normalTabs

    val activeTab: BrowserTab?
        get() = currentSessionTabs.firstOrNull { it.id == activeTabId }
            ?: currentSessionTabs.firstOrNull()

    val normalTabCount: Int get() = normalTabs.size
    val privateTabCount: Int get() = privateTabs.size
}

class TabManager(private val maxActiveWebViews: Int = 6) {
    private val initialTab = BrowserTab()
    private val _state = MutableStateFlow(
        TabManagerState(
            normalTabs = listOf(initialTab),
            activeTabId = initialTab.id
        )
    )
    val state: StateFlow<TabManagerState> = _state.asStateFlow()

    fun restoreNormalTabs(
        saved: List<SavedTabEntity>,
        savedClosedTabs: List<ClosedTabRecord> = emptyList()
    ) {
        if (saved.isEmpty() && savedClosedTabs.isEmpty()) return
        val restored = saved.mapIndexed { index, entity ->
            BrowserTab(
                id = entity.id,
                title = entity.title,
                url = entity.url,
                isPrivate = false,
                groupId = entity.groupId,
                groupName = entity.groupName,
                desktopMode = entity.desktopMode,
                isSuspended = !entity.isActive && index >= maxActiveWebViews,
                lastAccessedAt = entity.lastAccessedAt,
                lastSearchUrl = if (UrlResolver.isKurdSearchUrl(entity.url)) entity.url else null
            )
        }
        _state.update { current ->
            val pendingExternalTabs = current.normalTabs.filter { !it.isHome && restored.none { r -> r.id == it.id } }
            val merged = (restored + pendingExternalTabs).ifEmpty { current.normalTabs }
            val activeId = when {
                pendingExternalTabs.isNotEmpty() -> pendingExternalTabs.last().id
                saved.isNotEmpty() -> saved.firstOrNull { it.isActive }?.id ?: merged.first().id
                else -> current.activeTabId
            }
            current.copy(
                normalTabs = merged,
                activeTabId = activeId,
                activeSessionIsPrivate = false,
                closedTabs = if (savedClosedTabs.isNotEmpty()) savedClosedTabs else current.closedTabs
            )
        }
    }

    fun exportNormalTabsForPersistence(): List<SavedTabEntity> {
        val current = _state.value
        return current.normalTabs.mapIndexed { index, tab ->
            SavedTabEntity(
                id = tab.id,
                title = tab.title,
                url = tab.url,
                groupId = tab.groupId,
                groupName = tab.groupName,
                orderIndex = index,
                isActive = !current.activeSessionIsPrivate && tab.id == current.activeTabId,
                desktopMode = tab.desktopMode,
                lastAccessedAt = tab.lastAccessedAt
            )
        }
    }

    fun newTab(
        url: String = UrlResolver.HOME_URL,
        isPrivate: Boolean = _state.value.activeSessionIsPrivate,
        switchToTab: Boolean = true,
        groupId: String? = null,
        groupName: String? = null
    ): BrowserTab {
        val created = BrowserTab(
            id = UUID.randomUUID().toString(),
            url = url,
            isPrivate = isPrivate,
            groupId = groupId,
            groupName = groupName
        )
        _state.update { s ->
            if (isPrivate) {
                val updated = enforceSuspension(s.privateTabs + created, created.id)
                s.copy(
                    privateTabs = updated,
                    activeTabId = if (switchToTab) created.id else s.activeTabId,
                    activeSessionIsPrivate = if (switchToTab) true else s.activeSessionIsPrivate
                )
            } else {
                val updated = enforceSuspension(s.normalTabs + created, created.id)
                s.copy(
                    normalTabs = updated,
                    activeTabId = if (switchToTab) created.id else s.activeTabId,
                    activeSessionIsPrivate = if (switchToTab) false else s.activeSessionIsPrivate
                )
            }
        }
        return created
    }

    fun switchSession(privateSession: Boolean) {
        _state.update { s ->
            if (privateSession) {
                val tabs = s.privateTabs.ifEmpty { listOf(BrowserTab(isPrivate = true)) }
                s.copy(
                    privateTabs = tabs,
                    activeSessionIsPrivate = true,
                    activeTabId = tabs.first().id
                )
            } else {
                val tabs = s.normalTabs.ifEmpty { listOf(BrowserTab(isPrivate = false)) }
                s.copy(
                    normalTabs = tabs,
                    activeSessionIsPrivate = false,
                    activeTabId = tabs.first().id
                )
            }
        }
    }

    fun selectTab(tabId: String) {
        _state.update { s ->
            val inPrivate = s.privateTabs.any { it.id == tabId }
            val inNormal = s.normalTabs.any { it.id == tabId }
            if (!inPrivate && !inNormal) return@update s
            val now = System.currentTimeMillis()
            if (inPrivate) {
                val updated = enforceSuspension(
                    s.privateTabs.map {
                        if (it.id == tabId) it.copy(isSuspended = false, lastAccessedAt = now) else it
                    },
                    tabId
                )
                s.copy(privateTabs = updated, activeTabId = tabId, activeSessionIsPrivate = true)
            } else {
                val updated = enforceSuspension(
                    s.normalTabs.map {
                        if (it.id == tabId) it.copy(isSuspended = false, lastAccessedAt = now) else it
                    },
                    tabId
                )
                s.copy(normalTabs = updated, activeTabId = tabId, activeSessionIsPrivate = false)
            }
        }
    }

    fun closeTab(tabId: String): Pair<Boolean, List<String>> {
        var privateSessionEnded = false
        val removedIds = mutableListOf(tabId)
        _state.update { s ->
            val targetPrivate = s.privateTabs.firstOrNull { it.id == tabId }
            if (targetPrivate != null) {
                val remaining = s.privateTabs.filterNot { it.id == tabId }
                if (remaining.isEmpty()) {
                    privateSessionEnded = true
                    val fallbackNormal = s.normalTabs.ifEmpty { listOf(BrowserTab(isPrivate = false)) }
                    s.copy(
                        normalTabs = fallbackNormal,
                        privateTabs = emptyList(),
                        activeSessionIsPrivate = false,
                        activeTabId = fallbackNormal.last().id
                    )
                } else {
                    val nextActive = if (s.activeTabId == tabId) remaining.last().id else s.activeTabId
                    s.copy(privateTabs = remaining, activeTabId = nextActive)
                }
            } else {
                val closing = s.normalTabs.firstOrNull { it.id == tabId }
                val remaining = s.normalTabs.filterNot { it.id == tabId }
                val closedStack = if (closing != null && !closing.isHome) {
                    (listOf(
                        ClosedTabRecord(
                            title = closing.title,
                            url = closing.url,
                            groupId = closing.groupId,
                            groupName = closing.groupName,
                            desktopMode = closing.desktopMode
                        )
                    ) + s.closedTabs).take(15)
                } else {
                    s.closedTabs
                }
                val finalNormal = remaining.ifEmpty { listOf(BrowserTab(isPrivate = false)) }
                val nextActive = if (s.activeTabId == tabId && !s.activeSessionIsPrivate) {
                    finalNormal.last().id
                } else {
                    s.activeTabId
                }
                s.copy(
                    normalTabs = finalNormal,
                    activeTabId = nextActive,
                    closedTabs = closedStack
                )
            }
        }
        return privateSessionEnded to removedIds
    }

    fun closeAllTabs(privateSession: Boolean): Pair<Boolean, List<String>> {
        val removedIds = mutableListOf<String>()
        _state.update { s ->
            if (privateSession) {
                removedIds.addAll(s.privateTabs.map { it.id })
                val fallbackNormal = s.normalTabs.ifEmpty { listOf(BrowserTab(isPrivate = false)) }
                s.copy(
                    normalTabs = fallbackNormal,
                    privateTabs = emptyList(),
                    activeSessionIsPrivate = false,
                    activeTabId = fallbackNormal.last().id
                )
            } else {
                removedIds.addAll(s.normalTabs.map { it.id })
                val closed = s.normalTabs
                    .filterNot { it.isHome }
                    .map {
                        ClosedTabRecord(
                            title = it.title,
                            url = it.url,
                            groupId = it.groupId,
                            groupName = it.groupName,
                            desktopMode = it.desktopMode
                        )
                    }
                val fresh = BrowserTab(isPrivate = false)
                s.copy(
                    normalTabs = listOf(fresh),
                    activeTabId = if (!s.activeSessionIsPrivate) fresh.id else s.activeTabId,
                    closedTabs = (closed + s.closedTabs).take(15)
                )
            }
        }
        return privateSession to removedIds
    }

    fun restoreLastClosedTab(): BrowserTab? {
        val record = _state.value.closedTabs.firstOrNull() ?: return null
        val restored = BrowserTab(
            title = record.title,
            url = record.url,
            isPrivate = false,
            groupId = record.groupId,
            groupName = record.groupName,
            desktopMode = record.desktopMode
        )
        _state.update { s ->
            s.copy(
                normalTabs = enforceSuspension(s.normalTabs + restored, restored.id),
                activeTabId = restored.id,
                activeSessionIsPrivate = false,
                closedTabs = s.closedTabs.drop(1)
            )
        }
        return restored
    }

    fun duplicateTab(tabId: String): BrowserTab? {
        val source = (_state.value.normalTabs + _state.value.privateTabs).firstOrNull { it.id == tabId }
            ?: return null
        return newTab(
            url = source.url,
            isPrivate = source.isPrivate,
            switchToTab = true,
            groupId = source.groupId,
            groupName = source.groupName
        )
    }

    fun moveTab(tabId: String, delta: Int) {
        _state.update { s ->
            val isPrivate = s.privateTabs.any { it.id == tabId }
            val list = (if (isPrivate) s.privateTabs else s.normalTabs).toMutableList()
            val idx = list.indexOfFirst { it.id == tabId }
            if (idx == -1) return@update s
            val targetIdx = (idx + delta).coerceIn(0, list.lastIndex)
            if (targetIdx == idx) return@update s
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            if (isPrivate) s.copy(privateTabs = list) else s.copy(normalTabs = list)
        }
    }

    fun assignTabGroup(tabId: String, groupName: String?) {
        val cleanName = groupName?.trim()?.takeIf { it.isNotEmpty() }
        val groupId = cleanName?.lowercase()
        updateTab(tabId) {
            it.copy(groupId = groupId, groupName = cleanName)
        }
    }

    fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _state.update { s ->
            s.copy(
                normalTabs = s.normalTabs.map { if (it.id == tabId) transform(it) else it },
                privateTabs = s.privateTabs.map { if (it.id == tabId) transform(it) else it }
            )
        }
    }

    fun incrementBlockedAds(tabId: String) {
        updateTab(tabId) { it.copy(blockedAdsCount = it.blockedAdsCount + 1) }
    }

    fun updatePreview(tabId: String, bitmap: Bitmap?) {
        if (bitmap == null) return
        updateTab(tabId) { it.copy(previewBitmap = bitmap) }
    }

    private fun enforceSuspension(tabs: List<BrowserTab>, activeId: String): List<BrowserTab> {
        if (tabs.size <= maxActiveWebViews) return tabs
        val activeOrderedIds = tabs
            .sortedByDescending { if (it.id == activeId) Long.MAX_VALUE else it.lastAccessedAt }
            .take(maxActiveWebViews)
            .map { it.id }
            .toSet()
        return tabs.map { tab ->
            if (!tab.isHome && tab.id !in activeOrderedIds) {
                tab.copy(isSuspended = true)
            } else {
                tab
            }
        }
    }
}
