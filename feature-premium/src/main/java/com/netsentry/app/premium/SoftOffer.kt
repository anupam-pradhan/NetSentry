/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.Art
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.Illustration
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.pressClick
import com.netsentry.app.design.R as DesignR

/**
 * The one soft Pro offer, after the first value moment. A sheet that is dismissed by a swipe, the
 * scrim, Back, the close button or "Not now"; nothing is preselected or timed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoftOffer(kind: OfferKind, onPlans: () -> Unit, onDismiss: () -> Unit) {
    val c = NetSentry.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.surface) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.xl).padding(bottom = Spacing.xl).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Box(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(48.dp).clip(CircleShape).pressClick(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(DesignR.drawable.ph_x), stringResource(R.string.offer_close), Modifier.size(20.dp), tint = c.muted)
                }
            }
            Illustration(Art.Shield, Modifier.size(112.dp))
            val (title, body) = when (kind) {
                OfferKind.Value -> R.string.offer_title to R.string.offer_body
                OfferKind.RemoveAds -> R.string.offer_ads_title to R.string.offer_ads_body
                OfferKind.WinBack -> R.string.offer_back_title to R.string.offer_back_body
            }
            Text(stringResource(title), Modifier.semantics { heading() }, style = NetSentry.type.headline, textAlign = TextAlign.Center)
            Text(stringResource(body), style = NetSentry.type.body, color = c.muted, textAlign = TextAlign.Center)
            NetSentryButton(stringResource(R.string.offer_plans), onPlans, Modifier.fillMaxWidth())
            NetSentryButton(stringResource(R.string.unlock_not_now), onDismiss, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
        }
    }
}
