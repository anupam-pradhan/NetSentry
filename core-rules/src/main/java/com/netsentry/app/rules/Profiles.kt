/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import android.content.Context
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDateTime

enum class ProfileKind { Home, Work, Travel, Custom }

/**
 * A named set of rules (Pro): [snapshot] is a [SnapshotCodec] JSON without settings. Auto-switch
 * triggers: Wi-Fi names ([ssids], needs location permission), time [windows], or [onRoaming].
 */
data class Profile(
    val id: String,
    val name: String,
    val kind: ProfileKind,
    val snapshot: String,
    val ssids: Set<String> = emptySet(),
    val windows: List<TimeWindow> = emptyList(),
    val onRoaming: Boolean = false,
)

/** Pure: which profile fits now. Roaming beats Wi-Fi name, which beats time; null = keep the current one. */
fun pickProfile(profiles: List<Profile>, ssid: String?, roaming: Boolean, t: LocalDateTime): Profile? {
    if (roaming) profiles.firstOrNull { it.onRoaming }?.let { return it }
    val name = ssid?.trim('"')
    if (!name.isNullOrEmpty()) profiles.firstOrNull { name in it.ssids }?.let { return it }
    return profiles.firstOrNull { p -> p.windows.any { it.contains(t) } }
}

object Profiles {
    internal val store = Persisted("profiles", emptyList<Profile>(), ::encode, ::decode)
    val profiles: StateFlow<List<Profile>> = store.flow

    internal val activeStore = Persisted("profile_active", "", { JsonPrimitive(it) }, { (it as? JsonPrimitive)?.content.orEmpty() })

    /** Id of the active profile, "" when none. */
    val active: StateFlow<String> = activeStore.flow

    /** Saves the current rules as a new profile (or overwrites [id]). */
    fun saveCurrent(context: Context, name: String, kind: ProfileKind, id: String = "p-" + System.currentTimeMillis()): Profile {
        val old = store.value.firstOrNull { it.id == id }
        val p = Profile(
            id, name.trim().ifEmpty { kind.name }, kind, SnapshotCodec.encode(Backup.capture(context, withSettings = false)),
            old?.ssids.orEmpty(), old?.windows.orEmpty(), old?.onRoaming ?: (kind == ProfileKind.Travel),
        )
        store.update { list -> list.filterNot { it.id == id } + p }
        return p
    }

    fun setTriggers(id: String, ssids: Set<String>, windows: List<TimeWindow>, onRoaming: Boolean) {
        store.update { list -> list.map { if (it.id == id) it.copy(ssids = ssids, windows = windows, onRoaming = onRoaming) else it } }
    }

    fun remove(id: String) {
        store.update { list -> list.filterNot { it.id == id } }
        if (activeStore.value == id) activeStore.set("")
    }

    /** Switches: the current rules are saved into the outgoing profile first, so edits are never lost. */
    fun activate(context: Context, id: String) {
        val target = store.value.firstOrNull { it.id == id } ?: return
        val current = activeStore.value
        if (current == id) return
        store.value.firstOrNull { it.id == current }?.let { saveCurrent(context, it.name, it.kind, it.id) }
        Backup.apply(context, SnapshotCodec.decode(target.snapshot))
        activeStore.set(id)
    }

    /** Engine: called on network changes and once a minute while running. */
    fun autoSwitch(context: Context, ctx: NetContext, now: Long = System.currentTimeMillis()) {
        if (!Features.value.autoProfiles) return
        pickProfile(store.value, ctx.ssid, ctx.roaming, localTime(now))?.let { activate(context, it.id) }
    }

    private fun encode(list: List<Profile>): JsonElement = JsonArray(
        list.map { p ->
            buildJsonObject {
                put("id", p.id); put("name", p.name); put("kind", p.kind.name); put("snapshot", p.snapshot)
                put("ssids", jsonStrs(p.ssids)); put("windows", JsonArray(p.windows.map(Schedules::encodeWindow))); put("roaming", p.onRoaming)
            }
        },
    )

    private fun decode(e: JsonElement): List<Profile> = e.list().mapNotNull { item ->
        val o = item.obj()
        Profile(
            o.str("id") ?: return@mapNotNull null, o.str("name").orEmpty(), enumOr(o.str("kind"), ProfileKind.Custom),
            o.str("snapshot") ?: return@mapNotNull null, o["ssids"]?.strList().orEmpty().toSet(),
            o["windows"].list().mapNotNull(Schedules::decodeWindow), o.bool("roaming", false),
        )
    }
}
