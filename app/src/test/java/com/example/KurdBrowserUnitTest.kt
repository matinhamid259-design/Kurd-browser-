package com.example

import android.webkit.PermissionRequest
import com.example.adblock.AdBlockerEngine
import com.example.ai.GeminiSearchService
import com.example.downloads.RealDownloadManager
import com.example.engine.FileCaptureKind
import com.example.engine.WebViewRegistry
import com.example.localization.AppLanguage
import com.example.localization.stringsFor
import com.example.search.KurdSearchService
import com.example.search.KurdSearchTab
import com.example.search.SearchEngine
import com.example.search.UrlResolver
import com.example.storage.SavedTabEntity
import com.example.storage.SitePermissionType
import com.example.tabs.ClosedTabRecord
import com.example.tabs.TabManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KurdBrowserUnitTest {
    @Test
    fun `tab manager separates normal and private sessions and restores closed normal tabs`() {
        val tm = TabManager(maxActiveWebViews = 3)
        val t1 = tm.newTab(url = "https://duckduckgo.com", isPrivate = false, switchToTab = true)
        assertEquals(2, tm.state.value.normalTabCount)
        assertEquals(0, tm.state.value.privateTabCount)

        val p1 = tm.newTab(url = "https://wikipedia.org", isPrivate = true, switchToTab = true)
        assertTrue(tm.state.value.activeSessionIsPrivate)
        assertEquals(1, tm.state.value.privateTabCount)

        val (privateEnded, _) = tm.closeTab(p1.id)
        assertTrue(privateEnded)
        assertFalse(tm.state.value.activeSessionIsPrivate)
        assertEquals(0, tm.state.value.privateTabCount)

        tm.closeTab(t1.id)
        val restored = tm.restoreLastClosedTab()
        assertNotNull(restored)
        assertEquals("https://duckduckgo.com", restored?.url)
    }

    @Test
    fun `sorani kurdish localization is rtl and non empty`() {
        assertTrue(AppLanguage.SORANI_KURDISH.isRtl)
        assertFalse(AppLanguage.ENGLISH.isRtl)
        val ckb = stringsFor(AppLanguage.SORANI_KURDISH)
        assertEquals("وێبگەڕی کورد", ckb.appName)
    }

    @Test
    fun `ad blocker blocks known third party ad hosts without blocking primary page`() {
        assertTrue(
            AdBlockerEngine.shouldBlock(
                "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
                "example.com"
            )
        )
        assertFalse(
            AdBlockerEngine.shouldBlock(
                "https://example.com/article.html",
                "example.com"
            )
        )
    }

    @Test
    fun `kurd search powered by duckduckgo is default and resolves queries cleanly`() {
        assertEquals(SearchEngine.KURD_SEARCH, SearchEngine.fromId(null))
        val url = UrlResolver.resolveInput("erbil citadel", SearchEngine.KURD_SEARCH)
        assertTrue(UrlResolver.isKurdSearchUrl(url))
        assertEquals("erbil citadel", UrlResolver.extractKurdSearchQuery(url))
        assertTrue(SearchEngine.DUCKDUCKGO.buildSearchUrl("erbil").startsWith("https://duckduckgo.com/?q="))
    }

    @Test
    fun `kurd search parses duckduckgo html results and unwraps redirect urls`() {
        val sampleHtml = """
            <div class="result">
              <a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fen.wikipedia.org%2Fwiki%2FErbil&amp;rut=123">Erbil &amp; Citadel</a>
              <a class="result__snippet" href="#">Ancient inhabited <b>citadel</b> in Kurdistan Region.</a>
            </div>
        """.trimIndent()
        val results = KurdSearchService.parseHtmlResults(sampleHtml)
        assertEquals(1, results.size)
        assertEquals("Erbil & Citadel", results.first().title)
        assertEquals("https://en.wikipedia.org/wiki/Erbil", results.first().url)
        assertEquals("Ancient inhabited citadel in Kurdistan Region.", results.first().snippet)
    }

    @Test
    fun `kurd search extracts vqd token and parses football rss feed`() {
        val vqdHtml = """<script>var a = {vqd:"4-12345678901234567890-9876543210"};</script>"""
        assertEquals("4-12345678901234567890-9876543210", KurdSearchService.extractVqdToken(vqdHtml))

        val rss = """
            <rss><channel>
              <item>
                <title><![CDATA[Champions League Quarter-Finals Set]]></title>
                <link>https://www.bbc.co.uk/sport/football/articles/123</link>
                <description><![CDATA[Top clubs prepare for knockouts.]]></description>
                <pubDate>Mon, 15 Dec 2026 12:00:00 GMT</pubDate>
              </item>
            </channel></rss>
        """.trimIndent()
        val parsed = KurdSearchService.parseRssNewsXml(rss, "BBC Sport")
        assertEquals(1, parsed.size)
        assertEquals("Champions League Quarter-Finals Set", parsed.first().title)
        assertEquals("BBC Sport", parsed.first().source)
        assertEquals("https://www.bbc.co.uk/sport/football/articles/123", parsed.first().url)
    }

    @Test
    fun `restoreNormalTabs remembers open tabs, closed tabs, kurd search urls, and external intents`() {
        val tm = TabManager(maxActiveWebViews = 4)
        // Simulate a cold-start ACTION_VIEW intent arriving before DataStore/Room restore completes
        val externalTab = tm.newTab(url = "https://example.com/news", isPrivate = false, switchToTab = true)

        val savedTabs = listOf(
            SavedTabEntity(
                id = "tab-1",
                title = "KURD Search: erbil",
                url = "kurd://search?q=erbil",
                groupId = "research",
                groupName = "Research",
                orderIndex = 0,
                isActive = true,
                desktopMode = true,
                lastAccessedAt = 1000L
            ),
            SavedTabEntity(
                id = "tab-2",
                title = "Wikipedia",
                url = "https://en.wikipedia.org",
                orderIndex = 1,
                isActive = false,
                desktopMode = false,
                lastAccessedAt = 900L
            )
        )
        val savedClosed = listOf(
            ClosedTabRecord(
                title = "DuckDuckGo",
                url = "https://duckduckgo.com",
                groupId = null,
                groupName = null,
                desktopMode = false
            )
        )

        tm.restoreNormalTabs(savedTabs, savedClosed)
        val state = tm.state.value
        assertEquals(3, state.normalTabCount)
        assertEquals(externalTab.id, state.activeTabId)
        assertEquals("kurd://search?q=erbil", state.normalTabs.first().lastSearchUrl)
        assertTrue(state.normalTabs.first().desktopMode)
        assertEquals("Research", state.normalTabs.first().groupName)
        assertEquals(1, state.closedTabs.size)
        assertEquals("https://duckduckgo.com", state.closedTabs.first().url)
    }

    @Test
    fun `google login strips wv token, detects session cookies, and bypasses ad blocker`() {
        val rawWebViewUa =
            "Mozilla/5.0 (Linux; Android 14; 2201116SG Build/UKQ1.230804.001; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"
        val sanitized = WebViewRegistry.sanitizeMobileUserAgent(rawWebViewUa)
        assertFalse(sanitized.contains("; wv"))
        assertFalse(sanitized.contains("Version/4.0"))
        assertTrue(sanitized.contains("Chrome/131.0.6778.135"))
        assertTrue(sanitized.contains("Mobile Safari/537.36"))

        assertTrue(WebViewRegistry.sanitizeMobileUserAgent(null).contains("Chrome/"))
        assertTrue(WebViewRegistry.hasGoogleSessionCookie("PREF=abc; SID=xyz123; NID=99"))
        assertTrue(WebViewRegistry.hasGoogleSessionCookie("__Secure-1PSID=token_value"))
        assertFalse(WebViewRegistry.hasGoogleSessionCookie("NID=99; CONSENT=YES+"))
        assertFalse(WebViewRegistry.hasGoogleSessionCookie(null))

        assertTrue(WebViewRegistry.isAuthPopupHost("accounts.google.com"))
        assertTrue(WebViewRegistry.isAuthPopupHost("login.microsoftonline.com"))
        assertFalse(WebViewRegistry.isAuthPopupHost("example.com"))

        assertFalse(AdBlockerEngine.shouldBlock("https://accounts.google.com/o/oauth2/v2/auth", "github.com"))
        assertFalse(AdBlockerEngine.shouldBlock("https://apis.google.com/js/platform.js", "example.com"))
        assertFalse(AdBlockerEngine.shouldBlock("https://oauth2.googleapis.com/token", "example.com"))
        assertFalse(AdBlockerEngine.shouldBlock("https://ssl.gstatic.com/accounts/ui/avatar.png", "example.com"))
    }

    @Test
    fun `kurd search detects bot challenge pages, kurdish script, rss source, and exposes websites tab`() {
        assertTrue(KurdSearchTab.WEB in KurdSearchTab.entries)
        assertTrue(KurdSearchService.isBotChallengeHtml(202, "<html></html>"))
        assertTrue(KurdSearchService.isBotChallengeHtml(429, ""))
        assertTrue(KurdSearchService.isBotChallengeHtml(200, "<script src='/anomaly.js'></script>"))
        assertTrue(KurdSearchService.isBotChallengeHtml(200, "<form id='challenge-form'></form>"))
        assertFalse(KurdSearchService.isBotChallengeHtml(200, "<html><body><a class='result__a'>OK</a></body></html>"))

        assertTrue(KurdSearchService.containsArabicOrKurdishScript("هەولێر"))
        assertFalse(KurdSearchService.containsArabicOrKurdishScript("Erbil Citadel"))

        val googleNewsRss = """
            <rss><channel>
              <item>
                <title>KURD Browser Launches Update</title>
                <link>https://news.google.com/rss/articles/abc</link>
                <source url="https://example.com">Example News</source>
                <pubDate>Tue, 16 Dec 2026 08:00:00 GMT</pubDate>
              </item>
            </channel></rss>
        """.trimIndent()
        val parsed = KurdSearchService.parseRssNewsXml(googleNewsRss, "Google News")
        assertEquals(1, parsed.size)
        assertEquals("Example News", parsed.first().source)
    }

    @Test
    fun `file chooser accept types normalize empty arrays and dot extensions for Android 9+`() {
        val lookup = mapOf("pdf" to "application/pdf", "png" to "image/png")
        assertArrayEquals(arrayOf("*/*"), WebViewRegistry.normalizeAcceptTypes(null) { lookup[it] })
        assertArrayEquals(arrayOf("*/*"), WebViewRegistry.normalizeAcceptTypes(arrayOf("")) { lookup[it] })
        assertArrayEquals(
            arrayOf("image/jpeg", "application/pdf", "image/png"),
            WebViewRegistry.normalizeAcceptTypes(arrayOf("image/jpeg", ".pdf, .PNG")) { lookup[it] }
        )
        assertArrayEquals(
            arrayOf("*/*"),
            WebViewRegistry.normalizeAcceptTypes(arrayOf(".unknownext")) { lookup[it] }
        )
        assertArrayEquals(
            arrayOf("*/*"),
            WebViewRegistry.normalizeAcceptTypes(arrayOf("image/*", "*/*")) { lookup[it] }
        )
    }

    @Test
    fun `download manager preserves apk extension and android package mime type`() {
        assertTrue(RealDownloadManager.isApkFile("Game.APK", "application/octet-stream"))
        assertTrue(RealDownloadManager.isApkFile("download.bin", RealDownloadManager.APK_MIME_TYPE))
        assertFalse(RealDownloadManager.isApkFile("photo.jpg", "image/jpeg"))

        assertEquals(
            RealDownloadManager.APK_MIME_TYPE,
            RealDownloadManager.resolveDownloadMimeType("app.apk", "application/octet-stream")
        )
        assertEquals(
            RealDownloadManager.APK_MIME_TYPE,
            RealDownloadManager.resolveDownloadMimeType("app.apk", "application/zip")
        )
        assertEquals(
            "myapp.apk",
            RealDownloadManager.normalizeApkFileName("myapp.apk.bin", "https://example.com/myapp.apk", null, "application/octet-stream")
        )
        assertEquals(
            "myapp.apk",
            RealDownloadManager.normalizeApkFileName("myapp.bin", "https://example.com/files/myapp.apk?token=1", null, "application/octet-stream")
        )
    }

    @Test
    fun `camera and microphone permission resources, origin normalization, and file chooser capture classify accurately`() {
        assertEquals("https://example.com", UrlResolver.extractOrigin("HTTPS://Example.COM:443/call"))
        assertEquals("http://example.com", UrlResolver.extractOrigin("http://example.com:80/test"))
        assertEquals("https://example.com:8443", UrlResolver.extractOrigin("https://example.com:8443/room"))

        val both = arrayOf(
            PermissionRequest.RESOURCE_VIDEO_CAPTURE,
            PermissionRequest.RESOURCE_AUDIO_CAPTURE
        )
        assertArrayEquals(
            both,
            WebViewRegistry.resolveGrantedPermissionResources(
                both,
                setOf(SitePermissionType.CAMERA, SitePermissionType.MICROPHONE),
                allowProtectedMedia = true
            )
        )
        assertArrayEquals(
            arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE),
            WebViewRegistry.resolveGrantedPermissionResources(
                both,
                setOf(SitePermissionType.MICROPHONE),
                allowProtectedMedia = true
            )
        )
        assertArrayEquals(
            emptyArray(),
            WebViewRegistry.resolveGrantedPermissionResources(
                both,
                emptySet(),
                allowProtectedMedia = true
            )
        )
        assertArrayEquals(
            emptyArray(),
            WebViewRegistry.resolveGrantedPermissionResources(
                arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID),
                emptySet(),
                allowProtectedMedia = false
            )
        )

        val photoCapture = WebViewRegistry.classifyFileChooser(arrayOf("image/*"), captureEnabled = true)
        assertEquals(FileCaptureKind.IMAGE, photoCapture.directCapture)
        assertTrue(photoCapture.acceptsImage)

        val videoCapture = WebViewRegistry.classifyFileChooser(arrayOf("video/*"), captureEnabled = true)
        assertEquals(FileCaptureKind.VIDEO, videoCapture.directCapture)

        val audioCapture = WebViewRegistry.classifyFileChooser(arrayOf("audio/*"), captureEnabled = true)
        assertEquals(FileCaptureKind.AUDIO, audioCapture.directCapture)

        val imagePick = WebViewRegistry.classifyFileChooser(arrayOf("image/*"), captureEnabled = false)
        assertEquals(null, imagePick.directCapture)
        assertTrue(imagePick.supportsAnyMediaCapture)

        val pdfOnly = WebViewRegistry.classifyFileChooser(arrayOf("application/pdf"), captureEnabled = false)
        assertFalse(pdfOnly.supportsAnyMediaCapture)
    }

    @Test
    fun `gemini search detects queries across engines and classifies transient errors safely`() {
        assertTrue(UrlResolver.isDirectUrl("https://example.com"))
        assertTrue(UrlResolver.isDirectUrl("github.com"))
        assertFalse(UrlResolver.isDirectUrl("what is the capital of kurdistan"))
        assertFalse(UrlResolver.isDirectUrl("kurd://search?q=hello"))

        assertEquals("why is the sky blue", UrlResolver.extractSearchQuery("kurd://search?q=why+is+the+sky+blue"))
        assertEquals("how tall is everest", UrlResolver.extractSearchQuery("https://www.google.com/search?q=how+tall+is+everest"))
        assertEquals("erbil", UrlResolver.extractSearchQuery("https://google.co.uk/search?q=erbil"))
        assertNull(UrlResolver.extractSearchQuery("https://www.google.com/search?q=cats&tbm=isch"))
        assertNull(UrlResolver.extractSearchQuery("https://www.google.com/search?q=cats&udm=2"))
        assertEquals("kotlin coroutines", UrlResolver.extractSearchQuery("https://duckduckgo.com/?q=kotlin+coroutines&ia=web"))
        assertNull(UrlResolver.extractSearchQuery("https://duckduckgo.com/?q=cats&iax=images&ia=images"))
        assertEquals("kurdish food", UrlResolver.extractSearchQuery("https://www.bing.com/search?q=kurdish+food"))
        assertEquals("solar system", UrlResolver.extractSearchQuery("https://search.brave.com/search?q=solar+system"))
        assertEquals("privacy browser", UrlResolver.extractSearchQuery("https://www.startpage.com/sp/search?query=privacy+browser"))
        assertEquals("Zagros", UrlResolver.extractSearchQuery("https://en.wikipedia.org/wiki/Special:Search?search=Zagros"))
        assertNull(UrlResolver.extractSearchQuery("https://en.wikipedia.org/wiki/Erbil"))
        assertNull(UrlResolver.extractSearchQuery("https://accounts.google.com/signin"))

        assertTrue(GeminiSearchService.shouldAnswerQuery("what is 2+2?"))
        assertTrue(GeminiSearchService.shouldAnswerQuery("پایتەختی کوردستان کوێیە؟"))
        assertFalse(GeminiSearchService.shouldAnswerQuery(""))
        assertFalse(GeminiSearchService.shouldAnswerQuery("a"))
        assertFalse(GeminiSearchService.shouldAnswerQuery("https://example.com"))
        assertEquals("hello world", GeminiSearchService.normalizeQuery("  hello   world  "))

        assertTrue(GeminiSearchService.isTransientErrorMessage("HTTP 503 Service Unavailable"))
        assertTrue(GeminiSearchService.isTransientErrorMessage("429 Too Many Requests"))
        assertTrue(GeminiSearchService.isTransientErrorMessage("The model is currently overloaded due to high demand"))
        assertFalse(GeminiSearchService.isTransientErrorMessage("HTTP 403 App Check token is invalid"))
        assertFalse(GeminiSearchService.isTransientErrorMessage("HTTP 400 Invalid thinking level"))
        assertFalse(GeminiSearchService.isTransientErrorMessage("HTTP 401 Unauthorized"))
        assertFalse(GeminiSearchService.isTransientErrorMessage(null))

        assertEquals("gemini-3.5-flash-lite", GeminiSearchService.PRIMARY_MODEL_NAME)
        assertEquals("gemini-4-hydrogen", GeminiSearchService.FALLBACK_MODEL_NAME)
        assertTrue(GeminiSearchService.PRIMARY_TIMEOUT_MS < GeminiSearchService.FALLBACK_TIMEOUT_MS)

        var fakeNow = 1_000L
        val service = GeminiSearchService(clockMs = { fakeNow })
        service.putCachedAnswer("  Capital of  Kurdistan ", "Erbil.")
        assertEquals("Erbil.", service.getCachedAnswer("capital of kurdistan"))

        fakeNow += GeminiSearchService.CACHE_TTL_MS + 1L
        assertNull(service.getCachedAnswer("capital of kurdistan"))

        repeat(GeminiSearchService.MAX_CACHE_ENTRIES + 5) { idx ->
            service.putCachedAnswer("query $idx", "answer $idx")
        }
        assertNull(service.getCachedAnswer("query 0"))
        assertEquals("answer ${GeminiSearchService.MAX_CACHE_ENTRIES + 4}", service.getCachedAnswer("query ${GeminiSearchService.MAX_CACHE_ENTRIES + 4}"))
    }
}
