package com.pings.app

import com.pings.app.core.GCSFilter
import com.pings.app.core.RecordCodec
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import com.pings.app.model.SyncState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordCodecTest {

    @Test
    fun recordFrameRoundTripsLosslessly() {
        val original = EmergencyRecord(
            recordId = "rec-abc-123",
            originNodeId = "A1B2C3D4",
            originLabel = "Wing-A Node",
            kind = RecordKind.RESOURCE_NEED,
            category = RecordCategory.WATER,
            priority = RecordPriority.CRITICAL,
            status = RecordStatus.CLAIMED,
            title = "Need 20L clean water",
            details = "Stranded on 3rd floor near east stairs",
            quantity = "20L",
            latitude = 18.969012,
            longitude = 72.831234,
            geohash = "te7u5r",
            batteryPct = 24,
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_010_000L,
            expiresAt = 1_700_086_400_000L,
            version = 3,
            ttl = 5,
            hopCount = 2,
            relayPath = listOf("A1B2C3D4", "B2C3D4E5", "C3D4E5F6"),
            claimedByNodeId = "C3D4E5F6",
            claimedByLabel = "Rescue Team",
            syncState = SyncState.LOCAL_ONLY
        )
        val encoded = RecordCodec.encodeRecordFrame(original)
        val decoded = RecordCodec.decodeFrame(encoded) as? RecordCodec.DecodedFrame.RecordFrame
        assertNotNull(decoded)
        val rec = decoded!!.record
        assertEquals(original.recordId, rec.recordId)
        assertEquals(original.kind, rec.kind)
        assertEquals(original.category, rec.category)
        assertEquals(original.priority, rec.priority)
        assertEquals(original.status, rec.status)
        assertEquals(original.title, rec.title)
        assertEquals(original.quantity, rec.quantity)
        assertEquals(original.version, rec.version)
        assertEquals(original.ttl, rec.ttl)
        assertEquals(original.relayPath, rec.relayPath)
        assertEquals(original.claimedByNodeId, rec.claimedByNodeId)
        assertEquals(original.latitude!!, rec.latitude!!, 0.0001)
        assertEquals(original.longitude!!, rec.longitude!!, 0.0001)
        assertEquals(SyncState.RELAYED, rec.syncState)
    }

    @Test
    fun gossipDigestFrameRoundTrips() {
        val keys = listOf(
            RecordCodec.versionKey("id1", 1),
            RecordCodec.versionKey("id2", 2)
        )
        val filter = GCSFilter.buildFilter(keys, maxBytes = 128, targetFpr = 0.01)
        val frame = RecordCodec.encodeGossipDigestFrame("NODE1111", "Relay-1", filter)
        val decoded = RecordCodec.decodeFrame(frame) as? RecordCodec.DecodedFrame.GossipDigestFrame
        assertNotNull(decoded)
        assertEquals("NODE1111", decoded!!.senderNodeId)
        assertEquals(filter.p, decoded.gcsP)
        val set = GCSFilter.decodeToSortedSet(decoded.gcsP, decoded.gcsM, decoded.filterData)
        assertTrue(GCSFilter.mightContain(set, decoded.gcsM, keys[0]))
        assertTrue(GCSFilter.mightContain(set, decoded.gcsM, keys[1]))
    }
}
