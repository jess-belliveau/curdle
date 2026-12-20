package app.curdle.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.curdle.AppViewModel
import app.curdle.data.Gear
import app.curdle.data.GearKind
import java.util.UUID

@Composable
fun GearScreen(vm: AppViewModel, modifier: Modifier) {
    val data by vm.data.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Gear?>(null) }

    Box(modifier.fillMaxSize()) {
        if (data.gear.isEmpty()) Empty("No gear yet. Tap + to add an espresso machine, grinder, brewer or tool.")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (data.gear.isNotEmpty()) item {
                Text("Gear marked as default is added to new brews, and shows on the share card.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(data.gear.sortedWith(compareBy({ GearKind.all.indexOf(it.kind) }, { it.name.lowercase() })), key = { it.id }) { g ->
                Card(Modifier.fillMaxWidth().clickable { editing = g }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(g.name.ifBlank { g.kind }, style = MaterialTheme.typography.titleMedium)
                            Text(g.kind, style = MaterialTheme.typography.bodySmall)
                            if (g.notes.isNotBlank()) Text(g.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                        if (g.isDefault) AssistChip(onClick = { editing = g }, label = { Text("Default") },
                            leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.size(16.dp)) })
                    }
                }
            }
        }
        FloatingActionButton(onClick = { editing = Gear(UUID.randomUUID().toString(), "") }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Filled.Add, "Add gear")
        }
    }
    editing?.let { g ->
        val exists = data.gear.any { it.id == g.id }
        GearDialog(g, exists, onSave = { vm.saveGear(it); editing = null }, onDelete = { vm.deleteGear(g.id); editing = null }, onDismiss = { editing = null })
    }
}

@Composable
private fun GearDialog(initial: Gear, exists: Boolean, onSave: (Gear) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var g by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exists) "Gear details" else "Add gear") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(g.name, { g = g.copy(name = it) }, label = { Text("Name (e.g. Niche Zero)") }, singleLine = true)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GearKind.all.forEach { k -> FilterChip(g.kind == k, { g = g.copy(kind = k) }, { Text(k) }) }
                }
                OutlinedTextField(g.notes, { g = g.copy(notes = it) }, label = { Text("Notes") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Use by default on new brews", Modifier.weight(1f))
                    Switch(g.isDefault, { g = g.copy(isDefault = it) })
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(g) }, enabled = g.name.isNotBlank()) { Text("Save") } },
        dismissButton = { Row { if (exists) TextButton(onClick = onDelete) { Text("Delete") }; TextButton(onClick = onDismiss) { Text("Cancel") } } },
    )
}
