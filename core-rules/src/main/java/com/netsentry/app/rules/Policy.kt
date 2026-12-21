/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What the engine knows about the phone right now; written by the VPN service, read on every decision.
 * [foreground] is null when usage access is missing (foreground-only rules then don't block).
 */
data class NetContext(
    val screenOn: Boolean = true,
    val roaming: Boolean = false,
    val foreground: Set<Int>? = null,
    val dataSubId: Int = -1,
    val ssid: String? = null,
)

/** Per-app conditions. screenOff and roaming are Free; foregroundOnly is Pro (needs usage access). */
data class AppConditions(
    val blockScreenOff: Boolean = false,
    val foregroundOnly: Boolean = false,
    val blockRoaming: Boolean = false,
) {
    val isEmpty get() = !blockScreenOff && !foregroundOnly && !blockRoaming
}

/** Pure: do [c] block an app given [ctx]? */
fun conditionsBlock(c: AppConditions, ctx: NetContext, uid: Int): Boolean =
    (c.blockScreenOff && !ctx.screenOn) ||
        (c.blockRoaming && ctx.roaming) ||
        (c.foregroundOnly && ctx.foreground != null && uid !in ctx.foreground)

/** Focus mode: [apps] are offline until [endsAt]. */
data class FocusState(val apps: Set<Int> = emptySet(), val endsAt: Long = 0, val minutes: Int = 0) {
    fun active(now: Long) = endsAt > now && apps.isNotEmpty()
}

/** Panic: everything offline except [allow] (dialer, SMS, user's picks). */
data class PanicState(val active: Boolean = false, val allow: Set<Int> = emptySet())

/** Data saver: background data off for every app except [allow]. */
data class DataSaverState(val on: Boolean = false, val allow: Set<Int> = emptySet())

/**
 * The extra conditions layered on top of [AppRules] by [Rules.blocks]. Android's core UIDs are never
 * touched here (blocking them breaks DNS, time sync and connectivity checks for every app).
 */
object Policy {
    @Volatile var context = NetContext()
        private set

    /** Engine only. Re-checks open connections, but only of apps a changed field can affect. */
    fun setContext(ctx: NetContext) {
        val old = context
        context = ctx
        if (old == ctx) return
        val conds = conditions.value
        val saver = saverStore.value.on
        val uids = HashSet<Int>()
        var all = false
        if (old.screenOn != ctx.screenOn) {
            if (saver) all = true
            conds.filterValues { it.blockScreenOff }.keys.let(uids::addAll)
        }
        if (old.roaming != ctx.roaming) {
            if (Features.value.blockRoaming) all = true
            conds.filterValues { it.blockRoaming }.keys.let(uids::addAll)
        }
        if (old.foreground != ctx.foreground && (saver || conds.values.any { it.foregroundOnly })) {
            old.foreground?.let(uids::addAll)
            ctx.foreground?.let(uids::addAll)
        }
        if (old.dataSubId != ctx.dataSubId) uids.addAll(simStore.value.values.flatten())
        when {
            all -> Rules.reset("")
            uids.isNotEmpty() -> Rules.reset(uids.joinToString(","))
        }
    }

    internal val conditions = Persisted("conditions", emptyMap<Int, AppConditions>(), ::encodeConditions, ::decodeConditions)
    val appConditions: StateFlow<Map<Int, AppConditions>> = conditions.flow

    fun setConditions(uid: Int, c: AppConditions) {
        conditions.update { if (c.isEmpty) it - uid else it + (uid to c) }
        Rules.reset(uid.toString())
    }

    internal val focusStore = Persisted("focus", FocusState(), ::encodeFocus, ::decodeFocus)
    val focus: StateFlow<FocusState> = focusStore.flow

    /** Free: the 25-minute preset. Pro: any [minutes] in 25..120 and any app set. */
    fun startFocus(apps: Set<Int>, minutes: Int, now: Long = System.currentTimeMillis()) {
        require(minutes in FOCUS_MIN..FOCUS_MAX) { "focus minutes out of range" }
        focusStore.set(FocusState(apps, now + minutes * MINUTE_MS, minutes))
        Rules.reset(apps.joinToString(","))
    }

    fun endFocus() {
        val apps = focusStore.value.apps
        focusStore.set(FocusState())
        Rules.reset(apps.joinToString(","))
    }

    internal val panicStore = Persisted("panic", PanicState(), { s ->
        buildJsonObject { put("active", s.active); put("allow", jsonInts(s.allow)) }
    }, { e -> PanicState(e.obj().bool("active", false), e.obj()["allow"]?.intList().orEmpty().toSet()) })
    val panic: StateFlow<PanicState> = panicStore.flow

    fun setPanic(state: PanicState) {
        panicStore.set(state)
        Rules.reset("")
    }

    internal val saverStore = Persisted("data_saver", DataSaverState(), { s ->
        buildJsonObject { put("on", s.on); put("allow", jsonInts(s.allow)) }
    }, { e -> DataSaverState(e.obj().bool("on", false), e.obj()["allow"]?.intList().orEmpty().toSet()) })
    val dataSaver: StateFlow<DataSaverState> = saverStore.flow

    fun setDataSaver(state: DataSaverState) {
        saverStore.set(state)
        Rules.reset("")
    }

    /** Dual SIM (Pro): subscription id -> UIDs blocked while that SIM carries mobile data. */
    internal val simStore = Persisted("sim_rules", emptyMap<Int, Set<Int>>(), ::encodeIntSets, ::decodeIntSets)
    val simRules: StateFlow<Map<Int, Set<Int>>> = simStore.flow

    fun setSimBlocked(subId: Int, uid: Int, blocked: Boolean) {
        simStore.update { m ->
            val next = (m[subId].orEmpty()).let { if (blocked) it + uid else it - uid }
            if (next.isEmpty()) m - subId else m + (subId to next)
        }
        Rules.reset(uid.toString())
    }

    /** Does any condition block [uid] now? [cellular] already counts metered Wi-Fi when that setting is on. */
    fun blocks(uid: Int, cellular: Boolean, now: Long = System.currentTimeMillis()): Boolean {
        if (AppRules.isCore(uid)) return false
        val ctx = context
        val panicNow = panicStore.value
        if (panicNow.active && uid !in panicNow.allow) return true
        if (focusStore.value.let { it.active(now) && uid in it.apps }) return true
        if (GameMode.blocks(uid, now)) return true
        conditions.value[uid]?.let { if (conditionsBlock(it, ctx, uid)) return true }
        if (cellular && ctx.roaming && Features.value.blockRoaming) return true
        val saver = saverStore.value
        if (saver.on && uid !in saver.allow && isBackground(uid, ctx)) return true
        if (Schedules.blocks(uid, now)) return true
        if (DataCaps.blocks(uid, cellular, now)) return true
        if (cellular && uid in simStore.value[ctx.dataSubId].orEmpty()) return true
        return false
    }

    /** IP/CIDR/port and country rules for one connection; null = no opinion. */
    fun ipVerdict(uid: Int, ip: String, port: Int): Verdict? = IpRules.verdict(uid, ip, port) ?: CountryRules.verdict(uid, ip)

    /** Background = screen off, or (with usage access) not the app in front. */
    private fun isBackground(uid: Int, ctx: NetContext) = !ctx.screenOn || (ctx.foreground != null && uid !in ctx.foreground)

    const val FOCUS_MIN = 25
    const val FOCUS_MAX = 120
    const val FOCUS_FREE_PRESET = 25

    private fun encodeConditions(m: Map<Int, AppConditions>): JsonElement = JsonObject(
        m.mapKeys { it.key.toString() }.mapValues { (_, c) ->
            buildJsonObject { put("screenOff", c.blockScreenOff); put("fg", c.foregroundOnly); put("roaming", c.blockRoaming) }
        },
    )

    private fun decodeConditions(e: JsonElement): Map<Int, AppConditions> = e.obj().mapNotNull { (k, v) ->
        val o = v.obj()
        k.toIntOrNull()?.let { it to AppConditions(o.bool("screenOff", false), o.bool("fg", false), o.bool("roaming", false)) }
    }.toMap()

    private fun encodeFocus(f: FocusState) = buildJsonObject {
        put("apps", jsonInts(f.apps)); put("endsAt", f.endsAt); put("minutes", f.minutes)
    }

    private fun decodeFocus(e: JsonElement) = e.obj().let { FocusState(it["apps"]?.intList().orEmpty().toSet(), it.long("endsAt", 0), it.int("minutes", 0)) }
}

internal fun encodeIntSets(m: Map<Int, Set<Int>>): JsonElement = JsonObject(m.mapKeys { it.key.toString() }.mapValues { jsonInts(it.value) })

internal fun decodeIntSets(e: JsonElement): Map<Int, Set<Int>> =
    e.obj().mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v.intList().toSet() } }.toMap()
