package com.pings.app

import com.pings.app.model.PriorityClassifier
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import org.junit.Assert.assertEquals
import org.junit.Test

class PriorityClassifierTest {

    @Test
    fun detectsEnglishAndIndianLanguageCriticalTriggers() {
        assertEquals(
            RecordPriority.CRITICAL,
            PriorityClassifier.classify("People trapped on roof", RecordKind.ADVISORY, RecordCategory.FLOOD)
        )
        assertEquals(
            RecordPriority.CRITICAL,
            PriorityClassifier.classify("यहाँ आग लगी है", RecordKind.RESOURCE_NEED, RecordCategory.WATER)
        )
        assertEquals(
            RecordPriority.CRITICAL,
            PriorityClassifier.classify("आणीबाणी मदत", RecordKind.ADVISORY, RecordCategory.HAZARD)
        )
        assertEquals(
            RecordPriority.NORMAL,
            PriorityClassifier.classify("Offering 50L sealed bottles", RecordKind.RESOURCE_OFFER, RecordCategory.WATER)
        )
    }

    @Test
    fun neverDowngradesCritical() {
        assertEquals(
            RecordPriority.CRITICAL,
            PriorityClassifier.mergePriority(RecordPriority.CRITICAL, RecordPriority.NORMAL)
        )
        assertEquals(
            RecordPriority.CRITICAL,
            PriorityClassifier.mergePriority(RecordPriority.NORMAL, RecordPriority.CRITICAL)
        )
    }
}
