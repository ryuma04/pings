package com.pings.app

import com.pings.app.core.ResourceMatcher
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.Geohash
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceMatcherTest {

    private fun rec(
        id: String,
        kind: RecordKind,
        cat: RecordCategory,
        lat: Double,
        lon: Double,
        priority: RecordPriority = RecordPriority.NORMAL,
        status: RecordStatus = RecordStatus.OPEN
    ) = EmergencyRecord(
        recordId = id,
        originNodeId = "NODE$id",
        originLabel = "Label-$id",
        kind = kind,
        category = cat,
        priority = priority,
        status = status,
        title = "$kind $cat",
        latitude = lat,
        longitude = lon,
        geohash = Geohash.encode(lat, lon, 6),
        createdAt = 1000L,
        updatedAt = 1000L,
        expiresAt = 9_999_999_999_999L
    )

    @Test
    fun pairsSameCategoryAndRanksCriticalNearbyFirst() {
        val needCrit = rec("n1", RecordKind.RESOURCE_NEED, RecordCategory.WATER, 18.9690, 72.8312, RecordPriority.CRITICAL)
        val offerNear = rec("o1", RecordKind.RESOURCE_OFFER, RecordCategory.WATER, 18.9695, 72.8315)
        val offerFar = rec("o2", RecordKind.RESOURCE_OFFER, RecordCategory.WATER, 19.0500, 72.8800)
        val offerFood = rec("o3", RecordKind.RESOURCE_OFFER, RecordCategory.FOOD, 18.9691, 72.8313)
        val offerClosed = rec("o4", RecordKind.RESOURCE_OFFER, RecordCategory.WATER, 18.9691, 72.8313, status = RecordStatus.FULFILLED)

        val matches = ResourceMatcher.findMatches(listOf(needCrit, offerNear, offerFar, offerFood, offerClosed))
        assertEquals(2, matches.size)
        assertEquals("o1", matches[0].offer.recordId)
        assertTrue(matches[0].score > matches[1].score)
    }
}
