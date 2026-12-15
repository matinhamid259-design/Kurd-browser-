package com.example.permissions

import com.example.storage.BrowserRepository
import com.example.storage.BrowserPreferences
import com.example.storage.PermissionDecision
import com.example.storage.SitePermissionType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PendingSitePermissionPrompt(
    val origin: String,
    val requestedTypes: List<SitePermissionType>,
    val onResolve: (granted: Boolean, rememberChoice: Boolean) -> Unit
)

class BrowserPermissionManager(private val repository: BrowserRepository) {
    private val _pendingPrompt = MutableStateFlow<PendingSitePermissionPrompt?>(null)
    val pendingPrompt: StateFlow<PendingSitePermissionPrompt?> = _pendingPrompt.asStateFlow()

    suspend fun checkEffectiveDecision(
        origin: String,
        types: List<SitePermissionType>,
        prefs: BrowserPreferences
    ): PermissionDecision {
        var hasAsk = false
        for (type in types) {
            val siteDecision = repository.getSitePermission(origin, type)
            val effective = siteDecision ?: when (type) {
                SitePermissionType.CAMERA -> prefs.defaultCameraPermission
                SitePermissionType.MICROPHONE -> prefs.defaultMicPermission
                SitePermissionType.LOCATION -> prefs.defaultLocationPermission
                SitePermissionType.NOTIFICATIONS -> prefs.defaultNotificationPermission
            }
            if (effective == PermissionDecision.BLOCK) return PermissionDecision.BLOCK
            if (effective == PermissionDecision.ASK) hasAsk = true
        }
        return if (hasAsk) PermissionDecision.ASK else PermissionDecision.ALLOW
    }

    fun requestSitePrompt(prompt: PendingSitePermissionPrompt) {
        _pendingPrompt.value = prompt
    }

    fun dismissPrompt() {
        _pendingPrompt.value = null
    }
}
