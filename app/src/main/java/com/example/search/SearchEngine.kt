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

    fun resolveInput(rawInput: String, engine: SearchEngine): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed == HOME_URL) return HOME_URL
        if (isKurdSearchUrl(trimmed)) return trimmed
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        val hasSpaces = trimmed.contains(' ')
        val looksLikeHost = !hasSpaces && (
            trimmed.startsWith("localhost", ignoreCase = true) ||
                domainPattern.matches(trimmed) ||
                (trimmed.contains('.') && !trimmed.endsWith('.'))
            )
        return if (looksLikeHost) {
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
