package app.curdle.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.curdle.data.Bag
import app.curdle.data.Brew
import app.curdle.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lets the user pick one of four card colour ways, previews it, then opens the share sheet. */
@Composable
fun ShareCardDialog(brew: Brew, bag: Bag?, prefs: Prefs, onDone: () -> Unit) {
    val ctx = LocalContext.current
    ShareImageDialog("Share brew card", prefs, "curdle-brew-${brew.id.takeLast(8).filter { it.isLetterOrDigit() }}.png",
        render = { BrewCard.render(ctx, brew, bag, it) }, onDone = onDone)
}

/** Picks a colour way, previews the card, then opens the share sheet. [render] must be safe to call off the main thread. */
@Composable
fun ShareImageDialog(title: String, prefs: Prefs, fileName: String, render: (BrewCard.Palette) -> android.graphics.Bitmap, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pal by remember { mutableStateOf(BrewCard.Palette.entries.firstOrNull { it.name == prefs.card.value } ?: BrewCard.Palette.ESPRESSO) }
    val preview by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, pal) {
        value = withContext(Dispatchers.Default) { render(pal).asImageBitmap() }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BrewCard.Palette.entries.forEach { p ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { pal = p }) {
                            Box(
                                Modifier.size(44.dp).clip(CircleShape)
                                    .background(Brush.verticalGradient(listOf(Color(p.top), Color(p.bottom))))
                                    .border(if (p == pal) 3.dp else 1.dp, if (p == pal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Box(Modifier.size(14.dp).clip(CircleShape).background(Color(p.accent))) }
                            Text(p.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                val img = preview
                if (img != null) Image(img, "Card preview", Modifier.height(320.dp), contentScale = ContentScale.Fit)
                else Box(Modifier.height(320.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                prefs.setCard(pal.name)
                scope.launch { BrewCard.shareImage(ctx, fileName, title) { render(pal) }; onDone() }
            }) { Text("Share") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}
