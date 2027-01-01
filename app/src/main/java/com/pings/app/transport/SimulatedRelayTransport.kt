package com.pings.app.transport

import com.pings.app.model.EmergencyRecord
import com.pings.app.model.Geohash
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import com.pings.app.model.SyncState
import java.util.UUID

/**
 * Deterministic multi-hop & conflict-merge simulator for emulator development and live demos.
 * Lets judges watch an offline A -> B -> C hop chain and a conflict-safe CRDT merge even with 1 device.
 */
object SimulatedRelayTransport {

    fun buildSimulatedMultiHopSos(myNodeId: String): EmergencyRecord {
        val now = System.currentTimeMillis()
        val id = "sim-sos-${UUID.randomUUID().toString().take(6)}"
        val lat = 18.9694
        val lon = 72.8309
        return EmergencyRecord(
            recordId = id,
            originNodeId = "N10A7F21",
            originLabel = "Rooftop-A",
            kind = RecordKind.SOS,
            category = RecordCategory.RESCUE,
            priority = RecordPriority.CRITICAL,
            status = RecordStatus.OPEN,
            title = "3 people trapped on terrace",
            details = "Power cut, stairwell flooded. Phone at 14% battery. Relayed via 2 offline phones.",
            quantity = "3 people",
            latitude = lat,
            longitude = lon,
            geohash = Geohash.encode(lat, lon, 6),
            batteryPct = 14,
            createdAt = now - 45_000L,
            updatedAt = now - 45_000L,
            expiresAt = now + 12 * 3600_000L,
            version = 1,
            ttl = 6,
            hopCount = 3,
            relayPath = listOf("N10A7F21", "N20B4E11", "N30C8A09", myNodeId),
            syncState = SyncState.RELAYED,
            sourceTransport = "SIM_BLE"
        )
    }

    /** Produces a stale OPEN copy vs an advanced CLAIMED copy to demonstrate CRDT conflict safety. */
    fun buildConflictPair(existing: EmergencyRecord, myNodeId: String): Pair<EmergencyRecord, EmergencyRecord> {
        val now = System.currentTimeMillis()
        val staleOpen = existing.copy(
            status = RecordStatus.OPEN,
            version = existing.version,
            updatedAt = now - 5_000L,
            relayPath = listOf(existing.originNodeId, "STALE_99", myNodeId),
            sourceTransport = "SIM_UDP"
        )
        val newerClaim = existing.copy(
            status = RecordStatus.CLAIMED,
            version = existing.version + 1,
            updatedAt = now,
            claimedByNodeId = "V0L9912A",
            claimedByLabel = "Rescue Team 2",
            relayPath = listOf("V0L9912A", "RELAY_44", myNodeId),
            syncState = SyncState.RELAYED,
            sourceTransport = "SIM_BLE"
        )
        return staleOpen to newerClaim
    }
}
