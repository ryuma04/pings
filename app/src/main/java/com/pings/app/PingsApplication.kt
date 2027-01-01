package com.pings.app

import android.app.Application
import com.pings.app.core.NodeIdentity
import com.pings.app.data.EmergencyStore
import com.pings.app.data.OfflineGuideLoader
import com.pings.app.hotspot.HotspotPortalServer
import com.pings.app.model.GuideEntry
import com.pings.app.sos.SosAlarmController
import com.pings.app.sync.ConnectivitySyncManager
import com.pings.app.transport.MeshHub

class PingsApplication : Application() {

    lateinit var identity: NodeIdentity
        private set
    lateinit var store: EmergencyStore
        private set
    lateinit var meshHub: MeshHub
        private set
    lateinit var syncManager: ConnectivitySyncManager
        private set
    lateinit var sosAlarm: SosAlarmController
        private set
    lateinit var guides: List<GuideEntry>
        private set

    private var portalServer: HotspotPortalServer? = null

    override fun onCreate() {
        super.onCreate()
        identity = NodeIdentity(this)
        store = EmergencyStore(this, identity)
        meshHub = MeshHub(this, identity, store)
        syncManager = ConnectivitySyncManager(this, identity, store, meshHub)
        sosAlarm = SosAlarmController(this)
        guides = OfflineGuideLoader.loadAll(this)

        meshHub.onCriticalAlertReceived = { _ ->
            sosAlarm.triggerAlert(playSound = false)
        }
        syncManager.startWatching()
    }

    fun startHotspotPortal(): String? {
        if (portalServer != null) {
            return HotspotPortalServer.findLocalPortalUrl()
        }
        return try {
            val server = HotspotPortalServer(this, store, meshHub, HotspotPortalServer.DEFAULT_PORT)
            server.start()
            portalServer = server
            val url = HotspotPortalServer.findLocalPortalUrl()
            meshHub.updateHotspotStatus(true, url)
            url
        } catch (_: Exception) {
            meshHub.updateHotspotStatus(false, null)
            null
        }
    }

    fun stopHotspotPortal() {
        try {
            portalServer?.stop()
        } catch (_: Exception) { }
        portalServer = null
        meshHub.updateHotspotStatus(false, null)
    }
}
