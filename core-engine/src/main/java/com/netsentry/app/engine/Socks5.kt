/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import java.net.InetAddress

/** Result of parsing one SOCKS5 message from the start of a buffer. */
sealed interface Parsed<out T> {
    /** The message isn't complete yet; read more. */
    data object NeedMore : Parsed<Nothing>

    /** Unusable; [reply] is the SOCKS5 reply code to send before closing (or -1 for none). */
    data class Bad(val reply: Int) : Parsed<Nothing>

    data class Done<T>(val value: T, val consumed: Int) : Parsed<T>
}

/** Where a CONNECT goes: an IP address ([address]) or a name to resolve ([name]). */
data class Socks5Target(val address: InetAddress?, val name: String?, val port: Int)

/**
 * The server side of SOCKS5 (RFC 1928) as far as the speed relay needs it: greeting, optional
 * username/password (RFC 1929) and CONNECT.
 * Pure functions over a byte array, so they are unit-tested.
 */
object Socks5 {
    const val VERSION = 5
    const val NO_AUTH = 0
    const val USER_PASS = 2
    const val NO_METHOD = 0xFF
    const val REPLY_OK = 0
    const val REPLY_FAILURE = 1
    const val REPLY_NET_UNREACHABLE = 3
    const val REPLY_HOST_UNREACHABLE = 4
    const val REPLY_REFUSED = 5
    const val REPLY_CMD_UNSUPPORTED = 7
    const val REPLY_ATYP_UNSUPPORTED = 8
    private const val CMD_CONNECT = 1
    private const val ATYP_V4 = 1
    private const val ATYP_NAME = 3
    private const val ATYP_V6 = 4
    private const val V4_LEN = 4
    private const val V6_LEN = 16
    private const val AUTH_VERSION = 1
    private const val HEADER = 4 // VER CMD RSV ATYP
    private const val PORT_LEN = 2
    private const val BYTE = 0xFF
    private const val BITS = 8

    /** Greeting: VER NMETHODS METHODS... -> the methods the client offers. */
    fun parseGreeting(b: ByteArray, len: Int): Parsed<Set<Int>> {
        if (len < 2) return Parsed.NeedMore
        if (u(b, 0) != VERSION) return Parsed.Bad(-1)
        val n = u(b, 1)
        if (n == 0) return Parsed.Bad(-1)
        if (len < 2 + n) return Parsed.NeedMore
        return Parsed.Done((0 until n).map { u(b, 2 + it) }.toSet(), 2 + n)
    }

    /**
     * Username/password first (the relay checks a per-run secret), no-auth only when [noAuthAllowed]
     * (the caller proved the peer is NetSentry itself), else [NO_METHOD].
     */
    fun pickMethod(offered: Set<Int>, noAuthAllowed: Boolean): Int = when {
        USER_PASS in offered -> USER_PASS
        NO_AUTH in offered && noAuthAllowed -> NO_AUTH
        else -> NO_METHOD
    }

    /** RFC 1929: VER ULEN UNAME PLEN PASSWD -> (username, password). */
    fun parseAuth(b: ByteArray, len: Int): Parsed<Pair<String, String>> {
        if (len < 2) return Parsed.NeedMore
        if (u(b, 0) != AUTH_VERSION) return Parsed.Bad(-1)
        val ulen = u(b, 1)
        if (len < 2 + ulen + 1) return Parsed.NeedMore
        val plen = u(b, 2 + ulen)
        val total = 3 + ulen + plen
        if (len < total) return Parsed.NeedMore
        val user = String(b, 2, ulen, Charsets.UTF_8)
        val pass = String(b, 3 + ulen, plen, Charsets.UTF_8)
        return Parsed.Done(user to pass, total)
    }

    /** Request: VER CMD RSV ATYP DST.ADDR DST.PORT. Only CONNECT is accepted. */
    fun parseRequest(b: ByteArray, len: Int): Parsed<Socks5Target> {
        if (len < HEADER) return Parsed.NeedMore
        if (u(b, 0) != VERSION) return Parsed.Bad(REPLY_FAILURE)
        if (u(b, 1) != CMD_CONNECT) return Parsed.Bad(REPLY_CMD_UNSUPPORTED)
        val addrLen = when (u(b, 3)) {
            ATYP_V4 -> V4_LEN
            ATYP_V6 -> V6_LEN
            ATYP_NAME -> if (len < HEADER + 1) return Parsed.NeedMore else 1 + u(b, HEADER)
            else -> return Parsed.Bad(REPLY_ATYP_UNSUPPORTED)
        }
        val total = HEADER + addrLen + PORT_LEN
        if (len < total) return Parsed.NeedMore
        val port = (u(b, total - 2) shl BITS) or u(b, total - 1)
        val target = if (u(b, 3) == ATYP_NAME) {
            val name = String(b, HEADER + 1, addrLen - 1, Charsets.US_ASCII)
            if (name.isEmpty()) return Parsed.Bad(REPLY_FAILURE)
            Socks5Target(null, name, port)
        } else {
            Socks5Target(InetAddress.getByAddress(b.copyOfRange(HEADER, HEADER + addrLen)), null, port)
        }
        return Parsed.Done(target, total)
    }

    fun methodReply(method: Int) = byteArrayOf(VERSION.toByte(), method.toByte())

    fun authReply(ok: Boolean) = byteArrayOf(AUTH_VERSION.toByte(), if (ok) 0 else 1)

    /** A reply with bind address 0.0.0.0:0 (clients don't use it for CONNECT). */
    fun reply(code: Int) = byteArrayOf(VERSION.toByte(), code.toByte(), 0, ATYP_V4.toByte(), 0, 0, 0, 0, 0, 0)

    private fun u(b: ByteArray, i: Int) = b[i].toInt() and BYTE
}
