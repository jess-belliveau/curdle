package app.curdle.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class StatsRange(val label: String, val days: Int?) { D7("7 days", 7), D30("30 days", 30), D90("90 days", 90), All("All time", null) }

data class Bucket(val label: String, val count: Int)
data class ModeStat(val mode: String, val count: Int, val avgRatio: Float?, val avgSeconds: Int)
data class BagStat(val name: String, val brews: Int, val gramsUsed: Float, val avgRating: Float?, val gramsLeft: Int, val daysLeft: Int?)

data class Stats(
    val brews: Int,
    val coffeeG: Float,
    val yieldG: Float,
    val avgRatio: Float?,
    val avgSeconds: Int,
    val avgRating: Float?,
    val ratedCount: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val buckets: List<Bucket>,
    val bucketUnit: String,
    val modes: List<ModeStat>,
    val bags: List<BagStat>,
    /** Brews in range with no date (scale clock was unset): counted in totals, but not in the chart or streaks. */
    val undated: Int,
)

object StatsCalc {
    /** [brews] should be everything the user has not deleted (archived brews count; hidden ones are excluded by the caller). */
    fun compute(brews: List<Brew>, bags: List<Bag>, range: StatsRange, now: Long, zone: ZoneId): Stats {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun day(b: Brew): LocalDate? = if (b.createdAt > 0) Instant.ofEpochMilli(b.createdAt).atZone(zone).toLocalDate() else null

        val from: LocalDate? = range.days?.let { today.minusDays(it - 1L) }
        val inRange = brews.filter { b ->
            if (from == null) true else day(b)?.let { !it.isBefore(from) && !it.isAfter(today) } ?: false
        }

        val withRatio = inRange.filter { it.doseG > 0f && it.yieldG > 0f }
        val rated = inRange.filter { it.rating > 0 }
        val timed = inRange.filter { it.seconds > 0 }

        // Streaks use every dated brew, not just the chosen range.
        val days = brews.mapNotNull { day(it) }.toSortedSet()
        var longest = 0; var run = 0; var prev: LocalDate? = null
        for (d in days) { run = if (prev != null && d == prev.plusDays(1)) run + 1 else 1; longest = maxOf(longest, run); prev = d }
        var current = 0
        var cursor = if (today in days) today else today.minusDays(1) // a streak is still alive until the day is over
        while (cursor in days) { current++; cursor = cursor.minusDays(1) }

        val (buckets, unit) = buckets(inRange.mapNotNull { day(it) }, range, today)

        val modes = inRange.groupBy { it.mode }.map { (m, list) ->
            val r = list.filter { it.doseG > 0f && it.yieldG > 0f }
            val t = list.filter { it.seconds > 0 }
            ModeStat(m, list.size, r.takeIf { it.isNotEmpty() }?.map { it.yieldG / it.doseG }?.average()?.toFloat(),
                t.takeIf { it.isNotEmpty() }?.map { it.seconds }?.average()?.toInt() ?: 0)
        }.sortedByDescending { it.count }

        val last30From = today.minusDays(29)
        val bagStats = bags.mapNotNull { bag ->
            val mine = inRange.filter { it.bagId == bag.id }
            if (mine.isEmpty() && bag.weightG <= 0) return@mapNotNull null
            val g30 = brews.filter { it.bagId == bag.id && day(it)?.let { d -> !d.isBefore(last30From) && !d.isAfter(today) } == true }.sumOf { it.doseG.toDouble() }
            val ratings = mine.filter { it.rating > 0 }
            BagStat(
                bag.name.ifBlank { "Untitled bag" }, mine.size, mine.sumOf { it.doseG.toDouble() }.toFloat(),
                ratings.takeIf { it.isNotEmpty() }?.map { it.rating }?.average()?.toFloat(),
                bag.weightG, if (bag.weightG > 0 && g30 > 0) Math.ceil(bag.weightG / (g30 / 30.0)).toInt() else null,
            )
        }.sortedWith(compareByDescending<BagStat> { it.brews }.thenBy { it.name })

        return Stats(
            brews = inRange.size,
            coffeeG = inRange.sumOf { it.doseG.toDouble() }.toFloat(),
            yieldG = inRange.sumOf { it.yieldG.toDouble() }.toFloat(),
            avgRatio = withRatio.takeIf { it.isNotEmpty() }?.map { it.yieldG / it.doseG }?.average()?.toFloat(),
            avgSeconds = timed.takeIf { it.isNotEmpty() }?.map { it.seconds }?.average()?.toInt() ?: 0,
            avgRating = rated.takeIf { it.isNotEmpty() }?.map { it.rating }?.average()?.toFloat(),
            ratedCount = rated.size, currentStreak = current, longestStreak = longest,
            buckets = buckets, bucketUnit = unit, modes = modes, bags = bagStats,
            undated = inRange.count { day(it) == null },
        )
    }

    /** Daily bars for 7/30 days; weekly (Mon-start) bars, last 13 weeks, for 90 days / all time. */
    private fun buckets(dates: List<LocalDate>, range: StatsRange, today: LocalDate): Pair<List<Bucket>, String> {
        val fmt = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
        if (range == StatsRange.D7 || range == StatsRange.D30) {
            val n = range.days!!
            val counts = dates.groupingBy { it }.eachCount()
            return (0 until n).map { i -> today.minusDays(n - 1L - i).let { Bucket(fmt.format(it), counts[it] ?: 0) } } to "day"
        }
        val thisWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val counts = dates.groupingBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.eachCount()
        return (0 until 13).map { i -> thisWeek.minusWeeks(12L - i).let { Bucket(fmt.format(it), counts[it] ?: 0) } } to "week"
    }
}
