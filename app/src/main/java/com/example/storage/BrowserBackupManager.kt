package com.example.storage

import com.example.localization.AppLanguage
import com.example.search.SearchEngine
import com.example.tabs.ClosedTabRecord
import com.example.theme.BrowserThemeConfig
import org.json.JSONArray
import org.json.JSONObject

data class BrowserBackupPayload(
    val preferences: BrowserPreferences,
    val bookmarks: List<BookmarkEntity>,
    val savedTabs: List<SavedTabEntity>,
    val closedTabs: List<ClosedTabRecord>
)

object BrowserBackupManager {
    private const val BACKUP_FORMAT_VERSION = 1

    fun serialize(payload: BrowserBackupPayload): String {
        val p = payload.preferences
        val root = JSONObject().apply {
            put("formatVersion", BACKUP_FORMAT_VERSION)
            put("app", "KURD Browser")
            put("exportedAt", System.currentTimeMillis())
            put(
                "preferences",
                JSONObject().apply {
                    put("setupCompleted", true)
                    put("language", p.language.code)
                    put("searchEngineId", p.searchEngineId)
                    put("adBlockEnabled", p.adBlockEnabled)
                    put("recordHistory", p.recordHistory)
                    put("rememberSessionOnClose", p.rememberSessionOnClose)
                    put("miniAiSearchEnabled", p.miniAiSearchEnabled)
                    put("activeThemeId", p.activeThemeId)
                    put("savedThemesJson", BrowserThemeConfig.listToJson(p.savedThemes))
                    put("aiMemories", JSONArray(SessionBackupStore.stringsToJson(p.aiMemories)))
                }
            )
            put(
                "bookmarks",
                JSONArray().apply {
                    payload.bookmarks.forEach { b ->
                        put(
                            JSONObject().apply {
                                put("title", b.title)
                                put("url", b.url)
                                put("folderName", b.folderName)
                                put("faviconUrl", b.faviconUrl.orEmpty())
                            }
                        )
                    }
                }
            )
            put("savedTabs", JSONArray(SessionBackupStore.savedTabsToJson(payload.savedTabs)))
            put("closedTabs", JSONArray(SessionBackupStore.closedTabsToJson(payload.closedTabs)))
        }
        return root.toString(2)
    }

    fun deserialize(rawJson: String): BrowserBackupPayload? {
        if (rawJson.isBlank()) return null
        return try {
            val root = JSONObject(rawJson)
            if (root.optString("app") != "KURD Browser" && !root.has("preferences")) return null
            val pObj = root.optJSONObject("preferences") ?: JSONObject()
            val themes = BrowserThemeConfig.listFromJson(pObj.optString("savedThemesJson").takeIf { it.isNotBlank() })
            val memories = SessionBackupStore.stringsFromJson(pObj.optJSONArray("aiMemories")?.toString())
            val closedTabs = SessionBackupStore.closedTabsFromJson(root.optJSONArray("closedTabs")?.toString())
            val savedTabs = SessionBackupStore.savedTabsFromJson(root.optJSONArray("savedTabs")?.toString())

            val prefs = BrowserPreferences(
                setupCompleted = true,
                language = AppLanguage.fromCode(pObj.optString("language").takeIf { it.isNotBlank() }),
                searchEngineId = pObj.optString("searchEngineId").takeIf { it.isNotBlank() } ?: SearchEngine.KURD_SEARCH.id,
                adBlockEnabled = pObj.optBoolean("adBlockEnabled", true),
                recordHistory = pObj.optBoolean("recordHistory", true),
                rememberSessionOnClose = pObj.optBoolean("rememberSessionOnClose", true),
                miniAiSearchEnabled = pObj.optBoolean("miniAiSearchEnabled", true),
                activeThemeId = pObj.optString("activeThemeId").takeIf { it.isNotBlank() } ?: "kurd_default",
                savedThemes = themes,
                savedClosedTabs = closedTabs,
                aiMemories = memories
            )

            val bookmarks = buildList {
                val arr = root.optJSONArray("bookmarks")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val b = arr.optJSONObject(i) ?: continue
                        val url = b.optString("url").trim()
                        if (url.isNotEmpty()) {
                            add(
                                BookmarkEntity(
                                    title = b.optString("title").ifBlank { url },
                                    url = url,
                                    folderName = b.optString("folderName").ifBlank { "General" },
                                    faviconUrl = b.optString("faviconUrl").takeIf { it.isNotBlank() }
                                )
                            )
                        }
                    }
                }
            }

            BrowserBackupPayload(
                preferences = prefs,
                bookmarks = bookmarks,
                savedTabs = savedTabs,
                closedTabs = closedTabs
            )
        } catch (_: Exception) {
            null
        }
    }
}
