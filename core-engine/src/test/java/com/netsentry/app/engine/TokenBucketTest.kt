/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenBucketTest {
    private val second = 1_000_000_000L

    @Test
    fun `starts with a quarter second of burst`() {
        val b = TokenBucket(rateBytesPerSec = 100_000, nowNanos = 0)
        assertEquals(25_000L, b.available(0))
    }

    @Test
    fun `small rates still get the minimum burst`() {
        val b = TokenBucket(TokenBucket.kbpsToBytes(64), 0) // 8000 B/s
        assertEquals(TokenBucket.MIN_BURST, b.available(0))
    }

    @Test
    fun `refills at the rate and never above the burst`() {
        val b = TokenBucket(100_000, 0)
        b.consume(25_000)
        assertEquals(0L, b.available(0))
        assertEquals(10_000L, b.available(second / 10))
        assertEquals(25_000L, b.available(10 * second))
    }

    @Test
    fun `overshoot is paid back before more passes`() {
        val b = TokenBucket(10_000, 0) // burst 2500 (min burst 2048 is lower)
        b.consume(5_000)
        assertTrue(b.available(0) < 0)
        assertEquals(0L, b.available(second / 4)) // -2500 + 2500
    }

    @Test
    fun `nanosUntil says how long to wait`() {
        val b = TokenBucket(8_000, 0)
        b.consume(TokenBucket.MIN_BURST)
        assertEquals(128_000_000L, b.nanosUntil(1_024, 0)) // 1024 B at 8000 B/s
        assertEquals(0L, b.nanosUntil(1_024, second))
    }

    @Test
    fun `zero rate is unlimited`() {
        val b = TokenBucket(0, 0)
        b.consume(1_000_000_000)
        assertEquals(Long.MAX_VALUE, b.available(0))
        assertEquals(0L, b.nanosUntil(1_000_000, 0))
    }

    @Test
    fun `lowering the rate caps saved tokens at the new burst`() {
        val b = TokenBucket(1_000_000, 0)
        b.setRate(8_000, 0)
        assertEquals(TokenBucket.MIN_BURST, b.available(0))
    }

    @Test
    fun `long run average matches the rate`() {
        val rate = 64_000L
        val b = TokenBucket(rate, 0)
        var passed = 0L
        var now = 0L
        repeat(10_000) {
            now += 1_000_000 // every ms, take what is there
            val n = b.available(now)
            if (n > 0) {
                b.consume(n)
                passed += n
            }
        }
        val expected = rate * 10 + b.burst() // 10 s plus the starting burst
        assertTrue("passed $passed", passed in expected - 200..expected)
    }

    @Test
    fun `kbps converts to bytes per second`() {
        assertEquals(8_000L, TokenBucket.kbpsToBytes(64))
        assertEquals(1_250_000L, TokenBucket.kbpsToBytes(10_000))
        assertEquals(0L, TokenBucket.kbpsToBytes(0))
    }
}
