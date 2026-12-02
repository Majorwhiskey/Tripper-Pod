package com.majorwhiskey.huntertripper.ble

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.majorwhiskey.huntertripper.protocol.TripperProtocol
import java.util.TimeZone
import java.util.UUID

object TripperGattSpec {
    const val DEVICE_NAME = "HunterTripper"
    const val TARGET_MTU = 247
    const val WRITE_TIMEOUT_MS = 250L
    const val WRITE_PACING_MS = 20L
    const val CCCD_TIMEOUT_MS = 500L
    const val STATUS_INTERVAL_MS = 10L * 60L * 1000L

    val SERVICE_UUID: UUID = UUID.fromString("5211c17e-1a40-45ab-9bb1-023f349e963f")
    val NAV_CHAR_UUID: UUID = UUID.fromString("993d9a6c-8219-4ced-a1f0-3c0984fd6723")
    val ACK_CHAR_UUID: UUID = UUID.fromString("15f299a0-a841-4116-9dbb-30b57dafe4ef")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}

enum class BleConnectionState {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    CONNECTED
}

data class ActiveNavSnapshot(
    val iconSeq: UByte,
    val distM: UInt,
    val etaMin: UShort,
    val remainingM: UInt,
    val instr: String,
    val bitmap512: ByteArray?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ActiveNavSnapshot) return false
        return iconSeq == other.iconSeq &&
            distM == other.distM &&
            etaMin == other.etaMin &&
            remainingM == other.remainingM &&
            instr == other.instr &&
            bitmap512.contentEquals(other.bitmap512)
    }

    override fun hashCode(): Int {
        var result = iconSeq.hashCode()
        result = 31 * result + distM.hashCode()
        result = 31 * result + etaMin.hashCode()
        result = 31 * result + remainingM.hashCode()
        result = 31 * result + instr.hashCode()
        result = 31 * result + (bitmap512?.contentHashCode() ?: 0)
        return result
    }
}

internal data class NavTextKey(
    val iconSeq: UByte,
    val distM: UInt,
    val etaMin: UShort,
    val remainingM: UInt,
    val instr: String
)

internal class NavSyncTracker {
    private var iconSeq = 0
    private var lastBitmapSha256: String? = null
    private var lastSentNavKey: NavTextKey? = null
    private var activeNav: ActiveNavSnapshot? = null

    fun prepareUpdate(
        distM: UInt,
        etaMin: UShort,
        remainingM: UInt,
        instr: String,
        bitmap512: ByteArray?,
        isConnected: Boolean
    ): Pair<UByte, List<Pair<String, ByteArray>>> {
        var iconChanged = false
        if (bitmap512 != null && bitmap512.size == TripperProtocol.ICON_BITMAP_BYTES) {
            val hash = TripperProtocol.sha256Hex(bitmap512)
            if (hash != lastBitmapSha256) {
                iconSeq = (iconSeq + 1) and 0xFF
                lastBitmapSha256 = hash
                iconChanged = true
            }
        }
        val isNoData = instr.isEmpty() && distM == TripperProtocol.UNKNOWN_DIST_M && bitmap512 == null
        val seqByte = if (isNoData) 0u.toUByte() else iconSeq.toUByte()
        val newKey = NavTextKey(seqByte, distM, etaMin, remainingM, instr)
        activeNav = ActiveNavSnapshot(seqByte, distM, etaMin, remainingM, instr, bitmap512?.copyOf())

        if (!isConnected) return seqByte to emptyList()
        val packets = mutableListOf<Pair<String, ByteArray>>()
        if (newKey != lastSentNavKey) {
            lastSentNavKey = newKey
            packets += "NAV_TEXT" to TripperProtocol.encodeNavText(
                seqByte, distM, etaMin, remainingM, instr
            )
        }
        if (iconChanged && bitmap512 != null) {
            TripperProtocol.encodeNavIconChunks(seqByte, bitmap512).forEachIndexed { idx, chunk ->
                packets += "NAV_ICON[$idx]" to chunk
            }
        }
        return seqByte to packets
    }

    fun prepareInitialSync(): List<Pair<String, ByteArray>> {
        val current = activeNav ?: return emptyList()
        lastSentNavKey = NavTextKey(
            current.iconSeq, current.distM, current.etaMin, current.remainingM, current.instr
        )
        val packets = mutableListOf<Pair<String, ByteArray>>()
        packets += "SYNC NAV_TEXT" to TripperProtocol.encodeNavText(
            current.iconSeq, current.distM, current.etaMin, current.remainingM, current.instr
        )
        current.bitmap512?.let { bmp ->
            TripperProtocol.encodeNavIconChunks(current.iconSeq, bmp).forEachIndexed { idx, chunk ->
                packets += "SYNC NAV_ICON[$idx]" to chunk
            }
        }
        return packets
    }

    fun clear() {
        activeNav = null
        lastSentNavKey = null
        lastBitmapSha256 = null
    }
}

internal object StatusPacketFactory {
    fun buildCurrentStatus(context: Context): ByteArray {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pctRaw = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val battPct = if (pctRaw in 0..100) pctRaw.toUByte() else TripperProtocol.UNKNOWN_BATT_PCT

        val nowMs = System.currentTimeMillis()
        val unixSec = (nowMs / 1000L).let {
            if (it > 0L) it.toUInt() else TripperProtocol.UNKNOWN_UNIX_TIME
        }
        val offsetMin = (TimeZone.getDefault().getOffset(nowMs) / 60_000).toShort()
        return TripperProtocol.encodeStatus(battPct, unixSec, offsetMin)
    }
}

internal object BlePermissions {
    fun hasScan(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_SCAN
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    fun hasConnect(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }
}
