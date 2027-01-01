package com.pings.app.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.pings.app.model.GuideEntry

/**
 * Loads tiny static offline survival guides bundled in assets/guides/ (reused from Ping's Lantern assets).
 * Zero ML models, ~20 KB total.
 */
object OfflineGuideLoader {
    private val files = listOf(
        "guides/first_aid_cpr.json",
        "guides/water_sanitation.json",
        "guides/disaster_survival.json"
    )

    private data class RawGuide(
        val id: String? = null,
        val title: String? = null,
        val category: String? = null,
        val summary: String? = null,
        val steps: List<String>? = null,
        val sourceManual: String? = null
    )

    fun loadAll(context: Context): List<GuideEntry> {
        val gson = Gson()
        val type = object : TypeToken<List<RawGuide>>() {}.type
        val out = mutableListOf<GuideEntry>()
        files.forEach { path ->
            try {
                val json = context.assets.open(path).bufferedReader().use { it.readText() }
                val raw: List<RawGuide> = gson.fromJson(json, type) ?: emptyList()
                raw.forEach { g ->
                    if (!g.title.isNullOrBlank()) {
                        out.add(
                            GuideEntry(
                                id = g.id ?: g.title,
                                title = g.title,
                                category = (g.category ?: "GUIDE").replace("_", " "),
                                summary = g.summary.orEmpty(),
                                steps = g.steps ?: emptyList(),
                                sourceManual = g.sourceManual.orEmpty()
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                // Skip unreadable asset gracefully
            }
        }
        return out
    }
}
