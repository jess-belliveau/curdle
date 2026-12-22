package app.curdle.scan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import app.curdle.data.Bag
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Camera preview; on capture, runs on-device OCR and returns a pre-filled [Bag] for the user to confirm,
 * plus the label photo as an upright, downscaled JPEG (null if it couldn't be encoded).
 * With [readLabel] off it only takes the photo, and the [Bag] is null.
 */
@Composable
fun BagScanner(modifier: Modifier = Modifier, readLabel: Boolean = true, onResult: (Bag?, ByteArray?) -> Unit, onCancel: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onCancel)
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    if (!granted) {
        Column(modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (readLabel) "Camera permission is needed to scan a bag." else "Camera permission is needed to take a photo.")
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Grant") }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
        return
    }

    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    DisposableEffect(Unit) { onDispose { recognizer.close() } }

    Box(modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                val view = PreviewView(c)
                val future = ProcessCameraProvider.getInstance(c)
                future.addListener({
                    val provider = future.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                }, ContextCompat.getMainExecutor(c))
                view
            },
        )
        // Cancel: X, top right.
        FilledTonalIconButton(
            onClick = onCancel,
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
        ) { Icon(Icons.Filled.Close, "Cancel scan") }

        Column(Modifier.align(Alignment.BottomCenter).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text(when {
                    busy -> if (readLabel) "Reading label…" else "Saving photo…"
                    readLabel -> "Point at the bag label, then tap the button"
                    else -> "Frame the bag, then tap the button"
                },
                color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelLarge)
            // Shutter button.
            LargeFloatingActionButton(
                onClick = {
                    if (busy) return@LargeFloatingActionButton
                    busy = true; error = null
                    capture.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
                        @androidx.annotation.OptIn(ExperimentalGetImage::class)
                        override fun onCaptureSuccess(image: ImageProxy) {
                            val media = image.image
                            if (media == null) { image.close(); busy = false; error = "Capture failed"; return }
                            val rotation = image.imageInfo.rotationDegrees
                            // Keep the label photo: copy the JPEG out now, shrink it off the main thread while OCR runs.
                            val jpeg = if (image.format == ImageFormat.JPEG) image.planes[0].buffer.let { b -> ByteArray(b.remaining()).also { b.get(it) } } else null
                            val photo = scope.async(Dispatchers.Default) { jpeg?.let { runCatching { PhotoCodec.encode(it, rotation) }.getOrNull() } }
                            if (!readLabel) {
                                image.close()
                                scope.launch {
                                    val bytes = photo.await()
                                    if (bytes == null) { busy = false; error = "Couldn't save the photo — try again" } else onResult(null, bytes)
                                }
                                return
                            }
                            fun done(bag: Bag) = scope.launch { onResult(bag, photo.await()) }
                            recognizer.process(InputImage.fromMediaImage(media, rotation))
                                .addOnSuccessListener { done(BagParser.parse(it.text)) }
                                .addOnFailureListener { busy = false; error = "Couldn't read text — fill in by hand"; done(Bag(UUID.randomUUID().toString(), "")) }
                                .addOnCompleteListener { image.close() }
                        }
                        override fun onError(e: ImageCaptureException) { busy = false; error = "Capture failed: ${e.message}" }
                    })
                },
                shape = CircleShape,
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(32.dp)) else Icon(Icons.Filled.PhotoCamera, "Take photo", Modifier.size(36.dp))
            }
        }
    }
}
