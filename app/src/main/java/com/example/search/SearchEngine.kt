package com.example.search

import java.net.URI
import java.net.URLEncoder

enum class SearchEngine(
    val id: String,
    val displayName: String,
    val searchUrlTemplate: String,
    val homeUrl: String
) {
    KURD_SEARCH(
        id = "kurd_search",
        displayName = "KURD Search",
        searchUrlTemplate = "kurd://search?q=%s",
        homeUrl = "kurd://home"
    ),
    DUCKDUCKGO(
        id = "duckduckgo",
        displayName = "DuckDuckGo (Web)",
        searchUrlTemplate = "https://duckduckgo.com/?q=%s",
        homeUrl = "https://duckduckgo.com"
    ),
    STARTPAGE(
        id = "startpage",
        displayName = "Startpage",
        searchUrlTemplate = "https://www.startpage.com/sp/search?query=%s",
        homeUrl = "https://www.startpage.com"
    ),
    BRAVE(
        id = "brave",
        displayName = "Brave Search",
        searchUrlTemplate = "https://search.brave.com/search?q=%s",
        homeUrl = "https://search.brave.com"
    ),
    GOOGLE(
        id = "google",
        displayName = "Google",
        searchUrlTemplate = "https://www.google.com/search?q=%s",
        homeUrl = "https://www.google.com"
    ),
    BING(
        id = "bing",
        displayName = "Bing",
        searchUrlTemplate = "https://www.bing.com/search?q=%s",
        homeUrl = "https://www.bing.com"
    ),
    WIKIPEDIA(
        id = "wikipedia",
        displayName = "Wikipedia",
        searchUrlTemplate = "https://en.wikipedia.org/wiki/Special:Search?search=%s",
        homeUrl = "https://www.wikipedia.org"
    );

    fun buildSearchUrl(query: String): String =
        searchUrlTemplate.replace("%s", URLEncoder.encode(query.trim(), "UTF-8"))

    companion object {
        fun fromId(id: String?): SearchEngine =
            entries.firstOrNull { it.id == id } ?: KURD_SEARCH
    }
}

object UrlResolver {
    const val HOME_URL = "kurd://home"
    const val SEARCH_PREFIX = "kurd://search?q="
    private val domainPattern = Regex("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(:\\d+)?(/.*)?$")

    fun isKurdSearchUrl(url: String?): Boolean =
        !url.isNullOrBlank() && url.startsWith(SEARCH_PREFIX)

    fun buildKurdSearchUrl(query: String): String =
        "$SEARCH_PREFIX${URLEncoder.encode(query.trim(), "UTF-8")}"

    fun extractKurdSearchQuery(url: String?): String {
        if (!isKurdSearchUrl(url)) return ""
        val raw = url!!.removePrefix(SEARCH_PREFIX)
        return try {
            java.net.URLDecoder.decode(raw, "UTF-8")
        } catch (_: Exception) {
            raw
        }
    }

    fun isDirectUrl(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed == HOME_URL || isKurdSearchUrl(trimmed)) return false
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return true
        }
        val hasSpaces = trimmed.contains(' ')
        return !hasSpaces && (
            trimmed.startsWith("localhost", ignoreCase = true) ||
                domainPattern.matches(trimmed) ||
                (trimmed.contains('.') && !trimmed.endsWith('.'))
            )
    }

    fun extractSearchQuery(url: String?): String? {
        if (url.isNullOrBlank()) return null
        if (isKurdSearchUrl(url)) {
            return extractKurdSearchQuery(url).trim().takeIf { it.isNotEmpty() }
        }
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
            val path = uri.path.orEmpty()
            val params = parseQueryParams(uri.rawQuery)
            val raw = when {
                (host == "google.com" || host.startsWith("google.")) && path == "/search" -> {
                    val tbm = params["tbm"]?.lowercase()
                    val udm = params["udm"]?.lowercase()
                    if (tbm in setOf("isch", "vid", "nws") || udm in setOf("2", "7")) null else params["q"]
                }
                host == "duckduckgo.com" || host.endsWith(".duckduckgo.com") -> {
                    val ia = params["ia"]?.lowercase()
                    val iax = params["iax"]?.lowercase()
                    if (ia in setOf("images", "videos", "news") || iax in setOf("images", "videos", "news")) {
                        null
                    } else {
                        params["q"]
                    }
                }
                host == "bing.com" && path == "/search" -> params["q"]
                host == "search.brave.com" && path == "/search" -> params["q"]
                host == "startpage.com" && path == "/sp/search" -> params["query"] ?: params["q"]
                host.endsWith(".wikipedia.org") && path == "/wiki/Special:Search" -> params["search"]
                else -> null
            }
            raw?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            val value = if (eq >= 0) pair.substring(eq + 1) else ""
            if (key.isEmpty() || out.containsKey(key)) continue
            val decoded = try {
                java.net.URLDecoder.decode(value, "UTF-8")
            } catch (_: Exception) {
                value
            }
            out[key] = decoded
        }
        return out
    }

    fun resolveInput(rawInput: String, engine: SearchEngine): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed == HOME_URL) return HOME_URL
        if (isKurdSearchUrl(trimmed)) return trimmed
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        return if (isDirectUrl(trimmed)) {
            "https://$trimmed"
        } else {
            engine.buildSearchUrl(trimmed)
        }
    }

    fun extractOrigin(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase() ?: return url
            val host = uri.host?.lowercase() ?: return url
            val isDefaultPort = (scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80)
            val port = if (uri.port != -1 && !isDefaultPort) ":${uri.port}" else ""
            "$scheme://$host$port"
        } catch (_: Exception) {
            url
        }
    }
}
