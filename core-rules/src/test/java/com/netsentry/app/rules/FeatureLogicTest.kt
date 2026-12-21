/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

class FeatureLogicTest {
    private val fri2300 = LocalDateTime.of(2026, 12, 18, 23, 0) // a Friday
    private val sat0600 = LocalDateTime.of(2026, 12, 19, 6, 0)
    private val sat0800 = LocalDateTime.of(2026, 12, 19, 8, 0)

    @Test fun `overnight window runs into the next morning`() {
        val w = TimeWindow(setOf(DayOfWeek.FRIDAY), 22 * 60, 7 * 60)
        assertTrue(w.contains(fri2300))
        assertTrue(w.contains(sat0600))
        assertFalse(w.contains(sat0800))
    }

    @Test fun `daytime window and global schedule`() {
        val w = TimeWindow(TimeWindow.EVERY_DAY, 9 * 60, 17 * 60)
        val rules = listOf(ScheduleRule("a", ALL_APPS, listOf(w)), ScheduleRule("b", 10_100, listOf(w), enabled = false))
        assertTrue(scheduleBlocks(rules, 10_200, LocalDateTime.of(2026, 1, 5, 12, 0)))
        assertFalse(scheduleBlocks(rules, 10_200, LocalDateTime.of(2026, 1, 5, 18, 0)))
        assertFalse(scheduleBlocks(rules.drop(1), 10_100, LocalDateTime.of(2026, 1, 5, 12, 0)))
    }

    @Test fun `cap levels and crossing alerts`() {
        assertEquals(CapLevel.Under, capLevel(79, 100))
        assertEquals(CapLevel.Warning, capLevel(80, 100))
        assertEquals(CapLevel.Reached, capLevel(100, 100))
        val day = LocalDate.of(2026, 3, 4)
        val cap = DataCap(10_100, CapNetwork.Mobile, CapPeriod.Month, 1000)
        val a = UsageCounters().add(10_100, CapNetwork.Mobile, day, 700)
        val b = a.add(10_100, CapNetwork.Mobile, day, 150)
        assertEquals(850, b.used(10_100, CapNetwork.Mobile, CapPeriod.Month, day))
        assertEquals(850, b.used(ALL_APPS, CapNetwork.Mobile, CapPeriod.Day, day))
        assertEquals(listOf(CapLevel.Warning), crossedCaps(listOf(cap), a, b, day).map { it.level })
        assertTrue(crossedCaps(listOf(cap), b, b, day).isEmpty())
        assertEquals("2026-03", periodKey(CapPeriod.Month, day))
    }

    @Test fun `old day buckets are dropped`() {
        val old = UsageCounters().add(1, CapNetwork.Wifi, LocalDate.of(2026, 1, 1), 5)
        val now = old.add(1, CapNetwork.Wifi, LocalDate.of(2026, 6, 1), 5)
        assertFalse(now.bytes.keys.any { it.endsWith("2026-01-01") })
    }

    @Test fun `prepaid pack status and money saved`() {
        val start = LocalDate.of(2026, 5, 1)
        val pack = DataPack(dailyBytes = 1000, validityDays = 28, price = 300.0, startEpochDay = start.toEpochDay(), autoBlockHeavy = true)
        val s = packStatus(pack, start.plusDays(2)) { if (it == start.plusDays(2)) 960 else 500 }
        assertEquals(960, s.usedToday)
        assertEquals(40L, s.leftToday)
        assertEquals(26, s.daysLeft)
        assertEquals(CapLevel.Warning, s.level)
        assertTrue(s.blockHeavy)
        val perGb = pricePerGb(pack.copy(dailyBytes = null, totalBytes = GB.toLong()))!!
        assertEquals(300.0, perGb, 0.001)
        assertEquals(300.0, moneySaved(1, perGb, GB.toLong()), 0.001)
    }

    @Test fun `profile pick prefers roaming then wifi then time`() {
        val w = TimeWindow(TimeWindow.EVERY_DAY, 9 * 60, 17 * 60)
        val home = Profile("h", "Home", ProfileKind.Home, "{}", ssids = setOf("MyWifi"))
        val work = Profile("w", "Work", ProfileKind.Work, "{}", windows = listOf(w))
        val travel = Profile("t", "Travel", ProfileKind.Travel, "{}", onRoaming = true)
        val all = listOf(home, work, travel)
        val noon = LocalDateTime.of(2026, 1, 5, 12, 0)
        assertEquals("t", pickProfile(all, "MyWifi", true, noon)?.id)
        assertEquals("h", pickProfile(all, "\"MyWifi\"", false, noon)?.id)
        assertEquals("w", pickProfile(all, null, false, noon)?.id)
        assertNull(pickProfile(all, "Other", false, LocalDateTime.of(2026, 1, 5, 20, 0)))
    }

    @Test fun `cidr and port matching for v4 and v6`() {
        val v4 = Cidr.parse("10.0.0.0/8")!!
        assertTrue(v4.contains("10.1.2.3"))
        assertFalse(v4.contains("11.0.0.1"))
        val v6 = Cidr.parse("2001:db8::/32")!!
        assertTrue(v6.contains("2001:db8:1::5"))
        assertFalse(v6.contains("2001:db9::1"))
        assertFalse(v6.contains("10.1.2.3"))
        assertNull(Cidr.parse("example.com"))
        assertNull(Cidr.parse("10.0.0.0/33"))
        assertTrue(8080 in PortRange.parse("8000-8100")!!)
        val rules = listOf(
            IpRule("g", ALL_APPS, v4, null, Verdict.Block),
            IpRule("a", 10_100, Cidr.parse("10.1.0.0/16")!!, PortRange(443), Verdict.Allow),
        )
        assertEquals(Verdict.Allow, ipVerdict(rules, 10_100, "10.1.2.3", 443))
        assertEquals(Verdict.Block, ipVerdict(rules, 10_100, "10.1.2.3", 80))
        assertEquals(Verdict.Block, ipVerdict(rules, 10_200, "10.1.2.3", 443))
        assertNull(ipVerdict(rules, 10_200, "8.8.8.8", 443))
    }

    @Test fun `noisy app backs off and recovers`() {
        val t = BackoffTracker(windowMs = 1000, threshold = 3)
        repeat(3) { assertFalse(t.record(1, 100)) }
        assertTrue(t.record(1, 100))
        assertTrue(t.isQuiet(1, 1500))
        assertFalse(t.isQuiet(1, 5000))
        assertEquals(Impact.High, BackoffTracker.impactOf(1000))
        assertEquals(Impact.Low, BackoffTracker.impactOf(5))
    }

    @Test fun `retention is clamped to allowed choices`() {
        assertEquals(1, clampRetention(0))
        assertEquals(7, clampRetention(10))
        assertEquals(30, clampRetention(365))
        assertEquals(1000 - DAY_MS * 7, retentionCutoff(7, 1000))
    }

    @Test fun `temporary allows cover subdomains and expire`() {
        val l = TempAllowList(mapOf(TempAllowList.domain("example.com") to 100L, TempAllowList.app(5) to 50L))
        assertTrue(l.allows(1, listOf("a.example.com"), 99))
        assertFalse(l.allows(1, listOf("a.example.com"), 100))
        assertTrue(l.allows(5, listOf("x.org"), 10))
        assertEquals(1, l.active(60).entries.size)
    }

    @Test fun `conditions block by screen roaming and foreground`() {
        assertTrue(conditionsBlock(AppConditions(blockScreenOff = true), NetContext(screenOn = false), 1))
        assertFalse(conditionsBlock(AppConditions(blockScreenOff = true), NetContext(screenOn = true), 1))
        assertTrue(conditionsBlock(AppConditions(blockRoaming = true), NetContext(roaming = true), 1))
        assertTrue(conditionsBlock(AppConditions(foregroundOnly = true), NetContext(foreground = setOf(2)), 1))
        assertFalse(conditionsBlock(AppConditions(foregroundOnly = true), NetContext(foreground = null), 1))
    }

    @Test fun `leak check flags strict private dns and doh apps`() {
        val base = LeakInputs(true, false, null, false, false, emptyMap(), true, true, true)
        assertTrue(leakCheck(base).isEmpty())
        val f = leakCheck(base.copy(privateDnsActive = true, privateDnsServer = "dns.example", dohAttempts = mapOf(10_100 to 3), stopBypass = false))
        assertEquals(listOf(LeakKind.PrivateDnsStrict, LeakKind.AppsUsingDoh), f.map { it.kind })
        assertEquals(LeakKind.ProtectionOff, leakCheck(base.copy(running = false)).single().kind)
    }

    @Test fun `privacy score grades`() {
        assertEquals(Grade.A, privacyScore(PrivacyInputs(0, 0, 0.0, 1, 0.0)).grade)
        val bad = privacyScore(PrivacyInputs(20, 8, 1.0, 13, 0.0))
        assertEquals(Grade.F, bad.grade)
        assertTrue("trackers" in bad.reasons)
    }

    @Test fun `pin hashing and lockout`() {
        val salt = PinHash.newSalt()
        val enc = java.util.Base64.getEncoder()
        val state = LockState(enc.encodeToString(PinHash.hash("1234", salt)), enc.encodeToString(salt))
        assertTrue(PinHash.matches("1234", state))
        assertFalse(PinHash.matches("4321", state))
        assertFalse(PinHash.valid("12a4"))
        assertEquals(0, PinHash.lockoutMs(4))
        assertEquals(30_000, PinHash.lockoutMs(5))
        assertEquals(60_000, PinHash.lockoutMs(6))
    }

    @Test fun `play catalog has no ad lists`() {
        assertTrue(Blocklists.catalogFor(true).none { it.category == ListCategory.Ads })
        assertTrue(Blocklists.catalogFor(true).any { it.category == ListCategory.Malware })
        assertTrue(Blocklists.catalogFor(false).any { it.id == "stevenblack" })
    }
}
