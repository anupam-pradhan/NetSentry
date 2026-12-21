/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

/**
 * The app in front, from usage access (PACKAGE_USAGE_STATS, granted by the user in Settings).
 * Used by foreground-only rules (Pro) and Data saver. Without access everything stays allowed.
 */
object ForegroundApps {
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun accessSettingsIntent(context: Context): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        .setData(Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    @Volatile private var lastPackage: String? = null
    @Volatile private var lastQuery = 0L

    /** UIDs of the app in front (empty if none), or null without usage access. Cheap: queries last [LOOKBACK_MS]. */
    fun current(context: Context, now: Long = System.currentTimeMillis()): Set<Int>? {
        if (!hasAccess(context)) return null
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val events = usm.queryEvents(maxOf(lastQuery, now - LOOKBACK_MS), now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            @Suppress("DEPRECATION") // MOVE_TO_FOREGROUND == ACTIVITY_RESUMED
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) lastPackage = e.packageName
        }
        lastQuery = now
        val pkg = lastPackage ?: return emptySet()
        return runCatching { setOf(context.packageManager.getPackageUid(pkg, 0)) }.getOrDefault(emptySet())
    }

    private const val LOOKBACK_MS = 60 * 60_000L
}
