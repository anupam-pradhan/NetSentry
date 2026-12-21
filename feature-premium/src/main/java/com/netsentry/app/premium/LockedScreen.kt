/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import com.netsentry.app.design.Art
import com.netsentry.app.design.Illustration
import com.netsentry.app.design.contentWidth
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Spacing

/** Stands in for a whole Pro screen (the map tab) while it is locked. */
@Composable
fun LockedScreen(feature: Feature, @StringRes body: Int, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val name = stringResource(feature.title)
    Column(
        modifier.fillMaxSize().contentWidth(MaxLockedWidth).padding(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.m, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Illustration(Art.Lock, Modifier.size(150.dp), floating = true)
        Text(stringResource(R.string.locked_title, name), style = NetSentry.type.headline, textAlign = TextAlign.Center)
        Text(stringResource(body), style = NetSentry.type.body, color = c.muted, textAlign = TextAlign.Center)
        NetSentryButton(stringResource(R.string.locked_open), { Pro.ask(feature) }, Modifier.fillMaxWidth().padding(top = Spacing.s))
    }
}

/** Map-tab body text, kept here so the app module needs no Pro strings of its own. */
val MapLockedBody: Int = R.string.locked_map_body

private val MaxLockedWidth = 480.dp
