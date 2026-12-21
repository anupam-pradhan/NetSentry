/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Socks5Test {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun `greeting lists offered methods`() {
        val b = bytes(5, 2, 0, 2)
        assertEquals(Parsed.Done(setOf(0, 2), 4), Socks5.parseGreeting(b, b.size))
    }

    @Test
    fun `partial greeting needs more`() {
        assertEquals(Parsed.NeedMore, Socks5.parseGreeting(bytes(5), 1))
        assertEquals(Parsed.NeedMore, Socks5.parseGreeting(bytes(5, 2, 0), 3))
    }

    @Test
    fun `wrong version or no methods is bad`() {
        assertEquals(Parsed.Bad(-1), Socks5.parseGreeting(bytes(4, 1, 0), 3))
        assertEquals(Parsed.Bad(-1), Socks5.parseGreeting(bytes(5, 0), 2))
    }

    @Test
    fun `password login wins and no-auth needs proof`() {
        assertEquals(Socks5.USER_PASS, Socks5.pickMethod(setOf(0, 2), noAuthAllowed = false))
        assertEquals(Socks5.NO_AUTH, Socks5.pickMethod(setOf(0), noAuthAllowed = true))
        assertEquals(Socks5.NO_METHOD, Socks5.pickMethod(setOf(0), noAuthAllowed = false))
        assertEquals(Socks5.NO_METHOD, Socks5.pickMethod(setOf(1), noAuthAllowed = true))
    }

    @Test
    fun `auth reads username and password`() {
        val b = bytes(1, 2, 'n'.code, 's'.code, 3, 'a'.code, 'b'.code, 'c'.code)
        assertEquals(Parsed.Done("ns" to "abc", 8), Socks5.parseAuth(b, b.size))
        assertEquals(Parsed.NeedMore, Socks5.parseAuth(b, 5))
        assertEquals(Parsed.Bad(-1), Socks5.parseAuth(bytes(5, 0, 0), 3))
    }

    @Test
    fun `connect to IPv4`() {
        val b = bytes(5, 1, 0, 1, 93, 184, 216, 34, 0x01, 0xBB, 0xAA) // one extra byte of payload
        val p = Socks5.parseRequest(b, b.size) as Parsed.Done
        assertEquals("93.184.216.34", p.value.address?.hostAddress)
        assertNull(p.value.name)
        assertEquals(443, p.value.port)
        assertEquals(10, p.consumed)
    }

    @Test
    fun `connect to IPv6`() {
        val b = ByteArray(22).also {
            it[0] = 5; it[1] = 1; it[3] = 4; it[4] = 0x20; it[5] = 0x01; it[19] = 1; it[20] = 0; it[21] = 80
        }
        val p = Socks5.parseRequest(b, b.size) as Parsed.Done
        assertEquals(16, p.value.address?.address?.size)
        assertEquals(80, p.value.port)
        assertEquals(22, p.consumed)
    }

    @Test
    fun `connect to a name`() {
        val name = "example.com"
        val b = bytes(5, 1, 0, 3, name.length) + name.toByteArray() + bytes(0x1F, 0x90)
        val p = Socks5.parseRequest(b, b.size) as Parsed.Done
        assertEquals(name, p.value.name)
        assertNull(p.value.address)
        assertEquals(8080, p.value.port)
        assertEquals(b.size, p.consumed)
        assertEquals(Parsed.NeedMore, Socks5.parseRequest(b, b.size - 1))
        assertEquals(Parsed.NeedMore, Socks5.parseRequest(b, 4))
    }

    @Test
    fun `only CONNECT and known address types`() {
        assertEquals(Parsed.Bad(Socks5.REPLY_CMD_UNSUPPORTED), Socks5.parseRequest(bytes(5, 3, 0, 1), 4)) // UDP ASSOCIATE
        assertEquals(Parsed.Bad(Socks5.REPLY_ATYP_UNSUPPORTED), Socks5.parseRequest(bytes(5, 1, 0, 9), 4))
        assertEquals(Parsed.Bad(Socks5.REPLY_FAILURE), Socks5.parseRequest(bytes(5, 1, 0, 3, 0, 0, 80), 7))
    }

    @Test
    fun `replies are well formed`() {
        assertArrayEquals(bytes(5, 2), Socks5.methodReply(Socks5.USER_PASS))
        assertArrayEquals(bytes(1, 0), Socks5.authReply(true))
        assertArrayEquals(bytes(5, 0, 0, 1, 0, 0, 0, 0, 0, 0), Socks5.reply(Socks5.REPLY_OK))
    }
}
