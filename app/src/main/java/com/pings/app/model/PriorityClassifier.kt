package com.pings.app.model

/**
 * Zero-model, deterministic emergency priority classifier adapted from iTantra's PriorityClassifier.
 * Uses a ~1 KB keyword list across English and 9 Indian languages so no ML/speech models are needed.
 *
 * Golden rule: automatic keywords OR manual SOS override can raise priority to CRITICAL,
 * and nothing may silently downgrade a CRITICAL record back to NORMAL.
 */
object PriorityClassifier {

    private val CRITICAL_TRIGGERS: List<String> = listOf(
        // English
        "mayday", "emergency", "sos", "critical", "casualty", "fire", "attack",
        "trapped", "collapsed", "unconscious", "bleeding", "drowning", "cardiac",
        "heart attack", "oxygen", "insulin", "urgent rescue", "severe",
        // Hindi
        "आपातकाल", "खतरा", "आग", "हमला", "बचाओ", "मदद", "फंसे",
        // Tamil
        "அவசரம்", "ஆபத்து", "தீ", "தாக்குதல்",
        // Marathi
        "आणीबाणी", "धोका", "आग", "हल्ला", "वाचवा",
        // Bengali
        "জরুরি অবস্থা", "আগুন", "বিপদ", "হামলা",
        // Telugu
        "అత్యవసర", "మంటలు", "ప్రమాదం", "దాడి",
        // Kannada
        "ಬೆಂಕಿ", "ಅಪಾಯ", "ದಾಳಿ",
        // Gujarati
        "કટોકટી", "આગ", "જોખમ", "હુમલો",
        // Malayalam
        "അപകടം", "തീ", "ആക്രമണം", "അടിയന്തിരം",
        // Odia
        "ନିଆଁ", "ବିପଦ", "ଆକ୍ରମଣ"
    )

    fun classify(
        text: String,
        kind: RecordKind,
        category: RecordCategory,
        manualCritical: Boolean = false
    ): RecordPriority {
        if (manualCritical || kind == RecordKind.SOS) return RecordPriority.CRITICAL
        if (category == RecordCategory.FIRE || category == RecordCategory.RESCUE) {
            if (kind != RecordKind.RESOURCE_OFFER) return RecordPriority.CRITICAL
        }
        val haystack = text.lowercase()
        return if (CRITICAL_TRIGGERS.any { haystack.contains(it) }) {
            RecordPriority.CRITICAL
        } else {
            RecordPriority.NORMAL
        }
    }

    /** Non-downgradable priority merge: CRITICAL always dominates NORMAL. */
    fun mergePriority(a: RecordPriority, b: RecordPriority): RecordPriority {
        return if (a == RecordPriority.CRITICAL || b == RecordPriority.CRITICAL) {
            RecordPriority.CRITICAL
        } else {
            RecordPriority.NORMAL
        }
    }
}
