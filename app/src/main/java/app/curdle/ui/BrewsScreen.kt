package app.curdle.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.curdle.AppViewModel
import app.curdle.SyncState
import app.curdle.ble.FoundDevice
import app.curdle.data.Bag
import app.curdle.data.Gear
import app.curdle.data.GearKind
import app.curdle.data.GearRef
import app.curdle.data.Brew
import app.curdle.data.Recipe

private enum class View(val label: String) { All("All"), Favourites("Favourites"), Archived("Archived") }
private enum class SortBy(val label: String) {
    Newest("Newest first"), Oldest("Oldest first"), Rating("Highest rated"), Yield("Largest yield"), Time("Longest time"), Ratio("Highest ratio")
}

@Composable
fun BrewsScreen(vm: AppViewModel, modifier: Modifier) {
    val all by vm.brews.collectAsStateWithLifecycle() // newest first, excludes deleted
    val bags by vm.data.collectAsStateWithLifecycle()
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Brew?>(null) }
    var sharing by remember { mutableStateOf<Brew?>(null) }
    /** Brew open in the read-only card view; looked up live so edits show straight away. */
    var viewingId by remember { mutableStateOf<String?>(null) }
    val cardName by vm.prefs.card.collectAsStateWithLifecycle()
    var view by rememberSaveable { mutableStateOf(View.All) }
    var sort by rememberSaveable { mutableStateOf(SortBy.Newest) }

    val brews = remember(all, view, sort) {
        val filtered = when (view) {
            View.All -> all.filterNot { it.archived }
            View.Favourites -> all.filter { it.favorite && !it.archived }
            View.Archived -> all.filter { it.archived }
        }
        when (sort) {
            SortBy.Newest -> filtered
            SortBy.Oldest -> filtered.reversed()
            SortBy.Rating -> filtered.sortedByDescending { it.rating }
            SortBy.Yield -> filtered.sortedByDescending { it.yieldG }
            SortBy.Time -> filtered.sortedByDescending { it.seconds }
            SortBy.Ratio -> filtered.sortedByDescending { it.ratio }
        }
    }
    val archivedCount = all.count { it.archived }
    val favCount = all.count { it.favorite && !it.archived }

    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SyncCard(vm) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            View.entries.forEach { v ->
                                FilterChip(
                                    selected = view == v, onClick = { view = v },
                                    label = { Text(when (v) { View.Favourites -> "Favourites ($favCount)"; View.Archived -> "Archived ($archivedCount)"; else -> v.label }) },
                                )
                            }
                        }
                        SortMenu(sort) { sort = it }
                    }
                    if (brews.isNotEmpty() && view != View.Archived)
                        Text("Swipe right to favourite · left to archive · left and hold to delete", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (brews.isNotEmpty() && view == View.Archived)
                        Text("Swipe left to restore · left and hold to delete", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (brews.isEmpty()) item {
                Text(when (view) {
                    View.All -> "No brews yet. Sync from your Lumicurve, or add one by hand with +."
                    View.Favourites -> "No favourites yet. Swipe a brew to the right to favourite it."
                    View.Archived -> "Nothing archived. Swipe a brew to the left to archive it."
                }, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
            }
            items(brews, key = { it.id }) { b ->
                val bag = bags.bags.firstOrNull { it.id == b.bagId }
                SwipeRow(
                    favorite = b.favorite, archived = b.archived,
                    onFavorite = { vm.toggleFavorite(b) }, onArchive = { vm.toggleArchive(b) }, onDelete = { vm.deleteBrew(b) },
                ) {
                    Card(Modifier.fillMaxWidth().clickable { viewingId = b.id }) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text((b.recipeTitle ?: b.mode.replaceFirstChar { it.uppercase() }), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                if (b.favorite) Icon(Icons.Filled.Favorite, "Favourite", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                if (b.archived) Icon(Icons.Filled.Archive, "Archived", modifier = Modifier.padding(start = 6.dp).size(18.dp))
                            }
                            Text(listOfNotNull(bag?.name?.ifBlank { null }, if (b.createdAt > 0) dateStr(b.createdAt) else "Date unknown (scale clock was unset)")
                                .joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                Stat("dose" + if (b.source == "scale" && !b.doseManual && b.doseG > 0) " (est.)" else "",
                                    if (b.doseG > 0) "${fmtG(b.doseG)} g" else "—", Modifier.weight(1f))
                                Stat("yield", "${fmtG(b.yieldG)} g", Modifier.weight(1f))
                                Stat("ratio", if (b.doseG > 0) "1:${"%.1f".format(b.ratio)}" else "—", Modifier.weight(1f))
                                Stat("time", mmssSec(b.seconds), Modifier.weight(1f))
                            }
                            if (b.flag.isNotBlank()) Text("⚠ ${b.flag}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                            if (b.rating > 0) Stars(b.rating)
                        }
                    }
                }
            }
        }
        FloatingActionButton(onClick = { editing = vm.newManualBrew() }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Filled.Add, "Add brew")
        }
    }
    all.firstOrNull { it.id == viewingId }?.let { b ->
        BrewView(b, bags.bags.firstOrNull { it.id == b.bagId }, cardPalette(cardName),
            onEdit = { editing = b }, onShare = { sharing = b }, onDismiss = { viewingId = null })
    }
    sharing?.let { b ->
        ShareCardDialog(b, bags.bags.firstOrNull { it.id == b.bagId }, vm.prefs, onDone = { sharing = null })
    }
    editing?.let { b ->
        BrewDialog(b, bags.bags, bags.gear, recipes, onSave = { vm.saveBrew(it); editing = null },
            onShare = if (all.any { it.id == b.id }) ({ cur -> sharing = cur }) else null,
            onDelete = if (all.any { it.id == b.id }) ({ vm.deleteBrew(b); editing = null; viewingId = null }) else null, onDismiss = { editing = null })
    }
}

@Composable
private fun SortMenu(current: SortBy, onPick: (SortBy) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(onClick = { open = true }, label = { Text(current.label) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, "Sort", Modifier.size(18.dp)) })
        DropdownMenu(open, { open = false }) {
            SortBy.entries.forEach { s -> DropdownMenuItem({ Text(s.label) }, { onPick(s); open = false }) }
        }
    }
}

/**
 * Swipe right = favourite. Swipe left and release = archive (restore when already archived).
 * Swipe left and keep holding past [HOLD_MS] = delete (buzz + red when armed; acts on release).
 */
@Composable
private fun SwipeRow(
    favorite: Boolean, archived: Boolean,
    onFavorite: () -> Unit, onArchive: () -> Unit, onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val thresholdPx = with(density) { 96.dp.toPx() }
    val maxPx = with(density) { 160.dp.toPx() }
    var offset by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var deleteArmed by remember { mutableStateOf(false) }
    val inArchiveZone = offset <= -thresholdPx
    val inFavoriteZone = offset >= thresholdPx
    val shown by animateFloatAsState(if (dragging) offset else 0f, if (dragging) snap() else spring(), label = "swipe")
    val onFav by rememberUpdatedState(onFavorite)
    val onArc by rememberUpdatedState(onArchive)
    val onDel by rememberUpdatedState(onDelete)

    // Hold in the left zone long enough to arm delete; leaving the zone or releasing disarms.
    LaunchedEffect(dragging, inArchiveZone) {
        if (dragging && inArchiveZone) {
            delay(HOLD_MS)
            deleteArmed = true
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        } else deleteArmed = false
    }

    val bg = when {
        deleteArmed -> MaterialTheme.colorScheme.error
        offset < 0f -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    Box(Modifier.fillMaxWidth()) {
        if (shown != 0f || dragging) {
            Row(
                Modifier.matchParentSize().clip(CardDefaults.shape).background(bg).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (offset >= 0f) Arrangement.Start else Arrangement.End,
            ) {
                if (offset >= 0f) {
                    Icon(if (favorite) Icons.Filled.FavoriteBorder else Icons.Filled.Favorite, null)
                    Spacer(Modifier.width(8.dp)); Text(if (favorite) "Unfavourite" else "Favourite")
                } else if (deleteArmed) {
                    Text("Release to delete"); Spacer(Modifier.width(8.dp)); Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.onError)
                } else {
                    Text(if (archived) "Restore" else "Archive" + if (inArchiveZone) " · hold to delete" else "")
                    Spacer(Modifier.width(8.dp)); Icon(if (archived) Icons.Filled.Unarchive else Icons.Filled.Archive, null)
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(shown.roundToInt(), 0) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            when {
                                deleteArmed -> onDel()
                                offset <= -thresholdPx -> onArc()
                                offset >= thresholdPx -> onFav()
                            }
                            dragging = false; deleteArmed = false; offset = 0f
                        },
                        onDragCancel = { dragging = false; deleteArmed = false; offset = 0f },
                        onHorizontalDrag = { change, amount -> change.consume(); offset = (offset + amount).coerceIn(-maxPx, maxPx) },
                    )
                },
        ) { content() }
    }
}

private const val HOLD_MS = 800L

@Composable
private fun SyncCard(vm: AppViewModel) {
    val sync by vm.sync.collectAsStateWithLifecycle()
    val devices by vm.client.devices.collectAsStateWithLifecycle()
    val scanning by vm.client.scanning.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<FoundDevice?>(null) }
    val perms = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    var btOff by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) btOff = !vm.client.startScan()
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("MAVO Lumicurve", style = MaterialTheme.typography.titleMedium)
            when (val s = sync) {
                is SyncState.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(s.message)
                }
                SyncState.Idle -> {
                    Text("Wake the scale first. It must be running on battery, not charging.", style = MaterialTheme.typography.bodySmall)
                    if (btOff) Text("Bluetooth is off.", color = MaterialTheme.colorScheme.error)
                    Button(onClick = { launcher.launch(perms) }, enabled = !scanning) { Text(if (scanning) "Scanning…" else "Find scale to sync") }
                    devices.forEach { d ->
                        ListItem(
                            headlineContent = { Text(d.name) },
                            supportingContent = { Text(d.address + if (d.isMavo) " · Lumicurve" else "") },
                            trailingContent = { Text("${d.rssi} dBm") },
                            modifier = Modifier.clickable { vm.client.stopScan(); confirm = d },
                        )
                    }
                }
            }
        }
    }
    confirm?.let { d ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Sync ${d.name}?") },
            text = {
                Text("This downloads the scale's brew log. Reported by other users: the scale then clears that log from its own memory, " +
                    "and Curdle sets the scale's clock. A copy is saved on this phone before anything is processed. " +
                    "Protocol worked out by the community on one firmware version (008.06); not verified by MAVO.\n\n" +
                    "Sync from one phone only, so history isn't split across devices.")
            },
            confirmButton = { TextButton(onClick = { vm.syncFrom(d.address); confirm = null }) { Text("Sync") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun BrewDialog(initial: Brew, bags: List<Bag>, gear: List<Gear>, recipes: List<Recipe>, onSave: (Brew) -> Unit, onShare: ((Brew) -> Unit)?, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var b by remember { mutableStateOf(initial) }
    val manual = b.source == "manual"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (manual && onDelete == null) "Add brew" else "Brew") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!manual) Text("${fmtG(b.yieldG)} g in ${mmssSec(b.seconds)} · ${b.mode}" +
                    if (b.createdAt > 0) " · ${dateStr(b.createdAt)}" else "")
                if (manual) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(if (b.yieldG == 0f) "" else fmtG(b.yieldG), { b = b.copy(yieldG = it.toFloatOrNull() ?: 0f) }, label = { Text("Yield g") },
                            singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        OutlinedTextField(if (b.seconds == 0) "" else b.seconds.toString(), { b = b.copy(seconds = it.toIntOrNull() ?: 0) }, label = { Text("Seconds") },
                            singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                }
                OutlinedTextField(if (b.doseG == 0f) "" else fmtG(b.doseG), { b = b.copy(doseG = it.toFloatOrNull() ?: 0f, doseManual = true) },
                    label = { Text(if (!manual && !b.doseManual) "Dose g (estimated from the log — correct it)" else "Dose g") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Picker("Bag", b.bagId?.let { id -> bags.firstOrNull { it.id == id }?.name?.ifBlank { "Untitled bag" } } ?: "No bag",
                    bags.map { (it.name.ifBlank { "Untitled bag" }) to it.id } + ("No bag" to null), selected = b.bagId,
                    icon = { id -> bags.firstOrNull { it.id == id }?.takeIf { it.startWeightG > 0 }?.let { BagIcon(it.fullness, size = 20.dp) } },
                ) { b = b.copy(bagId = it) }
                Picker("Recipe", b.recipeTitle ?: "No recipe", recipes.map { it.title to it.title } + ("No recipe" to null)) { b = b.copy(recipeTitle = it) }
                OutlinedTextField(b.grind, { b = b.copy(grind = it) }, label = { Text("Grind setting") }, singleLine = true)
                if (gear.isNotEmpty()) {
                    Text("Gear", style = MaterialTheme.typography.labelMedium)
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        gear.filter { GearKind.appliesTo(it.kind, b.mode) || b.gear.any { r -> r.id == it.id } }.forEach { g ->
                            val on = b.gear.any { it.id == g.id }
                            FilterChip(on, { b = b.copy(gear = if (on) b.gear.filterNot { it.id == g.id } else b.gear + GearRef(g.id, g.name, g.kind)) },
                                { Text(g.name.ifBlank { g.kind }) })
                        }
                    }
                }
                Stars(b.rating) { b = b.copy(rating = it) }
                OutlinedTextField(b.notes, { b = b.copy(notes = it) }, label = { Text("Notes") })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(b) }) { Text("Save") } },
        dismissButton = {
            Row {
                onShare?.let { TextButton(onClick = { it(b) }) { Text("Share") } }
                onDelete?.let { TextButton(onClick = it) { Text(if (manual) "Delete" else "Hide") } }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun Picker(label: String, current: String, options: List<Pair<String, String?>>, selected: String? = null,
                   icon: (@Composable (String?) -> Unit)? = null, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) {
            if (icon != null && selected != null) { icon(selected); Spacer(Modifier.width(8.dp)) }
            Text("$label: $current")
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { (name, value) ->
                DropdownMenuItem({ Text(name) }, { onPick(value); open = false },
                    leadingIcon = if (icon != null && value != null) ({ icon(value) }) else null)
            }
        }
    }
}
