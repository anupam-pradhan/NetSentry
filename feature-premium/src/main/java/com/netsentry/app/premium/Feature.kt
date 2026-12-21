/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import androidx.annotation.StringRes

/**
 * The extras that NetSentry Pro opens. Everything else (per-app blocking, the live log, domain rules,
 * built-in blocklists, DNS, today's dashboard) is free for everyone. In ad countries these extras are free
 * too, paid for by ads; everywhere else they need a plan.
 */
enum class Feature(val key: String, @StringRes val title: Int) {
    Lockdown("lockdown", R.string.feature_lockdown),
    CustomLists("custom_lists", R.string.feature_custom_lists),
    VpnRouting("vpn_routing", R.string.feature_vpn_routing),
    Tor("tor", R.string.feature_tor),
    Map("map", R.string.feature_map),
    History("history", R.string.feature_history),
    Export("export", R.string.feature_export),
    Schedules("schedules", R.string.feature_schedules),
    DataCaps("data_caps", R.string.feature_data_caps),
    Profiles("profiles", R.string.feature_profiles),
    ForegroundOnly("foreground_only", R.string.feature_foreground_only),
    IpRules("ip_rules", R.string.feature_ip_rules),
    PinLock("pin_lock", R.string.feature_pin_lock),
    Capture("capture", R.string.feature_capture),
    AutoBackup("auto_backup", R.string.feature_auto_backup),
    DualSim("dual_sim", R.string.feature_dual_sim),
    FocusCustom("focus_custom", R.string.feature_focus_custom),
    PrivacyDetails("privacy_details", R.string.feature_privacy_details),
    CountryBlock("country_block", R.string.feature_country_block),
    PackAutoBlock("pack_auto_block", R.string.feature_pack_auto_block),
    GameMulti("game_multi", R.string.feature_game_multi),
    SpeedLimit("speed_limit", R.string.feature_speed_limit),
}
