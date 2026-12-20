package app.curdle.ui

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** An app theme: a light and a dark palette plus a font and corner style. */
class AppTheme(
    val id: String,
    val label: String,
    val blurb: String,
    val light: ColorScheme?,
    val dark: ColorScheme?,
    val font: FontFamily? = null,
    val corner: Int = 12,
) {
    /** Three swatch colours for the picker. */
    fun swatch(isDark: Boolean): List<Color> {
        val s = (if (isDark) dark else light) ?: return listOf(Color(0xFF6750A4), Color(0xFF625B71), Color(0xFF7D5260))
        return listOf(s.primary, s.secondary, s.tertiary)
    }
}

private fun on(c: Color) = if (c.luminance() > 0.5f) Color(0xFF111111) else Color.White

/** Builds a complete Material scheme from a handful of seed colours. */
private fun scheme(dark: Boolean, bg: Color, fg: Color, primary: Color, secondary: Color, tertiary: Color, error: Color = Color(0xFFE5484D)): ColorScheme {
    fun lv(t: Float) = lerp(bg, fg, t)
    val mix = if (dark) 0.32f else 0.22f
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary, onPrimary = on(primary), primaryContainer = lerp(bg, primary, mix), onPrimaryContainer = fg,
        secondary = secondary, onSecondary = on(secondary), secondaryContainer = lerp(bg, secondary, mix), onSecondaryContainer = fg,
        tertiary = tertiary, onTertiary = on(tertiary), tertiaryContainer = lerp(bg, tertiary, mix), onTertiaryContainer = fg,
        error = error, onError = on(error), errorContainer = lerp(bg, error, mix), onErrorContainer = fg,
        background = bg, onBackground = fg, surface = bg, onSurface = fg,
        surfaceVariant = lv(0.10f), onSurfaceVariant = lv(0.72f), surfaceTint = primary,
        outline = lv(0.50f), outlineVariant = lv(0.25f),
        surfaceDim = lv(0.02f), surfaceBright = lv(if (dark) 0.16f else 0.0f),
        surfaceContainerLowest = lv(0.0f), surfaceContainerLow = lv(0.04f), surfaceContainer = lv(0.07f),
        surfaceContainerHigh = lv(0.10f), surfaceContainerHighest = lv(0.14f),
        inverseSurface = fg, inverseOnSurface = bg, inversePrimary = lerp(primary, bg, 0.3f),
    )
}

private fun c(hex: Long) = Color(0xFF000000 or hex)

object Themes {
    val Material = AppTheme("material", "Material You", "Follows your wallpaper colours (Android 12+)", null, null)

    val Synthwave = AppTheme("synthwave", "Synthwave", "Neon pink and cyan on a midnight purple grid",
        light = scheme(false, c(0xFBF1FF), c(0x2A0F4A), c(0xC2158A), c(0x00788C), c(0x9A6B00)),
        dark = scheme(true, c(0x1A1033), c(0xF4E9FF), c(0xFF3CAC), c(0x00E5FF), c(0xFFD400)),
        font = FontFamily.SansSerif, corner = 4)

    val Retro = AppTheme("retro", "Retro", "Warm 70s orange, olive and mustard",
        light = scheme(false, c(0xF4E6C8), c(0x3A2412), c(0xC2571A), c(0x6B7F1E), c(0xB8860B)),
        dark = scheme(true, c(0x2B1D14), c(0xF2E4C9), c(0xE8873A), c(0xA3BC4A), c(0xEBC13A)),
        font = FontFamily.Serif, corner = 14)

    val Pokedex = AppTheme("pokedex", "Pokedex", "Dex red, lens blue and indicator yellow",
        light = scheme(false, c(0xF6F6F8), c(0x1C1C22), c(0xD6262B), c(0x2A6FDB), c(0xC99A00)),
        dark = scheme(true, c(0x17171C), c(0xF2F2F5), c(0xF0474C), c(0x4A8CF0), c(0xFFD23F)),
        corner = 24)

    val PixelArt = AppTheme("pixelart", "PixelArt", "Chunky square corners and a monospace font",
        light = scheme(false, c(0xF1EAD2), c(0x222034), c(0x4A5BD4), c(0x3D9B1E), c(0xB59A00), c(0xCC4A55)),
        dark = scheme(true, c(0x222034), c(0xF1EAD2), c(0x7A8CFF), c(0x6ABE30), c(0xFBF236), c(0xD95763)),
        font = FontFamily.Monospace, corner = 0)

    val all = listOf(Material, Synthwave, Retro, Pokedex, PixelArt)
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: Material
}

private fun Typography.withFont(f: FontFamily) = Typography(
    displayLarge.copy(fontFamily = f), displayMedium.copy(fontFamily = f), displaySmall.copy(fontFamily = f),
    headlineLarge.copy(fontFamily = f), headlineMedium.copy(fontFamily = f), headlineSmall.copy(fontFamily = f),
    titleLarge.copy(fontFamily = f), titleMedium.copy(fontFamily = f), titleSmall.copy(fontFamily = f),
    bodyLarge.copy(fontFamily = f), bodyMedium.copy(fontFamily = f), bodySmall.copy(fontFamily = f),
    labelLarge.copy(fontFamily = f), labelMedium.copy(fontFamily = f), labelSmall.copy(fontFamily = f),
)

@Composable
fun CurdleTheme(themeId: String, dark: Boolean, content: @Composable () -> Unit) {
    val t = Themes.byId(themeId)
    val ctx = LocalContext.current
    val colors = (if (dark) t.dark else t.light) ?: when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    val r = t.corner.dp
    val shapes = if (t.id == "material") MaterialTheme.shapes else Shapes(
        RoundedCornerShape(r / 3), RoundedCornerShape(r / 2), RoundedCornerShape(r), RoundedCornerShape(r * 4 / 3), RoundedCornerShape(r * 2),
    )
    MaterialTheme(
        colorScheme = colors, shapes = shapes,
        typography = t.font?.let { Typography().withFont(it) } ?: Typography(),
        content = content,
    )
}
