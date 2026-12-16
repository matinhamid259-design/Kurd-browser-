package com.example.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.localization.AppLanguage
import com.example.search.SearchEngine
import com.example.tabs.ClosedTabRecord
import com.example.theme.BrowserThemeConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kurd_browser_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

data class BrowserPreferences(
    val setupCompleted: Boolean = false,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val searchEngineId: String = SearchEngine.KURD_SEARCH.id,
    val adBlockEnabled: Boolean = true,
    val recordHistory: Boolean = true,
    val rememberSessionOnClose: Boolean = true,
    val miniAiSearchEnabled: Boolean = true,
    val desktopModeDefault: Boolean = false,
    val activeThemeId: String = "kurd_default",
    val savedThemes: List<BrowserThemeConfig> = BrowserThemeConfig.DefaultThemes,
    val defaultCameraPermission: PermissionDecision = PermissionDecision.ASK,
    val defaultMicPermission: PermissionDecision = PermissionDecision.ASK,
    val defaultLocationPermission: PermissionDecision = PermissionDecision.ASK,
    val defaultNotificationPermission: PermissionDecision = PermissionDecision.ASK,
    val savedClosedTabs: List<ClosedTabRecord> = emptyList(),
    val aiMemories: List<String> = emptyList()
) {
    val activeTheme: BrowserThemeConfig
        get() = savedThemes.firstOrNull { it.id == activeThemeId }
            ?: BrowserThemeConfig.DefaultThemes.first()
}

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val LANGUAGE = stringPreferencesKey("language")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
        val RECORD_HISTORY = booleanPreferencesKey("record_history")
        val REMEMBER_SESSION = booleanPreferencesKey("remember_session_on_close")
        val MINI_AI_SEARCH = booleanPreferencesKey("mini_ai_search_enabled")
        val DESKTOP_MODE = booleanPreferencesKey("desktop_mode")
        val ACTIVE_THEME_ID = stringPreferencesKey("active_theme_id")
        val SAVED_THEMES_JSON = stringPreferencesKey("saved_themes_json")
        val SAVED_CLOSED_TABS_JSON = stringPreferencesKey("saved_closed_tabs_json")
        val AI_MEMORIES_JSON = stringPreferencesKey("ai_memories_json")
        val DEF_CAMERA = stringPreferencesKey("def_camera")
        val DEF_MIC = stringPreferencesKey("def_mic")
        val DEF_LOCATION = stringPreferencesKey("def_location")
        val DEF_NOTIFICATIONS = stringPreferencesKey("def_notifications")
    }

    val preferencesFlow: Flow<BrowserPreferences> = context.dataStore.data
        .catch { cause ->
            if (cause is IOException) emit(emptyPreferences()) else throw cause
        }
        .map { prefs ->
        val themes = BrowserThemeConfig.listFromJson(prefs[Keys.SAVED_THEMES_JSON])
        val activeId = prefs[Keys.ACTIVE_THEME_ID] ?: "kurd_default"
        BrowserPreferences(
            setupCompleted = prefs[Keys.SETUP_COMPLETED] ?: false,
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            searchEngineId = prefs[Keys.SEARCH_ENGINE] ?: SearchEngine.KURD_SEARCH.id,
            adBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: true,
            recordHistory = prefs[Keys.RECORD_HISTORY] ?: true,
            rememberSessionOnClose = prefs[Keys.REMEMBER_SESSION] ?: true,
            miniAiSearchEnabled = prefs[Keys.MINI_AI_SEARCH] ?: true,
            desktopModeDefault = prefs[Keys.DESKTOP_MODE] ?: false,
            activeThemeId = activeId,
            savedThemes = themes,
            defaultCameraPermission = parseDecision(prefs[Keys.DEF_CAMERA]),
            defaultMicPermission = parseDecision(prefs[Keys.DEF_MIC]),
            defaultLocationPermission = parseDecision(prefs[Keys.DEF_LOCATION]),
            defaultNotificationPermission = parseDecision(prefs[Keys.DEF_NOTIFICATIONS]),
            savedClosedTabs = closedTabsFromJson(prefs[Keys.SAVED_CLOSED_TABS_JSON]),
            aiMemories = aiMemoriesFromJson(prefs[Keys.AI_MEMORIES_JSON])
        )
    }

    private fun parseDecision(raw: String?): PermissionDecision =
        PermissionDecision.entries.firstOrNull { it.name == raw } ?: PermissionDecision.ASK

    private fun closedTabsFromJson(raw: String?): List<ClosedTabRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val url = o.optString("url")
                    if (url.isNotBlank()) {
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

    private fun closedTabsToJson(list: List<ClosedTabRecord>): String {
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

    suspend fun setSetupCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.SETUP_COMPLETED] = completed }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setSearchEngine(engineId: String) {
        context.dataStore.edit { it[Keys.SEARCH_ENGINE] = engineId }
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AD_BLOCK_ENABLED] = enabled }
    }

    suspend fun setRecordHistory(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RECORD_HISTORY] = enabled }
    }

    private fun aiMemoriesFromJson(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun aiMemoriesToJson(list: List<String>): String {
        val arr = JSONArray()
        list.take(25).forEach { arr.put(it) }
        return arr.toString()
    }

    suspend fun setRememberSessionOnClose(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REMEMBER_SESSION] = enabled }
    }

    suspend fun setMiniAiSearchEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MINI_AI_SEARCH] = enabled }
    }

    suspend fun addAiMemory(note: String) {
        val clean = note.trim().take(200)
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = aiMemoriesFromJson(prefs[Keys.AI_MEMORIES_JSON])
            val updated = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(25)
            prefs[Keys.AI_MEMORIES_JSON] = aiMemoriesToJson(updated)
        }
    }

    suspend fun removeAiMemory(note: String) {
        context.dataStore.edit { prefs ->
            val current = aiMemoriesFromJson(prefs[Keys.AI_MEMORIES_JSON])
            val updated = current.filterNot { it == note }
            prefs[Keys.AI_MEMORIES_JSON] = aiMemoriesToJson(updated)
        }
    }

    suspend fun clearAiMemories() {
        context.dataStore.edit { it[Keys.AI_MEMORIES_JSON] = "[]" }
    }

    suspend fun saveClosedTabs(closedTabs: List<ClosedTabRecord>) {
        context.dataStore.edit { it[Keys.SAVED_CLOSED_TABS_JSON] = closedTabsToJson(closedTabs) }
    }

    suspend fun setDefaultPermission(type: SitePermissionType, decision: PermissionDecision) {
        context.dataStore.edit { prefs ->
            when (type) {
                SitePermissionType.CAMERA -> prefs[Keys.DEF_CAMERA] = decision.name
                SitePermissionType.MICROPHONE -> prefs[Keys.DEF_MIC] = decision.name
                SitePermissionType.LOCATION -> prefs[Keys.DEF_LOCATION] = decision.name
                SitePermissionType.NOTIFICATIONS -> prefs[Keys.DEF_NOTIFICATIONS] = decision.name
            }
        }
    }

    suspend fun selectTheme(themeId: String) {
        context.dataStore.edit { it[Keys.ACTIVE_THEME_ID] = themeId }
    }

    suspend fun saveThemes(themes: List<BrowserThemeConfig>, activeThemeId: String) {
        context.dataStore.edit {
            it[Keys.SAVED_THEMES_JSON] = BrowserThemeConfig.listToJson(themes)
            it[Keys.ACTIVE_THEME_ID] = activeThemeId
        }
    }

    suspend fun resetThemesToDefault() {
        context.dataStore.edit {
            it[Keys.SAVED_THEMES_JSON] = BrowserThemeConfig.listToJson(BrowserThemeConfig.DefaultThemes)
            it[Keys.ACTIVE_THEME_ID] = "kurd_default"
        }
    }

    suspend fun restoreAllPreferences(target: BrowserPreferences) {
        context.dataStore.edit {
            it[Keys.SETUP_COMPLETED] = target.setupCompleted
            it[Keys.LANGUAGE] = target.language.code
            it[Keys.SEARCH_ENGINE] = target.searchEngineId
            it[Keys.AD_BLOCK_ENABLED] = target.adBlockEnabled
            it[Keys.RECORD_HISTORY] = target.recordHistory
            it[Keys.REMEMBER_SESSION] = target.rememberSessionOnClose
            it[Keys.MINI_AI_SEARCH] = target.miniAiSearchEnabled
            it[Keys.ACTIVE_THEME_ID] = target.activeThemeId
            it[Keys.SAVED_THEMES_JSON] = BrowserThemeConfig.listToJson(target.savedThemes)
            it[Keys.SAVED_CLOSED_TABS_JSON] = closedTabsToJson(target.savedClosedTabs)
            it[Keys.AI_MEMORIES_JSON] = aiMemoriesToJson(target.aiMemories)
        }
    }
}
