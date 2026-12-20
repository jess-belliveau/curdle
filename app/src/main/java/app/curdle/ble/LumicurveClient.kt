package app.curdle.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

data class FoundDevice(val address: String, val name: String, val rssi: Int, val isMavo: Boolean)

/** Raw log text as received. [complete] is false if the transfer stopped early; the text is still worth keeping. */
data class PullResult(val text: String, val total: Long?, val complete: Boolean, val clockSet: Boolean)

class ScaleException(message: String) : Exception(message)

@SuppressLint("MissingPermission") // The UI requests BLUETOOTH_* permissions before calling in.
class LumicurveClient(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val _devices = MutableStateFlow<List<FoundDevice>>(emptyList())
    private val _scanning = MutableStateFlow(false)
    val devices: StateFlow<List<FoundDevice>> = _devices
    val scanning: StateFlow<Boolean> = _scanning
    private val mavoName = Regex("mavo|lumicurve", RegexOption.IGNORE_CASE)

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            val name = r.scanRecord?.deviceName ?: r.device.name ?: return
            val d = FoundDevice(r.device.address, name, r.rssi, mavoName.containsMatchIn(name))
            _devices.value = (_devices.value.filter { it.address != d.address } + d)
                .sortedWith(compareByDescending<FoundDevice> { it.isMavo }.thenByDescending { it.rssi })
        }
        override fun onScanFailed(errorCode: Int) { _scanning.value = false }
    }

    /** Returns false if Bluetooth is off/unavailable. */
    fun startScan(): Boolean {
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return false
        _devices.value = emptyList()
        _scanning.value = true
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCb)
        main.postDelayed({ stopScan() }, 20_000)
        return true
    }

    fun stopScan() {
        if (!_scanning.value) return
        _scanning.value = false
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCb) }
    }

    // ---- Log pull ----
    private sealed interface Ev {
        class Announce(val echo: ByteArray) : Ev
        data object Data : Ev
        data object Done : Ev
        data object Lost : Ev
    }

    private val events = Channel<Ev>(Channel.UNLIMITED)
    private val lock = Any()
    private val chunks = ArrayList<ByteArray>()
    private var total = -1L
    private var received = 0L
    @Volatile private var pending: CompletableDeferred<Int>? = null

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) pending?.complete(0)
            else if (newState == BluetoothProfile.STATE_DISCONNECTED) { pending?.complete(-1); events.trySend(Ev.Lost) }
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { pending?.complete(status) }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { pending?.complete(status) }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { pending?.complete(status) }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { pending?.complete(status) }

        @Deprecated("API < 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION") onNotify(c.uuid, c.value ?: return)
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = onNotify(c.uuid, value)
    }

    private fun onNotify(uuid: UUID, b: ByteArray) {
        if (uuid != LumicurveProtocol.CH_DATA) return
        synchronized(lock) {
            if (total < 0) {
                LumicurveProtocol.parseAnnounce(b)?.let { (len, echo) ->
                    total = len
                    events.trySend(Ev.Announce(echo))
                    if (len == 0L) events.trySend(Ev.Done)
                }
                return
            }
            if (received >= total) return // closing 01 01 03 frame; deliberately not answered
            chunks.add(b.copyOfRange(minOf(2, b.size), b.size)) // 2-byte sequence header
            received += (b.size - 2).coerceAtLeast(0)
            events.trySend(Ev.Data)
            if (received >= total) events.trySend(Ev.Done)
        }
    }

    private suspend fun step(timeoutMs: Long = 10_000, what: String, action: () -> Boolean): Int {
        val d = CompletableDeferred<Int>()
        pending = d
        if (!action()) { pending = null; throw ScaleException("Could not start: $what") }
        val r = withTimeoutOrNull(timeoutMs) { d.await() } ?: throw ScaleException("Timed out: $what")
        pending = null
        return r
    }

    private fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, v: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, v, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        else {
            @Suppress("DEPRECATION") c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION") c.value = v
            @Suppress("DEPRECATION") g.writeCharacteristic(c)
        }

    private suspend fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(c, true)
        val cccd = c.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
            ?: throw ScaleException("Characteristic ${c.uuid} has no notify descriptor")
        val st = step(what = "enable notifications") {
            if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
            else { @Suppress("DEPRECATION") cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; @Suppress("DEPRECATION") g.writeDescriptor(cccd) }
        }
        if (st != 0) throw ScaleException("Enabling notifications failed (status $st)")
    }

    /**
     * Downloads the scale's debug log. The scale clears its log once sent, so the caller must persist
     * the returned text BEFORE doing anything else with it, even if [PullResult.complete] is false.
     * Nothing destructive happens until the log request is written (after connect/discovery succeed).
     */
    suspend fun pull(address: String, onProgress: (String) -> Unit): PullResult {
        stopScan()
        val dev = adapter?.getRemoteDevice(address) ?: throw ScaleException("Bluetooth unavailable")
        synchronized(lock) { chunks.clear(); total = -1; received = 0 }
        while (events.tryReceive().isSuccess) { /* drain */ }
        var gatt: BluetoothGatt? = null
        try {
            onProgress("Connecting…")
            if (step(15_000, "connect") { gatt = dev.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE); true } != 0)
                throw ScaleException("Could not connect. Wake the scale (on battery, not charging) and try again.")
            val g = gatt!!
            runCatching { step(5_000, "MTU") { g.requestMtu(247) } }
            if (step(10_000, "service discovery") { g.discoverServices() } != 0) throw ScaleException("Service discovery failed")
            val svc = g.getService(LumicurveProtocol.SERVICE)
                ?: throw ScaleException("This device has no fff0 service — is it a Lumicurve?")
            val cmd = svc.getCharacteristic(LumicurveProtocol.CH_CMD) ?: throw ScaleException("Missing characteristic fff1")
            val data = svc.getCharacteristic(LumicurveProtocol.CH_DATA) ?: throw ScaleException("Missing characteristic fff2")
            enableNotify(g, cmd)
            enableNotify(g, data)
            step(what = "packet-size query") { write(g, cmd, LumicurveProtocol.QUERY_PACKET_SIZE) }
            delay(400)

            onProgress("Requesting log…")
            step(what = "log request") { write(g, data, LumicurveProtocol.REQUEST_LOG) }
            loop@ while (true) {
                val ev = withTimeoutOrNull(QUIET_MS) { events.receive() } ?: break
                when (ev) {
                    is Ev.Announce -> {
                        runCatching { step(what = "ack") { write(g, data, LumicurveProtocol.ack(ev.echo)) } }
                        onProgress("Receiving log…")
                    }
                    Ev.Data -> synchronized(lock) { onProgress("Receiving ${received / 1024} / ${total / 1024} KB") }
                    Ev.Done, Ev.Lost -> break@loop
                }
            }
            val (text, tot, rec) = synchronized(lock) {
                val all = ByteArray(received.toInt()); var at = 0
                for (c in chunks) { c.copyInto(all, at); at += c.size }
                Triple(String(all, Charsets.UTF_8), total.takeIf { it >= 0 }, received)
            }
            val complete = tot != null && rec == tot
            // After the log, so the log itself stays in one clock. Best effort.
            val clockSet = runCatching { step(what = "set clock") { write(g, cmd, LumicurveProtocol.clockCommand()) } == 0 }.getOrDefault(false)
            return PullResult(text, tot, complete, clockSet)
        } finally {
            gatt?.let { runCatching { it.disconnect() }; runCatching { it.close() } }
            pending = null
        }
    }

    companion object { private const val QUIET_MS = 6000L }
}
