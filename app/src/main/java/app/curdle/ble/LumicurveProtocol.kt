package app.curdle.ble

import java.util.TimeZone
import java.util.UUID

/**
 * MAVO Lumicurve (Lefu CK850 module, firmware 008.06) log-sync protocol.
 *
 * Not an official spec: worked out by observation by the community. Sources, both MIT/public:
 *  - https://github.com/mghdevfun/mavo-brew-data  (MIT, (c) mghdevfun) - original protocol + log format
 *  - https://github.com/graphefruit/Beanconqueror/issues/1198 - protocol write-up
 * Only tested by others on one scale/firmware. Treat as unverified on yours.
 *
 * The scale does NOT stream live weight over Bluetooth.
 */
object LumicurveProtocol {
    private fun uuid16(s: String) = UUID.fromString("0000$s-0000-1000-8000-00805f9b34fb")
    val SERVICE: UUID = uuid16("fff0")
    /** Write/notify: packet-size query and clock. */
    val CH_CMD: UUID = uuid16("fff1")
    /** Write/notify: log request, announce, ack and log data. */
    val CH_DATA: UUID = uuid16("fff2")

    /** Asks the scale for its packet size. Sent on [CH_CMD] before the log request. */
    val QUERY_PACKET_SIZE = byteArrayOf(0x02, 0x00)
    /** Requests the debug log. Sent on [CH_DATA]. The scale then clears its copy (per community reports). */
    val REQUEST_LOG = byteArrayOf(0x01, 0x01, 0x01)

    /** The scale announces: 01 09 01 + length (u32 LE) + 4 more bytes. Returns (length, the 8 bytes to echo). */
    fun parseAnnounce(b: ByteArray): Pair<Long, ByteArray>? {
        if (b.size < 11 || b[0].toInt() != 0x01 || b[2].toInt() != 0x01) return null
        val len = (b[3].toLong() and 0xFF) or ((b[4].toLong() and 0xFF) shl 8) or
            ((b[5].toLong() and 0xFF) shl 16) or ((b[6].toLong() and 0xFF) shl 24)
        return len to b.copyOfRange(3, 11)
    }

    /** Acknowledges the announce by echoing its 8 bytes: 01 09 02 + echo. */
    fun ack(echo: ByteArray) = byteArrayOf(0x01, 0x09, 0x02) + echo

    /** 04 06 <unix secs LE> <UTC offset hours, top bit = negative> 01 (24 h). Sent on [CH_CMD] after the log. */
    fun clockCommand(nowMs: Long = System.currentTimeMillis(), tz: TimeZone = TimeZone.getDefault()): ByteArray {
        val offsetMin = tz.getOffset(nowMs) / 60000
        val hours = offsetMin / 60
        val secs = nowMs / 1000 + (offsetMin - hours * 60) * 60L
        val b = ByteArray(8)
        b[0] = 0x04; b[1] = 0x06
        for (i in 0..3) b[2 + i] = ((secs shr (8 * i)) and 0xFF).toByte()
        b[6] = ((if (hours < 0) 0x80 else 0) or kotlin.math.abs(hours)).toByte()
        b[7] = 0x01
        return b
    }
}
