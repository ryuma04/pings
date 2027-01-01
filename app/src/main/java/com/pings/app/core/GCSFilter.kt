package com.pings.app.core

import java.security.MessageDigest
import kotlin.math.ceil
import kotlin.math.ln

/**
 * Golomb-Coded Set (GCS) filter adapted from Ping's GCSFilter.kt.
 * Lets nearby peers advertise hundreds of known (recordId, version) pairs in ~100-300 bytes
 * over constrained BLE / UDP links, requesting only missing or newer emergency updates.
 */
object GCSFilter {
    data class Params(
        val p: Int,
        val m: Long,
        val data: ByteArray
    )

    fun deriveP(targetFpr: Double): Int {
        val f = targetFpr.coerceIn(0.000001, 0.25)
        return ceil(ln(1.0 / f) / ln(2.0)).toInt().coerceAtLeast(1)
    }

    fun estimateMaxElementsForSize(bytes: Int, p: Int): Int {
        val bits = (bytes * 8).coerceAtLeast(8)
        val per = (p + 2).coerceAtLeast(3)
        return (bits / per).coerceAtLeast(1)
    }

    fun buildFilter(
        ids: List<ByteArray>,
        maxBytes: Int = 256,
        targetFpr: Double = 0.01
    ): Params {
        if (ids.isEmpty()) return Params(p = deriveP(targetFpr), m = 1L, data = ByteArray(0))
        val p = deriveP(targetFpr)
        val nCap = estimateMaxElementsForSize(maxBytes, p)
        var trimmedN = ids.size.coerceAtMost(nCap)

        var finalM = (trimmedN.toLong() shl p).coerceAtLeast(1L)
        var selected = ids.take(trimmedN)
        var mapped = selected.map { id ->
            val v = h64(id) % finalM
            if (v == 0L) 1L else v
        }.distinct().sorted()
        var encoded = encode(mapped, p)

        while (encoded.size > maxBytes && trimmedN > 0) {
            trimmedN = (trimmedN * 9) / 10
            if (trimmedN <= 0) break
            finalM = (trimmedN.toLong() shl p).coerceAtLeast(1L)
            selected = ids.take(trimmedN)
            mapped = selected.map { id ->
                val v = h64(id) % finalM
                if (v == 0L) 1L else v
            }.distinct().sorted()
            encoded = encode(mapped, p)
        }
        return Params(p = p, m = finalM, data = encoded)
    }

    fun decodeToSortedSet(p: Int, m: Long, data: ByteArray): LongArray {
        if (data.isEmpty() || m <= 0L || p <= 0) return LongArray(0)
        val values = ArrayList<Long>()
        val reader = BitReader(data)
        var acc = 0L
        while (!reader.eof()) {
            var q = 0L
            while (true) {
                val b = reader.readBit() ?: break
                if (b == 1) q++ else break
            }
            if (reader.lastWasEOF) break
            val r = reader.readBits(p) ?: break
            val x = (q shl p) + r + 1
            acc += x
            if (acc >= m) break
            values.add(acc)
        }
        return values.toLongArray()
    }

    fun mightContain(sortedValues: LongArray, m: Long, candidateId: ByteArray): Boolean {
        if (sortedValues.isEmpty() || m <= 0L) return false
        val v = h64(candidateId) % m
        val target = if (v == 0L) 1L else v
        var lo = 0
        var hi = sortedValues.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val cur = sortedValues[mid]
            if (cur == target) return true
            if (cur < target) lo = mid + 1 else hi = mid - 1
        }
        return false
    }

    private fun h64(id16: ByteArray): Long {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(id16)
        val d = md.digest()
        var x = 0L
        for (i in 0 until 8) {
            x = (x shl 8) or (d[i].toLong() and 0xFF)
        }
        return x and 0x7fff_ffff_ffff_ffffL
    }

    private fun encode(sorted: List<Long>, p: Int): ByteArray {
        val bw = BitWriter()
        var prev = 0L
        val mask = (1L shl p) - 1L
        for (v in sorted) {
            val delta = v - prev
            prev = v
            val q = (delta - 1) ushr p
            val r = (delta - 1) and mask
            repeat(q.toInt()) { bw.writeBit(1) }
            bw.writeBit(0)
            bw.writeBits(r, p)
        }
        return bw.toByteArray()
    }

    private class BitWriter {
        private val buf = ArrayList<Byte>()
        private var cur = 0
        private var nbits = 0
        fun writeBit(bit: Int) {
            cur = (cur shl 1) or (bit and 1)
            nbits++
            if (nbits == 8) {
                buf.add(cur.toByte())
                cur = 0
                nbits = 0
            }
        }
        fun writeBits(value: Long, count: Int) {
            for (i in count - 1 downTo 0) {
                writeBit(((value ushr i) and 1L).toInt())
            }
        }
        fun toByteArray(): ByteArray {
            if (nbits > 0) buf.add((cur shl (8 - nbits)).toByte())
            return buf.toByteArray()
        }
    }

    private class BitReader(private val data: ByteArray) {
        private var i = 0
        private var nleft = 8
        private var cur = if (data.isNotEmpty()) (data[0].toInt() and 0xFF) else 0
        var lastWasEOF: Boolean = false
            private set
        fun eof() = i >= data.size
        fun readBit(): Int? {
            if (i >= data.size) {
                lastWasEOF = true
                return null
            }
            val bit = (cur ushr 7) and 1
            cur = (cur shl 1) and 0xFF
            nleft--
            if (nleft == 0) {
                i++
                if (i < data.size) {
                    cur = data[i].toInt() and 0xFF
                    nleft = 8
                }
            }
            return bit
        }
        fun readBits(count: Int): Long? {
            var v = 0L
            for (k in 0 until count) {
                val b = readBit() ?: return null
                v = (v shl 1) or b.toLong()
            }
            return v
        }
    }
}
