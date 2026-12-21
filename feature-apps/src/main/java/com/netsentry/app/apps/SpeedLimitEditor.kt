/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.apps

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.ChoiceChips
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.Radii
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.SwitchRow
import com.netsentry.app.engine.Engine
import com.netsentry.app.engine.SpeedMeter
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.ProBadge
import com.netsentry.app.premium.proOr
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.rules.Route
import com.netsentry.app.rules.Routing
import com.netsentry.app.rules.SpeedLimit
import com.netsentry.app.rules.SpeedLimits
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** The speed limit is off on low-RAM phones: one more relay thread and its buffers aren't worth it there. */
internal fun speedLimitSupported(context: Context): Boolean =
    context.getSystemService(ActivityManager::class.java)?.isLowRamDevice != true

/**
 * Per-app speed limit (Pro, beta): download and upload presets plus a custom slider, and the live speed
 * next to the limit. Tor and Your VPN win over a limit, so it is noted (and not applied) there.
 */
@Composable
internal fun SpeedLimitEditor(uid: Int) {
    val c = NetSentry.colors
    val limits by SpeedLimits.limits.collectAsState()
    val routes by Routing.routes.collectAsState()
    val vpnForAll by Routing.vpnForAll.collectAsState()
    val wireGuard by Routing.wireGuard.collectAsState()
    val open = rememberProOpen(Feature.SpeedLimit)
    val limit = limits[uid]
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            BetaBadge()
            if (!open) ProBadge()
        }
        SwitchRow(
            stringResource(R.string.speed_switch),
            limit != null,
            { on ->
                if (!on) {
                    SpeedLimits.set(uid, null)
                } else {
                    proOr(Feature.SpeedLimit) { SpeedLimits.set(uid, SpeedLimit(DEFAULT_KBPS, DEFAULT_KBPS)) }
                }
            },
            subtitle = stringResource(R.string.speed_body),
        )
        if (limit == null) return@Column
        // Same rule as the engine (SpeedLimits.active): only apps that go out directly are limited.
        val routed = (routes[uid] ?: Route.Direct) != Route.Direct || vpnForAll && wireGuard != null
        if (routed) {
            Text(stringResource(R.string.speed_routed), style = NetSentry.type.label, color = c.warning)
        } else {
            LiveLine(uid, limit)
        }
        HorizontalDivider(color = c.outline)
        DirectionPicker(stringResource(R.string.speed_down), limit.downKbps) { SpeedLimits.set(uid, limit.copy(downKbps = it)) }
        DirectionPicker(stringResource(R.string.speed_up), limit.upKbps) { SpeedLimits.set(uid, limit.copy(upKbps = it)) }
        Text(stringResource(R.string.speed_note), style = NetSentry.type.label, color = c.muted)
    }
}

@Composable
private fun LiveLine(uid: Int, limit: SpeedLimit) {
    val c = NetSentry.colors
    val running by Engine.running.collectAsState()
    val live by SpeedMeter.live.collectAsState()
    if (!running) {
        Text(stringResource(R.string.speed_when_on), style = NetSentry.type.label, color = c.muted)
        return
    }
    val now = live[uid]
    val down = speedText((now?.downBytesPerSec ?: 0) * BITS / KILO)
    val up = speedText((now?.upBytesPerSec ?: 0) * BITS / KILO)
    Text(
        stringResource(R.string.speed_live, down, limitText(limit.downKbps), up, limitText(limit.upKbps)),
        style = NetSentry.type.label,
        color = c.accentInk,
    )
}

/** Presets, "No limit" and "Custom" (a slider from 32 kbps to 50 Mbps, on a log scale). */
@Composable
private fun DirectionPicker(title: String, kbps: Int, onChange: (Int) -> Unit) {
    val presets = SpeedLimits.PRESETS_KBPS
    var custom by remember { mutableStateOf(kbps > 0 && kbps !in presets) }
    val labels = listOf(stringResource(R.string.speed_none)) + presets.map { speedText(it.toLong()) } + stringResource(R.string.speed_custom)
    val selected = when {
        custom -> labels.lastIndex
        kbps <= 0 -> 0
        else -> presets.indexOf(kbps) + 1
    }
    Text(title, style = NetSentry.type.body)
    ChoiceChips(labels, selected, { i ->
        when (i) {
            0 -> {
                custom = false
                onChange(0)
            }
            labels.lastIndex -> {
                custom = true
            }
            else -> {
                custom = false
                onChange(presets[i - 1])
            }
        }
    })
    if (!custom) return
    var position by remember(kbps) { mutableFloatStateOf(toSlider(kbps.takeIf { it > 0 } ?: DEFAULT_KBPS)) }
    val shown = fromSlider(position)
    val description = stringResource(R.string.speed_slider, title, speedText(shown.toLong()))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = position,
            onValueChange = { position = it },
            onValueChangeFinished = { onChange(fromSlider(position)) },
            modifier = Modifier.weight(1f).semantics { contentDescription = description },
            colors = SliderDefaults.colors(
                thumbColor = NetSentry.colors.primary,
                activeTrackColor = NetSentry.colors.primary,
                inactiveTrackColor = NetSentry.colors.surfaceVariant,
            ),
        )
        Text(speedText(shown.toLong()), Modifier.padding(start = Spacing.s), style = NetSentry.type.label)
    }
}

@Composable
private fun BetaBadge() {
    val c = NetSentry.colors
    Text(
        stringResource(R.string.speed_beta).uppercase(),
        Modifier.background(c.surfaceVariant, RoundedCornerShape(Radii.small)).padding(horizontal = Spacing.s, vertical = 2.dp),
        style = NetSentry.type.caption,
        color = c.accentInk,
    )
}

@Composable
private fun limitText(kbps: Int) = if (kbps <= 0) stringResource(R.string.speed_none) else speedText(kbps.toLong())

@Composable
private fun speedText(kbps: Long): String = if (kbps >= KILO) {
    val mbps = kbps / KILO.toDouble()
    val text = if (mbps >= TEN || mbps == mbps.roundToInt().toDouble()) mbps.roundToInt().toString() else "%.1f".format(mbps)
    stringResource(R.string.speed_mbps, text)
} else {
    stringResource(R.string.speed_kbps, kbps)
}

private val LOG_RANGE = ln(SpeedLimits.MAX_KBPS.toDouble() / SpeedLimits.MIN_KBPS)

private fun toSlider(kbps: Int): Float =
    (ln(kbps.coerceIn(SpeedLimits.MIN_KBPS, SpeedLimits.MAX_KBPS).toDouble() / SpeedLimits.MIN_KBPS) / LOG_RANGE).toFloat()

/** Log scale, rounded to a readable step (8 kbps below 1 Mbps, 100 kbps above). */
private fun fromSlider(position: Float): Int {
    val raw = SpeedLimits.MIN_KBPS * (SpeedLimits.MAX_KBPS.toDouble() / SpeedLimits.MIN_KBPS).pow(position.toDouble())
    val step = if (raw >= KILO) FINE_STEP_MBPS else FINE_STEP_KBPS
    return ((raw / step).roundToInt() * step).coerceIn(SpeedLimits.MIN_KBPS, SpeedLimits.MAX_KBPS)
}

private const val DEFAULT_KBPS = 1_000
private const val KILO = 1_000L
private const val BITS = 8
private const val TEN = 10.0
private const val FINE_STEP_KBPS = 8
private const val FINE_STEP_MBPS = 100
