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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Renders a shareable image of a brew with plain Android Canvas, then hands it to the share sheet. */
object BrewCard {
    private const val W = 1080
    private const val H = 1350
    private const val PAD = 80f
    private val CREAM = Color.parseColor("#F3E3C7")
    private val TAN = Color.parseColor("#C9A878")

    fun render(b: Brew, bag: Bag?): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), Color.parseColor("#3B2417"), Color.parseColor("#1E120B"), Shader.TileMode.CLAMP)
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
        y += text("CURDLE", paint(34f, TAN, bold = true, spacing = 0.3f), PAD, y, maxLines = 1)
        y += 28f
        y += text(b.recipeTitle ?: b.mode.replaceFirstChar { it.uppercase() }, paint(88f, CREAM, bold = true), PAD, y, maxLines = 2)
        y += 12f
        val date = if (b.createdAt > 0) DateFormat.getDateInstance(DateFormat.LONG).format(Date(b.createdAt)) else null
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
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(30, 255, 255, 255) }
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
        if (b.rating > 0) y += text("★".repeat(b.rating) + "☆".repeat(5 - b.rating), paint(64f, Color.parseColor("#E8B04A")), PAD, y, maxLines = 1) + 20f
        if (b.notes.isNotBlank() && y < H - 260f) text("“${b.notes.trim()}”", paint(40f, CREAM, italic = true), PAD, y, maxLines = ((H - 200f - y) / 52f).toInt().coerceIn(1, 5))

        // Footer
        text("Brewed with Curdle", paint(32f, TAN), PAD, H - 96f, maxLines = 1)
        return bmp
    }

    /** Renders off the main thread, writes a PNG into the app cache, and opens the share sheet. */
    suspend fun share(ctx: Context, b: Brew, bag: Bag?) {
        val file = withContext(Dispatchers.Default) {
            val dir = File(ctx.cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val f = File(dir, "curdle-brew-${b.id.takeLast(8).filter { it.isLetterOrDigit() }}.png")
            val bmp = render(b, bag)
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            f
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Share brew"))
    }
}
