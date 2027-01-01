package com.pings.app.data

import android.content.Context
import com.pings.app.core.NodeIdentity
import com.pings.app.core.RecordMergeEngine
import com.pings.app.core.ResourceMatcher
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.Geohash
import com.pings.app.model.PeerInfo
import com.pings.app.model.PriorityClassifier
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import com.pings.app.model.RelayLogEntry
import com.pings.app.model.ResourceMatch
import com.pings.app.model.SyncState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Single source of truth wrapping SQLite storage, CRDT merge logic, and offline resource matching.
 */
class EmergencyStore(
    context: Context,
    private val identity: NodeIdentity
) {
    private val db = EmergencyDatabase(context.applicationContext)
    private val lock = Any()

    private val _records = MutableStateFlow<List<EmergencyRecord>>(emptyList())
    val records: StateFlow<List<EmergencyRecord>> = _records.asStateFlow()

    private val _matches = MutableStateFlow<List<ResourceMatch>>(emptyList())
    val matches: StateFlow<List<ResourceMatch>> = _matches.asStateFlow()

    private val _relayLogs = MutableStateFlow<List<RelayLogEntry>>(emptyList())
    val relayLogs: StateFlow<List<RelayLogEntry>> = _relayLogs.asStateFlow()

    private val _peers = MutableStateFlow<List<PeerInfo>>(emptyList())
    val peers: StateFlow<List<PeerInfo>> = _peers.asStateFlow()

    init {
        refreshAll()
    }

    fun refreshAll() {
        synchronized(lock) {
            val all = db.getAllRecords()
            _records.value = all
            _matches.value = ResourceMatcher.findMatches(all)
            _relayLogs.value = db.getRelayLogs()
            _peers.value = db.getPeers()
        }
    }

    fun ingestRecord(incoming: EmergencyRecord, direction: String, transport: String): RecordMergeEngine.MergeResult {
        val result: RecordMergeEngine.MergeResult
        synchronized(lock) {
            val existing = db.getRecord(incoming.recordId)
            result = RecordMergeEngine.merge(existing, incoming.copy(sourceTransport = transport))
            if (result.changed) {
                db.upsertRecord(result.record)
            }
            val hopPath = result.record.relayPath.joinToString(" -> ")
            db.insertRelayLog(
                RelayLogEntry(
                    recordId = incoming.recordId,
                    summary = "${incoming.kind.label}: ${incoming.title} [${result.reason}]",
                    transport = transport,
                    direction = direction,
                    hopPath = hopPath.ifEmpty { identity.nodeId },
                    timestamp = System.currentTimeMillis()
                )
            )
            refreshLocked()
        }
        return result
    }

    fun createLocalRecord(
        kind: RecordKind,
        category: RecordCategory,
        title: String,
        details: String,
        quantity: String,
        manualCritical: Boolean = false,
        customLat: Double? = null,
        customLon: Double? = null,
        transport: String = "LOCAL"
    ): EmergencyRecord {
        val now = System.currentTimeMillis()
        val loc = identity.getLastKnownLocation()
        val lat = customLat ?: loc?.latitude
        val lon = customLon ?: loc?.longitude
        val geohash = if (lat != null && lon != null) Geohash.encode(lat, lon, 6) else ""
        val priority = PriorityClassifier.classify("$title $details", kind, category, manualCritical)
        val ttlHours = if (kind == RecordKind.SOS) 12L else 24L

        val record = EmergencyRecord(
            recordId = UUID.randomUUID().toString(),
            originNodeId = identity.nodeId,
            originLabel = identity.label,
            kind = kind,
            category = category,
            priority = priority,
            status = RecordStatus.OPEN,
            title = title.trim().ifEmpty { "${category.label} ${kind.label}" },
            details = details.trim(),
            quantity = quantity.trim(),
            latitude = lat,
            longitude = lon,
            geohash = geohash,
            batteryPct = identity.getBatteryPct(),
            createdAt = now,
            updatedAt = now,
            expiresAt = now + ttlHours * 3600_000L,
            version = 1,
            ttl = if (priority == RecordPriority.CRITICAL) 8 else 6,
            hopCount = 0,
            relayPath = listOf(identity.nodeId),
            syncState = SyncState.LOCAL_ONLY,
            sourceTransport = transport
        )
        ingestRecord(record, direction = "TX", transport = transport)
        return record
    }

    fun transitionStatus(recordId: String, newStatus: RecordStatus): EmergencyRecord? {
        synchronized(lock) {
            val current = db.getRecord(recordId) ?: return null
            if (current.status.isTerminal && !newStatus.isTerminal) return current
            val updated = current.copy(
                status = newStatus,
                version = current.version + 1,
                updatedAt = System.currentTimeMillis(),
                ttl = 6,
                hopCount = 0,
                relayPath = listOf(identity.nodeId),
                claimedByNodeId = if (newStatus == RecordStatus.CLAIMED || newStatus == RecordStatus.FULFILLED) {
                    current.claimedByNodeId ?: identity.nodeId
                } else {
                    current.claimedByNodeId
                },
                claimedByLabel = if (newStatus == RecordStatus.CLAIMED || newStatus == RecordStatus.FULFILLED) {
                    current.claimedByLabel ?: identity.label
                } else {
                    current.claimedByLabel
                },
                syncState = SyncState.LOCAL_ONLY
            )
            db.upsertRecord(updated)
            db.insertRelayLog(
                RelayLogEntry(
                    recordId = updated.recordId,
                    summary = "STATUS -> ${newStatus.label} (v${updated.version}): ${updated.title}",
                    transport = "LOCAL",
                    direction = "TX",
                    hopPath = identity.nodeId,
                    timestamp = updated.updatedAt
                )
            )
            refreshLocked()
            return updated
        }
    }

    fun markSynced(recordIds: List<String>) {
        if (recordIds.isEmpty()) return
        synchronized(lock) {
            recordIds.forEach { id ->
                val rec = db.getRecord(id) ?: return@forEach
                if (rec.syncState != SyncState.SYNCED) {
                    db.upsertRecord(rec.copy(syncState = SyncState.SYNCED))
                    db.insertRelayLog(
                        RelayLogEntry(
                            recordId = rec.recordId,
                            summary = "UPLOADED TO GATEWAY: ${rec.title}",
                            transport = "CLOUD",
                            direction = "SYNC",
                            hopPath = (rec.relayPath + "CLOUD").joinToString(" -> "),
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }
            }
            refreshLocked()
        }
    }

    fun recordPeer(nodeId: String, label: String, transport: String, rssi: Int? = null) {
        if (nodeId.isBlank() || nodeId == identity.nodeId) return
        synchronized(lock) {
            db.upsertPeer(PeerInfo(nodeId, label.ifBlank { "Node-${nodeId.take(4)}" }, transport, System.currentTimeMillis(), rssi))
            _peers.value = db.getPeers()
        }
    }

    fun logEvent(recordId: String, summary: String, transport: String, direction: String, hopPath: String) {
        synchronized(lock) {
            db.insertRelayLog(
                RelayLogEntry(
                    recordId = recordId,
                    summary = summary,
                    transport = transport,
                    direction = direction,
                    hopPath = hopPath,
                    timestamp = System.currentTimeMillis()
                )
            )
            _relayLogs.value = db.getRelayLogs()
        }
    }

    fun getAllRecordsSnapshot(): List<EmergencyRecord> = synchronized(lock) { db.getAllRecords() }

    fun getUnsyncedRecords(): List<EmergencyRecord> = synchronized(lock) { db.getUnsyncedRecords() }

    fun getRecord(recordId: String): EmergencyRecord? = synchronized(lock) { db.getRecord(recordId) }

    fun clearAll() {
        synchronized(lock) {
            db.clearAll()
            refreshLocked()
        }
    }

    /** Seeds realistic Mumbai/campus disaster-demo records when explicitly triggered by the user. */
    fun seedDemoScenario() {
        val now = System.currentTimeMillis()
        val samples = listOf(
            EmergencyRecord(
                recordId = "demo-water-need-01",
                originNodeId = "B204C91A",
                originLabel = "Wing-B Shelter",
                kind = RecordKind.RESOURCE_NEED,
                category = RecordCategory.WATER,
                priority = RecordPriority.CRITICAL,
                status = RecordStatus.OPEN,
                title = "Drinking water needed urgently",
                details = "12 elderly residents stranded without clean water after main pipe break.",
                quantity = "25 Liters",
                latitude = 18.9690,
                longitude = 72.8312,
                geohash = Geohash.encode(18.9690, 72.8312, 6),
                batteryPct = 31,
                createdAt = now - 14 * 60_000L,
                updatedAt = now - 14 * 60_000L,
                expiresAt = now + 20 * 3600_000L,
                version = 1,
                ttl = 5,
                hopCount = 2,
                relayPath = listOf("B204C91A", "C710E22F", identity.nodeId),
                syncState = SyncState.RELAYED,
                sourceTransport = "BLE"
            ),
            EmergencyRecord(
                recordId = "demo-water-offer-01",
                originNodeId = "D883A112",
                originLabel = "Community Hall",
                kind = RecordKind.RESOURCE_OFFER,
                category = RecordCategory.WATER,
                priority = RecordPriority.NORMAL,
                status = RecordStatus.OPEN,
                title = "Sealed drinking water jugs available",
                details = "Pickup at main courtyard gate. Volunteers assisting with distribution.",
                quantity = "100 Liters",
                latitude = 18.9708,
                longitude = 72.8331,
                geohash = Geohash.encode(18.9708, 72.8331, 6),
                batteryPct = 82,
                createdAt = now - 10 * 60_000L,
                updatedAt = now - 10 * 60_000L,
                expiresAt = now + 20 * 3600_000L,
                version = 1,
                ttl = 6,
                hopCount = 1,
                relayPath = listOf("D883A112", identity.nodeId),
                syncState = SyncState.RELAYED,
                sourceTransport = "UDP"
            ),
            EmergencyRecord(
                recordId = "demo-med-need-01",
                originNodeId = "E441F09C",
                originLabel = "Block-4 Gate",
                kind = RecordKind.RESOURCE_NEED,
                category = RecordCategory.MEDICAL,
                priority = RecordPriority.CRITICAL,
                status = RecordStatus.OPEN,
                title = "First aid kit & bandages required",
                details = "2 minor lacerations after glass debris on stairs. No ambulance access.",
                quantity = "1 Trauma Kit",
                latitude = 18.9679,
                longitude = 72.8304,
                geohash = Geohash.encode(18.9679, 72.8304, 6),
                batteryPct = 19,
                createdAt = now - 7 * 60_000L,
                updatedAt = now - 7 * 60_000L,
                expiresAt = now + 20 * 3600_000L,
                version = 1,
                ttl = 6,
                hopCount = 2,
                relayPath = listOf("E441F09C", "A912D301", identity.nodeId),
                syncState = SyncState.RELAYED,
                sourceTransport = "BLE"
            ),
            EmergencyRecord(
                recordId = "demo-med-offer-01",
                originNodeId = "F110B642",
                originLabel = "Campus Nurse",
                kind = RecordKind.RESOURCE_OFFER,
                category = RecordCategory.MEDICAL,
                priority = RecordPriority.NORMAL,
                status = RecordStatus.OPEN,
                title = "Sterile gauze, ORS, antiseptic",
                details = "Mobile triage desk operating near Library ground floor.",
                quantity = "3 Kits",
                latitude = 18.9685,
                longitude = 72.8318,
                geohash = Geohash.encode(18.9685, 72.8318, 6),
                batteryPct = 68,
                createdAt = now - 5 * 60_000L,
                updatedAt = now - 5 * 60_000L,
                expiresAt = now + 20 * 3600_000L,
                version = 1,
                ttl = 7,
                hopCount = 1,
                relayPath = listOf("F110B642", identity.nodeId),
                syncState = SyncState.RELAYED,
                sourceTransport = "WIFI_AWARE"
            ),
            EmergencyRecord(
                recordId = "demo-hazard-01",
                originNodeId = "A912D301",
                originLabel = "Volunteer Ravi",
                kind = RecordKind.ADVISORY,
                category = RecordCategory.HAZARD,
                priority = RecordPriority.CRITICAL,
                status = RecordStatus.OPEN,
                title = "Waterlogged underpass — road blocked",
                details = "Knee-deep water near East Signal. Use Station Flyover detour.",
                quantity = "",
                latitude = 18.9721,
                longitude = 72.8342,
                geohash = Geohash.encode(18.9721, 72.8342, 6),
                batteryPct = 54,
                createdAt = now - 3 * 60_000L,
                updatedAt = now - 3 * 60_000L,
                expiresAt = now + 12 * 3600_000L,
                version = 1,
                ttl = 5,
                hopCount = 1,
                relayPath = listOf("A912D301", identity.nodeId),
                syncState = SyncState.RELAYED,
                sourceTransport = "BLE"
            )
        )
        samples.forEach { ingestRecord(it, direction = "RX", transport = it.sourceTransport) }
        recordPeer("B204C91A", "Wing-B Shelter", "BLE", -64)
        recordPeer("D883A112", "Community Hall", "UDP", null)
        recordPeer("F110B642", "Campus Nurse", "WIFI_AWARE", -52)
    }

    private fun refreshLocked() {
        val all = db.getAllRecords()
        _records.value = all
        _matches.value = ResourceMatcher.findMatches(all)
        _relayLogs.value = db.getRelayLogs()
        _peers.value = db.getPeers()
    }
}
