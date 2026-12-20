package app.curdle.ui

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import app.curdle.data.Bag
import app.curdle.data.Brew
import androidx.core.content.ContextCompat
import app.curdle.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Renders a shareable image of a brew with plain Android Canvas, then hands it to the share sheet. */
object BrewCard {
    internal const val W = 1080
    internal const val H = 1350
    internal const val PAD = 80f

    /** A colour way for the share card. */
    enum class Palette(val label: String, val top: Int, val bottom: Int, val text: Int, val accent: Int, val box: Int, val star: Int) {
        ESPRESSO("Espresso", 0xFF3B2417.toInt(), 0xFF1E120B.toInt(), 0xFFF3E3C7.toInt(), 0xFFC9A878.toInt(), 0x1EFFFFFF, 0xFFE8B04A.toInt()),
        LATTE("Latte", 0xFFFBF3E4.toInt(), 0xFFEBDCC0.toInt(), 0xFF3B2417.toInt(), 0xFF8A6A4A.toInt(), 0x14000000, 0xFFC27A1A.toInt()),
        NEON("Neon", 0xFF2B0F54.toInt(), 0xFF0E0624.toInt(), 0xFFFFE9FA.toInt(), 0xFF2EE6F5.toInt(), 0x26FF3CAC, 0xFFFFD400.toInt()),
        MATCHA("Matcha", 0xFF1F3A2B.toInt(), 0xFF0F2118.toInt(), 0xFFE6F2D5.toInt(), 0xFF9CC17A.toInt(), 0x1EFFFFFF, 0xFFF2D16B.toInt()),
    }

    private const val FOOTER_MID = H - 150f
    private const val ICON = 72

    /** "<label> <app icon>" right-aligned along the bottom edge. */
    internal fun footer(ctx: Context, c: Canvas, pal: Palette, label: String) {
        val right = W - PAD
        ContextCompat.getDrawable(ctx, R.mipmap.ic_launcher)?.let { icon ->
            icon.setBounds((right - ICON).toInt(), (FOOTER_MID - ICON / 2).toInt(), right.toInt(), (FOOTER_MID + ICON / 2).toInt())
            icon.draw(c)
        }
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 32f; color = pal.accent }
        val w = 560
        val layout = StaticLayout.Builder.obtain(label, 0, label.length, p, w).setMaxLines(1).setAlignment(Layout.Alignment.ALIGN_OPPOSITE).build()
        c.save(); c.translate(right - ICON - 20f - w, FOOTER_MID - layout.height / 2f); layout.draw(c); c.restore()
    }

    fun render(ctx: Context, b: Brew, bag: Bag?, pal: Palette = Palette.ESPRESSO): Bitmap {
        val CREAM = pal.text
        val TAN = pal.accent
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), pal.top, pal.bottom, Shader.TileMode.CLAMP)
        })
        val contentW = (W - 2 * PAD).toInt()
        var y = 96f

        fun paint(size: Float, color: Int, bold: Boolean = false, italic: Boolean = false, spacing: Float = 0f) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color; letterSpacing = spacing
            typeface = Typeface.create(Typeface.DEFAULT, when { bold && italic -> Typeface.BOLD_ITALIC; bold -> Typeface.BOLD; italic -> Typeface.ITALIC; else -> Typeface.NORMAL })
        }
        /** Draws wrapped text at (x, y) and returns its height. */
        fun text(s: String, p: TextPaint, x: Float, top: Float, width: Int = contentW, maxLines: Int = 2, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): Float {
            val layout = StaticLayout.Builder.obtain(s, 0, s.length, p, width).setMaxLines(maxLines)
                .setEllipsize(TextUtils.TruncateAt.END).setAlignment(align).build()
            c.save(); c.translate(x, top); layout.draw(c); c.restore()
            return layout.height.toFloat()
        }

        // Header
        y += text(b.recipeTitle ?: b.mode.replaceFirstChar { it.uppercase() }, paint(88f, CREAM, bold = true), PAD, y, maxLines = 2)
        y += 12f
        val date = if (b.createdAt > 0) DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT).format(Date(b.createdAt)) else null
        val sub = listOfNotNull(date, bag?.name?.ifBlank { null }).joinToString(" · ")
        if (sub.isNotBlank()) y += text(sub, paint(40f, TAN), PAD, y, maxLines = 2) + 6f
        val beanLine = listOfNotNull(bag?.roaster, bag?.origin, bag?.process, bag?.variety, bag?.roast).filter { it.isNotBlank() }.joinToString(" · ")
        if (beanLine.isNotBlank()) y += text(beanLine, paint(34f, TAN), PAD, y, maxLines = 2) + 6f
        y += 40f

        // 2 x 2 stats grid
        val est = b.source == "scale" && !b.doseManual
        val cells = listOf(
            "DOSE" to if (b.doseG > 0) "${if (est) "≈" else ""}${fmtG(b.doseG)} g" else "—",
            "YIELD" to "${fmtG(b.yieldG)} g",
            "RATIO" to if (b.doseG > 0) "1:${"%.1f".format(b.ratio)}" else "—",
            "TIME" to mmssSec(b.seconds),
        )
        val gap = 28f
        val cellW = (contentW - gap) / 2f
        val cellH = 230f
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.box }
        cells.forEachIndexed { i, (label, value) ->
            val x = PAD + (i % 2) * (cellW + gap)
            val top = y + (i / 2) * (cellH + gap)
            c.drawRoundRect(RectF(x, top, x + cellW, top + cellH), 32f, 32f, boxPaint)
            text(value, paint(88f, CREAM, bold = true), x, top + 36f, cellW.toInt(), 1, Layout.Alignment.ALIGN_CENTER)
            text(label, paint(32f, TAN, spacing = 0.2f), x, top + 156f, cellW.toInt(), 1, Layout.Alignment.ALIGN_CENTER)
        }
        y += 2 * cellH + gap + 40f

        if (b.seconds > 0 && b.yieldG > 0) y += text("avg flow ${"%.2f".format(b.avgFlow)} g/s", paint(40f, TAN), PAD, y, maxLines = 1) + 16f
        if (b.grind.isNotBlank()) y += text("grind ${b.grind}", paint(40f, TAN), PAD, y, maxLines = 1) + 16f
        if (b.notes.isNotBlank() && y < H - 330f) text("“${b.notes.trim()}”", paint(40f, CREAM, italic = true), PAD, y, maxLines = ((H - 280f - y) / 52f).toInt().coerceIn(1, 5))

        // Gear
        if (b.gear.isNotEmpty()) text(b.gear.joinToString(" · ") { it.name.ifBlank { it.kind } }, paint(34f, TAN), PAD, H - 262f, maxLines = 2)

        // Footer: rating bottom left, "Brewed with Curdle" + icon bottom right
        if (b.rating > 0) text("★".repeat(b.rating) + "☆".repeat(5 - b.rating), paint(64f, pal.star), PAD, FOOTER_MID - 40f, 420, 1)
        footer(ctx, c, pal, "Brewed with Curdle")
        return bmp
    }

    /** Renders off the main thread, writes a PNG into the app cache, and opens the share sheet. */
    suspend fun share(ctx: Context, b: Brew, bag: Bag?, pal: Palette = Palette.ESPRESSO) =
        shareImage(ctx, "curdle-brew-${b.id.takeLast(8).filter { it.isLetterOrDigit() }}.png", "Share brew") { render(ctx, b, bag, pal) }

    suspend fun shareImage(ctx: Context, fileName: String, chooserTitle: String, make: () -> Bitmap) {
        val file = withContext(Dispatchers.Default) {
            val dir = File(ctx.cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val f = File(dir, fileName)
            val bmp = make()
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            f
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, chooserTitle))
    }
}
