/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.netsentry.app.apps.DataCapEditor
import com.netsentry.app.apps.IpRulesEditor
import com.netsentry.app.apps.SchedulesEditor
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.engine.Capture
import com.netsentry.app.engine.Engine
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.Pro
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.rules.ALL_APPS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Expert tools for every app at once: schedules, data limit, IP rules, and the packet capture. */
@Composable
internal fun AdvancedPage(onBack: () -> Unit) {
    SubPage(stringResource(R.string.adv_title), onBack, subtitle = stringResource(R.string.adv_body)) {
        Group(stringResource(R.string.adv_schedules), note = stringResource(R.string.adv_schedules_note)) { SchedulesEditor(ALL_APPS) }
        Group(stringResource(R.string.adv_cap), note = stringResource(R.string.adv_cap_note)) { DataCapEditor(ALL_APPS) }
        Group(stringResource(R.string.adv_ip), note = stringResource(R.string.adv_ip_note)) { IpRulesEditor(ALL_APPS) }
        Group(stringResource(R.string.adv_capture), note = stringResource(R.string.adv_capture_note)) { CaptureControls() }
    }
}

/** Start/stop a headers-only capture, save it as .pcap, or throw it away. */
@Composable
private fun CaptureControls() {
    val c = NetSentry.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val active by Capture.active.collectAsState()
    val running by Engine.running.collectAsState()
    val open = rememberProOpen(Feature.Capture)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.tcpdump.pcap")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val packets = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { Capture.export(context, it) } ?: 0 }.getOrDefault(0)
            }
            val text = if (packets > 0) context.getString(R.string.adv_capture_saved, packets) else context.getString(R.string.adv_capture_empty)
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
    Text(
        stringResource(
            when {
                active -> R.string.adv_capture_on
                !running -> R.string.adv_capture_needs_vpn
                else -> R.string.adv_capture_off
            },
        ),
        style = NetSentry.type.body,
        color = if (active) c.accentInk else c.muted,
    )
    if (active) {
        NetSentryButton(stringResource(R.string.adv_capture_stop), {
            haptics.confirm()
            Capture.stop()
        }, Modifier.fillMaxWidth())
    } else {
        NetSentryButton(stringResource(R.string.adv_capture_start), {
            if (!open) {
                Pro.ask(Feature.Capture)
            } else if (!Capture.start(context)) {
                Toast.makeText(context, R.string.adv_capture_unsupported, Toast.LENGTH_LONG).show()
            }
        }, Modifier.fillMaxWidth(), enabled = running)
    }
    NetSentryButton(stringResource(R.string.adv_capture_save), { save.launch("netsentry.pcap") }, Modifier.fillMaxWidth(), kind = ButtonKind.Tonal)
    NetSentryButton(stringResource(R.string.adv_capture_discard), { Capture.discard(context) }, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
}
