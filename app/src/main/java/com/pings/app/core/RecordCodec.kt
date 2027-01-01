package com.pings.app.core

import com.google.gson.Gson
import com.pings.app.model.EmergencyRecord
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.model.RecordPriority
import com.pings.app.model.RecordStatus
import com.pings.app.model.SyncState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets

/**
 * Compact wire framing for Pings packets.
 *
 * Frame layout:
 * - Magic: 2 bytes ("PG" = 0x50, 0x47)
 * - Version: 1 byte (0x01)
 * - FrameType: 1 byte (0x01 = RECORD, 0x02 = GOSSIP_DIGEST, 0x03 = HELLO)
 * - Body: frame-specific compact binary bytes
 *
 * Record encoding uses numeric enum codes + bounded UTF-8 strings (inspired by iTantra's low-airtime
 * design) so packets stay tiny over BLE while retaining full emergency coordination structure.
 */
object RecordCodec {
    private const val MAGIC_0: Byte = 0x50 // 'P'
    private const val MAGIC_1: Byte = 0x47 // 'G'
    private const val VERSION: Byte = 0x01

    const val FRAME_RECORD: Byte = 0x01
    const val FRAME_GOSSIP_DIGEST: Byte = 0x02
    const val FRAME_HELLO: Byte = 0x03

    val gson: Gson = Gson()

    sealed class DecodedFrame {
        data class RecordFrame(val record: EmergencyRecord) : DecodedFrame()
        data class GossipDigestFrame(
            val senderNodeId: String,
            val senderLabel: String,
            val gcsP: Int,
            val gcsM: Long,
            val filterData: ByteArray
        ) : DecodedFrame()

        data class HelloFrame(
            val nodeId: String,
            val label: String,
            val recordCount: Int
        ) : DecodedFrame()
    }

    fun encodeRecordFrame(record: EmergencyRecord): ByteArray {
        val baos = ByteArrayOutputStream(160)
        DataOutputStream(baos).use { out ->
            out.writeByte(MAGIC_0.toInt())
            out.writeByte(MAGIC_1.toInt())
            out.writeByte(VERSION.toInt())
            out.writeByte(FRAME_RECORD.toInt())

            writeStr(out, record.recordId, 64)
            writeStr(out, record.originNodeId, 16)
            writeStr(out, record.originLabel, 24)

            val flags = (record.kind.code and 0x0F) or
                ((record.status.code and 0x03) shl 4) or
                ((record.priority.code and 0x01) shl 6) or
                (if (record.latitude != null && record.longitude != null) 0x80 else 0)
            out.writeByte(flags)
            out.writeByte(record.category.code)
            out.writeByte(record.batteryPct.coerceIn(-1, 100))
            out.writeByte(record.ttl.coerceIn(0, 32))
            out.writeByte(record.hopCount.coerceIn(0, 127))
            out.writeShort(record.version.coerceIn(1, 65535))

            writeStr(out, record.title, 80)
            writeStr(out, record.details, 200)
            writeStr(out, record.quantity, 40)

            if (record.latitude != null && record.longitude != null) {
                out.writeInt((record.latitude * 1_000_000).toInt())
                out.writeInt((record.longitude * 1_000_000).toInt())
            }
            writeStr(out, record.geohash, 12)

            out.writeLong(record.createdAt)
            out.writeLong(record.updatedAt)
            out.writeLong(record.expiresAt)

            val path = record.relayPath.takeLast(12)
            out.writeByte(path.size)
            path.forEach { writeStr(out, it, 16) }

            val hasClaim = !record.claimedByNodeId.isNullOrEmpty()
            out.writeBoolean(hasClaim)
            if (hasClaim) {
                writeStr(out, record.claimedByNodeId.orEmpty(), 16)
                writeStr(out, record.claimedByLabel.orEmpty(), 24)
            }
        }
        return baos.toByteArray()
    }

    fun encodeGossipDigestFrame(
        senderNodeId: String,
        senderLabel: String,
        params: GCSFilter.Params
    ): ByteArray {
        val baos = ByteArrayOutputStream(64 + params.data.size)
        DataOutputStream(baos).use { out ->
            out.writeByte(MAGIC_0.toInt())
            out.writeByte(MAGIC_1.toInt())
            out.writeByte(VERSION.toInt())
            out.writeByte(FRAME_GOSSIP_DIGEST.toInt())
            writeStr(out, senderNodeId, 16)
            writeStr(out, senderLabel, 24)
            out.writeByte(params.p)
            out.writeLong(params.m)
            out.writeShort(params.data.size)
            out.write(params.data)
        }
        return baos.toByteArray()
    }

    fun encodeHelloFrame(nodeId: String, label: String, recordCount: Int): ByteArray {
        val baos = ByteArrayOutputStream(48)
        DataOutputStream(baos).use { out ->
            out.writeByte(MAGIC_0.toInt())
            out.writeByte(MAGIC_1.toInt())
            out.writeByte(VERSION.toInt())
            out.writeByte(FRAME_HELLO.toInt())
            writeStr(out, nodeId, 16)
            writeStr(out, label, 24)
            out.writeShort(recordCount.coerceIn(0, 65535))
        }
        return baos.toByteArray()
    }

    fun decodeFrame(bytes: ByteArray): DecodedFrame? {
        if (bytes.size < 4) return null
        return try {
            DataInputStream(ByteArrayInputStream(bytes)).use { inp ->
                val m0 = inp.readByte()
                val m1 = inp.readByte()
                val ver = inp.readByte()
                val type = inp.readByte()
                if (m0 != MAGIC_0 || m1 != MAGIC_1 || ver != VERSION) return null

                when (type) {
                    FRAME_RECORD -> decodeRecordBody(inp)
                    FRAME_GOSSIP_DIGEST -> {
                        val senderNodeId = readStr(inp, 16)
                        val senderLabel = readStr(inp, 24)
                        val p = inp.readUnsignedByte()
                        val m = inp.readLong()
                        val len = inp.readUnsignedShort()
                        if (len > 4096) return null
                        val data = ByteArray(len)
                        inp.readFully(data)
                        DecodedFrame.GossipDigestFrame(senderNodeId, senderLabel, p, m, data)
                    }
                    FRAME_HELLO -> {
                        val nodeId = readStr(inp, 16)
                        val label = readStr(inp, 24)
                        val count = inp.readUnsignedShort()
                        DecodedFrame.HelloFrame(nodeId, label, count)
                    }
                    else -> null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeRecordBody(inp: DataInputStream): DecodedFrame.RecordFrame {
        val recordId = readStr(inp, 64)
        val originNodeId = readStr(inp, 16)
        val originLabel = readStr(inp, 24)

        val flags = inp.readUnsignedByte()
        val kind = RecordKind.fromCode(flags and 0x0F)
        val status = RecordStatus.fromCode((flags ushr 4) and 0x03)
        val priority = RecordPriority.fromCode((flags ushr 6) and 0x01)
        val hasCoords = (flags and 0x80) != 0

        val category = RecordCategory.fromCode(inp.readUnsignedByte())
        val batteryPct = inp.readByte().toInt()
        val ttl = inp.readUnsignedByte()
        val hopCount = inp.readUnsignedByte()
        val version = inp.readUnsignedShort()

        val title = readStr(inp, 80)
        val details = readStr(inp, 200)
        val quantity = readStr(inp, 40)

        val lat = if (hasCoords) inp.readInt() / 1_000_000.0 else null
        val lon = if (hasCoords) inp.readInt() / 1_000_000.0 else null
        val geohash = readStr(inp, 12)

        val createdAt = inp.readLong()
        val updatedAt = inp.readLong()
        val expiresAt = inp.readLong()

        val pathLen = inp.readUnsignedByte().coerceAtMost(12)
        val path = (0 until pathLen).map { readStr(inp, 16) }

        val hasClaim = inp.readBoolean()
        val claimedById = if (hasClaim) readStr(inp, 16) else null
        val claimedByLabel = if (hasClaim) readStr(inp, 24) else null

        val record = EmergencyRecord(
            recordId = recordId,
            originNodeId = originNodeId,
            originLabel = originLabel,
            kind = kind,
            category = category,
            priority = priority,
            status = status,
            title = title,
            details = details,
            quantity = quantity,
            latitude = lat,
            longitude = lon,
            geohash = geohash,
            batteryPct = batteryPct,
            createdAt = createdAt,
            updatedAt = updatedAt,
            expiresAt = expiresAt,
            version = version,
            ttl = ttl,
            hopCount = hopCount,
            relayPath = path,
            claimedByNodeId = claimedById,
            claimedByLabel = claimedByLabel,
            syncState = SyncState.RELAYED
        )
        return DecodedFrame.RecordFrame(record)
    }

    /** Stable 16-byte key representing a specific (recordId, version) pair for GCS gossip sync. */
    fun versionKey(recordId: String, version: Int): ByteArray {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update("$recordId:$version".toByteArray(StandardCharsets.UTF_8))
        return md.digest().copyOf(16)
    }

    private fun writeStr(out: DataOutputStream, value: String, maxBytes: Int) {
        val raw = value.toByteArray(StandardCharsets.UTF_8)
        val truncated = if (raw.size > maxBytes) raw.copyOf(maxBytes) else raw
        out.writeShort(truncated.size)
        out.write(truncated)
    }

    private fun readStr(inp: DataInputStream, maxBytes: Int): String {
        val len = inp.readUnsignedShort()
        if (len > maxBytes) throw IllegalArgumentException("Field exceeds limit: $len > $maxBytes")
        val buf = ByteArray(len)
        inp.readFully(buf)
        return String(buf, StandardCharsets.UTF_8)
    }
}
