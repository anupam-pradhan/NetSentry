package com.netsentry.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.Art
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.HexMark
import com.netsentry.app.design.Illustration
import com.netsentry.app.design.Motion
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Radii
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.highlighted
import com.netsentry.app.design.rememberHaptics
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private enum class Step(@StringRes val title: Int, @StringRes val body: Int, @StringRes val action: Int, val art: Art) {
    Local(R.string.onb_local_title, R.string.onb_local_body, R.string.onb_next, Art.Globe),
    Private(R.string.onb_private_title, R.string.onb_private_body, R.string.onb_next, Art.Lock),
    NoDecryption(R.string.onb_tls_title, R.string.onb_tls_body, R.string.onb_next, Art.Envelope),
    Vpn(R.string.onb_vpn_title, R.string.onb_vpn_body, R.string.onb_vpn_action, Art.Shield),
    Notifications(R.string.onb_notif_title, R.string.onb_notif_body, R.string.onb_notif_action, Art.Bell),
    Battery(R.string.onb_battery_title, R.string.onb_battery_body, R.string.onb_finish, Art.Battery),
    ;

    val isPermission get() = ordinal >= Vpn.ordinal
}

/**
 * Three swipeable intro pages, then the three things NetSentry needs (VPN consent, notifications on
 * Android 13+, battery), one per page, each saying why before asking. Every ask can be skipped and
 * granted later. No plans or prices here: the first minutes are about trust.
 */
@Composable
internal fun Onboarding(onDone: () -> Unit) {
    val context = LocalContext.current
    // Notifications are asked in context, right after protection is first switched on (see NotificationPrimer).
    val steps = remember { Step.entries.filter { it != Step.Notifications } }
    val pager = rememberPagerState { steps.size }
    val scope = rememberCoroutineScope()
    val reduceMotion = NetSentry.reduceMotion
    val haptics = rememberHaptics()
    val go: (Int) -> Unit = { target ->
        scope.launch { if (reduceMotion) pager.scrollToPage(target) else pager.animateScrollToPage(target) }
    }
    val next = { if (pager.currentPage == steps.lastIndex) onDone() else go(pager.currentPage + 1) }
    BackHandler(enabled = pager.currentPage > 0) { go(pager.currentPage - 1) }
    // A soft tick as each page settles (not on first show).
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { haptics.tick() } }

    // Permission steps move on whatever the answer: everything can be granted later.
    val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { next() }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { next() }
    val step = steps[pager.currentPage]
    val firstPermission = steps.indexOfFirst { it.isPermission }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = Spacing.xl, vertical = Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TopRow(
            showSkip = !step.isPermission,
            onSkip = { go(firstPermission) },
        )
        HorizontalPager(
            pager,
            Modifier.weight(1f).widthIn(max = PAGE_MAX_WIDTH),
            // Intro pages swipe freely; permission pages move only by their buttons (or Back).
            userScrollEnabled = !step.isPermission,
        ) { page ->
            StepPage(steps[page], steps, pager, page)
        }
        Progress(pager, steps.size, Modifier.padding(vertical = Spacing.l))
        Column(Modifier.widthIn(max = PAGE_MAX_WIDTH).fillMaxWidth()) {
            if (step == Step.Battery) {
                NetSentryButton(
                    stringResource(R.string.onb_battery_action),
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    kind = ButtonKind.Tonal,
                )
                Spacer(Modifier.height(Spacing.m))
            }
            NetSentryButton(
                stringResource(step.action),
                onClick = {
                    when (step) {
                        Step.Vpn -> VpnService.prepare(context)?.let(vpnConsent::launch) ?: next()
                        Step.Notifications -> notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> next()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            // Same slot every page, so the primary button never jumps.
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                if (step == Step.Vpn || step == Step.Notifications) {
                    NetSentryButton(stringResource(R.string.onb_not_now), onClick = next, modifier = Modifier.fillMaxWidth(), kind = ButtonKind.Text)
                }
            }
        }
    }
}

/** The mark and name at the start; Skip at the end while on the intro pages. */
@Composable
private fun TopRow(showSkip: Boolean, onSkip: () -> Unit) {
    val c = NetSentry.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        HexMark(Modifier.size(26.dp))
        Spacer(Modifier.size(Spacing.s))
        Text(
            stringResource(R.string.app_name),
            Modifier.weight(1f),
            style = NetSentry.type.title.copy(fontFamily = com.netsentry.app.design.Grotesk, fontWeight = FontWeight.SemiBold),
            color = c.text,
        )
        AnimatedContent(
            showSkip,
            transitionSpec = { fadeIn(Motion.emphasized(Motion.MEDIUM)) togetherWith fadeOut(Motion.emphasized(Motion.SHORT)) },
            label = "skip",
        ) { show ->
            if (show) NetSentryButton(stringResource(R.string.onb_skip), onSkip, kind = ButtonKind.Text) else Spacer(Modifier.size(48.dp))
        }
    }
}

/**
 * One page: the illustration (its rings and glyph slide at different rates as the page moves, for
 * depth), an eyebrow for permission steps, the title and the why. Scrolls if the text is very large.
 */
@Composable
private fun StepPage(step: Step, steps: List<Step>, pager: PagerState, page: Int) {
    val c = NetSentry.colors
    val offset = { (pager.currentPage - page) + pager.currentPageOffsetFraction }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
    ) {
        Illustration(
            step.art,
            Modifier.fillMaxWidth().height(260.dp),
            parallax = { offset().coerceIn(-1f, 1f) },
            floating = true,
        )
        Spacer(Modifier.height(Spacing.xxl))
        if (step.isPermission) {
            val permissions = steps.filter { it.isPermission }
            Text(
                stringResource(R.string.onb_permission_step, permissions.indexOf(step) + 1, permissions.size).uppercase(),
                Modifier
                    .border(1.dp, c.accentInk.copy(alpha = 0.5f), RoundedCornerShape(Radii.small))
                    .padding(horizontal = Spacing.s, vertical = Spacing.xs),
                style = NetSentry.type.caption,
                color = c.accentInk,
            )
            Spacer(Modifier.height(Spacing.m))
        }
        Text(highlighted(stringResource(step.title)), Modifier.semantics { heading() }, style = NetSentry.type.headline)
        Spacer(Modifier.height(Spacing.m))
        Text(
            if (step == Step.Battery) {
                stringResource(step.body, Build.MANUFACTURER.replaceFirstChar { it.uppercase() })
            } else {
                stringResource(step.body)
            },
            style = NetSentry.type.body,
            color = c.muted,
        )
    }
}

/**
 * Progress: one short track per page. The current page's track stretches wide and fills with teal
 * as you swipe, following the finger (read in the draw phase, so paging never recomposes it).
 */
@Composable
private fun Progress(pager: PagerState, count: Int, modifier: Modifier) {
    val c = NetSentry.colors
    val description = stringResource(R.string.onb_progress, pager.currentPage + 1, count)
    Canvas(Modifier.then(modifier).size(width = PROGRESS_WIDTH, height = 6.dp).semantics { contentDescription = description }) {
        val gap = 6.dp.toPx()
        val h = size.height
        val position = pager.currentPage + pager.currentPageOffsetFraction
        // Each track's weight: 1 normally, up to WIDE for the page you're on, blended while swiping.
        val weights = List(count) { i -> 1f + (WIDE - 1f) * (1f - (position - i).absoluteValue).coerceIn(0f, 1f) }
        val unit = (size.width - gap * (count - 1)) / weights.sum()
        var x = 0f
        weights.forEachIndexed { i, w ->
            val width = w * unit
            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - x - width else x
            val done = i <= position
            drawRoundRect(if (done) c.accentInk else c.outline, Offset(left, 0f), Size(width, h), CornerRadius(h / 2))
            x += width + gap
        }
    }
}

private val PAGE_MAX_WIDTH = 520.dp
private val PROGRESS_WIDTH = 132.dp
private const val WIDE = 3.2f
