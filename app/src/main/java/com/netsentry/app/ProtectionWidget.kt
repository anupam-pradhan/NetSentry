/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.netsentry.app.data.History
import com.netsentry.app.engine.Engine
import com.netsentry.app.engine.NetSentryVpnService
import com.netsentry.app.rules.PinLock
import com.netsentry.app.rules.Rules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.NumberFormat

/**
 * Home-screen widget (Free), 2x1 and 2x2: protection state, blocked today, and an on/off toggle.
 * No polling: the app pushes an update when protection starts or stops and when NetSentry leaves the screen;
 * the system's 30-minute update refreshes the count in between. When Android's VPN consent is missing, or a
 * PIN guards switching off, the toggle opens the app instead (consent needs an activity, the PIN needs the app).
 */
class ProtectionWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = render(context, manager, ids)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        render(context, manager, intArrayOf(id))

    private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val pending = goAsync()
        scope.launch {
            try {
                val blocked = History.blockedToday()
                ids.forEach { id -> runCatching { manager.updateAppWidget(id, views(context, manager, id, blocked)) } }
            } finally {
                pending.finish()
            }
        }
    }

    private fun views(context: Context, manager: AppWidgetManager, id: Int, blocked: Int): RemoteViews {
        val on = Engine.running.value
        val small = build(context, R.layout.widget_small, on, blocked)
        val medium = build(context, R.layout.widget_medium, on, blocked)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return RemoteViews(mapOf(SizeF(SMALL_W, SMALL_H) to small, SizeF(SMALL_W, MEDIUM_MIN_H) to medium))
        }
        val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        return if (height >= MEDIUM_MIN_H) medium else small
    }

    private fun build(context: Context, layout: Int, on: Boolean, blocked: Int): RemoteViews {
        val v = RemoteViews(context.packageName, layout)
        val count = NumberFormat.getIntegerInstance().format(blocked)
        v.setTextViewText(R.id.widget_state, context.getString(if (on) R.string.widget_on else R.string.widget_off))
        v.setImageViewResource(R.id.widget_mark, if (on) R.drawable.widget_mark else R.drawable.widget_mark_off)
        v.setOnClickPendingIntent(R.id.widget_root, openIntent(context))
        val toggle = toggleIntent(context, on)
        if (layout == R.layout.widget_small) {
            v.setTextViewText(R.id.widget_blocked, context.resources.getQuantityString(R.plurals.widget_blocked_today, blocked, count))
            v.setInt(R.id.widget_toggle, "setBackgroundResource", if (on) R.drawable.widget_toggle_on else R.drawable.widget_toggle_off)
            v.setContentDescription(R.id.widget_toggle, context.getString(if (on) R.string.widget_turn_off else R.string.widget_turn_on))
            v.setOnClickPendingIntent(R.id.widget_toggle, toggle)
        } else {
            v.setTextViewText(R.id.widget_count, count)
            v.setViewVisibility(R.id.widget_toggle_on, if (on) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.widget_toggle_off, if (on) View.GONE else View.VISIBLE)
            v.setOnClickPendingIntent(R.id.widget_toggle_on, toggle)
            v.setOnClickPendingIntent(R.id.widget_toggle_off, toggle)
        }
        return v
    }

    /** Decided at render time, so a missing consent or a PIN opens the app straight from the tap. */
    private fun toggleIntent(context: Context, on: Boolean): PendingIntent {
        val needsApp = if (on) PinLock.state.value.enabled else VpnService.prepare(context) != null
        if (needsApp) return openIntent(context)
        val i = Intent(context, WidgetToggleReceiver::class.java)
        return PendingIntent.getBroadcast(context, REQ_TOGGLE, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun openIntent(context: Context): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(context, REQ_OPEN, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        private const val REQ_TOGGLE = 7001
        private const val REQ_OPEN = 7002
        private const val SMALL_W = 110f
        private const val SMALL_H = 40f
        private const val MEDIUM_MIN_H = 100f
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Redraw every placed widget (cheap no-op when none is placed). */
        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = runCatching { manager.getAppWidgetIds(ComponentName(app, ProtectionWidget::class.java)) }.getOrNull()
            if (ids == null || ids.isEmpty()) return
            app.sendBroadcast(
                Intent(app, ProtectionWidget::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
            )
        }
    }
}

/**
 * The widget's on/off tap. Its own receiver, not exported: the widget provider must be exported for the
 * launcher, and other apps must not be able to switch the firewall off through it.
 */
class WidgetToggleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Rules.init(context)
        when {
            Engine.running.value -> if (PinLock.state.value.enabled) openApp(context) else NetSentryVpnService.stop(context)
            VpnService.prepare(context) != null -> openApp(context)
            else -> runCatching { NetSentryVpnService.start(context) }.onFailure { openApp(context) }
        }
        ProtectionWidget.refresh(context)
    }

    private fun openApp(context: Context) {
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?.let { runCatching { context.startActivity(it) } }
    }
}
