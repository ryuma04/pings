package com.pings.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.PeerInfo
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import com.pings.app.model.RelayLogEntry
import com.pings.app.model.SyncState

/**
 * Persistent SQLite store (zero KSP/Room overhead) ensuring emergency broadcasts,
 * resource offers/needs, peer sightings, and relay logs survive restarts and offline carry-forward.
 */
class EmergencyDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE records (
                record_id TEXT PRIMARY KEY,
                origin_node_id TEXT NOT NULL,
                origin_label TEXT NOT NULL,
                kind INTEGER NOT NULL,
                category INTEGER NOT NULL,
                priority INTEGER NOT NULL,
                status INTEGER NOT NULL,
                title TEXT NOT NULL,
                details TEXT NOT NULL,
                quantity TEXT NOT NULL,
                latitude REAL,
                longitude REAL,
                geohash TEXT NOT NULL,
                battery_pct INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                expires_at INTEGER NOT NULL,
                version INTEGER NOT NULL,
                ttl INTEGER NOT NULL,
                hop_count INTEGER NOT NULL,
                relay_path TEXT NOT NULL,
                claimed_by_node_id TEXT,
                claimed_by_label TEXT,
                sync_state INTEGER NOT NULL,
                source_transport TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE relay_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                record_id TEXT NOT NULL,
                summary TEXT NOT NULL,
                transport TEXT NOT NULL,
                direction TEXT NOT NULL,
                hop_path TEXT NOT NULL,
                timestamp INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE peers (
                node_id TEXT PRIMARY KEY,
                label TEXT NOT NULL,
                transport TEXT NOT NULL,
                last_seen_at INTEGER NOT NULL,
                rssi INTEGER
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS records")
        db.execSQL("DROP TABLE IF EXISTS relay_log")
        db.execSQL("DROP TABLE IF EXISTS peers")
        onCreate(db)
    }

    fun upsertRecord(record: EmergencyRecord) {
        val values = ContentValues().apply {
            put("record_id", record.recordId)
            put("origin_node_id", record.originNodeId)
            put("origin_label", record.originLabel)
            put("kind", record.kind.code)
            put("category", record.category.code)
            put("priority", record.priority.code)
            put("status", record.status.code)
            put("title", record.title)
            put("details", record.details)
            put("quantity", record.quantity)
            if (record.latitude != null) put("latitude", record.latitude) else putNull("latitude")
            if (record.longitude != null) put("longitude", record.longitude) else putNull("longitude")
            put("geohash", record.geohash)
            put("battery_pct", record.batteryPct)
            put("created_at", record.createdAt)
            put("updated_at", record.updatedAt)
            put("expires_at", record.expiresAt)
            put("version", record.version)
            put("ttl", record.ttl)
            put("hop_count", record.hopCount)
            put("relay_path", record.relayPath.joinToString(","))
            if (record.claimedByNodeId != null) put("claimed_by_node_id", record.claimedByNodeId) else putNull("claimed_by_node_id")
            if (record.claimedByLabel != null) put("claimed_by_label", record.claimedByLabel) else putNull("claimed_by_label")
            put("sync_state", record.syncState.code)
            put("source_transport", record.sourceTransport)
        }
        writableDatabase.insertWithOnConflict("records", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getRecord(recordId: String): EmergencyRecord? {
        readableDatabase.rawQuery("SELECT * FROM records WHERE record_id = ? LIMIT 1", arrayOf(recordId)).use { c ->
            return if (c.moveToFirst()) c.toRecord() else null
        }
    }

    fun getAllRecords(): List<EmergencyRecord> {
        val out = mutableListOf<EmergencyRecord>()
        readableDatabase.rawQuery("SELECT * FROM records ORDER BY priority DESC, updated_at DESC", null).use { c ->
            while (c.moveToNext()) out.add(c.toRecord())
        }
        return out
    }

    fun getUnsyncedRecords(): List<EmergencyRecord> {
        val out = mutableListOf<EmergencyRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM records WHERE sync_state != ? ORDER BY priority DESC, updated_at ASC",
            arrayOf(SyncState.SYNCED.code.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(c.toRecord())
        }
        return out
    }

    fun insertRelayLog(entry: RelayLogEntry) {
        val values = ContentValues().apply {
            put("record_id", entry.recordId)
            put("summary", entry.summary)
            put("transport", entry.transport)
            put("direction", entry.direction)
            put("hop_path", entry.hopPath)
            put("timestamp", entry.timestamp)
        }
        writableDatabase.insert("relay_log", null, values)
        // Keep table bounded for long emergency deployments
        writableDatabase.execSQL(
            "DELETE FROM relay_log WHERE id NOT IN (SELECT id FROM relay_log ORDER BY timestamp DESC LIMIT 150)"
        )
    }

    fun getRelayLogs(limit: Int = 80): List<RelayLogEntry> {
        val out = mutableListOf<RelayLogEntry>()
        readableDatabase.rawQuery("SELECT * FROM relay_log ORDER BY timestamp DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) {
                out.add(
                    RelayLogEntry(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        recordId = c.getString(c.getColumnIndexOrThrow("record_id")),
                        summary = c.getString(c.getColumnIndexOrThrow("summary")),
                        transport = c.getString(c.getColumnIndexOrThrow("transport")),
                        direction = c.getString(c.getColumnIndexOrThrow("direction")),
                        hopPath = c.getString(c.getColumnIndexOrThrow("hop_path")),
                        timestamp = c.getLong(c.getColumnIndexOrThrow("timestamp"))
                    )
                )
            }
        }
        return out
    }

    fun upsertPeer(peer: PeerInfo) {
        val values = ContentValues().apply {
            put("node_id", peer.nodeId)
            put("label", peer.label)
            put("transport", peer.transport)
            put("last_seen_at", peer.lastSeenAt)
            if (peer.rssi != null) put("rssi", peer.rssi) else putNull("rssi")
        }
        writableDatabase.insertWithOnConflict("peers", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getPeers(): List<PeerInfo> {
        val out = mutableListOf<PeerInfo>()
        readableDatabase.rawQuery("SELECT * FROM peers ORDER BY last_seen_at DESC LIMIT 50", null).use { c ->
            while (c.moveToNext()) {
                val rssiIdx = c.getColumnIndexOrThrow("rssi")
                out.add(
                    PeerInfo(
                        nodeId = c.getString(c.getColumnIndexOrThrow("node_id")),
                        label = c.getString(c.getColumnIndexOrThrow("label")),
                        transport = c.getString(c.getColumnIndexOrThrow("transport")),
                        lastSeenAt = c.getLong(c.getColumnIndexOrThrow("last_seen_at")),
                        rssi = if (c.isNull(rssiIdx)) null else c.getInt(rssiIdx)
                    )
                )
            }
        }
        return out
    }

    fun clearAll() {
        writableDatabase.delete("records", null, null)
        writableDatabase.delete("relay_log", null, null)
        writableDatabase.delete("peers", null, null)
    }

    private fun Cursor.toRecord(): EmergencyRecord {
        val latIdx = getColumnIndexOrThrow("latitude")
        val lonIdx = getColumnIndexOrThrow("longitude")
        val claimIdIdx = getColumnIndexOrThrow("claimed_by_node_id")
        val claimLabelIdx = getColumnIndexOrThrow("claimed_by_label")
        val pathRaw = getString(getColumnIndexOrThrow("relay_path"))
        return EmergencyRecord(
            recordId = getString(getColumnIndexOrThrow("record_id")),
            originNodeId = getString(getColumnIndexOrThrow("origin_node_id")),
            originLabel = getString(getColumnIndexOrThrow("origin_label")),
            kind = RecordKind.fromCode(getInt(getColumnIndexOrThrow("kind"))),
            category = RecordCategory.fromCode(getInt(getColumnIndexOrThrow("category"))),
            priority = RecordPriority.fromCode(getInt(getColumnIndexOrThrow("priority"))),
            status = RecordStatus.fromCode(getInt(getColumnIndexOrThrow("status"))),
            title = getString(getColumnIndexOrThrow("title")),
            details = getString(getColumnIndexOrThrow("details")),
            quantity = getString(getColumnIndexOrThrow("quantity")),
            latitude = if (isNull(latIdx)) null else getDouble(latIdx),
            longitude = if (isNull(lonIdx)) null else getDouble(lonIdx),
            geohash = getString(getColumnIndexOrThrow("geohash")),
            batteryPct = getInt(getColumnIndexOrThrow("battery_pct")),
            createdAt = getLong(getColumnIndexOrThrow("created_at")),
            updatedAt = getLong(getColumnIndexOrThrow("updated_at")),
            expiresAt = getLong(getColumnIndexOrThrow("expires_at")),
            version = getInt(getColumnIndexOrThrow("version")),
            ttl = getInt(getColumnIndexOrThrow("ttl")),
            hopCount = getInt(getColumnIndexOrThrow("hop_count")),
            relayPath = pathRaw.split(",").filter { it.isNotBlank() },
            claimedByNodeId = if (isNull(claimIdIdx)) null else getString(claimIdIdx),
            claimedByLabel = if (isNull(claimLabelIdx)) null else getString(claimLabelIdx),
            syncState = SyncState.fromCode(getInt(getColumnIndexOrThrow("sync_state"))),
            sourceTransport = getString(getColumnIndexOrThrow("source_transport"))
        )
    }

    companion object {
        private const val DB_NAME = "pings_emergency.db"
        private const val DB_VERSION = 1
    }
}
