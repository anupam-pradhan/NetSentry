/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.netsentry.app.rules.AppRule
import com.netsentry.app.rules.AppRules
import com.netsentry.app.rules.Features
import com.netsentry.app.rules.FirstMinute
import com.netsentry.app.rules.NewAppAction

/**
 * New-app prompt (Free). PACKAGE_ADDED can't be received from the manifest since Android 8, so the
 * running VPN service registers this; installs while protection is off are not seen.
 * Applies the default for new apps, notifies with Block / Allow / Wi-Fi only, starts the first-minute
 * report, and alerts when an update adds the INTERNET permission to an app that didn't have it.
 */
internal class PackageWatcher(private val context: Context) : BroadcastReceiver() {
    private val prefs = context.getSharedPreferences("package_watch", Context.MODE_PRIVATE)

    fun register() {
        snapshotOnce()
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        registerSystemReceiver(context, this, filter)
    }

    fun unregister() {
        runCatching { context.unregisterReceiver(this) }
    }

    override fun onReceive(c: Context, intent: Intent) {
        val pkg = intent.data?.schemeSpecificPart ?: return
        if (pkg == context.packageName) return
        val uid = intent.getIntExtra(Intent.EXTRA_UID, -1).takeIf { it >= 0 } ?: return
        val info = runCatching { context.packageManager.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS) }.getOrNull() ?: return
        val internet = hasInternet(info)
        val noInternet = prefs.getStringSet(NO_INTERNET, emptySet()).orEmpty()
        val settings = Features.value
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
            if (internet && pkg in noInternet && settings.updateInternetAlert) Notifier.internetRegranted(context, uid, pkg)
        } else if (internet) {
            val applied = applyDefault(uid, settings.newAppDefault)
            if (settings.newAppPrompt) Notifier.newApp(context, uid, pkg, applied)
            FirstMinute.watch(uid, pkg)
        }
        val next = if (internet) noInternet - pkg else noInternet + pkg
        if (next != noInternet) prefs.edit().putStringSet(NO_INTERNET, next).apply()
    }

    private fun applyDefault(uid: Int, action: NewAppAction): String = when (action) {
        NewAppAction.Block -> "block".also { AppRules.set(uid, AppRule(blockWifi = true, blockCellular = true)) }
        NewAppAction.WifiOnly -> "wifi".also { AppRules.set(uid, AppRule(blockWifi = false, blockCellular = true)) }
        NewAppAction.Allow, NewAppAction.Ask -> "none"
    }

    /** First run: remember which installed apps lack INTERNET, so a later update that adds it is noticed. */
    private fun snapshotOnce() {
        if (prefs.getBoolean(SNAPSHOT, false)) return
        val pm = context.packageManager
        val without = runCatching { pm.getInstalledPackages(PackageManager.GET_PERMISSIONS) }.getOrDefault(emptyList())
            .filterNot(::hasInternet).map { it.packageName }.toSet()
        prefs.edit().putStringSet(NO_INTERNET, without).putBoolean(SNAPSHOT, true).apply()
    }

    private fun hasInternet(info: PackageInfo) = info.requestedPermissions?.contains(Manifest.permission.INTERNET) == true

    private companion object {
        const val NO_INTERNET = "no_internet"
        const val SNAPSHOT = "snapshot_done"
    }
}

/** System broadcasts only; Android 13+ wants an explicit export flag. */
internal fun registerSystemReceiver(context: Context, receiver: BroadcastReceiver, filter: IntentFilter) {
    if (Build.VERSION.SDK_INT >= 33) {
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    } else {
        context.registerReceiver(receiver, filter)
    }
}
