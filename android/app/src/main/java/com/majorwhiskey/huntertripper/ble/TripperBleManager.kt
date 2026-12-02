package com.majorwhiskey.huntertripper.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.util.Log
import com.majorwhiskey.huntertripper.data.TripperRepository
import com.majorwhiskey.huntertripper.protocol.TripperProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Native Android BLE GATT client for HunterTripper with autoConnect ignition recovery,
 * initial state sync, deduplication, and 10-minute STATUS heartbeat.
 */
@SuppressLint("MissingPermission")
class TripperBleManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _connectionState = MutableStateFlow(BleConnectionState.DISCONNECTED)
    val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _negotiatedMtu = MutableStateFlow(23)
    val negotiatedMtu: StateFlow<Int> = _negotiatedMtu.asStateFlow()

    private val _deviceAddress = MutableStateFlow<String?>(null)
    val deviceAddress: StateFlow<String?> = _deviceAddress.asStateFlow()

    private val stateLock = Any()
    private val navSyncTracker = NavSyncTracker()
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var navChar: BluetoothGattCharacteristic? = null
    private var manualDisconnect = false
    private var statusTickerJob: Job? = null

    private val packetWriter = BlePacketWriter(
        appContext = appContext,
        scope = scope,
        targetProvider = { synchronized(stateLock) { gatt to navChar } },
        onLog = ::emitLog
    )

    fun startScan() {
        if (!BlePermissions.hasScan(appContext)) {
            emitLog("BLE scan skipped: missing scan permission")
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            emitLog("BLE scan skipped: Bluetooth adapter unavailable or disabled")
            return
        }
        val currentState = _connectionState.value
        if (currentState == BleConnectionState.SCANNING || currentState == BleConnectionState.CONNECTED) {
            return
        }
        val leScanner = adapter.bluetoothLeScanner ?: run {
            emitLog("BLE scanner unavailable")
            return
        }
        manualDisconnect = false
        scanner = leScanner
        setConnectionState(BleConnectionState.SCANNING)

        val filters = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(TripperGattSpec.SERVICE_UUID)).build(),
            ScanFilter.Builder().setDeviceName(TripperGattSpec.DEVICE_NAME).build()
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        leScanner.startScan(filters, settings, scanCallback)
        emitLog("BLE scanning for ${TripperGattSpec.DEVICE_NAME}")
    }

    fun disconnect() {
        manualDisconnect = true
        stopScanInternal()
        statusTickerJob?.cancel()
        statusTickerJob = null
        synchronized(stateLock) {
            navChar = null
            gatt?.let {
                try {
                    it.disconnect()
                } catch (_: Exception) {
                }
                try {
                    it.close()
                } catch (_: Exception) {
                }
            }
            gatt = null
        }
        packetWriter.drainAndCancelPending()
        setNegotiatedMtu(23)
        _deviceAddress.value = null
        setConnectionState(BleConnectionState.DISCONNECTED)
        emitLog("BLE disconnected")
    }

    fun sendStatusNow() {
        val pkt = StatusPacketFactory.buildCurrentStatus(appContext)
        if (_connectionState.value != BleConnectionState.CONNECTED) {
            emitLog("STATUS deferred (not connected): ${TripperProtocol.toUpperHex(pkt)}")
            return
        }
        enqueuePacket(pkt, "STATUS")
    }

    fun updateNavigation(
        distM: UInt,
        etaMin: UShort,
        remainingM: UInt,
        instr: String,
        bitmap512: ByteArray?
    ): UByte {
        val (seqByte, packets) = synchronized(stateLock) {
            navSyncTracker.prepareUpdate(
                distM = distM,
                etaMin = etaMin,
                remainingM = remainingM,
                instr = instr,
                bitmap512 = bitmap512,
                isConnected = _connectionState.value == BleConnectionState.CONNECTED
            )
        }
        for ((tag, pkt) in packets) {
            enqueuePacket(pkt, tag)
        }
        return seqByte
    }

    fun sendNavEnd() {
        synchronized(stateLock) { navSyncTracker.clear() }
        if (_connectionState.value == BleConnectionState.CONNECTED) {
            enqueuePacket(TripperProtocol.encodeNavEnd(), "NAV_END")
        }
    }

    fun sendRawPackets(packets: List<ByteArray>, label: String) {
        if (_connectionState.value != BleConnectionState.CONNECTED) {
            emitLog("$label skipped: BLE not connected")
            return
        }
        packets.forEachIndexed { idx, pkt ->
            val tag = if (packets.size == 1) label else "$label[$idx]"
            enqueuePacket(pkt, tag)
        }
    }

    private fun connectToDevice(device: BluetoothDevice) {
        if (!BlePermissions.hasConnect(appContext)) {
            emitLog("BLE connect skipped: missing BLUETOOTH_CONNECT")
            setConnectionState(BleConnectionState.DISCONNECTED)
            return
        }
        stopScanInternal()
        synchronized(stateLock) {
            gatt?.close()
            navChar = null
            _deviceAddress.value = device.address
            setConnectionState(BleConnectionState.CONNECTING)
            emitLog("Connecting (autoConnect=true) to ${device.address}")
            gatt = device.connectGatt(appContext, true, gattCallback, BluetoothDevice.TRANSPORT_LE)
        }
    }

    private fun stopScanInternal() {
        val activeScanner = scanner ?: return
        scanner = null
        if (!BlePermissions.hasScan(appContext)) return
        try {
            activeScanner.stopScan(scanCallback)
        } catch (_: Exception) {
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            if (_connectionState.value != BleConnectionState.SCANNING) return
            emitLog("Found ${device.name ?: TripperGattSpec.DEVICE_NAME} (${device.address})")
            connectToDevice(device)
        }

        override fun onScanFailed(errorCode: Int) {
            emitLog("BLE scan failed: error=$errorCode")
            setConnectionState(BleConnectionState.DISCONNECTED)
        }
    }

    private val gattCallback = TripperGattCallback(
        appContext = appContext,
        packetWriter = packetWriter,
        onMtuNegotiated = { mtu -> setNegotiatedMtu(mtu) },
        onServicesReady = { activeGatt, nav, ack ->
            synchronized(stateLock) { navChar = nav }
            scope.launch {
                packetWriter.enableAckNotifications(activeGatt, ack)
                completeConnectionSetup()
            }
        },
        onDisconnected = ::handleGattDisconnected,
        onLog = ::emitLog
    )

    private fun completeConnectionSetup() {
        setConnectionState(BleConnectionState.CONNECTED)
        emitLog("BLE ready (MTU=${_negotiatedMtu.value}); running initial sync")
        sendStatusNow()
        val syncPackets = synchronized(stateLock) { navSyncTracker.prepareInitialSync() }
        for ((tag, pkt) in syncPackets) {
            enqueuePacket(pkt, tag)
        }
        statusTickerJob?.cancel()
        statusTickerJob = scope.launch {
            while (isActive) {
                delay(TripperGattSpec.STATUS_INTERVAL_MS)
                if (_connectionState.value == BleConnectionState.CONNECTED) {
                    sendStatusNow()
                }
            }
        }
    }

    private fun handleGattDisconnected(status: Int) {
        statusTickerJob?.cancel()
        statusTickerJob = null
        synchronized(stateLock) { navChar = null }
        packetWriter.drainAndCancelPending()
        setNegotiatedMtu(23)
        if (manualDisconnect) {
            setConnectionState(BleConnectionState.DISCONNECTED)
        } else {
            // Keep Gatt handle open with autoConnect=true so Android reconnects on ignition on.
            setConnectionState(BleConnectionState.CONNECTING)
            emitLog("GATT link lost (status=$status); waiting for auto-reconnect")
        }
    }

    private fun setConnectionState(state: BleConnectionState) {
        _connectionState.value = state
        TripperRepository.updateBleState(state)
    }

    private fun setNegotiatedMtu(mtu: Int) {
        _negotiatedMtu.value = mtu
        TripperRepository.updateMtu(mtu)
    }

    private fun enqueuePacket(packet: ByteArray, tag: String) {
        emitLog("TX $tag: ${TripperProtocol.toUpperHex(packet)}")
        packetWriter.enqueue(packet)
    }

    private fun emitLog(message: String) {
        Log.d("TripperBle", message)
        TripperRepository.appendLog("BLE", message)
    }

    companion object {
        @Volatile
        private var instance: TripperBleManager? = null

        fun getInstance(context: Context): TripperBleManager {
            return instance ?: synchronized(this) {
                instance ?: TripperBleManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
