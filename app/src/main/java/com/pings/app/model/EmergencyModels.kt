package com.pings.app.model

enum class RecordKind(val code: Int, val label: String) {
    SOS(1, "SOS"),
    RESOURCE_NEED(2, "NEED"),
    RESOURCE_OFFER(3, "OFFER"),
    ADVISORY(4, "ADVISORY");

    companion object {
        fun fromCode(code: Int): RecordKind = entries.firstOrNull { it.code == code } ?: ADVISORY
    }
}

enum class RecordCategory(val code: Int, val label: String) {
    RESCUE(1, "Rescue"),
    MEDICAL(2, "Medical"),
    FIRE(3, "Fire"),
    FLOOD(4, "Flood"),
    WATER(5, "Water"),
    FOOD(6, "Food"),
    SHELTER(7, "Shelter"),
    POWER(8, "Power"),
    TRANSPORT(9, "Transport"),
    BLOOD(10, "Blood"),
    HAZARD(11, "Hazard"),
    SAFE_ZONE(12, "Safe Zone");

    companion object {
        fun fromCode(code: Int): RecordCategory = entries.firstOrNull { it.code == code } ?: RESCUE

        val sosCategories = listOf(RESCUE, MEDICAL, FIRE, FLOOD, HAZARD)
        val resourceCategories = listOf(WATER, FOOD, SHELTER, MEDICAL, POWER, TRANSPORT, BLOOD)
        val advisoryCategories = listOf(HAZARD, SAFE_ZONE, FLOOD, FIRE, MEDICAL, SHELTER)
    }
}

enum class RecordPriority(val code: Int) {
    NORMAL(0),
    CRITICAL(1);

    companion object {
        fun fromCode(code: Int): RecordPriority = if (code >= 1) CRITICAL else NORMAL
    }
}

enum class RecordStatus(val code: Int, val label: String) {
    OPEN(0, "OPEN"),
    CLAIMED(1, "CLAIMED"),
    FULFILLED(2, "FULFILLED"),
    CANCELLED(3, "CANCELLED");

    val isTerminal: Boolean get() = this == FULFILLED || this == CANCELLED

    companion object {
        fun fromCode(code: Int): RecordStatus = entries.firstOrNull { it.code == code } ?: OPEN
    }
}

enum class SyncState(val code: Int, val label: String) {
    LOCAL_ONLY(0, "LOCAL"),
    RELAYED(1, "RELAYED"),
    SYNCED(2, "SYNCED");

    companion object {
        fun fromCode(code: Int): SyncState = entries.firstOrNull { it.code == code } ?: LOCAL_ONLY
    }
}

/**
 * Core structured emergency packet carried across BLE, UDP, Wi-Fi Aware,
 * Hotspot Web Portal, SQLite store-and-forward, and REST cloud sync.
 */
data class EmergencyRecord(
    val recordId: String,
    val originNodeId: String,
    val originLabel: String,
    val kind: RecordKind,
    val category: RecordCategory,
    val priority: RecordPriority,
    val status: RecordStatus,
    val title: String,
    val details: String = "",
    val quantity: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val geohash: String = "",
    val batteryPct: Int = -1,
    val createdAt: Long,
    val updatedAt: Long,
    val expiresAt: Long,
    val version: Int = 1,
    val ttl: Int = 6,
    val hopCount: Int = 0,
    val relayPath: List<String> = emptyList(),
    val claimedByNodeId: String? = null,
    val claimedByLabel: String? = null,
    val syncState: SyncState = SyncState.LOCAL_ONLY,
    val sourceTransport: String = "LOCAL"
) {
    val isExpired: Boolean get() = System.currentTimeMillis() > expiresAt && status == RecordStatus.OPEN

    fun withHop(nodeId: String, transport: String): EmergencyRecord {
        val nextPath = if (relayPath.lastOrNull() == nodeId) relayPath else (relayPath + nodeId).takeLast(12)
        return copy(
            ttl = (ttl - 1).coerceAtLeast(0),
            hopCount = hopCount + 1,
            relayPath = nextPath,
            sourceTransport = transport
        )
    }

    fun shortId(): String = recordId.take(6).uppercase()
}

data class ResourceMatch(
    val matchId: String,
    val need: EmergencyRecord,
    val offer: EmergencyRecord,
    val distanceMeters: Double?,
    val score: Int
)

data class PeerInfo(
    val nodeId: String,
    val label: String,
    val transport: String,
    val lastSeenAt: Long,
    val rssi: Int? = null
)

data class RelayLogEntry(
    val id: Long = 0,
    val recordId: String,
    val summary: String,
    val transport: String,
    val direction: String, // TX, RX, RELAY, MERGE, SYNC, DROP, PORTAL
    val hopPath: String,
    val timestamp: Long
)

data class GuideEntry(
    val id: String,
    val title: String,
    val category: String,
    val summary: String,
    val steps: List<String>,
    val sourceManual: String
)

data class TransportStatus(
    val bleEnabled: Boolean = true,
    val bleActive: Boolean = false,
    val bleDetail: String = "Standby",
    val udpEnabled: Boolean = true,
    val udpActive: Boolean = false,
    val udpDetail: String = "Standby",
    val wifiAwareSupported: Boolean = false,
    val wifiAwareEnabled: Boolean = true,
    val wifiAwareActive: Boolean = false,
    val wifiAwareDetail: String = "Checking...",
    val hotspotActive: Boolean = false,
    val hotspotUrl: String? = null,
    val isOnline: Boolean = false,
    val lastSyncAt: Long? = null,
    val lastSyncMessage: String = "Not synced yet"
)

data class SyncPushRequest(
    val gatewayNodeId: String,
    val gatewayLabel: String,
    val sentAt: Long,
    val records: List<EmergencyRecord>
)

data class SyncPushResponse(
    val acceptedIds: List<String> = emptyList(),
    val serverTime: Long = 0L,
    val totalStored: Int = 0
)

data class SyncPullResponse(
    val serverTime: Long = 0L,
    val records: List<EmergencyRecord> = emptyList()
)
