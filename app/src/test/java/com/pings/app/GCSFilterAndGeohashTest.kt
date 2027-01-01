package com.pings.app

import com.pings.app.core.GCSFilter
import com.pings.app.core.RecordCodec
import com.pings.app.model.Geohash
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GCSFilterAndGeohashTest {

    @Test
    fun gcsFilterMatchesInsertedKeysAndRejectsOthers() {
        val inserted = (1..25).map { RecordCodec.versionKey("rec-$it", 1) }
        val params = GCSFilter.buildFilter(inserted, maxBytes = 256, targetFpr = 0.01)
        val decoded = GCSFilter.decodeToSortedSet(params.p, params.m, params.data)
        inserted.forEach { key ->
            assertTrue(GCSFilter.mightContain(decoded, params.m, key))
        }
        val missing = (1000..1020).map { RecordCodec.versionKey("missing-$it", 9) }
        val falsePositives = missing.count { GCSFilter.mightContain(decoded, params.m, it) }
        assertTrue("Too many false positives: $falsePositives", falsePositives <= 2)
    }

    @Test
    fun geohashAndDistanceWorkAccurately() {
        val gh = Geohash.encode(18.9690, 72.8312, 6)
        assertEquals(6, gh.length)
        val neighbors = Geohash.neighborsSamePrecision(gh)
        assertEquals(8, neighbors.size)
        val dist = Geohash.distanceMeters(18.9690, 72.8312, 18.9708, 72.8331)
        assertTrue("Expected ~280m, got $dist", dist in 200.0..400.0)
        assertFalse(Geohash.formatDistance(dist).isBlank())
    }
}
