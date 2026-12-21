/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import com.netsentry.app.rules.CapAlert
import com.netsentry.app.rules.CapLevel
import com.netsentry.app.rules.CapNetwork
import com.netsentry.app.rules.CapPeriod
import com.netsentry.app.rules.FirstMinuteReport
import com.netsentry.app.rules.FocusState
import com.netsentry.app.rules.GameMode
import com.netsentry.app.rules.GameState
import com.netsentry.app.rules.PackStatus
import java.util.concurrent.ConcurrentHashMap

/**
 * Every notification except the VPN status one. One channel per kind, quiet by default, rate-limited
 * per key, and nothing is posted without POST_NOTIFICATIONS (Android 13+) or with notifications off.
 */
object Notifier {
    const val CH_NEW_APPS = "new_apps"
    const val CH_ALERTS = "alerts"
    const val CH_DIGEST = "digest"
    const val CH_CAPS = "caps"
    const val CH_FOCUS = "focus"
    const val CH_GAME = "game"

    const val ID_STOPPED = 2001
    const val ID_TAMPER = 2002
    const val ID_MALWARE = 2003
    const val ID_DIGEST = 4001
    const val ID_FOCUS = 5001
    const val ID_GAME = 5002

    /** Extra on the intent that opens NetSentry from a notification; [FROM_DIGEST] for the weekly digest. */
    const val EXTRA_FROM = "com.netsentry.app.extra.FROM"
    const val FROM_DIGEST = "digest"
    const val ID_PACK = 3999
    private const val BASE_NEW_APP = 10_000 // + uid % 10000
    private const val BASE_UPDATE = 20_000
    private const val BASE_CAP = 30_000
    private const val BASE_FIRST_MINUTE = 40_000
    private const val UID_SLOTS = 10_000

    private val last = ConcurrentHashMap<String, Long>()

    fun canPost(context: Context): Boolean {
        val granted = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        listOf(
            Triple(CH_NEW_APPS, R.string.ch_new_apps, NotificationManager.IMPORTANCE_DEFAULT),
            Triple(CH_ALERTS, R.string.ch_alerts, NotificationManager.IMPORTANCE_DEFAULT),
            Triple(CH_DIGEST, R.string.ch_digest, NotificationManager.IMPORTANCE_LOW),
            Triple(CH_CAPS, R.string.ch_caps, NotificationManager.IMPORTANCE_DEFAULT),
            Triple(CH_FOCUS, R.string.ch_focus, NotificationManager.IMPORTANCE_LOW),
            Triple(CH_GAME, R.string.ch_game, NotificationManager.IMPORTANCE_LOW),
        ).forEach { (id, name, importance) -> nm.createNotificationChannel(NotificationChannel(id, context.getString(name), importance)) }
    }

    /** At most one post per [key] every [gapMs]. */
    internal fun allowed(key: String, gapMs: Long, now: Long = System.currentTimeMillis()): Boolean {
        val prev = last[key] ?: 0
        if (now - prev < gapMs) return false
        last[key] = now
        return true
    }

    fun newApp(context: Context, uid: Int, pkg: String, applied: String) {
        val label = label(context, pkg)
        val text = when (applied) {
            "block" -> R.string.n_new_app_blocked_text
            "wifi" -> R.string.n_new_app_wifi_text
            else -> R.string.n_new_app_text
        }
        val id = BASE_NEW_APP + uid % UID_SLOTS
        // Android shows three actions: the rule already applied is left out; "Allow 1 hour" blocks after an hour.
        val rules = listOf("block" to R.string.a_block, "allow" to R.string.a_allow, "wifi" to R.string.a_wifi_only)
            .filterNot { it.first == applied || (applied == "none" && it.first == "allow") }
            .take(2)
        val b = builder(context, CH_NEW_APPS, context.getString(R.string.n_new_app_title, label), context.getString(text))
        rules.forEach { (rule, name) -> b.addAction(action(context, name, ActionReceiver.appRule(context, uid, rule, id))) }
        b.addAction(action(context, R.string.a_allow_hour, ActionReceiver.appRule(context, uid, ActionReceiver.RULE_HOUR, id)))
        post(context, id, "new:$pkg", MINUTE, b)
    }

    fun internetRegranted(context: Context, uid: Int, pkg: String) {
        val id = BASE_UPDATE + uid % UID_SLOTS
        val label = label(context, pkg)
        post(context, id, "upd:$pkg", HOUR, builder(context, CH_NEW_APPS, context.getString(R.string.n_update_internet_title, label), context.getString(R.string.n_update_internet_text))
            .addAction(action(context, R.string.a_block, ActionReceiver.appRule(context, uid, "block", id))))
    }

    fun malware(context: Context, uid: Int, domain: String) {
        val app = context.packageManager.getPackagesForUid(uid)?.firstOrNull()?.let { label(context, it) } ?: "An app"
        post(context, ID_MALWARE, "mal:$uid:$domain", HOUR, builder(context, CH_ALERTS, context.getString(R.string.n_malware_title), context.getString(R.string.n_malware_text, app, domain)))
    }

    fun stopped(context: Context) {
        val start = ActionReceiver.startProtection(context)
        post(context, ID_STOPPED, "stopped", HOUR, builder(context, CH_ALERTS, context.getString(R.string.n_stopped_title), context.getString(R.string.n_stopped_text))
            .addAction(action(context, R.string.a_turn_on, start)))
    }

    fun tampered(context: Context) =
        post(context, ID_TAMPER, "tamper", MINUTE, builder(context, CH_ALERTS, context.getString(R.string.n_tamper_title), context.getString(R.string.n_tamper_text)))

    fun cap(context: Context, alert: CapAlert) {
        val c = alert.cap
        val pkg = context.packageManager.getPackagesForUid(c.uid)?.firstOrNull()
        val label = pkg?.let { label(context, it) } ?: c.uid.toString()
        val title = context.getString(if (alert.level == CapLevel.Reached) R.string.n_cap_full_title else R.string.n_cap_warn_title, label)
        val net = context.getString(if (c.network == CapNetwork.Mobile) R.string.net_mobile else R.string.net_wifi)
        val period = context.getString(if (c.period == CapPeriod.Day) R.string.period_day else R.string.period_month)
        var text = context.getString(R.string.n_cap_text, Formatter.formatShortFileSize(context, alert.used), net, period)
        if (alert.level == CapLevel.Reached && c.autoBlock) text += " " + context.getString(R.string.n_cap_blocked)
        val id = BASE_CAP + c.uid % UID_SLOTS
        val b = builder(context, CH_CAPS, title, text)
        if (alert.level == CapLevel.Reached && c.autoBlock) b.addAction(action(context, R.string.a_allow_30, ActionReceiver.tempAllowApp(context, c.uid, ALLOW_MINUTES, id)))
        post(context, id, "cap:${c.id}:${alert.level}", HOUR, b)
    }

    fun pack(context: Context, s: PackStatus) {
        if (s.level == CapLevel.Under) return
        val title = context.getString(if (s.level == CapLevel.Reached) R.string.n_pack_full_title else R.string.n_pack_warn_title)
        val left = Formatter.formatShortFileSize(context, s.leftToday ?: s.leftTotal ?: 0)
        post(context, ID_PACK, "pack:${s.level}", HALF_DAY, builder(context, CH_CAPS, title, context.getString(R.string.n_pack_text, left)))
    }

    /**
     * Set by the app: an optional extra line for the weekly digest (a small Pro hint, at most once a
     * month, paying countries only). The engine knows nothing about plans; null adds nothing.
     */
    @Volatile var digestExtra: ((Context) -> String?)? = null

    fun digest(context: Context, blocked: Int, trackers: Int, companies: Int) {
        val text = context.getString(R.string.n_digest_text, blocked, trackers, companies)
        val extra = runCatching { digestExtra?.invoke(context) }.getOrNull()
        post(
            context, ID_DIGEST, "digest", DAY,
            builder(context, CH_DIGEST, context.getString(R.string.n_digest_title), if (extra != null) "$text\n$extra" else text, FROM_DIGEST, ID_DIGEST),
        )
    }

    /** Ongoing countdown; cancelled with [cancelFocus]. */
    fun focus(context: Context, f: FocusState) {
        val remaining = f.endsAt - System.currentTimeMillis()
        if (remaining <= 0) return cancelFocus(context)
        val b = builder(context, CH_FOCUS, context.getString(R.string.n_focus_title), context.resources.getQuantityString(R.plurals.n_focus_text, f.apps.size, f.apps.size))
            .setOngoing(true)
            .setWhen(f.endsAt)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(remaining)
            .addAction(action(context, R.string.a_end_early, ActionReceiver.endFocus(context)))
        post(context, ID_FOCUS, "focus:${f.endsAt}", 0, b)
    }

    fun cancelFocus(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID_FOCUS)

    /** Ongoing while game mode is on, with "End"; counts down when it has a timer. Never muted. */
    fun game(context: Context, g: GameState) {
        val now = System.currentTimeMillis()
        if (!g.active(now)) return cancelGame(context)
        val text = context.resources.getQuantityString(R.plurals.n_game_text, g.games.size, g.games.size)
        val b = builder(context, CH_GAME, context.getString(R.string.n_game_title), text)
            .setOngoing(true)
            .setAutoCancel(false)
            .addAction(action(context, R.string.a_end, ActionReceiver.endGame(context)))
        if (g.endsAt > 0) {
            b.setWhen(g.endsAt).setUsesChronometer(true).setChronometerCountDown(true).setTimeoutAfter(g.endsAt - now)
        } else {
            b.setWhen(g.startedAt).setUsesChronometer(true)
        }
        post(context, ID_GAME, "game:${g.startedAt}", 0, b)
    }

    fun cancelGame(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID_GAME)

    fun firstMinute(context: Context, r: FirstMinuteReport) {
        val title = context.getString(R.string.n_first_minute_title, label(context, r.packageName))
        val text = context.resources.getQuantityString(R.plurals.n_first_minute_text, r.domains.size, r.domains.size)
        post(context, BASE_FIRST_MINUTE + r.uid % UID_SLOTS, "fm:${r.uid}", MINUTE, builder(context, CH_NEW_APPS, title, text))
    }

    fun cancel(context: Context, id: Int) = context.getSystemService(NotificationManager::class.java).cancel(id)

    private fun post(context: Context, id: Int, key: String, gapMs: Long, b: Notification.Builder) {
        if (!canPost(context)) return
        val n = b.build()
        // Game mode can hold back the non-critical ones; alerts, caps and the game/focus timers always show.
        if (n.channelId in MUTABLE && GameMode.muting()) return
        if (!allowed(key, gapMs)) return
        ensureChannels(context)
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, n) }
    }

    /** [from] tags the open intent (own request code, so its extra is not lost to a shared PendingIntent). */
    private fun builder(
        context: Context, channel: String, title: String, text: String, from: String? = null, requestCode: Int = 0,
    ): Notification.Builder {
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            if (from != null) {
                // Delivered to the running screen too (onNewIntent), not just a task brought to front.
                it.putExtra(EXTRA_FROM, from).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            PendingIntent.getActivity(context, requestCode, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        return Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_shield_check)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
    }

    private fun action(context: Context, label: Int, intent: PendingIntent) =
        Notification.Action.Builder(null, context.getString(label), intent).build()

    internal fun label(context: Context, pkg: String): String = runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L
    private const val HALF_DAY = 43_200_000L
    private const val DAY = 86_400_000L
    private const val ALLOW_MINUTES = 30
    private val MUTABLE = setOf(CH_NEW_APPS, CH_DIGEST)
}
