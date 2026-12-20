package app.curdle.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode(val label: String) { System("System"), Light("Light"), Dark("Dark") }

/** Small SharedPreferences-backed settings exposed as flows. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("curdle_prefs", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(sp.getString("theme", "material") ?: "material")
    val theme: StateFlow<String> = _theme
    fun setTheme(id: String) { _theme.value = id; sp.edit().putString("theme", id).apply() }

    private val _mode = MutableStateFlow(runCatching { ThemeMode.valueOf(sp.getString("mode", "System")!!) }.getOrDefault(ThemeMode.System))
    val mode: StateFlow<ThemeMode> = _mode
    fun setMode(m: ThemeMode) { _mode.value = m; sp.edit().putString("mode", m.name).apply() }

    private val _card = MutableStateFlow(sp.getString("card", "ESPRESSO") ?: "ESPRESSO")
    /** Name of the last share-card colour way used. */
    val card: StateFlow<String> = _card
    fun setCard(name: String) { _card.value = name; sp.edit().putString("card", name).apply() }
}
