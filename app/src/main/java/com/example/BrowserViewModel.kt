package com.example

import android.app.ActivityManager
import android.app.Application
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.View
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiAnswerUiState
import com.example.ai.GeminiSearchService
import com.example.ai.queryOrNull
import com.example.auth.GoogleAuthManager
import com.example.auth.GoogleProfileInfo
import com.example.downloads.OpenDownloadResult
import com.example.downloads.RealDownloadManager
import com.example.engine.FileChooserCapabilities
import com.example.engine.LinkContextAction
import com.example.engine.WebViewRegistry
import com.example.localization.AppLanguage
import com.example.localization.stringsFor
import com.example.permissions.BrowserPermissionManager
import com.example.permissions.PendingSitePermissionPrompt
import com.example.search.KurdNewsResult
import com.example.search.KurdSearchService
import com.example.search.KurdSearchTab
import com.example.search.SearchEngine
import com.example.search.SearchSuggestion
import com.example.search.SearchSuggestionService
import com.example.search.UrlResolver
import com.example.ui.screens.KurdSearchUiState
import com.example.storage.BookmarkEntity
import com.example.storage.BrowserBackupManager
import com.example.storage.BrowserBackupPayload
import com.example.storage.BrowserPreferences
import com.example.storage.BrowserRepository
import com.example.storage.DownloadEntity
import com.example.storage.HistoryEntity
import com.example.storage.KurdBrowserDatabase
import com.example.storage.PermissionDecision
import com.example.storage.PreferencesRepository
import com.example.storage.SessionBackupStore
import com.example.storage.SitePermissionEntity
import com.example.storage.SitePermissionType
import com.example.tabs.TabManager
import com.example.tabs.TabManagerState
import com.example.theme.BrowserThemeConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

enum class BrowserDestination {
    BROWSER,
    TABS,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    THEME_STUDIO,
    SETTINGS
}

data class QuickShortcut(
    val title: String,
    val url: String,
    val badge: String
)

data class PendingExternalAppPrompt(
    val intent: Intent,
    val url: String
)

data class PendingFileChooser(
    val requestId: Long,
    val callback: ValueCallback<Array<Uri>>,
    val acceptTypes: Array<String>,
    val allowMultiple: Boolean,
    val captureEnabled: Boolean,
    val capabilities: FileChooserCapabilities
)

data class PendingRuntimePermission(
    val id: Long,
    val permissions: List<String>
)

class BrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val db = KurdBrowserDatabase.getInstance(application)
    private val repository = BrowserRepository(db)
    private val prefsRepo = PreferencesRepository(application)
    private val syncStore = SessionBackupStore(application)
    @Volatile
    private var isSessionRestored = false
    private val _isSessionReady = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isSessionReady.asStateFlow()
    val downloadManager = RealDownloadManager(
        context = application,
        repository = repository,
        onDownloadCompleted = { fileName, _ ->
            val strings = stringsFor(currentPrefs.language)
            showToast("$fileName — ${strings.downloadReadyTapDownloads}")
        }
    )
    val permissionManager = BrowserPermissionManager(repository)
    private val suggestionService = SearchSuggestionService()
    private val kurdSearchService = KurdSearchService()
    private val geminiSearchService = GeminiSearchService()
    val tabManager = TabManager(maxActiveWebViews = computeMaxActiveWebViews(application))

    private fun computeMaxActiveWebViews(application: Application): Int {
        return runCatching {
            val am = application.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am == null || am.isLowRamDevice || am.memoryClass <= 128) 3 else 6
        }.getOrDefault(4)
    }

    val preferencesState: StateFlow<BrowserPreferences?> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val currentPrefs: BrowserPreferences
        get() = preferencesState.value ?: BrowserPreferences()

    private val _kurdSearchStates = MutableStateFlow<Map<String, KurdSearchUiState>>(emptyMap())
    val kurdSearchStates: StateFlow<Map<String, KurdSearchUiState>> = _kurdSearchStates.asStateFlow()

    private val _geminiStates = MutableStateFlow<Map<String, GeminiAnswerUiState>>(emptyMap())
    val geminiStates: StateFlow<Map<String, GeminiAnswerUiState>> = _geminiStates.asStateFlow()

    val tabState: StateFlow<TabManagerState> = tabManager.state

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarkFolders: StateFlow<List<String>> = repository.bookmarkFolders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentSites: StateFlow<List<HistoryEntity>> = repository.recentSites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloads: StateFlow<List<DownloadEntity>> = repository.downloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sitePermissions: StateFlow<List<SitePermissionEntity>> = repository.sitePermissions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val authProfile: StateFlow<GoogleProfileInfo?> = GoogleAuthManager.observeAuthState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _destination = MutableStateFlow(BrowserDestination.BROWSER)
    val destination: StateFlow<BrowserDestination> = _destination.asStateFlow()

    private val _suggestions = MutableStateFlow<List<SearchSuggestion>>(emptyList())
    val suggestions: StateFlow<List<SearchSuggestion>> = _suggestions.asStateFlow()

    private val _externalAppPrompt = MutableStateFlow<PendingExternalAppPrompt?>(null)
    val externalAppPrompt: StateFlow<PendingExternalAppPrompt?> = _externalAppPrompt.asStateFlow()

    private val _fileChooserRequest = MutableStateFlow<PendingFileChooser?>(null)
    val fileChooserRequest: StateFlow<PendingFileChooser?> = _fileChooserRequest.asStateFlow()

    private val _longPressLink = MutableStateFlow<LinkContextAction?>(null)
    val longPressLink: StateFlow<LinkContextAction?> = _longPressLink.asStateFlow()

    private val _isDefaultBrowser = MutableStateFlow(false)
    val isDefaultBrowser: StateFlow<Boolean> = _isDefaultBrowser.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _runtimePermissionRequest = MutableStateFlow<PendingRuntimePermission?>(null)
    val runtimePermissionRequest: StateFlow<PendingRuntimePermission?> = _runtimePermissionRequest.asStateFlow()

    private val _fullscreenVideoView = MutableStateFlow<View?>(null)
    val fullscreenVideoView: StateFlow<View?> = _fullscreenVideoView.asStateFlow()
    private var fullscreenVideoCallback: WebChromeClient.CustomViewCallback? = null

    private val _popupWebView = MutableStateFlow<WebView?>(null)
    val popupWebView: StateFlow<WebView?> = _popupWebView.asStateFlow()

    private val _popupHost = MutableStateFlow("")
    val popupHost: StateFlow<String> = _popupHost.asStateFlow()

    private val _isGoogleWebSignedIn = MutableStateFlow(false)
    val isGoogleWebSignedIn: StateFlow<Boolean> = _isGoogleWebSignedIn.asStateFlow()

    private val _footballNews = MutableStateFlow<List<KurdNewsResult>>(emptyList())
    val footballNews: StateFlow<List<KurdNewsResult>> = _footballNews.asStateFlow()

    private val _isFootballLoading = MutableStateFlow(false)
    val isFootballLoading: StateFlow<Boolean> = _isFootballLoading.asStateFlow()

    private data class QueuedSitePermission(
        val requestId: Long,
        val origin: String,
        val types: List<SitePermissionType>,
        val onDecision: (Set<SitePermissionType>) -> Unit
    )

    private val permissionQueue = ArrayDeque<QueuedSitePermission>()
    private var activePermissionRequest: QueuedSitePermission? = null
    private var pendingRuntimeApprovedTypes: Set<SitePermissionType> = emptySet()
    private var runtimePermissionSeq = 0L
    private var fileChooserSeq = 0L
    private var suggestionJob: Job? = null
    private val geminiJobs = mutableMapOf<String, Job>()
    private val geminiRequestSeq = ConcurrentHashMap<String, Long>()

    val quickShortcuts: List<QuickShortcut> = listOf(
        QuickShortcut("DuckDuckGo", "https://duckduckgo.com", "DDG"),
        QuickShortcut("Wikipedia", "https://en.wikipedia.org", "W"),
        QuickShortcut("Kurdish Wiki", "https://ckb.wikipedia.org", "کوردی"),
        QuickShortcut("GitHub", "https://github.com", "GH"),
        QuickShortcut("OpenStreetMap", "https://www.openstreetmap.org", "OSM"),
        QuickShortcut("Internet Archive", "https://archive.org", "IA")
    )

    val webViewRegistry: WebViewRegistry = WebViewRegistry(
        appContext = application.applicationContext,
        isAdBlockEnabled = { currentPrefs.adBlockEnabled },
        onPageStarted = { tabId, url ->
            tabManager.updateTab(tabId) {
                it.copy(url = url.ifBlank { it.url }, isLoading = true, progress = 12)
            }
            val currentTab = (tabState.value.normalTabs + tabState.value.privateTabs).firstOrNull { it.id == tabId }
            if (currentTab != null && !currentTab.isPrivate) {
                viewModelScope.launch { persistNormalTabs() }
            }
            syncGeminiWithWebUrl(tabId, url)
        },
        onPageFinished = { tabId, url, title, canBack, canForward ->
            val currentTab = (tabState.value.normalTabs + tabState.value.privateTabs).firstOrNull { it.id == tabId }
            val resolvedTitle = title.ifBlank { currentTab?.title.orEmpty().ifBlank { url } }
            val faviconUrl = buildFaviconUrl(url)
            tabManager.updateTab(tabId) {
                it.copy(
                    url = url.ifBlank { it.url },
                    title = resolvedTitle,
                    isLoading = false,
                    progress = 100,
                    canGoBack = canBack,
                    canGoForward = canForward,
                    faviconUrl = faviconUrl ?: it.faviconUrl
                )
            }
            if (currentTab != null && !currentTab.isPrivate) {
                if (url.contains("google.", ignoreCase = true) || url.contains("youtube.", ignoreCase = true)) {
                    refreshGoogleWebSession()
                }
                viewModelScope.launch {
                    if (currentPrefs.recordHistory) {
                        repository.recordHistoryVisit(resolvedTitle, url, faviconUrl)
                    }
                    persistNormalTabs()
                }
            }
            syncGeminiWithWebUrl(tabId, url)
        },
        onProgressChanged = { tabId, progress ->
            tabManager.updateTab(tabId) {
                it.copy(progress = progress, isLoading = progress < 100)
            }
        },
        onTitleReceived = { tabId, title ->
            tabManager.updateTab(tabId) { it.copy(title = title) }
            if (tabState.value.normalTabs.any { it.id == tabId }) {
                viewModelScope.launch { persistNormalTabs() }
            }
        },
        onIconReceived = { tabId, icon ->
            if (icon != null) {
                tabManager.updateTab(tabId) { it.copy(faviconBitmap = icon) }
            }
        },
        onBlockedAd = { tabId ->
            tabManager.incrementBlockedAds(tabId)
        },
        onDownloadRequested = { url, userAgent, contentDisposition, mimeType, contentLength ->
            downloadManager.enqueueDownload(url, userAgent, contentDisposition, mimeType, contentLength)
            showToast("Download started")
        },
        onExternalAppRequested = { intent, url ->
            _externalAppPrompt.value = PendingExternalAppPrompt(intent, url)
        },
        onFileChooserRequested = { callback, params ->
            // Release any prior unresolved callback so WebView never locks <input type="file">.
            _fileChooserRequest.value?.callback?.let { prev ->
                runCatching { prev.onReceiveValue(null) }
            }
            val types = WebViewRegistry.normalizeAcceptTypes(params?.acceptTypes)
            val multiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
            val captureEnabled = params?.isCaptureEnabled == true
            val capabilities = WebViewRegistry.classifyFileChooser(types, captureEnabled)
            _fileChooserRequest.value = PendingFileChooser(
                requestId = ++fileChooserSeq,
                callback = callback,
                acceptTypes = types,
                allowMultiple = multiple,
                captureEnabled = captureEnabled,
                capabilities = capabilities
            )
        },
        onSitePermissionRequested = { requestId, origin, types, onDecision ->
            handleWebsitePermissionRequest(requestId, origin, types, onDecision)
        },
        onSitePermissionCanceled = { requestId ->
            cancelWebsitePermissionRequest(requestId)
        },
        onLongPressLink = { action ->
            _longPressLink.value = action
        },
        onRenderProcessGone = { tabId ->
            tabManager.updateTab(tabId) {
                it.copy(isLoading = false, isSuspended = true, progress = 0)
            }
            showToast("Page renderer reset — tap reload to continue")
        },
        onShowCustomView = { view, callback ->
            fullscreenVideoCallback?.onCustomViewHidden()
            fullscreenVideoCallback = callback
            _fullscreenVideoView.value = view
        },
        onHideCustomView = {
            _fullscreenVideoView.value = null
            fullscreenVideoCallback = null
        },
        onOpenNewTab = { url, isPrivate ->
            openUrlInNewTab(url, isPrivate = isPrivate, switchToTab = true)
        },
        onOpenPopupWebView = { popup, hostLabel ->
            _popupWebView.value?.let { previous ->
                if (previous !== popup) webViewRegistry.destroyPopupWebView(previous)
            }
            _popupHost.value = hostLabel
            _popupWebView.value = popup
        },
        onClosePopupWebView = { popup ->
            if (_popupWebView.value === popup) {
                _popupWebView.value = null
                _popupHost.value = ""
            }
            webViewRegistry.destroyPopupWebView(popup)
            refreshGoogleWebSession()
        },
        onPopupHostChanged = { hostLabel ->
            _popupHost.value = hostLabel
        }
    )

    fun exitFullscreenVideo() {
        fullscreenVideoCallback?.onCustomViewHidden()
        fullscreenVideoCallback = null
        _fullscreenVideoView.value = null
    }

    fun closePopupWebView() {
        val current = _popupWebView.value ?: return
        _popupWebView.value = null
        _popupHost.value = ""
        webViewRegistry.destroyPopupWebView(current)
        refreshGoogleWebSession()
    }

    fun refreshGoogleWebSession() {
        _isGoogleWebSignedIn.value = webViewRegistry.hasGoogleWebSession()
    }

    fun openGoogleWebSignIn() {
        if (tabState.value.activeSessionIsPrivate) {
            tabManager.switchSession(privateSession = false)
        }
        val active = tabState.value.activeTab
        if (active != null && !active.isPrivate && active.isHome) {
            navigateInput(GoogleAuthManager.GOOGLE_WEB_SIGN_IN_URL)
        } else {
            openUrlInNewTab(GoogleAuthManager.GOOGLE_WEB_SIGN_IN_URL, isPrivate = false, switchToTab = true)
        }
        _destination.value = BrowserDestination.BROWSER
    }

    fun signOutGoogleWeb() {
        if (tabState.value.activeSessionIsPrivate) {
            tabManager.switchSession(privateSession = false)
        }
        _isGoogleWebSignedIn.value = false
        openUrlInNewTab(GoogleAuthManager.GOOGLE_WEB_SIGN_OUT_URL, isPrivate = false, switchToTab = true)
        _destination.value = BrowserDestination.BROWSER
    }

    init {
        viewModelScope.launch {
            var prefs = prefsRepo.preferencesFlow.first()
            val syncPrefs = syncStore.loadPrefsSnapshot()
            var needsRestore = false
            if (syncPrefs != null) {
                var merged = prefs
                if (syncPrefs.setupCompleted && !prefs.setupCompleted) {
                    merged = merged.copy(
                        setupCompleted = true,
                        language = syncPrefs.language,
                        searchEngineId = syncPrefs.searchEngineId,
                        adBlockEnabled = syncPrefs.adBlockEnabled,
                        geminiSearchEnabled = syncPrefs.geminiSearchEnabled,
                        recordHistory = syncPrefs.recordHistory,
                        rememberSessionOnClose = syncPrefs.rememberSessionOnClose,
                        activeThemeId = syncPrefs.activeThemeId
                    )
                    needsRestore = true
                }
                val syncClosed = syncStore.loadClosedTabs()
                if (merged.savedClosedTabs.isEmpty() && syncClosed.isNotEmpty()) {
                    merged = merged.copy(savedClosedTabs = syncClosed)
                    needsRestore = true
                }
                if (needsRestore) {
                    withContext(NonCancellable) {
                        prefsRepo.restoreAllPreferences(merged)
                    }
                    prefs = merged
                }
            }

            if (prefs.rememberSessionOnClose) {
                val dbTabs = repository.getSavedTabs()
                val syncTabs = syncStore.loadSavedTabs()
                val dbHasRealTab = dbTabs.any { it.url != UrlResolver.HOME_URL }
                val syncHasRealTab = syncTabs.any { it.url != UrlResolver.HOME_URL }
                val chosenTabs = when {
                    dbHasRealTab -> dbTabs
                    syncHasRealTab -> syncTabs
                    dbTabs.isNotEmpty() -> dbTabs
                    else -> syncTabs
                }
                val chosenClosed = prefs.savedClosedTabs.ifEmpty { syncStore.loadClosedTabs() }
                tabManager.restoreNormalTabs(chosenTabs, chosenClosed)
                if (!dbHasRealTab && syncHasRealTab) {
                    repository.replaceSavedTabs(chosenTabs)
                }
                val active = tabState.value.activeTab
                if (active != null && active.isKurdSearch) {
                    val q = UrlResolver.extractKurdSearchQuery(active.url)
                    if (q.isNotBlank()) {
                        executeKurdSearch(active.id, q, isPrivate = false, allowGemini = prefs.geminiSearchEnabled)
                    }
                }
            } else {
                repository.replaceSavedTabs(emptyList())
                syncStore.saveTabsSync(emptyList(), emptyList())
            }

            webViewRegistry.pruneTabStates(tabState.value.normalTabs.map { it.id }.toSet())
            isSessionRestored = true
            if (needsRestore) {
                preferencesState.first { it != null && it.setupCompleted == prefs.setupCompleted }
            }
            _isSessionReady.value = true
            syncStore.savePrefsSync(prefs)
            if (prefs.geminiSearchEnabled) {
                viewModelScope.launch { geminiSearchService.warmUp(getApplication()) }
            }

            prefsRepo.preferencesFlow.collect { latest ->
                syncStore.savePrefsSync(latest)
            }
        }
        refreshDefaultBrowserStatus()
        refreshGoogleWebSession()
        refreshFootballNews()
    }

    fun saveSessionSnapshotSync() {
        webViewRegistry.flushCookies()
        if (!isSessionRestored) return
        if (currentPrefs.rememberSessionOnClose) {
            webViewRegistry.saveAllNormalTabStates()
            syncStore.saveTabsSync(
                tabManager.exportNormalTabsForPersistence(),
                tabState.value.closedTabs
            )
        } else {
            syncStore.saveTabsSync(emptyList(), emptyList())
        }
        preferencesState.value?.let { syncStore.savePrefsSync(it) }
    }

    fun saveSessionSnapshot() {
        webViewRegistry.flushCookies()
        if (!isSessionRestored) return
        viewModelScope.launch {
            withContext(NonCancellable) {
                persistNormalTabs()
                prefsRepo.saveClosedTabs(
                    if (currentPrefs.rememberSessionOnClose) tabState.value.closedTabs else emptyList()
                )
            }
        }
    }

    fun refreshFootballNews() {
        if (_isFootballLoading.value) return
        _isFootballLoading.value = true
        viewModelScope.launch {
            val news = kurdSearchService.fetchFootballHomeNews()
            _footballNews.value = news
            _isFootballLoading.value = false
        }
    }

    fun navigateTo(dest: BrowserDestination) {
        if (dest == BrowserDestination.TABS) {
            tabState.value.activeTab?.let { active ->
                if (!active.isHome) {
                    tabManager.updatePreview(active.id, webViewRegistry.capturePreview(active.id))
                }
            }
        }
        if (dest == BrowserDestination.SETTINGS) {
            refreshGoogleWebSession()
        }
        _destination.value = dest
    }

    fun navigateInput(rawInput: String) {
        val active = tabState.value.activeTab ?: tabManager.newTab()
        val engine = SearchEngine.fromId(currentPrefs.searchEngineId)
        val targetUrl = UrlResolver.resolveInput(rawInput, engine)
        _suggestions.value = emptyList()
        when {
            targetUrl == UrlResolver.HOME_URL -> {
                clearGeminiAnswer(active.id)
                tabManager.updateTab(active.id) {
                    it.copy(
                        url = UrlResolver.HOME_URL,
                        title = "",
                        isLoading = false,
                        canGoBack = false,
                        canGoForward = false,
                        lastSearchUrl = null
                    )
                }
                if (!active.isPrivate) {
                    viewModelScope.launch { persistNormalTabs() }
                }
            }
            UrlResolver.isKurdSearchUrl(targetUrl) -> {
                val query = UrlResolver.extractKurdSearchQuery(targetUrl)
                tabManager.updateTab(active.id) {
                    it.copy(
                        url = targetUrl,
                        title = "$query — KURD Search",
                        isLoading = true,
                        progress = 40,
                        isSuspended = false,
                        lastSearchUrl = targetUrl
                    )
                }
                executeKurdSearch(active.id, query, active.isPrivate)
                if (!active.isPrivate) {
                    viewModelScope.launch { persistNormalTabs() }
                }
            }
            else -> {
                val preservedSearchUrl = if (active.isKurdSearch) active.url else active.lastSearchUrl
                val webSearchQuery = if (!UrlResolver.isDirectUrl(rawInput)) {
                    rawInput.trim().takeIf { it.isNotEmpty() }
                } else {
                    UrlResolver.extractSearchQuery(targetUrl)
                }
                if (webSearchQuery != null) {
                    requestGeminiAnswer(
                        tabId = active.id,
                        rawQuery = webSearchQuery,
                        forceRefresh = false,
                        isPrivate = active.isPrivate
                    )
                } else {
                    clearGeminiAnswer(active.id)
                }
                tabManager.updateTab(active.id) {
                    it.copy(
                        url = targetUrl,
                        isSuspended = false,
                        blockedAdsCount = 0,
                        lastSearchUrl = preservedSearchUrl
                    )
                }
                webViewRegistry.loadUrl(active.id, targetUrl, active.isPrivate, active.desktopMode)
                if (!active.isPrivate) {
                    viewModelScope.launch { persistNormalTabs() }
                }
            }
        }
    }

    fun submitKurdSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        navigateInput(UrlResolver.buildKurdSearchUrl(trimmed))
    }

    fun retryKurdSearch() {
        val active = tabState.value.activeTab ?: return
        if (!active.isKurdSearch) return
        val query = UrlResolver.extractKurdSearchQuery(active.url)
        val currentTab = _kurdSearchStates.value[active.id]?.activeTab ?: KurdSearchTab.ALL
        if (currentTab == KurdSearchTab.ALL || currentTab == KurdSearchTab.WEB || currentTab == KurdSearchTab.TOPICS) {
            val geminiFailed = _geminiStates.value[active.id] is GeminiAnswerUiState.Error
            executeKurdSearch(active.id, query, active.isPrivate, refreshGemini = geminiFailed)
        } else {
            loadSearchCategory(active.id, query, currentTab, forceRefresh = true)
        }
    }

    fun selectKurdSearchTab(tab: KurdSearchTab) {
        val active = tabState.value.activeTab ?: return
        if (!active.isKurdSearch) return
        val query = UrlResolver.extractKurdSearchQuery(active.url)
        val existing = _kurdSearchStates.value[active.id] ?: KurdSearchUiState(query = query)
        _kurdSearchStates.value = _kurdSearchStates.value + (active.id to existing.copy(activeTab = tab))
        if (tab == KurdSearchTab.IMAGES || tab == KurdSearchTab.VIDEOS || tab == KurdSearchTab.NEWS) {
            loadSearchCategory(active.id, query, tab, forceRefresh = false)
        }
    }

    private fun loadSearchCategory(tabId: String, query: String, category: KurdSearchTab, forceRefresh: Boolean) {
        val existing = _kurdSearchStates.value[tabId] ?: KurdSearchUiState(query = query, activeTab = category)
        val alreadyLoaded = when (category) {
            KurdSearchTab.IMAGES -> existing.imagesLoaded
            KurdSearchTab.VIDEOS -> existing.videosLoaded
            KurdSearchTab.NEWS -> existing.newsLoaded
            else -> true
        }
        if (alreadyLoaded && !forceRefresh) return

        _kurdSearchStates.value = _kurdSearchStates.value + (
            tabId to existing.copy(activeTab = category, isTabLoading = true)
            )

        viewModelScope.launch {
            when (category) {
                KurdSearchTab.IMAGES -> {
                    val imgs = kurdSearchService.searchImages(query)
                    val cur = _kurdSearchStates.value[tabId] ?: existing
                    _kurdSearchStates.value = _kurdSearchStates.value + (
                        tabId to cur.copy(isTabLoading = false, images = imgs, imagesLoaded = true)
                        )
                }
                KurdSearchTab.VIDEOS -> {
                    val vids = kurdSearchService.searchVideos(query)
                    val cur = _kurdSearchStates.value[tabId] ?: existing
                    _kurdSearchStates.value = _kurdSearchStates.value + (
                        tabId to cur.copy(isTabLoading = false, videos = vids, videosLoaded = true)
                        )
                }
                KurdSearchTab.NEWS -> {
                    val articles = kurdSearchService.searchNews(query)
                    val cur = _kurdSearchStates.value[tabId] ?: existing
                    _kurdSearchStates.value = _kurdSearchStates.value + (
                        tabId to cur.copy(isTabLoading = false, news = articles, newsLoaded = true)
                        )
                }
                else -> Unit
            }
        }
    }

    private fun executeKurdSearch(
        tabId: String,
        query: String,
        isPrivate: Boolean,
        refreshGemini: Boolean = false,
        allowGemini: Boolean = true
    ) {
        if (allowGemini) {
            requestGeminiAnswer(
                tabId = tabId,
                rawQuery = query,
                forceRefresh = refreshGemini,
                isPrivate = isPrivate
            )
        } else {
            clearGeminiAnswer(tabId)
        }
        _kurdSearchStates.value = _kurdSearchStates.value + (
            tabId to KurdSearchUiState(
                query = query,
                activeTab = KurdSearchTab.ALL,
                isLoading = true
            )
        )
        viewModelScope.launch {
            val response = kurdSearchService.searchAll(query)
            val current = _kurdSearchStates.value[tabId]
            _kurdSearchStates.value = _kurdSearchStates.value + (
                tabId to KurdSearchUiState(
                    query = query,
                    activeTab = current?.activeTab ?: KurdSearchTab.ALL,
                    isLoading = false,
                    response = response,
                    images = response.previewImages,
                    news = response.previewNews
                )
            )
            tabManager.updateTab(tabId) {
                it.copy(isLoading = false, progress = 100)
            }
            if (!isPrivate && currentPrefs.recordHistory && query.isNotBlank()) {
                repository.recordHistoryVisit("$query — KURD Search", UrlResolver.buildKurdSearchUrl(query), null)
            }
        }
    }

    fun openUrlInNewTab(url: String, isPrivate: Boolean = tabState.value.activeSessionIsPrivate, switchToTab: Boolean = true) {
        val created = tabManager.newTab(url = url, isPrivate = isPrivate, switchToTab = switchToTab)
        when {
            UrlResolver.isKurdSearchUrl(url) -> {
                val query = UrlResolver.extractKurdSearchQuery(url)
                tabManager.updateTab(created.id) {
                    it.copy(title = "$query — KURD Search", lastSearchUrl = url)
                }
                executeKurdSearch(created.id, query, isPrivate)
            }
            url != UrlResolver.HOME_URL -> {
                webViewRegistry.loadUrl(created.id, url, created.isPrivate, created.desktopMode)
            }
        }
        if (switchToTab) {
            _destination.value = BrowserDestination.BROWSER
        }
        if (!isPrivate) {
            viewModelScope.launch { persistNormalTabs() }
        }
    }

    fun goHome() {
        val active = tabState.value.activeTab ?: return
        clearGeminiAnswer(active.id)
        tabManager.updateTab(active.id) {
            it.copy(url = UrlResolver.HOME_URL, title = "", isLoading = false, progress = 0, lastSearchUrl = null)
        }
        if (!active.isPrivate) {
            viewModelScope.launch { persistNormalTabs() }
        }
    }

    fun goBack(): Boolean {
        val active = tabState.value.activeTab ?: return false
        if (active.isHome) return false
        if (active.isKurdSearch) {
            goHome()
            return true
        }
        val handled = webViewRegistry.goBack(active.id)
        if (!handled) {
            val searchUrl = active.lastSearchUrl
            if (!searchUrl.isNullOrBlank()) {
                val query = UrlResolver.extractKurdSearchQuery(searchUrl)
                tabManager.updateTab(active.id) {
                    it.copy(
                        url = searchUrl,
                        title = "$query — KURD Search",
                        isLoading = false,
                        progress = 100
                    )
                }
                if (_kurdSearchStates.value[active.id]?.query != query) {
                    executeKurdSearch(active.id, query, active.isPrivate)
                } else if (!active.isPrivate && currentPrefs.geminiSearchEnabled && _geminiStates.value[active.id] == null) {
                    val cached = geminiSearchService.getCachedAnswer(query)
                    if (cached != null) {
                        val normalized = GeminiSearchService.normalizeQuery(query)
                        _geminiStates.update { it + (active.id to GeminiAnswerUiState.Success(normalized, cached)) }
                    }
                }
                if (!active.isPrivate) {
                    viewModelScope.launch { persistNormalTabs() }
                }
            } else {
                goHome()
            }
        }
        return true
    }

    fun goForward() {
        val active = tabState.value.activeTab ?: return
        if (!active.isHome && !active.isKurdSearch) webViewRegistry.goForward(active.id)
    }

    fun reloadOrStop() {
        val active = tabState.value.activeTab ?: return
        if (active.isHome) return
        if (active.isKurdSearch) {
            retryKurdSearch()
            return
        }
        if (active.isLoading) {
            webViewRegistry.stopLoading(active.id)
            tabManager.updateTab(active.id) { it.copy(isLoading = false) }
        } else {
            tabManager.updateTab(active.id) { it.copy(isSuspended = false) }
            webViewRegistry.reload(active.id)
        }
    }

    fun toggleDesktopMode() {
        val active = tabState.value.activeTab ?: return
        val next = !active.desktopMode
        tabManager.updateTab(active.id) { it.copy(desktopMode = next) }
        if (!active.isHome && !active.isKurdSearch) {
            webViewRegistry.setDesktopModeAndReload(active.id, next)
        }
        if (!active.isPrivate) {
            viewModelScope.launch { persistNormalTabs() }
        }
    }

    fun selectTab(tabId: String) {
        tabManager.selectTab(tabId)
        val selected = (tabState.value.normalTabs + tabState.value.privateTabs).firstOrNull { it.id == tabId }
        if (selected != null) {
            if (selected.isKurdSearch && _kurdSearchStates.value[selected.id] == null) {
                executeKurdSearch(selected.id, UrlResolver.extractKurdSearchQuery(selected.url), selected.isPrivate)
            } else if (!selected.isHome && !selected.isKurdSearch && selected.isSuspended) {
                tabManager.updateTab(selected.id) { it.copy(isSuspended = false) }
                webViewRegistry.loadUrl(selected.id, selected.url, selected.isPrivate, selected.desktopMode)
            }
        }
        _destination.value = BrowserDestination.BROWSER
        viewModelScope.launch { persistNormalTabs() }
    }

    fun closeTab(tabId: String) {
        val wasPrivate = tabState.value.privateTabs.any { it.id == tabId }
        val (privateEnded, removedIds) = tabManager.closeTab(tabId)
        removedIds.forEach {
            clearGeminiAnswer(it)
            webViewRegistry.destroyTabWebView(it, wasPrivate)
        }
        if (privateEnded) {
            webViewRegistry.clearPrivateSessionData()
        }
        viewModelScope.launch {
            persistNormalTabs()
            prefsRepo.saveClosedTabs(if (currentPrefs.rememberSessionOnClose) tabState.value.closedTabs else emptyList())
        }
    }

    fun closeAllTabs(privateSession: Boolean) {
        val (privateEnded, removedIds) = tabManager.closeAllTabs(privateSession)
        removedIds.forEach {
            clearGeminiAnswer(it)
            webViewRegistry.destroyTabWebView(it, privateSession)
        }
        if (privateEnded) {
            webViewRegistry.clearPrivateSessionData()
        }
        viewModelScope.launch {
            persistNormalTabs()
            prefsRepo.saveClosedTabs(if (currentPrefs.rememberSessionOnClose) tabState.value.closedTabs else emptyList())
        }
    }

    fun restoreLastClosedTab() {
        val restored = tabManager.restoreLastClosedTab() ?: return
        when {
            UrlResolver.isKurdSearchUrl(restored.url) -> {
                val query = UrlResolver.extractKurdSearchQuery(restored.url)
                executeKurdSearch(restored.id, query, isPrivate = false)
            }
            !restored.isHome -> {
                webViewRegistry.loadUrl(restored.id, restored.url, false, restored.desktopMode)
            }
        }
        _destination.value = BrowserDestination.BROWSER
        viewModelScope.launch {
            persistNormalTabs()
            prefsRepo.saveClosedTabs(if (currentPrefs.rememberSessionOnClose) tabState.value.closedTabs else emptyList())
        }
    }

    fun duplicateTab(tabId: String) {
        val duplicated = tabManager.duplicateTab(tabId) ?: return
        when {
            UrlResolver.isKurdSearchUrl(duplicated.url) -> {
                val query = UrlResolver.extractKurdSearchQuery(duplicated.url)
                executeKurdSearch(duplicated.id, query, duplicated.isPrivate)
            }
            !duplicated.isHome -> {
                webViewRegistry.loadUrl(duplicated.id, duplicated.url, duplicated.isPrivate, duplicated.desktopMode)
            }
        }
        _destination.value = BrowserDestination.BROWSER
        if (!duplicated.isPrivate) {
            viewModelScope.launch { persistNormalTabs() }
        }
    }

    fun moveTab(tabId: String, delta: Int) {
        tabManager.moveTab(tabId, delta)
        viewModelScope.launch { persistNormalTabs() }
    }

    fun assignTabGroup(tabId: String, groupName: String?) {
        tabManager.assignTabGroup(tabId, groupName)
        viewModelScope.launch { persistNormalTabs() }
    }

    fun updateSuggestions(query: String) {
        suggestionJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _suggestions.value = emptyList()
            return
        }
        suggestionJob = viewModelScope.launch {
            val localMatches = (bookmarks.value.map { SearchSuggestion(it.title, it.url, true) } +
                history.value.map { SearchSuggestion(it.title, it.url, true) })
                .filter {
                    it.text.contains(trimmed, ignoreCase = true) ||
                        (it.url?.contains(trimmed, ignoreCase = true) == true)
                }
                .distinctBy { it.url }
                .take(3)
            _suggestions.value = localMatches

            delay(180)
            val engine = SearchEngine.fromId(currentPrefs.searchEngineId)
            val remote = suggestionService.fetchSuggestions(trimmed, engine)
                .map { SearchSuggestion(it, null, false) }
            _suggestions.value = (localMatches + remote).distinctBy { it.url ?: it.text }.take(7)
        }
    }

    fun clearSuggestions() {
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
    }

    // Bookmarks & History
    fun toggleCurrentBookmark(folderName: String = "General") {
        val active = tabState.value.activeTab ?: return
        if (active.isHome) return
        viewModelScope.launch {
            val isAlready = bookmarks.value.any { it.url == active.url }
            if (isAlready) {
                repository.deleteBookmarkByUrl(active.url)
            } else {
                repository.addOrUpdateBookmark(active.title, active.url, folderName, active.faviconUrl)
            }
        }
    }

    fun saveBookmark(title: String, url: String, folderName: String) {
        viewModelScope.launch {
            repository.addOrUpdateBookmark(title, url, folderName, buildFaviconUrl(url))
        }
    }

    fun updateBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch { repository.updateBookmark(bookmark) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { repository.deleteBookmarkById(id) }
    }

    fun deleteHistoryItems(ids: List<Long>) {
        viewModelScope.launch { repository.deleteHistoryItems(ids) }
    }

    fun clearAllHistory() {
        viewModelScope.launch { repository.clearAllHistory() }
    }

    // Preferences & Theme Studio
    fun setSetupCompleted(completed: Boolean) {
        syncStore.saveSetupCompletedSync(completed)
        viewModelScope.launch {
            withContext(NonCancellable) {
                prefsRepo.setSetupCompleted(completed)
            }
        }
    }
    fun setLanguage(language: AppLanguage) = viewModelScope.launch { prefsRepo.setLanguage(language) }
    fun setSearchEngine(id: String) = viewModelScope.launch { prefsRepo.setSearchEngine(id) }
    fun setAdBlockEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAdBlockEnabled(enabled) }

    fun setGeminiSearchEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setGeminiSearchEnabled(enabled) }
        if (enabled) {
            viewModelScope.launch { geminiSearchService.warmUp(getApplication()) }
        } else {
            geminiJobs.values.forEach { it.cancel() }
            geminiJobs.clear()
            geminiRequestSeq.clear()
            geminiSearchService.clearCache()
            _geminiStates.value = emptyMap()
        }
    }

    fun retryGeminiAnswer(tabId: String) {
        val tab = (tabState.value.normalTabs + tabState.value.privateTabs).firstOrNull { it.id == tabId }
        val query = _geminiStates.value[tabId]?.queryOrNull
            ?: UrlResolver.extractSearchQuery(tab?.url)
            ?: return
        requestGeminiAnswer(
            tabId = tabId,
            rawQuery = query,
            forceRefresh = true,
            isPrivate = tab?.isPrivate == true
        )
    }

    fun dismissGeminiAnswer(tabId: String) {
        geminiJobs.remove(tabId)?.cancel()
        geminiRequestSeq[tabId] = (geminiRequestSeq[tabId] ?: 0L) + 1L
        val existingQuery = _geminiStates.value[tabId]?.queryOrNull
        _geminiStates.update { map ->
            if (existingQuery != null) {
                map + (tabId to GeminiAnswerUiState.Dismissed(existingQuery))
            } else {
                map - tabId
            }
        }
    }

    private fun clearGeminiAnswer(tabId: String) {
        geminiJobs.remove(tabId)?.cancel()
        geminiRequestSeq[tabId] = (geminiRequestSeq[tabId] ?: 0L) + 1L
        _geminiStates.update { map ->
            if (map.containsKey(tabId)) map - tabId else map
        }
    }

    private fun syncGeminiWithWebUrl(tabId: String, url: String) {
        if (url.isBlank() || url == "about:blank") return
        val tab = (tabState.value.normalTabs + tabState.value.privateTabs).firstOrNull { it.id == tabId }
        if (tab == null || tab.isHome || tab.isKurdSearch) return
        val extracted = UrlResolver.extractSearchQuery(url)
        if (extracted != null) {
            val existing = _geminiStates.value[tabId]?.queryOrNull
            if (existing == null || !GeminiSearchService.normalizeQuery(existing)
                    .equals(GeminiSearchService.normalizeQuery(extracted), ignoreCase = true)
            ) {
                requestGeminiAnswer(
                    tabId = tabId,
                    rawQuery = extracted,
                    forceRefresh = false,
                    isPrivate = tab.isPrivate
                )
            }
        } else if (_geminiStates.value.containsKey(tabId)) {
            clearGeminiAnswer(tabId)
        }
    }

    private fun requestGeminiAnswer(
        tabId: String,
        rawQuery: String,
        forceRefresh: Boolean,
        isPrivate: Boolean = false
    ) {
        if (!currentPrefs.geminiSearchEnabled || !GeminiSearchService.shouldAnswerQuery(rawQuery)) {
            clearGeminiAnswer(tabId)
            return
        }
        val query = GeminiSearchService.normalizeQuery(rawQuery)
        val existing = _geminiStates.value[tabId]
        if (!forceRefresh && existing != null) {
            val sameQuery = existing.queryOrNull?.let {
                GeminiSearchService.normalizeQuery(it).equals(query, ignoreCase = true)
            } == true
            if (sameQuery && existing !is GeminiAnswerUiState.Error && existing !is GeminiAnswerUiState.Idle) {
                return
            }
        }

        geminiJobs.remove(tabId)?.cancel()
        val seq = (geminiRequestSeq[tabId] ?: 0L) + 1L
        geminiRequestSeq[tabId] = seq

        if (!isPrivate && !forceRefresh) {
            val cached = geminiSearchService.getCachedAnswer(query)
            if (cached != null) {
                _geminiStates.update { it + (tabId to GeminiAnswerUiState.Success(query, cached)) }
                return
            }
        }

        _geminiStates.update { it + (tabId to GeminiAnswerUiState.Loading(query)) }

        geminiJobs[tabId] = viewModelScope.launch {
            try {
                val cleaned = geminiSearchService.streamAnswer(
                    query = query,
                    forceRefresh = forceRefresh,
                    allowCache = !isPrivate,
                    onAttemptStarted = {
                        _geminiStates.update { map ->
                            if (geminiRequestSeq[tabId] != seq || map[tabId] is GeminiAnswerUiState.Loading) {
                                map
                            } else {
                                map + (tabId to GeminiAnswerUiState.Loading(query))
                            }
                        }
                    },
                    onPartial = { partial ->
                        _geminiStates.update { map ->
                            if (geminiRequestSeq[tabId] == seq) {
                                map + (tabId to GeminiAnswerUiState.Streaming(query, partial))
                            } else {
                                map
                            }
                        }
                    }
                )
                if (geminiRequestSeq[tabId] != seq) return@launch
                if (cleaned.isNotEmpty()) {
                    _geminiStates.update { it + (tabId to GeminiAnswerUiState.Success(query, cleaned)) }
                } else {
                    val msg = stringsFor(currentPrefs.language).geminiEmptyError
                    _geminiStates.update { it + (tabId to GeminiAnswerUiState.Error(query, msg)) }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e("BrowserViewModel", "Gemini search answer timed out for tab=$tabId", e)
                if (geminiRequestSeq[tabId] == seq) {
                    val msg = stringsFor(currentPrefs.language).geminiTimeoutError
                    _geminiStates.update { it + (tabId to GeminiAnswerUiState.Error(query, msg)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("BrowserViewModel", "Gemini search answer failed for tab=$tabId", e)
                if (geminiRequestSeq[tabId] == seq) {
                    val msg = e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: stringsFor(currentPrefs.language).geminiUnavailableError
                    _geminiStates.update { it + (tabId to GeminiAnswerUiState.Error(query, msg)) }
                }
            } finally {
                if (geminiRequestSeq[tabId] == seq) {
                    geminiJobs.remove(tabId)
                }
            }
        }
    }
    fun setRecordHistory(enabled: Boolean) = viewModelScope.launch { prefsRepo.setRecordHistory(enabled) }

    fun setRememberSessionOnClose(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setRememberSessionOnClose(enabled)
            if (enabled) {
                val exported = tabManager.exportNormalTabsForPersistence()
                syncStore.saveTabsSync(exported, tabState.value.closedTabs)
                repository.replaceSavedTabs(exported)
                prefsRepo.saveClosedTabs(tabState.value.closedTabs)
            } else {
                syncStore.saveTabsSync(emptyList(), emptyList())
                repository.replaceSavedTabs(emptyList())
                prefsRepo.saveClosedTabs(emptyList())
            }
        }
    }

    fun setDefaultPermission(type: SitePermissionType, decision: PermissionDecision) {
        viewModelScope.launch { prefsRepo.setDefaultPermission(type, decision) }
    }

    fun setSitePermission(origin: String, type: SitePermissionType, decision: PermissionDecision) {
        viewModelScope.launch { repository.setSitePermission(origin, type, decision) }
    }

    fun revokeSitePermission(origin: String, type: String) {
        viewModelScope.launch { repository.revokeSitePermission(origin, type) }
    }

    fun selectTheme(themeId: String) = viewModelScope.launch { prefsRepo.selectTheme(themeId) }

    fun updateOrSaveTheme(theme: BrowserThemeConfig, makeActive: Boolean = true) {
        viewModelScope.launch {
            val current = currentPrefs.savedThemes.toMutableList()
            val idx = current.indexOfFirst { it.id == theme.id }
            if (idx >= 0) {
                current[idx] = theme
            } else {
                current.add(theme)
            }
            val activeId = if (makeActive) theme.id else currentPrefs.activeThemeId
            prefsRepo.saveThemes(current, activeId)
        }
    }

    fun deleteTheme(themeId: String) {
        viewModelScope.launch {
            val remaining = currentPrefs.savedThemes.filterNot { it.id == themeId && !it.isBuiltIn }
            val nextActive = if (currentPrefs.activeThemeId == themeId) {
                remaining.firstOrNull()?.id ?: "kurd_default"
            } else {
                currentPrefs.activeThemeId
            }
            prefsRepo.saveThemes(remaining, nextActive)
        }
    }

    fun resetThemesToDefault() = viewModelScope.launch { prefsRepo.resetThemesToDefault() }

    // External app / File chooser / Long press / Site permissions
    fun dismissExternalAppPrompt() {
        _externalAppPrompt.value = null
    }

    fun confirmExternalApp(context: Context) {
        val pending = _externalAppPrompt.value ?: return
        _externalAppPrompt.value = null
        runCatching {
            pending.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(pending.intent)
        }.onFailure {
            showToast("No compatible app found for this link")
        }
    }

    fun completeFileChooser(uris: Array<Uri>?) {
        val pending = _fileChooserRequest.value ?: return
        _fileChooserRequest.value = null
        runCatching { pending.callback.onReceiveValue(uris) }
    }

    fun dismissLongPressLink() {
        _longPressLink.value = null
    }

    fun isAwaitingSystemDialog(): Boolean =
        _runtimePermissionRequest.value != null || _fileChooserRequest.value != null

    fun resolveRuntimePermissions(requestId: Long, results: Map<String, Boolean>) {
        val pending = _runtimePermissionRequest.value ?: return
        if (pending.id != requestId) return
        _runtimePermissionRequest.value = null

        val active = activePermissionRequest ?: return
        val approved = pendingRuntimeApprovedTypes
        val app = getApplication<Application>()
        val actuallyGranted = LinkedHashSet<SitePermissionType>()
        for (type in approved) {
            val perm = manifestPermissionFor(type)
            val isGranted = perm == null ||
                results[perm] == true ||
                runCatching { app.checkSelfPermission(perm) }.getOrDefault(PackageManager.PERMISSION_DENIED) ==
                PackageManager.PERMISSION_GRANTED
            if (isGranted) actuallyGranted.add(type)
        }
        val mediaDenied = approved.any {
            (it == SitePermissionType.CAMERA || it == SitePermissionType.MICROPHONE) && it !in actuallyGranted
        }
        if (mediaDenied) {
            showToast(stringsFor(currentPrefs.language).permissionDeniedInAndroid)
        }
        finishActivePermission(active, actuallyGranted)
    }

    private fun handleWebsitePermissionRequest(
        requestId: Long,
        rawOrigin: String,
        types: List<SitePermissionType>,
        onDecision: (Set<SitePermissionType>) -> Unit
    ) {
        val origin = UrlResolver.extractOrigin(rawOrigin).ifBlank { rawOrigin }
        val distinctTypes = types.distinct()
        if (distinctTypes.isEmpty()) {
            onDecision(emptySet())
            return
        }
        viewModelScope.launch {
            permissionQueue.addLast(QueuedSitePermission(requestId, origin, distinctTypes, onDecision))
            processNextPermissionRequest()
        }
    }

    private fun cancelWebsitePermissionRequest(requestId: Long) {
        viewModelScope.launch {
            permissionQueue.removeAll { it.requestId == requestId }
            val active = activePermissionRequest
            if (active != null && active.requestId == requestId) {
                activePermissionRequest = null
                pendingRuntimeApprovedTypes = emptySet()
                permissionManager.dismissPrompt()
                _runtimePermissionRequest.value = null
                processNextPermissionRequest()
            }
        }
    }

    private fun processNextPermissionRequest() {
        if (activePermissionRequest != null) return
        val next = permissionQueue.removeFirstOrNull() ?: return
        activePermissionRequest = next
        viewModelScope.launch {
            val partitioned = permissionManager.partitionDecisions(next.origin, next.types, currentPrefs)
            if (activePermissionRequest !== next) return@launch
            if (partitioned.ask.isEmpty()) {
                if (partitioned.allowed.isEmpty()) {
                    finishActivePermission(next, emptySet())
                } else {
                    requestAndroidRuntimeIfNeeded(next, partitioned.allowed)
                }
            } else {
                permissionManager.requestSitePrompt(
                    PendingSitePermissionPrompt(
                        origin = next.origin,
                        requestedTypes = partitioned.ask,
                        onResolve = { granted, rememberChoice ->
                            if (activePermissionRequest !== next) return@PendingSitePermissionPrompt
                            permissionManager.dismissPrompt()
                            viewModelScope.launch {
                                if (rememberChoice) {
                                    val saved = if (granted) PermissionDecision.ALLOW else PermissionDecision.BLOCK
                                    withContext(NonCancellable) {
                                        partitioned.ask.forEach { repository.setSitePermission(next.origin, it, saved) }
                                    }
                                }
                                if (activePermissionRequest !== next) return@launch
                                val approved = if (granted) {
                                    partitioned.allowed + partitioned.ask
                                } else {
                                    partitioned.allowed
                                }
                                if (approved.isEmpty()) {
                                    finishActivePermission(next, emptySet())
                                } else {
                                    requestAndroidRuntimeIfNeeded(next, approved)
                                }
                            }
                        }
                    )
                )
            }
        }
    }

    private fun requestAndroidRuntimeIfNeeded(
        request: QueuedSitePermission,
        approvedTypes: Set<SitePermissionType>
    ) {
        val app = getApplication<Application>()
        val missing = approvedTypes
            .mapNotNull { manifestPermissionFor(it) }
            .distinct()
            .filter { perm ->
                runCatching { app.checkSelfPermission(perm) }.getOrDefault(PackageManager.PERMISSION_DENIED) !=
                    PackageManager.PERMISSION_GRANTED
            }
        if (missing.isEmpty()) {
            finishActivePermission(request, approvedTypes)
        } else {
            val id = ++runtimePermissionSeq
            pendingRuntimeApprovedTypes = approvedTypes
            _runtimePermissionRequest.value = PendingRuntimePermission(id = id, permissions = missing)
        }
    }

    private fun finishActivePermission(
        request: QueuedSitePermission,
        grantedTypes: Set<SitePermissionType>
    ) {
        if (activePermissionRequest !== request) return
        activePermissionRequest = null
        pendingRuntimeApprovedTypes = emptySet()
        runCatching { request.onDecision(grantedTypes) }
        processNextPermissionRequest()
    }

    private fun manifestPermissionFor(type: SitePermissionType): String? = when (type) {
        SitePermissionType.CAMERA -> android.Manifest.permission.CAMERA
        SitePermissionType.MICROPHONE -> android.Manifest.permission.RECORD_AUDIO
        SitePermissionType.LOCATION -> android.Manifest.permission.ACCESS_COARSE_LOCATION
        SitePermissionType.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            android.Manifest.permission.POST_NOTIFICATIONS
        } else {
            null
        }
    }

    fun refreshDefaultBrowserStatus() {
        val app = getApplication<Application>()
        val confirmed = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = app.getSystemService(RoleManager::class.java)
                rm != null && rm.isRoleHeld(RoleManager.ROLE_BROWSER)
            } else {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                val resolved = app.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                resolved?.activityInfo?.packageName == app.packageName
            }
        } catch (_: Exception) {
            false
        }
        _isDefaultBrowser.value = confirmed
    }

    fun openDownload(item: DownloadEntity) {
        val strings = stringsFor(currentPrefs.language)
        when (downloadManager.openDownloadedFile(item)) {
            OpenDownloadResult.OPENED -> Unit
            OpenDownloadResult.NEEDS_INSTALL_PERMISSION -> showToast(strings.installUnknownAppsPrompt)
            OpenDownloadResult.FAILED -> showToast("No app found to open ${item.fileName}")
        }
    }

    fun openDownloadById(downloadId: Long) {
        navigateTo(BrowserDestination.DOWNLOADS)
        viewModelScope.launch {
            val item = withContext(Dispatchers.IO) { repository.getDownload(downloadId) }
            if (item != null && item.status == com.example.storage.DownloadStatus.COMPLETED.name) {
                openDownload(item)
            }
        }
    }

    fun showToast(message: String) {
        _toastMessage.value = message
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun exportBackupToUri(uri: Uri) {
        val strings = stringsFor(currentPrefs.language)
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    val prefs = prefsRepo.preferencesFlow.first()
                    val allBookmarks = repository.getAllBookmarksSnapshot()
                    val tabs = if (prefs.rememberSessionOnClose) {
                        tabManager.exportNormalTabsForPersistence()
                    } else {
                        emptyList()
                    }
                    val closed = if (prefs.rememberSessionOnClose) {
                        tabState.value.closedTabs
                    } else {
                        emptyList()
                    }
                    val json = BrowserBackupManager.serialize(
                        BrowserBackupPayload(
                            preferences = prefs,
                            bookmarks = allBookmarks,
                            savedTabs = tabs,
                            closedTabs = closed
                        )
                    )
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Cannot open output stream")
                    true
                }.getOrDefault(false)
            }
            showToast(if (success) strings.backupExported else strings.backupFailed)
        }
    }

    fun importBackupFromUri(uri: Uri) {
        val strings = stringsFor(currentPrefs.language)
        viewModelScope.launch {
            val payload = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: return@runCatching null
                    BrowserBackupManager.deserialize(raw)
                }.getOrNull()
            }
            if (payload == null) {
                showToast(strings.backupFailed)
                return@launch
            }
            withContext(NonCancellable) {
                prefsRepo.restoreAllPreferences(payload.preferences)
                syncStore.savePrefsSync(payload.preferences)
                payload.bookmarks.forEach { b ->
                    repository.addOrUpdateBookmark(b.title, b.url, b.folderName, b.faviconUrl)
                }
                if (payload.preferences.rememberSessionOnClose &&
                    (payload.savedTabs.isNotEmpty() || payload.closedTabs.isNotEmpty())
                ) {
                    tabManager.restoreNormalTabs(payload.savedTabs, payload.closedTabs)
                    val exported = tabManager.exportNormalTabsForPersistence()
                    repository.replaceSavedTabs(exported)
                    syncStore.saveTabsSync(exported, tabState.value.closedTabs)
                    webViewRegistry.pruneTabStates(tabState.value.normalTabs.map { it.id }.toSet())
                    val active = tabState.value.activeTab
                    if (active != null && active.isKurdSearch) {
                        val q = UrlResolver.extractKurdSearchQuery(active.url)
                        if (q.isNotBlank()) executeKurdSearch(active.id, q, isPrivate = false)
                    }
                }
            }
            val nextStrings = stringsFor(payload.preferences.language)
            showToast(nextStrings.backupImported)
        }
    }

    private suspend fun persistNormalTabs() {
        if (!isSessionRestored) return
        withContext(NonCancellable) {
            if (currentPrefs.rememberSessionOnClose) {
                val exported = tabManager.exportNormalTabsForPersistence()
                val closed = tabState.value.closedTabs
                syncStore.saveTabsSync(exported, closed)
                repository.replaceSavedTabs(exported)
            } else {
                syncStore.saveTabsSync(emptyList(), emptyList())
                repository.replaceSavedTabs(emptyList())
            }
        }
    }

    private fun buildFaviconUrl(url: String?): String? {
        if (url.isNullOrBlank() || !url.startsWith("http")) return null
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val scheme = uri.scheme ?: return null
        val host = uri.host ?: return null
        return "$scheme://$host/favicon.ico"
    }

    override fun onCleared() {
        super.onCleared()
        geminiJobs.values.forEach { it.cancel() }
        geminiJobs.clear()
        activePermissionRequest?.let { runCatching { it.onDecision(emptySet()) } }
        activePermissionRequest = null
        while (permissionQueue.isNotEmpty()) {
            runCatching { permissionQueue.removeFirst().onDecision(emptySet()) }
        }
        _runtimePermissionRequest.value = null
        permissionManager.dismissPrompt()
        completeFileChooser(null)
        closePopupWebView()
        saveSessionSnapshotSync()
        (tabState.value.normalTabs + tabState.value.privateTabs).forEach {
            webViewRegistry.destroyTabWebView(it.id, it.isPrivate, deleteSavedState = false)
        }
    }
}
