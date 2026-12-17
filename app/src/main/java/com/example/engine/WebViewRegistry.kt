package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Parcel
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import com.example.adblock.AdBlockerEngine
import com.example.search.UrlResolver
import com.example.storage.SitePermissionType
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class LinkContextAction(
    val url: String,
    val isImage: Boolean
)

data class FileChooserCapabilities(
    val acceptsImage: Boolean,
    val acceptsVideo: Boolean,
    val acceptsAudio: Boolean,
    val directCapture: FileCaptureKind?
) {
    val supportsAnyMediaCapture: Boolean
        get() = acceptsImage || acceptsVideo || acceptsAudio
}

enum class FileCaptureKind {
    IMAGE,
    VIDEO,
    AUDIO
}

class WebViewRegistry(
    private val appContext: Context,
    private val isAdBlockEnabled: () -> Boolean,
    private val onPageStarted: (tabId: String, url: String) -> Unit,
    private val onPageFinished: (tabId: String, url: String, title: String, canBack: Boolean, canForward: Boolean) -> Unit,
    private val onProgressChanged: (tabId: String, progress: Int) -> Unit,
    private val onTitleReceived: (tabId: String, title: String) -> Unit,
    private val onIconReceived: (tabId: String, icon: Bitmap?) -> Unit,
    private val onBlockedAd: (tabId: String) -> Unit,
    private val onDownloadRequested: (url: String, userAgent: String, contentDisposition: String?, mimeType: String?, contentLength: Long) -> Unit,
    private val onExternalAppRequested: (Intent, String) -> Unit,
    private val onFileChooserRequested: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Unit,
    private val onSitePermissionRequested: (
        requestId: Long,
        origin: String,
        types: List<SitePermissionType>,
        onDecision: (Set<SitePermissionType>) -> Unit
    ) -> Unit,
    private val onSitePermissionCanceled: (requestId: Long) -> Unit = {},
    private val onLongPressLink: (LinkContextAction) -> Unit,
    private val onRenderProcessGone: (tabId: String) -> Unit,
    private val onShowCustomView: (view: View, callback: WebChromeClient.CustomViewCallback) -> Unit,
    private val onHideCustomView: () -> Unit,
    private val onOpenNewTab: (url: String, isPrivate: Boolean) -> Unit,
    private val onOpenPopupWebView: (webView: WebView, hostLabel: String) -> Unit,
    private val onClosePopupWebView: (webView: WebView) -> Unit,
    private val onPopupHostChanged: (hostLabel: String) -> Unit = {}
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val permissionRequestSeq = AtomicLong(0L)
    private val activePermissionRequests = ConcurrentHashMap<Long, PermissionRequest>()
    private val webViews = ConcurrentHashMap<String, WebView>()
    private val tabHosts = ConcurrentHashMap<String, String>()
    private val lastRequestedUrls = ConcurrentHashMap<String, String>()
    private val privateTabIds = ConcurrentHashMap.newKeySet<String>()
    private val restoredTabIds = ConcurrentHashMap.newKeySet<String>()
    private val tabStateDir: File by lazy {
        File(appContext.filesDir, "tab_states").apply { mkdirs() }
    }
    private val mobileUserAgent: String by lazy {
        val raw = runCatching { WebSettings.getDefaultUserAgent(appContext) }.getOrNull()
        sanitizeMobileUserAgent(raw)
    }
    private val desktopUserAgent: String =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun attachHostContext(tabId: String, hostContext: Context) {
        val wv = webViews[tabId] ?: return
        (wv.context as? MutableContextWrapper)?.baseContext = hostContext
        runCatching {
            wv.onResume()
            wv.resumeTimers()
        }
    }

    fun detachHostContext(tabId: String) {
        val wv = webViews[tabId] ?: return
        runCatching { wv.onPause() }
        (wv.context as? MutableContextWrapper)?.baseContext = appContext
    }

    fun pauseTab(tabId: String) {
        webViews[tabId]?.let { runCatching { it.onPause() } }
    }

    fun resumeTab(tabId: String) {
        webViews[tabId]?.let {
            runCatching {
                it.onResume()
                it.resumeTimers()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(
        tabId: String,
        isPrivate: Boolean,
        desktopMode: Boolean,
        hostContext: Context = appContext
    ): WebView? {
        webViews[tabId]?.let { existing ->
            (existing.context as? MutableContextWrapper)?.baseContext = hostContext
            applyDesktopMode(existing, desktopMode)
            return existing
        }

        val rawWebView = createWebViewSafely(hostContext, appContext) ?: return null
        val webView = rawWebView.apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = !isPrivate
                databaseEnabled = !isPrivate
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
                allowFileAccess = false
                allowContentAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                mediaPlaybackRequiresUserGesture = false
                @Suppress("DEPRECATION")
                saveFormData = !isPrivate
                userAgentString = if (desktopMode) desktopUserAgent else mobileUserAgent
            }

            runCatching {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, !isPrivate)
            }

            setOnLongClickListener { view ->
                val hit = (view as? WebView)?.hitTestResult ?: return@setOnLongClickListener false
                val extra = hit.extra ?: return@setOnLongClickListener false
                when (hit.type) {
                    WebView.HitTestResult.SRC_ANCHOR_TYPE,
                    WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                        onLongPressLink(LinkContextAction(extra, hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE))
                        true
                    }
                    WebView.HitTestResult.IMAGE_TYPE -> {
                        onLongPressLink(LinkContextAction(extra, isImage = true))
                        true
                    }
                    else -> false
                }
            }

            setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
                if (!url.isNullOrBlank()) {
                    onDownloadRequested(url, userAgent.orEmpty(), contentDisposition, mimeType, contentLength)
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return false
                    // Keep all normal HTTP/HTTPS web navigation inside KURD Browser.
                    if (scheme == "http" || scheme == "https") {
                        return false
                    }
                    // Safely handle external app schemes with user confirmation.
                    return try {
                        val intent = if (scheme == "intent") {
                            Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                        } else {
                            Intent(Intent.ACTION_VIEW, uri)
                        }
                        onExternalAppRequested(intent, uri.toString())
                        true
                    } catch (_: Exception) {
                        true
                    }
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    if (!isAdBlockEnabled()) return null
                    val reqUrl = request?.url?.toString()
                    // Read tracked host safely from ConcurrentHashMap (shouldInterceptRequest runs on Chromium IO thread)
                    val pageHost = tabHosts[tabId]
                    if (AdBlockerEngine.shouldBlock(reqUrl, pageHost)) {
                        onBlockedAd(tabId)
                        return AdBlockerEngine.emptyBlockedResponse()
                    }
                    return null
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (!url.isNullOrBlank()) {
                        lastRequestedUrls[tabId] = url
                    }
                    runCatching { Uri.parse(url.orEmpty()).host }
                        .getOrNull()
                        ?.let { tabHosts[tabId] = it }
                    if (!isPrivate) {
                        runCatching { CookieManager.getInstance().flush() }
                    }
                    onPageStarted(tabId, url.orEmpty())
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    runCatching { Uri.parse(url.orEmpty()).host }
                        .getOrNull()
                        ?.let { tabHosts[tabId] = it }
                    if (!isPrivate) {
                        runCatching { CookieManager.getInstance().flush() }
                    }
                    onPageFinished(
                        tabId,
                        url.orEmpty(),
                        view?.title.orEmpty(),
                        view?.canGoBack() ?: false,
                        view?.canGoForward() ?: false
                    )
                }

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    lastRequestedUrls.remove(tabId)
                    restoredTabIds.remove(tabId)
                    val crashedView = webViews.remove(tabId) ?: view
                    if (crashedView != null) {
                        (crashedView.parent as? ViewGroup)?.removeView(crashedView)
                        (crashedView.context as? MutableContextWrapper)?.baseContext = appContext
                        runCatching { crashedView.destroy() }
                    }
                    onRenderProcessGone(tabId)
                    // Returning true prevents the Android system from killing the entire KURD Browser process.
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    onProgressChanged(tabId, newProgress)
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        onTitleReceived(tabId, title)
                    }
                }

                override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                    onIconReceived(tabId, icon)
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null) return false
                    onFileChooserRequested(filePathCallback, fileChooserParams)
                    return true
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    handleWebPermissionRequest(this@apply, request, isPrivate)
                }

                override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                    handleWebPermissionCanceled(request)
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback?
                ) {
                    handleGeolocationPrompt(origin, callback)
                }

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (view != null && callback != null) {
                        onShowCustomView(view, callback)
                    } else {
                        callback?.onCustomViewHidden()
                    }
                }

                override fun onHideCustomView() {
                    onHideCustomView()
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    val message = resultMsg ?: return false
                    val hitUrl = view?.hitTestResult?.takeIf {
                        it.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                            it.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                    }?.extra
                    if (!isDialog && !hitUrl.isNullOrBlank() &&
                        (hitUrl.startsWith("http://", ignoreCase = true) ||
                            hitUrl.startsWith("https://", ignoreCase = true))
                    ) {
                        val host = runCatching { Uri.parse(hitUrl).host?.lowercase() }.getOrNull().orEmpty()
                        if (!isAuthPopupHost(host)) {
                            onOpenNewTab(hitUrl, isPrivate)
                            return false
                        }
                    }

                    val popupHostContext = (view?.context as? MutableContextWrapper)?.baseContext
                        ?: view?.context
                        ?: appContext
                    val popupWebView = createPopupWebView(
                        hostContext = popupHostContext,
                        isPrivate = isPrivate,
                        desktopMode = desktopMode
                    ) ?: return false

                    val transport = message.obj as? WebView.WebViewTransport ?: run {
                        destroyPopupWebView(popupWebView)
                        return false
                    }
                    val initialHost = hitUrl?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
                    transport.webView = popupWebView
                    message.sendToTarget()
                    onOpenPopupWebView(popupWebView, initialHost)
                    return true
                }

                override fun getDefaultVideoPoster(): Bitmap {
                    return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                }
            }
        }

        webViews[tabId] = webView
        if (isPrivate) {
            privateTabIds.add(tabId)
        } else {
            privateTabIds.remove(tabId)
        }
        return webView
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createPopupWebView(
        hostContext: Context,
        isPrivate: Boolean,
        desktopMode: Boolean
    ): WebView? {
        val popup = createWebViewSafely(hostContext, appContext) ?: return null
        popup.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        popup.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = !isPrivate
            databaseEnabled = !isPrivate
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = true
            allowFileAccess = false
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            mediaPlaybackRequiresUserGesture = false
            userAgentString = if (desktopMode) desktopUserAgent else mobileUserAgent
        }
        runCatching {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(popup, !isPrivate)
        }
        popup.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase() ?: return false
                if (scheme == "http" || scheme == "https") {
                    uri.host?.let { onPopupHostChanged(it) }
                    return false
                }
                return try {
                    val intent = if (scheme == "intent") {
                        Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                    } else {
                        Intent(Intent.ACTION_VIEW, uri)
                    }
                    onExternalAppRequested(intent, uri.toString())
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                runCatching { Uri.parse(url.orEmpty()).host }.getOrNull()?.let { onPopupHostChanged(it) }
                if (!isPrivate) flushCookies()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                runCatching { Uri.parse(url.orEmpty()).host }.getOrNull()?.let { onPopupHostChanged(it) }
                if (!isPrivate) flushCookies()
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                onClosePopupWebView(popup)
                return true
            }
        }
        popup.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                if (!isPrivate) flushCookies()
                onClosePopupWebView(popup)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null) return false
                onFileChooserRequested(filePathCallback, fileChooserParams)
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                handleWebPermissionRequest(popup, request, isPrivate)
            }

            override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                handleWebPermissionCanceled(request)
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                handleGeolocationPrompt(origin, callback)
            }
        }
        return popup
    }

    private fun handleWebPermissionRequest(
        webView: WebView?,
        request: PermissionRequest?,
        isPrivate: Boolean
    ) {
        if (request == null) return
        val runOnUi: () -> Unit = {
            val resources = request.resources ?: emptyArray()
            val types = LinkedHashSet<SitePermissionType>()
            resources.forEach { res ->
                when (res) {
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> types.add(SitePermissionType.CAMERA)
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> types.add(SitePermissionType.MICROPHONE)
                }
            }
            if (types.isEmpty()) {
                val granted = resolveGrantedPermissionResources(
                    requestedResources = resources,
                    grantedTypes = emptySet(),
                    allowProtectedMedia = !isPrivate
                )
                runCatching {
                    if (granted.isNotEmpty()) request.grant(granted) else request.deny()
                }
            } else {
                val requestId = permissionRequestSeq.incrementAndGet()
                activePermissionRequests[requestId] = request
                val origin = request.origin?.toString().orEmpty()
                onSitePermissionRequested(requestId, origin, types.toList()) { grantedTypes ->
                    mainHandler.post {
                        val active = activePermissionRequests.remove(requestId) ?: return@post
                        val grantedResources = resolveGrantedPermissionResources(
                            requestedResources = resources,
                            grantedTypes = grantedTypes,
                            allowProtectedMedia = !isPrivate
                        )
                        runCatching {
                            if (grantedResources.isNotEmpty()) {
                                // Ensure the WebView is awake if the Android permission dialog paused it.
                                webView?.onResume()
                                webView?.resumeTimers()
                                active.grant(grantedResources)
                            } else {
                                active.deny()
                            }
                        }.onFailure { err ->
                            Log.w(TAG, "Failed to resolve WebView PermissionRequest: ${err.message}")
                        }
                    }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) runOnUi() else mainHandler.post(runOnUi)
    }

    private fun handleWebPermissionCanceled(request: PermissionRequest?) {
        if (request == null) return
        val matchedId = activePermissionRequests.entries.firstOrNull { it.value === request }?.key ?: return
        activePermissionRequests.remove(matchedId)
        onSitePermissionCanceled(matchedId)
    }

    private fun handleGeolocationPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?
    ) {
        if (callback == null) return
        val requestId = permissionRequestSeq.incrementAndGet()
        onSitePermissionRequested(requestId, origin.orEmpty(), listOf(SitePermissionType.LOCATION)) { grantedTypes ->
            mainHandler.post {
                runCatching { callback.invoke(origin, SitePermissionType.LOCATION in grantedTypes, false) }
            }
        }
    }

    fun destroyPopupWebView(webView: WebView) {
        (webView.parent as? ViewGroup)?.removeView(webView)
        (webView.context as? MutableContextWrapper)?.baseContext = appContext
        runCatching {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
        flushCookies()
    }

    fun loadUrl(tabId: String, url: String, isPrivate: Boolean, desktopMode: Boolean) {
        if (url == UrlResolver.HOME_URL || UrlResolver.isKurdSearchUrl(url)) return
        runCatching { Uri.parse(url).host }.getOrNull()?.let { tabHosts[tabId] = it }
        val webView = getOrCreateWebView(tabId, isPrivate, desktopMode) ?: return
        val alreadyLoaded = webView.url == url || lastRequestedUrls[tabId] == url
        if (!alreadyLoaded) {
            lastRequestedUrls[tabId] = url
            restoredTabIds.add(tabId)
            webView.loadUrl(url)
        }
    }

    /**
     * Safely attaches a restored/active tab URL without cancelling an in-flight load
     * while WebView.url is still momentarily null during Compose recompositions.
     */
    fun ensureUrlLoaded(tabId: String, url: String, isPrivate: Boolean, webView: WebView) {
        if (url == UrlResolver.HOME_URL || UrlResolver.isKurdSearchUrl(url)) return
        val currentUrl = webView.url
        if (!currentUrl.isNullOrBlank()) return
        if (lastRequestedUrls[tabId] == url) return
        if (!isPrivate && restoredTabIds.add(tabId)) {
            if (restoreTabState(tabId, webView)) {
                lastRequestedUrls[tabId] = webView.url ?: url
                return
            }
        }
        lastRequestedUrls[tabId] = url
        runCatching { Uri.parse(url).host }.getOrNull()?.let { tabHosts[tabId] = it }
        webView.loadUrl(url)
    }

    fun applyDesktopMode(webView: WebView, desktopMode: Boolean) {
        val targetUa = if (desktopMode) desktopUserAgent else mobileUserAgent
        if (webView.settings.userAgentString != targetUa) {
            webView.settings.userAgentString = targetUa
            webView.settings.useWideViewPort = true
            webView.settings.loadWithOverviewMode = true
        }
    }

    fun setDesktopModeAndReload(tabId: String, desktopMode: Boolean) {
        val wv = webViews[tabId] ?: return
        applyDesktopMode(wv, desktopMode)
        wv.reload()
    }

    fun goBack(tabId: String): Boolean {
        val wv = webViews[tabId] ?: return false
        return if (wv.canGoBack()) {
            wv.goBack()
            true
        } else {
            false
        }
    }

    fun goForward(tabId: String) {
        val wv = webViews[tabId] ?: return
        if (wv.canGoForward()) wv.goForward()
    }

    fun reload(tabId: String) {
        lastRequestedUrls.remove(tabId)
        webViews[tabId]?.reload()
    }

    fun stopLoading(tabId: String) {
        webViews[tabId]?.stopLoading()
    }

    fun findInPage(tabId: String, query: String) {
        val wv = webViews[tabId] ?: return
        if (query.isBlank()) {
            wv.clearMatches()
        } else {
            wv.findAllAsync(query)
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        webViews[tabId]?.findNext(forward)
    }

    fun clearFindInPage(tabId: String) {
        webViews[tabId]?.clearMatches()
    }

    fun capturePreview(tabId: String): Bitmap? {
        val wv = webViews[tabId] ?: return null
        if (!wv.isAttachedToWindow || wv.width <= 0 || wv.height <= 0 || wv.visibility != View.VISIBLE) return null
        return try {
            val targetW = 320
            val scale = targetW.toFloat() / wv.width.toFloat()
            val targetH = (wv.height * scale).toInt().coerceIn(180, 560)
            val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            wv.draw(canvas)
            bitmap
        } catch (_: Throwable) {
            null
        }
    }

    fun destroyTabWebView(tabId: String, isPrivate: Boolean, deleteSavedState: Boolean = true) {
        tabHosts.remove(tabId)
        lastRequestedUrls.remove(tabId)
        restoredTabIds.remove(tabId)
        privateTabIds.remove(tabId)
        if (deleteSavedState) {
            deleteTabState(tabId)
        }
        val wv = webViews.remove(tabId) ?: return
        (wv.parent as? ViewGroup)?.removeView(wv)
        (wv.context as? MutableContextWrapper)?.baseContext = appContext
        if (isPrivate) {
            runCatching {
                wv.clearHistory()
                wv.clearFormData()
                wv.clearCache(true)
            }
        }
        runCatching { wv.destroy() }
    }

    fun saveAllNormalTabStates() {
        webViews.forEach { (tabId, webView) ->
            if (!privateTabIds.contains(tabId) && !webView.url.isNullOrBlank()) {
                saveTabState(tabId, webView)
            }
        }
    }

    fun pruneTabStates(validNormalTabIds: Set<String>) {
        runCatching {
            val safeValid = validNormalTabIds.map { sanitizeTabFileName(it) }.toSet()
            tabStateDir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".bin") && file.name.removeSuffix(".bin") !in safeValid) {
                    file.delete()
                }
            }
        }
    }

    private fun saveTabState(tabId: String, webView: WebView) {
        runCatching {
            val bundle = Bundle()
            if (webView.saveState(bundle) != null) {
                val parcel = Parcel.obtain()
                try {
                    bundle.writeToParcel(parcel, 0)
                    val bytes = parcel.marshall()
                    if (bytes.size <= 2 * 1024 * 1024) {
                        tabStateFile(tabId).writeBytes(bytes)
                    }
                } finally {
                    parcel.recycle()
                }
            }
        }
    }

    private fun restoreTabState(tabId: String, webView: WebView): Boolean {
        val file = tabStateFile(tabId)
        if (!file.exists()) return false
        return runCatching {
            val bytes = file.readBytes()
            val parcel = Parcel.obtain()
            try {
                parcel.unmarshall(bytes, 0, bytes.size)
                parcel.setDataPosition(0)
                val bundle = Bundle.CREATOR.createFromParcel(parcel)
                webView.restoreState(bundle) != null
            } finally {
                parcel.recycle()
            }
        }.getOrElse {
            runCatching { file.delete() }
            false
        }
    }

    private fun deleteTabState(tabId: String) {
        runCatching {
            val file = tabStateFile(tabId)
            if (file.exists()) file.delete()
        }
    }

    private fun tabStateFile(tabId: String): File =
        File(tabStateDir, "${sanitizeTabFileName(tabId)}.bin")

    private fun sanitizeTabFileName(tabId: String): String =
        tabId.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    fun flushCookies() {
        runCatching {
            CookieManager.getInstance().flush()
        }
    }

    fun hasGoogleWebSession(): Boolean = runCatching {
        val cm = CookieManager.getInstance()
        listOf(
            "https://accounts.google.com",
            "https://www.google.com",
            "https://google.com"
        ).any { url -> hasGoogleSessionCookie(cm.getCookie(url)) }
    }.getOrDefault(false)

    fun clearPrivateSessionData() {
        // Private tabs disable domStorageEnabled and databaseEnabled, so avoid wiping shared
        // WebStorage (which would also log out saved logins in normal tabs).
        runCatching {
            CookieManager.getInstance().removeSessionCookies(null)
            CookieManager.getInstance().flush()
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WebViewDatabase.getInstance(appContext).clearFormData()
            } else {
                @Suppress("DEPRECATION")
                WebViewDatabase.getInstance(appContext).clearFormData()
            }
        }
    }

    companion object {
        private const val TAG = "KurdWebView"
        private const val DEFAULT_MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        /**
         * Strips Android WebView's "; wv" and "Version/x.y" markers so Google Sign-In
         * and OAuth pages do not reject the browser with 403 disallowed_useragent.
         */
        fun sanitizeMobileUserAgent(raw: String?): String {
            if (raw.isNullOrBlank()) return DEFAULT_MOBILE_USER_AGENT
            val cleaned = raw
                .replace(Regex(";\\s*wv(?=\\))", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\bVersion/\\d+(?:\\.\\d+)*\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
            return if (cleaned.contains("Chrome/", ignoreCase = true) &&
                cleaned.contains("Safari/", ignoreCase = true)
            ) {
                cleaned
            } else {
                DEFAULT_MOBILE_USER_AGENT
            }
        }

        fun hasGoogleSessionCookie(cookieHeader: String?): Boolean {
            if (cookieHeader.isNullOrBlank()) return false
            return cookieHeader.split(';').any { part ->
                val name = part.substringBefore('=').trim()
                val value = part.substringAfter('=', "").trim()
                value.isNotEmpty() && (
                    name == "SID" ||
                        name == "SSID" ||
                        name == "SAPISID" ||
                        name == "__Secure-1PSID" ||
                        name == "__Secure-3PSID"
                    )
            }
        }

        fun isAuthPopupHost(host: String): Boolean {
            val h = host.lowercase()
            return h == "accounts.google.com" ||
                h == "accounts.youtube.com" ||
                h == "login.microsoftonline.com" ||
                h == "login.live.com" ||
                h == "appleid.apple.com" ||
                h == "github.com" ||
                h.endsWith(".accounts.google.com")
        }

        /**
         * Creates a WebView safely across Android 9+ OEM ROMs where a wrapped Activity context
         * can throw Resources.NotFoundException on first launch, or where Android System WebView
         * is updating, disabled, or missing.
         */
        fun createWebViewSafely(
            hostContext: Context,
            fallbackAppContext: Context = hostContext.applicationContext
        ): WebView? {
            val attempts = listOf<() -> Context>(
                { MutableContextWrapper(hostContext) },
                { MutableContextWrapper(hostContext.createConfigurationContext(Configuration())) },
                { MutableContextWrapper(fallbackAppContext) }
            )
            for (provider in attempts) {
                try {
                    return WebView(provider())
                } catch (t: Throwable) {
                    Log.w(TAG, "WebView creation failed (${t.javaClass.simpleName}): ${t.message}")
                }
            }
            return null
        }

        /**
         * Normalizes WebChromeClient.FileChooserParams.acceptTypes for Android 9+ DocumentsUI,
         * which rejects empty MIME arrays and ignores raw dot-extensions such as ".pdf".
         */
        fun normalizeAcceptTypes(
            rawTypes: Array<String>?,
            extensionToMime: (String) -> String? = { ext ->
                runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull()
            }
        ): Array<String> {
            if (rawTypes.isNullOrEmpty()) return arrayOf("*/*")
            val resolved = LinkedHashSet<String>()
            for (entry in rawTypes) {
                for (token in entry.split(',')) {
                    val clean = token.trim().lowercase()
                    if (clean.isEmpty()) continue
                    when {
                        clean == "*/*" -> return arrayOf("*/*")
                        clean.contains('/') -> resolved.add(clean)
                        clean.startsWith('.') && clean.length > 1 -> {
                            val mime = extensionToMime(clean.substring(1))
                            if (!mime.isNullOrBlank()) {
                                resolved.add(mime)
                            } else {
                                return arrayOf("*/*")
                            }
                        }
                        else -> return arrayOf("*/*")
                    }
                }
            }
            return if (resolved.isEmpty()) arrayOf("*/*") else resolved.toTypedArray()
        }

        fun resolveGrantedPermissionResources(
            requestedResources: Array<String>,
            grantedTypes: Set<SitePermissionType>,
            allowProtectedMedia: Boolean
        ): Array<String> {
            val allowed = LinkedHashSet<String>()
            for (resource in requestedResources) {
                when (resource) {
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                        if (SitePermissionType.CAMERA in grantedTypes) allowed.add(resource)
                    }
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                        if (SitePermissionType.MICROPHONE in grantedTypes) allowed.add(resource)
                    }
                    PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> {
                        if (allowProtectedMedia) allowed.add(resource)
                    }
                }
            }
            return allowed.toTypedArray()
        }

        fun classifyFileChooser(
            acceptTypes: Array<String>,
            captureEnabled: Boolean
        ): FileChooserCapabilities {
            val normalized = normalizeAcceptTypes(acceptTypes)
            val wildcard = normalized.any { it == "*/*" }
            val acceptsImage = wildcard || normalized.any { it.startsWith("image/") }
            val acceptsVideo = wildcard || normalized.any { it.startsWith("video/") }
            val acceptsAudio = wildcard || normalized.any { it.startsWith("audio/") }
            val directCapture = if (!captureEnabled) {
                null
            } else {
                when {
                    acceptsImage && !acceptsVideo && !acceptsAudio -> FileCaptureKind.IMAGE
                    acceptsVideo && !acceptsImage && !acceptsAudio -> FileCaptureKind.VIDEO
                    acceptsAudio && !acceptsImage && !acceptsVideo -> FileCaptureKind.AUDIO
                    else -> null
                }
            }
            return FileChooserCapabilities(
                acceptsImage = acceptsImage,
                acceptsVideo = acceptsVideo,
                acceptsAudio = acceptsAudio,
                directCapture = directCapture
            )
        }
    }
}
