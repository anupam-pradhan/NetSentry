/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Telephony
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import com.netsentry.app.rules.DataSaverState
import com.netsentry.app.rules.Dns
import com.netsentry.app.rules.LeakFinding
import com.netsentry.app.rules.LeakInputs
import com.netsentry.app.rules.PanicState
import com.netsentry.app.rules.Policy
import com.netsentry.app.rules.leakCheck
import java.util.concurrent.ConcurrentHashMap

/** Panic (Free): one tap blocks everything except calls and messaging (plus [extraAllow] packages). */
object Panic {
    fun toggle(context: Context, extraAllow: Set<String> = emptySet()) {
        val now = Policy.panic.value
        if (now.active) Policy.setPanic(PanicState()) else Policy.setPanic(PanicState(true, essentialUids(context, extraAllow)))
    }
}

/** Data saver (Free): background data off except messaging, maps, calls (and the user's picks). */
object DataSaver {
    fun enable(context: Context, on: Boolean, extraAllow: Set<String> = emptySet()) {
        val allow = if (on) essentialUids(context, extraAllow) + mapsUids(context) else emptySet()
        Policy.setDataSaver(DataSaverState(on, allow))
    }

    private fun mapsUids(context: Context): Set<Int> = runCatching {
        context.packageManager.getInstalledApplications(0).filter { it.category == ApplicationInfo.CATEGORY_MAPS }.map { it.uid }.toSet()
    }.getOrDefault(emptySet())
}

/** Default dialer, default SMS app, well-known messengers that are installed, plus [extra] packages. */
internal fun essentialUids(context: Context, extra: Set<String>): Set<Int> {
    val pm = context.packageManager
    val dialer = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
    val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
    return (listOfNotNull(dialer, sms) + MESSENGERS + extra)
        .mapNotNull { runCatching { pm.getPackageUid(it, 0) }.getOrNull() }.toSet()
}

private val MESSENGERS = listOf(
    "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
    "com.google.android.apps.messaging", "com.facebook.orca", "jp.naver.line.android", "com.viber.voip", "com.discord",
)

/** Wi-Fi name for profile auto-switch. Android hides it without location permission (and location on). */
object Ssid {
    enum class Access { Granted, NeedsLocationPermission }

    fun access(context: Context): Access =
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) Access.Granted
        else Access.NeedsLocationPermission

    /** Current SSID without quotes, or null (not on Wi-Fi, no permission, or app in background without background location). */
    fun current(context: Context): String? {
        if (access(context) != Access.Granted) return null
        @Suppress("DEPRECATION") // still the only call that works without a NetworkCallback flag on API 26-30
        val ssid = context.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo?.ssid
        return ssid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
    }
}

/** Dual SIM (Pro): which SIM carries mobile data. No permission needed for the id; names need READ_PHONE_STATE. */
object Sims {
    fun activeDataSubId(): Int = if (Build.VERSION.SDK_INT >= 30) {
        SubscriptionManager.getActiveDataSubscriptionId()
    } else {
        SubscriptionManager.getDefaultDataSubscriptionId()
    }
}

/** Leak & DNS check (Free): gathers the inputs and runs [leakCheck]. */
object LeakProbe {
    private val doh = ConcurrentHashMap<Int, Int>()

    @Volatile internal var tunnelIpv6 = false
    @Volatile internal var underlyingIpv6 = false

    internal fun dohAttempt(uid: Int) {
        if (doh.size < MAX_APPS) doh.merge(uid, 1, Int::plus)
    }

    internal fun reset() = doh.clear()

    fun run(context: Context): List<LeakFinding> {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val underlying = cm.allNetworks.firstOrNull { n ->
            cm.getNetworkCapabilities(n)?.let { !it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) && it.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) } == true
        }
        val lp = underlying?.let(cm::getLinkProperties)
        val privateActive = Build.VERSION.SDK_INT >= 28 && lp?.isPrivateDnsActive == true
        val server = if (Build.VERSION.SDK_INT >= 28) lp?.privateDnsServerName else null
        val ao = Guard.alwaysOn.value
        return leakCheck(
            LeakInputs(
                running = Engine.running.value,
                privateDnsActive = privateActive,
                privateDnsServer = server,
                underlyingIpv6 = underlyingIpv6,
                tunnelIpv6 = tunnelIpv6,
                dohAttempts = HashMap(doh),
                stopBypass = Dns.config.value.stopBypass,
                alwaysOn = ao.alwaysOn.takeIf { ao.known },
                lockdown = ao.lockdown.takeIf { ao.known },
            ),
        )
    }

    /** Intent for Android's Private DNS screen (no public constant; falls back to wireless settings). */
    fun privateDnsSettingsIntent(): android.content.Intent =
        android.content.Intent("android.settings.PRIVATE_DNS_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)

    private const val MAX_APPS = 1000
}
