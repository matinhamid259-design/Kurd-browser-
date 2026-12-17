package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.BrowserDestination
import com.example.PendingExternalAppPrompt
import com.example.QuickShortcut
import com.example.ai.GeminiAnswerUiState
import com.example.ai.isVisible
import com.example.engine.LinkContextAction
import com.example.engine.WebViewRegistry
import com.example.localization.LocalBrowserStrings
import com.example.permissions.PendingSitePermissionPrompt
import com.example.search.KurdNewsResult
import com.example.search.KurdSearchTab
import com.example.search.SearchEngine
import com.example.search.SearchSuggestion
import com.example.search.UrlResolver
import com.example.storage.BrowserPreferences
import com.example.storage.HistoryEntity
import com.example.storage.SitePermissionType
import com.example.tabs.TabManagerState
import com.example.theme.ToolbarPosition
import com.example.ui.components.BrowserIcons
import com.example.ui.components.GeminiAnswerCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalBrowserThemeConfig

@Composable
fun BrowserScreen(
    preferences: BrowserPreferences,
    tabState: TabManagerState,
    kurdSearchStates: Map<String, KurdSearchUiState>,
    geminiStates: Map<String, GeminiAnswerUiState>,
    footballNews: List<KurdNewsResult>,
    isFootballLoading: Boolean,
    isCurrentBookmarked: Boolean,
    recentSites: List<HistoryEntity>,
    quickShortcuts: List<QuickShortcut>,
    suggestions: List<SearchSuggestion>,
    webViewRegistry: WebViewRegistry,
    externalAppPrompt: PendingExternalAppPrompt?,
    longPressLink: LinkContextAction?,
    sitePermissionPrompt: PendingSitePermissionPrompt?,
    onNavigateInput: (String) -> Unit,
    onSelectSearchTab: (KurdSearchTab) -> Unit,
    onSubmitKurdSearch: (String) -> Unit,
    onRetryKurdSearch: () -> Unit,
    onRetryGemini: (String) -> Unit,
    onDismissGemini: (String) -> Unit,
    onRefreshFootball: () -> Unit,
    onSuggestionsQuery: (String) -> Unit,
    onClearSuggestions: () -> Unit,
    onGoHome: () -> Unit,
    onGoBack: () -> Boolean,
    onGoForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenNewTab: (url: String, isPrivate: Boolean, switchToTab: Boolean) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNavigateTo: (BrowserDestination) -> Unit,
    onDismissExternalPrompt: () -> Unit,
    onConfirmExternalPrompt: () -> Unit,
    onDismissLongPressLink: () -> Unit,
    onDownloadUrl: (String) -> Unit,
    onShowToast: (String) -> Unit,
    onVoiceSearchClick: () -> Unit = {}
) {
    val strings = LocalBrowserStrings.current
    val themeConfig = LocalBrowserThemeConfig.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val activeTab = tabState.activeTab
    val isPrivate = activeTab?.isPrivate ?: tabState.activeSessionIsPrivate

    var isEditingUrl by remember { mutableStateOf(false) }
    var addressText by remember(activeTab?.id, activeTab?.url) {
        mutableStateOf(
            when {
                activeTab == null || activeTab.isHome -> ""
                activeTab.isKurdSearch -> UrlResolver.extractKurdSearchQuery(activeTab.url)
                else -> activeTab.url
            }
        )
    }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    val urlFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isEditingUrl) {
        if (isEditingUrl) {
            runCatching { urlFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(activeTab?.id) {
        isEditingUrl = false
        showFindBar = false
        onClearSuggestions()
    }

    BackHandler(enabled = isEditingUrl || showFindBar || (activeTab != null && !activeTab.isHome)) {
        when {
            isEditingUrl -> {
                isEditingUrl = false
                onClearSuggestions()
                focusManager.clearFocus()
            }
            showFindBar -> {
                showFindBar = false
                activeTab?.let { webViewRegistry.clearFindInPage(it.id) }
            }
            else -> {
                onGoBack()
            }
        }
    }

    val searchEngine = SearchEngine.fromId(preferences.searchEngineId)

    val exitUrlEditing = {
        isEditingUrl = false
        onClearSuggestions()
        focusManager.clearFocus()
    }

    val submitUrlEditing = {
        val query = addressText
        isEditingUrl = false
        onClearSuggestions()
        focusManager.clearFocus()
        onNavigateInput(query)
    }

    val copyGeminiAnswer: (String) -> Unit = { answer ->
        val copied = runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("gemini_answer", answer))
            cm != null
        }.getOrDefault(false)
        onShowToast(if (copied) strings.geminiCopied else strings.actionUnavailable)
    }

    val toolbarBar = @Composable { isTop: Boolean ->
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isTop) {
                        Modifier.statusBarsPadding()
                    } else {
                        Modifier
                            .navigationBarsPadding()
                            .imePadding()
                    }
                )
        ) {
            Column {
                if (!isTop && activeTab != null && activeTab.isLoading) {
                    LinearProgressIndicator(
                        progress = { (activeTab.progress / 100f).coerceIn(0.05f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(2.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    if (isEditingUrl) {
                        IconButton(
                            onClick = exitUrlEditing,
                            modifier = Modifier.testTag("address_edit_back_btn")
                        ) {
                            Icon(BrowserIcons.back(themeConfig.iconStyle), contentDescription = strings.back)
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .padding(end = 4.dp)
                                .testTag("address_bar_box")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = 14.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BasicTextField(
                                    value = addressText,
                                    onValueChange = {
                                        addressText = it
                                        onSuggestionsQuery(it)
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontFamily = JetBrainsMonoFamily
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = { submitUrlEditing() }),
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(urlFocusRequester)
                                        .testTag("address_text_input"),
                                    decorationBox = { innerTextField ->
                                        if (addressText.isEmpty()) {
                                            Text(
                                                text = strings.searchOrEnterUrl,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        innerTextField()
                                    }
                                )
                                if (addressText.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            addressText = ""
                                            onClearSuggestions()
                                        },
                                        modifier = Modifier.testTag("address_clear_btn")
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = strings.close,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = submitUrlEditing,
                                        modifier = Modifier.testTag("address_go_btn")
                                    ) {
                                        Icon(
                                            Icons.Rounded.Search,
                                            contentDescription = strings.searchWith,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            exitUrlEditing()
                                            onVoiceSearchClick()
                                        },
                                        modifier = Modifier.testTag("omnibox_voice_search_btn")
                                    ) {
                                        Icon(
                                            Icons.Rounded.Mic,
                                            contentDescription = strings.voiceSearch,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        IconButton(
                            onClick = { onGoBack() },
                            enabled = activeTab != null && !activeTab.isHome,
                            modifier = Modifier.testTag("nav_back_btn")
                        ) {
                            Icon(BrowserIcons.back(themeConfig.iconStyle), contentDescription = strings.back)
                        }

                        IconButton(
                            onClick = onGoHome,
                            modifier = Modifier.testTag("nav_home_btn")
                        ) {
                            Icon(BrowserIcons.home(themeConfig.iconStyle), contentDescription = strings.homepage)
                        }

                        // Omnibox
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable {
                                    addressText = when {
                                        activeTab == null || activeTab.isHome -> ""
                                        activeTab.isKurdSearch -> UrlResolver.extractKurdSearchQuery(activeTab.url)
                                        else -> activeTab.url
                                    }
                                    isEditingUrl = true
                                }
                                .testTag("address_bar_box")
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                val showAdBadge = maxWidth >= 132.dp
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = when {
                                            isPrivate -> Icons.Rounded.VisibilityOff
                                            activeTab?.url?.startsWith("https://") == true -> Icons.Rounded.Lock
                                            else -> Icons.Rounded.Search
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            activeTab == null || activeTab.isHome -> strings.searchOrEnterUrl
                                            else -> activeTab.title.ifBlank { activeTab.url }
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (activeTab == null || activeTab.isHome) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (showAdBadge && activeTab != null && !activeTab.isHome && activeTab.blockedAdsCount > 0) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(12.dp))
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text("${activeTab.blockedAdsCount}", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (activeTab != null && !activeTab.isHome) {
                            IconButton(
                                onClick = onReloadOrStop,
                                modifier = Modifier.testTag("nav_reload_btn")
                            ) {
                                Icon(
                                    imageVector = if (activeTab.isLoading) Icons.Rounded.Close else BrowserIcons.refresh(themeConfig.iconStyle),
                                    contentDescription = if (activeTab.isLoading) strings.stop else strings.reload
                                )
                            }
                        }

                        // Tab switcher counter pill (48dp touch target)
                        val tabCount = if (isPrivate) tabState.privateTabCount else tabState.normalTabCount
                        IconButton(
                            onClick = { onNavigateTo(BrowserDestination.TABS) },
                            modifier = Modifier
                                .semantics { contentDescription = "${strings.tabs} ($tabCount)" }
                                .testTag("tab_counter_btn")
                        ) {
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurface),
                                color = if (isPrivate) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = tabCount.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.testTag("browser_menu_btn")
                            ) {
                                Icon(BrowserIcons.more(themeConfig.iconStyle), contentDescription = strings.settings)
                            }

                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.newTab) },
                                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenNewTab("kurd://home", false, true)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.newPrivateTab) },
                                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenNewTab("kurd://home", true, true)
                                }
                            )
                            if (activeTab != null && !activeTab.isHome && !activeTab.isKurdSearch) {
                                DropdownMenuItem(
                                    text = { Text(if (isCurrentBookmarked) strings.removeBookmark else strings.addBookmark) },
                                    leadingIcon = { Icon(BrowserIcons.bookmark(themeConfig.iconStyle, isCurrentBookmarked), contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onToggleBookmark()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(strings.forward) },
                                    leadingIcon = { Icon(BrowserIcons.forward(themeConfig.iconStyle), contentDescription = null) },
                                    enabled = activeTab.canGoForward,
                                    onClick = {
                                        showOverflowMenu = false
                                        onGoForward()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (activeTab.desktopMode) strings.mobileSite else strings.desktopSite) },
                                    leadingIcon = {
                                        Icon(
                                            if (activeTab.desktopMode) Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onToggleDesktopMode()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(strings.findOnPage) },
                                    leadingIcon = { Icon(Icons.Rounded.FindInPage, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showFindBar = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(strings.share) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, activeTab.title)
                                            putExtra(Intent.EXTRA_TEXT, activeTab.url)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(shareIntent, strings.share))
                                        }.onFailure {
                                            onShowToast(strings.actionUnavailable)
                                        }
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(strings.bookmarks) },
                                leadingIcon = { Icon(Icons.Rounded.Bookmarks, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onNavigateTo(BrowserDestination.BOOKMARKS)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.history) },
                                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onNavigateTo(BrowserDestination.HISTORY)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.downloads) },
                                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onNavigateTo(BrowserDestination.DOWNLOADS)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.themeStudio) },
                                leadingIcon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onNavigateTo(BrowserDestination.THEME_STUDIO)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.settings) },
                                leadingIcon = { Icon(BrowserIcons.settings(themeConfig.iconStyle), contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onNavigateTo(BrowserDestination.SETTINGS)
                                }
                            )
                            }
                        }
                    }
                }

                if (isTop && activeTab != null && activeTab.isLoading) {
                    LinearProgressIndicator(
                        progress = { (activeTab.progress / 100f).coerceIn(0.05f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(2.dp)
                    )
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (themeConfig.toolbarPosition == ToolbarPosition.TOP) {
                toolbarBar(true)
            }
        },
        bottomBar = {
            if (themeConfig.toolbarPosition == ToolbarPosition.BOTTOM) {
                toolbarBar(false)
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(
                    if (themeConfig.toolbarPosition == ToolbarPosition.BOTTOM) {
                        Modifier.statusBarsPadding()
                    } else {
                        Modifier.navigationBarsPadding()
                    }
                )
        ) {
            val isWideLayout = maxWidth >= 700.dp

            Column(modifier = Modifier.fillMaxSize()) {
                // Wide / Tablet / Foldable desktop-like tab strip
                if (isWideLayout) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabState.currentSessionTabs.forEach { tab ->
                                val selected = tab.id == tabState.activeTabId
                                Surface(
                                    onClick = { onSelectTab(tab.id) },
                                    color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.width(204.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 10.dp, end = 0.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (tab.faviconBitmap != null) {
                                            Image(
                                                bitmap = tab.faviconBitmap.asImageBitmap(),
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        } else {
                                            Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(14.dp))
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = tab.title.ifBlank { if (tab.isHome) strings.homepage else tab.url },
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { onCloseTab(tab.id) }
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = strings.close, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onOpenNewTab("kurd://home", isPrivate, true) }
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = strings.newTab, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Find in page bar
                AnimatedVisibility(visible = showFindBar && activeTab != null && !activeTab.isHome) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicTextField(
                                value = findQuery,
                                onValueChange = {
                                    findQuery = it
                                    activeTab?.let { tab -> webViewRegistry.findInPage(tab.id, it) }
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (findQuery.isEmpty()) {
                                        Text(strings.findOnPage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    inner()
                                }
                            )
                            IconButton(onClick = { activeTab?.let { webViewRegistry.findNext(it.id, false) } }) {
                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = strings.previous)
                            }
                            IconButton(onClick = { activeTab?.let { webViewRegistry.findNext(it.id, true) } }) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = strings.next)
                            }
                            IconButton(onClick = {
                                showFindBar = false
                                findQuery = ""
                                activeTab?.let { webViewRegistry.clearFindInPage(it.id) }
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = strings.close)
                            }
                        }
                    }
                }

                // Main Content Area: Homepage, KURD Search SERP, or Real WebView
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        activeTab == null || activeTab.isHome -> {
                            HomepageView(
                                isPrivate = isPrivate,
                                adBlockEnabled = preferences.adBlockEnabled,
                                searchEngine = searchEngine,
                                shortcuts = quickShortcuts,
                                recentSites = recentSites,
                                footballNews = footballNews,
                                isFootballLoading = isFootballLoading,
                                onSearchBarClick = {
                                    addressText = ""
                                    isEditingUrl = true
                                },
                                onOpenUrl = { url -> onNavigateInput(url) },
                                onOpenInNewTab = { url -> onOpenNewTab(url, isPrivate, true) },
                                onRefreshFootball = onRefreshFootball,
                                onVoiceSearchClick = onVoiceSearchClick
                            )
                        }
                        activeTab.isKurdSearch -> {
                            val searchQuery = UrlResolver.extractKurdSearchQuery(activeTab.url)
                            val searchState = kurdSearchStates[activeTab.id] ?: KurdSearchUiState(
                                query = searchQuery,
                                isLoading = activeTab.isLoading
                            )
                            val activeGeminiState = geminiStates[activeTab.id]
                            KurdSearchResultsView(
                                query = searchQuery,
                                searchState = searchState,
                                geminiState = activeGeminiState,
                                isPrivate = activeTab.isPrivate,
                                adBlockEnabled = preferences.adBlockEnabled,
                                onSelectSearchTab = onSelectSearchTab,
                                onSearchSubmit = onSubmitKurdSearch,
                                onOpenUrl = { url -> onNavigateInput(url) },
                                onOpenInNewTab = { url -> onOpenNewTab(url, activeTab.isPrivate, true) },
                                onDownloadImage = onDownloadUrl,
                                onRetry = onRetryKurdSearch,
                                onRetryGemini = { onRetryGemini(activeTab.id) },
                                onDismissGemini = { onDismissGemini(activeTab.id) },
                                onCopyGemini = copyGeminiAnswer
                            )
                        }
                        else -> {
                            val activeGeminiState = geminiStates[activeTab.id]
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (activeGeminiState != null && activeGeminiState.isVisible) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        GeminiAnswerCard(
                                            state = activeGeminiState,
                                            isCompactOverlay = true,
                                            onRetry = { onRetryGemini(activeTab.id) },
                                            onDismiss = { onDismissGemini(activeTab.id) },
                                            onCopy = copyGeminiAnswer,
                                            modifier = Modifier.widthIn(max = 780.dp)
                                        )
                                    }
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    key(activeTab.id) {
                                var webViewRetryNonce by remember { mutableStateOf(0) }
                                val initialWebView = remember(activeTab.id, activeTab.isPrivate, webViewRetryNonce) {
                                    webViewRegistry.getOrCreateWebView(
                                        tabId = activeTab.id,
                                        isPrivate = activeTab.isPrivate,
                                        desktopMode = activeTab.desktopMode,
                                        hostContext = context
                                    )
                                }
                                if (initialWebView == null) {
                                    WebViewUnavailableView(
                                        title = strings.webViewUnavailableTitle,
                                        body = strings.webViewUnavailableBody,
                                        retryLabel = strings.retry,
                                        updateLabel = strings.webViewUpdateAction,
                                        onRetry = { webViewRetryNonce++ },
                                        onUpdateWebView = {
                                            val marketIntent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("market://details?id=com.google.android.webview")
                                            )
                                            val playWebIntent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.webview")
                                            )
                                            runCatching { context.startActivity(marketIntent) }
                                                .onFailure {
                                                    runCatching { context.startActivity(playWebIntent) }
                                                        .onFailure { onShowToast(strings.actionUnavailable) }
                                                }
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    AndroidView(
                                        factory = { ctx ->
                                            android.widget.FrameLayout(ctx)
                                        },
                                        update = { container ->
                                            val wv = webViewRegistry.getOrCreateWebView(
                                                tabId = activeTab.id,
                                                isPrivate = activeTab.isPrivate,
                                                desktopMode = activeTab.desktopMode,
                                                hostContext = container.context
                                            ) ?: return@AndroidView
                                            if (wv.parent !== container) {
                                                (wv.parent as? ViewGroup)?.removeView(wv)
                                                container.removeAllViews()
                                                container.addView(wv)
                                                runCatching {
                                                    wv.onResume()
                                                    wv.resumeTimers()
                                                }
                                            }
                                            webViewRegistry.ensureUrlLoaded(
                                                tabId = activeTab.id,
                                                url = activeTab.url,
                                                isPrivate = activeTab.isPrivate,
                                                webView = wv
                                            )
                                        },
                                        onRelease = { container ->
                                            container.removeAllViews()
                                            webViewRegistry.detachHostContext(activeTab.id)
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                                }
                            }
                        }
                    }

                    // Search suggestions overlay when editing URL
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isEditingUrl && suggestions.isNotEmpty(),
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(
                            if (themeConfig.toolbarPosition == ToolbarPosition.TOP) Alignment.TopCenter else Alignment.BottomCenter
                        )
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 8.dp,
                            shadowElevation = 6.dp,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                suggestions.forEach { item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                isEditingUrl = false
                                                onClearSuggestions()
                                                focusManager.clearFocus()
                                                onNavigateInput(item.url ?: item.text)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (item.isHistoryOrBookmark) Icons.Rounded.History else Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            item.url?.let {
                                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Long-press link menu
    longPressLink?.let { action ->
        AlertDialog(
            onDismissRequest = onDismissLongPressLink,
            title = { Text(action.url, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall) },
            text = {
                Column {
                    TextButton(onClick = {
                        onDismissLongPressLink()
                        onOpenNewTab(action.url, isPrivate, true)
                    }) { Text(strings.openInNewTab) }
                    TextButton(onClick = {
                        onDismissLongPressLink()
                        onOpenNewTab(action.url, isPrivate, false)
                    }) { Text(strings.openInBackgroundTab) }
                    TextButton(onClick = {
                        onDismissLongPressLink()
                        onOpenNewTab(action.url, true, true)
                    }) { Text(strings.openInPrivateTab) }
                    TextButton(onClick = {
                        val copied = runCatching {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("url", action.url))
                            cm != null
                        }.getOrDefault(false)
                        onDismissLongPressLink()
                        onShowToast(if (copied) strings.linkCopied else strings.actionUnavailable)
                    }) { Text(strings.copyLink) }
                    TextButton(onClick = {
                        onDismissLongPressLink()
                        onDownloadUrl(action.url)
                    }) { Text(strings.downloadLink) }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissLongPressLink) { Text(strings.close) }
            }
        )
    }

    // External app confirmation dialog
    externalAppPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = onDismissExternalPrompt,
            title = { Text(strings.externalAppPromptTitle) },
            text = {
                Column {
                    Text(strings.externalAppPromptMessage)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(prompt.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            },
            confirmButton = {
                Button(onClick = onConfirmExternalPrompt) { Text(strings.openExternalApp) }
            },
            dismissButton = {
                TextButton(onClick = onDismissExternalPrompt) { Text(strings.stayInBrowser) }
            }
        )
    }

    // Website permission prompt
    sitePermissionPrompt?.let { prompt ->
        var rememberChoice by remember(prompt) { mutableStateOf(true) }
        val permLabels = prompt.requestedTypes.joinToString(", ") {
            when (it) {
                SitePermissionType.CAMERA -> strings.permissionCamera
                SitePermissionType.MICROPHONE -> strings.permissionMicrophone
                SitePermissionType.LOCATION -> strings.permissionLocation
                SitePermissionType.NOTIFICATIONS -> strings.permissionNotifications
            }
        }
        AlertDialog(
            onDismissRequest = { prompt.onResolve(false, false) },
            title = { Text(strings.sitePermissionDialogTitle) },
            text = {
                Column {
                    Text("${prompt.origin} ${strings.sitePermissionDialogBody} $permLabels")
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { rememberChoice = !rememberChoice }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = rememberChoice, onCheckedChange = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.save, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { prompt.onResolve(true, rememberChoice) }) {
                    Text(strings.permissionAllow)
                }
            },
            dismissButton = {
                TextButton(onClick = { prompt.onResolve(false, rememberChoice) }) {
                    Text(strings.permissionBlock)
                }
            }
        )
    }
}

@Composable
private fun WebViewUnavailableView(
    title: String,
    body: String,
    retryLabel: String,
    updateLabel: String,
    onRetry: () -> Unit,
    onUpdateWebView: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Public,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onUpdateWebView,
                    modifier = Modifier.testTag("webview_update_btn")
                ) {
                    Text(updateLabel)
                }
                Button(
                    onClick = onRetry,
                    modifier = Modifier.testTag("webview_retry_btn")
                ) {
                    Text(retryLabel)
                }
            }
        }
    }
}
