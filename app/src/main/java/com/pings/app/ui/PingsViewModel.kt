package com.pings.app.ui

import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pings.app.PingsApplication
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.GuideEntry
import com.pings.app.model.PeerInfo
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordStatus
import com.pings.app.model.RelayLogEntry
import com.pings.app.model.ResourceMatch
import com.pings.app.model.TransportStatus
import com.pings.app.service.MeshForegroundService
import com.pings.app.transport.SimulatedRelayTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PingsApplication
    val identity = app.identity
    val store = app.store
    val meshHub = app.meshHub
    val guides: List<GuideEntry> = app.guides

    val records: StateFlow<List<EmergencyRecord>> = store.records
    val matches: StateFlow<List<ResourceMatch>> = store.matches
    val relayLogs: StateFlow<List<RelayLogEntry>> = store.relayLogs
    val peers: StateFlow<List<PeerInfo>> = store.peers
    val transportStatus: StateFlow<TransportStatus> = meshHub.status

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncEndpoint = MutableStateFlow(identity.syncEndpoint)
    val syncEndpoint: StateFlow<String> = _syncEndpoint.asStateFlow()

    private val _autoSync = MutableStateFlow(identity.autoSyncEnabled)
    val autoSync: StateFlow<Boolean> = _autoSync.asStateFlow()

    private val _nodeLabel = MutableStateFlow(identity.label)
    val nodeLabel: StateFlow<String> = _nodeLabel.asStateFlow()

    fun startMeshService() {
        val intent = Intent(app, MeshForegroundService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(app, intent)
            } else {
                app.startService(intent)
            }
        } catch (_: Exception) {
            meshHub.start()
        }
    }

    fun triggerQuickSos(category: RecordCategory = RecordCategory.RESCUE, details: String = "Immediate emergency assistance requested.") {
        val rec = store.createLocalRecord(
            kind = RecordKind.SOS,
            category = category,
            title = "SOS: ${category.label} emergency",
            details = details,
            quantity = "",
            manualCritical = true,
            transport = "BLE"
        )
        meshHub.broadcastRecord(rec)
        app.sosAlarm.triggerAlert(playSound = false)
        flashBanner("[SOS BROADCASTED — ID ${rec.shortId()}]")
    }

    fun createRecord(
        kind: RecordKind,
        category: RecordCategory,
        title: String,
        details: String,
        quantity: String,
        manualCritical: Boolean
    ) {
        val rec = store.createLocalRecord(
            kind = kind,
            category = category,
            title = title,
            details = details,
            quantity = quantity,
            manualCritical = manualCritical,
            transport = "LOCAL"
        )
        meshHub.broadcastRecord(rec)
        flashBanner("[${rec.kind.label} QUEUED & BROADCAST]")
    }

    fun updateStatus(recordId: String, status: RecordStatus) {
        val updated = store.transitionStatus(recordId, status) ?: return
        meshHub.broadcastRecord(updated)
        flashBanner("[UPDATED -> ${status.label} v${updated.version}]")
    }

    fun syncNow() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            val out = app.syncManager.syncNow()
            _isSyncing.value = false
            flashBanner("[${out.message.uppercase()}]")
        }
    }

    fun sendGossipNow() {
        meshHub.sendGossipDigest()
        store.logEvent("GOSSIP", "GCS digest broadcast sent", "MESH", "TX", identity.nodeId)
        flashBanner("[GOSSIP DIGEST SENT]")
    }

    fun simulateMultiHopSos() {
        val sim = SimulatedRelayTransport.buildSimulatedMultiHopSos(identity.nodeId)
        store.ingestRecord(sim, direction = "RX", transport = "SIM_BLE")
        app.sosAlarm.triggerAlert(playSound = false)
        flashBanner("[SIMULATED 3-HOP SOS RECEIVED]")
    }

    fun simulateConflictMerge() {
        val target = records.value.firstOrNull {
            (it.kind == RecordKind.RESOURCE_NEED || it.kind == RecordKind.RESOURCE_OFFER) && !it.status.isTerminal
        } ?: run {
            seedDemoData()
            records.value.firstOrNull { it.kind == RecordKind.RESOURCE_NEED }
        } ?: return
        val (staleOpen, newerClaim) = SimulatedRelayTransport.buildConflictPair(target, identity.nodeId)
        store.ingestRecord(newerClaim, direction = "RX", transport = "SIM_BLE")
        store.ingestRecord(staleOpen, direction = "MERGE", transport = "SIM_UDP")
        flashBanner("[CRDT TEST: CLAIMED v${newerClaim.version} BEAT STALE OPEN]")
    }

    fun seedDemoData() {
        store.seedDemoScenario()
        flashBanner("[DEMO SCENARIO LOADED]")
    }

    fun clearAllData() {
        store.clearAll()
        app.sosAlarm.stopAlert()
        flashBanner("[LOCAL STORE CLEARED]")
    }

    fun toggleHotspotPortal(enable: Boolean) {
        if (enable) {
            val url = app.startHotspotPortal()
            flashBanner(if (url != null) "[HOTSPOT PORTAL LIVE]" else "[PORTAL FAILED: PORT BUSY]")
        } else {
            app.stopHotspotPortal()
            flashBanner("[HOTSPOT PORTAL STOPPED]")
        }
    }

    fun setBleEnabled(enabled: Boolean) = meshHub.setBleEnabled(enabled)
    fun setUdpEnabled(enabled: Boolean) = meshHub.setUdpEnabled(enabled)
    fun setWifiAwareEnabled(enabled: Boolean) = meshHub.setWifiAwareEnabled(enabled)

    fun saveSyncEndpoint(url: String) {
        identity.syncEndpoint = url
        _syncEndpoint.value = identity.syncEndpoint
        flashBanner("[SYNC URL SAVED]")
    }

    fun setAutoSync(enabled: Boolean) {
        identity.autoSyncEnabled = enabled
        _autoSync.value = enabled
    }

    fun saveNodeLabel(label: String) {
        identity.label = label
        _nodeLabel.value = identity.label
        flashBanner("[NODE LABEL UPDATED]")
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    private fun flashBanner(text: String) {
        _statusBanner.value = text
    }

    fun stopAlarm() {
        app.sosAlarm.stopAlert()
    }
}
