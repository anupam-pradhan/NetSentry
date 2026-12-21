/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class AppRate(val uid: Int, val bytesPerSec: Long, val totalBytes: Long)

/**
 * Live per-app bandwidth (Free) and top data users since protection started. firestack reports a
 * connection's bytes when it closes, so a long download shows up at its end; the live rate is the bytes
 * of connections closed in the last [WINDOW_MS]. Saved history is in :core-data (History.apps).
 */
object Bandwidth {
    private val owners = ConcurrentHashMap<String, Int>()
    private val totals = ConcurrentHashMap<Int, Long>()
    private val window = ArrayDeque<Triple<Long, Int, Long>>() // time, uid, bytes

    private val _live = MutableStateFlow<List<AppRate>>(emptyList())

    /** Busiest first; refreshed every couple of seconds while the tunnel runs (not in Lite mode). */
    val live: StateFlow<List<AppRate>> = _live.asStateFlow()

    internal fun opened(cid: String, uid: Int) {
        if (owners.size > MAX_OPEN) owners.clear() // leaked ids (no postflow) can't grow forever
        owners[cid] = uid
    }

    /** Returns the owner UID (or null when unknown). */
    internal fun closed(cid: String, bytes: Long, now: Long = System.currentTimeMillis()): Int? {
        val uid = owners.remove(cid) ?: return null
        if (bytes <= 0) return uid
        totals.merge(uid, bytes, Long::plus)
        synchronized(window) { window.addLast(Triple(now, uid, bytes)) }
        return uid
    }

    internal fun tick(now: Long = System.currentTimeMillis()) {
        val perUid = HashMap<Int, Long>()
        synchronized(window) {
            while (window.isNotEmpty() && now - window.first().first > WINDOW_MS) window.removeFirst()
            window.forEach { (_, uid, b) -> perUid.merge(uid, b, Long::plus) }
        }
        _live.value = perUid.map { (uid, b) -> AppRate(uid, b * MS_PER_S / WINDOW_MS, totals[uid] ?: 0) }.sortedByDescending { it.bytesPerSec }
    }

    /** Top [n] apps by bytes since protection started. */
    fun top(n: Int = TOP): List<AppRate> = totals.entries.sortedByDescending { it.value }.take(n).map { AppRate(it.key, 0, it.value) }

    internal fun reset() {
        owners.clear()
        totals.clear()
        synchronized(window) { window.clear() }
        _live.value = emptyList()
    }

    private const val WINDOW_MS = 10_000L
    private const val MS_PER_S = 1000L
    private const val MAX_OPEN = 50_000
    private const val TOP = 10
}
