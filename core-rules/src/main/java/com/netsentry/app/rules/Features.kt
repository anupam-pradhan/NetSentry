/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import android.app.ActivityManager
import android.content.Context
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What happens to a newly installed app that asks for internet. Ask = no rule, just the notification. */
enum class NewAppAction { Ask, Allow, Block, WifiOnly }

/** Every on/off and choice behind the new features. Immutable; change it with [Features.update]. */
data class FeatureSettings(
    val bootShield: Boolean = true,
    val watchdog: Boolean = true,
    val batteryGuard: Boolean = true,
    val newAppPrompt: Boolean = true,
    val newAppDefault: NewAppAction = NewAppAction.Ask,
    val updateInternetAlert: Boolean = true,
    val meteredAsMobile: Boolean = false,
    val blockRoaming: Boolean = false,
    /** 1, 7 or 30 ([RETENTION_CHOICES]). 30 matches what History kept before the setting existed. */
    val logRetentionDays: Int = 30,
    val includeSystemApps: Boolean = false,
    val expertMode: Boolean = false,
    val autoBackup: Boolean = false,
    /** SAF tree URI (persisted permission taken by the UI) for daily backups; null = app storage only. */
    val backupFolderUri: String? = null,
    val weeklyDigest: Boolean = true,
    val malwareAlerts: Boolean = true,
    val autoProfiles: Boolean = false,
    val liteMode: Boolean = false,
    val firstMinuteReport: Boolean = true,
)

val RETENTION_CHOICES = listOf(1, 7, 30)

/** Nearest allowed retention, so a hand-edited backup can't set 0 or 10 years. */
fun clampRetention(days: Int): Int = RETENTION_CHOICES.minBy { kotlin.math.abs(it - days) }

/** Start of the kept window: rows older than this are pruned. */
fun retentionCutoff(days: Int, now: Long): Long = now - clampRetention(days) * DAY_MS

internal const val DAY_MS = 86_400_000L
internal const val MINUTE_MS = 60_000L

object Features {
    internal val store = Persisted("settings", FeatureSettings(), ::encode, ::decode)
    val settings: StateFlow<FeatureSettings> = store.flow
    val value: FeatureSettings get() = store.value

    fun update(f: (FeatureSettings) -> FeatureSettings) {
        store.update { f(it).let { s -> s.copy(logRetentionDays = clampRetention(s.logRetentionDays)) } }
    }

    /** Low-RAM phones (Android Go and similar): the UI should offer Lite mode. */
    fun liteSuggested(context: Context): Boolean =
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true

    internal fun encode(s: FeatureSettings): JsonElement = buildJsonObject {
        put("bootShield", s.bootShield); put("watchdog", s.watchdog); put("batteryGuard", s.batteryGuard)
        put("newAppPrompt", s.newAppPrompt); put("newAppDefault", s.newAppDefault.name)
        put("updateInternetAlert", s.updateInternetAlert); put("meteredAsMobile", s.meteredAsMobile)
        put("blockRoaming", s.blockRoaming); put("logRetentionDays", s.logRetentionDays)
        put("includeSystemApps", s.includeSystemApps); put("expertMode", s.expertMode)
        put("autoBackup", s.autoBackup); put("backupFolderUri", JsonPrimitive(s.backupFolderUri))
        put("weeklyDigest", s.weeklyDigest); put("malwareAlerts", s.malwareAlerts)
        put("autoProfiles", s.autoProfiles); put("liteMode", s.liteMode); put("firstMinuteReport", s.firstMinuteReport)
    }

    internal fun decode(e: JsonElement): FeatureSettings {
        val o = e.obj()
        val d = FeatureSettings()
        return FeatureSettings(
            bootShield = o.bool("bootShield", d.bootShield),
            watchdog = o.bool("watchdog", d.watchdog),
            batteryGuard = o.bool("batteryGuard", d.batteryGuard),
            newAppPrompt = o.bool("newAppPrompt", d.newAppPrompt),
            newAppDefault = enumOr(o.str("newAppDefault"), d.newAppDefault),
            updateInternetAlert = o.bool("updateInternetAlert", d.updateInternetAlert),
            meteredAsMobile = o.bool("meteredAsMobile", d.meteredAsMobile),
            blockRoaming = o.bool("blockRoaming", d.blockRoaming),
            logRetentionDays = clampRetention(o.int("logRetentionDays", d.logRetentionDays)),
            includeSystemApps = o.bool("includeSystemApps", d.includeSystemApps),
            expertMode = o.bool("expertMode", d.expertMode),
            autoBackup = o.bool("autoBackup", d.autoBackup),
            backupFolderUri = o.str("backupFolderUri"),
            weeklyDigest = o.bool("weeklyDigest", d.weeklyDigest),
            malwareAlerts = o.bool("malwareAlerts", d.malwareAlerts),
            autoProfiles = o.bool("autoProfiles", d.autoProfiles),
            liteMode = o.bool("liteMode", d.liteMode),
            firstMinuteReport = o.bool("firstMinuteReport", d.firstMinuteReport),
        )
    }
}
