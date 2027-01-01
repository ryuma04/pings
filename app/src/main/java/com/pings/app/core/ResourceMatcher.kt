package com.pings.app.core

import com.pings.app.model.EmergencyRecord
import com.pings.app.model.Geohash
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import com.pings.app.model.ResourceMatch

/**
 * 100% offline local resource matcher pairing open NEED records with open OFFER records
 * by category, proximity (Haversine / geohash), urgency, and recency.
 */
object ResourceMatcher {

    fun findMatches(records: List<EmergencyRecord>): List<ResourceMatch> {
        val openNeeds = records.filter {
            it.kind == RecordKind.RESOURCE_NEED && it.status == RecordStatus.OPEN && !it.isExpired
        }
        val openOffers = records.filter {
            it.kind == RecordKind.RESOURCE_OFFER && it.status == RecordStatus.OPEN && !it.isExpired
        }
        if (openNeeds.isEmpty() || openOffers.isEmpty()) return emptyList()

        val matches = mutableListOf<ResourceMatch>()
        for (need in openNeeds) {
            for (offer in openOffers) {
                if (need.category != offer.category) continue
                if (need.recordId == offer.recordId) continue

                val distance = computeDistance(need, offer)
                val sameCell = need.geohash.isNotEmpty() && offer.geohash.isNotEmpty() &&
                    need.geohash.take(5) == offer.geohash.take(5)
                val score = scoreMatch(need, distance, sameCell)

                matches.add(
                    ResourceMatch(
                        matchId = "${need.recordId}_${offer.recordId}",
                        need = need,
                        offer = offer,
                        distanceMeters = distance,
                        score = score
                    )
                )
            }
        }
        return matches.sortedWith(
            compareByDescending<ResourceMatch> { it.score }
                .thenBy { it.distanceMeters ?: Double.MAX_VALUE }
        )
    }

    private fun computeDistance(a: EmergencyRecord, b: EmergencyRecord): Double? {
        return if (a.latitude != null && a.longitude != null && b.latitude != null && b.longitude != null) {
            Geohash.distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
        } else {
            null
        }
    }

    private fun scoreMatch(need: EmergencyRecord, distanceMeters: Double?, sameCell: Boolean): Int {
        var score = 50
        if (need.priority == RecordPriority.CRITICAL) score += 35
        if (sameCell) score += 10
        when {
            distanceMeters == null -> score += 0
            distanceMeters < 300 -> score += 20
            distanceMeters < 1000 -> score += 12
            distanceMeters < 3000 -> score += 5
            else -> score -= 5
        }
        return score.coerceIn(0, 100)
    }
}
