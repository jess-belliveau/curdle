package app.curdle.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Below this much of the bag left, the icon turns the error colour. */
private const val LOW = 0.15f

/**
 * A small coffee bag that empties from the top as [fullness] (0..1) drops.
 * A null [fullness] (start weight unknown) draws an empty outline.
 */
@Composable
fun BagIcon(
    fullness: Float?, modifier: Modifier = Modifier, size: Dp = 24.dp,
    outlineColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    fillColor: Color = MaterialTheme.colorScheme.primary,
    lowColor: Color = MaterialTheme.colorScheme.error,
) {
    val outline = outlineColor
    val fill = if (fullness != null && fullness < LOW) lowColor else fillColor
    val label = fullness?.let { "Bag ${(it * 100).toInt()}% full" } ?: "Bag"
    Canvas(modifier.size(size).semantics { contentDescription = label }) {
        val w = this.size.width
        val h = this.size.height
        val stroke = (w * 0.08f).coerceAtLeast(1.5f)
        // Body: a pouch that widens slightly below a crimped top, with rounded base corners.
        val top = h * 0.24f
        val l = w * 0.18f
        val r = w * 0.82f
        val bl = w * 0.12f
        val br = w * 0.88f
        val bottom = h * 0.94f
        val c = w * 0.1f
        val body = Path().apply {
            moveTo(l, top)
            lineTo(r, top)
            lineTo(br, bottom - c)
            quadraticTo(br, bottom, br - c, bottom)
            lineTo(bl + c, bottom)
            quadraticTo(bl, bottom, bl, bottom - c)
            close()
        }
        // Coffee level, clipped to the body.
        val f = fullness ?: 0f
        if (f > 0f) clipPath(body) {
            val level = bottom - (bottom - top) * f
            drawRect(fill, topLeft = Offset(0f, level), size = Size(w, bottom - level))
        }
        drawPath(body, outline, style = Stroke(stroke))
        // Folded top seal.
        val sealTop = h * 0.06f
        drawRect(outline, topLeft = Offset(l, sealTop), size = Size(r - l, top - sealTop - stroke),
            style = Stroke(stroke))
    }
}
