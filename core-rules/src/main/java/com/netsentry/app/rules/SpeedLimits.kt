/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Kilobits per second each way; 0 = that direction is not limited. */
data class SpeedLimit(val downKbps: Int, val upKbps: Int) {
    val isOff get() = downKbps <= 0 && upKbps <= 0
}

/**
 * Per-app speed limit (Pro, beta). The engine sends a limited app's TCP through a local throttling relay
 * and refuses its UDP (QUIC) so it falls back to TCP; DNS is untouched. An app routed through Tor or
 * Your VPN keeps that route and is not limited: the more specific route wins (see [active]).
 */
object SpeedLimits {
    /** Presets offered in the UI, in kbps (64 kbps to 10 Mbps). */
    val PRESETS_KBPS = listOf(64, 256, 512, 1_000, 2_000, 5_000, 10_000)
    const val MIN_KBPS = 32
    const val MAX_KBPS = 50_000

    internal val store = Persisted("speed_limits", emptyMap<Int, SpeedLimit>(), ::encode, ::decode)

    /** uid -> limit, as the user set it (also for apps currently on Tor or Your VPN). */
    val limits: StateFlow<Map<Int, SpeedLimit>> = store.flow

    /** Sets [uid]'s limit; null or both directions off removes it. Values are clamped to [MIN_KBPS]..[MAX_KBPS]. */
    fun set(uid: Int, limit: SpeedLimit?) {
        val clean = limit?.let { SpeedLimit(clamp(it.downKbps), clamp(it.upKbps)) }?.takeUnless { it.isOff }
        store.update { if (clean == null) it - uid else it + (uid to clean) }
    }

    /** The limits that apply now: only apps whose traffic goes out directly (Tor / Your VPN win). */
    fun active(): Map<Int, SpeedLimit> = limits.value.filterKeys { Routing.route(it) == Route.Direct }

    internal fun clamp(kbps: Int) = if (kbps <= 0) 0 else kbps.coerceIn(MIN_KBPS, MAX_KBPS)

    internal fun encode(m: Map<Int, SpeedLimit>): JsonElement = JsonObject(
        m.mapKeys { it.key.toString() }.mapValues { (_, l) -> buildJsonObject { put("down", l.downKbps); put("up", l.upKbps) } },
    )

    internal fun decode(e: JsonElement): Map<Int, SpeedLimit> = e.obj().mapNotNull { (k, v) ->
        val o = v.obj()
        val limit = SpeedLimit(clamp(o.int("down", 0)), clamp(o.int("up", 0)))
        k.toIntOrNull()?.takeUnless { limit.isOff }?.let { it to limit }
    }.toMap()
}
