/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.map

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.ProSwitchRow
import com.netsentry.app.rules.ALL_APPS
import com.netsentry.app.rules.CountryRules
import com.netsentry.app.design.R as DesignR

/** Block every app's connections to [iso] (Pro). Unblocking always works. */
@Composable
internal fun CountryBlockRow(iso: String, name: String) {
    val rules by CountryRules.rules.collectAsState()
    val haptics = rememberHaptics()
    val all = rules[ALL_APPS].orEmpty()
    val blocked = iso.uppercase() in all
    ProSwitchRow(
        Feature.CountryBlock,
        stringResource(R.string.map_block_country, name),
        blocked,
        { on ->
            if (on) haptics.reject() else haptics.confirm()
            CountryRules.set(ALL_APPS, if (on) all + iso.uppercase() else all - iso.uppercase())
        },
        Modifier.padding(top = Spacing.s),
        subtitle = stringResource(R.string.map_block_country_body),
        icon = DesignR.drawable.ph_prohibit,
    )
}
