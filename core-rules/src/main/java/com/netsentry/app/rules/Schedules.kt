/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Days plus a time range, minutes after midnight. End <= start runs overnight and belongs to the day
 * it starts on (Fri 22:00-07:00 covers Friday night into Saturday morning). Start == end = 24 hours.
 */
data class TimeWindow(val days: Set<DayOfWeek>, val startMinute: Int, val endMinute: Int) {
    init {
        require(startMinute in 0 until DAY_MINUTES && endMinute in 0..DAY_MINUTES) { "minute out of range" }
    }

    fun contains(t: LocalDateTime): Boolean {
        val m = t.hour * HOUR + t.minute
        return if (startMinute < endMinute) {
            t.dayOfWeek in days && m >= startMinute && m < endMinute
        } else {
            (t.dayOfWeek in days && m >= startMinute) || (t.dayOfWeek.minus(1) in days && m < endMinute)
        }
    }

    companion object {
        const val DAY_MINUTES = 1440
        private const val HOUR = 60
        val EVERY_DAY: Set<DayOfWeek> = DayOfWeek.values().toSet()
    }
}

/** Blocks [uid] (or every app when uid == [ALL_APPS]) while any window is active. Pro. */
data class ScheduleRule(
    val id: String,
    val uid: Int,
    val windows: List<TimeWindow>,
    val enabled: Boolean = true,
    val label: String = "",
)

const val ALL_APPS = -1

fun scheduleBlocks(rules: List<ScheduleRule>, uid: Int, t: LocalDateTime): Boolean =
    rules.any { r -> r.enabled && (r.uid == uid || r.uid == ALL_APPS) && r.windows.any { it.contains(t) } }

fun localTime(now: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())

object Schedules {
    internal val store = Persisted("schedules", emptyList<ScheduleRule>(), ::encode, ::decode)
    val rules: StateFlow<List<ScheduleRule>> = store.flow

    fun put(rule: ScheduleRule) {
        store.update { list -> list.filterNot { it.id == rule.id } + rule }
        Rules.reset(if (rule.uid == ALL_APPS) "" else rule.uid.toString())
    }

    fun remove(id: String) {
        store.update { list -> list.filterNot { it.id == id } }
        Rules.reset("")
    }

    internal fun blocks(uid: Int, now: Long): Boolean {
        val list = store.value
        return list.isNotEmpty() && scheduleBlocks(list, uid, localTime(now))
    }

    internal fun encodeWindow(w: TimeWindow) = buildJsonObject {
        put("days", jsonInts(w.days.map { it.value }))
        put("start", w.startMinute)
        put("end", w.endMinute)
    }

    internal fun decodeWindow(e: JsonElement): TimeWindow? = runCatching {
        val o = e.obj()
        TimeWindow(o["days"]?.intList().orEmpty().map(DayOfWeek::of).toSet(), o.int("start", 0), o.int("end", 0))
    }.getOrNull()

    internal fun encode(list: List<ScheduleRule>): JsonElement = JsonArray(
        list.map { r ->
            buildJsonObject {
                put("id", r.id); put("uid", r.uid); put("enabled", r.enabled); put("label", r.label)
                put("windows", JsonArray(r.windows.map(::encodeWindow)))
            }
        },
    )

    internal fun decode(e: JsonElement): List<ScheduleRule> = e.list().mapNotNull { item ->
        val o = item.obj()
        val id = o.str("id") ?: return@mapNotNull null
        ScheduleRule(id, o.int("uid", ALL_APPS), o["windows"].list().mapNotNull(::decodeWindow), o.bool("enabled", true), o.str("label").orEmpty())
    }
}
