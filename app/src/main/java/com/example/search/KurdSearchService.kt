package com.example.search

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class KurdSearchTab {
    ALL,
    WEB,
    IMAGES,
    VIDEOS,
    NEWS,
    TOPICS
}

data class KurdInstantAnswer(
    val heading: String,
    val abstractText: String,
    val abstractSource: String,
    val abstractUrl: String,
    val answerText: String,
    val imageUrl: String? = null
)

data class KurdSearchResult(
    val title: String,
    val url: String,
    val displayDomain: String,
    val snippet: String
)

data class KurdRelatedTopic(
    val title: String,
    val url: String
)

data class KurdImageResult(
    val title: String,
    val imageUrl: String,
    val thumbnailUrl: String,
    val sourceUrl: String,
    val domain: String,
    val width: Int = 0,
    val height: Int = 0
)

data class KurdVideoResult(
    val title: String,
    val url: String,
    val description: String,
    val thumbnailUrl: String,
    val duration: String,
    val publisher: String,
    val publishedLabel: String
)

data class KurdNewsResult(
    val title: String,
    val url: String,
    val snippet: String,
    val source: String,
    val imageUrl: String? = null,
    val publishedLabel: String = ""
)

data class KurdSearchResponse(
    val query: String,
    val instantAnswer: KurdInstantAnswer? = null,
    val webResults: List<KurdSearchResult> = emptyList(),
    val relatedTopics: List<KurdRelatedTopic> = emptyList(),
    val previewImages: List<KurdImageResult> = emptyList(),
    val previewNews: List<KurdNewsResult> = emptyList(),
    val ddgWebBlocked: Boolean = false,
    val errorMessage: String? = null
)

class KurdSearchService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val vqdCache = ConcurrentHashMap<String, String>()

    suspend fun searchAll(query: String): KurdSearchResponse = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext KurdSearchResponse(query = "")
        }

        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")

        coroutineScope {
            val vqdDeferred = async { resolveVqd(cleanQuery, encoded) }
            val instantDeferred = async { fetchInstantAnswer(encoded) }
            val wikiDeferred = async { fetchWikipediaResults(cleanQuery, encoded) }

            val vqd = vqdDeferred.await()
            val webDeferred = async { fetchWebResults(cleanQuery, encoded, vqd) }
            val imagesDeferred = async { fetchImagesInternal(cleanQuery, encoded, vqd).take(8) }
            val newsDeferred = async { fetchNewsInternal(cleanQuery, encoded, vqd).take(4) }

            val (instant, related) = instantDeferred.await()
            val (ddgResults, webError, ddgBlocked) = webDeferred.await()
            val wikiResults = wikiDeferred.await()
            val previewImages = imagesDeferred.await()
            val previewNews = newsDeferred.await()

            val mergedWeb = buildList {
                val seen = HashSet<String>()
                fun addUnique(item: KurdSearchResult) {
                    if (item.url.startsWith("http") && seen.add(item.url.trimEnd('/'))) {
                        add(item)
                    }
                }
                ddgResults.forEach(::addUnique)
                if (size < 4) {
                    if (instant != null && instant.abstractUrl.startsWith("http")) {
                        addUnique(
                            KurdSearchResult(
                                title = instant.heading.ifBlank { cleanQuery },
                                url = instant.abstractUrl,
                                displayDomain = extractDomainBreadcrumb(instant.abstractUrl),
                                snippet = instant.abstractText.ifBlank { instant.answerText }
                            )
                        )
                    }
                    wikiResults.forEach(::addUnique)
                    related.take(6).forEach { topic ->
                        val splitIdx = topic.title.indexOf(" - ")
                        val title = if (splitIdx > 2) topic.title.substring(0, splitIdx) else topic.title.take(80)
                        val snippet = if (splitIdx > 2) topic.title.substring(splitIdx + 3) else ""
                        addUnique(
                            KurdSearchResult(
                                title = title.trim(),
                                url = topic.url,
                                displayDomain = extractDomainBreadcrumb(topic.url),
                                snippet = snippet.trim()
                            )
                        )
                    }
                }
            }.take(20)

            val effectiveError = if (
                mergedWeb.isEmpty() &&
                instant == null &&
                related.isEmpty() &&
                previewImages.isEmpty() &&
                previewNews.isEmpty()
            ) {
                webError ?: "No results available right now."
            } else {
                null
            }

            KurdSearchResponse(
                query = cleanQuery,
                instantAnswer = instant,
                webResults = mergedWeb,
                relatedTopics = related,
                previewImages = previewImages,
                previewNews = previewNews,
                ddgWebBlocked = ddgBlocked,
                errorMessage = effectiveError
            )
        }
    }

    suspend fun searchImages(query: String): List<KurdImageResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val vqd = resolveVqd(cleanQuery, encoded)
        fetchImagesInternal(cleanQuery, encoded, vqd)
    }

    suspend fun searchVideos(query: String): List<KurdVideoResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val vqd = resolveVqd(cleanQuery, encoded)
        fetchVideosInternal(encoded, vqd)
    }

    suspend fun searchNews(query: String): List<KurdNewsResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val vqd = resolveVqd(cleanQuery, encoded)
        fetchNewsInternal(cleanQuery, encoded, vqd)
    }

    suspend fun fetchFootballHomeNews(): List<KurdNewsResult> = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode("football", "UTF-8")
        val vqd = resolveVqd("football", encoded)
        val ddgNews = fetchDuckDuckGoNews(encoded, vqd)
        if (ddgNews.isNotEmpty()) {
            ddgNews.take(10)
        } else {
            fetchRssFeed("https://feeds.bbci.co.uk/sport/football/rss.xml", "BBC Sport").take(10)
        }
    }

    private fun resolveVqd(cleanQuery: String, encodedQuery: String): String? {
        vqdCache[cleanQuery]?.let { return it }
        val urls = listOf(
            "https://duckduckgo.com/?q=$encodedQuery&ia=web",
            "https://html.duckduckgo.com/html/?q=$encodedQuery"
        )
        for (url in urls) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val token = extractVqdToken(body)
                        if (!token.isNullOrBlank()) {
                            vqdCache[cleanQuery] = token
                            return token
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun fetchImagesInternal(
        cleanQuery: String,
        encodedQuery: String,
        vqd: String?
    ): List<KurdImageResult> {
        if (!vqd.isNullOrBlank()) {
            try {
                val req = Request.Builder()
                    .url("https://duckduckgo.com/i.js?l=us-en&o=json&q=$encodedQuery&vqd=$vqd&f=,,,,,&p=1")
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://duckduckgo.com/")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val parsed = parseImagesJson(resp.body?.string().orEmpty())
                        if (parsed.isNotEmpty()) return parsed
                    }
                }
            } catch (_: Exception) {
            }
        }

        // Open Wikimedia Commons image search fallback if DDG image JSON is throttled
        return try {
            val wikiUrl =
                "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch=$encodedQuery&gsrnamespace=6&prop=imageinfo&iiprop=url|size&iiurlwidth=640&format=json&gsrlimit=20"
            val req = Request.Builder()
                .url(wikiUrl)
                .header("User-Agent", "KURDBrowser/1.0 (https://kurdbrowser.org)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                parseWikimediaImagesJson(resp.body?.string().orEmpty())
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchVideosInternal(encodedQuery: String, vqd: String?): List<KurdVideoResult> {
        if (vqd.isNullOrBlank()) return emptyList()
        return try {
            val req = Request.Builder()
                .url("https://duckduckgo.com/v.js?l=us-en&o=json&q=$encodedQuery&vqd=$vqd&f=,,,,,")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://duckduckgo.com/")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                parseVideosJson(resp.body?.string().orEmpty())
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchNewsInternal(cleanQuery: String, encodedQuery: String, vqd: String?): List<KurdNewsResult> {
        val ddg = fetchDuckDuckGoNews(encodedQuery, vqd)
        if (ddg.isNotEmpty()) return ddg
        if (cleanQuery.contains("football", ignoreCase = true) || cleanQuery.contains("soccer", ignoreCase = true)) {
            val bbc = fetchRssFeed("https://feeds.bbci.co.uk/sport/football/rss.xml", "BBC Sport")
            if (bbc.isNotEmpty()) return bbc
        }
        return fetchRssFeed(
            "https://news.google.com/rss/search?q=$encodedQuery&hl=en-US&gl=US&ceid=US:en",
            "Google News"
        )
    }

    private fun fetchDuckDuckGoNews(encodedQuery: String, vqd: String?): List<KurdNewsResult> {
        if (vqd.isNullOrBlank()) return emptyList()
        return try {
            val req = Request.Builder()
                .url("https://duckduckgo.com/news.js?l=us-en&o=json&q=$encodedQuery&vqd=$vqd&p=1")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://duckduckgo.com/")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                parseNewsJson(resp.body?.string().orEmpty())
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchRssFeed(feedUrl: String, defaultSource: String): List<KurdNewsResult> {
        return try {
            val req = Request.Builder()
                .url(feedUrl)
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                parseRssNewsXml(resp.body?.string().orEmpty(), defaultSource)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchInstantAnswer(encodedQuery: String): Pair<KurdInstantAnswer?, List<KurdRelatedTopic>> {
        return try {
            val req = Request.Builder()
                .url("https://api.duckduckgo.com/?q=$encodedQuery&format=json&no_html=1&skip_disambig=1")
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null to emptyList()
                val body = resp.body?.string().orEmpty()
                parseInstantAnswerJson(body)
            }
        } catch (_: Exception) {
            null to emptyList()
        }
    }

    private fun fetchWebResults(
        cleanQuery: String,
        encodedQuery: String,
        vqd: String?
    ): Triple<List<KurdSearchResult>, String?, Boolean> {
        var lastError: String? = null
        var ddgBlocked = false

        // Tier 1: DuckDuckGo d.js organic index when vqd is available
        if (!vqd.isNullOrBlank()) {
            try {
                val djsUrl =
                    "https://links.duckduckgo.com/d.js?q=$encodedQuery&l=us-en&p=1&s=0&vqd=$vqd&o=json&dl=en&ct=US&ss_mkt=us&sp=1&ex=-1"
                val req = Request.Builder()
                    .url(djsUrl)
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://duckduckgo.com/")
                    .header("Accept", "application/json, text/javascript, */*; q=0.01")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (isBotChallengeHtml(resp.code, body)) {
                        ddgBlocked = true
                    } else if (resp.code == 200) {
                        val parsed = parseDdgDjsResults(body)
                        if (parsed.isNotEmpty()) {
                            return Triple(parsed, null, false)
                        }
                    }
                }
            } catch (e: Exception) {
                lastError = e.localizedMessage
            }
        }

        // Tier 2: DuckDuckGo HTML and Lite (POST then GET, rejecting bot challenges like HTTP 202)
        val attempts: List<Request> = listOf(
            Request.Builder()
                .url("https://html.duckduckgo.com/html/")
                .post(FormBody.Builder().add("q", cleanQuery).build()),
            Request.Builder()
                .url("https://html.duckduckgo.com/html/?q=$encodedQuery"),
            Request.Builder()
                .url("https://lite.duckduckgo.com/lite/")
                .post(FormBody.Builder().add("q", cleanQuery).build()),
            Request.Builder()
                .url("https://lite.duckduckgo.com/lite/?q=$encodedQuery")
        ).map { builder ->
            builder
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Referer", "https://duckduckgo.com/")
                .build()
        }

        for (req in attempts) {
            try {
                client.newCall(req).execute().use { resp ->
                    val html = resp.body?.string().orEmpty()
                    if (isBotChallengeHtml(resp.code, html)) {
                        ddgBlocked = true
                        return@use
                    }
                    if (resp.code == 200) {
                        val parsed = parseHtmlResults(html)
                        if (parsed.isNotEmpty()) {
                            return Triple(parsed, null, false)
                        }
                    } else {
                        lastError = "Search service returned HTTP ${resp.code}"
                    }
                }
            } catch (e: Exception) {
                lastError = e.localizedMessage ?: "Network unavailable"
            }
        }
        return Triple(emptyList(), lastError, ddgBlocked)
    }

    private fun fetchWikipediaResults(cleanQuery: String, encodedQuery: String): List<KurdSearchResult> {
        val hasKurdishScript = containsArabicOrKurdishScript(cleanQuery)
        val langs = if (hasKurdishScript) listOf("ckb", "en") else listOf("en")
        val results = mutableListOf<KurdSearchResult>()
        val seen = HashSet<String>()
        for (lang in langs) {
            try {
                val url =
                    "https://$lang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encodedQuery&srlimit=6&utf8=&format=json"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "KURDBrowser/1.2 (https://kurdbrowser.org)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    parseWikipediaSearchJson(resp.body?.string().orEmpty(), lang).forEach { item ->
                        if (seen.add(item.url)) results.add(item)
                    }
                }
            } catch (_: Exception) {
            }
        }
        return results.take(8)
    }

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val vqdRegex = Regex("""vqd[=:]\s*['"]?([0-9]+-[0-9]+(?:-[0-9]+)?)['"]?""")
        private val htmlResultAnchorRegex = Regex(
            """<a[^>]*class=["'][^"']*(?:result__a|result-link)[^"']*["'][^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val htmlResultAnchorHrefFirstRegex = Regex(
            """<a[^>]*href=["']([^"']+)["'][^>]*class=["'][^"']*(?:result__a|result-link)[^"']*["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val htmlSnippetRegex = Regex(
            """<(?:a|div|td)[^>]*class=["'][^"']*(?:result__snippet|result-snippet)[^"']*["'][^>]*>(.*?)</(?:a|div|td)>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val rssItemRegex = Regex("<item>(.*?)</item>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val rssTitleRegex = Regex("<title>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val rssLinkRegex = Regex("<link>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</link>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val rssDescRegex = Regex("<description>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</description>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val rssPubDateRegex = Regex("<pubDate>(.*?)</pubDate>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val rssSourceRegex = Regex("<source[^>]*>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</source>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val rssThumbRegex = Regex("""<media:thumbnail[^>]*url=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val djsLoadRegex = Regex("""DDG\.pageLayout\.load\(\s*['"]d['"]\s*,\s*(\[.*?])\s*\)""", setOf(RegexOption.DOT_MATCHES_ALL))
        private val tagStripRegex = Regex("<[^>]+>")
        private val whitespaceRegex = Regex("\\s+")
        private val numericEntityRegex = Regex("&#(x?)([0-9a-fA-F]+);")

        fun isBotChallengeHtml(statusCode: Int, html: String): Boolean {
            if (statusCode == 202 || statusCode == 403 || statusCode == 418 || statusCode == 429 || statusCode == 503) {
                return true
            }
            val lower = html.lowercase()
            return lower.contains("anomaly.js") ||
                lower.contains("challenge-form") ||
                lower.contains("bots use duckduckgo") ||
                lower.contains("cc=botnet")
        }

        fun containsArabicOrKurdishScript(text: String): Boolean =
            text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }

        fun parseDdgDjsResults(raw: String): List<KurdSearchResult> {
            if (raw.isBlank()) return emptyList()
            return try {
                val trimmed = raw.trim()
                val arr = when {
                    trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("results")
                    trimmed.startsWith("[") -> JSONArray(trimmed)
                    else -> djsLoadRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { JSONArray(it) }
                } ?: return emptyList()
                buildList {
                    val seen = HashSet<String>()
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val url = unwrapDuckDuckGoRedirect(item.optString("u").ifBlank { item.optString("c") }.trim())
                        if (!url.startsWith("http")) continue
                        if (url.contains("duckduckgo.com/y.js") || url.contains("ad_domain=")) continue
                        if (!seen.add(url)) continue
                        val title = cleanHtmlText(item.optString("t"))
                        if (title.isBlank()) continue
                        val snippet = cleanHtmlText(item.optString("a"))
                        add(
                            KurdSearchResult(
                                title = title,
                                url = url,
                                displayDomain = extractDomainBreadcrumb(url),
                                snippet = snippet
                            )
                        )
                    }
                }.take(20)
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseWikipediaSearchJson(jsonText: String, lang: String): List<KurdSearchResult> {
            if (jsonText.isBlank()) return emptyList()
            return try {
                val arr = JSONObject(jsonText).optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val title = item.optString("title").trim()
                        if (title.isBlank()) continue
                        val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
                        val url = "https://$lang.wikipedia.org/wiki/$slug"
                        val snippet = cleanHtmlText(item.optString("snippet"))
                        add(
                            KurdSearchResult(
                                title = title,
                                url = url,
                                displayDomain = "$lang.wikipedia.org › wiki",
                                snippet = snippet
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun extractVqdToken(html: String): String? =
            vqdRegex.find(html)?.groupValues?.getOrNull(1)

        fun parseImagesJson(jsonText: String): List<KurdImageResult> {
            if (jsonText.isBlank()) return emptyList()
            return try {
                val arr = JSONObject(jsonText).optJSONArray("results") ?: return emptyList()
                buildList {
                    for (i in 0 until minOf(arr.length(), 40)) {
                        val item = arr.optJSONObject(i) ?: continue
                        val imageUrl = item.optString("image").trim()
                        val thumbUrl = item.optString("thumbnail").trim().ifBlank { imageUrl }
                        val sourceUrl = item.optString("url").trim()
                        if (!imageUrl.startsWith("http")) continue
                        val title = cleanHtmlText(item.optString("title")).ifBlank { extractDomainBreadcrumb(sourceUrl) }
                        add(
                            KurdImageResult(
                                title = title,
                                imageUrl = imageUrl,
                                thumbnailUrl = thumbUrl,
                                sourceUrl = sourceUrl.ifBlank { imageUrl },
                                domain = extractDomainBreadcrumb(sourceUrl.ifBlank { imageUrl }),
                                width = item.optInt("width", 0),
                                height = item.optInt("height", 0)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseWikimediaImagesJson(jsonText: String): List<KurdImageResult> {
            if (jsonText.isBlank()) return emptyList()
            return try {
                val pages = JSONObject(jsonText).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
                val keys = pages.keys()
                buildList {
                    while (keys.hasNext()) {
                        val page = pages.optJSONObject(keys.next()) ?: continue
                        val infoArr = page.optJSONArray("imageinfo") ?: continue
                        val info = infoArr.optJSONObject(0) ?: continue
                        val fullUrl = info.optString("url").trim()
                        if (!fullUrl.startsWith("http")) continue
                        val lower = fullUrl.lowercase()
                        if (lower.endsWith(".svg") || lower.endsWith(".pdf") || lower.endsWith(".ogg") || lower.endsWith(".webm")) {
                            continue
                        }
                        val thumbUrl = info.optString("thumburl").trim().ifBlank { fullUrl }
                        val descUrl = info.optString("descriptionurl").trim().ifBlank { fullUrl }
                        val title = page.optString("title").removePrefix("File:").substringBeforeLast('.')
                        add(
                            KurdImageResult(
                                title = title,
                                imageUrl = fullUrl,
                                thumbnailUrl = thumbUrl,
                                sourceUrl = descUrl,
                                domain = "commons.wikimedia.org",
                                width = info.optInt("width", 0),
                                height = info.optInt("height", 0)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseVideosJson(jsonText: String): List<KurdVideoResult> {
            if (jsonText.isBlank()) return emptyList()
            return try {
                val arr = JSONObject(jsonText).optJSONArray("results") ?: return emptyList()
                buildList {
                    for (i in 0 until minOf(arr.length(), 25)) {
                        val item = arr.optJSONObject(i) ?: continue
                        val videoUrl = item.optString("content").trim()
                        if (!videoUrl.startsWith("http")) continue
                        val images = item.optJSONObject("images")
                        val thumb = images?.optString("medium").orEmpty()
                            .ifBlank { images?.optString("large").orEmpty() }
                            .ifBlank { images?.optString("small").orEmpty() }
                        add(
                            KurdVideoResult(
                                title = cleanHtmlText(item.optString("title")),
                                url = videoUrl,
                                description = cleanHtmlText(item.optString("description")),
                                thumbnailUrl = thumb,
                                duration = item.optString("duration").trim(),
                                publisher = item.optString("publisher").trim().ifBlank { extractDomainBreadcrumb(videoUrl) },
                                publishedLabel = item.optString("published").trim().take(10)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseNewsJson(jsonText: String): List<KurdNewsResult> {
            if (jsonText.isBlank()) return emptyList()
            return try {
                val arr = JSONObject(jsonText).optJSONArray("results") ?: return emptyList()
                buildList {
                    for (i in 0 until minOf(arr.length(), 25)) {
                        val item = arr.optJSONObject(i) ?: continue
                        val url = item.optString("url").trim()
                        if (!url.startsWith("http")) continue
                        val image = item.optString("image").trim().takeIf { it.startsWith("http") }
                        val relativeTime = item.optString("relative_time").trim()
                        add(
                            KurdNewsResult(
                                title = cleanHtmlText(item.optString("title")),
                                url = url,
                                snippet = cleanHtmlText(item.optString("excerpt")),
                                source = item.optString("source").trim().ifBlank { extractDomainBreadcrumb(url) },
                                imageUrl = image,
                                publishedLabel = relativeTime
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseRssNewsXml(xml: String, defaultSource: String): List<KurdNewsResult> {
            if (xml.isBlank()) return emptyList()
            return rssItemRegex.findAll(xml).mapNotNull { itemMatch ->
                val block = itemMatch.groupValues[1]
                val title = cleanHtmlText(rssTitleRegex.find(block)?.groupValues?.getOrNull(1).orEmpty())
                val url = rssLinkRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                if (title.isBlank() || !url.startsWith("http")) return@mapNotNull null
                val snippet = cleanHtmlText(rssDescRegex.find(block)?.groupValues?.getOrNull(1).orEmpty())
                val pubDate = rssPubDateRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty().take(16)
                val source = cleanHtmlText(rssSourceRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()).ifBlank { defaultSource }
                val thumb = rssThumbRegex.find(block)?.groupValues?.getOrNull(1)?.trim()
                KurdNewsResult(
                    title = title,
                    url = url,
                    snippet = snippet,
                    source = source,
                    imageUrl = thumb,
                    publishedLabel = pubDate
                )
            }.take(15).toList()
        }

        fun parseInstantAnswerJson(jsonText: String): Pair<KurdInstantAnswer?, List<KurdRelatedTopic>> {
            if (jsonText.isBlank()) return null to emptyList()
            return try {
                val obj = JSONObject(jsonText)
                val heading = obj.optString("Heading").trim()
                val abstractText = obj.optString("AbstractText").trim()
                val abstractSource = obj.optString("AbstractSource").trim()
                val abstractUrl = obj.optString("AbstractURL").trim()
                val answer = obj.optString("Answer").trim()
                val rawImage = obj.optString("Image").trim()
                val imageUrl = when {
                    rawImage.startsWith("http") -> rawImage
                    rawImage.startsWith("/") -> "https://duckduckgo.com$rawImage"
                    else -> null
                }

                val instant = if (abstractText.isNotEmpty() || answer.isNotEmpty()) {
                    KurdInstantAnswer(
                        heading = heading.ifBlank { abstractSource.ifBlank { "Instant Answer" } },
                        abstractText = abstractText,
                        abstractSource = abstractSource,
                        abstractUrl = abstractUrl,
                        answerText = answer,
                        imageUrl = imageUrl
                    )
                } else {
                    null
                }

                val relatedList = mutableListOf<KurdRelatedTopic>()
                val relatedArray = obj.optJSONArray("RelatedTopics")
                if (relatedArray != null) {
                    for (i in 0 until minOf(relatedArray.length(), 12)) {
                        val item = relatedArray.optJSONObject(i) ?: continue
                        val topicUrl = item.optString("FirstURL").trim()
                        val topicText = item.optString("Text").trim()
                        if (topicUrl.startsWith("http") && topicText.isNotEmpty()) {
                            relatedList.add(KurdRelatedTopic(title = topicText, url = topicUrl))
                        } else {
                            val subTopics = item.optJSONArray("Topics")
                            if (subTopics != null) {
                                for (j in 0 until minOf(subTopics.length(), 4)) {
                                    val sub = subTopics.optJSONObject(j) ?: continue
                                    val subUrl = sub.optString("FirstURL").trim()
                                    val subText = sub.optString("Text").trim()
                                    if (subUrl.startsWith("http") && subText.isNotEmpty()) {
                                        relatedList.add(KurdRelatedTopic(title = subText, url = subUrl))
                                    }
                                }
                            }
                        }
                    }
                }

                instant to relatedList.distinctBy { it.url }.take(8)
            } catch (_: Exception) {
                null to emptyList()
            }
        }

        fun parseHtmlResults(html: String): List<KurdSearchResult> {
            if (html.isBlank()) return emptyList()

            val primaryMatches = htmlResultAnchorRegex.findAll(html).toList()
            val matches = if (primaryMatches.isNotEmpty()) {
                primaryMatches
            } else {
                htmlResultAnchorHrefFirstRegex.findAll(html).toList()
            }
            if (matches.isEmpty()) return emptyList()

            val snippetMatches = htmlSnippetRegex.findAll(html).toList()
            val results = mutableListOf<KurdSearchResult>()
            val seenUrls = HashSet<String>()

            matches.forEachIndexed { index, match ->
                val rawHref = decodeHtmlEntities(match.groupValues[1].trim())
                val resolvedUrl = unwrapDuckDuckGoRedirect(rawHref)
                if (!resolvedUrl.startsWith("http://") && !resolvedUrl.startsWith("https://")) {
                    return@forEachIndexed
                }
                val domain = extractDomainBreadcrumb(resolvedUrl)
                if (domain.contains("duckduckgo.com/y.js") || resolvedUrl.contains("ad_domain=")) {
                    return@forEachIndexed
                }
                if (!seenUrls.add(resolvedUrl)) return@forEachIndexed

                val title = cleanHtmlText(match.groupValues[2])
                if (title.isBlank()) return@forEachIndexed

                val nextStart = matches.getOrNull(index + 1)?.range?.first ?: html.length
                val snippetHtml = snippetMatches
                    .firstOrNull { it.range.first in match.range.last..nextStart }
                    ?.groupValues?.getOrNull(1)
                    .orEmpty()
                val snippet = cleanHtmlText(snippetHtml)

                results.add(
                    KurdSearchResult(
                        title = title,
                        url = resolvedUrl,
                        displayDomain = domain,
                        snippet = snippet
                    )
                )
            }

            return results.take(20)
        }

        fun unwrapDuckDuckGoRedirect(rawHref: String): String {
            val normalized = when {
                rawHref.startsWith("//") -> "https:$rawHref"
                rawHref.startsWith("/") -> "https://duckduckgo.com$rawHref"
                else -> rawHref
            }
            return try {
                val uri = URI(normalized)
                val query = uri.rawQuery ?: return normalized
                val uddgParam = query.split('&')
                    .firstOrNull { it.startsWith("uddg=") }
                    ?.substringAfter("uddg=")
                if (!uddgParam.isNullOrBlank()) {
                    URLDecoder.decode(uddgParam, "UTF-8")
                } else {
                    normalized
                }
            } catch (_: Exception) {
                normalized
            }
        }

        fun extractDomainBreadcrumb(url: String): String {
            return try {
                val uri = URI(url)
                val host = uri.host?.removePrefix("www.") ?: return url
                val pathSegments = uri.path
                    ?.split('/')
                    ?.filter { it.isNotBlank() }
                    ?.take(2)
                    ?.joinToString(" › ")
                if (pathSegments.isNullOrBlank()) host else "$host › $pathSegments"
            } catch (_: Exception) {
                url
            }
        }

        fun cleanHtmlText(raw: String): String {
            val stripped = raw.replace(tagStripRegex, " ")
            return decodeHtmlEntities(stripped)
                .replace(whitespaceRegex, " ")
                .trim()
        }

        fun decodeHtmlEntities(input: String): String {
            var text = input
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ")
            text = numericEntityRegex.replace(text) { mr ->
                val isHex = mr.groupValues[1].equals("x", ignoreCase = true)
                val num = mr.groupValues[2].toIntOrNull(if (isHex) 16 else 10)
                if (num != null && num in 32..0x10FFFF) {
                    String(Character.toChars(num))
                } else {
                    mr.value
                }
            }
            return text
        }
    }
}
