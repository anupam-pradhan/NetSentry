/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.settings

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NavRow
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.SwitchRow
import com.netsentry.app.engine.Notifier
import com.netsentry.app.rules.Features
import com.netsentry.app.design.R as DesignR

/**
 * Every kind of notification NetSentry can send, each with its on/off in the app and a link to
 * Android's own settings for that channel (sound, importance). All are quiet and rate-limited.
 * NetSentry sends no tips or offers as notifications.
 */
@Composable
internal fun NotificationsPage(onBack: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val f by Features.settings.collectAsState()
    // Re-read on resume: the user changes these in system settings.
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val canPost = remember(tick) { Notifier.ensureChannels(context); Notifier.canPost(context) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    SubPage(stringResource(R.string.notif_title), onBack, subtitle = stringResource(R.string.notif_body)) {
        if (!canPost) {
            Group(stringResource(R.string.notif_off_title)) {
                Text(stringResource(R.string.notif_off_body), style = NetSentry.type.body, color = c.muted)
                NetSentryButton(stringResource(R.string.notif_turn_on), {
                    if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openAppNotifications(context)
                    }
                }, Modifier.fillMaxWidth())
            }
        }
        Group(stringResource(R.string.notif_channels)) {
            Channel(context, Notifier.CH_ALERTS, R.string.notif_alerts, R.string.notif_alerts_body, tick)
            SwitchRow(stringResource(R.string.safety_malware), f.malwareAlerts, { on -> Features.update { it.copy(malwareAlerts = on) } })
            HorizontalDivider(color = c.outline)
            Channel(context, Notifier.CH_NEW_APPS, R.string.notif_new_apps, R.string.notif_new_apps_body, tick)
            SwitchRow(stringResource(R.string.newapps_prompt), f.newAppPrompt, { on -> Features.update { it.copy(newAppPrompt = on) } })
            SwitchRow(stringResource(R.string.newapps_first_minute), f.firstMinuteReport, { on -> Features.update { it.copy(firstMinuteReport = on) } })
            SwitchRow(stringResource(R.string.newapps_update), f.updateInternetAlert, { on -> Features.update { it.copy(updateInternetAlert = on) } })
            HorizontalDivider(color = c.outline)
            Channel(context, Notifier.CH_DIGEST, R.string.notif_digest, R.string.notif_digest_body, tick)
            SwitchRow(stringResource(R.string.notif_digest_on), f.weeklyDigest, { on -> Features.update { it.copy(weeklyDigest = on) } })
            HorizontalDivider(color = c.outline)
            Channel(context, Notifier.CH_CAPS, R.string.notif_caps, R.string.notif_caps_body, tick)
            HorizontalDivider(color = c.outline)
            Channel(context, Notifier.CH_FOCUS, R.string.notif_focus, R.string.notif_focus_body, tick)
            HorizontalDivider(color = c.outline)
            Channel(context, STATUS_CHANNEL, R.string.notif_status, R.string.notif_status_body, tick)
        }
        Text(stringResource(R.string.notif_no_promos), style = NetSentry.type.label, color = c.muted)
        NetSentryButton(stringResource(R.string.notif_system), { openAppNotifications(context) }, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
    }
}

/** One channel: its name, whether Android lets it through, and a link to that channel's system page. */
@Composable
private fun Channel(context: Context, id: String, title: Int, body: Int, tick: Int) {
    val blocked = remember(tick) {
        context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(id)?.importance == NotificationManager.IMPORTANCE_NONE
    }
    NavRow(
        stringResource(title),
        {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
        subtitle = if (blocked) stringResource(R.string.notif_blocked) else stringResource(body),
        icon = DesignR.drawable.ph_bell_simple_light,
        hue = if (blocked) NetSentry.colors.muted else NetSentry.colors.palette[3],
    )
}

private fun openAppNotifications(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** The status notification's channel, created by the VPN service. */
private const val STATUS_CHANNEL = "status"
