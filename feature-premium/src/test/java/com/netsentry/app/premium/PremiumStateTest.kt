/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PremiumStateTest {
    private val day = 1_000_000_000L
    private val hour = 60 * 60 * 1000L

    @Test
    fun adCountriesAreRecognisedInAnyCase() {
        assertTrue(AdCountries.isAdCountry("IN"))
        assertTrue(AdCountries.isAdCountry(" in "))
        assertTrue(AdCountries.isAdCountry("br"))
        assertFalse(AdCountries.isAdCountry("US"))
        assertFalse(AdCountries.isAdCountry("DE"))
        assertFalse(AdCountries.isAdCountry(""))
    }

    @Test
    fun adsShowOnlyInAdCountriesWithoutAPlan() {
        assertFalse(PremiumState().showAds)
        assertTrue(PremiumState(adRegion = true).showAds)
        assertFalse(PremiumState(adRegion = true, pro = true).showAds)
    }

    @Test
    fun planOpensEveryFeature() {
        val pro = PremiumState(pro = true)
        Feature.entries.forEach { assertTrue(pro.has(it.key, day)) }
        Feature.entries.forEach { assertFalse(PremiumState().has(it.key, day)) }
    }

    @Test
    fun adUnlockOpensOneFeatureFor24Hours() {
        val state = PremiumState(adRegion = true).withUnlock(Feature.Tor.key, day)
        assertTrue(state.has(Feature.Tor.key, day))
        assertTrue(state.has(Feature.Tor.key, day + 24 * hour - 1))
        assertFalse(state.has(Feature.Tor.key, day + 24 * hour))
        assertFalse(state.has(Feature.Map.key, day))
        assertEquals(day + 24 * hour, state.unlockedUntil(Feature.Tor.key, day))
        assertNull(state.unlockedUntil(Feature.Tor.key, day + 25 * hour))
    }

    @Test
    fun newUnlockDropsEndedOnes() {
        val old = PremiumState().withUnlock(Feature.Map.key, day)
        val later = old.withUnlock(Feature.Tor.key, day + 30 * hour)
        assertEquals(setOf(Feature.Tor.key), later.unlocks.keys)
    }

    @Test
    fun threeAdsBuyAnAdFreeDay() {
        val end = day + 24 * hour
        var state = PremiumState(adRegion = true)
        state = state.withAdWatched(day, end).withAdWatched(day, end)
        assertEquals(2, state.adPassProgress(day))
        assertTrue(state.bannerOn(day))
        state = state.withAdWatched(day, end)
        assertFalse(state.bannerOn(day + hour))
        assertTrue(state.bannerOn(end))
        assertEquals(0, state.adPassProgress(day))
    }

    @Test
    fun yesterdaysAdsDoNotCount() {
        val state = PremiumState(adRegion = true).withAdWatched(day, day + 24 * hour).withAdWatched(day, day + 24 * hour)
        val tomorrow = day + 24 * hour
        assertEquals(0, state.adPassProgress(tomorrow))
        assertEquals(1, state.withAdWatched(tomorrow, tomorrow + 24 * hour).adPassProgress(tomorrow))
    }

    @Test
    fun unlocksSurviveSavingAndBadEntriesAreSkipped() {
        val unlocks = mapOf("tor" to 5L, "map" to 9L)
        assertEquals(unlocks, PremiumState.parseUnlocks(PremiumState.formatUnlocks(unlocks)))
        assertEquals(mapOf("tor" to 5L), PremiumState.parseUnlocks(setOf("tor|5", "broken", "|7", "map|x")))
    }
}
