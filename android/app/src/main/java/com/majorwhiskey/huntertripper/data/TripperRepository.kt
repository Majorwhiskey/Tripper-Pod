package com.majorwhiskey.huntertripper.data

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.majorwhiskey.huntertripper.ble.BleConnectionState
import com.majorwhiskey.huntertripper.ble.TripperBleManager
import com.majorwhiskey.huntertripper.parser.NavMode
import com.majorwhiskey.huntertripper.parser.ParsedMapsNav
import com.majorwhiskey.huntertripper.protocol.TripperProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class LiveNavSnapshot(
    val mode: NavMode = NavMode.IDLE,
    val iconSeq: UByte = 0u,
    val distM: UInt = TripperProtocol.UNKNOWN_DIST_M,
    val etaMin: UShort = TripperProtocol.UNKNOWN_ETA_MIN,
    val remainingM: UInt = TripperProtocol.UNKNOWN_REMAINING_M,
    val instr: String = "",
    val iconBitmap512: ByteArray? = null,
    val rawTitle: String = "",
    val rawText: String = "",
    val rawSubText: String = ""
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LiveNavSnapshot) return false
        return mode == other.mode &&
            iconSeq == other.iconSeq &&
            distM == other.distM &&
            etaMin == other.etaMin &&
            remainingM == other.remainingM &&
            instr == other.instr &&
            iconBitmap512.contentEquals(other.iconBitmap512) &&
            rawTitle == other.rawTitle &&
            rawText == other.rawText &&
            rawSubText == other.rawSubText
    }

    override fun hashCode(): Int {
        var result = mode.hashCode()
        result = 31 * result + iconSeq.hashCode()
        result = 31 * result + distM.hashCode()
        result = 31 * result + etaMin.hashCode()
        result = 31 * result + remainingM.hashCode()
        result = 31 * result + instr.hashCode()
        result = 31 * result + (iconBitmap512?.contentHashCode() ?: 0)
        result = 31 * result + rawTitle.hashCode()
        result = 31 * result + rawText.hashCode()
        result = 31 * result + rawSubText.hashCode()
        return result
    }
}

/**
 * Process-wide StateFlow hub shared between BLE manager, foreground service,
 * Maps notification listener, and Compose UI.
 */
object TripperRepository {
    private const val MAX_LOG_LINES = 400
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private val logLock = Any()

    private val _bleState = MutableStateFlow(BleConnectionState.DISCONNECTED)
    val bleState: StateFlow<BleConnectionState> = _bleState.asStateFlow()

    private val _negotiatedMtu = MutableStateFlow(23)
    val negotiatedMtu: StateFlow<Int> = _negotiatedMtu.asStateFlow()

    private val _listenerEnabled = MutableStateFlow(false)
    val listenerEnabled: StateFlow<Boolean> = _listenerEnabled.asStateFlow()

    private val _liveNavState = MutableStateFlow(LiveNavSnapshot())
    val liveNavState: StateFlow<LiveNavSnapshot> = _liveNavState.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    fun updateBleState(state: BleConnectionState) {
        _bleState.value = state
    }

    fun updateMtu(mtu: Int) {
        _negotiatedMtu.value = mtu
    }

    fun setListenerEnabled(enabled: Boolean) {
        _listenerEnabled.value = enabled
    }

    fun refreshListenerStatus(context: Context): Boolean {
        val enabled = try {
            NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        } catch (_: Exception) {
            false
        }
        _listenerEnabled.value = enabled
        return enabled
    }

    fun handleMapsUpdate(
        context: Context,
        parsed: ParsedMapsNav,
        bitmap512: ByteArray?,
        rawTitle: String,
        rawText: String,
        rawSubText: String
    ) {
        val effectiveBitmap = if (parsed.mode == NavMode.NO_DATA) null else bitmap512
        val ble = TripperBleManager.getInstance(context)
        val seq = ble.updateNavigation(
            distM = parsed.distM,
            etaMin = parsed.etaMin,
            remainingM = parsed.remainingM,
            instr = parsed.instr,
            bitmap512 = effectiveBitmap
        )
        _liveNavState.value = LiveNavSnapshot(
            mode = parsed.mode,
            iconSeq = if (parsed.mode == NavMode.NO_DATA) 0u else seq,
            distM = parsed.distM,
            etaMin = parsed.etaMin,
            remainingM = parsed.remainingM,
            instr = parsed.instr,
            iconBitmap512 = effectiveBitmap?.copyOf(),
            rawTitle = rawTitle,
            rawText = rawText,
            rawSubText = rawSubText
        )
    }

    fun handleMapsEnded(context: Context) {
        TripperBleManager.getInstance(context).sendNavEnd()
        _liveNavState.value = LiveNavSnapshot(mode = NavMode.IDLE)
        appendLog("MAPS", "Navigation ended -> NAV_END")
    }

    fun setPreviewFromVector(snapshot: LiveNavSnapshot) {
        _liveNavState.value = snapshot
    }

    fun appendLog(tag: String, message: String) {
        val ts = LocalTime.now().format(TIME_FMT)
        val line = "$ts [$tag] $message"
        synchronized(logLock) {
            val updated = (_logs.value + line).let { list ->
                if (list.size > MAX_LOG_LINES) list.takeLast(MAX_LOG_LINES) else list
            }
            _logs.value = updated
        }
    }

    fun clearLogs() {
        synchronized(logLock) {
            _logs.value = emptyList()
        }
    }
}
