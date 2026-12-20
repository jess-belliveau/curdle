package app.curdle.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.curdle.AppViewModel
import app.curdle.data.Recipe
import app.curdle.data.RecipeShare
import app.curdle.data.Step
import java.util.UUID

@Composable
fun RecipesScreen(vm: AppViewModel, modifier: Modifier) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var open by remember { mutableStateOf<Recipe?>(null) }
    var editing by remember { mutableStateOf<Recipe?>(null) }

    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 160.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(recipes, key = { it.id }) { r ->
                Card(Modifier.fillMaxWidth().clickable { open = r }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(r.title, style = MaterialTheme.typography.titleMedium)
                        Text("${r.method} · ${r.doseG.toInt()} g : ${r.waterG} g" + if (r.author.isNotBlank()) " · ${r.author}" else "",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomEnd).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.End) {
            SmallFloatingActionButton(onClick = { vm.importRecipe(clipboard.getText()?.text.orEmpty()) }) { Icon(Icons.Filled.ContentPaste, "Import from clipboard") }
            FloatingActionButton(onClick = {
                editing = Recipe(UUID.randomUUID().toString(), "", doseG = 15f, waterG = 250, steps = listOf(Step("Pour", 250, 0)))
            }) { Icon(Icons.Filled.Add, "New recipe") }
        }
    }

    open?.let { r ->
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(r.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${r.method} · ${r.doseG.toInt()} g coffee · ${r.waterG} g water · ${r.tempC}°C")
                    if (r.grind.isNotBlank()) Text("Grind: ${r.grind}")
                    r.steps.forEach { Text("${mmssSec(it.startSec)}  ${it.label} → ${it.waterG} g") }
                    PlanChart(r.steps)
                    if (r.notes.isNotBlank()) Text(r.notes, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, r.title); putExtra(Intent.EXTRA_TEXT, RecipeShare.toText(r))
                    }, "Share recipe"))
                }) { Text("Share") }
            },
            dismissButton = {
                Row {
                    if (!r.builtIn) {
                        TextButton(onClick = { editing = r; open = null }) { Text("Edit") }
                        TextButton(onClick = { vm.deleteRecipe(r.id); open = null }) { Text("Delete") }
                    }
                    TextButton(onClick = { open = null }) { Text("Close") }
                }
            },
        )
    }
    editing?.let { r -> RecipeEditor(r, onSave = { vm.saveRecipe(it); editing = null }, onDismiss = { editing = null }) }
}

@Composable
private fun RecipeEditor(initial: Recipe, onSave: (Recipe) -> Unit, onDismiss: () -> Unit) {
    var r by remember { mutableStateOf(initial) }
    // Steps are edited as lines: "start-seconds, label, cumulative-grams"
    var stepsText by remember { mutableStateOf(initial.steps.joinToString("\n") { "${it.startSec}, ${it.label}, ${it.waterG}" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.title.isBlank()) "New recipe" else "Edit recipe") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(r.title, { r = r.copy(title = it) }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(r.author, { r = r.copy(author = it) }, label = { Text("Author") }, singleLine = true)
                OutlinedTextField(r.method, { r = r.copy(method = it) }, label = { Text("Method") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(r.doseG.toString().removeSuffix(".0"), { r = r.copy(doseG = it.toFloatOrNull() ?: 0f) }, label = { Text("Dose g") },
                        singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(r.waterG.toString(), { r = r.copy(waterG = it.toIntOrNull() ?: 0) }, label = { Text("Water g") },
                        singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                OutlinedTextField(r.tempC.toString(), { r = r.copy(tempC = it.toIntOrNull() ?: 0) }, label = { Text("Temp °C") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(r.grind, { r = r.copy(grind = it) }, label = { Text("Grind") }, singleLine = true)
                OutlinedTextField(stepsText, { stepsText = it }, label = { Text("Steps: start sec, label, total g") }, minLines = 3)
                OutlinedTextField(r.notes, { r = r.copy(notes = it) }, label = { Text("Notes") })
            }
        },
        confirmButton = {
            TextButton(enabled = r.title.isNotBlank(), onClick = {
                val steps = stepsText.lines().mapNotNull { line ->
                    val p = line.split(",").map { it.trim() }
                    if (p.size >= 3) Step(p[1], p[2].toIntOrNull() ?: return@mapNotNull null, p[0].toIntOrNull() ?: return@mapNotNull null) else null
                }
                onSave(r.copy(steps = steps))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
