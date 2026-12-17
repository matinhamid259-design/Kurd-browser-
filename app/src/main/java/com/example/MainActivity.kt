package com.example

import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.configureAppCheck
import com.example.downloads.RealDownloadManager
import com.example.localization.LocalBrowserStrings
import com.example.localization.stringsFor
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.BrowserScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SetupWizardScreen
import com.example.ui.screens.TabManagerScreen
import com.example.ui.screens.ThemeStudioScreen
import com.example.ui.theme.KurdBrowserTheme
import com.example.ui.theme.LocalReducedMotion

class MainActivity : ComponentActivity() {
    private val viewModel: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            KurdBrowserRoot(viewModel = viewModel)
        }
    }

    override fun onPause() {
        viewModel.saveSessionSnapshotSync()
        super.onPause()
    }

    override fun onStop() {
        viewModel.saveSessionSnapshotSync()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(RealDownloadManager.EXTRA_OPEN_DOWNLOADS, false) == true) {
            val downloadId = intent.getLongExtra(RealDownloadManager.EXTRA_OPEN_DOWNLOAD_ID, -1L)
            intent.removeExtra(RealDownloadManager.EXTRA_OPEN_DOWNLOADS)
            if (downloadId > 0L) {
                viewModel.openDownloadById(downloadId)
            } else {
                viewModel.navigateTo(BrowserDestination.DOWNLOADS)
            }
            return
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            val url = intent.dataString ?: return
            if (url.startsWith("http://", ignoreCase = true) ||
                url.startsWith("https://", ignoreCase = true)
            ) {
                viewModel.openUrlInNewTab(url, isPrivate = false, switchToTab = true)
            }
        }
    }
}

@Composable
fun KurdBrowserRoot(viewModel: BrowserViewModel) {
    val loadedPreferences by viewModel.preferencesState.collectAsStateWithLifecycle()
    val isInitialized by viewModel.isInitialized.collectAsStateWithLifecycle()
    val preferences = loadedPreferences
    if (preferences == null || !isInitialized) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(com.example.ui.theme.KurdDeepNavy)
        )
        return
    }
    val kurdSearchStates by viewModel.kurdSearchStates.collectAsStateWithLifecycle()
    val footballNews by viewModel.footballNews.collectAsStateWithLifecycle()
    val isFootballLoading by viewModel.isFootballLoading.collectAsStateWithLifecycle()
    val tabState by viewModel.tabState.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val bookmarkFolders by viewModel.bookmarkFolders.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val recentSites by viewModel.recentSites.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val sitePermissions by viewModel.sitePermissions.collectAsStateWithLifecycle()
    val authProfile by viewModel.authProfile.collectAsStateWithLifecycle()
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val externalAppPrompt by viewModel.externalAppPrompt.collectAsStateWithLifecycle()
    val fileChooserRequest by viewModel.fileChooserRequest.collectAsStateWithLifecycle()
    val longPressLink by viewModel.longPressLink.collectAsStateWithLifecycle()
    val sitePermissionPrompt by viewModel.permissionManager.pendingPrompt.collectAsStateWithLifecycle()
    val runtimePermissions by viewModel.runtimePermissionNeeded.collectAsStateWithLifecycle()
    val isDefaultBrowser by viewModel.isDefaultBrowser.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val fullscreenVideoView by viewModel.fullscreenVideoView.collectAsStateWithLifecycle()
    val popupWebView by viewModel.popupWebView.collectAsStateWithLifecycle()
    val popupHost by viewModel.popupHost.collectAsStateWithLifecycle()
    val isGoogleWebSignedIn by viewModel.isGoogleWebSignedIn.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    val activeTabId = tabState.activeTab?.id
    DisposableEffect(lifecycleOwner, activeTabId) {
        val observer = LifecycleEventObserver { _, event ->
            val id = activeTabId
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (id != null) viewModel.webViewRegistry.pauseTab(id)
                    viewModel.saveSessionSnapshot()
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.saveSessionSnapshot()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (id != null) viewModel.webViewRegistry.resumeTab(id)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.completeFileChooser(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { resultMap ->
        viewModel.resolveRuntimePermissions(resultMap.values.all { it })
    }

    LaunchedEffect(fileChooserRequest) {
        val req = fileChooserRequest ?: return@LaunchedEffect
        runCatching {
            fileChooserLauncher.launch(req.acceptTypes)
        }.onFailure {
            viewModel.completeFileChooser(null)
            viewModel.showToast(stringsFor(preferences.language).filePickerUnavailable)
        }
    }

    LaunchedEffect(runtimePermissions) {
        if (runtimePermissions.isNotEmpty()) {
            runCatching {
                runtimePermissionLauncher.launch(runtimePermissions.toTypedArray())
            }.onFailure {
                viewModel.resolveRuntimePermissions(false)
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val isPrivateActive = tabState.activeSessionIsPrivate &&
        preferences.setupCompleted &&
        destination == BrowserDestination.BROWSER

    KurdBrowserTheme(
        themeConfig = preferences.activeTheme,
        language = preferences.language,
        isPrivateMode = isPrivateActive
    ) {
        val reducedMotion = LocalReducedMotion.current
        Box(modifier = Modifier.fillMaxSize()) {
            if (!preferences.setupCompleted) {
                SetupWizardScreen(
                    preferences = preferences,
                    authProfile = authProfile,
                    isDefaultBrowser = isDefaultBrowser,
                    onLanguageSelected = viewModel::setLanguage,
                    onSearchEngineSelected = viewModel::setSearchEngine,
                    onRefreshDefaultBrowser = viewModel::refreshDefaultBrowserStatus,
                    onOpenGoogleWebSignIn = {
                        viewModel.setSetupCompleted(true)
                        viewModel.openGoogleWebSignIn()
                    },
                    onFinishSetup = { viewModel.setSetupCompleted(true) }
                )
            } else {
                val activeUrl = tabState.activeTab?.url.orEmpty()
                val isCurrentBookmarked = bookmarks.any { it.url == activeUrl }

                AnimatedContent(
                    targetState = destination,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn() togetherWith fadeOut()
                        } else {
                            fadeIn() togetherWith fadeOut()
                        }
                    },
                    label = "browser_nav"
                ) { currentDest ->
                    when (currentDest) {
                        BrowserDestination.BROWSER -> BrowserScreen(
                            preferences = preferences,
                            tabState = tabState,
                            kurdSearchStates = kurdSearchStates,
                            footballNews = footballNews,
                            isFootballLoading = isFootballLoading,
                            isCurrentBookmarked = isCurrentBookmarked,
                            recentSites = recentSites,
                            quickShortcuts = viewModel.quickShortcuts,
                            suggestions = suggestions,
                            webViewRegistry = viewModel.webViewRegistry,
                            externalAppPrompt = externalAppPrompt,
                            longPressLink = longPressLink,
                            sitePermissionPrompt = sitePermissionPrompt,
                            onNavigateInput = viewModel::navigateInput,
                            onSelectSearchTab = viewModel::selectKurdSearchTab,
                            onSubmitKurdSearch = viewModel::submitKurdSearchQuery,
                            onRetryKurdSearch = viewModel::retryKurdSearch,
                            onRefreshFootball = viewModel::refreshFootballNews,
                            onSuggestionsQuery = viewModel::updateSuggestions,
                            onClearSuggestions = viewModel::clearSuggestions,
                            onGoHome = viewModel::goHome,
                            onGoBack = viewModel::goBack,
                            onGoForward = viewModel::goForward,
                            onReloadOrStop = viewModel::reloadOrStop,
                            onToggleDesktopMode = viewModel::toggleDesktopMode,
                            onToggleBookmark = { viewModel.toggleCurrentBookmark() },
                            onOpenNewTab = viewModel::openUrlInNewTab,
                            onSelectTab = viewModel::selectTab,
                            onCloseTab = viewModel::closeTab,
                            onNavigateTo = viewModel::navigateTo,
                            onDismissExternalPrompt = viewModel::dismissExternalAppPrompt,
                            onConfirmExternalPrompt = { viewModel.confirmExternalApp(viewModel.getApplication()) },
                            onDismissLongPressLink = viewModel::dismissLongPressLink,
                            onDownloadUrl = { url -> viewModel.downloadManager.enqueueDownload(url) },
                            onShowToast = viewModel::showToast
                        )

                        BrowserDestination.TABS -> TabManagerScreen(
                            tabState = tabState,
                            onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) },
                            onSwitchSession = { viewModel.tabManager.switchSession(it) },
                            onSelectTab = viewModel::selectTab,
                            onNewTab = { isPriv ->
                                viewModel.openUrlInNewTab("kurd://home", isPrivate = isPriv, switchToTab = true)
                            },
                            onCloseTab = viewModel::closeTab,
                            onCloseAll = viewModel::closeAllTabs,
                            onRestoreTab = viewModel::restoreLastClosedTab,
                            onDuplicateTab = viewModel::duplicateTab,
                            onMoveTab = viewModel::moveTab,
                            onAssignGroup = viewModel::assignTabGroup
                        )

                        BrowserDestination.BOOKMARKS -> BookmarksScreen(
                            bookmarks = bookmarks,
                            folders = bookmarkFolders,
                            onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) },
                            onOpenUrl = { url ->
                                viewModel.openUrlInNewTab(url, isPrivate = tabState.activeSessionIsPrivate, switchToTab = true)
                            },
                            onSaveBookmark = viewModel::saveBookmark,
                            onUpdateBookmark = viewModel::updateBookmark,
                            onDeleteBookmark = viewModel::deleteBookmark
                        )

                        BrowserDestination.HISTORY -> HistoryScreen(
                            history = history,
                            recordHistory = preferences.recordHistory,
                            onToggleRecordHistory = viewModel::setRecordHistory,
                            onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) },
                            onOpenUrl = { url ->
                                viewModel.openUrlInNewTab(url, isPrivate = tabState.activeSessionIsPrivate, switchToTab = true)
                            },
                            onDeleteSelected = viewModel::deleteHistoryItems,
                            onClearAll = viewModel::clearAllHistory
                        )

                        BrowserDestination.DOWNLOADS -> DownloadsScreen(
                            downloads = downloads,
                            onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) },
                            onPause = viewModel.downloadManager::pauseDownload,
                            onResume = viewModel.downloadManager::resumeDownload,
                            onCancel = viewModel.downloadManager::cancelDownload,
                            onOpen = viewModel::openDownload,
                            onDelete = viewModel.downloadManager::deleteDownloadRecord
                        )

                        BrowserDestination.THEME_STUDIO -> ThemeStudioScreen(
                            activeTheme = preferences.activeTheme,
                            savedThemes = preferences.savedThemes,
                            onSelectTheme = viewModel::selectTheme,
                            onUpdateOrSaveTheme = viewModel::updateOrSaveTheme,
                            onDeleteTheme = viewModel::deleteTheme,
                            onResetDefault = viewModel::resetThemesToDefault,
                            onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) }
                        )

                        BrowserDestination.SETTINGS -> SettingsScreen(
                            preferences = preferences,
                            authProfile = authProfile,
                            isGoogleWebSignedIn = isGoogleWebSignedIn,
                            isDefaultBrowser = isDefaultBrowser,
                            sitePermissions = sitePermissions,
                            onBack = { viewModel.navigateTo(BrowserDestination.BROWSER) },
                            onLanguageSelected = viewModel::setLanguage,
                            onSearchEngineSelected = viewModel::setSearchEngine,
                            onAdBlockToggled = viewModel::setAdBlockEnabled,
                            onRememberSessionToggled = viewModel::setRememberSessionOnClose,
                            onOpenGoogleWebSignIn = viewModel::openGoogleWebSignIn,
                            onSignOutGoogleWeb = viewModel::signOutGoogleWeb,
                            onDefaultPermissionChanged = viewModel::setDefaultPermission,
                            onRevokeSitePermission = viewModel::revokeSitePermission,
                            onOpenThemeStudio = { viewModel.navigateTo(BrowserDestination.THEME_STUDIO) },
                            onRefreshDefaultBrowser = viewModel::refreshDefaultBrowserStatus,
                            onRerunSetupWizard = { viewModel.setSetupCompleted(false) },
                            onExportBackup = viewModel::exportBackupToUri,
                            onImportBackup = viewModel::importBackupFromUri,
                            onShowToast = viewModel::showToast
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
            )

            fullscreenVideoView?.let { customView ->
                BackHandler {
                    viewModel.exitFullscreenVideo()
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            android.widget.FrameLayout(ctx)
                        },
                        update = { container ->
                            if (customView.parent !== container) {
                                (customView.parent as? ViewGroup)?.removeView(customView)
                                container.removeAllViews()
                                container.addView(
                                    customView,
                                    ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        },
                        onRelease = { container ->
                            container.removeAllViews()
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            popupWebView?.let { popup ->
                val strings = LocalBrowserStrings.current
                BackHandler {
                    if (runCatching { popup.canGoBack() }.getOrDefault(false)) {
                        runCatching { popup.goBack() }
                    } else {
                        viewModel.closePopupWebView()
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .imePadding()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = popupHost.ifBlank { strings.signInPopupTitle },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.closePopupWebView() },
                                modifier = Modifier.testTag("popup_webview_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = strings.close
                                )
                            }
                        }
                        HorizontalDivider()
                        AndroidView(
                            factory = { ctx -> android.widget.FrameLayout(ctx) },
                            update = { container ->
                                (popup.context as? android.content.MutableContextWrapper)?.baseContext = container.context
                                if (popup.parent !== container) {
                                    (popup.parent as? ViewGroup)?.removeView(popup)
                                    container.removeAllViews()
                                    container.addView(
                                        popup,
                                        ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                    )
                                    runCatching {
                                        popup.onResume()
                                        popup.resumeTimers()
                                    }
                                }
                            },
                            onRelease = { container ->
                                container.removeAllViews()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
