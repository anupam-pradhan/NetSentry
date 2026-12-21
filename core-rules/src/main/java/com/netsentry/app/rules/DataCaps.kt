/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.util.Locale

enum class CapNetwork { Wifi, Mobile }
enum class CapPeriod { Day, Month }
enum class CapLevel { Under, Warning, Reached }

/** Pro. Per-app data cap; [autoBlock] cuts the app off on that network until the period ends. */
data class DataCap(val uid: Int, val network: CapNetwork, val period: CapPeriod, val limitBytes: Long, val autoBlock: Boolean = true) {
    val id get() = "$uid|$network|$period"
}

data class CapAlert(val cap: DataCap, val level: CapLevel, val used: Long)

const val WARN_PERCENT = 80
const val FULL_PERCENT = 100

fun periodKey(period: CapPeriod, date: LocalDate): String =
    if (period == CapPeriod.Day) date.toString() else String.format(Locale.ROOT, "%04d-%02d", date.year, date.monthValue)

fun capLevel(used: Long, limit: Long): CapLevel = when {
    limit <= 0 -> CapLevel.Under
    used * FULL_PERCENT >= limit * FULL_PERCENT -> CapLevel.Reached
    used * FULL_PERCENT >= limit * WARN_PERCENT -> CapLevel.Warning
    else -> CapLevel.Under
}

/**
 * Byte counters keyed "uid|network|periodKey" (uid [ALL_APPS] = whole phone). Immutable; [add] returns
 * a new copy with the day and month buckets grown, and day buckets older than [KEEP_DAYS] dropped.
 */
data class UsageCounters(val bytes: Map<String, Long> = emptyMap()) {
    fun used(uid: Int, network: CapNetwork, period: CapPeriod, date: LocalDate) = bytes[key(uid, network, periodKey(period, date))] ?: 0L

    fun add(uid: Int, network: CapNetwork, date: LocalDate, amount: Long): UsageCounters {
        if (amount <= 0) return this
        val next = bytes.toMutableMap()
        for (u in setOf(uid, ALL_APPS)) {
            for (p in CapPeriod.entries) next.merge(key(u, network, periodKey(p, date)), amount, Long::plus)
        }
        val oldest = date.minusDays(KEEP_DAYS).toString()
        next.keys.removeAll { k -> k.substringAfterLast('|').let { it.length == DAY_KEY && it < oldest } }
        return UsageCounters(next)
    }

    companion object {
        const val KEEP_DAYS = 62L
        private const val DAY_KEY = 10
        fun key(uid: Int, network: CapNetwork, period: String) = "$uid|$network|$period"
    }
}

/** Pure: caps whose level went up between [before] and [after]. */
fun crossedCaps(caps: List<DataCap>, before: UsageCounters, after: UsageCounters, date: LocalDate): List<CapAlert> = caps.mapNotNull { c ->
    val was = capLevel(before.used(c.uid, c.network, c.period, date), c.limitBytes)
    val usedNow = after.used(c.uid, c.network, c.period, date)
    val now = capLevel(usedNow, c.limitBytes)
    if (now > was) CapAlert(c, now, usedNow) else null
}

/**
 * Prepaid mobile pack (Free tracker; auto-block of heavy apps is Pro). [dailyBytes] for "1.5 GB/day"
 * packs, [totalBytes] for "20 GB for 28 days"; either or both.
 */
data class DataPack(
    val dailyBytes: Long? = null,
    val totalBytes: Long? = null,
    val validityDays: Int,
    val price: Double = 0.0,
    val currency: String = "",
    val startEpochDay: Long,
    val autoBlockHeavy: Boolean = false,
)

data class PackStatus(
    val usedToday: Long,
    val usedTotal: Long,
    val leftToday: Long?,
    val leftTotal: Long?,
    val daysLeft: Int,
    val level: CapLevel,
    /** At or above [HEAVY_PERCENT] with auto-block on: the heaviest apps get blocked on mobile. */
    val blockHeavy: Boolean,
)

const val HEAVY_PERCENT = 95

/** Pure: pack status for [today] from whole-phone mobile usage per day. */
fun packStatus(pack: DataPack, today: LocalDate, mobileOn: (LocalDate) -> Long): PackStatus {
    val start = LocalDate.ofEpochDay(pack.startEpochDay)
    val end = start.plusDays(pack.validityDays.toLong())
    val days = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= today && it < end }
    val total = days.sumOf(mobileOn)
    val usedToday = if (today < end) mobileOn(today) else 0L
    val shares = listOfNotNull(
        pack.dailyBytes?.let { usedToday.toDouble() / it },
        pack.totalBytes?.let { total.toDouble() / it },
    )
    val share = shares.maxOrNull() ?: 0.0
    val level = when {
        share >= 1.0 -> CapLevel.Reached
        share * FULL_PERCENT >= WARN_PERCENT -> CapLevel.Warning
        else -> CapLevel.Under
    }
    return PackStatus(
        usedToday = usedToday,
        usedTotal = total,
        leftToday = pack.dailyBytes?.let { (it - usedToday).coerceAtLeast(0) },
        leftTotal = pack.totalBytes?.let { (it - total).coerceAtLeast(0) },
        daysLeft = (end.toEpochDay() - today.toEpochDay()).toInt().coerceAtLeast(0),
        level = level,
        blockHeavy = pack.autoBlockHeavy && share * FULL_PERCENT >= HEAVY_PERCENT,
    )
}

/** Price of one GB under [pack], or null when it has no price or size. */
fun pricePerGb(pack: DataPack): Double? {
    val bytes = pack.totalBytes ?: pack.dailyBytes?.let { it * pack.validityDays } ?: return null
    if (bytes <= 0 || pack.price <= 0) return null
    return pack.price / (bytes.toDouble() / GB)
}

/**
 * Money saved by blocking (Free). Blocked connections never transfer, so bytes are estimated:
 * [avgBytesPerBlock] per blocked request (an ad or tracker call; 40 KB is a conservative average).
 */
fun moneySaved(blockedRequests: Long, pricePerGb: Double, avgBytesPerBlock: Long = AVG_BLOCKED_BYTES): Double =
    blockedRequests * avgBytesPerBlock / GB * pricePerGb

const val GB = 1_073_741_824.0
const val AVG_BLOCKED_BYTES = 40_000L

object DataCaps {
    internal val capsStore = Persisted("caps", emptyList<DataCap>(), ::encodeCaps, ::decodeCaps)
    val caps: StateFlow<List<DataCap>> = capsStore.flow

    internal val usageStore = Persisted("usage", UsageCounters(), { u ->
        JsonObject(u.bytes.mapValues { JsonPrimitive(it.value) })
    }, { e -> UsageCounters(e.obj().mapNotNull { (k, v) -> (v as? JsonPrimitive)?.longOrNull?.let { k to it } }.toMap()) })

    /** Bytes per app and network for today and this month (counted when connections close). */
    val usage: StateFlow<UsageCounters> = usageStore.flow

    internal val packStore = Persisted("pack", null as DataPack?, ::encodePack, ::decodePack)
    val pack: StateFlow<DataPack?> = packStore.flow

    private val _alerts = MutableSharedFlow<CapAlert>(extraBufferCapacity = 16)

    /** Cap crossed 80% or 100%. The engine turns these into notifications (channel "caps"). */
    val alerts: SharedFlow<CapAlert> = _alerts.asSharedFlow()

    @Volatile private var heavy: Set<Int> = emptySet()

    /** Apps blocked on mobile because the pack is at 95% (Pro). */
    val heavyBlocked: Set<Int> get() = heavy

    fun putCap(cap: DataCap) {
        capsStore.update { list -> list.filterNot { it.id == cap.id } + cap }
        Rules.reset(cap.uid.toString())
    }

    fun removeCap(id: String) {
        capsStore.update { list -> list.filterNot { it.id == id } }
        Rules.reset("")
    }

    fun setPack(p: DataPack?) {
        packStore.set(p)
        refreshHeavy(LocalDate.now())
    }

    fun packStatus(today: LocalDate = LocalDate.now()): PackStatus? = packStore.value?.let { p ->
        packStatus(p, today) { usageStore.value.used(ALL_APPS, CapNetwork.Mobile, CapPeriod.Day, it) }
    }

    /** Engine: a connection of [uid] closed with [bytes] on the current network. Kept in memory; see [flush]. */
    fun record(uid: Int, cellular: Boolean, bytes: Long, date: LocalDate = LocalDate.now()) {
        if (bytes <= 0) return
        val net = if (cellular) CapNetwork.Mobile else CapNetwork.Wifi
        var before = UsageCounters()
        val after = usageStore.update(persist = false) { before = it; it.add(uid, net, date, bytes) }
        crossedCaps(capsStore.value, before, after, date).forEach { a ->
            _alerts.tryEmit(a)
            if (a.level == CapLevel.Reached && a.cap.autoBlock) Rules.reset(a.cap.uid.toString())
        }
        if (cellular) refreshHeavy(date)
    }

    fun flush() = usageStore.flush()

    internal fun blocks(uid: Int, cellular: Boolean, now: Long): Boolean {
        if (cellular && uid in heavy) return true
        val list = capsStore.value
        if (list.isEmpty()) return false
        val net = if (cellular) CapNetwork.Mobile else CapNetwork.Wifi
        val date = localTime(now).toLocalDate()
        return list.any { c ->
            c.uid == uid && c.network == net && c.autoBlock &&
                capLevel(usageStore.value.used(uid, net, c.period, date), c.limitBytes) == CapLevel.Reached
        }
    }

    private fun refreshHeavy(date: LocalDate) {
        val status = packStatus(date)
        val next = if (status?.blockHeavy == true) topMobileApps(date, HEAVY_APPS) else emptySet()
        if (next != heavy) {
            heavy = next
            Rules.reset("")
        }
    }

    private fun topMobileApps(date: LocalDate, n: Int): Set<Int> {
        val suffix = "|${CapNetwork.Mobile}|${periodKey(CapPeriod.Day, date)}"
        return usageStore.value.bytes.filterKeys { it.endsWith(suffix) }
            .mapNotNull { (k, v) -> k.substringBefore('|').toIntOrNull()?.takeIf { it != ALL_APPS && !AppRules.isCore(it) }?.let { it to v } }
            .sortedByDescending { it.second }.take(n).map { it.first }.toSet()
    }

    private const val HEAVY_APPS = 3

    internal fun encodeCaps(list: List<DataCap>): JsonElement = JsonArray(
        list.map { c ->
            buildJsonObject {
                put("uid", c.uid); put("net", c.network.name); put("period", c.period.name)
                put("limit", c.limitBytes); put("autoBlock", c.autoBlock)
            }
        },
    )

    internal fun decodeCaps(e: JsonElement): List<DataCap> = e.list().map { it.obj() }.map { o ->
        DataCap(o.int("uid", ALL_APPS), enumOr(o.str("net"), CapNetwork.Mobile), enumOr(o.str("period"), CapPeriod.Month), o.long("limit", 0), o.bool("autoBlock", true))
    }

    private fun encodePack(p: DataPack?): JsonElement = p?.let {
        buildJsonObject {
            it.dailyBytes?.let { v -> put("daily", v) }
            it.totalBytes?.let { v -> put("total", v) }
            put("days", it.validityDays); put("price", it.price); put("currency", it.currency)
            put("start", it.startEpochDay); put("autoBlock", it.autoBlockHeavy)
        }
    } ?: JsonObject(emptyMap())

    private fun decodePack(e: JsonElement): DataPack? {
        val o = e.obj()
        if (o.isEmpty()) return null
        return DataPack(
            o["daily"]?.let { o.long("daily", 0) }, o["total"]?.let { o.long("total", 0) }, o.int("days", 1),
            o.double("price", 0.0), o.str("currency").orEmpty(), o.long("start", 0), o.bool("autoBlock", false),
        )
    }
}
