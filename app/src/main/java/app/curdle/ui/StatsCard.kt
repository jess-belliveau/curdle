package app.curdle.ui

import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import app.curdle.data.Stats
import app.curdle.data.StatsRange

/** Shareable image of the Stats screen, using the same colour ways as the brew card. */
object StatsCard {
    private const val W = BrewCard.W
    private const val H = BrewCard.H
    private const val PAD = BrewCard.PAD

    fun render(ctx: Context, st: Stats, range: StatsRange, pal: BrewCard.Palette): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), pal.top, pal.bottom, Shader.TileMode.CLAMP)
        })
        val contentW = (W - 2 * PAD).toInt()

        fun paint(size: Float, color: Int, bold: Boolean = false, spacing: Float = 0f) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color; letterSpacing = spacing
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        fun text(s: String, p: TextPaint, x: Float, top: Float, width: Int = contentW, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): Float {
            val l = StaticLayout.Builder.obtain(s, 0, s.length, p, width).setMaxLines(1).setEllipsize(TextUtils.TruncateAt.END).setAlignment(align).build()
            c.save(); c.translate(x, top); l.draw(c); c.restore()
            return l.height.toFloat()
        }

        var y = 96f
        y += text("My coffee", paint(88f, pal.text, bold = true), PAD, y) + 10f
        y += text(if (range == StatsRange.All) "All time" else "Last ${range.label}", paint(40f, pal.accent), PAD, y) + 44f

        val cells = listOf(
            "BREWS" to st.brews.toString(),
            "COFFEE USED" to if (st.coffeeG >= 1000) "${"%.2f".format(st.coffeeG / 1000)} kg" else "${st.coffeeG.toInt()} g",
            "AVG RATING" to (st.avgRating?.let { "%.1f ★".format(it) } ?: "—"),
            "AVG RATIO" to (st.avgRatio?.let { "1:${"%.1f".format(it)}" } ?: "—"),
            "AVG TIME" to if (st.avgSeconds > 0) mmssSec(st.avgSeconds) else "—",
            "TOTAL YIELD" to if (st.yieldG >= 1000) "${"%.1f".format(st.yieldG / 1000)} L" else "${st.yieldG.toInt()} g",
        )
        val gap = 24f
        val cellW = (contentW - gap) / 2f
        val cellH = 180f
        val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.box }
        cells.forEachIndexed { i, (label, value) ->
            val x = PAD + (i % 2) * (cellW + gap)
            val top = y + (i / 2) * (cellH + gap)
            c.drawRoundRect(RectF(x, top, x + cellW, top + cellH), 32f, 32f, box)
            text(value, paint(68f, pal.text, bold = true), x, top + 28f, cellW.toInt(), Layout.Alignment.ALIGN_CENTER)
            text(label, paint(28f, pal.accent, spacing = 0.2f), x, top + 126f, cellW.toInt(), Layout.Alignment.ALIGN_CENTER)
        }
        y += 3 * cellH + 2 * gap + 36f

        fun days(n: Int) = "$n day${if (n == 1) "" else "s"}"
        y += text("Streak ${days(st.currentStreak)} · longest ${days(st.longestStreak)}", paint(38f, pal.text), PAD, y) + 24f

        // Bars: brews per day/week
        val chartH = 120f
        val chartTop = y
        val maxC = (st.buckets.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)
        if (st.buckets.isNotEmpty()) {
            val n = st.buckets.size
            val g = 6f
            val bw = (contentW - g * (n - 1)) / n
            val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent }
            val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.box }
            st.buckets.forEachIndexed { i, b ->
                val x = PAD + i * (bw + g)
                val h = if (b.count == 0) 6f else (chartH * b.count / maxC).coerceAtLeast(10f)
                c.drawRoundRect(RectF(x, chartTop + chartH - h, x + bw, chartTop + chartH), 4f, 4f, if (b.count == 0) empty else bar)
            }
            text("Brews per ${st.bucketUnit}", paint(28f, pal.accent), PAD, chartTop + chartH + 8f)
        }

        BrewCard.footer(ctx, c, pal, "Tracked with Curdle")
        return bmp
    }
}
