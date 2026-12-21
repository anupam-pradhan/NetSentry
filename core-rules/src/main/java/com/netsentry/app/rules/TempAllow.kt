/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Offered lengths for a temporary allow, in minutes. */
val TEMP_ALLOW_MINUTES = listOf(5, 30, 60)

/**
 * Temporary allows: key -> expiry (epoch ms). Keys: "app:<uid>" (the whole app), "dom:<domain>"
 * (that domain and its subdomains in every app) or "dom:<uid>:<domain>" (only in that app).
 * A temporary allow outranks every block rule, list and condition, then expires on its own.
 */
data class TempAllowList(val entries: Map<String, Long> = emptyMap()) {
    fun active(now: Long) = TempAllowList(entries.filterValues { it > now })

    fun allows(uid: Int, names: List<String>, now: Long): Boolean {
        if (entries.isEmpty()) return false
        if ((entries[app(uid)] ?: 0) > now) return true
        return names.any { name -> suffixes(name).any { (entries["dom:$uid:$it"] ?: 0) > now || (entries["dom:$it"] ?: 0) > now } }
    }

    companion object {
        fun app(uid: Int) = "app:$uid"
        fun domain(domain: String, uid: Int? = null) = if (uid == null) "dom:$domain" else "dom:$uid:$domain"
    }
}

internal fun suffixes(name: String): Sequence<String> = generateSequence(name) { d ->
    d.indexOf('.').takeIf { it >= 0 }?.let { d.substring(it + 1) }
}

object TempAllow {
    internal val store = Persisted(
        "temp_allow", TempAllowList(),
        { l -> JsonObject(l.entries.mapValues { JsonPrimitive(it.value) }) },
        { e -> TempAllowList(e.obj().mapNotNull { (k, v) -> (v as? JsonPrimitive)?.longOrNull?.let { k to it } }.toMap()) },
    )
    val state: StateFlow<TempAllowList> = store.flow

    fun allowApp(uid: Int, minutes: Int, now: Long = System.currentTimeMillis()) = put(TempAllowList.app(uid), minutes, now, uid.toString())

    /** [uid] null = in every app. */
    fun allowDomain(domain: String, minutes: Int, uid: Int? = null, now: Long = System.currentTimeMillis()) =
        put(TempAllowList.domain(domain.trim().lowercase(), uid), minutes, now, uid?.toString() ?: "")

    fun revoke(key: String) {
        store.update { TempAllowList(it.entries - key) }
        Rules.reset("") // the block applies again to open connections
    }

    internal fun allows(uid: Int, names: List<String>) = store.value.allows(uid, names, System.currentTimeMillis())

    private fun put(key: String, minutes: Int, now: Long, resetUids: String) {
        require(minutes in 1..MAX_MINUTES) { "minutes out of range" }
        store.update { TempAllowList(it.active(now).entries + (key to now + minutes * MINUTE_MS)) }
        Rules.reset(resetUids)
    }

    private const val MAX_MINUTES = 24 * 60
}
