package app.curdle.widget

import app.curdle.data.AppData
import app.curdle.data.Stats
import app.curdle.data.StatsCalc
import app.curdle.data.StatsRange
import java.time.ZoneId
import kotlin.math.ceil

/** One card in the bags widget. */
data class BagRow(
    val id: String,
    val name: String,
    val roaster: String,
    val leftG: Int,
    val startG: Int,
    val fullness: Float?,
    /** At the last 30 days' pace; null if the bag hasn't been brewed from lately. */
    val daysLeft: Int?,
)

/** What the widgets show, worked out from the saved data. Pure, so it can be tested. */
object WidgetData {
    private const val DAY_MS = 86_400_000L

    /** Bags with beans left, the one brewed from most recently first (new, unbrewed bags after, newest first). */
    fun bags(d: AppData, now: Long): List<BagRow> {
        val visible = d.brews.filterNot { it.hidden }
        val lastUsed = visible.filter { it.bagId != null }.groupBy { it.bagId }.mapValues { (_, l) -> l.maxOf { it.createdAt } }
        return d.bags.filter { it.weightG > 0 }
            .sortedWith(compareByDescending<app.curdle.data.Bag> { lastUsed[it.id] ?: 0L }.thenByDescending { it.createdAt })
            .map { b ->
                val used30 = visible.filter { it.bagId == b.id && it.createdAt > now - 30 * DAY_MS && it.createdAt <= now }.sumOf { it.doseG.toDouble() }
                BagRow(b.id, b.name.ifBlank { "Untitled bag" }, b.roaster, b.weightG, b.startWeightG, b.fullness,
                    if (used30 > 0) ceil(b.weightG / (used30 / 30.0)).toInt() else null)
            }
    }

    /** The last 7 days, counted the same way as the Stats tab. */
    fun week(d: AppData, now: Long, zone: ZoneId): Stats =
        StatsCalc.compute(d.brews.filterNot { it.hidden }, d.bags, StatsRange.D7, now, zone)
}
