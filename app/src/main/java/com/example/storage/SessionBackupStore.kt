package com.example.storage

import android.content.Context
import com.example.localization.AppLanguage
import com.example.search.SearchEngine
import com.example.tabs.ClosedTabRecord
import org.json.JSONArray
import org.json.JSONObject

data class SyncPrefsSnapshot(
    val setupCompleted: Boolean,
    val language: AppLanguage,
    val searchEngineId: String,
    val adBlockEnabled: Boolean,
    val geminiSearchEnabled: Boolean = true,
    val recordHistory: Boolean,
    val rememberSessionOnClose: Boolean,
    val activeThemeId: String
)

/**
 * Synchronous SharedPreferences mirror backed by commit() so critical browser state
 * (setup completion, open tabs, closed tabs, and settings) survives
 * immediate swipe-away, abrupt process kill, or interrupted DataStore writes.
 */
class SessionBackupStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasSnapshot(): Boolean = prefs.getBoolean(KEY_HAS_SNAPSHOT, false)

    fun isSetupCompleted(): Boolean = prefs.getBoolean(KEY_SETUP_COMPLETED, false)

    fun saveSetupCompletedSync(completed: Boolean) {
        prefs.edit()
            .putBoolean(KEY_SETUP_COMPLETED, completed)
            .putBoolean(KEY_HAS_SNAPSHOT, true)
            .commit()
    }

    fun savePrefsSync(browserPrefs: BrowserPreferences) {
        prefs.edit()
            .putBoolean(KEY_HAS_SNAPSHOT, true)
            .putBoolean(KEY_SETUP_COMPLETED, browserPrefs.setupCompleted)
            .putString(KEY_LANGUAGE, browserPrefs.language.code)
            .putString(KEY_SEARCH_ENGINE, browserPrefs.searchEngineId)
            .putBoolean(KEY_AD_BLOCK, browserPrefs.adBlockEnabled)
            .putBoolean(KEY_GEMINI_SEARCH, browserPrefs.geminiSearchEnabled)
            .putBoolean(KEY_RECORD_HISTORY, browserPrefs.recordHistory)
            .putBoolean(KEY_REMEMBER_SESSION, browserPrefs.rememberSessionOnClose)
            .putString(KEY_ACTIVE_THEME, browserPrefs.activeThemeId)
            .commit()
    }

    fun loadPrefsSnapshot(): SyncPrefsSnapshot? {
        if (!hasSnapshot()) return null
        return SyncPrefsSnapshot(
            setupCompleted = prefs.getBoolean(KEY_SETUP_COMPLETED, false),
            language = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, null)),
            searchEngineId = prefs.getString(KEY_SEARCH_ENGINE, null) ?: SearchEngine.KURD_SEARCH.id,
            adBlockEnabled = prefs.getBoolean(KEY_AD_BLOCK, true),
            geminiSearchEnabled = prefs.getBoolean(KEY_GEMINI_SEARCH, true),
            recordHistory = prefs.getBoolean(KEY_RECORD_HISTORY, true),
            rememberSessionOnClose = prefs.getBoolean(KEY_REMEMBER_SESSION, true),
            activeThemeId = prefs.getString(KEY_ACTIVE_THEME, null) ?: "kurd_default"
        )
    }

    fun saveTabsSync(savedTabs: List<SavedTabEntity>, closedTabs: List<ClosedTabRecord>) {
        prefs.edit()
            .putBoolean(KEY_HAS_SNAPSHOT, true)
            .putString(KEY_SAVED_TABS, savedTabsToJson(savedTabs))
            .putString(KEY_CLOSED_TABS, closedTabsToJson(closedTabs))
            .commit()
    }

    fun loadSavedTabs(): List<SavedTabEntity> =
        savedTabsFromJson(prefs.getString(KEY_SAVED_TABS, null))

    fun loadClosedTabs(): List<ClosedTabRecord> =
        closedTabsFromJson(prefs.getString(KEY_CLOSED_TABS, null))

    companion object {
        private const val PREFS_NAME = "kurd_browser_sync_state"
        private const val KEY_HAS_SNAPSHOT = "has_snapshot"
        private const val KEY_SETUP_COMPLETED = "setup_completed"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_AD_BLOCK = "ad_block"
        private const val KEY_GEMINI_SEARCH = "gemini_search"
        private const val KEY_RECORD_HISTORY = "record_history"
        private const val KEY_REMEMBER_SESSION = "remember_session"
        private const val KEY_ACTIVE_THEME = "active_theme"
        private const val KEY_SAVED_TABS = "saved_tabs"
        private const val KEY_CLOSED_TABS = "closed_tabs"

        fun savedTabsToJson(tabs: List<SavedTabEntity>): String {
            val arr = JSONArray()
            tabs.forEachIndexed { idx, tab ->
                arr.put(
                    JSONObject().apply {
                        put("id", tab.id)
                        put("title", tab.title)
                        put("url", tab.url)
                        put("groupId", tab.groupId.orEmpty())
                        put("groupName", tab.groupName.orEmpty())
                        put("orderIndex", idx)
                        put("isActive", tab.isActive)
                        put("desktopMode", tab.desktopMode)
                        put("lastAccessedAt", tab.lastAccessedAt)
                    }
                )
            }
            return arr.toString()
        }

        fun savedTabsFromJson(raw: String?): List<SavedTabEntity> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("id").trim()
                        val url = o.optString("url").trim()
                        if (id.isNotEmpty() && url.isNotEmpty()) {
                            add(
                                SavedTabEntity(
                                    id = id,
                                    title = o.optString("title"),
                                    url = url,
                                    groupId = o.optString("groupId").takeIf { it.isNotBlank() },
                                    groupName = o.optString("groupName").takeIf { it.isNotBlank() },
                                    orderIndex = o.optInt("orderIndex", i),
                                    isActive = o.optBoolean("isActive", false),
                                    desktopMode = o.optBoolean("desktopMode", false),
                                    lastAccessedAt = o.optLong("lastAccessedAt", System.currentTimeMillis())
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun closedTabsToJson(list: List<ClosedTabRecord>): String {
            val arr = JSONArray()
            list.take(15).forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("title", item.title)
                        put("url", item.url)
                        put("groupId", item.groupId.orEmpty())
                        put("groupName", item.groupName.orEmpty())
                        put("desktopMode", item.desktopMode)
                    }
                )
            }
            return arr.toString()
        }

        fun closedTabsFromJson(raw: String?): List<ClosedTabRecord> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val url = o.optString("url").trim()
                        if (url.isNotEmpty()) {
                            add(
                                ClosedTabRecord(
                                    title = o.optString("title"),
                                    url = url,
                                    groupId = o.optString("groupId").takeIf { it.isNotBlank() },
                                    groupName = o.optString("groupName").takeIf { it.isNotBlank() },
                                    desktopMode = o.optBoolean("desktopMode", false)
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
