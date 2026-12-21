/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

/** What the user has bought or earned, and whether this Play country sees ads. Pure, so it is unit tested. */
data class PremiumState(
    /** A paid plan is active. */
    val pro: Boolean = false,
    /** The Play account is in a country where ads pay for the app. */
    val adRegion: Boolean = false,
    /** Wall-clock time until which the day pass hides banner ads. */
    val adFreeUntil: Long = 0L,
    /** Ads watched towards the day pass on [adPassDay]. */
    val adPassCount: Int = 0,
    val adPassDay: Long = 0L,
    /** Google Play has told us the account's country at least once (until then nothing is offered). */
    val countryKnown: Boolean = false,
) {
    /** Ads exist for this user at all: only in ad countries, and never for Pro owners. */
    val showAds: Boolean get() = adRegion && !pro

    /** The banner is hidden for the rest of the day once the day pass has been earned. */
    fun bannerOn(now: Long): Boolean = showAds && now >= adFreeUntil

    /**
     * True when every feature is open: with a plan anywhere, or for free in an ad country (ads pay
     * for it there; a plan only removes them). An unknown country counts as a paying one.
     */
    val allOpen: Boolean get() = pro || adRegion

    /** True when the feature behind [key] may be used. Every Pro feature follows the same rule. */
    @Suppress("UNUSED_PARAMETER")
    fun has(key: String): Boolean = allOpen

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
    }
}
