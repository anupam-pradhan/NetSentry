/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import com.netsentry.app.design.pressClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.netsentry.app.design.NetSentry

/**
 * Put once at the end of the main shell (never on onboarding): asks Google's consent form when ads
 * apply, then shows the unlock dialog and the Pro screen whenever a screen asks for them.
 */
@Composable
fun ProOverlays() {
    if (!Pro.ready) return
    val context = LocalContext.current
    val state by Pro.store.flow.collectAsState()
    val asking by Pro.prompt.collectAsState()
    val plans by Pro.plansOpen.collectAsState()
    val offer by Pro.offer.collectAsState()

    LaunchedEffect(Unit) { Pro.billing.refresh() }
    // The Play country may arrive after the first launch, so start ads whenever they begin to apply.
    LaunchedEffect(state.showAds) {
        if (state.showAds) context.findActivity()?.let(Pro.ads::prepare)
    }

    val kind = offer
    if (kind != null && !plans) SoftOffer(kind, onPlans = { Pro.dismissOffer(); Pro.openPlans() }, onDismiss = Pro::dismissOffer)
    asking?.let { feature ->
        UnlockDialog(feature, onDismiss = Pro::dismissPrompt, onShowPlans = Pro::openPlans)
    }
    if (plans) {
        // Takes every touch, so nothing on the tab underneath reacts.
        val swallow = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .background(NetSentry.colors.background)
                .clickable(interactionSource = swallow, indication = null) {}
                .statusBarsPadding(),
        ) {
            ProScreen(onBack = Pro::closePlans)
        }
    }
}

/** The banner for the main tabs: only in ad countries, without a plan or a day pass, and not over the Pro screen. */
@Composable
fun ProBanner(modifier: Modifier = Modifier) {
    if (!Pro.ready) return
    val state by Pro.store.flow.collectAsState()
    val adsReady by Pro.ads.ready.collectAsState()
    val plans by Pro.plansOpen.collectAsState()
    val now = rememberMinute()
    if (!(adsReady && !plans && state.bannerOn(now))) return
    val c = NetSentry.colors
    // A solid strip with rounded top corners, so page content never shows through around the ad.
    androidx.compose.foundation.layout.Column(
        modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .background(c.background)
            .padding(top = 8.dp, bottom = 4.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.End,
    ) {
        // The way out of ads sits right where the ad is: three short ads clear the day, or a plan clears them for good.
        androidx.compose.material3.Text(
            androidx.compose.ui.res.stringResource(R.string.adfree_remove),
            Modifier
                .padding(bottom = 6.dp, end = 16.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(percent = 50))
                .background(c.surfaceVariant)
                .pressClick { Pro.openPlans() }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            style = NetSentry.type.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            color = c.text,
        )
        AdBanner(Pro.config.bannerId, Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally))
    }
}
