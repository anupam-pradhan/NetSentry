/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import com.netsentry.app.design.BackBar
import com.netsentry.app.design.figure
import com.netsentry.app.design.HexMark
import com.netsentry.app.design.ScreenTitle
import com.netsentry.app.design.SkeletonBlock
import com.netsentry.app.design.backPreview
import com.netsentry.app.design.contentWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import android.app.Activity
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Radii
import com.netsentry.app.design.SectionLabel
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.Tile
import com.netsentry.app.design.tabular
import java.util.Calendar
import kotlinx.coroutines.launch
import com.netsentry.app.design.R as DesignR

/**
 * NetSentry Pro: what it opens, the plans with Google Play's own prices (Yearly first), trial and
 * renewal terms in plain words, the ad-free day, restore. The close button stays pinned on top.
 */
@Composable
internal fun ProScreen(onBack: () -> Unit) {
    val back = PredictiveBack(onBack = onBack)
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

    Column(Modifier.fillMaxSize().backPreview(back).navigationBarsPadding()) {
        // Pinned, so closing never needs a scroll.
        BackBar(stringResource(R.string.pro_back), onBack, Modifier.contentWidth().padding(horizontal = Spacing.xl))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .contentWidth()
                .padding(horizontal = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            val intro = when {
                state.pro -> R.string.pro_active
                state.adRegion -> R.string.pro_ad_region
                else -> R.string.pro_other
            }
            ProHero(stringResource(intro))

            if (!state.pro) {
                SectionLabel(stringResource(R.string.pro_plans), Modifier.padding(top = Spacing.l))
                Plans(billing, activity)
                if (state.showAds) DayPass(state, activity)
            }

            SectionLabel(stringResource(R.string.pro_features), Modifier.padding(top = Spacing.l))
            Features(state)

            Tile(Modifier.fillMaxWidth().padding(top = Spacing.l)) {
                NetSentryButton(stringResource(R.string.pro_restore), { Pro.billing.restore() }, Modifier.fillMaxWidth(), kind = ButtonKind.Tonal)
                NetSentryButton(
                    stringResource(R.string.pro_manage),
                    { openUrl(context, Pro.subscriptionsUrl(null)) },
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.Text,
                )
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
}

internal fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** The Pro hero: the mark on a soft teal glow, the name in the display face, and one line on what this means here. */
@Composable
private fun ProHero(intro: String) {
    val c = NetSentry.colors
    val shape = RoundedCornerShape(Radii.large)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .background(Brush.radialGradient(listOf(c.primary.copy(alpha = 0.18f), c.primary.copy(alpha = 0f))))
            .border(1.dp, c.accentInk.copy(alpha = 0.4f), shape)
            .padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        HexMark(Modifier.size(64.dp))
        ScreenTitle(stringResource(R.string.pro_title), Modifier.semantics { heading() })
        Text(intro, style = NetSentry.type.body, color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Plans(billing: Billing.State, activity: Activity?) {
    val c = NetSentry.colors
    val context = LocalContext.current
    when {
        billing.plans.isNotEmpty() -> {
            // Yearly is chosen to start with (it leads the list); nothing is bought until the button.
            var chosen by remember { mutableStateOf<String?>(null) }
            val plan = billing.plans.firstOrNull { it.id == chosen }
                ?: billing.plans.firstOrNull { it.id == Billing.YEARLY } ?: billing.plans.first()
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                billing.plans.forEach { p ->
                    PlanRow(p, selected = p.id == plan.id, best = p.id == Billing.YEARLY) { chosen = p.id }
                }
            }
            val cta = when {
                plan.trialDays != null -> stringResource(R.string.plan_cta_trial, plan.trialDays)
                plan.subscription -> stringResource(R.string.plan_cta_subscribe)
                else -> stringResource(R.string.plan_cta_once)
            }
            NetSentryButton(cta, { activity?.let { Pro.billing.buy(it, plan) } }, Modifier.fillMaxWidth().padding(top = Spacing.s), enabled = activity != null)
            Terms(plan)
            if (plan.subscription) {
                NetSentryButton(
                    stringResource(R.string.pro_how_cancel),
                    { openUrl(context, Pro.subscriptionsUrl(plan.id)) },
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.Text,
                )
            }
        }
        billing.loaded -> Tile(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.pro_unavailable), style = NetSentry.type.body, color = c.muted)
            NetSentryButton(stringResource(R.string.pro_retry), { Pro.billing.refresh() }, kind = ButtonKind.Tonal)
        }
        else -> Column(
            Modifier.semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            // Plan-shaped placeholders while Google Play answers with prices.
            repeat(2) { SkeletonBlock(Modifier.fillMaxWidth().height(76.dp)) }
            Text(stringResource(R.string.pro_loading), style = NetSentry.type.label, color = c.muted)
        }
    }
}

/** What happens after tapping: trial length, the price after it, renewal, and how to cancel. */
@Composable
private fun Terms(plan: Billing.Plan) {
    val c = NetSentry.colors
    val period = stringResource(if (plan.id == Billing.YEARLY) R.string.plan_per_year else R.string.plan_per_month)
    val text = when {
        !plan.subscription -> stringResource(R.string.plan_terms_once)
        plan.trialDays != null -> stringResource(R.string.plan_terms_trial, plan.trialDays, plan.price, period)
        else -> stringResource(R.string.plan_terms_sub, plan.price, period)
    }
    Text(text, style = NetSentry.type.label, color = c.muted)
}

@Composable
private fun PlanRow(plan: Billing.Plan, selected: Boolean, best: Boolean, onSelect: () -> Unit) {
    val c = NetSentry.colors
    val shape = RoundedCornerShape(Radii.medium)
    val haptics = rememberHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) c.accentInk else c.outline, shape)
            .selectable(selected, role = Role.RadioButton) {
                if (!selected) haptics.tick()
                onSelect()
            }
            .heightIn(min = 72.dp)
            .padding(Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (best) {
                Text(
                    stringResource(R.string.plan_best),
                    Modifier.background(c.primary, RoundedCornerShape(Radii.small)).padding(horizontal = Spacing.s, vertical = 2.dp),
                    style = NetSentry.type.caption,
                    color = c.onPrimary,
                )
            }
            Text(stringResource(plan.nameRes), style = NetSentry.type.title)
            val note = plan.trialDays?.let { stringResource(R.string.plan_trial_days, it) } ?: stringResource(plan.noteRes)
            Text(note, style = NetSentry.type.label, color = if (plan.trialDays != null) c.accentInk else c.muted)
        }
        Column(horizontalAlignment = Alignment.End) {
            // The full price is the big number; the monthly share is only a small helper.
            Text(plan.price, style = figure(34), color = c.text)
            plan.perMonth?.let {
                Text(stringResource(R.string.plan_per_month_share, it), style = NetSentry.type.label.tabular(), color = c.muted)
            }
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
        val circle = androidx.compose.foundation.shape.CircleShape
        if (!state.bannerOn(now)) {
            // Earned: one clear line, no further asks today.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                androidx.compose.foundation.layout.Box(Modifier.size(44.dp).background(c.primary, circle), contentAlignment = Alignment.Center) {
                    Icon(painterResource(DesignR.drawable.ph_check), null, Modifier.size(22.dp), tint = c.onPrimary)
                }
                Text(stringResource(R.string.adfree_active), Modifier.weight(1f), style = NetSentry.type.body.copy(fontWeight = FontWeight.Bold))
            }
            return@Tile
        }
        Text(stringResource(R.string.adfree_body, total), style = NetSentry.type.body, color = c.muted)
        // One disc per ad: ticked once watched, the next one ringed in the accent, the rest waiting.
        Row(Modifier.fillMaxWidth().padding(vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until total) {
                val done = i < watched
                val next = i == watched
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .size(48.dp)
                        .background(if (done) c.primary else androidx.compose.ui.graphics.Color.Transparent, circle)
                        .border(2.dp, if (done) c.primary else if (next) c.accentInk else c.outline, circle),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) {
                        Icon(painterResource(DesignR.drawable.ph_check), null, Modifier.size(22.dp), tint = c.onPrimary)
                    } else {
                        Text((i + 1).toString(), style = figure(24), color = if (next) c.accentInk else c.muted)
                    }
                }
                if (i < total - 1) {
                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = Spacing.s)
                            .height(2.dp)
                            .background(if (i < watched) c.primary else c.outline, RoundedCornerShape(1.dp)),
                    )
                }
            }
        }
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
            enabled = !waiting && activity != null,
        )
    }
}

/** Every Pro feature with its state: open (with a plan, or free here with ads) or needs a plan. */
@Composable
private fun Features(state: PremiumState) {
    val c = NetSentry.colors
    Tile(Modifier.fillMaxWidth()) {
        Feature.entries.forEachIndexed { i, feature ->
            if (i > 0) HorizontalDivider(color = c.outline)
            val open = state.has(feature.key)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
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
                        state.pro -> R.string.pro_item_open
                        state.adRegion -> R.string.pro_item_free_ads
                        else -> R.string.pro_item_locked
                    }
                    Text(stringResource(note), style = NetSentry.type.label, color = c.muted)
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
