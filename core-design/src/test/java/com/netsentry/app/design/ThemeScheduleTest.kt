/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.design

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeScheduleTest {
    @Test
    fun `overnight hours are dark across midnight`() {
        val h = DarkHours(21 * 60, 7 * 60)
        assertTrue(h.isDark(23 * 60))
        assertTrue(h.isDark(3 * 60))
        assertFalse(h.isDark(12 * 60))
        assertFalse(h.isDark(7 * 60))
    }

    @Test
    fun `daytime hours and equal ends`() {
        assertTrue(DarkHours(13 * 60, 15 * 60).isDark(14 * 60))
        assertFalse(DarkHours(13 * 60, 15 * 60).isDark(16 * 60))
        assertFalse(DarkHours(600, 600).isDark(600))
    }
}
