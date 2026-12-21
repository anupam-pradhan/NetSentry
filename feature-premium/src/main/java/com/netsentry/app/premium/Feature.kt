/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import androidx.annotation.StringRes

/**
 * The extras that NetSentry Pro opens. Everything else (per-app blocking, the live log, domain rules,
 * built-in blocklists, DNS, today's dashboard) is free for everyone. In ad countries each extra can
 * also be opened for [PremiumState.UNLOCK_MS] with one rewarded ad.
 */
enum class Feature(val key: String, @StringRes val title: Int) {
    Lockdown("lockdown", R.string.feature_lockdown),
    CustomLists("custom_lists", R.string.feature_custom_lists),
    VpnRouting("vpn_routing", R.string.feature_vpn_routing),
    Tor("tor", R.string.feature_tor),
    Map("map", R.string.feature_map),
    History("history", R.string.feature_history),
    Export("export", R.string.feature_export),
}
