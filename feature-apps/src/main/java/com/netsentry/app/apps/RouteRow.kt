package com.netsentry.app.apps

import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.ButtonKind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.SegmentedControl
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.NetSentry
import com.netsentry.app.engine.BuiltInTor
import com.netsentry.app.engine.Engine
import com.netsentry.app.engine.TorState
import com.netsentry.app.rules.Route
import com.netsentry.app.rules.Routing
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.Pro
import com.netsentry.app.premium.ProBadge
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.design.R as DesignR

/** Where this app's traffic goes: direct, through Tor (built in), or through the user's WireGuard server. */
@Composable
internal fun RouteRow(uid: Int, name: String) {
    val c = NetSentry.colors
    val routes by Routing.routes.collectAsState()
    val wireGuard by Routing.wireGuard.collectAsState()
    val route = routes[uid] ?: Route.Direct

    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(DesignR.drawable.ph_lock_key_light),
            null,
            Modifier.size(20.dp),
            tint = if (route == Route.Direct) c.text else c.accentInk,
        )
        Text(stringResource(R.string.route_title), Modifier.weight(1f).padding(start = Spacing.m), style = NetSentry.type.body)
        // Tor and Your VPN are Pro (free in ad countries). An app already on one keeps it until moved back to Direct.
        val torOpen = rememberProOpen(Feature.Tor)
        val vpnOpen = rememberProOpen(Feature.VpnRouting)
        if (route == Route.Direct && !(torOpen && vpnOpen)) ProBadge()
    }
    SegmentedControl(
        listOf(stringResource(R.string.route_direct), stringResource(R.string.route_tor), stringResource(R.string.route_vpn)),
        route.ordinal,
        { picked ->
            val target = Route.entries[picked]
            val feature = when (target) {
                Route.Tor -> Feature.Tor
                Route.Vpn -> Feature.VpnRouting
                Route.Direct -> null
            }
            if (feature == null || target == route || Pro.isOpen(feature)) Routing.set(uid, target) else Pro.ask(feature)
        },
    )
    when (route) {
        Route.Direct -> if (Routing.vpnForAll.collectAsState().value && wireGuard != null) {
            Note(stringResource(R.string.route_vpn_all), warn = false)
        }
        Route.Tor -> TorStatus(name)
        Route.Vpn -> {
            val wg = wireGuard
            if (wg == null) {
                Note(stringResource(R.string.route_vpn_missing, name), warn = true)
            } else {
                Note(stringResource(R.string.route_vpn_on, wg.endpoint), warn = false)
            }
        }
    }
}

/** Tor runs inside NetSentry; until it has connected, this app stays offline rather than going direct. */
@Composable
private fun TorStatus(name: String) {
    val state by BuiltInTor.state.collectAsState()
    val running by Engine.running.collectAsState()
    val context = LocalContext.current
    when {
        !running -> Note(stringResource(R.string.tor_when_on), warn = false)
        state == TorState.On -> Note(stringResource(R.string.tor_on), warn = false)
        state == TorState.Failed -> {
            Note(stringResource(R.string.tor_failed, name), warn = true)
            NetSentryButton(
                stringResource(R.string.tor_retry),
                { BuiltInTor.retry(context) },
                Modifier.fillMaxWidth(),
                kind = ButtonKind.Tonal,
            )
        }
        else -> Note(stringResource(R.string.tor_connecting, name), warn = true)
    }
}

@Composable
private fun Note(text: String, warn: Boolean) {
    Text(text, style = NetSentry.type.label, color = if (warn) NetSentry.colors.warning else NetSentry.colors.muted)
}
