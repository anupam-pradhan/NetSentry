package com.netsentry.app.rules

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

enum class Verdict { Allow, Block }

/** What the user picked for one domain, as seen from one app. */
enum class DomainChoice { Default, AllowHere, BlockHere, AllowEverywhere, BlockEverywhere }

/**
 * Custom domain rules plus the one place that decides. Precedence (spec):
 * per-app domain rule > per-app network rule > global domain rule > blocklists > allow.
 * Domain rules match subdomains too. ponytail: SharedPreferences; Room arrives with logging.
 */
object Rules {
    private val _domains = MutableStateFlow<Map<String, Verdict>>(emptyMap())
    val domains: StateFlow<Map<String, Verdict>> = _domains.asStateFlow()

    // Rules only gate new connections; apps like Chrome and WhatsApp keep long-lived ones open.
    // After a change the VPN closes the affected connections so the new rule bites immediately.
    private val _resets = MutableSharedFlow<String>(extraBufferCapacity = 16)

    /** Connections to close after a rule change: a CSV of UIDs, or "" for every connection. */
    val resets: SharedFlow<String> = _resets.asSharedFlow()

    internal fun reset(uids: String) {
        _resets.tryEmit(uids)
    }

    private val _restarts = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The tunnel must be rebuilt (VPN exclusions only apply when it is established). */
    val restarts: SharedFlow<Unit> = _restarts.asSharedFlow()

    internal fun restart() {
        _restarts.tryEmit(Unit)
    }

    private val started = AtomicBoolean()
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        Store.init(context)
        loadFeatureState(context)
        Blocklists.init(context)
        AppRules.init(context)
        Trackers.init(context)
        Dns.init(context)
        Routing.init(context)
        if (!started.compareAndSet(false, true)) return
        prefs = context.applicationContext.getSharedPreferences("domain_rules", Context.MODE_PRIVATE)
        _domains.value = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to Verdict.valueOf(it) } }.toMap()
    }

    /**
     * Should a flow or query from [uid] to any of [names] be blocked? Safe from any thread.
     * Boot shield > temporary allow > per-app domain rule > per-app network rule > conditions
     * (panic, focus, screen-off, foreground-only, roaming, data saver, schedules, caps, SIM)
     * > global domain rule > blocklists > allow. IP/port/country rules are checked by the engine per flow.
     */
    fun blocks(uid: Int, names: List<String>, cellular: Boolean): Boolean {
        if (Shield.holds(uid)) return true
        if (TempAllow.allows(uid, names)) return false
        val rules = _domains.value
        names.firstNotNullOfOrNull { lookup(rules, "$uid:", it) }?.let { return it == Verdict.Block }
        if (AppRules.blocks(uid, cellular)) return true
        if (Policy.blocks(uid, cellular)) return true
        names.firstNotNullOfOrNull { lookup(rules, GLOBAL, it) }?.let { return it == Verdict.Block }
        return names.any(Blocklists::isBlocked)
    }

    /**
     * One connection: like [blocks], with IP/CIDR/port and country rules checked right after the
     * temporary allows (an explicit IP rule outranks domain rules and lists).
     */
    fun blocksConnection(uid: Int, names: List<String>, cellular: Boolean, ip: String, port: Int): Boolean {
        if (Shield.holds(uid)) return true
        if (!AppRules.isCore(uid) && !TempAllow.allows(uid, names)) {
            when (Policy.ipVerdict(uid, ip, port)) {
                Verdict.Block -> return true
                Verdict.Allow -> return false
                null -> Unit
            }
        }
        return blocks(uid, names, cellular)
    }

    fun choice(uid: Int, domain: String): DomainChoice {
        val rules = _domains.value
        return when (rules["$uid:$domain"]) {
            Verdict.Block -> DomainChoice.BlockHere
            Verdict.Allow -> DomainChoice.AllowHere
            null -> when (rules["$GLOBAL$domain"]) {
                Verdict.Block -> DomainChoice.BlockEverywhere
                Verdict.Allow -> DomainChoice.AllowEverywhere
                null -> DomainChoice.Default
            }
        }
    }

    fun choose(uid: Int, domain: String, choice: DomainChoice) {
        val app = "$uid:$domain"
        val global = "$GLOBAL$domain"
        // A per-app choice only touches this app's rule (it outranks any global one anyway), so it never
        // erases an "everywhere" rule set elsewhere. Default undoes whatever the chips were showing.
        val current = _domains.value
        val changes = when (choice) {
            DomainChoice.Default -> if (app in current) mapOf(app to null) else mapOf(global to null)
            DomainChoice.AllowHere -> mapOf(app to Verdict.Allow)
            DomainChoice.BlockHere -> mapOf(app to Verdict.Block)
            DomainChoice.AllowEverywhere -> mapOf(app to null, global to Verdict.Allow)
            DomainChoice.BlockEverywhere -> mapOf(app to null, global to Verdict.Block)
        }
        val touchedGlobal = global in changes
        prefs.edit().apply { changes.forEach { (k, v) -> if (v == null) remove(k) else putString(k, v.name) } }.apply()
        _domains.update { current ->
            current.toMutableMap().apply { changes.forEach { (k, v) -> if (v == null) remove(k) else put(k, v) } }
        }
        // A global rule can touch any app; a per-app one only this app.
        reset(if (touchedGlobal) "" else uid.toString())
    }

    /**
     * The rule for [domain] (and its subdomains) in every app: Allow outranks blocklists, Block adds to
     * them, null removes it so the lists decide. Per-app rules still win, as always.
     */
    fun setEverywhere(domain: String, verdict: Verdict?) {
        val key = GLOBAL + domain
        prefs.edit().apply { if (verdict == null) remove(key) else putString(key, verdict.name) }.apply()
        _domains.update { if (verdict == null) it - key else it + (key to verdict) }
        reset("") // touches every app
    }

    /** Backup/profile restore: replaces every domain rule. */
    internal fun restore(rules: Map<String, Verdict>) {
        prefs.edit().clear().apply { rules.forEach { (k, v) -> putString(k, v.name) } }.apply()
        _domains.value = rules
        reset("")
    }

    fun everywhere(domain: String): Verdict? = _domains.value[GLOBAL + domain]

    /** Delete one stored rule by its key ("<uid>:<domain>" or "*:<domain>"). */
    fun remove(key: String) {
        prefs.edit().remove(key).apply()
        _domains.update { it - key }
        reset(if (key.startsWith(GLOBAL)) "" else key.substringBefore(':'))
    }

    internal fun lookup(rules: Map<String, Verdict>, prefix: String, name: String): Verdict? {
        var d = name
        while (true) {
            rules[prefix + d]?.let { return it }
            val dot = d.indexOf('.')
            if (dot < 0) return null
            d = d.substring(dot + 1)
        }
    }

    private const val GLOBAL = "*:"
}

/** Loads every new feature's saved state (idempotent). */
private fun loadFeatureState(context: Context) {
    listOf(
        Features.store, TempAllow.store, Schedules.store, Policy.conditions, Policy.focusStore, Policy.panicStore,
        Policy.saverStore, Policy.simStore, IpRules.store, CountryRules.store, DataCaps.capsStore, DataCaps.usageStore,
        DataCaps.packStore, Profiles.store, Profiles.activeStore, PinLock.store, GameMode.store,
        SpeedLimits.store,
    ).forEach { it.load(context) }
}
