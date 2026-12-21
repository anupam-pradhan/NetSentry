/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import java.util.concurrent.ConcurrentHashMap

/** Rough battery cost of an app's refused connection attempts. */
enum class Impact { Low, Medium, High }

data class AppImpact(val uid: Int, val attemptsPerHour: Int, val impact: Impact, val quiet: Boolean)

/**
 * Back-off for apps that keep hitting blocked hosts. Each attempt in a [windowMs] window counts; past
 * [threshold] the app goes quiet for windowMs x 2^level (level grows each time, up to [MAX_LEVEL]).
 * While quiet the engine logs only a sample of its attempts and DNS answers stay 0.0.0.0, which apps
 * give up on at once, so the phone does less work. Thread-safe; the clock is passed in for tests.
 */
class BackoffTracker(private val windowMs: Long = MINUTE_MS, private val threshold: Int = DEFAULT_THRESHOLD) {
    private data class State(val windowStart: Long, val count: Int, val level: Int, val quietUntil: Long, val total: Long, val firstSeen: Long)

    private val states = ConcurrentHashMap<Int, State>()

    /** Records one blocked attempt; true when the app is (now) quiet. */
    fun record(uid: Int, now: Long): Boolean {
        val s = states.compute(uid) { _, old ->
            val base = old ?: State(now, 0, 0, 0, 0, now)
            val fresh = now - base.windowStart >= windowMs
            val count = if (fresh) 1 else base.count + 1
            val calm = fresh && base.quietUntil < now && base.count <= threshold
            var level = if (calm) (base.level - 1).coerceAtLeast(0) else base.level
            var quietUntil = base.quietUntil
            if (count > threshold && quietUntil < now) {
                level = (level + 1).coerceAtMost(MAX_LEVEL)
                quietUntil = now + windowMs * (1L shl level)
            }
            State(if (fresh) now else base.windowStart, count, level, quietUntil, base.total + 1, base.firstSeen)
        }
        return (s?.quietUntil ?: 0) > now
    }

    fun isQuiet(uid: Int, now: Long) = (states[uid]?.quietUntil ?: 0) > now

    fun snapshot(now: Long): List<AppImpact> = states.map { (uid, s) ->
        val hours = ((now - s.firstSeen).coerceAtLeast(windowMs)).toDouble() / HOUR_MS
        val perHour = (s.total / hours).toInt()
        AppImpact(uid, perHour, impactOf(perHour), s.quietUntil > now)
    }.sortedByDescending { it.attemptsPerHour }

    fun clear() = states.clear()

    companion object {
        const val DEFAULT_THRESHOLD = 30
        const val MAX_LEVEL = 4
        private const val HOUR_MS = 3_600_000L
        private const val MEDIUM = 60
        private const val HIGH = 600

        fun impactOf(attemptsPerHour: Int) = when {
            attemptsPerHour >= HIGH -> Impact.High
            attemptsPerHour >= MEDIUM -> Impact.Medium
            else -> Impact.Low
        }
    }
}

/** Battery guard (Free): the engine's [BackoffTracker], plus a per-app impact estimate for the UI. */
object BatteryGuard {
    val tracker = BackoffTracker()

    /** Engine: a blocked attempt by [uid]. True = quiet (log a sample only). Off when the setting is off. */
    fun onBlocked(uid: Int, now: Long = System.currentTimeMillis()): Boolean =
        Features.value.batteryGuard && tracker.record(uid, now)

    /** Apps by blocked attempts per hour since the tunnel started, busiest first. */
    fun impacts(now: Long = System.currentTimeMillis()): List<AppImpact> = tracker.snapshot(now)
}
