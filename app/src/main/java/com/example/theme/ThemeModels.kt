package com.example.theme

import org.json.JSONArray
import org.json.JSONObject

enum class ThemePreset {
    SYSTEM, LIGHT, DARK, MIDNIGHT, PURPLE
}

enum class HomepageBackground {
    DEFAULT_GRADIENT, ZAGROS_DAWN, COSMIC_AURORA, SOLID_MINIMAL
}

enum class ToolbarPosition {
    TOP, BOTTOM
}

enum class TabAppearanceStyle {
    CARDS, COMPACT, PILL
}

enum class BrowserIconStyle {
    ROUNDED, OUTLINED, FILLED
}

data class BrowserThemeConfig(
    val id: String,
    val name: String,
    val preset: ThemePreset = ThemePreset.SYSTEM,
    val accentColorHex: Long = 0xFF0FA968,
    val background: HomepageBackground = HomepageBackground.DEFAULT_GRADIENT,
    val toolbarPosition: ToolbarPosition = ToolbarPosition.TOP,
    val tabStyle: TabAppearanceStyle = TabAppearanceStyle.CARDS,
    val iconStyle: BrowserIconStyle = BrowserIconStyle.ROUNDED,
    val isBuiltIn: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("preset", preset.name)
        put("accentColorHex", accentColorHex)
        put("background", background.name)
        put("toolbarPosition", toolbarPosition.name)
        put("tabStyle", tabStyle.name)
        put("iconStyle", iconStyle.name)
        put("isBuiltIn", isBuiltIn)
    }

    companion object {
        val DefaultThemes: List<BrowserThemeConfig> = listOf(
            BrowserThemeConfig(
                id = "kurd_default",
                name = "KURD Signature",
                preset = ThemePreset.SYSTEM,
                accentColorHex = 0xFF0FA968,
                background = HomepageBackground.DEFAULT_GRADIENT,
                toolbarPosition = ToolbarPosition.TOP,
                tabStyle = TabAppearanceStyle.CARDS,
                iconStyle = BrowserIconStyle.ROUNDED,
                isBuiltIn = true
            ),
            BrowserThemeConfig(
                id = "kurd_zagros",
                name = "Zagros Dawn",
                preset = ThemePreset.DARK,
                accentColorHex = 0xFFF5B731,
                background = HomepageBackground.ZAGROS_DAWN,
                toolbarPosition = ToolbarPosition.BOTTOM,
                tabStyle = TabAppearanceStyle.CARDS,
                iconStyle = BrowserIconStyle.ROUNDED,
                isBuiltIn = true
            ),
            BrowserThemeConfig(
                id = "kurd_midnight",
                name = "Midnight Obsidian",
                preset = ThemePreset.MIDNIGHT,
                accentColorHex = 0xFF38BDF8,
                background = HomepageBackground.COSMIC_AURORA,
                toolbarPosition = ToolbarPosition.BOTTOM,
                tabStyle = TabAppearanceStyle.PILL,
                iconStyle = BrowserIconStyle.OUTLINED,
                isBuiltIn = true
            ),
            BrowserThemeConfig(
                id = "kurd_purple",
                name = "Royal Violet",
                preset = ThemePreset.PURPLE,
                accentColorHex = 0xFFC084FC,
                background = HomepageBackground.COSMIC_AURORA,
                toolbarPosition = ToolbarPosition.TOP,
                tabStyle = TabAppearanceStyle.CARDS,
                iconStyle = BrowserIconStyle.FILLED,
                isBuiltIn = true
            ),
            BrowserThemeConfig(
                id = "kurd_light",
                name = "Crisp Daylight",
                preset = ThemePreset.LIGHT,
                accentColorHex = 0xFF0D9488,
                background = HomepageBackground.SOLID_MINIMAL,
                toolbarPosition = ToolbarPosition.TOP,
                tabStyle = TabAppearanceStyle.COMPACT,
                iconStyle = BrowserIconStyle.OUTLINED,
                isBuiltIn = true
            )
        )

        val AccentSwatches: List<Long> = listOf(
            0xFF0FA968, // KURD Emerald
            0xFFF5B731, // KURD Sun Gold
            0xFF38BDF8, // Sky Cyan
            0xFF6366F1, // Indigo
            0xFFA855F7, // Royal Purple
            0xFFEC4899, // Rose
            0xFFEF4444, // Crimson
            0xFF14B8A6  // Teal
        )

        fun fromJson(obj: JSONObject): BrowserThemeConfig {
            val preset = ThemePreset.entries.firstOrNull { it.name == obj.optString("preset") } ?: ThemePreset.SYSTEM
            val bg = HomepageBackground.entries.firstOrNull { it.name == obj.optString("background") }
                ?: HomepageBackground.DEFAULT_GRADIENT
            val toolbar = ToolbarPosition.entries.firstOrNull { it.name == obj.optString("toolbarPosition") }
                ?: ToolbarPosition.TOP
            val tabStyle = TabAppearanceStyle.entries.firstOrNull { it.name == obj.optString("tabStyle") }
                ?: TabAppearanceStyle.CARDS
            val iconStyle = BrowserIconStyle.entries.firstOrNull { it.name == obj.optString("iconStyle") }
                ?: BrowserIconStyle.ROUNDED
            return BrowserThemeConfig(
                id = obj.optString("id", "kurd_default"),
                name = obj.optString("name", "Custom Theme"),
                preset = preset,
                accentColorHex = obj.optLong("accentColorHex", 0xFF0FA968),
                background = bg,
                toolbarPosition = toolbar,
                tabStyle = tabStyle,
                iconStyle = iconStyle,
                isBuiltIn = obj.optBoolean("isBuiltIn", false)
            )
        }

        fun listFromJson(raw: String?): List<BrowserThemeConfig> {
            if (raw.isNullOrBlank()) return DefaultThemes
            return try {
                val array = JSONArray(raw)
                val parsed = buildList {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        add(fromJson(item))
                    }
                }
                parsed.ifEmpty { DefaultThemes }
            } catch (_: Exception) {
                DefaultThemes
            }
        }

        fun listToJson(themes: List<BrowserThemeConfig>): String {
            val array = JSONArray()
            themes.forEach { array.put(it.toJson()) }
            return array.toString()
        }
    }
}
