/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Everything a user configured, keyed by UID with a UID -> package table so it can move to another
 * phone (UIDs differ per install; [remap] translates them). Not included: history, PIN, temporary allows.
 */
data class RulesSnapshot(
    val packages: Map<Int, String> = emptyMap(),
    val domains: Map<String, Verdict> = emptyMap(),
    val apps: Map<Int, AppRule> = emptyMap(),
    val excluded: Set<String> = emptySet(),
    val lockdown: Boolean = false,
    val lockdownAllowed: Set<Int> = emptySet(),
    val conditions: Map<Int, AppConditions> = emptyMap(),
    val schedules: List<ScheduleRule> = emptyList(),
    val ipRules: List<IpRule> = emptyList(),
    val caps: List<DataCap> = emptyList(),
    val countries: Map<Int, Set<String>> = emptyMap(),
    val speedLimits: Map<Int, SpeedLimit> = emptyMap(),
    val blocklists: Set<String> = emptySet(),
    val customLists: Map<String, String> = emptyMap(), // name -> url
    val settings: FeatureSettings? = null,
) {
    /** UIDs re-mapped through package names with [uidFor]; app UIDs whose package is missing are dropped. */
    fun remap(uidFor: (String) -> Int?): RulesSnapshot {
        val map = HashMap<Int, Int?>()
        fun m(uid: Int): Int? = if (uid < FIRST_APP || uid == ALL_APPS) uid else map.getOrPut(uid) { packages[uid]?.let(uidFor) }
        return copy(
            packages = packages.mapNotNull { (u, p) -> m(u)?.let { it to p } }.toMap(),
            domains = domains.mapNotNull { (k, v) ->
                val owner = k.substringBefore(':')
                if (owner == "*") k to v else owner.toIntOrNull()?.let(::m)?.let { "$it:${k.substringAfter(':')}" to v }
            }.toMap(),
            apps = apps.mapNotNull { (u, r) -> m(u)?.let { it to r } }.toMap(),
            lockdownAllowed = lockdownAllowed.mapNotNull(::m).toSet(),
            conditions = conditions.mapNotNull { (u, c) -> m(u)?.let { it to c } }.toMap(),
            schedules = schedules.mapNotNull { s -> m(s.uid)?.let { s.copy(uid = it) } },
            ipRules = ipRules.mapNotNull { r -> m(r.uid)?.let { r.copy(uid = it) } },
            caps = caps.mapNotNull { c -> m(c.uid)?.let { c.copy(uid = it) } },
            countries = countries.mapNotNull { (u, c) -> m(u)?.let { it to c } }.toMap(),
            speedLimits = speedLimits.mapNotNull { (u, l) -> m(u)?.let { it to l } }.toMap(),
        )
    }

    private companion object {
        const val FIRST_APP = 10_000
    }
}

/** Pure JSON codec plus the compact QR form (gzip + base64url). */
object SnapshotCodec {
    const val VERSION = 1

    fun encode(s: RulesSnapshot): String = buildJsonObject {
        put("netsentry", VERSION)
        put("packages", JsonObject(s.packages.mapKeys { it.key.toString() }.mapValues { JsonPrimitive(it.value) }))
        put("domains", JsonObject(s.domains.mapValues { JsonPrimitive(it.value.name) }))
        put("apps", JsonObject(s.apps.mapKeys { it.key.toString() }.mapValues { (_, r) -> buildJsonObject { put("wifi", r.blockWifi); put("cell", r.blockCellular) } }))
        put("excluded", jsonStrs(s.excluded))
        put("lockdown", s.lockdown)
        put("lockdownAllowed", jsonInts(s.lockdownAllowed))
        put("conditions", encodeConditions(s.conditions))
        put("schedules", Schedules.encode(s.schedules))
        put("ipRules", IpRules.encode(s.ipRules))
        put("caps", DataCaps.encodeCaps(s.caps))
        put("countries", JsonObject(s.countries.mapKeys { it.key.toString() }.mapValues { jsonStrs(it.value) }))
        put("speedLimits", SpeedLimits.encode(s.speedLimits))
        put("blocklists", jsonStrs(s.blocklists))
        put("customLists", JsonObject(s.customLists.mapValues { JsonPrimitive(it.value) }))
        s.settings?.let { put("settings", Features.encode(it)) }
    }.toString()

    /** Throws [IllegalArgumentException] when [text] isn't a NetSentry backup. */
    fun decode(text: String): RulesSnapshot {
        val o: JsonObject = runCatching { Json.parseToJsonElement(text.trim()).obj() }.getOrNull()
            ?.takeIf { it.int("netsentry", 0) in 1..VERSION } ?: throw IllegalArgumentException("not a NetSentry backup")
        fun intKeys(name: String) = o[name].obj().mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }
        return RulesSnapshot(
            packages = intKeys("packages").mapNotNull { (u, v) -> (v as? JsonPrimitive)?.content?.let { u to it } }.toMap(),
            domains = o["domains"].obj().mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { n -> Verdict.entries.firstOrNull { it.name == n } }?.let { k to it } }.toMap(),
            apps = intKeys("apps").associate { (u, v) -> u to AppRule(v.obj().bool("wifi", false), v.obj().bool("cell", false)) },
            excluded = o["excluded"]?.strList().orEmpty().toSet(),
            lockdown = o.bool("lockdown", false),
            lockdownAllowed = o["lockdownAllowed"]?.intList().orEmpty().toSet(),
            conditions = decodeConditions(o["conditions"].obj()),
            schedules = Schedules.decode(o["schedules"] ?: JsonArray(emptyList())),
            ipRules = IpRules.decode(o["ipRules"] ?: JsonArray(emptyList())),
            caps = DataCaps.decodeCaps(o["caps"] ?: JsonArray(emptyList())),
            countries = intKeys("countries").associate { (u, v) -> u to v.strList().toSet() },
            speedLimits = SpeedLimits.decode(o["speedLimits"] ?: JsonObject(emptyMap())),
            blocklists = o["blocklists"]?.strList().orEmpty().toSet(),
            customLists = o["customLists"].obj().mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { k to it } }.toMap(),
            settings = o["settings"]?.let(Features::decode),
        )
    }

    fun compact(json: String): String {
        val bytes = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(json.toByteArray()) } }.toByteArray()
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun expand(compact: String): String {
        val t = compact.trim()
        require(t.startsWith(PREFIX)) { "not a NetSentry code" }
        val bytes = runCatching { Base64.getUrlDecoder().decode(t.removePrefix(PREFIX)) }.getOrElse { throw IllegalArgumentException("damaged code") }
        return GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val out = input.readNBytesCompat(MAX_EXPANDED)
            String(out)
        }
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(BUF)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            require(out.size() <= max) { "backup too large" }
        }
        return out.toByteArray()
    }

    private fun encodeConditions(m: Map<Int, AppConditions>) = JsonObject(
        m.mapKeys { it.key.toString() }.mapValues { (_, c) ->
            buildJsonObject { put("screenOff", c.blockScreenOff); put("fg", c.foregroundOnly); put("roaming", c.blockRoaming) }
        },
    )

    private fun decodeConditions(o: JsonObject): Map<Int, AppConditions> = o.mapNotNull { (k, v) ->
        val c = v.obj()
        k.toIntOrNull()?.let { it to AppConditions(c.bool("screenOff", false), c.bool("fg", false), c.bool("roaming", false)) }
    }.toMap()

    const val PREFIX = "NS1:"
    private const val MAX_EXPANDED = 4 * 1024 * 1024
    private const val BUF = 8192
}

/** Export/import (Free), daily auto-backup (Pro). */
object Backup {
    /** The current rules. [withSettings] also includes [FeatureSettings]. */
    fun capture(context: Context, withSettings: Boolean = true): RulesSnapshot {
        val pm = context.packageManager
        val domains = Rules.domains.value
        val apps = AppRules.rules.value
        val uids = HashSet<Int>().apply {
            addAll(apps.keys); addAll(AppRules.allowed.value); addAll(Policy.appConditions.value.keys)
            domains.keys.mapNotNullTo(this) { it.substringBefore(':').toIntOrNull() }
            Schedules.rules.value.mapTo(this) { it.uid }; IpRules.rules.value.mapTo(this) { it.uid }
            DataCaps.caps.value.mapTo(this) { it.uid }; addAll(CountryRules.rules.value.keys)
            addAll(SpeedLimits.limits.value.keys)
        }
        return RulesSnapshot(
            packages = uids.mapNotNull { u -> pm.getPackagesForUid(u)?.firstOrNull()?.let { u to it } }.toMap(),
            domains = domains,
            apps = apps,
            excluded = AppRules.excluded.value,
            lockdown = AppRules.lockdown.value,
            lockdownAllowed = AppRules.allowed.value,
            conditions = Policy.appConditions.value,
            schedules = Schedules.rules.value,
            ipRules = IpRules.rules.value,
            caps = DataCaps.caps.value,
            countries = CountryRules.rules.value,
            speedLimits = SpeedLimits.limits.value,
            blocklists = Blocklists.states.value.filterValues { it.enabled }.keys.filter { id -> Blocklists.sources.value.any { it.id == id && !it.custom } }.toSet(),
            customLists = Blocklists.sources.value.filter { it.custom }.associate { it.name to it.url },
            settings = if (withSettings) Features.value else null,
        )
    }

    fun exportJson(context: Context): String = SnapshotCodec.encode(capture(context))

    /** For a QR code. Settings are left out to keep it small. */
    fun exportCompact(context: Context): String = SnapshotCodec.compact(SnapshotCodec.encode(capture(context, withSettings = false)))

    /** JSON or a compact code. Replaces the current rules. Throws [IllegalArgumentException] on bad input. */
    fun import(context: Context, text: String) {
        val json = if (text.trim().startsWith(SnapshotCodec.PREFIX)) SnapshotCodec.expand(text) else text
        apply(context, SnapshotCodec.decode(json))
    }

    fun apply(context: Context, snapshot: RulesSnapshot) {
        val pm = context.packageManager
        val s = snapshot.remap { pkg -> runCatching { pm.getPackageUid(pkg, PackageManager.GET_META_DATA) }.getOrNull() }
        Rules.restore(s.domains)
        AppRules.restore(s.apps, s.excluded, s.lockdown, s.lockdownAllowed)
        Policy.conditions.set(s.conditions)
        Schedules.store.set(s.schedules)
        IpRules.store.set(s.ipRules)
        DataCaps.capsStore.set(s.caps)
        CountryRules.store.set(s.countries)
        SpeedLimits.store.set(s.speedLimits)
        Blocklists.sources.value.filterNot { it.custom }.forEach { src ->
            val on = src.id in s.blocklists
            if (Blocklists.states.value[src.id]?.enabled != on) Blocklists.setEnabled(src.id, on)
        }
        s.customLists.forEach { (name, url) -> runCatching { Blocklists.addCustom(name, url) } } // already there: skipped
        s.settings?.let { st -> Features.update { st } }
        Rules.reset("")
    }

    /** Daily auto-backup (Pro): app storage (last [KEEP] files) and, if chosen, the user's SAF folder. */
    fun autoBackupIfDue(context: Context, today: LocalDate = LocalDate.now()): Boolean {
        val settings = Features.value
        if (!settings.autoBackup) return false
        val dir = File(context.filesDir, "backups").apply { mkdirs() }
        val name = "netsentry-$today.json"
        val file = File(dir, name)
        if (file.exists()) return false
        val json = exportJson(context)
        file.writeText(json)
        dir.listFiles()?.sortedByDescending { it.name }?.drop(KEEP)?.forEach { it.delete() }
        settings.backupFolderUri?.let { uri -> runCatching { writeToTree(context, Uri.parse(uri), name, json) } }
        return true
    }

    fun localBackups(context: Context): List<File> =
        File(context.filesDir, "backups").listFiles()?.sortedByDescending { it.name }.orEmpty()

    private fun writeToTree(context: Context, tree: Uri, name: String, json: String) {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val doc = DocumentsContract.createDocument(context.contentResolver, parent, "application/json", name) ?: return
        context.contentResolver.openOutputStream(doc)?.use { it.write(json.toByteArray()) }
    }

    private const val KEEP = 7
}
