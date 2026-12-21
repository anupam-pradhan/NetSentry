/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.provider.Settings
import com.netsentry.app.rules.Features
import com.netsentry.app.rules.Rules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Always-on VPN as Android reports it to the running service (Android 10+); unknown below or while off. */
data class AlwaysOnState(val known: Boolean = false, val alwaysOn: Boolean = false, val lockdown: Boolean = false) {
    /** Show the "turn on Always-on VPN" hint. */
    val shouldWarn get() = known && !alwaysOn
}

/**
 * Boot start + watchdog (Free). Remembers whether the user wants protection on ([wanted]); the boot
 * receiver and a 15-minute job bring it back if it was killed. Starting needs VPN consent already given;
 * when Android refuses a background start, a "Protection is off" notification offers one tap.
 */
object Guard {
    private val _alwaysOn = MutableStateFlow(AlwaysOnState())
    val alwaysOn: StateFlow<AlwaysOnState> = _alwaysOn.asStateFlow()

    internal fun setAlwaysOn(s: AlwaysOnState) {
        _alwaysOn.value = s
    }

    /** Intent for the system VPN screen, where Always-on VPN and "Block connections without VPN" live. */
    fun alwaysOnSettingsIntent(): Intent = Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun wanted(context: Context) = prefs(context).getBoolean(WANTED, false)

    internal fun setWanted(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(WANTED, on).apply()
        if (on) scheduleWatchdog(context)
    }

    /** Try to bring protection back. Returns false (and notifies) when it can't start by itself. */
    fun restore(context: Context, shield: Boolean): Boolean {
        Rules.init(context)
        if (!wanted(context) || Engine.running.value) return true
        if (VpnService.prepare(context) != null) { // consent gone: only the app can ask again
            Notifier.stopped(context)
            return false
        }
        return runCatching { NetSentryVpnService.start(context, shield) }
            .onFailure { Notifier.stopped(context) }.isSuccess
    }

    fun scheduleWatchdog(context: Context) {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(WATCHDOG_JOB) != null) return
        val job = JobInfo.Builder(WATCHDOG_JOB, ComponentName(context, WatchdogJob::class.java))
            .setPeriodic(WATCHDOG_EVERY_MS)
            .setPersisted(true)
            .build()
        runCatching { js.schedule(job) }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("guard", Context.MODE_PRIVATE)

    private const val WANTED = "wanted"
    private const val WATCHDOG_JOB = 7101
    private const val WATCHDOG_EVERY_MS = 15 * 60_000L
}

/** Boot and app update: start protection again if it was on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Rules.init(context)
        Guard.restore(context, shield = Features.value.bootShield)
        Guard.scheduleWatchdog(context)
    }
}
