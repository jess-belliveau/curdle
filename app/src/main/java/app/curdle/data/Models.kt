package app.curdle.data

import kotlinx.serialization.Serializable

@Serializable
data class Bag(
    val id: String,
    val name: String,
    val roaster: String = "",
    val origin: String = "",
    val process: String = "",
    val variety: String = "",
    val roast: String = "",
    /** Grams left in the bag. Brews assigned to the bag take their dose off this. */
    val weightG: Int = 0,
    /** Grams in the bag when it was entered; 0 = unknown. */
    val startWeightG: Int = 0,
    val notes: String = "",
    /** File name of the scanned label photo in the app's bag photo folder; empty = none. */
    val photo: String = "",
    val createdAt: Long = System.currentTimeMillis(),
) {
    /** 0..1 of the bag left, or null when the starting weight is unknown. */
    val fullness: Float? get() = if (startWeightG > 0) (weightG.toFloat() / startWeightG).coerceIn(0f, 1f) else null
}

@Serializable
data class Step(
    val label: String,
    /** Cumulative water on the scale at the end of this step, in grams. */
    val waterG: Int,
    /** Seconds since the brew started at which this step begins. */
    val startSec: Int,
)

@Serializable
data class Recipe(
    val id: String,
    val title: String,
    val author: String = "",
    val method: String = "Pour-over",
    val doseG: Float,
    val waterG: Int,
    val tempC: Int = 94,
    val grind: String = "",
    val steps: List<Step> = emptyList(),
    val notes: String = "",
    val builtIn: Boolean = false,
)

@Serializable
data class Gear(
    val id: String,
    val name: String,
    val kind: String = GearKind.GRINDER,
    val notes: String = "",
    /** Applied automatically to new brews (one default per kind, except tools). */
    val isDefault: Boolean = false,
)

/** Snapshot of a piece of gear stored on a brew, so the card survives renames and deletes. */
@Serializable
data class GearRef(val id: String, val name: String, val kind: String)

object GearKind {
    const val MACHINE = "Espresso machine"
    const val GRINDER = "Grinder"
    const val BREWER = "Brewer"
    const val TOOL = "Tool"
    val all = listOf(MACHINE, GRINDER, BREWER, TOOL)

    /** Which kinds make sense for a brew mode ("espresso" or pour-over style). */
    fun appliesTo(kind: String, mode: String) = when (kind) {
        MACHINE -> mode == "espresso"
        BREWER -> mode != "espresso"
        else -> true
    }
}

@Serializable
data class Brew(
    val id: String,
    /** "scale" (imported from a Lumicurve log) or "manual". */
    val source: String = "manual",
    /** Stable key of the log line this brew came from ("<pullId>:<line>"); empty for manual brews. */
    val key: String = "",
    /** Epoch millis; 0 if the scale's clock was unset and the date can't be recovered. */
    val createdAt: Long = 0L,
    /** Ordering: last known date at import (undated brews keep log order). */
    val sortKey: Long = 0L,
    val seq: Int = 0,
    val mode: String = "pour-over",
    val bagId: String? = null,
    val recipeTitle: String? = null,
    /** 0 = unknown. Inferred from the log for scale brews; [doseManual] once the user sets it. */
    val doseG: Float = 0f,
    val doseManual: Boolean = false,
    val yieldG: Float = 0f,
    val seconds: Int = 0,
    val grind: String = "",
    val rating: Int = 0,
    val notes: String = "",
    val flag: String = "",
    val favorite: Boolean = false,
    val archived: Boolean = false,
    /** Scale brews are hidden, not deleted, so a re-parse can't resurrect them. */
    val hidden: Boolean = false,
    val gear: List<GearRef> = emptyList(),
) {
    val ratio: Float get() = if (doseG > 0f) yieldG / doseG else 0f
    val avgFlow: Float get() = if (seconds > 0) yieldG / seconds else 0f
}

@Serializable
data class PullMeta(val id: String, val time: Long, val bytes: Int, val complete: Boolean)

@Serializable
data class AppData(
    val bags: List<Bag> = emptyList(),
    val brews: List<Brew> = emptyList(),
    val recipes: List<Recipe> = emptyList(),
    val pulls: List<PullMeta> = emptyList(),
    val gear: List<Gear> = emptyList(),
) {
    /**
     * Bags saved before [Bag.startWeightG] existed only know what's left. Their start weight is
     * rebuilt from what's left plus the doses of the brews that drew from them.
     */
    fun migrated(): AppData {
        if (bags.none { it.startWeightG == 0 && it.weightG > 0 }) return this
        return copy(bags = bags.map { bag ->
            if (bag.startWeightG != 0 || bag.weightG <= 0) bag
            else bag.copy(startWeightG = bag.weightG + brews.filter { it.bagId == bag.id && !it.hidden }.sumOf { it.doseG.toInt() })
        })
    }
}
