/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Rewrites a classic pcap file keeping only packet headers: IP (v4/v6) plus TCP/UDP/ICMP headers,
 * never payload (so no message contents, and TLS stays as unreadable as it already was). Pure.
 * Link types handled: raw IP (101, 228, 229) and Ethernet (1); others keep [FALLBACK_SNAP] bytes.
 */
object Pcap {
    private val MAGIC_US = 0xa1b2c3d4.toInt()
    private val MAGIC_NS = 0xa1b23c4d.toInt()
    private const val GLOBAL = 24
    private const val RECORD = 16
    const val FALLBACK_SNAP = 64
    private const val MAX_PACKET = 262_144

    /** Returns how many packets were written. Throws [IllegalArgumentException] for a non-pcap input. */
    fun headersOnly(input: InputStream, output: OutputStream): Int {
        val din = DataInputStream(input)
        val g = ByteArray(GLOBAL).also { din.readFully(it) }
        val order = when (ByteBuffer.wrap(g, 0, 4).order(ByteOrder.BIG_ENDIAN).int) {
            MAGIC_US, MAGIC_NS -> ByteOrder.BIG_ENDIAN
            else -> ByteOrder.LITTLE_ENDIAN.also {
                val m = ByteBuffer.wrap(g, 0, 4).order(it).int
                require(m == MAGIC_US || m == MAGIC_NS) { "not a pcap file" }
            }
        }
        val gb = ByteBuffer.wrap(g).order(order)
        val link = gb.getInt(20)
        gb.putInt(16, MAX_HEADERS) // snaplen
        output.write(g)
        var n = 0
        val rec = ByteArray(RECORD)
        while (true) {
            try {
                din.readFully(rec)
            } catch (_: EOFException) {
                break
            }
            val rb = ByteBuffer.wrap(rec).order(order)
            val incl = rb.getInt(8)
            require(incl in 0..MAX_PACKET) { "damaged pcap record" }
            val data = ByteArray(incl).also { din.readFully(it) }
            val keep = headerLength(data, link).coerceAtMost(incl)
            rb.putInt(8, keep)
            output.write(rec)
            output.write(data, 0, keep)
            n++
        }
        output.flush()
        return n
    }

    /** Bytes of link + IP + transport headers in [p]. */
    fun headerLength(p: ByteArray, linkType: Int): Int {
        val off = when (linkType) {
            LINK_RAW, LINK_IPV4, LINK_IPV6 -> 0
            LINK_ETHERNET -> ETH
            else -> return FALLBACK_SNAP
        }
        if (p.size <= off) return p.size
        val version = (p[off].toInt() and 0xF0) shr 4
        val (ipLen, proto) = when (version) {
            4 -> ((p[off].toInt() and 0x0F) * 4) to (p.getOrNull(off + 9)?.toInt()?.and(0xFF) ?: 0)
            6 -> IPV6 to (p.getOrNull(off + 6)?.toInt()?.and(0xFF) ?: 0)
            else -> return minOf(p.size, FALLBACK_SNAP)
        }
        val t = off + ipLen
        val transport = when (proto) {
            TCP -> p.getOrNull(t + 12)?.let { ((it.toInt() and 0xF0) shr 4) * 4 } ?: 0
            UDP -> UDP_LEN
            ICMP, ICMP6 -> ICMP_LEN
            else -> 0
        }
        return minOf(p.size, t + transport)
    }

    private const val MAX_HEADERS = 128
    private const val LINK_ETHERNET = 1
    private const val LINK_RAW = 101
    private const val LINK_IPV4 = 228
    private const val LINK_IPV6 = 229
    private const val ETH = 14
    private const val IPV6 = 40
    private const val TCP = 6
    private const val UDP = 17
    private const val ICMP = 1
    private const val ICMP6 = 58
    private const val UDP_LEN = 8
    private const val ICMP_LEN = 8
}
