/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import android.system.OsConstants
import android.util.Log
import com.celzero.firestack.intra.Tunnel
import com.netsentry.app.rules.SpeedLimit
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.channels.SocketChannel

/**
 * Glue between the VPN and [SpeedRelay]: runs the relay while some app is limited and keeps one firestack
 * SOCKS5 proxy per limited app ("S5Speed<uid>") pointing at that app's relay port. [proxies] is read
 * lock-free from firestack's flow callbacks. If the relay or a proxy can't be set up, that app simply
 * isn't limited (fail open: a speed limit is not a privacy promise, unlike Tor).
 */
internal class SpeedLimiter(private val protect: (Socket) -> Boolean, private val cm: () -> ConnectivityManager) {
    @Volatile var proxies: Map<Int, String> = emptyMap()
        private set

    private var relay: SpeedRelay? = null

    @Synchronized
    fun apply(t: Tunnel, active: Map<Int, SpeedLimit>) {
        if (active.isEmpty()) return stop(t)
        val r = relay ?: SpeedRelay(protect, ::isOwnPeer).also {
            it.start()
            relay = it
        }
        val ports = r.apply(active)
        val next = HashMap<Int, String>()
        ports.forEach { (uid, port) ->
            // Ports stay the same while an app stays limited, so its proxy is kept as is.
            val kept = proxies[uid]
            if (kept != null) {
                next[uid] = kept
            } else {
                runCatching { t.proxies.addProxy(id(uid), r.proxyUrl(port)) }
                    .onSuccess { next[uid] = it.id() }
                    .onFailure { Log.w(TAG, "speed proxy for $uid", it) }
            }
        }
        (proxies.keys - next.keys).forEach { uid -> runCatching { t.proxies.removeProxy(id(uid)) } }
        proxies = next
    }

    @Synchronized
    fun stop(t: Tunnel?) {
        proxies.keys.forEach { uid -> runCatching { t?.proxies?.removeProxy(id(uid)) } }
        proxies = emptyMap()
        relay?.stop()
        relay = null
        SpeedMeter.state.value = emptyMap()
    }

    /** A client that logs in without a password must be NetSentry itself (Android 10+ can tell). */
    private fun isOwnPeer(ch: SocketChannel): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val peer = ch.remoteAddress as InetSocketAddress
            val local = ch.localAddress as InetSocketAddress
            cm().getConnectionOwnerUid(OsConstants.IPPROTO_TCP, peer, local) == Process.myUid()
        }.getOrDefault(false)
    }

    private fun id(uid: Int) = "$ID_PREFIX$uid"

    private companion object {
        const val TAG = "SpeedLimiter"
        const val ID_PREFIX = "S5Speed"
    }
}
