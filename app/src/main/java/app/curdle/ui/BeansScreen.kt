package app.curdle.ui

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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.curdle.AppViewModel
import app.curdle.data.Bag
import app.curdle.scan.BagScanner
import java.util.UUID

@Composable
fun BeansScreen(vm: AppViewModel, modifier: Modifier) {
    val data by vm.data.collectAsStateWithLifecycle()
    var scanning by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Bag?>(null) }

    if (scanning) {
        BagScanner(
            modifier = modifier,
            onResult = { bag -> scanning = false; editing = bag },
            onCancel = { scanning = false },
        )
        return
    }
    Box(modifier.fillMaxSize()) {
        if (data.bags.isEmpty()) Empty("No beans yet. Tap the camera to scan a bag, or + to add one by hand.")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 160.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(data.bags, key = { it.id }) { b ->
                Card(Modifier.fillMaxWidth().clickable { editing = b }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(b.name.ifBlank { "Untitled bag" }, style = MaterialTheme.typography.titleMedium)
                        Text(listOf(b.roaster, b.origin, b.process, b.roast).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall)
                        if (b.variety.isNotBlank()) Text(b.variety, style = MaterialTheme.typography.bodySmall)
                        if (b.weightG > 0) Text("${b.weightG} g left", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Column(Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.End) {
            SmallFloatingActionButton(onClick = { editing = Bag(UUID.randomUUID().toString(), "") }) { Icon(Icons.Filled.Add, "Add bag") }
            FloatingActionButton(onClick = { scanning = true }) { Icon(Icons.Filled.CameraAlt, "Scan bag") }
        }
    }
    editing?.let { b -> BagDialog(b, onSave = { vm.saveBag(it); editing = null }, onDelete = { vm.deleteBag(b.id); editing = null }, onDismiss = { editing = null }) }
}

@Composable
private fun BagDialog(initial: Bag, onSave: (Bag) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var b by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bag details") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(b.name, { b = b.copy(name = it) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(b.roaster, { b = b.copy(roaster = it) }, label = { Text("Roaster") }, singleLine = true)
                OutlinedTextField(b.origin, { b = b.copy(origin = it) }, label = { Text("Origin") }, singleLine = true)
                OutlinedTextField(b.process, { b = b.copy(process = it) }, label = { Text("Process") }, singleLine = true)
                OutlinedTextField(b.variety, { b = b.copy(variety = it) }, label = { Text("Variety") }, singleLine = true)
                OutlinedTextField(b.roast, { b = b.copy(roast = it) }, label = { Text("Roast") }, singleLine = true)
                OutlinedTextField(if (b.weightG == 0) "" else b.weightG.toString(), { b = b.copy(weightG = it.toIntOrNull() ?: 0) },
                    label = { Text("Weight left (g)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(b.notes, { b = b.copy(notes = it) }, label = { Text("Tasting notes") })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(b) }) { Text("Save") } },
        dismissButton = { Row { TextButton(onClick = onDelete) { Text("Delete") }; TextButton(onClick = onDismiss) { Text("Cancel") } } },
    )
}
