package com.pings.app

import com.pings.app.core.RecordMergeEngine
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import com.pings.app.model.SyncState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordMergeEngineTest {

    private fun baseRecord(
        id: String = "r1",
        version: Int = 1,
        status: RecordStatus = RecordStatus.OPEN,
        priority: RecordPriority = RecordPriority.NORMAL,
        updatedAt: Long = 1000L,
        syncState: SyncState = SyncState.LOCAL_ONLY
    ) = EmergencyRecord(
        recordId = id,
        originNodeId = "AAAA1111",
        originLabel = "Node-A",
        kind = RecordKind.RESOURCE_NEED,
        category = RecordCategory.WATER,
        priority = priority,
        status = status,
        title = "Water",
        createdAt = 1000L,
        updatedAt = updatedAt,
        expiresAt = 9_999_999_999_999L,
        version = version,
        relayPath = listOf("AAAA1111"),
        syncState = syncState
    )

    @Test
    fun duplicateVersionIsDropped() {
        val a = baseRecord(version = 1, status = RecordStatus.OPEN)
        val res = RecordMergeEngine.merge(a, a)
        assertFalse(res.changed)
        assertEquals("DUPLICATE", res.reason)
    }

    @Test
    fun claimedBeatsOpenAndTerminalDominates() {
        val open = baseRecord(version = 1, status = RecordStatus.OPEN)
        val claimed = baseRecord(version = 2, status = RecordStatus.CLAIMED, updatedAt = 2000L)
        val r1 = RecordMergeEngine.merge(open, claimed)
        assertTrue(r1.changed)
        assertEquals(RecordStatus.CLAIMED, r1.record.status)

        val staleOpen = baseRecord(version = 1, status = RecordStatus.OPEN, updatedAt = 500L)
        val r2 = RecordMergeEngine.merge(r1.record, staleOpen)
        assertFalse(r2.changed)
        assertEquals(RecordStatus.CLAIMED, r2.record.status)

        val fulfilled = baseRecord(version = 3, status = RecordStatus.FULFILLED, updatedAt = 3000L)
        val r3 = RecordMergeEngine.merge(r1.record, fulfilled)
        assertTrue(r3.changed)
        assertEquals(RecordStatus.FULFILLED, r3.record.status)

        val reopenAttempt = baseRecord(version = 9, status = RecordStatus.OPEN, updatedAt = 9000L)
        val r4 = RecordMergeEngine.merge(r3.record, reopenAttempt)
        assertEquals(RecordStatus.FULFILLED, r4.record.status)
        assertEquals("TERMINAL_HELD", r4.reason)
    }

    @Test
    fun criticalPriorityIsNeverDowngraded() {
        val crit = baseRecord(version = 1, priority = RecordPriority.CRITICAL)
        val normalNewer = baseRecord(version = 2, priority = RecordPriority.NORMAL, updatedAt = 5000L)
        val merged = RecordMergeEngine.merge(crit, normalNewer)
        assertEquals(RecordPriority.CRITICAL, merged.record.priority)
    }

    @Test
    fun syncedStateUpgradesWithoutChangingVersion() {
        val local = baseRecord(version = 1, syncState = SyncState.LOCAL_ONLY)
        val synced = baseRecord(version = 1, syncState = SyncState.SYNCED)
        val merged = RecordMergeEngine.merge(local, synced)
        assertTrue(merged.changed)
        assertEquals(SyncState.SYNCED, merged.record.syncState)
    }
}
