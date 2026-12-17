package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.auth.GoogleAuthManager
import com.example.auth.GoogleProfileInfo
import com.example.localization.AppLanguage
import com.example.localization.LocalBrowserStrings
import com.example.search.SearchEngine
import com.example.storage.BrowserPreferences
import com.example.storage.PermissionDecision
import com.example.storage.SitePermissionEntity
import com.example.storage.SitePermissionType
import com.example.ui.components.BrowserIcons
import com.example.ui.theme.LocalBrowserThemeConfig

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: BrowserPreferences,
    authProfile: GoogleProfileInfo?,
    isGoogleWebSignedIn: Boolean,
    isDefaultBrowser: Boolean,
    sitePermissions: List<SitePermissionEntity>,
    onBack: () -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
    onSearchEngineSelected: (String) -> Unit,
    onAdBlockToggled: (Boolean) -> Unit,
    onGeminiSearchToggled: (Boolean) -> Unit,
    onRememberSessionToggled: (Boolean) -> Unit,
    onOpenGoogleWebSignIn: () -> Unit,
    onSignOutGoogleWeb: () -> Unit,
    onDefaultPermissionChanged: (SitePermissionType, PermissionDecision) -> Unit,
    onRevokeSitePermission: (String, String) -> Unit,
    onOpenThemeStudio: () -> Unit,
    onRefreshDefaultBrowser: () -> Unit,
    onRerunSetupWizard: () -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    onShowToast: (String) -> Unit = {}
) {
    BackHandler { onBack() }
    val strings = LocalBrowserStrings.current
    val themeConfig = LocalBrowserThemeConfig.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var authLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { onRefreshDefaultBrowser() }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) onExportBackup(uri) }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportBackup(uri) }

    val hostActivity = remember(context) { context.findHostActivity() }

    fun openAppPermissionSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { onShowToast(strings.actionUnavailable) }
    }

    fun isOsGranted(permission: String): Boolean =
        runCatching { context.checkSelfPermission(permission) }.getOrDefault(PackageManager.PERMISSION_DENIED) ==
            PackageManager.PERMISSION_GRANTED

    var hasCameraOsPermission by remember { mutableStateOf(isOsGranted(Manifest.permission.CAMERA)) }
    var hasMicOsPermission by remember { mutableStateOf(isOsGranted(Manifest.permission.RECORD_AUDIO)) }
    var pendingPermRationaleBefore by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var openSettingsIfSuppressed by remember { mutableStateOf(false) }

    val devicePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraOsPermission = isOsGranted(Manifest.permission.CAMERA)
        hasMicOsPermission = isOsGranted(Manifest.permission.RECORD_AUDIO)
        val rationaleBefore = pendingPermRationaleBefore
        val shouldOpenSettings = openSettingsIfSuppressed
        pendingPermRationaleBefore = emptyMap()
        openSettingsIfSuppressed = false
        val deniedPerms = results.keys.filter { !isOsGranted(it) }
        if (deniedPerms.isNotEmpty() && hostActivity != null) {
            val suppressed = deniedPerms.all { perm ->
                rationaleBefore[perm] != true &&
                    !ActivityCompat.shouldShowRequestPermissionRationale(hostActivity, perm)
            }
            if (suppressed) {
                onShowToast(strings.permissionDeniedInAndroid)
                if (shouldOpenSettings) openAppPermissionSettings()
            }
        }
    }

    fun requestOsPermissions(permissions: List<String>, redirectToSettingsIfSuppressed: Boolean) {
        if (permissions.isEmpty()) return
        pendingPermRationaleBefore = permissions.associateWith { perm ->
            hostActivity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, perm) } ?: false
        }
        openSettingsIfSuppressed = redirectToSettingsIfSuppressed
        runCatching { devicePermissionLauncher.launch(permissions.toTypedArray()) }
            .onFailure {
                pendingPermRationaleBefore = emptyMap()
                openSettingsIfSuppressed = false
                onShowToast(strings.permissionDeniedInAndroid)
                if (redirectToSettingsIfSuppressed) openAppPermissionSettings()
            }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshDefaultBrowser()
                hasCameraOsPermission = isOsGranted(Manifest.permission.CAMERA)
                hasMicOsPermission = isOsGranted(Manifest.permission.RECORD_AUDIO)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(strings.settings) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_btn")) {
                        Icon(BrowserIcons.back(themeConfig.iconStyle), contentDescription = strings.back)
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Google Account (Optional)
            SettingsCard(title = strings.accountSection) {
                if (authProfile != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!authProfile.photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = authProfile.photoUrl,
                                contentDescription = authProfile.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(44.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(authProfile.displayName, fontWeight = FontWeight.Bold)
                            if (authProfile.email.isNotBlank()) {
                                Text(authProfile.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        OutlinedButton(onClick = {
                            GoogleAuthManager.signOut(context, scope)
                        }) {
                            Text(strings.signOut)
                        }
                    }
                } else {
                    Text(strings.notSignedIn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            authLoading = true
                            authError = null
                            GoogleAuthManager.signInWithGoogle(
                                context = context,
                                scope = scope,
                                onSuccess = { authLoading = false },
                                onCancelled = { authLoading = false },
                                onError = { msg ->
                                    authLoading = false
                                    authError = msg
                                }
                            )
                        },
                        enabled = !authLoading,
                        modifier = Modifier.testTag("settings_google_signin")
                    ) {
                        if (authLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(strings.signInWithGoogle)
                        }
                    }
                }
                if (!authError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(authError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isGoogleWebSignedIn) Icons.Rounded.CheckCircle else Icons.Rounded.Language,
                        contentDescription = null,
                        tint = if (isGoogleWebSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isGoogleWebSignedIn) strings.googleWebSignedIn else strings.googleWebNotSignedIn,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isGoogleWebSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = strings.googleWebSignInNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isGoogleWebSignedIn) {
                        OutlinedButton(
                            onClick = onOpenGoogleWebSignIn,
                            modifier = Modifier.testTag("settings_google_web_manage")
                        ) {
                            Text(strings.googleWebManage)
                        }
                        TextButton(
                            onClick = onSignOutGoogleWeb,
                            modifier = Modifier.testTag("settings_google_web_signout")
                        ) {
                            Text(strings.googleWebSignOut)
                        }
                    } else if (!authError.isNullOrBlank()) {
                        Button(
                            onClick = onOpenGoogleWebSignIn,
                            modifier = Modifier.testTag("settings_google_web_signin")
                        ) {
                            Text(strings.googleWebSignIn)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onOpenGoogleWebSignIn,
                            modifier = Modifier.testTag("settings_google_web_signin")
                        ) {
                            Text(strings.googleWebSignIn)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(strings.localOnlyNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // Language (English / Sorani Kurdish)
            SettingsCard(title = strings.language) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = preferences.language == lang,
                            onClick = { onLanguageSelected(lang) },
                            leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(lang.nativeName) },
                            modifier = Modifier.testTag("settings_lang_${lang.code}")
                        )
                    }
                }
            }

            // Search Engine
            SettingsCard(title = strings.searchEngine) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchEngine.entries.forEach { engine ->
                        val label = if (engine == SearchEngine.KURD_SEARCH) {
                            "${engine.displayName} (DuckDuckGo)"
                        } else {
                            engine.displayName
                        }
                        FilterChip(
                            selected = preferences.searchEngineId == engine.id,
                            onClick = { onSearchEngineSelected(engine.id) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // Gemini Search Answers
            SettingsCard(title = strings.geminiSearchToggleTitle) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.geminiSearchToggleBody, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = preferences.geminiSearchEnabled,
                        onCheckedChange = onGeminiSearchToggled,
                        modifier = Modifier.testTag("settings_gemini_search_switch")
                    )
                }
            }

            // Theme Studio Shortcut
            SettingsCard(title = strings.themeStudio) {
                Button(onClick = onOpenThemeStudio, modifier = Modifier.testTag("settings_open_theme_studio")) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("${strings.themeStudio}: ${preferences.activeTheme.name}")
                }
            }

            // Ad-Free & Built-in Ad Blocker
            SettingsCard(title = strings.adBlockTitle) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.adBlockDescription, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = preferences.adBlockEnabled,
                        onCheckedChange = onAdBlockToggled,
                        modifier = Modifier.testTag("settings_adblock_switch")
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(strings.adBlockLimitation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // Remember Session on Close
            SettingsCard(title = strings.rememberSessionTitle) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.rememberSessionBody, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = preferences.rememberSessionOnClose,
                        onCheckedChange = onRememberSessionToggled,
                        modifier = Modifier.testTag("settings_remember_session_switch")
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = strings.backupNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                exportBackupLauncher.launch("kurd-browser-backup.json")
                            }.onFailure {
                                onShowToast(strings.filePickerUnavailable)
                            }
                        },
                        modifier = Modifier.testTag("settings_export_backup_btn")
                    ) {
                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.backupExport)
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }.onFailure {
                                onShowToast(strings.filePickerUnavailable)
                            }
                        },
                        modifier = Modifier.testTag("settings_import_backup_btn")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.backupImport)
                    }
                }
            }

            // Permission Manager
            SettingsCard(title = strings.permissions) {
                Text(strings.defaultPermissions, style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                val defaults = listOf(
                    SitePermissionType.CAMERA to preferences.defaultCameraPermission,
                    SitePermissionType.MICROPHONE to preferences.defaultMicPermission,
                    SitePermissionType.LOCATION to preferences.defaultLocationPermission,
                    SitePermissionType.NOTIFICATIONS to preferences.defaultNotificationPermission
                )
                defaults.forEach { (type, currentDecision) ->
                    val label = when (type) {
                        SitePermissionType.CAMERA -> strings.permissionCamera
                        SitePermissionType.MICROPHONE -> strings.permissionMicrophone
                        SitePermissionType.LOCATION -> strings.permissionLocation
                        SitePermissionType.NOTIFICATIONS -> strings.permissionNotifications
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            PermissionDecision.entries.forEach { decision ->
                                val dLabel = when (decision) {
                                    PermissionDecision.ALLOW -> strings.permissionAllow
                                    PermissionDecision.ASK -> strings.permissionAsk
                                    PermissionDecision.BLOCK -> strings.permissionBlock
                                }
                                FilterChip(
                                    selected = currentDecision == decision,
                                    onClick = {
                                        onDefaultPermissionChanged(type, decision)
                                        if (decision == PermissionDecision.ALLOW) {
                                            val osPerm = when (type) {
                                                SitePermissionType.CAMERA -> Manifest.permission.CAMERA
                                                SitePermissionType.MICROPHONE -> Manifest.permission.RECORD_AUDIO
                                                SitePermissionType.LOCATION -> Manifest.permission.ACCESS_COARSE_LOCATION
                                                SitePermissionType.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                    Manifest.permission.POST_NOTIFICATIONS
                                                } else {
                                                    null
                                                }
                                            }
                                            if (osPerm != null && !isOsGranted(osPerm)) {
                                                requestOsPermissions(listOf(osPerm), redirectToSettingsIfSuppressed = false)
                                            }
                                        }
                                    },
                                    label = { Text(dLabel, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(10.dp))
                Text(strings.androidPermissionsTitle, style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${strings.permissionCamera}: ${if (hasCameraOsPermission) strings.androidPermissionGranted else strings.androidPermissionDenied} • " +
                        "${strings.permissionMicrophone}: ${if (hasMicOsPermission) strings.androidPermissionGranted else strings.androidPermissionDenied}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasCameraOsPermission && hasMicOsPermission) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!hasCameraOsPermission || !hasMicOsPermission) {
                        Button(
                            onClick = {
                                val missing = buildList {
                                    if (!hasCameraOsPermission) add(Manifest.permission.CAMERA)
                                    if (!hasMicOsPermission) add(Manifest.permission.RECORD_AUDIO)
                                }
                                requestOsPermissions(missing, redirectToSettingsIfSuppressed = true)
                            },
                            modifier = Modifier.testTag("settings_grant_media_permissions_btn")
                        ) {
                            Text(strings.grantPermissions)
                        }
                    }
                    OutlinedButton(
                        onClick = ::openAppPermissionSettings,
                        modifier = Modifier.testTag("settings_open_app_settings_btn")
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.openAppSettings)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(strings.sitePermissions, style = MaterialTheme.typography.labelLarge)
                if (sitePermissions.isEmpty()) {
                    Text(strings.noSitePermissions, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    sitePermissions.forEach { perm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(perm.origin, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text("${perm.permissionType} • ${perm.decision}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onRevokeSitePermission(perm.origin, perm.permissionType) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.revoke)
                            }
                        }
                    }
                }
            }

            // Default Browser
            SettingsCard(title = strings.defaultBrowser) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isDefaultBrowser) strings.defaultBrowserConfirmed else strings.defaultBrowserNotSet,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val rm = runCatching { context.getSystemService(RoleManager::class.java) }.getOrNull()
                        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                            val launched = runCatching {
                                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                            }.isSuccess
                            if (launched) return@OutlinedButton
                        }
                    }
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                    }.onFailure {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_SETTINGS))
                        }.onFailure {
                            onShowToast(strings.actionUnavailable)
                        }
                    }
                }) {
                    Text(strings.openSystemSettings)
                }
            }

            // Privacy Pledge, Version & Setup Wizard
            SettingsCard(title = strings.privacyNoticeTitle) {
                Text(strings.aboutLimitations, style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(6.dp))
                Text(strings.privateModeLimitation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "${strings.appName} • ${strings.appVersionLabel} ${BuildConfig.VERSION_NAME} (Android 9+)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("settings_app_version")
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onRerunSetupWizard) {
                    Text(strings.runSetupWizard)
                }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}
