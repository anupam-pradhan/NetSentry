/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * A token bucket in bytes, refilled at [rate] bytes/s up to a burst of a quarter second (at least
 * [MIN_BURST]). Rate 0 = unlimited. Time is passed in (nanoseconds) so it is testable; not thread-safe:
 * the speed relay uses each bucket from its one selector thread only.
 */
class TokenBucket(rateBytesPerSec: Long, nowNanos: Long) {
    var rate: Long = max(0, rateBytesPerSec)
        private set

    private var tokens: Double = burst().toDouble()
    private var last: Long = nowNanos

    val unlimited get() = rate <= 0

    /** Bytes that may pass now (Long.MAX_VALUE when unlimited). */
    fun available(nowNanos: Long): Long {
        if (unlimited) return Long.MAX_VALUE
        refill(nowNanos)
        return tokens.toLong()
    }

    /** Takes [bytes] that already passed. May go below zero after a short overshoot; later reads wait it out. */
    fun consume(bytes: Long) {
        if (!unlimited) tokens -= bytes
    }

    /** Nanoseconds until [bytes] (capped at the burst) are available; 0 if they are now. */
    fun nanosUntil(bytes: Long, nowNanos: Long): Long {
        if (unlimited) return 0
        refill(nowNanos)
        val want = min(bytes, burst()).toDouble()
        if (tokens >= want) return 0
        return ceil((want - tokens) * NANOS_PER_S / rate).toLong()
    }

    fun setRate(rateBytesPerSec: Long, nowNanos: Long) {
        refill(nowNanos)
        rate = max(0, rateBytesPerSec)
        if (!unlimited) tokens = min(tokens, burst().toDouble())
    }

    /** The bucket's size in bytes. */
    fun burst(): Long = if (unlimited) Long.MAX_VALUE else max(rate / BURST_FRACTION, MIN_BURST)

    private fun refill(nowNanos: Long) {
        val elapsed = nowNanos - last
        if (elapsed <= 0) return
        last = nowNanos
        tokens = min(burst().toDouble(), tokens + elapsed.toDouble() * rate / NANOS_PER_S)
    }

    companion object {
        const val MIN_BURST = 2_048L
        private const val BURST_FRACTION = 4 // a quarter second
        private const val NANOS_PER_S = 1_000_000_000.0

        /** kbps (kilobits, as shown to users) to bytes per second; 0 stays 0 (unlimited). */
        fun kbpsToBytes(kbps: Int): Long = if (kbps <= 0) 0 else kbps * 1_000L / 8
    }
}
