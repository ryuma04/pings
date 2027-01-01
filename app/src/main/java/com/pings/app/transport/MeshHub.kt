package com.pings.app.transport

import android.content.Context
import com.pings.app.core.GCSFilter
import com.pings.app.core.NodeIdentity
import com.pings.app.core.RecordCodec
import com.pings.app.data.EmergencyStore
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.RecordStatus
import com.pings.app.model.TransportStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.LinkedHashMap

/**
 * Unified multi-transport mesh router with persistent store-and-forward,
 * GCS gossip digest reconciliation, and TTL-bounded multi-hop relaying.
 */
class MeshHub(
    context: Context,
    private val identity: NodeIdentity,
    private val store: EmergencyStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val bleTransport = BleMeshTransport(context.applicationContext)
    val udpTransport = UdpMeshTransport()
    val wifiAwareTransport = WifiAwareTransport(context.applicationContext)

    private val transports = listOf<MeshTransport>(bleTransport, udpTransport, wifiAwareTransport)

    @Volatile var bleEnabled: Boolean = true
        private set
    @Volatile var udpEnabled: Boolean = true
        private set
    @Volatile var wifiAwareEnabled: Boolean = true
        private set

    private var gossipJob: Job? = null

    // Seen-packet LRU cache to prevent broadcast storms on the same (recordId, version)
    private val seenKeys = Collections.synchronizedMap(
        object : LinkedHashMap<String, Long>(512, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 512
        }
    )

    private val _status = MutableStateFlow(
        TransportStatus(
            wifiAwareSupported = wifiAwareTransport.isSupported,
            wifiAwareDetail = wifiAwareTransport.statusDetail
        )
    )
    val status: StateFlow<TransportStatus> = _status.asStateFlow()

    var onCriticalAlertReceived: ((EmergencyRecord) -> Unit)? = null

    init {
        transports.forEach { t ->
            t.onFrameReceived = { frame, transportName, rssi -> handleIncomingFrame(frame, transportName, rssi) }
            t.onPeerSeen = { id, label, transportName, rssi -> store.recordPeer(id, label, transportName, rssi) }
            t.onStatusChanged = { publishStatus() }
        }
    }

    fun start() {
        if (bleEnabled) bleTransport.start()
        if (udpEnabled) udpTransport.start()
        if (wifiAwareEnabled) wifiAwareTransport.start()
        startPeriodicGossip()
        publishStatus()
    }

    fun stop() {
        gossipJob?.cancel()
        gossipJob = null
        transports.forEach { it.stop() }
        publishStatus()
    }

    fun setBleEnabled(enabled: Boolean) {
        bleEnabled = enabled
        if (enabled) bleTransport.start() else bleTransport.stop()
        publishStatus()
    }

    fun setUdpEnabled(enabled: Boolean) {
        udpEnabled = enabled
        if (enabled) udpTransport.start() else udpTransport.stop()
        publishStatus()
    }

    fun setWifiAwareEnabled(enabled: Boolean) {
        wifiAwareEnabled = enabled
        if (enabled) wifiAwareTransport.start() else wifiAwareTransport.stop()
        publishStatus()
    }

    fun updateCloudStatus(isOnline: Boolean, lastSyncAt: Long?, message: String) {
        _status.value = _status.value.copy(
            isOnline = isOnline,
            lastSyncAt = lastSyncAt,
            lastSyncMessage = message
        )
    }

    fun updateHotspotStatus(active: Boolean, url: String?) {
        _status.value = _status.value.copy(
            hotspotActive = active,
            hotspotUrl = url
        )
    }

    fun broadcastRecord(record: EmergencyRecord) {
        val frame = RecordCodec.encodeRecordFrame(record)
        seenKeys["${record.recordId}:${record.version}:${record.status.code}"] = System.currentTimeMillis()
        scope.launch {
            transports.forEach { if (it.isActive) it.broadcastFrame(frame) }
        }
    }

    fun sendGossipDigest() {
        val all = store.getAllRecordsSnapshot().take(80)
        val keys = all.map { RecordCodec.versionKey(it.recordId, it.version) }
        val params = GCSFilter.buildFilter(keys, maxBytes = 200, targetFpr = 0.01)
        val digestFrame = RecordCodec.encodeGossipDigestFrame(identity.nodeId, identity.label, params)
        val helloFrame = RecordCodec.encodeHelloFrame(identity.nodeId, identity.label, all.size)
        scope.launch {
            transports.forEach {
                if (it.isActive) {
                    it.broadcastFrame(helloFrame)
                    it.broadcastFrame(digestFrame)
                }
            }
        }
    }

    private fun startPeriodicGossip() {
        if (gossipJob?.isActive == true) return
        gossipJob = scope.launch {
            while (isActive) {
                delay(15_000L)
                sendGossipDigest()
            }
        }
    }

    private fun handleIncomingFrame(bytes: ByteArray, transportName: String, rssi: Int?) {
        val decoded = RecordCodec.decodeFrame(bytes) ?: return
        when (decoded) {
            is RecordCodec.DecodedFrame.HelloFrame -> {
                if (decoded.nodeId != identity.nodeId) {
                    store.recordPeer(decoded.nodeId, decoded.label, transportName, rssi)
                }
            }
            is RecordCodec.DecodedFrame.GossipDigestFrame -> {
                if (decoded.senderNodeId == identity.nodeId) return
                store.recordPeer(decoded.senderNodeId, decoded.senderLabel, transportName, rssi)
                val remoteSet = GCSFilter.decodeToSortedSet(decoded.gcsP, decoded.gcsM, decoded.filterData)
                val missingForPeer = store.getAllRecordsSnapshot()
                    .filter { !it.isExpired }
                    .filter { !GCSFilter.mightContain(remoteSet, decoded.gcsM, RecordCodec.versionKey(it.recordId, it.version)) }
                    .take(15)
                missingForPeer.forEach { rec ->
                    val frame = RecordCodec.encodeRecordFrame(rec)
                    transports.firstOrNull { it.name == transportName && it.isActive }?.broadcastFrame(frame)
                }
            }
            is RecordCodec.DecodedFrame.RecordFrame -> {
                val incoming = decoded.record
                if (incoming.originNodeId == identity.nodeId && incoming.version == 1) return

                val seenKey = "${incoming.recordId}:${incoming.version}:${incoming.status.code}"
                val hopped = incoming.withHop(identity.nodeId, transportName)
                val merge = store.ingestRecord(hopped, direction = "RX", transport = transportName)

                if (merge.changed && hopped.kind == com.pings.app.model.RecordKind.SOS &&
                    hopped.priority == com.pings.app.model.RecordPriority.CRITICAL &&
                    hopped.status == RecordStatus.OPEN
                ) {
                    onCriticalAlertReceived?.invoke(merge.record)
                }

                // Multi-hop relay forwarding if TTL remains and not seen recently
                if (merge.changed && hopped.ttl > 0 && !seenKeys.containsKey(seenKey)) {
                    seenKeys[seenKey] = System.currentTimeMillis()
                    val relayFrame = RecordCodec.encodeRecordFrame(hopped)
                    store.logEvent(
                        recordId = hopped.recordId,
                        summary = "FORWARDED (TTL=${hopped.ttl}): ${hopped.title}",
                        transport = transportName,
                        direction = "RELAY",
                        hopPath = hopped.relayPath.joinToString(" -> ")
                    )
                    transports.forEach { if (it.isActive) it.broadcastFrame(relayFrame) }
                }
            }
        }
    }

    private fun publishStatus() {
        val cur = _status.value
        _status.value = cur.copy(
            bleEnabled = bleEnabled,
            bleActive = bleTransport.isActive,
            bleDetail = bleTransport.statusDetail,
            udpEnabled = udpEnabled,
            udpActive = udpTransport.isActive,
            udpDetail = udpTransport.statusDetail,
            wifiAwareSupported = wifiAwareTransport.isSupported,
            wifiAwareEnabled = wifiAwareEnabled,
            wifiAwareActive = wifiAwareTransport.isActive,
            wifiAwareDetail = wifiAwareTransport.statusDetail
        )
    }
}
