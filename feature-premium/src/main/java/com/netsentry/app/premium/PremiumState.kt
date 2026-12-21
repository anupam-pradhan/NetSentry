/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

/** What the user has bought or earned, and whether this Play country sees ads. Pure, so it is unit tested. */
data class PremiumState(
    /** A paid plan is active. */
    val pro: Boolean = false,
    /** The Play account is in a country where ads pay for the app. */
    val adRegion: Boolean = false,
    /** Features opened one by one with a rewarded ad: feature key to the time the unlock ends. */
    val unlocks: Map<String, Long> = emptyMap(),
    /** Wall-clock time until which the day pass hides banner ads. */
    val adFreeUntil: Long = 0L,
    /** Ads watched towards the day pass on [adPassDay]. */
    val adPassCount: Int = 0,
    val adPassDay: Long = 0L,
) {
    /** Ads exist for this user at all: only in ad countries, and never for Pro owners. */
    val showAds: Boolean get() = adRegion && !pro

    /** The banner is hidden for the rest of the day once the day pass has been earned. */
    fun bannerOn(now: Long): Boolean = showAds && now >= adFreeUntil

    /** True when a feature is open, through Pro or through its own unlock that has not run out. */
    fun has(key: String, now: Long): Boolean = pro || (unlocks[key] ?: 0L) > now

    /** When the ad unlock of [key] ends, or null when there is none running. */
    fun unlockedUntil(key: String, now: Long): Long? = unlocks[key]?.takeIf { it > now }

    /** Opens [key] for [UNLOCK_MS] from [now]; ended unlocks are dropped on the way. */
    fun withUnlock(key: String, now: Long): PremiumState =
        copy(unlocks = unlocks.filterValues { it > now } + (key to now + UNLOCK_MS))

    /** Ads watched towards today's pass; yesterday's count does not carry over. */
    fun adPassProgress(today: Long): Int = if (adPassDay == today) adPassCount else 0

    /** Counts one watched ad. The last one of the day pass hides banners until [endOfDay]. */
    fun withAdWatched(today: Long, endOfDay: Long): PremiumState {
        val count = adPassProgress(today) + 1
        return if (count >= AD_PASS_ADS) {
            copy(adPassDay = today, adPassCount = 0, adFreeUntil = endOfDay)
        } else {
            copy(adPassDay = today, adPassCount = count)
        }
    }

    companion object {
        const val AD_PASS_ADS = 3
        const val UNLOCK_MS = 24 * 60 * 60 * 1000L

        /** "key|expiry" strings, as kept in preferences, back to a map. Bad entries are skipped. */
        fun parseUnlocks(saved: Set<String>): Map<String, Long> = saved.mapNotNull { entry ->
            val key = entry.substringBeforeLast('|', "")
            val until = entry.substringAfterLast('|', "").toLongOrNull()
            if (key.isEmpty() || until == null) null else key to until
        }.toMap()

        fun formatUnlocks(unlocks: Map<String, Long>): Set<String> = unlocks.map { (k, v) -> "$k|$v" }.toSet()
    }
}
