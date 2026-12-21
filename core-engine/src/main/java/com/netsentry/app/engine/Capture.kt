/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.OutputStream

/**
 * PCAP capture session (Pro). firestack writes packets to a file (its setPcap); export rewrites it
 * headers-only with [Pcap.headersOnly]. Hostnames per connection (from DNS/SNI as firestack sees them)
 * are already in each NetEvent.domain. No TLS decryption, ever.
 */
object Capture {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    @Volatile private var setter: ((String) -> Boolean)? = null

    internal fun attach(set: (String) -> Boolean) {
        setter = set
    }

    internal fun detach() {
        setter = null
        _active.value = false
    }

    fun file(context: Context) = File(context.cacheDir, "capture.pcap")

    /** Starts a capture; false when the tunnel isn't running or the engine refused. */
    fun start(context: Context): Boolean {
        val set = setter ?: return false
        val f = file(context).apply { delete() }
        return set(f.absolutePath).also { _active.value = it }
    }

    fun stop() {
        setter?.invoke("")
        _active.value = false
    }

    /** Writes the last capture, headers only. Returns the packet count (0 when there is none). */
    fun export(context: Context, out: OutputStream): Int {
        val f = file(context)
        if (!f.exists() || f.length() == 0L) return 0
        return f.inputStream().buffered().use { Pcap.headersOnly(it, out) }
    }

    fun discard(context: Context) {
        stop()
        file(context).delete()
    }

    /** firestack's Tunnel.setPcap(String), called by reflection so a renamed API can't break the build. */
    internal fun firestackSetter(tunnel: Any): (String) -> Boolean = { path ->
        runCatching {
            tunnel.javaClass.methods.first { it.name == "setPcap" && it.parameterTypes.size == 1 }.invoke(tunnel, path)
            true
        }.onFailure { Log.w("Capture", "setPcap", it) }.getOrDefault(false)
    }
}
