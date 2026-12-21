/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.netsentry.app.design.R as DesignR

/**
 * Plan notifications, both quiet and rare: the free-trial reminder two days before it ends, and the
 * text for an optional Pro line in the weekly digest (once a month at most, paying countries only).
 */
internal object Notifications {
    private const val CHANNEL = "account"
    private const val ID_TRIAL = 6001
    const val TRIAL_END = "trial_end"
    const val TRIAL_SKU = "trial_sku"
    private const val TRIAL_DONE = "trial_reminded"
    private const val LAST_HINT = "digest_hint"
    private const val DAY_MS = 86_400_000L
    private const val REMIND_BEFORE_MS = 2 * DAY_MS
    private const val HINT_GAP_MS = 30 * DAY_MS

    fun canPost(context: Context): Boolean {
        val granted = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    /** Remembers a trial that just started and schedules its reminder. */
    fun trialStarted(context: Context, endsAt: Long, sku: String) {
        Growth.putLong(TRIAL_END, endsAt)
        Growth.setFlag(TRIAL_DONE, false)
        context.getSharedPreferences("netsentry_growth", Context.MODE_PRIVATE).edit().putString(TRIAL_SKU, sku).apply()
        scheduleTrialReminder(context)
    }

    /** (Re)arms the inexact alarm; called at every app start and by [TrialRebootReceiver] after a reboot. */
    fun scheduleTrialReminder(context: Context) {
        val end = Growth.long(TRIAL_END)
        val now = System.currentTimeMillis()
        if (end <= now || Growth.flag(TRIAL_DONE)) return
        val at = end - REMIND_BEFORE_MS
        if (at <= now) {
            postTrialReminder(context)
            return
        }
        val pi = PendingIntent.getBroadcast(
            context, ID_TRIAL, Intent(context, TrialReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        context.getSystemService(AlarmManager::class.java)?.set(AlarmManager.RTC, at, pi)
    }

    fun postTrialReminder(context: Context) {
        if (!canPost(context) || Growth.flag(TRIAL_DONE)) return
        if (Growth.long(TRIAL_END) <= System.currentTimeMillis()) return
        Growth.setFlag(TRIAL_DONE, true)
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.n_account_channel), NotificationManager.IMPORTANCE_LOW))
        val sku = context.getSharedPreferences("netsentry_growth", Context.MODE_PRIVATE).getString(TRIAL_SKU, null)
        val manage = PendingIntent.getActivity(
            context, ID_TRIAL,
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Pro.subscriptionsUrl(sku))),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(DesignR.drawable.ph_shield_check)
            .setContentTitle(context.getString(R.string.n_trial_title))
            .setContentText(context.getString(R.string.n_trial_text))
            .setStyle(Notification.BigTextStyle().bigText(context.getString(R.string.n_trial_text)))
            .setContentIntent(manage)
            .setAutoCancel(true)
            .build()
        nm.notify(ID_TRIAL, n)
    }

    /** One short Pro line for the weekly digest, at most once a month, only where a plan is needed. */
    fun digestHint(context: Context): String? {
        if (!Pro.ready) return null
        val s = Pro.store.value
        if (!s.countryKnown || s.allOpen) return null
        val now = System.currentTimeMillis()
        if (now - Growth.long(LAST_HINT) < HINT_GAP_MS) return null
        Growth.putLong(LAST_HINT, now)
        return context.getString(R.string.n_digest_pro_hint)
    }
}

/** Re-arms the trial reminder after a reboot or an app update (alarms do not survive either). */
class TrialRebootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        // Application.onCreate (Growth.init) has run before any receiver, so the saved trial end is readable.
        Notifications.scheduleTrialReminder(context)
    }
}

/** Fires two days before a free trial ends. */
class TrialReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifications.postTrialReminder(context)
    }
}
