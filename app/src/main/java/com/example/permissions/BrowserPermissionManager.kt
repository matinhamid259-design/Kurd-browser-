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

data class PartitionedSitePermissions(
    val allowed: Set<SitePermissionType>,
    val ask: List<SitePermissionType>,
    val blocked: Set<SitePermissionType>
)

class BrowserPermissionManager(private val repository: BrowserRepository) {
    private val _pendingPrompt = MutableStateFlow<PendingSitePermissionPrompt?>(null)
    val pendingPrompt: StateFlow<PendingSitePermissionPrompt?> = _pendingPrompt.asStateFlow()

    suspend fun partitionDecisions(
        origin: String,
        types: List<SitePermissionType>,
        prefs: BrowserPreferences
    ): PartitionedSitePermissions {
        val allowed = LinkedHashSet<SitePermissionType>()
        val ask = ArrayList<SitePermissionType>()
        val blocked = LinkedHashSet<SitePermissionType>()
        for (type in types.distinct()) {
            val siteDecision = repository.getSitePermission(origin, type)
            val effective = siteDecision ?: when (type) {
                SitePermissionType.CAMERA -> prefs.defaultCameraPermission
                SitePermissionType.MICROPHONE -> prefs.defaultMicPermission
                SitePermissionType.LOCATION -> prefs.defaultLocationPermission
                SitePermissionType.NOTIFICATIONS -> prefs.defaultNotificationPermission
            }
            when (effective) {
                PermissionDecision.ALLOW -> allowed.add(type)
                PermissionDecision.ASK -> ask.add(type)
                PermissionDecision.BLOCK -> blocked.add(type)
            }
        }
        return PartitionedSitePermissions(allowed = allowed, ask = ask, blocked = blocked)
    }

    suspend fun checkEffectiveDecision(
        origin: String,
        types: List<SitePermissionType>,
        prefs: BrowserPreferences
    ): PermissionDecision {
        val partitioned = partitionDecisions(origin, types, prefs)
        if (partitioned.blocked.isNotEmpty()) return PermissionDecision.BLOCK
        return if (partitioned.ask.isNotEmpty()) PermissionDecision.ASK else PermissionDecision.ALLOW
    }

    fun requestSitePrompt(prompt: PendingSitePermissionPrompt) {
        _pendingPrompt.value = prompt
    }

    fun dismissPrompt() {
        _pendingPrompt.value = null
    }
}
