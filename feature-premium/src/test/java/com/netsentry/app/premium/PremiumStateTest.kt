/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun payingCountryNeedsAPlanForProFeatures() {
        Feature.entries.forEach { assertFalse(PremiumState().has(it.key)) }
        Feature.entries.forEach { assertTrue(PremiumState(pro = true).has(it.key)) }
    }

    @Test
    fun adCountryGetsEveryFeatureFreeAndAPlanOnlyRemovesAds() {
        val free = PremiumState(adRegion = true)
        Feature.entries.forEach { assertTrue(free.has(it.key)) }
        assertTrue(free.showAds)
        val paid = PremiumState(adRegion = true, pro = true)
        Feature.entries.forEach { assertTrue(paid.has(it.key)) }
        assertFalse(paid.showAds)
    }

    @Test
    fun unknownCountryCountsAsPaying() {
        val unknown = PremiumState() // Play country not read yet: adRegion stays false
        assertFalse(unknown.showAds)
        assertFalse(unknown.allOpen)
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
}
