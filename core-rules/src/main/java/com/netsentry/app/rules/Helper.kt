/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

data class BlockedHit(val domain: String, val count: Int, val lastTime: Long)

/** A domain an app is known to need; blocking it breaks [what]. Own list (GPL-3.0), facts only. */
data class KnownBreak(val domain: String, val what: String)

/**
 * "App not working?" helper (Free): what each app had blocked lately, plus one-call fixes.
 * The engine feeds [onBlocked]; memory is bounded ([PER_APP] domains per app, [MAX_APPS] apps).
 */
object Helper {
    private val recent = ConcurrentHashMap<Int, Map<String, BlockedHit>>()

    fun onBlocked(uid: Int, domain: String?, now: Long = System.currentTimeMillis()) {
        val d = domain?.takeIf { it.isNotEmpty() } ?: return
        if (recent.size > MAX_APPS && !recent.containsKey(uid)) recent.clear()
        recent.compute(uid) { _, old ->
            val m = old.orEmpty()
            val hit = m[d]?.let { it.copy(count = it.count + 1, lastTime = now) } ?: BlockedHit(d, 1, now)
            val next = m + (d to hit)
            if (next.size > PER_APP) next.values.sortedByDescending { it.lastTime }.take(PER_APP).associateBy { it.domain } else next
        }
    }

    /** Domains blocked for [uid] in the last [minutes], newest first. */
    fun recentBlocked(uid: Int, minutes: Int = DEFAULT_MINUTES, now: Long = System.currentTimeMillis()): List<BlockedHit> =
        recent[uid].orEmpty().values.filter { now - it.lastTime <= minutes * MINUTE_MS }.sortedByDescending { it.lastTime }

    fun allow(uid: Int, domain: String) = Rules.choose(uid, domain, DomainChoice.AllowHere)

    fun allowFor(uid: Int, domain: String, minutes: Int) = TempAllow.allowDomain(domain, minutes, uid)

    fun exclude(packageName: String) = AppRules.setExcluded(listOf(packageName), true)

    /** Known needed domains for [packageName] (empty for most apps). */
    fun knownBreaks(packageName: String): List<KnownBreak> = KNOWN[packageName].orEmpty() + COMMON

    private val COMMON = listOf(
        KnownBreak("connectivitycheck.gstatic.com", "Android's \"connected, no internet\" check"),
        KnownBreak("time.android.com", "Clock sync"),
    )

    private val KNOWN = mapOf(
        "com.google.android.gms" to listOf(KnownBreak("mtalk.google.com", "Push notifications for all apps"), KnownBreak("android.googleapis.com", "Account sign-in")),
        "com.android.vending" to listOf(KnownBreak("play.googleapis.com", "App downloads and updates")),
        "com.whatsapp" to listOf(KnownBreak("whatsapp.net", "Messages and calls"), KnownBreak("whatsapp.com", "Sign-in")),
        "org.telegram.messenger" to listOf(KnownBreak("telegram.org", "Messages")),
        "com.google.android.youtube" to listOf(KnownBreak("googlevideo.com", "Video playback"), KnownBreak("youtubei.googleapis.com", "Feeds")),
        "com.spotify.music" to listOf(KnownBreak("spotifycdn.com", "Playback"), KnownBreak("spotify.com", "Sign-in")),
        "com.instagram.android" to listOf(KnownBreak("cdninstagram.com", "Photos and videos"), KnownBreak("fbcdn.net", "Media")),
        "com.facebook.katana" to listOf(KnownBreak("fbcdn.net", "Media"), KnownBreak("facebook.com", "Feed")),
        "com.netflix.mediaclient" to listOf(KnownBreak("nflxvideo.net", "Playback"), KnownBreak("netflix.com", "Sign-in")),
        "com.google.android.apps.maps" to listOf(KnownBreak("maps.googleapis.com", "Maps and search")),
    )

    private const val PER_APP = 50
    private const val MAX_APPS = 500
    private const val DEFAULT_MINUTES = 10
}

data class FirstMinuteReport(val uid: Int, val packageName: String, val startedAt: Long, val domains: List<String>, val blocked: Int, val done: Boolean)

/** First-minute report (Free): what a newly installed app contacted in its first [WINDOW_MS]. */
object FirstMinute {
    private val watching = ConcurrentHashMap<Int, FirstMinuteReport>()
    private val _reports = MutableStateFlow<List<FirstMinuteReport>>(emptyList())

    /** Finished reports, newest first (last [KEEP]). In memory only. */
    val reports: StateFlow<List<FirstMinuteReport>> = _reports.asStateFlow()

    fun watch(uid: Int, packageName: String, now: Long = System.currentTimeMillis()) {
        if (!Features.value.firstMinuteReport) return
        watching[uid] = FirstMinuteReport(uid, packageName, now, emptyList(), 0, false)
    }

    /** Engine: every connection/lookup. Cheap when nothing is watched. */
    fun onEvent(uid: Int, domain: String?, blocked: Boolean, now: Long = System.currentTimeMillis()) {
        if (watching.isEmpty()) return
        watching.computeIfPresent(uid) { _, r ->
            if (now - r.startedAt > WINDOW_MS) return@computeIfPresent r
            val ds = if (domain != null && domain !in r.domains && r.domains.size < MAX_DOMAINS) r.domains + domain else r.domains
            r.copy(domains = ds, blocked = r.blocked + if (blocked) 1 else 0)
        }
    }

    /** Engine: call every few seconds; returns reports that just finished (for the notification). */
    fun finishDue(now: Long = System.currentTimeMillis()): List<FirstMinuteReport> {
        val due = watching.values.filter { now - it.startedAt > WINDOW_MS }.map { it.copy(done = true) }
        due.forEach { watching.remove(it.uid) }
        if (due.isNotEmpty()) _reports.update { (due + it).take(KEEP) }
        return due
    }

    const val WINDOW_MS = 60_000L
    private const val MAX_DOMAINS = 200
    private const val KEEP = 20
}
