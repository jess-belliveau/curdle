package app.curdle.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.curdle.AppViewModel
import app.curdle.BuildConfig
import app.curdle.ble.LumicurveLog
import app.curdle.data.PullMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private data class LogTarget(val pull: PullMeta, val focusLine: Int? = null)

@Composable
fun DebugScreen(vm: AppViewModel, modifier: Modifier) {
    val data by vm.data.collectAsStateWithLifecycle()
    var viewing by remember { mutableStateOf<LogTarget?>(null) }
    viewing?.let { t -> LogViewer(vm, t, modifier) { viewing = null }; return }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // The system file picker: Google Drive, Downloads, or any other storage provider on the phone.
    val saveAll = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch { saveTo(vm, ctx, uri, "logs") { vm.exportAllLogs(it) } }
    }

    val scaleBrews = data.brews.filter { it.source == "scale" }.sortedWith(compareByDescending<app.curdle.data.Brew> { it.sortKey }.thenByDescending { it.seq })
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Debug", style = MaterialTheme.typography.titleMedium)
                    Text("Curdle ${BuildConfig.VERSION_NAME} · debug build", style = MaterialTheme.typography.bodySmall)
                    Text("${data.pulls.size} raw log${if (data.pulls.size == 1) "" else "s"}, ${data.pulls.sumOf { it.bytes } / 1024} KB · " +
                        "${scaleBrews.size} scale brews (${scaleBrews.count { it.hidden }} hidden, ${scaleBrews.count { it.archived }} archived) · " +
                        "${data.brews.count { it.source == "manual" }} manual · data file ${vm.dataFileBytes() / 1024} KB",
                        style = MaterialTheme.typography.bodySmall)
                    if (data.pulls.isNotEmpty()) OutlinedButton(onClick = { saveAll.launch("curdle-logs-${fileStamp()}.zip") }, Modifier.padding(top = 8.dp)) {
                        Icon(Icons.Filled.SaveAlt, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Save all logs (.zip)…")
                    }
                }
            }
        }
        item { Text("Raw logs (as received from the scale)", style = MaterialTheme.typography.titleSmall) }
        if (data.pulls.isEmpty()) item { Text("None yet. Sync from the Brews tab.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(data.pulls.sortedByDescending { it.time }, key = { it.id }) { p ->
            Card(Modifier.fillMaxWidth().clickable { viewing = LogTarget(p) }) {
                Column(Modifier.padding(12.dp)) {
                    Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(Date(p.time)))
                    Text("${p.bytes} bytes · ${if (p.complete) "complete" else "INCOMPLETE transfer"} · id ${p.id}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)); Text("Parsed brews (tap to see the source log lines)", style = MaterialTheme.typography.titleSmall) }
        items(scaleBrews, key = { "d-" + it.id }) { b ->
            val pullId = b.key.substringBefore(':'); val line = b.key.substringAfter(':').toIntOrNull()
            val pull = data.pulls.firstOrNull { it.id == pullId }
            Card(Modifier.fillMaxWidth().clickable(enabled = pull != null && line != null) { viewing = LogTarget(pull!!, line) }) {
                Column(Modifier.padding(12.dp)) {
                    Text("${b.mode} · dose ${fmtG(b.doseG)} g${if (b.doseManual) " (manual)" else " (inferred)"} · yield ${fmtG(b.yieldG)} g · ${b.seconds}s",
                        style = MaterialTheme.typography.bodyMedium)
                    Text("key ${b.key} · seq ${b.seq} · createdAt ${if (b.createdAt > 0) dateStr(b.createdAt) else "UNSET"}" +
                        " · sortKey ${b.sortKey}" + (if (b.hidden) " · HIDDEN" else "") + (if (b.archived) " · archived" else "") +
                        (if (b.favorite) " · fav" else "") + (if (b.flag.isNotBlank()) " · flag: ${b.flag}" else ""),
                        fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                }
            }
        }
    }
}

private val TAGS = listOf("[SW]", "[MP]", "[SYS]", "[RTC]", "restart=", "lock=", "weight num")

@Composable
private fun LogViewer(vm: AppViewModel, target: LogTarget, modifier: Modifier, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val saveOne = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch { saveTo(vm, ctx, uri, "log") { vm.exportLog(target.pull, it) } }
    }
    val lines by produceState<List<String>?>(null, target.pull.id) { value = withContext(Dispatchers.IO) { vm.logText(target.pull).split("\n") } }
    var query by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf<String?>(null) }
    var windowOnly by remember { mutableStateOf(target.focusLine != null) }
    val all = lines

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("Log ${target.pull.id}", style = MaterialTheme.typography.titleSmall)
                Text("${target.pull.bytes} bytes" + (all?.let { " · ${it.size} lines" } ?: " · loading…"), style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = {
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", vm.logFile(target.pull))
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "Share raw log"))
            }) { Icon(Icons.Filled.Share, "Share raw log") }
            IconButton(onClick = { saveOne.launch("curdle-log-${target.pull.id}.log") }) { Icon(Icons.Filled.SaveAlt, "Save raw log to…") }
        }
        if (all == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Column }

        val focus = target.focusLine?.takeIf { it in all.indices }
        // Brew detail: the lines between the previous brew's end and this one, and the weight readings within.
        if (focus != null) {
            val start = LumicurveLog.windowStart(all, focus)
            val samples = remember(all, focus) { LumicurveLog.samples(all, start, focus) }
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Brew at line $focus · lines $start–$focus (${focus - start + 1})", style = MaterialTheme.typography.titleSmall)
                    Text("${samples.count { !it.settled }} live (restart=) + ${samples.count { it.settled }} settled (lock=) weight readings" +
                        (samples.takeIf { it.size > 1 }?.let { " over ${it.last().tSec.toInt()}s" } ?: ""), style = MaterialTheme.typography.bodySmall)
                    if (samples.size > 1) SampleChart(samples) else Text("Not enough readings to draw a curve.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        OutlinedTextField(query, { query = it }, label = { Text("Filter lines (text)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (focus != null) FilterChip(windowOnly, { windowOnly = !windowOnly }, label = { Text("This brew only") })
            TAGS.forEach { t -> FilterChip(tag == t, { tag = if (tag == t) null else t }, label = { Text(t) }) }
        }

        val shown = remember(all, query, tag, windowOnly, focus) {
            val range = if (windowOnly && focus != null) LumicurveLog.windowStart(all, focus)..focus else all.indices
            range.filter { i -> (tag == null || all[i].contains(tag!!)) && (query.isBlank() || all[i].contains(query, ignoreCase = true)) }
        }
        Text("${shown.size} line${if (shown.size == 1) "" else "s"} shown", style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        val listState = rememberLazyListState()
        LaunchedEffect(focus, windowOnly) { if (focus != null && !windowOnly) shown.indexOf(focus).takeIf { it >= 0 }?.let { listState.scrollToItem(it) } }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), state = listState) {
            itemsIndexed(shown, key = { _, i -> i }) { _, i ->
                Text("%5d  %s".format(i, all[i]), fontFamily = FontFamily.Monospace, fontSize = 11.sp, softWrap = false,
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .background(if (i == focus) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent))
            }
        }
    }
}

private fun fileStamp(): String = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.ROOT).format(Date())

/** Writes to a document the user picked in the system file picker, then reports how it went. */
private suspend fun saveTo(vm: AppViewModel, ctx: android.content.Context, uri: Uri, what: String, write: (java.io.OutputStream) -> Unit) {
    val ok = withContext(Dispatchers.IO) {
        // New documents are empty; "wt" also truncates on overwrite, but not every provider supports it.
        val out = runCatching { ctx.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: runCatching { ctx.contentResolver.openOutputStream(uri, "w") }.getOrNull()
        out?.use { runCatching { write(it) }.isSuccess } ?: false
    }
    vm.say(if (ok) "Saved $what" else "Couldn't save the $what")
}
