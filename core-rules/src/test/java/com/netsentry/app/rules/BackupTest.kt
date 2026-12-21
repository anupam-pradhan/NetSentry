/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

class BackupTest {
    private val snapshot = RulesSnapshot(
        packages = mapOf(10_100 to "com.example.a", 10_200 to "com.example.gone"),
        domains = mapOf("10100:ads.example" to Verdict.Block, "*:ok.example" to Verdict.Allow, "10200:x.example" to Verdict.Block),
        apps = mapOf(10_100 to AppRule(blockWifi = false, blockCellular = true)),
        excluded = setOf("com.example.skip"),
        lockdown = true,
        lockdownAllowed = setOf(10_100),
        conditions = mapOf(10_100 to AppConditions(blockScreenOff = true)),
        schedules = listOf(ScheduleRule("s", 10_100, listOf(TimeWindow(setOf(DayOfWeek.MONDAY), 60, 120)), label = "night")),
        ipRules = listOf(IpRule("i", ALL_APPS, Cidr.parse("192.168.0.0/16")!!, PortRange(22, 23), Verdict.Block)),
        caps = listOf(DataCap(10_100, CapNetwork.Mobile, CapPeriod.Day, 5_000_000)),
        countries = mapOf(ALL_APPS to setOf("XX")),
        blocklists = setOf("hagezi-tif-medium"),
        customLists = mapOf("Mine" to "https://lists.example/a.txt"),
        settings = FeatureSettings(expertMode = true, logRetentionDays = 7),
    )

    @Test fun `json round trip keeps everything`() {
        assertEquals(snapshot, SnapshotCodec.decode(SnapshotCodec.encode(snapshot)))
    }

    @Test fun `compact code round trip`() {
        val code = SnapshotCodec.compact(SnapshotCodec.encode(snapshot))
        assertTrue(code.startsWith(SnapshotCodec.PREFIX))
        assertEquals(snapshot, SnapshotCodec.decode(SnapshotCodec.expand(code)))
    }

    @Test fun `remap moves uids by package and drops missing apps`() {
        val moved = snapshot.remap { if (it == "com.example.a") 10_555 else null }
        assertEquals(setOf("10555:ads.example", "*:ok.example"), moved.domains.keys)
        assertEquals(setOf(10_555), moved.apps.keys)
        assertEquals(10_555, moved.schedules.single().uid)
        assertEquals(ALL_APPS, moved.ipRules.single().uid)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects other json`() {
        SnapshotCodec.decode("{\"hello\":1}")
    }
}
