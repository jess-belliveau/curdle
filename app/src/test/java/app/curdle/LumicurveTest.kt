package app.curdle

import app.curdle.ble.*
import app.curdle.data.BrewImporter
import app.curdle.scan.BagParser
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.util.TimeZone

/** NOTE: logs below are SYNTHETIC, built from line formats documented by mavo-brew-data. Not real scale output. */
class LumicurveTest {
    private val log = """
[10:00:00] [SYS] Date:26-10-23
[10:00:05] [SW] lock=1-153-0,x
[10:00:06] [MP] espresso cup start
[10:00:07] [MP] change step 11 10
[10:00:40] [SW] lock=1-360-0,x
[10:00:41] [MP] weight num 1 time 28
[10:30:00] [SW] lock=1-250-0,x
[10:30:10] [MP] change step 8 9
[10:30:11] [MP] change step 9 10
[10:33:00] [MP] weight num 1 time 190
""".trimStart()

    @Test fun parsesEspressoAndPourOver() {
        val b = LumicurveLog.parse(listOf(LogPull("p1", 0L, log)), ZoneId.of("UTC"))
        assertEquals(2, b.size)
        assertEquals("espresso", b[0].mode); assertEquals(15.3f, b[0].dose!!, 0.001f); assertEquals(28, b[0].seconds)
        assertEquals("pour-over", b[1].mode); assertEquals(25.0f, b[1].dose!!, 0.001f); assertEquals(190, b[1].seconds)
        // Date:26-10-23 -> 2026-10-23, after the 2025 "real clock" threshold
        assertNotNull(b[0].whenMs)
    }

    @Test fun unsetClockLeavesBrewUndated() {
        val l = "[10:00:00] [SYS] Date:22-02-02\n[10:00:05] [MP] weight num 1 time 20\n"
        val b = LumicurveLog.parse(listOf(LogPull("p", 0L, l)), ZoneId.of("UTC"))
        assertNull(b[0].whenMs)
    }

    @Test fun mergeKeepsUserEditsAndDoesNotDuplicate() {
        val parsed = LumicurveLog.parse(listOf(LogPull("p1", 0L, log)), ZoneId.of("UTC"))
        val first = BrewImporter.merge(emptyList(), parsed)
        val edited = first.map { if (it.key == parsed[0].key) it.copy(doseG = 18f, doseManual = true, notes = "nice") else it }
        val again = BrewImporter.merge(edited, parsed)
        assertEquals(2, again.size)
        val e = again.first { it.key == parsed[0].key }
        assertEquals(18f, e.doseG, 0f); assertEquals("nice", e.notes)
    }

    @Test fun parsesAnnounceAndAck() {
        val frame = byteArrayOf(1, 9, 1, 0x00, 0x10, 0, 0, 1, 2, 3, 4)
        val (len, echo) = LumicurveProtocol.parseAnnounce(frame)!!
        assertEquals(4096L, len)
        assertArrayEquals(byteArrayOf(1, 9, 2, 0x00, 0x10, 0, 0, 1, 2, 3, 4), LumicurveProtocol.ack(echo))
        assertNull(LumicurveProtocol.parseAnnounce(byteArrayOf(1, 2)))
    }

    @Test fun clockCommandEncodesTimeAndOffset() {
        val c = LumicurveProtocol.clockCommand(1_000_000_000_000L, TimeZone.getTimeZone("Australia/Sydney")) // UTC+10 in Sept 2001 (DST starts in Oct)
        assertEquals(8, c.size)
        assertEquals(0x04, c[0].toInt()); assertEquals(0x06, c[1].toInt()); assertEquals(0x01, c[7].toInt())
        assertEquals(10, c[6].toInt())
        val secs = (0..3).sumOf { (c[2 + it].toLong() and 0xFF) shl (8 * it) }
        assertEquals(1_000_000_000L, secs)
        val neg = LumicurveProtocol.clockCommand(0L, TimeZone.getTimeZone("America/New_York"))
        assertEquals(0x80 or 5, neg[6].toInt() and 0xFF)
    }

    @Test fun parsesBag() {
        val b = BagParser.parse("SEVEN SEEDS\nYirgacheffe Kochere\nEthiopia\nNatural process\nHeirloom\nLight roast\n250g")
        assertEquals("SEVEN SEEDS", b.roaster); assertEquals("Ethiopia", b.origin)
        assertEquals("Natural", b.process); assertEquals("Light", b.roast); assertEquals(250, b.weightG)
    }

    @Test fun windowAndSamplesForOneBrew() {
        val l = listOf(
            "[10:00:00] [MP] weight num 1 time 20",          // 0: previous brew ends
            "[10:05:00] [SW] restart=0,a",                    // 1
            "[10:05:02] [SW] restart=200,a",                  // 2: 10.0 g
            "[10:05:04] [SW] lock=1-1000-0,a",                // 3: 100.0 g settled
            "[10:05:30] [MP] weight num 1 time 30",           // 4: this brew ends
        )
        assertEquals(1, LumicurveLog.windowStart(l, 4))
        val s = LumicurveLog.samples(l, 1, 4)
        assertEquals(3, s.size)
        assertEquals(2f, s[1].tSec, 0.001f); assertEquals(10f, s[1].grams, 0.001f); assertFalse(s[1].settled)
        assertEquals(100f, s[2].grams, 0.001f); assertTrue(s[2].settled)
    }
}

class StatsTest {
    private val utc = java.time.ZoneId.of("UTC")
    private val now = java.time.LocalDate.of(2026, 12, 20).atStartOfDay(utc).plusHours(12).toInstant().toEpochMilli()
    private fun brew(id: String, daysAgo: Long, dose: Float = 18f, yieldG: Float = 36f, secs: Int = 28, rating: Int = 0, bag: String? = null, mode: String = "espresso") =
        app.curdle.data.Brew(id = id, createdAt = now - daysAgo * 86_400_000L, doseG = dose, yieldG = yieldG, seconds = secs, rating = rating, bagId = bag, mode = mode)

    @Test fun totalsAndAverages() {
        val bs = listOf(brew("a", 0, rating = 4), brew("b", 1, dose = 20f, yieldG = 40f, rating = 5), brew("c", 40))
        val s = app.curdle.data.StatsCalc.compute(bs, emptyList(), app.curdle.data.StatsRange.D30, now, utc)
        assertEquals(2, s.brews)                 // 40-day-old brew is out of the 30-day range
        assertEquals(38f, s.coffeeG, 0.001f)
        assertEquals(2.0f, s.avgRatio!!, 0.001f)
        assertEquals(4.5f, s.avgRating!!, 0.001f)
        assertEquals(30, s.buckets.size); assertEquals("day", s.bucketUnit)
        assertEquals(1, s.buckets.last().count)  // today
    }

    @Test fun streaks() {
        val bs = listOf(brew("a", 0), brew("b", 1), brew("c", 2), brew("d", 5), brew("e", 6))
        val s = app.curdle.data.StatsCalc.compute(bs, emptyList(), app.curdle.data.StatsRange.All, now, utc)
        assertEquals(3, s.currentStreak); assertEquals(3, s.longestStreak)
        // Streak stays alive if you haven't brewed yet today but did yesterday.
        val y = app.curdle.data.StatsCalc.compute(bs.drop(1), emptyList(), app.curdle.data.StatsRange.All, now, utc)
        assertEquals(2, y.currentStreak)
        // ...but not if the last brew was two days ago.
        val z = app.curdle.data.StatsCalc.compute(bs.drop(2), emptyList(), app.curdle.data.StatsRange.All, now, utc)
        assertEquals(0, z.currentStreak)
    }

    @Test fun undatedBrewsCountInAllTimeOnly() {
        val u = app.curdle.data.Brew(id = "u", createdAt = 0L, doseG = 18f, yieldG = 36f)
        val all = app.curdle.data.StatsCalc.compute(listOf(u), emptyList(), app.curdle.data.StatsRange.All, now, utc)
        assertEquals(1, all.brews); assertEquals(1, all.undated)
        val week = app.curdle.data.StatsCalc.compute(listOf(u), emptyList(), app.curdle.data.StatsRange.D7, now, utc)
        assertEquals(0, week.brews)
    }

    @Test fun bagUsageAndRunway() {
        val bag = app.curdle.data.Bag("bag1", "Ethiopia", weightG = 200)
        val bs = (0L until 10L).map { brew("x$it", it, dose = 15f, bag = "bag1") } // 150 g over the last 10 days
        val s = app.curdle.data.StatsCalc.compute(bs, listOf(bag), app.curdle.data.StatsRange.D30, now, utc)
        val b = s.bags.single()
        assertEquals(10, b.brews); assertEquals(150f, b.gramsUsed, 0.001f)
        assertEquals(40, b.daysLeft)             // 150 g / 30 days = 5 g/day -> 200 g lasts 40 days
        assertEquals(13, app.curdle.data.StatsCalc.compute(bs, listOf(bag), app.curdle.data.StatsRange.All, now, utc).buckets.size)
    }
}

class BagTrackingTest {
    @Test fun fullnessFollowsWhatsLeft() {
        assertEquals(0.5f, app.curdle.data.Bag("b", "x", weightG = 125, startWeightG = 250).fullness!!, 0.001f)
        assertEquals(0f, app.curdle.data.Bag("b", "x", weightG = 0, startWeightG = 250).fullness!!, 0.001f)
        org.junit.Assert.assertNull(app.curdle.data.Bag("b", "x", weightG = 100).fullness)
    }

    @Test fun legacyBagsGetAStartWeight() {
        val d = app.curdle.data.AppData(
            bags = listOf(app.curdle.data.Bag("b", "x", weightG = 200), app.curdle.data.Bag("e", "empty")),
            brews = listOf(
                app.curdle.data.Brew(id = "1", bagId = "b", doseG = 18f),
                app.curdle.data.Brew(id = "2", bagId = "b", doseG = 15.5f),
                app.curdle.data.Brew(id = "3", bagId = "b", doseG = 20f, hidden = true),
            ),
        ).migrated()
        assertEquals(233, d.bags[0].startWeightG)
        assertEquals(0, d.bags[1].startWeightG)
    }

    @Test fun photoSubsamplingNeverDropsBelowTarget() {
        assertEquals(2, app.curdle.scan.PhotoCodec.sampleSize(4032, 1600))   // 2016 px, then scaled to 1600
        assertEquals(1, app.curdle.scan.PhotoCodec.sampleSize(1600, 1600))
        assertEquals(1, app.curdle.scan.PhotoCodec.sampleSize(900, 1600))
        assertEquals(4, app.curdle.scan.PhotoCodec.sampleSize(4032, 1000))
    }

    @Test fun editingBagWeightKeepsGramsUsed() {
        val start = app.curdle.data.Bag("b", "x", weightG = 0)
        assertEquals(250, app.curdle.ui.withStartWeight(start, start, 250, isNew = true).weightG)
        val used = app.curdle.data.Bag("b", "x", weightG = 200, startWeightG = 250) // 50 g brewed
        val typing = app.curdle.ui.withStartWeight(used, used, 2, isNew = false)  // mid-edit, clamps at 0
        assertEquals(0, typing.weightG)
        assertEquals(290, app.curdle.ui.withStartWeight(used, typing, 340, isNew = false).weightG)
    }
}

class WidgetDataTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private fun bag(id: String, left: Int, start: Int = 250, created: Long = 0L) =
        app.curdle.data.Bag(id, "Bag $id", weightG = left, startWeightG = start, createdAt = created)
    private fun brew(id: String, bag: String?, daysAgo: Long, dose: Float = 18f, hidden: Boolean = false) =
        app.curdle.data.Brew(id = id, bagId = bag, createdAt = now - daysAgo * day, doseG = dose, yieldG = 36f, seconds = 30, hidden = hidden)

    @Test fun bagsWithBeansLeftMostRecentlyUsedFirst() {
        val d = app.curdle.data.AppData(
            bags = listOf(bag("old", 100), bag("empty", 0), bag("recent", 200), bag("new", 250, created = now)),
            brews = listOf(brew("1", "old", 5), brew("2", "recent", 1), brew("3", "empty", 0)),
        )
        val rows = app.curdle.widget.WidgetData.bags(d, now)
        assertEquals(listOf("recent", "old", "new"), rows.map { it.id }) // unbrewed bags last; empty bags left out
    }

    @Test fun daysLeftAtThirtyDayPace() {
        // 10 brews x 15 g over the last 30 days = 5 g/day; 200 g left -> 40 days. Hidden brews don't count.
        val d = app.curdle.data.AppData(
            bags = listOf(bag("b", 200)),
            brews = (0L until 10L).map { brew("x$it", "b", it * 2, dose = 15f) } + brew("h", "b", 1, dose = 100f, hidden = true) + brew("old", "b", 40, dose = 100f),
        )
        assertEquals(40, app.curdle.widget.WidgetData.bags(d, now).single().daysLeft)
        assertNull(app.curdle.widget.WidgetData.bags(app.curdle.data.AppData(bags = listOf(bag("idle", 100))), now).single().daysLeft)
    }

    @Test fun weekStatsSkipHiddenBrews() {
        val d = app.curdle.data.AppData(brews = listOf(brew("a", null, 0), brew("b", null, 3), brew("c", null, 2, hidden = true), brew("d", null, 9)))
        assertEquals(2, app.curdle.widget.WidgetData.week(d, now, java.time.ZoneId.of("UTC")).brews)
    }
}

class GearTest {
    @Test fun gearAppliesByMode() {
        org.junit.Assert.assertTrue(app.curdle.data.GearKind.appliesTo("Espresso machine", "espresso"))
        org.junit.Assert.assertFalse(app.curdle.data.GearKind.appliesTo("Espresso machine", "pour-over"))
        org.junit.Assert.assertFalse(app.curdle.data.GearKind.appliesTo("Brewer", "espresso"))
        org.junit.Assert.assertTrue(app.curdle.data.GearKind.appliesTo("Grinder", "espresso"))
    }
}
