package app.curdle.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.curdle.data.Bag
import app.curdle.data.Brew
import java.io.File

/** Read-only "card" views of a brew or a bag, styled like the share card, with a pencil to edit. */

/** The share-card colour way last picked in the share dialog (Espresso if none). */
fun cardPalette(name: String): BrewCard.Palette = BrewCard.Palette.entries.firstOrNull { it.name == name } ?: BrewCard.Palette.ESPRESSO

/** Gradient card in a dialog: edit / share / close along the top, scrollable [content] below. */
@Composable
private fun CardSheet(
    pal: BrewCard.Palette, onEdit: () -> Unit, onShare: (() -> Unit)?, onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val text = Color(pal.text)
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxWidth(0.92f).heightIn(max = 720.dp).clip(RoundedCornerShape(28.dp))
                .background(Brush.verticalGradient(listOf(Color(pal.top), Color(pal.bottom)))),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 56.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
            Row(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Edit", tint = text) }
                onShare?.let { IconButton(onClick = it) { Icon(Icons.Filled.Share, "Share", tint = text) } }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close", tint = text) }
            }
        }
    }
}

/** One cell of the 2 x 2 stats grid, like the share card's boxes. */
@Composable
private fun StatBox(label: String, value: String, pal: BrewCard.Palette, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color(pal.box)).padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color(pal.text), fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, color = Color(pal.accent), style = MaterialTheme.typography.labelMedium, letterSpacing = 2.sp)
    }
}

@Composable
private fun Grid(cells: List<Pair<String, String>>, pal: BrewCard.Palette) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cells.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, value) -> StatBox(label, value, pal, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun BrewView(brew: Brew, bag: Bag?, pal: BrewCard.Palette, onEdit: () -> Unit, onShare: () -> Unit, onDismiss: () -> Unit) {
    val text = Color(pal.text)
    val accent = Color(pal.accent)
    CardSheet(pal, onEdit, onShare, onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(brew.recipeTitle ?: brew.mode.replaceFirstChar { it.uppercase() }, color = text, fontSize = 30.sp,
                fontWeight = FontWeight.Bold, lineHeight = 34.sp, modifier = Modifier.weight(1f, fill = false))
            if (brew.favorite) Icon(Icons.Filled.Favorite, "Favourite", tint = Color(pal.star), modifier = Modifier.padding(start = 8.dp).size(22.dp))
        }
        val sub = listOfNotNull(if (brew.createdAt > 0) dateStr(brew.createdAt) else "Date unknown", bag?.name?.ifBlank { null }).joinToString(" · ")
        Text(sub, color = accent, style = MaterialTheme.typography.bodyLarge)
        val beans = listOfNotNull(bag?.roaster, bag?.origin, bag?.process, bag?.variety, bag?.roast).filter { it.isNotBlank() }.joinToString(" · ")
        if (beans.isNotBlank()) Text(beans, color = accent, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))

        val est = brew.source == "scale" && !brew.doseManual
        Grid(listOf(
            "DOSE" to if (brew.doseG > 0) "${if (est) "≈" else ""}${fmtG(brew.doseG)} g" else "—",
            "YIELD" to "${fmtG(brew.yieldG)} g",
            "RATIO" to if (brew.doseG > 0) "1:${"%.1f".format(brew.ratio)}" else "—",
            "TIME" to mmssSec(brew.seconds),
        ), pal)

        val extras = listOfNotNull(
            if (brew.seconds > 0 && brew.yieldG > 0) "avg flow ${"%.2f".format(brew.avgFlow)} g/s" else null,
            brew.grind.takeIf { it.isNotBlank() }?.let { "grind $it" },
        )
        if (extras.isNotEmpty()) Text(extras.joinToString(" · "), color = accent, style = MaterialTheme.typography.bodyLarge)
        if (brew.flag.isNotBlank()) Text("⚠ ${brew.flag}", color = accent, style = MaterialTheme.typography.bodyMedium)
        if (brew.notes.isNotBlank()) Text("“${brew.notes.trim()}”", color = text, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodyLarge)
        if (brew.gear.isNotEmpty()) Text(brew.gear.joinToString(" · ") { it.name.ifBlank { it.kind } }, color = accent, style = MaterialTheme.typography.bodyMedium)
        if (brew.rating > 0) Text("★".repeat(brew.rating) + "☆".repeat(5 - brew.rating), color = Color(pal.star), fontSize = 28.sp)
    }
}

/** How much of a bag has gone into brews. */
data class BagUsage(val brews: Int, val gramsUsed: Float, val lastBrewMs: Long)

@Composable
fun BagView(bag: Bag, photo: File?, usage: BagUsage, pal: BrewCard.Palette, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val text = Color(pal.text)
    val accent = Color(pal.accent)
    var viewingPhoto by remember { mutableStateOf(false) }
    if (viewingPhoto && photo != null) BagPhotoViewer(photo) { viewingPhoto = false }
    CardSheet(pal, onEdit, onShare = null, onDismiss) {
        if (photo != null) BagPhoto(photo, 320.dp, Modifier.fillMaxWidth().height(200.dp).clickable { viewingPhoto = true })
        Text(bag.name.ifBlank { "Untitled bag" }, color = text, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
        if (bag.roaster.isNotBlank()) Text(bag.roaster, color = accent, style = MaterialTheme.typography.bodyLarge)

        if (bag.startWeightG > 0 || bag.weightG > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (bag.startWeightG > 0) BagIcon(bag.fullness, size = 48.dp, outlineColor = text, fillColor = accent, lowColor = Color(pal.star))
            Column {
                Text("${bag.weightG} g left", color = text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (bag.startWeightG > 0) Text("of ${bag.startWeightG} g · ${((bag.fullness ?: 0f) * 100).toInt()}%", color = accent,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }

        val cells = listOf("ORIGIN" to bag.origin, "PROCESS" to bag.process, "VARIETY" to bag.variety, "ROAST" to bag.roast).filter { it.second.isNotBlank() }
        if (cells.isNotEmpty()) Grid(cells, pal)

        if (bag.notes.isNotBlank()) Text("“${bag.notes.trim()}”", color = text, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodyLarge)
        Text(
            when (usage.brews) {
                0 -> "No brews from this bag yet"
                else -> "${usage.brews} brew${if (usage.brews == 1) "" else "s"} · ${usage.gramsUsed.toInt()} g used" +
                    if (usage.lastBrewMs > 0) " · last ${dateStr(usage.lastBrewMs)}" else ""
            },
            color = accent, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Start,
        )
    }
}
