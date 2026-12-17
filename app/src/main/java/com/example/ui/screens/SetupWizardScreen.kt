package com.example.ui.screens

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.auth.GoogleAuthManager
import com.example.auth.GoogleProfileInfo
import com.example.localization.AppLanguage
import com.example.localization.LocalBrowserStrings
import com.example.search.SearchEngine
import com.example.storage.BrowserPreferences
import com.example.ui.components.KurdLogoMark
import com.example.ui.theme.LocalReducedMotion

@Composable
fun SetupWizardScreen(
    preferences: BrowserPreferences,
    authProfile: GoogleProfileInfo?,
    isDefaultBrowser: Boolean,
    onLanguageSelected: (AppLanguage) -> Unit,
    onSearchEngineSelected: (String) -> Unit,
    onRefreshDefaultBrowser: () -> Unit,
    onOpenGoogleWebSignIn: () -> Unit,
    onFinishSetup: () -> Unit
) {
    val strings = LocalBrowserStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    val totalSteps = 7

    var notificationGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }
    var notificationDeclined by rememberSaveable { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationGranted = granted
        notificationDeclined = !granted
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRefreshDefaultBrowser()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshDefaultBrowser()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var authLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 580.dp)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LinearProgressIndicator(
                progress = { (step + 1) / totalSteps.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "${step + 1} / $totalSteps",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center)
                )
                if (step < totalSteps - 1) {
                    TextButton(
                        onClick = onFinishSetup,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .testTag("wizard_skip_all_button")
                    ) {
                        Text(strings.skipSetup)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn() togetherWith fadeOut()
                        } else {
                            (fadeIn() + slideInHorizontally { it / 6 }) togetherWith
                                (fadeOut() + slideOutHorizontally { -it / 6 })
                        }
                    },
                    label = "wizard_step"
                ) { currentStep ->
                    when (currentStep) {
                        0 -> WizardWelcomeStep(
                            title = strings.setupWelcomeTitle,
                            subtitle = strings.setupWelcomeSubtitle
                        )
                        1 -> WizardLanguageStep(
                            title = strings.setupLanguageTitle,
                            selected = preferences.language,
                            onSelect = onLanguageSelected
                        )
                        2 -> WizardSearchStep(
                            title = strings.setupSearchTitle,
                            selectedId = preferences.searchEngineId,
                            onSelect = onSearchEngineSelected
                        )
                        3 -> WizardNotificationStep(
                            title = strings.setupNotificationTitle,
                            body = strings.setupNotificationBody,
                            granted = notificationGranted,
                            declined = notificationDeclined,
                            grantLabel = strings.setupNotificationGrant,
                            grantedLabel = strings.setupNotificationGranted,
                            declinedNote = strings.setupNotificationDeniedNote,
                            onRequestPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    runCatching {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }.onFailure {
                                        notificationDeclined = true
                                    }
                                } else {
                                    notificationGranted = true
                                }
                            }
                        )
                        4 -> WizardDefaultBrowserStep(
                            title = strings.setupDefaultBrowserTitle,
                            body = strings.setupDefaultBrowserBody,
                            isDefault = isDefaultBrowser,
                            confirmedText = strings.defaultBrowserConfirmed,
                            notSetText = strings.defaultBrowserNotSet,
                            buttonLabel = strings.openSystemSettings,
                            onOpenSettings = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    val rm = runCatching { context.getSystemService(RoleManager::class.java) }.getOrNull()
                                    if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                                        val launched = runCatching {
                                            roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                                        }.isSuccess
                                        if (launched) return@WizardDefaultBrowserStep
                                    }
                                }
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                    }
                                }
                            }
                        )
                        5 -> WizardGoogleSignInStep(
                            title = strings.setupGoogleTitle,
                            body = strings.setupGoogleBody,
                            localNotice = strings.localOnlyNotice,
                            profile = authProfile,
                            isLoading = authLoading,
                            errorMessage = authError,
                            signInLabel = strings.signInWithGoogle,
                            webSignInLabel = strings.googleWebSignIn,
                            webSignInNote = strings.googleWebSignInNote,
                            skipLabel = strings.skipForNow,
                            signedInAsLabel = strings.signedInAs,
                            onSignIn = {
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
                            onWebSignIn = onOpenGoogleWebSignIn,
                            onSkip = { step = 6 }
                        )
                        else -> WizardFinishStep(
                            title = strings.setupFinishTitle,
                            body = strings.setupFinishBody,
                            adFreePledge = strings.aboutLimitations
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step -= 1 },
                        modifier = Modifier.testTag("wizard_back_button")
                    ) {
                        Text(strings.previous)
                    }
                } else {
                    Spacer(modifier = Modifier.size(1.dp))
                }

                if (step < totalSteps - 1) {
                    Button(
                        onClick = { step += 1 },
                        modifier = Modifier.testTag("wizard_next_button")
                    ) {
                        Text(strings.next)
                    }
                } else {
                    Button(
                        onClick = onFinishSetup,
                        modifier = Modifier.testTag("wizard_finish_button")
                    ) {
                        Text(strings.finishAndBrowse)
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardWelcomeStep(title: String, subtitle: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(vertical = 24.dp)
    ) {
        KurdLogoMark(size = 104.dp, animateRing = true)
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun WizardLanguageStep(
    title: String,
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Icon(
            imageVector = Icons.Rounded.Language,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))
        AppLanguage.entries.forEach { lang ->
            val active = lang == selected
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .clickable { onSelect(lang) }
                    .testTag("wizard_lang_${lang.code}"),
                border = if (active) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                colors = CardDefaults.cardColors(
                    containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = active, onClick = { onSelect(lang) })
                    Column(modifier = Modifier.padding(start = 8.dp)) {
                        Text(lang.nativeName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(lang.displayName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardSearchStep(
    title: String,
    selectedId: String,
    onSelect: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(14.dp))
        SearchEngine.entries.forEach { engine ->
            val active = engine.id == selectedId
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clickable { onSelect(engine.id) }
                    .testTag("wizard_engine_${engine.id}"),
                border = if (active) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                colors = CardDefaults.cardColors(
                    containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = active, onClick = { onSelect(engine.id) })
                    Text(
                        text = if (engine == SearchEngine.KURD_SEARCH) {
                            "${engine.displayName} • DuckDuckGo (Default)"
                        } else {
                            engine.displayName
                        },
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WizardNotificationStep(
    title: String,
    body: String,
    granted: Boolean,
    declined: Boolean,
    grantLabel: String,
    grantedLabel: String,
    declinedNote: String,
    onRequestPermission: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Icon(
            imageVector = Icons.Rounded.NotificationsActive,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(10.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(20.dp))
        if (granted) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(grantedLabel, modifier = Modifier.padding(start = 8.dp), fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            Button(onClick = onRequestPermission, modifier = Modifier.testTag("wizard_request_notifications")) {
                Text(grantLabel)
            }
            if (declined) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(declinedNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun WizardDefaultBrowserStep(
    title: String,
    body: String,
    isDefault: Boolean,
    confirmedText: String,
    notSetText: String,
    buttonLabel: String,
    onOpenSettings: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Icon(
            imageVector = Icons.Rounded.OpenInBrowser,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(10.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(18.dp))
        Surface(
            color = if (isDefault) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                text = if (isDefault) confirmedText else notSetText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(14.dp),
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        OutlinedButton(onClick = onOpenSettings, modifier = Modifier.testTag("wizard_default_browser_btn")) {
            Text(buttonLabel)
        }
    }
}

@Composable
private fun WizardGoogleSignInStep(
    title: String,
    body: String,
    localNotice: String,
    profile: GoogleProfileInfo?,
    isLoading: Boolean,
    errorMessage: String?,
    signInLabel: String,
    webSignInLabel: String,
    webSignInNote: String,
    skipLabel: String,
    signedInAsLabel: String,
    onSignIn: () -> Unit,
    onWebSignIn: () -> Unit,
    onSkip: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Icon(
            imageVector = Icons.Rounded.AccountCircle,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(10.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(14.dp))
        if (profile != null) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$signedInAsLabel ${profile.displayName}", fontWeight = FontWeight.Bold)
                    if (profile.email.isNotBlank()) {
                        Text(profile.email, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } else {
            Button(
                onClick = onSignIn,
                enabled = !isLoading,
                modifier = Modifier.testTag("wizard_google_signin")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(signInLabel)
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onWebSignIn,
            modifier = Modifier.testTag("wizard_google_web_signin")
        ) {
            Text(webSignInLabel)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(webSignInNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (profile == null) {
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(onClick = onSkip, modifier = Modifier.testTag("wizard_skip_google")) {
                Text(skipLabel)
            }
        }
        if (!errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(localNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun WizardFinishStep(title: String, body: String, adFreePledge: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Icon(
            imageVector = Icons.Rounded.VerifiedUser,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(10.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(14.dp))
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)) {
            Text(adFreePledge, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp), textAlign = TextAlign.Center)
        }
    }
}
