package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.LocalBrowserStrings
import com.example.theme.BrowserIconStyle
import com.example.theme.BrowserThemeConfig
import com.example.theme.HomepageBackground
import com.example.theme.TabAppearanceStyle
import com.example.theme.ThemePreset
import com.example.theme.ToolbarPosition
import com.example.ui.components.BrowserIcons
import com.example.ui.theme.buildColorScheme
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThemeStudioScreen(
    activeTheme: BrowserThemeConfig,
    savedThemes: List<BrowserThemeConfig>,
    onSelectTheme: (String) -> Unit,
    onUpdateOrSaveTheme: (BrowserThemeConfig, Boolean) -> Unit,
    onDeleteTheme: (String) -> Unit,
    onResetDefault: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val strings = LocalBrowserStrings.current
    var draft by remember(activeTheme) { mutableStateOf(activeTheme) }
    var showNameDialog by remember { mutableStateOf(false) }
    var nameDialogModeRename by remember { mutableStateOf(false) }
    var themeNameInput by remember { mutableStateOf("") }

    val previewScheme = buildColorScheme(draft, isSystemInDarkTheme(), isPrivateMode = false)

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(strings.themeStudio) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("theme_studio_back")) {
                        Icon(BrowserIcons.back(draft.iconStyle), contentDescription = strings.back)
                    }
                },
                actions = {
                    IconButton(onClick = onResetDefault, modifier = Modifier.testTag("theme_reset_btn")) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = strings.resetDefault)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Live Browser Preview
            Text(strings.livePreview, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Surface(
                color = previewScheme.background,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, previewScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    val barContent = @Composable {
                        Surface(
                            color = previewScheme.surface,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(BrowserIcons.home(draft.iconStyle), contentDescription = null, tint = previewScheme.primary, modifier = Modifier.size(18.dp))
                                Text(
                                    "kurdbrowser.org",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = previewScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(BrowserIcons.refresh(draft.iconStyle), contentDescription = null, tint = previewScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (draft.toolbarPosition == ToolbarPosition.TOP) {
                        barContent()
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val tabRadius = when (draft.tabStyle) {
                            TabAppearanceStyle.PILL -> 20.dp
                            TabAppearanceStyle.CARDS -> 12.dp
                            TabAppearanceStyle.COMPACT -> 6.dp
                        }
                        Surface(
                            color = previewScheme.primaryContainer,
                            shape = RoundedCornerShape(tabRadius),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                "KURD Home",
                                style = MaterialTheme.typography.labelMedium,
                                color = previewScheme.onPrimaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Surface(
                            color = previewScheme.surfaceVariant,
                            shape = RoundedCornerShape(tabRadius),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                "Wikipedia",
                                style = MaterialTheme.typography.labelMedium,
                                color = previewScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (draft.toolbarPosition == ToolbarPosition.BOTTOM) {
                        Spacer(modifier = Modifier.height(10.dp))
                        barContent()
                    }
                }
            }

            // Saved Themes
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(strings.savedThemes, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = {
                        nameDialogModeRename = false
                        themeNameInput = "${draft.name} Custom"
                        showNameDialog = true
                    },
                    modifier = Modifier.testTag("theme_save_new_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.saveNewTheme)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                savedThemes.forEach { theme ->
                    val selected = theme.id == activeTheme.id
                    Card(
                        onClick = {
                            onSelectTheme(theme.id)
                            draft = theme
                        },
                        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                start = 12.dp,
                                end = if (theme.isBuiltIn) 12.dp else 4.dp,
                                top = if (theme.isBuiltIn) 10.dp else 2.dp,
                                bottom = if (theme.isBuiltIn) 10.dp else 2.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color(theme.accentColorHex))
                            )
                            Text(theme.name, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                            if (!theme.isBuiltIn) {
                                IconButton(
                                    onClick = {
                                        nameDialogModeRename = true
                                        themeNameInput = theme.name
                                        draft = theme
                                        showNameDialog = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = strings.rename, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteTheme(theme.id) }
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = strings.delete, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Preset
            Text(strings.themePreset, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemePreset.entries.forEach { preset ->
                    val label = when (preset) {
                        ThemePreset.SYSTEM -> strings.presetSystem
                        ThemePreset.LIGHT -> strings.presetLight
                        ThemePreset.DARK -> strings.presetDark
                        ThemePreset.MIDNIGHT -> strings.presetMidnight
                        ThemePreset.PURPLE -> strings.presetPurple
                    }
                    FilterChip(
                        selected = draft.preset == preset,
                        onClick = {
                            val updated = draft.copy(preset = preset)
                            draft = updated
                            onUpdateOrSaveTheme(updated, true)
                        },
                        label = { Text(label) }
                    )
                }
            }

            // Accent Color
            Text(strings.accentColor, style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                BrowserThemeConfig.AccentSwatches.forEach { hex ->
                    val selected = draft.accentColorHex == hex
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable {
                                val updated = draft.copy(accentColorHex = hex)
                                draft = updated
                                onUpdateOrSaveTheme(updated, true)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Homepage Background
            Text(strings.homepageBackground, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HomepageBackground.entries.forEach { bg ->
                    val label = when (bg) {
                        HomepageBackground.DEFAULT_GRADIENT -> strings.bgDefault
                        HomepageBackground.ZAGROS_DAWN -> strings.bgZagros
                        HomepageBackground.COSMIC_AURORA -> strings.bgAurora
                        HomepageBackground.SOLID_MINIMAL -> strings.bgMinimal
                    }
                    FilterChip(
                        selected = draft.background == bg,
                        onClick = {
                            val updated = draft.copy(background = bg)
                            draft = updated
                            onUpdateOrSaveTheme(updated, true)
                        },
                        label = { Text(label) }
                    )
                }
            }

            // Toolbar Placement
            Text(strings.toolbarPosition, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = draft.toolbarPosition == ToolbarPosition.TOP,
                    onClick = {
                        val updated = draft.copy(toolbarPosition = ToolbarPosition.TOP)
                        draft = updated
                        onUpdateOrSaveTheme(updated, true)
                    },
                    label = { Text(strings.toolbarTop) }
                )
                FilterChip(
                    selected = draft.toolbarPosition == ToolbarPosition.BOTTOM,
                    onClick = {
                        val updated = draft.copy(toolbarPosition = ToolbarPosition.BOTTOM)
                        draft = updated
                        onUpdateOrSaveTheme(updated, true)
                    },
                    label = { Text(strings.toolbarBottom) }
                )
            }

            // Tab Appearance
            Text(strings.tabAppearance, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TabAppearanceStyle.entries.forEach { style ->
                    FilterChip(
                        selected = draft.tabStyle == style,
                        onClick = {
                            val updated = draft.copy(tabStyle = style)
                            draft = updated
                            onUpdateOrSaveTheme(updated, true)
                        },
                        label = { Text(style.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            // Icon Style
            Text(strings.iconStyle, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BrowserIconStyle.entries.forEach { iconStyle ->
                    FilterChip(
                        selected = draft.iconStyle == iconStyle,
                        onClick = {
                            val updated = draft.copy(iconStyle = iconStyle)
                            draft = updated
                            onUpdateOrSaveTheme(updated, true)
                        },
                        label = { Text(iconStyle.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
        }
    }

    if (showNameDialog) {
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = { Text(if (nameDialogModeRename) strings.rename else strings.saveNewTheme) },
            text = {
                OutlinedTextField(
                    value = themeNameInput,
                    onValueChange = { themeNameInput = it },
                    label = { Text(strings.themeName) },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = themeNameInput.trim().ifBlank { "Custom Theme" }
                    val updated = if (nameDialogModeRename) {
                        draft.copy(name = clean)
                    } else {
                        draft.copy(id = "custom_${UUID.randomUUID()}", name = clean, isBuiltIn = false)
                    }
                    draft = updated
                    onUpdateOrSaveTheme(updated, true)
                    showNameDialog = false
                }) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}
