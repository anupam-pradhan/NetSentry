/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.netsentry.app.rules.AppRule
import com.netsentry.app.rules.AppRules
import com.netsentry.app.rules.Policy
import com.netsentry.app.rules.Rules
import com.netsentry.app.rules.TempAllow

/** Notification buttons: new-app choice, temporary allow, end focus, turn protection back on. Not exported. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Rules.init(context) // the process may have just been started for this tap
        val uid = intent.getIntExtra(EXTRA_UID, -1)
        when (intent.action) {
            ACTION_APP_RULE -> when (intent.getStringExtra(EXTRA_RULE)) {
                "block" -> AppRules.set(uid, AppRule(blockWifi = true, blockCellular = true))
                "wifi" -> AppRules.set(uid, AppRule(blockWifi = false, blockCellular = true))
                "allow" -> AppRules.set(uid, AppRule())
                RULE_HOUR -> tryForAnHour(uid)
            }
            ACTION_TEMP_ALLOW -> {
                val minutes = intent.getIntExtra(EXTRA_MINUTES, 0)
                val domain = intent.getStringExtra(EXTRA_DOMAIN)
                runCatching {
                    if (domain != null) TempAllow.allowDomain(domain, minutes, uid.takeIf { it >= 0 }) else TempAllow.allowApp(uid, minutes)
                }
            }
            ACTION_END_FOCUS -> {
                Policy.endFocus()
                Notifier.cancelFocus(context)
            }
            ACTION_END_GAME -> GameSession.end(context)
            ACTION_START -> runCatching { NetSentryVpnService.start(context) }.onFailure {
                context.packageManager.getLaunchIntentForPackage(context.packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let(context::startActivity)
            }
        }
        intent.getIntExtra(EXTRA_NOTIFICATION, 0).takeIf { it != 0 }?.let { Notifier.cancel(context, it) }
    }

    /** Try a new app for an hour: blocked by rule, let through by a temporary allow until then. */
    private fun tryForAnHour(uid: Int) {
        if (uid < 0) return
        AppRules.set(uid, AppRule(blockWifi = true, blockCellular = true))
        runCatching { TempAllow.allowApp(uid, HOUR_MINUTES) }
    }

    companion object {
        private const val ACTION_APP_RULE = "com.netsentry.app.engine.APP_RULE"
        private const val ACTION_TEMP_ALLOW = "com.netsentry.app.engine.TEMP_ALLOW"
        private const val ACTION_END_FOCUS = "com.netsentry.app.engine.END_FOCUS"
        private const val ACTION_START = "com.netsentry.app.engine.START"
        private const val ACTION_END_GAME = "com.netsentry.app.engine.END_GAME"
        internal const val RULE_HOUR = "hour"
        private const val HOUR_MINUTES = 60
        private const val EXTRA_UID = "uid"
        private const val EXTRA_RULE = "rule"
        private const val EXTRA_MINUTES = "minutes"
        private const val EXTRA_DOMAIN = "domain"
        private const val EXTRA_NOTIFICATION = "notification"

        fun appRule(context: Context, uid: Int, rule: String, notification: Int) =
            pending(context, Intent(ACTION_APP_RULE).putExtra(EXTRA_UID, uid).putExtra(EXTRA_RULE, rule).putExtra(EXTRA_NOTIFICATION, notification), "$uid$rule".hashCode())

        fun tempAllowApp(context: Context, uid: Int, minutes: Int, notification: Int) =
            pending(context, Intent(ACTION_TEMP_ALLOW).putExtra(EXTRA_UID, uid).putExtra(EXTRA_MINUTES, minutes).putExtra(EXTRA_NOTIFICATION, notification), "ta$uid".hashCode())

        /** [uid] -1 = every app. */
        fun tempAllowDomain(context: Context, domain: String, uid: Int, minutes: Int, notification: Int) =
            pending(
                context,
                Intent(ACTION_TEMP_ALLOW).putExtra(EXTRA_UID, uid).putExtra(EXTRA_DOMAIN, domain).putExtra(EXTRA_MINUTES, minutes).putExtra(EXTRA_NOTIFICATION, notification),
                "td$uid$domain".hashCode(),
            )

        fun endFocus(context: Context) = pending(context, Intent(ACTION_END_FOCUS), ACTION_END_FOCUS.hashCode())

        fun endGame(context: Context) = pending(context, Intent(ACTION_END_GAME), ACTION_END_GAME.hashCode())

        fun startProtection(context: Context) = pending(context, Intent(ACTION_START).putExtra(EXTRA_NOTIFICATION, Notifier.ID_STOPPED), ACTION_START.hashCode())

        private fun pending(context: Context, intent: Intent, code: Int): PendingIntent = PendingIntent.getBroadcast(
            context, code, intent.setClass(context, ActionReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
