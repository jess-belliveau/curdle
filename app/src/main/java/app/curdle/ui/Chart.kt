package app.curdle.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.curdle.data.Step

/** A recipe's pour plan: cumulative water over time. */
@Composable
fun PlanChart(plan: List<Step>, modifier: Modifier = Modifier) {
    if (plan.isEmpty()) return
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        val maxT = maxOf(plan.last().startSec + 30f, 30f)
        val maxG = plan.maxOf { it.waterG }.toFloat().coerceAtLeast(20f) * 1.05f
        fun p(t: Float, g: Float) = Offset(t / maxT * size.width, size.height - g / maxG * size.height)
        for (i in 0..3) drawLine(grid, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1f)
        val path = Path().apply {
            moveTo(0f, size.height)
            var prev = 0
            plan.forEach { s ->
                val a = p(s.startSec.toFloat(), prev.toFloat()); lineTo(a.x, a.y)
                val b = p(s.startSec + 15f, s.waterG.toFloat()); lineTo(b.x, b.y)
                prev = s.waterG
            }
            val e = p(maxT, prev.toFloat()); lineTo(e.x, e.y)
        }
        drawPath(path, color, style = Stroke(4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
    }
}

/** Weight readings from the scale log over time. Small dots = live (`restart=`), big dots = settled (`lock=`). */
@Composable
fun SampleChart(samples: List<app.curdle.ble.WeightSample>, modifier: Modifier = Modifier) {
    if (samples.isEmpty()) return
    val line = MaterialTheme.colorScheme.primary
    val dot = MaterialTheme.colorScheme.tertiary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(160.dp)) {
        val maxT = samples.maxOf { it.tSec }.coerceAtLeast(1f)
        val minG = minOf(0f, samples.minOf { it.grams })
        val maxG = samples.maxOf { it.grams }.coerceAtLeast(minG + 1f)
        fun p(s: app.curdle.ble.WeightSample) = Offset(s.tSec / maxT * size.width, size.height - (s.grams - minG) / (maxG - minG) * size.height)
        for (i in 0..3) drawLine(grid, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1f)
        val path = Path()
        samples.forEachIndexed { i, s -> val o = p(s); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        drawPath(path, line, style = Stroke(3f))
        samples.forEach { drawCircle(dot, if (it.settled) 7f else 3.5f, p(it)) }
    }
}

/** Simple bar chart of counts. */
@Composable
fun BarChart(values: List<Int>, modifier: Modifier = Modifier) {
    val bar = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        if (values.isEmpty()) return@Canvas
        val max = values.max().coerceAtLeast(1)
        val slot = size.width / values.size
        val w = slot * 0.7f
        values.forEachIndexed { i, v ->
            val h = if (v == 0) 3f else v.toFloat() / max * size.height
            drawRoundRect(if (v == 0) empty else bar, Offset(i * slot + (slot - w) / 2f, size.height - h),
                androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(w / 4f))
        }
    }
}
