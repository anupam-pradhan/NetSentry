/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

/** Why an app might call a domain. */
enum class Purpose { Advertising, Analytics, Attribution, CrashReporting, Fingerprinting, Social, Messaging, Push, Cdn, AppStore, Maps, Payments, Cloud, OsServices, Unknown }

data class DomainPurpose(val domain: String, val company: String?, val purpose: Purpose)

/**
 * Offline "why is this app calling X" dictionary (Free). Trackers come from [Trackers] (NetSentry's own
 * GPL-3.0 list); common infrastructure below is NetSentry's own data too: facts about who runs a domain.
 */
object Purposes {
    fun explain(domain: String): DomainPurpose {
        val d = domain.trim().trimEnd('.').lowercase()
        Trackers.lookup(d)?.let { return DomainPurpose(d, it.company, fromCategory(it.category)) }
        for (s in suffixes(d)) INFRA[s]?.let { (company, purpose) -> return DomainPurpose(d, company, purpose) }
        return DomainPurpose(d, null, Purpose.Unknown)
    }

    internal fun fromCategory(c: String) = when (c) {
        "Ads" -> Purpose.Advertising
        "Analytics" -> Purpose.Analytics
        "Attribution" -> Purpose.Attribution
        "Crash reporting" -> Purpose.CrashReporting
        "Fingerprinting" -> Purpose.Fingerprinting
        "Social" -> Purpose.Social
        "Messaging" -> Purpose.Messaging
        else -> Purpose.Unknown
    }

    private val INFRA: Map<String, Pair<String, Purpose>> = mapOf(
        "mtalk.google.com" to ("Google" to Purpose.Push),
        "fcm.googleapis.com" to ("Google" to Purpose.Push),
        "push.apple.com" to ("Apple" to Purpose.Push),
        "connectivitycheck.gstatic.com" to ("Google" to Purpose.OsServices),
        "time.android.com" to ("Google" to Purpose.OsServices),
        "android.googleapis.com" to ("Google" to Purpose.OsServices),
        "play.googleapis.com" to ("Google" to Purpose.AppStore),
        "play-fe.googleapis.com" to ("Google" to Purpose.AppStore),
        "gstatic.com" to ("Google" to Purpose.Cdn),
        "googleusercontent.com" to ("Google" to Purpose.Cdn),
        "googlevideo.com" to ("Google" to Purpose.Cdn),
        "maps.googleapis.com" to ("Google" to Purpose.Maps),
        "firebaseio.com" to ("Google" to Purpose.Cloud),
        "firestore.googleapis.com" to ("Google" to Purpose.Cloud),
        "googleapis.com" to ("Google" to Purpose.Cloud),
        "cloudfront.net" to ("Amazon" to Purpose.Cdn),
        "amazonaws.com" to ("Amazon" to Purpose.Cloud),
        "akamaized.net" to ("Akamai" to Purpose.Cdn),
        "akamaihd.net" to ("Akamai" to Purpose.Cdn),
        "fastly.net" to ("Fastly" to Purpose.Cdn),
        "cloudflare.com" to ("Cloudflare" to Purpose.Cdn),
        "jsdelivr.net" to ("jsDelivr" to Purpose.Cdn),
        "azureedge.net" to ("Microsoft" to Purpose.Cdn),
        "windows.net" to ("Microsoft" to Purpose.Cloud),
        "fbcdn.net" to ("Meta" to Purpose.Cdn),
        "whatsapp.net" to ("Meta" to Purpose.Messaging),
        "telegram.org" to ("Telegram" to Purpose.Messaging),
        "signal.org" to ("Signal" to Purpose.Messaging),
        "paypal.com" to ("PayPal" to Purpose.Payments),
        "stripe.com" to ("Stripe" to Purpose.Payments),
        "razorpay.com" to ("Razorpay" to Purpose.Payments),
        "openstreetmap.org" to ("OpenStreetMap" to Purpose.Maps),
        "mapbox.com" to ("Mapbox" to Purpose.Maps),
        "icloud.com" to ("Apple" to Purpose.Cloud),
        "samsungcloud.com" to ("Samsung" to Purpose.Cloud),
        "xiaomi.com" to ("Xiaomi" to Purpose.OsServices),
    )
}
