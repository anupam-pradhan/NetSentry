/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameModeTest {
    private val now = 1_000_000L

    @Test
    fun `blocks everything except games and the allow list while active`() {
        val s = GameState(games = setOf(10100), allow = setOf(10200), startedAt = now - 1, endsAt = 0)
        assertFalse(gameBlocks(s, 10100, now))
        assertFalse(gameBlocks(s, 10200, now))
        assertTrue(gameBlocks(s, 10300, now))
    }

    @Test
    fun `nothing is blocked once the timer ran out or with no game`() {
        val timed = GameState(games = setOf(10100), startedAt = now - 10, endsAt = now)
        assertFalse(gameBlocks(timed, 10300, now))
        assertFalse(gameBlocks(GameState(), 10300, now))
    }
}
