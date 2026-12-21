/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.util.Log
import com.netsentry.app.rules.SpeedLimit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.min

/** Live speed of one limited app, bytes per second over the last second. */
data class LiveSpeed(val downBytesPerSec: Long, val upBytesPerSec: Long)

/** What the UI reads: live speeds of limited apps while the VPN runs (empty otherwise). */
object SpeedMeter {
    internal val state = MutableStateFlow<Map<Int, LiveSpeed>>(emptyMap())

    /** uid -> live speed, updated once a second while the app has connections through the limiter. */
    val live: StateFlow<Map<Int, LiveSpeed>> = state.asStateFlow()
}

/**
 * Per-app speed limit: a small SOCKS5 relay (TCP CONNECT only) on 127.0.0.1 that firestack sends a
 * limited app's TCP flows to, one random port per app, each app sharing one download and one upload
 * [TokenBucket] across all its connections. One NIO selector thread does all the work: no busy loop
 * (it sleeps in select until data, a bucket refill or the once-a-second speed tick), 16 KB buffers each
 * way per connection, at most [MAX_CONNS] connections.
 *
 * Only NetSentry may use it: firestack logs in with a per-run secret ([proxyUrl]); a client offering no
 * login is accepted only if [isOwnPeer] proves it is NetSentry. Otherwise another app could use the open
 * port to leave through NetSentry, which is outside the VPN. Outbound sockets are [protect]ed.
 */
class SpeedRelay(
    private val protect: (Socket) -> Boolean,
    private val isOwnPeer: (SocketChannel) -> Boolean,
) {
    private val selector: Selector = Selector.open()
    private val tasks = ConcurrentLinkedQueue<Runnable>()
    private val ports = ConcurrentHashMap<Int, Int>()
    private val secret = ByteArray(SECRET_BYTES).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val resolver: ExecutorService = Executors.newFixedThreadPool(RESOLVER_THREADS) { r ->
        Thread(r, "speed-relay-dns").apply { isDaemon = true }
    }

    // Selector thread only.
    private val apps = HashMap<Int, App>()
    private val conns = HashSet<Conn>()
    private val parked = HashSet<Conn>()
    private var idlePublished = true

    @Volatile private var running = true
    private val thread = Thread(::loop, "speed-relay").apply { isDaemon = true }

    fun start() = thread.start()

    /** The proxy URL firestack dials for an app on [port]. */
    fun proxyUrl(port: Int) = "socks5://$USER:$secret@127.0.0.1:$port"

    /**
     * Makes the relay limit exactly these apps. A newly limited app gets its own port; an app already
     * limited keeps its port and gets the new rates at once. Returns uid -> port.
     */
    @Synchronized
    fun apply(limits: Map<Int, SpeedLimit>): Map<Int, Int> {
        (ports.keys - limits.keys).forEach { uid ->
            ports.remove(uid)
            post { removeApp(uid) }
        }
        limits.entries.take(MAX_APPS).forEach { (uid, limit) ->
            if (ports.containsKey(uid)) {
                post { apps[uid]?.setLimit(limit, System.nanoTime()) }
            } else {
                open(uid, limit)?.let { ports[uid] = it }
            }
        }
        return HashMap(ports)
    }

    fun stop() {
        running = false
        ports.clear()
        selector.wakeup()
        resolver.shutdownNow()
    }

    private fun open(uid: Int, limit: SpeedLimit): Int? = runCatching {
        val server = ServerSocketChannel.open()
        try {
            server.configureBlocking(false)
            server.bind(InetSocketAddress(LOOPBACK_V4, 0), BACKLOG) // IPv4: firestack dials 127.0.0.1
        } catch (e: IOException) {
            server.close()
            throw e
        }
        post {
            removeApp(uid)
            val app = App(uid, server, limit, System.nanoTime())
            apps[uid] = app
            server.register(selector, SelectionKey.OP_ACCEPT, app)
        }
        server.socket().localPort
    }.onFailure { Log.w(TAG, "listen for $uid", it) }.getOrNull()

    private fun post(task: Runnable) {
        tasks.add(task)
        selector.wakeup()
    }

    // ---- selector thread ----

    private fun loop() {
        var lastTick = System.nanoTime()
        while (running) {
            val timeout = timeoutMs(System.nanoTime(), lastTick)
            try {
                if (timeout == 0L) selector.select() else selector.select(timeout)
            } catch (e: IOException) {
                Log.w(TAG, "select", e)
                break
            }
            while (true) {
                val task = tasks.poll() ?: break
                runCatching { task.run() }.onFailure { Log.w(TAG, "task", it) }
            }
            val now = System.nanoTime()
            val keys = selector.selectedKeys().iterator()
            while (keys.hasNext()) {
                val key = keys.next()
                keys.remove()
                handle(key, now)
            }
            unpark(now)
            if (now - lastTick >= TICK_NANOS) {
                publish(now - lastTick)
                lastTick = now
            }
        }
        conns.toList().forEach(::close)
        apps.keys.toList().forEach(::removeApp)
        runCatching { selector.close() }
        SpeedMeter.state.value = emptyMap()
    }

    /** 0 = sleep until something happens; else wake for the next bucket refill or the speed tick. */
    private fun timeoutMs(now: Long, lastTick: Long): Long {
        var wake = Long.MAX_VALUE
        parked.forEach { wake = min(wake, it.wakeAt) }
        if (conns.isNotEmpty() || !idlePublished) wake = min(wake, lastTick + TICK_NANOS)
        if (wake == Long.MAX_VALUE) return 0
        return ((wake - now) / NANOS_PER_MS + 1).coerceAtLeast(1)
    }

    private fun publish(elapsed: Long) {
        val speeds = apps.values.filter { it.conns.isNotEmpty() || it.downBytes > 0 || it.upBytes > 0 }
            .associate { a ->
                val speed = LiveSpeed(a.downBytes * NANOS_PER_S / elapsed, a.upBytes * NANOS_PER_S / elapsed)
                a.downBytes = 0
                a.upBytes = 0
                a.uid to speed
            }
        idlePublished = speeds.isEmpty()
        SpeedMeter.state.value = speeds
    }

    private fun handle(key: SelectionKey, now: Long) {
        val att = key.attachment()
        try {
            if (!key.isValid) return
            when (att) {
                is App -> accept(att)
                is Conn -> if (key.channel() === att.client) onClient(att, key, now) else onRemote(att, key, now)
            }
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) { // IO errors and cancelled keys end the connection
            if (att is Conn) close(att)
        }
    }

    private fun accept(app: App) {
        while (true) {
            val ch = app.server.accept() ?: return
            if (conns.size >= MAX_CONNS) {
                runCatching { ch.close() }
                continue
            }
            ch.configureBlocking(false)
            runCatching { ch.socket().tcpNoDelay = true }
            val c = Conn(app, ch)
            c.clientKey = ch.register(selector, SelectionKey.OP_READ, c)
            conns += c
            app.conns += c
        }
    }

    private fun onClient(c: Conn, key: SelectionKey, now: Long) {
        if (key.isReadable) {
            if (c.stage == Stage.Relay) {
                val n = readInto(c.client, c.up, c.app.upBucket, now)
                if (n < 0) c.clientEof = true else c.app.upBytes += n
            } else if (c.stage.handshake) {
                readHandshake(c)
            }
        }
        if (key.isValid && key.isWritable) flush(c.client, c.down)
        settle(c, now)
    }

    private fun onRemote(c: Conn, key: SelectionKey, now: Long) {
        val remote = c.remote ?: return
        if (c.stage == Stage.Connecting && key.isConnectable) {
            val done = try {
                remote.finishConnect()
            } catch (e: IOException) {
                return fail(c, Socks5.REPLY_REFUSED)
            }
            if (done) connected(c) else return
        }
        if (c.stage == Stage.Relay) {
            if (key.isReadable) {
                val n = readInto(remote, c.down, c.app.downBucket, now)
                if (n < 0) c.remoteEof = true else c.app.downBytes += n
            }
            if (key.isValid && key.isWritable) flush(remote, c.up)
        }
        settle(c, now)
    }

    /** Reads at most what the bucket allows and the buffer holds. Buffers stay in "write" mode. */
    private fun readInto(ch: SocketChannel, buf: ByteBuffer, bucket: TokenBucket, now: Long): Int {
        val allow = min(buf.remaining().toLong(), bucket.available(now)).toInt()
        if (allow <= 0) return 0
        val limit = buf.limit()
        buf.limit(buf.position() + allow)
        val n = try {
            ch.read(buf)
        } finally {
            buf.limit(limit)
        }
        if (n > 0) bucket.consume(n.toLong())
        return n
    }

    private fun flush(ch: SocketChannel, buf: ByteBuffer) {
        if (buf.position() == 0) return
        buf.flip()
        try {
            ch.write(buf)
        } finally {
            buf.compact()
        }
    }

    private fun readHandshake(c: Conn) {
        if (c.client.read(c.hs) < 0) return close(c)
        while (true) {
            val b = c.hs.array()
            val len = c.hs.position()
            when (c.stage) {
                Stage.Greeting -> when (val p = Socks5.parseGreeting(b, len)) {
                    Parsed.NeedMore -> break
                    is Parsed.Bad -> return close(c)
                    is Parsed.Done -> {
                        consumeHandshake(c, p.consumed)
                        val method = Socks5.pickMethod(p.value, noAuthAllowed = Socks5.NO_AUTH in p.value && isOwnPeer(c.client))
                        c.down.put(Socks5.methodReply(method))
                        if (method == Socks5.NO_METHOD) return closeAfterFlush(c)
                        c.stage = if (method == Socks5.USER_PASS) Stage.Auth else Stage.Request
                    }
                }
                Stage.Auth -> when (val p = Socks5.parseAuth(b, len)) {
                    Parsed.NeedMore -> break
                    is Parsed.Bad -> return close(c)
                    is Parsed.Done -> {
                        consumeHandshake(c, p.consumed)
                        val ok = p.value.first == USER &&
                            MessageDigest.isEqual(p.value.second.toByteArray(), secret.toByteArray())
                        c.down.put(Socks5.authReply(ok))
                        if (!ok) return closeAfterFlush(c)
                        c.stage = Stage.Request
                    }
                }
                Stage.Request -> when (val p = Socks5.parseRequest(b, len)) {
                    Parsed.NeedMore -> break
                    is Parsed.Bad -> return fail(c, p.reply)
                    is Parsed.Done -> {
                        consumeHandshake(c, p.consumed)
                        return startConnect(c, p.value)
                    }
                }
                else -> return
            }
        }
        if (!c.hs.hasRemaining()) close(c) // a handshake message larger than any valid one
    }

    private fun consumeHandshake(c: Conn, n: Int) {
        c.hs.flip()
        c.hs.position(n)
        c.hs.compact()
    }

    private fun startConnect(c: Conn, target: Socks5Target) {
        val address = target.address
        if (address != null) return connectTo(c, InetSocketAddress(address, target.port))
        val name = target.name ?: return fail(c, Socks5.REPLY_FAILURE)
        c.stage = Stage.Resolving
        runCatching {
            resolver.execute {
                val resolved = runCatching { InetAddress.getByName(name) }.getOrNull()
                post {
                    if (c !in conns) return@post
                    if (resolved == null) fail(c, Socks5.REPLY_HOST_UNREACHABLE) else connectTo(c, InetSocketAddress(resolved, target.port))
                }
            }
        }.onFailure { fail(c, Socks5.REPLY_FAILURE) }
    }

    private fun connectTo(c: Conn, address: InetSocketAddress) {
        val remote = try {
            SocketChannel.open()
        } catch (e: IOException) {
            return fail(c, Socks5.REPLY_FAILURE)
        }
        c.remote = remote
        try {
            remote.configureBlocking(false)
            // NetSentry is outside its own VPN already; protect too, as firestack's sockets are.
            if (!protect(remote.socket())) Log.w(TAG, "protect failed")
            runCatching { remote.socket().tcpNoDelay = true }
            c.stage = Stage.Connecting
            if (remote.connect(address)) {
                c.remoteKey = remote.register(selector, 0, c)
                connected(c)
            } else {
                c.remoteKey = remote.register(selector, SelectionKey.OP_CONNECT, c)
            }
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) { // IO, unresolved or unsupported address
            fail(c, if (e is java.net.ConnectException) Socks5.REPLY_REFUSED else Socks5.REPLY_NET_UNREACHABLE)
        }
    }

    private fun connected(c: Conn) {
        c.stage = Stage.Relay
        c.down.put(Socks5.reply(Socks5.REPLY_OK))
        // Bytes the client sent right after its request belong to the connection.
        c.hs.flip()
        c.up.put(c.hs)
        c.hs.clear()
        settle(c, System.nanoTime())
    }

    /** Sends a failure reply (if any) and closes once it is out. */
    private fun fail(c: Conn, reply: Int) {
        if (reply >= 0 && c.down.remaining() >= REPLY_LEN) c.down.put(Socks5.reply(reply))
        runCatching { c.remote?.close() }
        c.remote = null
        c.remoteKey = null
        closeAfterFlush(c)
    }

    private fun closeAfterFlush(c: Conn) {
        c.closeWhenFlushed = true
        c.stage = Stage.Closing
        settle(c, System.nanoTime())
    }

    /** Half-closes and closes as the streams end, then sets what each side waits for. */
    private fun settle(c: Conn, now: Long) {
        if (c !in conns) return
        if (c.closeWhenFlushed && c.down.position() == 0) return close(c)
        val remote = c.remote
        if (c.stage == Stage.Relay && remote != null) {
            if (c.clientEof && c.up.position() == 0 && !c.upShut) {
                c.upShut = true
                runCatching { remote.shutdownOutput() }
            }
            if (c.remoteEof && c.down.position() == 0 && !c.downShut) {
                c.downShut = true
                runCatching { c.client.shutdownOutput() }
            }
            if (c.upShut && c.downShut) return close(c)
        }
        interest(c, now)
    }

    private fun interest(c: Conn, now: Long) {
        var wait = Long.MAX_VALUE
        var clientOps = if (c.down.position() > 0) SelectionKey.OP_WRITE else 0
        var remoteOps = 0
        when (c.stage) {
            Stage.Greeting, Stage.Auth, Stage.Request -> clientOps = clientOps or SelectionKey.OP_READ
            Stage.Connecting -> remoteOps = SelectionKey.OP_CONNECT
            Stage.Relay -> {
                if (c.up.position() > 0) remoteOps = remoteOps or SelectionKey.OP_WRITE
                if (!c.clientEof && c.up.hasRemaining()) {
                    val w = c.app.upBucket.nanosUntil(MIN_CHUNK, now)
                    if (w == 0L) clientOps = clientOps or SelectionKey.OP_READ else wait = min(wait, w)
                }
                if (!c.remoteEof && c.down.hasRemaining()) {
                    val w = c.app.downBucket.nanosUntil(MIN_CHUNK, now)
                    if (w == 0L) remoteOps = remoteOps or SelectionKey.OP_READ else wait = min(wait, w)
                }
            }
            Stage.Resolving, Stage.Closing -> Unit
        }
        c.clientKey?.takeIf { it.isValid }?.interestOps(clientOps)
        c.remoteKey?.takeIf { it.isValid }?.interestOps(remoteOps)
        if (wait == Long.MAX_VALUE) {
            parked -= c
        } else {
            c.wakeAt = now + wait
            parked += c
        }
    }

    private fun unpark(now: Long) {
        if (parked.isEmpty()) return
        parked.filter { it.wakeAt <= now }.forEach { settle(it, now) }
    }

    private fun close(c: Conn) {
        conns -= c
        parked -= c
        c.app.conns -= c
        c.stage = Stage.Closing
        runCatching { c.client.close() }
        runCatching { c.remote?.close() }
    }

    private fun removeApp(uid: Int) {
        val app = apps.remove(uid) ?: return
        app.conns.toList().forEach(::close)
        runCatching { app.server.close() }
    }

    private enum class Stage(val handshake: Boolean = false) {
        Greeting(true), Auth(true), Request(true), Resolving, Connecting, Relay, Closing
    }

    private class App(val uid: Int, val server: ServerSocketChannel, limit: SpeedLimit, now: Long) {
        val downBucket = TokenBucket(TokenBucket.kbpsToBytes(limit.downKbps), now)
        val upBucket = TokenBucket(TokenBucket.kbpsToBytes(limit.upKbps), now)
        val conns = HashSet<Conn>()
        var downBytes = 0L
        var upBytes = 0L

        fun setLimit(limit: SpeedLimit, now: Long) {
            downBucket.setRate(TokenBucket.kbpsToBytes(limit.downKbps), now)
            upBucket.setRate(TokenBucket.kbpsToBytes(limit.upKbps), now)
        }
    }

    private class Conn(val app: App, val client: SocketChannel) {
        var stage = Stage.Greeting
        val hs: ByteBuffer = ByteBuffer.allocate(HANDSHAKE_MAX)
        val up: ByteBuffer = ByteBuffer.allocate(BUF) // client -> remote
        val down: ByteBuffer = ByteBuffer.allocate(BUF) // remote -> client, and our handshake replies
        var remote: SocketChannel? = null
        var clientKey: SelectionKey? = null
        var remoteKey: SelectionKey? = null
        var clientEof = false
        var remoteEof = false
        var upShut = false
        var downShut = false
        var closeWhenFlushed = false
        var wakeAt = 0L
    }

    private companion object {
        const val TAG = "SpeedRelay"
        val LOOPBACK_V4: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        const val USER = "netsentry"
        const val SECRET_BYTES = 16
        const val RESOLVER_THREADS = 2
        const val BACKLOG = 64
        const val MAX_APPS = 32
        const val MAX_CONNS = 256
        const val BUF = 16 * 1024
        const val HANDSHAKE_MAX = 1024
        const val MIN_CHUNK = 1_024L
        const val REPLY_LEN = 10
        const val TICK_NANOS = 1_000_000_000L
        const val NANOS_PER_S = 1_000_000_000L
        const val NANOS_PER_MS = 1_000_000L
    }
}
