package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.localization.LocalBrowserStrings
import com.example.tabs.BrowserTab
import com.example.tabs.TabManagerState
import com.example.theme.TabAppearanceStyle
import com.example.ui.components.BrowserIcons
import com.example.ui.theme.LocalBrowserThemeConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabManagerScreen(
    tabState: TabManagerState,
    onBack: () -> Unit,
    onSwitchSession: (Boolean) -> Unit,
    onSelectTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseAll: (Boolean) -> Unit,
    onRestoreTab: () -> Unit,
    onDuplicateTab: (String) -> Unit,
    onMoveTab: (String, Int) -> Unit,
    onAssignGroup: (String, String?) -> Unit
) {
    BackHandler { onBack() }
    val strings = LocalBrowserStrings.current
    val themeConfig = LocalBrowserThemeConfig.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf<String?>(null) }
    var groupEditTab by remember { mutableStateOf<BrowserTab?>(null) }
    var groupInput by remember { mutableStateOf("") }

    val sessionTabs = tabState.currentSessionTabs
    val groups = remember(sessionTabs) {
        sessionTabs.mapNotNull { it.groupName }.distinct().sorted()
    }
    val filteredTabs = remember(sessionTabs, searchQuery, selectedGroup) {
        sessionTabs.filter { tab ->
            val matchesQuery = searchQuery.isBlank() ||
                tab.title.contains(searchQuery, ignoreCase = true) ||
                tab.url.contains(searchQuery, ignoreCase = true)
            val matchesGroup = selectedGroup == null || tab.groupName == selectedGroup
            matchesQuery && matchesGroup
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(strings.tabs) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("tabs_back_btn")) {
                        Icon(BrowserIcons.back(themeConfig.iconStyle), contentDescription = strings.back)
                    }
                },
                actions = {
                    if (!tabState.activeSessionIsPrivate && tabState.closedTabs.isNotEmpty()) {
                        IconButton(onClick = onRestoreTab, modifier = Modifier.testTag("tabs_restore_btn")) {
                            Icon(Icons.Rounded.Restore, contentDescription = strings.restoreTab)
                        }
                    }
                    IconButton(
                        onClick = { onCloseAll(tabState.activeSessionIsPrivate) },
                        modifier = Modifier.testTag("tabs_close_all_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = strings.closeAllTabs)
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onNewTab(tabState.activeSessionIsPrivate) },
                modifier = Modifier.testTag("tabs_new_fab")
            ) {
                Icon(
                    imageVector = if (tabState.activeSessionIsPrivate) Icons.Rounded.VisibilityOff else Icons.Rounded.Add,
                    contentDescription = if (tabState.activeSessionIsPrivate) strings.newPrivateTab else strings.newTab
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !tabState.activeSessionIsPrivate,
                    onClick = { onSwitchSession(false) },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    modifier = Modifier.testTag("tabs_normal_segment")
                ) {
                    Text("${strings.normalTabs} (${tabState.normalTabCount})")
                }
                SegmentedButton(
                    selected = tabState.activeSessionIsPrivate,
                    onClick = { onSwitchSession(true) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    modifier = Modifier.testTag("tabs_private_segment")
                ) {
                    Text("${strings.privateTabs} (${tabState.privateTabCount})")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(strings.searchTabs) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tabs_search_input")
            )

            AnimatedVisibility(visible = groups.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedGroup == null,
                        onClick = { selectedGroup = null },
                        label = { Text(strings.allGroups) }
                    )
                    groups.forEach { group ->
                        FilterChip(
                            selected = selectedGroup == group,
                            onClick = { selectedGroup = if (selectedGroup == group) null else group },
                            label = { Text(group) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                contentPadding = PaddingValues(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredTabs, key = { it.id }) { tab ->
                    val isActive = tab.id == tabState.activeTabId
                    val cornerRadius = when (themeConfig.tabStyle) {
                        TabAppearanceStyle.PILL -> 28.dp
                        TabAppearanceStyle.CARDS -> 16.dp
                        TabAppearanceStyle.COMPACT -> 10.dp
                    }
                    Card(
                        onClick = { onSelectTab(tab.id) },
                        shape = RoundedCornerShape(cornerRadius),
                        border = if (isActive) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        colors = CardDefaults.cardColors(
                            containerColor = if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tab_card_${tab.id}")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (tab.faviconBitmap != null) {
                                    Image(
                                        bitmap = tab.faviconBitmap.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (tab.isPrivate) Icons.Rounded.VisibilityOff else Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tab.title.ifBlank { if (tab.isHome) strings.homepage else tab.url },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (tab.isHome) strings.appName else tab.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onCloseTab(tab.id) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = strings.close)
                                }
                            }

                            if (themeConfig.tabStyle == TabAppearanceStyle.CARDS && tab.previewBitmap != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Image(
                                    bitmap = tab.previewBitmap.asImageBitmap(),
                                    contentDescription = tab.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(104.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            }

                            if (tab.isSuspended || tab.groupName != null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    tab.groupName?.let { g ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = g,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    if (tab.isSuspended) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "Suspended",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            val sessionIdx = sessionTabs.indexOfFirst { it.id == tab.id }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                IconButton(
                                    onClick = { onMoveTab(tab.id, -1) },
                                    enabled = sessionIdx > 0
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = strings.moveUp, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onMoveTab(tab.id, 1) },
                                    enabled = sessionIdx in 0 until sessionTabs.lastIndex
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = strings.moveDown, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = {
                                    groupEditTab = tab
                                    groupInput = tab.groupName.orEmpty()
                                }) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = strings.addGroup, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDuplicateTab(tab.id) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = strings.duplicateTab, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    groupEditTab?.let { target ->
        AlertDialog(
            onDismissRequest = { groupEditTab = null },
            title = { Text(strings.addGroup) },
            text = {
                OutlinedTextField(
                    value = groupInput,
                    onValueChange = { groupInput = it },
                    label = { Text(strings.groupName) },
                    singleLine = true,
                    trailingIcon = {
                        if (groupInput.isNotEmpty()) {
                            IconButton(onClick = { groupInput = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = strings.close, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onAssignGroup(target.id, groupInput)
                    groupEditTab = null
                }) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    groupEditTab = null
                }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}
