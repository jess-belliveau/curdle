package app.curdle.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.curdle.scan.PhotoCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A bag's label photo, decoded off the main thread at roughly [maxSide] (the larger side of the slot it fills). */
@Composable
fun BagPhoto(file: File, maxSide: Dp, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val px = with(LocalDensity.current) { maxSide.roundToPx() }
    val img by produceState<ImageBitmap?>(null, file, px) {
        value = withContext(Dispatchers.IO) { runCatching { PhotoCodec.decode(file, px)?.asImageBitmap() }.getOrNull() }
    }
    Box(modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant)) {
        img?.let { Image(it, "Bag photo", Modifier.fillMaxSize(), contentScale = contentScale) }
    }
}

/** Full-screen view of a bag photo; tap anywhere to close. */
@Composable
fun BagPhotoViewer(file: File, onDismiss: () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onDismiss)) {
            BagPhoto(file, PhotoCodec.MAX_SIDE.toDp(), Modifier.fillMaxSize(), ContentScale.Fit)
        }
    }
}

@Composable
private fun Int.toDp(): Dp = with(LocalDensity.current) { this@toDp.toDp() }
