package com.example.ui.screens

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.ai.KurdMiniAiState
import com.example.engine.WebViewRegistry
import com.example.localization.LocalBrowserStrings
import com.example.search.KurdImageResult
import com.example.search.KurdNewsResult
import com.example.search.KurdSearchResponse
import com.example.search.KurdSearchResult
import com.example.search.KurdSearchService
import com.example.search.KurdSearchTab
import com.example.search.KurdVideoResult
import com.example.ui.components.KurdLogoMark
import java.net.URLEncoder

data class KurdSearchUiState(
    val query: String = "",
    val activeTab: KurdSearchTab = KurdSearchTab.ALL,
    val isLoading: Boolean = false,
    val isTabLoading: Boolean = false,
    val response: KurdSearchResponse? = null,
    val images: List<KurdImageResult> = emptyList(),
    val imagesLoaded: Boolean = false,
    val videos: List<KurdVideoResult> = emptyList(),
    val videosLoaded: Boolean = false,
    val news: List<KurdNewsResult> = emptyList(),
    val newsLoaded: Boolean = false,
    val miniAiState: KurdMiniAiState = KurdMiniAiState.Idle,
    val miniAiRemembered: Boolean = false
)

@Composable
fun KurdSearchResultsView(
    query: String,
    searchState: KurdSearchUiState,
    isPrivate: Boolean,
    adBlockEnabled: Boolean,
    onSelectSearchTab: (KurdSearchTab) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenInNewTab: (String) -> Unit,
    onDownloadImage: (String) -> Unit,
    onRetry: () -> Unit,
    onRetryMiniAi: () -> Unit,
    onRememberMiniAi: (query: String, answer: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalBrowserStrings.current
    val focusManager = LocalFocusManager.current
    var editableQuery by remember(query) { mutableStateOf(query) }
    var inspectedImage by remember { mutableStateOf<KurdImageResult?>(null) }
    var useLiveWeb by remember(query) { mutableStateOf(false) }
    var userChoseCards by remember(query) { mutableStateOf(false) }
    var aiExpanded by remember(query) { mutableStateOf(true) }

    val activeTab = searchState.activeTab
    val response = searchState.response
    val webResults = response?.webResults.orEmpty()
    val relatedTopics = response?.relatedTopics.orEmpty()
    val instant = response?.instantAnswer
    val displayedImages = if (searchState.images.isNotEmpty()) searchState.images else response?.previewImages.orEmpty()
    val displayedNews = if (searchState.news.isNotEmpty()) searchState.news else response?.previewNews.orEmpty()
    val displayedVideos = searchState.videos
    val showingLoader = searchState.isLoading || searchState.isTabLoading

    val isWebEligibleTab = activeTab == KurdSearchTab.ALL || activeTab == KurdSearchTab.WEB
    val autoLiveWeb = isWebEligibleTab &&
        !searchState.isLoading &&
        response != null &&
        webResults.isEmpty() &&
        !userChoseCards &&
        query.isNotBlank()
    val showLiveWeb = isWebEligibleTab && (useLiveWeb || autoLiveWeb)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        if (showLiveWeb) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 780.dp)
            ) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    KurdSearchHeader(
                        editableQuery = editableQuery,
                        onQueryChange = { editableQuery = it },
                        onSubmit = {
                            focusManager.clearFocus()
                            if (editableQuery.isNotBlank()) onSearchSubmit(editableQuery)
                        },
                        isPrivate = isPrivate,
                        adBlockEnabled = adBlockEnabled,
                        activeTab = activeTab,
                        relatedCount = relatedTopics.size,
                        showLiveWeb = true,
                        onSelectSearchTab = { tab ->
                            if (tab != KurdSearchTab.ALL && tab != KurdSearchTab.WEB) {
                                useLiveWeb = false
                            }
                            onSelectSearchTab(tab)
                        },
                        onToggleLiveWeb = {
                            useLiveWeb = false
                            userChoseCards = true
                        }
                    )
                }
                if (activeTab == KurdSearchTab.ALL && searchState.miniAiState != KurdMiniAiState.Idle) {
                    Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                        KurdMiniAiCard(
                            query = query,
                            aiState = searchState.miniAiState,
                            isPrivate = isPrivate,
                            remembered = searchState.miniAiRemembered,
                            expanded = aiExpanded,
                            onToggleExpanded = { aiExpanded = !aiExpanded },
                            onRetry = onRetryMiniAi,
                            onRemember = { answer -> onRememberMiniAi(query, answer) }
                        )
                    }
                }
                LiveWebSearchView(
                    query = query,
                    isPrivate = isPrivate,
                    onOpenUrl = onOpenUrl,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("kurd_search_live_webview")
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 780.dp)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "kurd_search_header") {
                    Spacer(modifier = Modifier.height(8.dp))
                    KurdSearchHeader(
                        editableQuery = editableQuery,
                        onQueryChange = { editableQuery = it },
                        onSubmit = {
                            focusManager.clearFocus()
                            if (editableQuery.isNotBlank()) onSearchSubmit(editableQuery)
                        },
                        isPrivate = isPrivate,
                        adBlockEnabled = adBlockEnabled,
                        activeTab = activeTab,
                        relatedCount = relatedTopics.size,
                        showLiveWeb = false,
                        onSelectSearchTab = onSelectSearchTab,
                        onToggleLiveWeb = {
                            useLiveWeb = true
                            userChoseCards = false
                        }
                    )
                }

                // KURD Mini AI card (independent of web index loading, collapsible once loaded)
                if (activeTab == KurdSearchTab.ALL && searchState.miniAiState != KurdMiniAiState.Idle) {
                    item(key = "kurd_mini_ai_card") {
                        KurdMiniAiCard(
                            query = query,
                            aiState = searchState.miniAiState,
                            isPrivate = isPrivate,
                            remembered = searchState.miniAiRemembered,
                            expanded = aiExpanded,
                            onToggleExpanded = { aiExpanded = !aiExpanded },
                            onRetry = onRetryMiniAi,
                            onRemember = { answer -> onRememberMiniAi(query, answer) }
                        )
                    }
                }

                // Loading progress / skeleton
                if (showingLoader) {
                    item(key = "kurd_search_loading") {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        repeat(4) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(92.dp)
                                    .padding(bottom = 10.dp)
                            ) {}
                        }
                    }
                }

                // ---------------- ALL TAB (Websites first!) ----------------
                if (!showingLoader && activeTab == KurdSearchTab.ALL) {
                    if (webResults.isNotEmpty()) {
                        item(key = "all_websites_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.kurdSearchWebsitesHeader,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (webResults.size > 4 || response?.ddgWebBlocked == true) {
                                    TextButton(onClick = { onSelectSearchTab(KurdSearchTab.WEB) }) {
                                        Text(strings.seeAll)
                                    }
                                }
                            }
                        }
                        items(
                            items = webResults.take(4),
                            key = { "web_top_${it.url}" }
                        ) { item ->
                            WebResultCard(
                                item = item,
                                onOpen = { onOpenUrl(item.url) },
                                onOpenNewTab = { onOpenInNewTab(item.url) }
                            )
                        }
                        if (response?.ddgWebBlocked == true) {
                            item(key = "all_more_websites_btn") {
                                OutlinedButton(
                                    onClick = {
                                        useLiveWeb = true
                                        userChoseCards = false
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("kurd_search_more_websites_btn")
                                ) {
                                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(strings.kurdSearchMoreWebsites)
                                }
                            }
                        }
                    } else if (response != null) {
                        item(key = "all_websites_empty_prompt") {
                            OutlinedButton(
                                onClick = {
                                    useLiveWeb = true
                                    userChoseCards = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.kurdSearchMoreWebsites)
                            }
                        }
                    }

                    if (instant != null) {
                        item(key = "kurd_search_instant") {
                            InstantAnswerCard(instant = instant, onOpenUrl = onOpenUrl)
                        }
                    }

                    val previewImages = response?.previewImages.orEmpty()
                    if (previewImages.isNotEmpty()) {
                        item(key = "all_images_preview") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = strings.kurdSearchImagesTab,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { onSelectSearchTab(KurdSearchTab.IMAGES) }) {
                                        Text(strings.seeAll)
                                    }
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(previewImages, key = { "prev_img_${it.imageUrl}" }) { img ->
                                        Card(
                                            onClick = { inspectedImage = img },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.size(width = 132.dp, height = 104.dp)
                                        ) {
                                            AsyncImage(
                                                model = img.thumbnailUrl,
                                                contentDescription = img.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val previewNews = response?.previewNews.orEmpty()
                    if (previewNews.isNotEmpty()) {
                        item(key = "all_news_preview_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.kurdSearchNewsTab,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onSelectSearchTab(KurdSearchTab.NEWS) }) {
                                    Text(strings.seeAll)
                                }
                            }
                        }
                        items(previewNews.take(3), key = { "prev_news_${it.url}" }) { article ->
                            NewsResultCard(
                                article = article,
                                onOpen = { onOpenUrl(article.url) },
                                onOpenNewTab = { onOpenInNewTab(article.url) }
                            )
                        }
                    }

                    val remainingWeb = webResults.drop(4)
                    if (remainingWeb.isNotEmpty()) {
                        items(
                            items = remainingWeb,
                            key = { "web_more_${it.url}" }
                        ) { item ->
                            WebResultCard(
                                item = item,
                                onOpen = { onOpenUrl(item.url) },
                                onOpenNewTab = { onOpenInNewTab(item.url) }
                            )
                        }
                    }
                }

                // ---------------- WEBSITES TAB ----------------
                if (!showingLoader && activeTab == KurdSearchTab.WEB) {
                    items(
                        items = webResults,
                        key = { "web_tab_${it.url}" }
                    ) { item ->
                        WebResultCard(
                            item = item,
                            onOpen = { onOpenUrl(item.url) },
                            onOpenNewTab = { onOpenInNewTab(item.url) }
                        )
                    }
                    if (webResults.isNotEmpty()) {
                        item(key = "web_tab_more_live_btn") {
                            OutlinedButton(
                                onClick = {
                                    useLiveWeb = true
                                    userChoseCards = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.kurdSearchMoreWebsites)
                            }
                        }
                    }
                }

            // ---------------- IMAGES TAB ----------------
            if (!showingLoader && activeTab == KurdSearchTab.IMAGES) {
                val imageRows = displayedImages.chunked(2)
                items(
                    items = imageRows,
                    key = { row -> row.joinToString("|") { it.imageUrl } }
                ) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { img ->
                            Card(
                                onClick = { inspectedImage = img },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("kurd_image_result_card")
                            ) {
                                Column {
                                    AsyncImage(
                                        model = img.thumbnailUrl,
                                        contentDescription = img.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1.2f)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    )
                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                        Text(
                                            text = img.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = img.domain,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // ---------------- VIDEOS TAB ----------------
            if (!showingLoader && activeTab == KurdSearchTab.VIDEOS) {
                items(
                    items = displayedVideos,
                    key = { "vid_${it.url}" }
                ) { video ->
                    Card(
                        onClick = { onOpenUrl(video.url) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("kurd_video_result_card")
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                if (video.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = video.thumbnailUrl,
                                        contentDescription = video.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Surface(
                                    color = Color.Black.copy(alpha = 0.68f),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(52.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                                if (video.duration.isNotBlank()) {
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.78f),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = video.duration,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = listOfNotNull(
                                            video.publisher.takeIf { it.isNotBlank() },
                                            video.publishedLabel.takeIf { it.isNotBlank() }
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onOpenInNewTab(video.url) }
                                    ) {
                                        Icon(Icons.Rounded.OpenInNew, contentDescription = strings.openInNewTab, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = video.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (video.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = video.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ---------------- NEWS TAB ----------------
            if (!showingLoader && activeTab == KurdSearchTab.NEWS) {
                items(
                    items = displayedNews,
                    key = { "news_${it.url}" }
                ) { article ->
                    NewsResultCard(
                        article = article,
                        onOpen = { onOpenUrl(article.url) },
                        onOpenNewTab = { onOpenInNewTab(article.url) }
                    )
                }
            }

            // ---------------- TOPICS TAB ----------------
            if (!showingLoader && activeTab == KurdSearchTab.TOPICS) {
                items(
                    items = relatedTopics,
                    key = { "topic_${it.url}" }
                ) { topic ->
                    Card(
                        onClick = { onOpenUrl(topic.url) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = topic.title,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Empty / Error fallback (do not hide when Mini AI is visible)
            val isEmptyForCurrentTab = when (activeTab) {
                KurdSearchTab.ALL -> webResults.isEmpty() && instant == null &&
                    previewImagesCompatEmpty(response) && relatedTopics.isEmpty()
                KurdSearchTab.WEB -> webResults.isEmpty()
                KurdSearchTab.IMAGES -> displayedImages.isEmpty()
                KurdSearchTab.VIDEOS -> displayedVideos.isEmpty()
                KurdSearchTab.NEWS -> displayedNews.isEmpty()
                KurdSearchTab.TOPICS -> relatedTopics.isEmpty()
            }
            if (!showingLoader && isEmptyForCurrentTab) {
                item(key = "kurd_search_empty") {
                    val encodedQ = remember(query) { URLEncoder.encode(query.trim(), "UTF-8") }
                    val fallbackDdgUrl = when (activeTab) {
                        KurdSearchTab.IMAGES -> "https://duckduckgo.com/?q=$encodedQ&ia=images&iax=images"
                        KurdSearchTab.VIDEOS -> "https://duckduckgo.com/?q=$encodedQ&ia=videos&iax=videos"
                        KurdSearchTab.NEWS -> "https://duckduckgo.com/?q=$encodedQ&ia=news&iar=news"
                        else -> "https://duckduckgo.com/?q=$encodedQ"
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = response?.errorMessage ?: strings.kurdSearchNoResults,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = onRetry) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.retry)
                                }
                                Button(onClick = {
                                    if (isWebEligibleTab) {
                                        useLiveWeb = true
                                        userChoseCards = false
                                    } else {
                                        onOpenUrl(fallbackDdgUrl)
                                    }
                                }) {
                                    Text(if (isWebEligibleTab) strings.kurdSearchLiveWeb else strings.kurdSearchOpenOnDdg)
                                }
                            }
                        }
                    }
                }
            }

            // Attribution Footer
            if (!showingLoader && !isEmptyForCurrentTab) {
                item(key = "kurd_search_footer") {
                    val encodedQ = remember(query) { URLEncoder.encode(query.trim(), "UTF-8") }
                    val fallbackDdgUrl = when (activeTab) {
                        KurdSearchTab.IMAGES -> "https://duckduckgo.com/?q=$encodedQ&ia=images&iax=images"
                        KurdSearchTab.VIDEOS -> "https://duckduckgo.com/?q=$encodedQ&ia=videos&iax=videos"
                        KurdSearchTab.NEWS -> "https://duckduckgo.com/?q=$encodedQ&ia=news&iar=news"
                        else -> "https://duckduckgo.com/?q=$encodedQ"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.kurdSearchPoweredNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = strings.kurdSearchOpenOnDdg,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenUrl(fallbackDdgUrl) }
                                .padding(horizontal = 8.dp, vertical = 12.dp)
                        )
                    }
                }
            }
            }
        }
    }

    // Full Image Preview Dialog with Visit Page & Download actions
    inspectedImage?.let { img ->
        AlertDialog(
            onDismissRequest = { inspectedImage = null },
            title = {
                Text(
                    text = img.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AsyncImage(
                        model = img.imageUrl,
                        contentDescription = img.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Text(
                        text = img.domain,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    inspectedImage = null
                    onOpenUrl(img.sourceUrl)
                }) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.visitPage)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    val url = img.imageUrl
                    inspectedImage = null
                    onDownloadImage(url)
                }) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.downloadImage)
                }
            }
        )
    }
}

private fun previewImagesCompatEmpty(response: KurdSearchResponse?): Boolean =
    response == null || (response.previewImages.isEmpty() && response.previewNews.isEmpty())

@Composable
fun NewsResultCard(
    article: KurdNewsResult,
    onOpen: () -> Unit,
    onOpenNewTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalBrowserStrings.current
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("kurd_news_result_card")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = listOfNotNull(
                            article.source.takeIf { it.isNotBlank() },
                            article.publishedLabel.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onOpenNewTab
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = strings.openInNewTab, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = article.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (article.snippet.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = article.snippet,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!article.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = article.imageUrl,
                    contentDescription = article.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
            }
        }
    }
}

@Composable
private fun KurdSearchHeader(
    editableQuery: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    isPrivate: Boolean,
    adBlockEnabled: Boolean,
    activeTab: KurdSearchTab,
    relatedCount: Int,
    showLiveWeb: Boolean,
    onSelectSearchTab: (KurdSearchTab) -> Unit,
    onToggleLiveWeb: () -> Unit
) {
    val strings = LocalBrowserStrings.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KurdLogoMark(size = 28.dp, isPrivate = isPrivate, animateRing = false)
                Text(
                    text = "KURD Search",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (adBlockEnabled) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = strings.kurdSearchBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    BasicTextField(
                        value = editableQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("kurd_search_page_input")
                    )
                    if (editableQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = strings.close, modifier = Modifier.size(18.dp))
                        }
                    }
                    IconButton(
                        onClick = onSubmit,
                        modifier = Modifier.testTag("kurd_search_submit_btn")
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = strings.searchWith,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = activeTab == KurdSearchTab.ALL,
                    onClick = { onSelectSearchTab(KurdSearchTab.ALL) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(strings.kurdSearchAllTab) },
                    modifier = Modifier.testTag("search_tab_all")
                )
                FilterChip(
                    selected = activeTab == KurdSearchTab.WEB,
                    onClick = { onSelectSearchTab(KurdSearchTab.WEB) },
                    leadingIcon = { Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(strings.kurdSearchWebsitesHeader) },
                    modifier = Modifier.testTag("search_tab_web")
                )
                FilterChip(
                    selected = activeTab == KurdSearchTab.IMAGES,
                    onClick = { onSelectSearchTab(KurdSearchTab.IMAGES) },
                    leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(strings.kurdSearchImagesTab) },
                    modifier = Modifier.testTag("search_tab_images")
                )
                FilterChip(
                    selected = activeTab == KurdSearchTab.VIDEOS,
                    onClick = { onSelectSearchTab(KurdSearchTab.VIDEOS) },
                    leadingIcon = { Icon(Icons.Rounded.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(strings.kurdSearchVideosTab) },
                    modifier = Modifier.testTag("search_tab_videos")
                )
                FilterChip(
                    selected = activeTab == KurdSearchTab.NEWS,
                    onClick = { onSelectSearchTab(KurdSearchTab.NEWS) },
                    leadingIcon = { Icon(Icons.Rounded.Article, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(strings.kurdSearchNewsTab) },
                    modifier = Modifier.testTag("search_tab_news")
                )
                if (relatedCount > 0) {
                    FilterChip(
                        selected = activeTab == KurdSearchTab.TOPICS,
                        onClick = { onSelectSearchTab(KurdSearchTab.TOPICS) },
                        label = { Text("${strings.kurdSearchTopicsTab} ($relatedCount)") },
                        modifier = Modifier.testTag("search_tab_topics")
                    )
                }
                if (activeTab == KurdSearchTab.ALL || activeTab == KurdSearchTab.WEB) {
                    FilterChip(
                        selected = showLiveWeb,
                        onClick = onToggleLiveWeb,
                        leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (showLiveWeb) strings.kurdSearchNativeView else strings.kurdSearchLiveWeb) },
                        modifier = Modifier.testTag("search_toggle_live_web")
                    )
                }
            }
        }
    }
}

@Composable
private fun WebResultCard(
    item: KurdSearchResult,
    onOpen: () -> Unit,
    onOpenNewTab: () -> Unit
) {
    val strings = LocalBrowserStrings.current
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("kurd_search_result_card")
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    val badgeChar = item.displayDomain.firstOrNull()?.uppercaseChar()?.toString() ?: "W"
                    Text(
                        text = badgeChar,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    text = item.displayDomain,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onOpenNewTab) {
                    Icon(
                        Icons.Rounded.OpenInNew,
                        contentDescription = strings.openInNewTab,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp)
            )
            if (item.snippet.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun InstantAnswerCard(
    instant: com.example.search.KurdInstantAnswer,
    onOpenUrl: (String) -> Unit
) {
    val strings = LocalBrowserStrings.current
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        ),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("kurd_search_instant_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = strings.kurdSearchInstantAnswer,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                if (instant.abstractSource.isNotBlank()) {
                    Text(
                        text = "• ${instant.abstractSource}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = instant.heading,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    val body = instant.answerText.ifBlank { instant.abstractText }
                    if (body.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                if (!instant.imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = instant.imageUrl,
                        contentDescription = instant.heading,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
            }
            if (instant.abstractUrl.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(onClick = { onOpenUrl(instant.abstractUrl) }) {
                    Text(instant.abstractSource.ifBlank { instant.abstractUrl })
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LiveWebSearchView(
    query: String,
    isPrivate: Boolean,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalBrowserStrings.current
    val targetUrl = remember(query) {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        "https://duckduckgo.com/?q=$encoded&ia=web"
    }
    var retryNonce by remember { mutableStateOf(0) }
    var webViewUnavailable by remember(retryNonce) { mutableStateOf(false) }
    var lastLoadedUrl by remember(retryNonce) { mutableStateOf("") }
    var isLoading by remember(query, retryNonce) { mutableStateOf(true) }

    Box(modifier = modifier) {
        if (webViewUnavailable) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 340.dp)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = strings.webViewUnavailableTitle,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = strings.webViewUnavailableBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(onClick = { retryNonce++ }) {
                    Text(strings.retry)
                }
            }
        } else {
            key(retryNonce) {
                AndroidView(
                    factory = { ctx ->
                        val container = android.widget.FrameLayout(ctx)
                        val webView = WebViewRegistry.createWebViewSafely(ctx)
                        if (webView == null) {
                            isLoading = false
                            webViewUnavailable = true
                            return@AndroidView container
                        }
                        webView.apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = !isPrivate
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                allowFileAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                mediaPlaybackRequiresUserGesture = true
                            }
                            runCatching {
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, !isPrivate)
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val req = request ?: return false
                                    if (!req.isForMainFrame) return false
                                    val raw = req.url?.toString() ?: return false
                                    val scheme = req.url?.scheme?.lowercase() ?: return false
                                    if (scheme != "http" && scheme != "https") return false
                                    val host = req.url?.host?.lowercase().orEmpty()
                                    val isDdg = host == "duckduckgo.com" || host.endsWith(".duckduckgo.com")
                                    if (isDdg && raw.contains("uddg=")) {
                                        onOpenUrl(KurdSearchService.unwrapDuckDuckGoRedirect(raw))
                                        return true
                                    }
                                    if (!isDdg) {
                                        onOpenUrl(raw)
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    isLoading = false
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?
                                ): Boolean {
                                    isLoading = false
                                    webViewUnavailable = true
                                    (view?.parent as? ViewGroup)?.removeView(view)
                                    runCatching { view?.destroy() }
                                    return true
                                }
                            }
                        }
                        container.addView(webView)
                        container
                    },
                    update = { container ->
                        val webView = container.getChildAt(0) as? WebView ?: return@AndroidView
                        if (lastLoadedUrl != targetUrl) {
                            lastLoadedUrl = targetUrl
                            isLoading = true
                            runCatching { webView.loadUrl(targetUrl) }
                        }
                    },
                    onRelease = { container ->
                        val webView = container.getChildAt(0) as? WebView
                        container.removeAllViews()
                        runCatching {
                            webView?.stopLoading()
                            webView?.destroy()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                )
            }
        }
    }
}

@Composable
private fun KurdMiniAiCard(
    query: String,
    aiState: KurdMiniAiState,
    isPrivate: Boolean,
    remembered: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onRetry: () -> Unit,
    onRemember: (String) -> Unit
) {
    val strings = LocalBrowserStrings.current
    val canCollapse = aiState is KurdMiniAiState.Success || aiState is KurdMiniAiState.Error
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("kurd_mini_ai_card")
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canCollapse) { onToggleExpanded() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = strings.kurdMiniAiTitle,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.kurdMiniAiTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = strings.kurdMiniAiSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (aiState is KurdMiniAiState.Success && !isPrivate && expanded) {
                    if (remembered) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = strings.kurdMiniAiRememberedBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onRemember(aiState.text) },
                            modifier = Modifier.testTag("kurd_mini_ai_remember_btn")
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.kurdMiniAiRememberAction, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (canCollapse) {
                    IconButton(onClick = onToggleExpanded) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) strings.close else strings.seeAll,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded || !canCollapse) {
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    when (aiState) {
                        KurdMiniAiState.Idle -> Unit
                        KurdMiniAiState.Loading -> {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = strings.kurdMiniAiThinking,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is KurdMiniAiState.Streaming -> {
                            Text(
                                text = aiState.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .clip(CircleShape)
                            )
                        }
                        is KurdMiniAiState.Success -> {
                            androidx.compose.foundation.text.selection.SelectionContainer {
                                Text(
                                    text = aiState.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("kurd_mini_ai_answer_text")
                                )
                            }
                        }
                        is KurdMiniAiState.Error -> {
                            Text(
                                text = aiState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onRetry,
                                modifier = Modifier.testTag("kurd_mini_ai_retry_btn")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.retry)
                            }
                        }
                    }
                }
            }
        }
    }
}
