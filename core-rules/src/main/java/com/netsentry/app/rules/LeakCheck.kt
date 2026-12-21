/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

enum class LeakKind { ProtectionOff, PrivateDnsStrict, Ipv6NotRouted, AppsUsingDoh, BypassGuardOff, AlwaysOnOff, LockdownModeOff }
enum class Severity { Info, Warning, Problem }
enum class FixHint { StartProtection, OpenPrivateDnsSettings, Reconnect, TurnOnBypassGuard, OpenVpnSettings, None }

/** One finding; [uids] lists the apps involved (for [LeakKind.AppsUsingDoh]). */
data class LeakFinding(val kind: LeakKind, val severity: Severity, val fix: FixHint, val detail: String = "", val uids: List<Int> = emptyList())

data class LeakInputs(
    val running: Boolean,
    val privateDnsActive: Boolean,
    val privateDnsServer: String?,
    val underlyingIpv6: Boolean,
    val tunnelIpv6: Boolean,
    /** uid -> attempts to reach a public encrypted-DNS (DoH/DoT) endpoint. */
    val dohAttempts: Map<Int, Int>,
    val stopBypass: Boolean,
    /** null when unknown (Android 9 and older, or the tunnel isn't running). */
    val alwaysOn: Boolean?,
    val lockdown: Boolean?,
)

/** Pure leak & DNS check. Empty list = nothing found. */
fun leakCheck(i: LeakInputs): List<LeakFinding> = buildList {
    if (!i.running) {
        add(LeakFinding(LeakKind.ProtectionOff, Severity.Problem, FixHint.StartProtection))
        return@buildList
    }
    // Strict Private DNS (a named DoT server) skips the VPN's DNS: NetSentry then can't see or block domains.
    if (i.privateDnsActive && !i.privateDnsServer.isNullOrEmpty()) {
        add(LeakFinding(LeakKind.PrivateDnsStrict, Severity.Problem, FixHint.OpenPrivateDnsSettings, i.privateDnsServer))
    }
    if (i.underlyingIpv6 && !i.tunnelIpv6) add(LeakFinding(LeakKind.Ipv6NotRouted, Severity.Warning, FixHint.Reconnect))
    val doh = i.dohAttempts.filterValues { it > 0 }.keys.sorted()
    if (doh.isNotEmpty()) {
        add(LeakFinding(LeakKind.AppsUsingDoh, if (i.stopBypass) Severity.Info else Severity.Warning, if (i.stopBypass) FixHint.None else FixHint.TurnOnBypassGuard, uids = doh))
    } else if (!i.stopBypass) {
        add(LeakFinding(LeakKind.BypassGuardOff, Severity.Info, FixHint.TurnOnBypassGuard))
    }
    if (i.alwaysOn == false) add(LeakFinding(LeakKind.AlwaysOnOff, Severity.Warning, FixHint.OpenVpnSettings))
    if (i.alwaysOn == true && i.lockdown == false) add(LeakFinding(LeakKind.LockdownModeOff, Severity.Info, FixHint.OpenVpnSettings))
}
