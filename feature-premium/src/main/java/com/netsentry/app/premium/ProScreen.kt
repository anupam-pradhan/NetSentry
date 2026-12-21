/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import android.app.Activity
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Radii
import com.netsentry.app.design.SectionLabel
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.Tile
import com.netsentry.app.design.tabular
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.launch
import com.netsentry.app.design.R as DesignR

/** NetSentry Pro: what it opens, the plans with Google Play's own prices, the ad-free day, restore. */
@Composable
internal fun ProScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val c = NetSentry.colors
    val context = LocalContext.current
    val activity = context.findActivity()
    val state = rememberPremiumState()
    val billing by Pro.billing.state.collectAsState()
    val privacyChoices by Pro.ads.privacyChoices.collectAsState()

    LaunchedEffect(Unit) { Pro.billing.refresh() }
    LaunchedEffect(billing.message) {
        billing.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            Pro.billing.clearMessage()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onBack),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Icon(painterResource(DesignR.drawable.ph_arrow_left), stringResource(R.string.pro_back), Modifier.size(20.dp), tint = c.text)
            SectionLabel(stringResource(R.string.pro_back))
        }
        Text(stringResource(R.string.pro_title), style = NetSentry.type.headline)
        val intro = when {
            state.pro -> R.string.pro_active
            state.adRegion -> R.string.pro_ad_region
            else -> R.string.pro_other
        }
        Text(stringResource(intro), style = NetSentry.type.body, color = c.muted)

        if (!state.pro) {
            SectionLabel(stringResource(R.string.pro_plans), Modifier.padding(top = Spacing.l))
            Plans(billing, activity)
            if (state.showAds) DayPass(state, activity)
        }

        SectionLabel(stringResource(R.string.pro_features), Modifier.padding(top = Spacing.l))
        Features(state)

        Tile(Modifier.fillMaxWidth().padding(top = Spacing.l)) {
            NetSentryButton(stringResource(R.string.pro_restore), { Pro.billing.restore() }, Modifier.fillMaxWidth(), kind = ButtonKind.Tonal)
            if (privacyChoices && activity != null) {
                NetSentryButton(
                    stringResource(R.string.ads_privacy_choices),
                    { Pro.ads.showPrivacyChoices(activity) },
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.Text,
                )
            }
        }
        Text(stringResource(R.string.pro_payment_note), style = NetSentry.type.label, color = c.muted)
        Spacer(Modifier.padding(bottom = Spacing.xxl))
    }
}

@Composable
private fun Plans(billing: Billing.State, activity: Activity?) {
    val c = NetSentry.colors
    when {
        billing.plans.isNotEmpty() -> billing.plans.forEach { plan ->
            PlanRow(plan, best = plan.id == Billing.YEARLY) { activity?.let { Pro.billing.buy(it, plan) } }
        }
        billing.loaded -> Tile(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.pro_unavailable), style = NetSentry.type.body, color = c.muted)
        }
        else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            CircularProgressIndicator(Modifier.size(18.dp), color = c.accentInk, strokeWidth = 2.dp)
            Text(stringResource(R.string.pro_loading), style = NetSentry.type.body, color = c.muted)
        }
    }
}

@Composable
private fun PlanRow(plan: Billing.Plan, best: Boolean, onBuy: () -> Unit) {
    val c = NetSentry.colors
    val shape = RoundedCornerShape(Radii.medium)
    Tile(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(if (best) 2.dp else 1.dp, if (best) c.accentInk else c.outline, shape),
        onClick = onBuy,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(plan.nameRes), style = NetSentry.type.title)
                Text(stringResource(plan.noteRes), style = NetSentry.type.label, color = c.muted)
                if (best) Text(stringResource(R.string.plan_best), style = NetSentry.type.caption, color = c.accentInk)
            }
            Text(plan.price, style = NetSentry.type.title.tabular(), color = c.accentInk)
        }
    }
}

@Composable
private fun DayPass(state: PremiumState, activity: Activity?) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf(false) }
    val now = rememberMinute()
    val today = startOfDay(now)
    val watched = state.adPassProgress(today)
    val total = PremiumState.AD_PASS_ADS

    SectionLabel(stringResource(R.string.adfree_title), Modifier.padding(top = Spacing.l))
    Tile(Modifier.fillMaxWidth()) {
        if (!state.bannerOn(now)) {
            Text(stringResource(R.string.adfree_active), style = NetSentry.type.body)
            return@Tile
        }
        Text(stringResource(R.string.adfree_body, total), style = NetSentry.type.body, color = c.muted)
        LinearProgressIndicator(
            progress = { watched / total.toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = c.primary,
            trackColor = c.surfaceVariant,
        )
        Text(stringResource(R.string.adfree_progress, watched, total), style = NetSentry.type.label.tabular(), color = c.muted)
        NetSentryButton(
            stringResource(if (waiting) R.string.unlock_loading else R.string.adfree_watch),
            {
                val host = activity ?: return@NetSentryButton
                waiting = true
                scope.launch {
                    val result = Pro.ads.reward(host)
                    waiting = false
                    if (result == Ads.Reward.CLOSED) {
                        Toast.makeText(context, R.string.adfree_closed, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    val day = startOfDay(System.currentTimeMillis())
                    Pro.store.update { it.withAdWatched(day, startOfDay(day + 26 * HOUR_MS)) }
                    if (result == Ads.Reward.GIFT) Toast.makeText(context, R.string.adfree_gift, Toast.LENGTH_LONG).show()
                }
            },
            Modifier.fillMaxWidth(),
            kind = ButtonKind.Tonal,
            enabled = !waiting && activity != null,
        )
    }
}

/** Every Pro feature with its state: open with Pro, open until a time, or locked. */
@Composable
private fun Features(state: PremiumState) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val now = rememberMinute()
    Tile(Modifier.fillMaxWidth()) {
        Feature.entries.forEachIndexed { i, feature ->
            if (i > 0) HorizontalDivider(color = c.outline)
            val until = state.unlockedUntil(feature.key, now)
            val open = state.has(feature.key, now)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(enabled = !open && state.showAds) { Pro.ask(feature) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                Icon(
                    painterResource(if (open) DesignR.drawable.ph_check else LockIcon),
                    null,
                    Modifier.size(20.dp),
                    tint = if (open) c.accentInk else c.muted,
                )
                Column(Modifier.weight(1f)) {
                    Text(stringResource(feature.title), style = NetSentry.type.body)
                    val note = when {
                        state.pro -> stringResource(R.string.pro_item_open)
                        until != null -> stringResource(R.string.pro_item_until, DateFormat.getTimeFormat(context).format(Date(until)))
                        state.showAds -> stringResource(R.string.pro_item_locked_ad)
                        else -> stringResource(R.string.pro_item_locked)
                    }
                    Text(note, style = NetSentry.type.label, color = c.muted)
                }
            }
        }
    }
}

private const val HOUR_MS = 60 * 60 * 1000L

internal fun startOfDay(now: Long): Long = Calendar.getInstance().apply {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis
