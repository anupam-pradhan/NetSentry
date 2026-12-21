/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.Radii
import com.netsentry.app.design.Spacing
import kotlinx.coroutines.delay
import com.netsentry.app.design.R as DesignR

/** Lock icon drawn on gated controls. */
val LockIcon: Int = DesignR.drawable.ph_lock_simple

/** The Pro state, re-read every minute so a 24-hour unlock closes on time. */
@Composable
fun rememberPremiumState(): PremiumState {
    if (!Pro.ready) return PremiumState(pro = true)
    val state by Pro.store.flow.collectAsState()
    return state
}

/** Wall-clock time that ticks once a minute while on screen. */
@Composable
fun rememberMinute(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(TICK_MS)
        }
    }
    return now
}

/** True when [feature] is open right now; recomposes when Pro changes or an unlock runs out. */
@Composable
fun rememberProOpen(feature: Feature): Boolean {
    val state = rememberPremiumState()
    val now = rememberMinute()
    return state.has(feature.key, now)
}

/** A small lock on a disc, for the corner of a round gated button. */
@Composable
fun LockCorner(modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    Box(modifier.size(18.dp).background(c.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(LockIcon), null, Modifier.size(11.dp), tint = c.accentInk)
    }
}

/** "Pro" with a lock, beside the name of a gated setting. */
@Composable
fun ProBadge(modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    Row(
        modifier
            .background(c.surfaceVariant, RoundedCornerShape(Radii.small))
            .padding(horizontal = Spacing.s, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Icon(painterResource(LockIcon), null, Modifier.size(12.dp), tint = c.accentInk)
        Text(stringResource(R.string.pro_badge), style = NetSentry.type.caption, color = c.accentInk)
    }
}

private const val TICK_MS = 60_000L
