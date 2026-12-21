/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PcapTest {
    private fun ipv4Tcp(payload: Int): ByteArray {
        val p = ByteArray(20 + 20 + payload)
        p[0] = 0x45 // v4, IHL 5
        p[9] = 6 // TCP
        p[20 + 12] = 0x50 // data offset 5
        return p
    }

    @Test fun `header length of ipv4 tcp, udp and ipv6`() {
        assertEquals(40, Pcap.headerLength(ipv4Tcp(500), 101))
        val udp6 = ByteArray(40 + 8 + 100).also { it[0] = 0x60; it[6] = 17 }
        assertEquals(48, Pcap.headerLength(udp6, 101))
        assertEquals(Pcap.FALLBACK_SNAP, Pcap.headerLength(ByteArray(500), 999))
    }

    @Test fun `rewrite keeps headers only`() {
        val pkt = ipv4Tcp(1000)
        val buf = ByteBuffer.allocate(24 + 16 + pkt.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0xa1b2c3d4.toInt()).putShort(2).putShort(4).putInt(0).putInt(0).putInt(65535).putInt(101)
        buf.putInt(1).putInt(0).putInt(pkt.size).putInt(pkt.size).put(pkt)
        val out = ByteArrayOutputStream()
        assertEquals(1, Pcap.headersOnly(ByteArrayInputStream(buf.array()), out))
        val r = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(24 + 16 + 40, out.size())
        assertEquals(40, r.getInt(24 + 8))
        assertEquals(pkt.size, r.getInt(24 + 12))
    }
}
