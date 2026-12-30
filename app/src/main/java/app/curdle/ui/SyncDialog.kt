package app.curdle.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.curdle.AppViewModel
import app.curdle.SyncState
import app.curdle.ble.FoundDevice

private val SCAN_PERMS = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

/** Sync flow opened from the top bar: scans straight away, pick the scale, confirm, then shows progress. */
@Composable
fun SyncDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val sync by vm.sync.collectAsStateWithLifecycle()
    val devices by vm.client.devices.collectAsStateWithLifecycle()
    val scanning by vm.client.scanning.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<FoundDevice?>(null) }
    var btOff by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        denied = !r.values.all { it }
        if (!denied) btOff = !vm.client.startScan()
    }
    // Start looking as soon as the dialog opens, unless a sync is already running.
    LaunchedEffect(Unit) { if (sync == SyncState.Idle) launcher.launch(SCAN_PERMS) }
    DisposableEffect(Unit) { onDispose { vm.client.stopScan() } }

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
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sync MAVO Lumicurve") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (val s = sync) {
                    is SyncState.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(s.message)
                    }
                    SyncState.Idle -> {
                        Text("Wake the scale first. It must be running on battery, not charging.", style = MaterialTheme.typography.bodySmall)
                        if (denied) Text("Curdle needs Bluetooth permission to find the scale.", color = MaterialTheme.colorScheme.error)
                        if (btOff) Text("Bluetooth is off.", color = MaterialTheme.colorScheme.error)
                        if (scanning) Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp))
                            Text("Looking for scales…", style = MaterialTheme.typography.bodySmall)
                        }
                        else OutlinedButton(onClick = { launcher.launch(SCAN_PERMS) }) { Text(if (devices.isEmpty()) "Scan again" else "Rescan") }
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
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (sync is SyncState.Working) "Hide" else "Close") } },
    )
}
