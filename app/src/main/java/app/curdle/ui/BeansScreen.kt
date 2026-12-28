package app.curdle.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.curdle.AppViewModel
import app.curdle.data.Bag
import app.curdle.scan.BagScanner
import app.curdle.scan.PhotoCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun BeansScreen(vm: AppViewModel, modifier: Modifier) {
    val data by vm.data.collectAsStateWithLifecycle()
    var scanning by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Bag?>(null) }
    /** Bag open in the read-only card view; looked up live so edits show straight away. */
    var viewingId by remember { mutableStateOf<String?>(null) }
    val cardName by vm.prefs.card.collectAsStateWithLifecycle()
    // Opened from the bags widget: show that bag.
    val open by vm.openRequest.collectAsStateWithLifecycle()
    LaunchedEffect(open) {
        open?.bagId?.let { id -> viewingId = id; vm.openRequest.value = null }
    }
    /** True while the camera is open to take a photo for [editing] (dialog edits are parked in [editing]). */
    var takingPhoto by remember { mutableStateOf(false) }
    /** Photos written while the dialog is open; whichever the saved bag doesn't keep get deleted on close. */
    val pending = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    suspend fun store(bagId: String, jpeg: ByteArray): String? =
        withContext(Dispatchers.IO) { runCatching { vm.saveBagPhoto(bagId, jpeg) }.getOrNull() }?.also { pending += it }

    if (scanning || takingPhoto) {
        BagScanner(
            modifier = modifier,
            readLabel = scanning,
            onResult = { scanned, jpeg ->
                scope.launch {
                    val bag = scanned ?: editing ?: return@launch
                    val photo = jpeg?.let { store(bag.id, it) }
                    if (photo == null && takingPhoto) vm.say("Couldn't save the photo")
                    scanning = false; takingPhoto = false
                    editing = if (photo != null) bag.copy(photo = photo) else bag
                }
            },
            onCancel = { scanning = false; takingPhoto = false },
        )
        return
    }
    Box(modifier.fillMaxSize()) {
        if (data.bags.isEmpty()) Empty("No beans yet. Tap the camera to scan a bag, or + to add one by hand.")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 160.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(data.bags, key = { it.id }) { b ->
                Card(Modifier.fillMaxWidth().clickable { viewingId = b.id }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        vm.bagPhoto(b)?.let { BagPhoto(it, 56.dp, Modifier.padding(end = 12.dp).size(56.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(b.name.ifBlank { "Untitled bag" }, style = MaterialTheme.typography.titleMedium)
                            Text(listOf(b.roaster, b.origin, b.process, b.roast).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall)
                            if (b.variety.isNotBlank()) Text(b.variety, style = MaterialTheme.typography.bodySmall)
                            when {
                                b.startWeightG > 0 -> Text("${b.weightG} of ${b.startWeightG} g left", style = MaterialTheme.typography.labelMedium)
                                b.weightG > 0 -> Text("${b.weightG} g left", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (b.startWeightG > 0) BagIcon(b.fullness, Modifier.padding(start = 12.dp), size = 36.dp)
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomEnd).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.End) {
            SmallFloatingActionButton(onClick = { editing = Bag(UUID.randomUUID().toString(), "") }) { Icon(Icons.Filled.Add, "Add bag") }
            FloatingActionButton(onClick = { scanning = true }) { Icon(Icons.Filled.CameraAlt, "Scan bag") }
        }
    }
    data.bags.firstOrNull { it.id == viewingId }?.let { b ->
        val usage = remember(data.brews, b.id) {
            val mine = data.brews.filter { it.bagId == b.id && !it.hidden }
            BagUsage(mine.size, mine.sumOf { it.doseG.toDouble() }.toFloat(), mine.maxOfOrNull { it.createdAt } ?: 0L)
        }
        BagView(b, vm.bagPhoto(b), usage, cardPalette(cardName), onEdit = { editing = b }, onDismiss = { viewingId = null })
    }
    editing?.let { b ->
        // A new photo belongs to the bag only once it's saved; anything else left behind is dropped.
        fun close() { pending.forEach(vm::discardBagPhoto); pending.clear(); editing = null }
        BagDialog(b, isNew = data.bags.none { it.id == b.id }, photoFile = { vm.bagPhoto(it) },
            onTakePhoto = { current -> editing = current; takingPhoto = true },
            onPickPhoto = { uri ->
                withContext(Dispatchers.IO) { runCatching { PhotoCodec.encode(ctx.contentResolver, uri) }.getOrNull() }
                    ?.let { store(b.id, it) }
                    .also { if (it == null) vm.say("Couldn't read that photo") }
            },
            onSave = { vm.saveBag(it); close() }, onDelete = { vm.deleteBag(b.id); viewingId = null; close() }, onDismiss = { close() })
    }
}

@Composable
private fun BagDialog(
    initial: Bag, isNew: Boolean, photoFile: (Bag) -> java.io.File?,
    /** Opens the camera; gets the dialog's current edits so they survive the trip. */
    onTakePhoto: (Bag) -> Unit,
    /** Imports a picked image and returns its stored file name, or null if it couldn't be read. */
    onPickPhoto: suspend (Uri) -> String?,
    onSave: (Bag) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit,
) {
    var b by remember { mutableStateOf(initial) }
    var viewing by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            importing = true
            onPickPhoto(uri)?.let { b = b.copy(photo = it) }
            importing = false
        }
    }
    val photo = photoFile(b)
    if (viewing && photo != null) BagPhotoViewer(photo) { viewing = false }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bag details") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (photo != null) BagPhoto(photo, 280.dp, Modifier.fillMaxWidth().height(180.dp).clickable { viewing = true })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (photo == null) "Photo" else "Replace", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    if (importing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    IconButton(onClick = { onTakePhoto(b) }, enabled = !importing) { Icon(Icons.Filled.PhotoCamera, "Take photo") }
                    IconButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !importing) {
                        Icon(Icons.Filled.PhotoLibrary, "Choose photo")
                    }
                    if (photo != null) IconButton(onClick = { b = b.copy(photo = "") }, enabled = !importing) { Icon(Icons.Filled.Delete, "Remove photo") }
                }
                OutlinedTextField(b.name, { b = b.copy(name = it) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(b.roaster, { b = b.copy(roaster = it) }, label = { Text("Roaster") }, singleLine = true)
                OutlinedTextField(b.origin, { b = b.copy(origin = it) }, label = { Text("Origin") }, singleLine = true)
                OutlinedTextField(b.process, { b = b.copy(process = it) }, label = { Text("Process") }, singleLine = true)
                OutlinedTextField(b.variety, { b = b.copy(variety = it) }, label = { Text("Variety") }, singleLine = true)
                OutlinedTextField(b.roast, { b = b.copy(roast = it) }, label = { Text("Roast") }, singleLine = true)
                OutlinedTextField(if (b.startWeightG == 0) "" else b.startWeightG.toString(), { b = withStartWeight(initial, b, it.toIntOrNull() ?: 0, isNew) },
                    label = { Text("Bag weight (g)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                if (!isNew) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(if (b.weightG == 0) "" else b.weightG.toString(), { b = b.copy(weightG = it.toIntOrNull() ?: 0) },
                        label = { Text("Weight left (g)") }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    if (b.startWeightG > 0) BagIcon(b.fullness, size = 36.dp)
                }
                OutlinedTextField(b.notes, { b = b.copy(notes = it) }, label = { Text("Tasting notes") })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(b) }) { Text("Save") } },
        dismissButton = { Row { TextButton(onClick = onDelete) { Text("Delete") }; TextButton(onClick = onDismiss) { Text("Cancel") } } },
    )
}

/**
 * A new bag starts full, so what's left follows the bag weight. On an existing bag, the grams already
 * brewed (from [initial], as the dialog opened) stay put and what's left moves with the bag weight.
 */
internal fun withStartWeight(initial: Bag, current: Bag, startG: Int, isNew: Boolean): Bag =
    if (isNew || initial.startWeightG == 0) current.copy(startWeightG = startG, weightG = startG)
    else current.copy(startWeightG = startG, weightG = (startG - (initial.startWeightG - initial.weightG)).coerceAtLeast(0))
