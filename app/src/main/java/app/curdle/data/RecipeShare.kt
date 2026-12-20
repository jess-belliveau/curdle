package app.curdle.data

import android.util.Base64
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Recipes are shared as readable text plus a `curdle://recipe/<payload>` link that
 * carries the full recipe, so another Curdle install can import it losslessly.
 */
object RecipeShare {
    private val json = Json { ignoreUnknownKeys = true }
    private const val PREFIX = "curdle://recipe/"
    private val linkRegex = Regex("curdle://recipe/([A-Za-z0-9_\\-]+=*)")

    fun encode(r: Recipe): String {
        val bytes = json.encodeToString(Recipe.serializer(), r.copy(builtIn = false)).toByteArray()
        return PREFIX + Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun decode(text: String): Recipe? {
        val m = linkRegex.find(text) ?: return null
        return runCatching {
            val bytes = Base64.decode(m.groupValues[1], Base64.URL_SAFE or Base64.NO_WRAP)
            json.decodeFromString(Recipe.serializer(), String(bytes))
                .copy(id = UUID.randomUUID().toString(), builtIn = false)
        }.getOrNull()
    }

    fun toText(r: Recipe): String = buildString {
        appendLine("${r.title}${if (r.author.isNotBlank()) " — ${r.author}" else ""}")
        appendLine("${r.method} · ${fmt(r.doseG)} g coffee · ${r.waterG} g water · ${r.tempC}°C" +
            if (r.grind.isNotBlank()) " · grind ${r.grind}" else "")
        r.steps.forEach { s ->
            appendLine("  ${mmss(s.startSec)}  ${s.label} → ${s.waterG} g")
        }
        if (r.notes.isNotBlank()) appendLine(r.notes)
        appendLine()
        append("Open in Curdle: ${encode(r)}")
    }

    private fun fmt(f: Float) = if (f % 1f == 0f) f.toInt().toString() else "%.1f".format(f)
    fun mmss(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)
}
