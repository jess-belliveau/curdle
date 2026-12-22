package app.curdle.scan

import app.curdle.data.Bag
import java.util.UUID

/** Heuristic extraction of coffee-bag details from OCR text. Always shown to the user to correct. */
object BagParser {
    private val countries = listOf(
        "Ethiopia", "Kenya", "Colombia", "Brazil", "Guatemala", "Costa Rica", "Panama", "Peru", "Rwanda",
        "Burundi", "Honduras", "El Salvador", "Nicaragua", "Mexico", "Indonesia", "Sumatra", "Java", "Yemen",
        "Tanzania", "Uganda", "India", "Papua New Guinea", "Vietnam", "Bolivia", "Ecuador", "Jamaica", "Congo",
    )
    private val processes = listOf(
        "Washed", "Natural", "Honey", "Anaerobic", "Carbonic Maceration", "Wet-hulled", "Semi-washed", "Pulped Natural",
    )
    private val varieties = listOf(
        "Geisha", "Gesha", "Bourbon", "Caturra", "Catuai", "Typica", "SL28", "SL34", "Pacamara", "Heirloom",
        "Castillo", "Sidra", "Pink Bourbon", "Java", "Mokka", "Ethiopian Heirloom",
    )
    private val roasts = listOf("Light", "Medium-light", "Medium", "Medium-dark", "Dark", "Filter", "Omni", "Espresso")

    fun parse(text: String): Bag {
        val lines = text.lines().map { it.trim() }.filter { it.length > 1 }
        fun find(list: List<String>) = list.firstOrNull { Regex("\\b${Regex.escape(it)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) } ?: ""
        val weight = Regex("(\\d{2,4})\\s?(g|gm|grams)\\b", RegexOption.IGNORE_CASE).find(text)
            ?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val roaster = lines.firstOrNull { l -> l.length in 3..30 && l.any { it.isLetter() } && l.uppercase() == l } ?: lines.firstOrNull().orEmpty()
        val name = lines.firstOrNull { it != roaster && it.length in 3..40 && it.any(Char::isLetter) } ?: ""
        val notes = Regex("(?i)(?:notes?|tasting notes?|flavou?rs?)[:\\s-]+(.{5,80})").find(text)?.groupValues?.get(1)?.trim() ?: ""
        return Bag(
            id = UUID.randomUUID().toString(), name = name, roaster = roaster,
            origin = find(countries), process = find(processes), variety = find(varieties),
            roast = find(roasts), weightG = weight, startWeightG = weight, notes = notes,
        )
    }
}
