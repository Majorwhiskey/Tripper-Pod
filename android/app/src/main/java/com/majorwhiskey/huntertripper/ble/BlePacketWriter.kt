package com.majorwhiskey.huntertripper.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Serializes BLE characteristic writes onto a single coroutine worker with pacing
 * so multi-packet NAV_ICON bursts do not overflow Android's GATT write queue.
 */
@SuppressLint("MissingPermission")
internal class BlePacketWriter(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val targetProvider: () -> Pair<BluetoothGatt?, BluetoothGattCharacteristic?>,
    private val onLog: (String) -> Unit
) {
    private val writeChannel = Channel<ByteArray>(Channel.UNLIMITED)

    @Volatile
    private var pendingWriteAck: CompletableDeferred<Unit>? = null

    @Volatile
    private var pendingCccdAck: CompletableDeferred<Unit>? = null

    init {
        scope.launch {
            for (packet in writeChannel) {
                val (activeGatt, targetChar) = targetProvider()
                if (activeGatt != null && targetChar != null && BlePermissions.hasConnect(appContext)) {
                    val ack = CompletableDeferred<Unit>()
                    pendingWriteAck = ack
                    val ok = writeCharacteristicCompat(activeGatt, targetChar, packet)
                    if (ok) {
                        withTimeoutOrNull(TripperGattSpec.WRITE_TIMEOUT_MS) { ack.await() }
                    } else {
                        onLog("GATT writeCharacteristic rejected (${packet.size} B)")
                    }
                    pendingWriteAck = null
                    delay(TripperGattSpec.WRITE_PACING_MS)
                }
            }
        }
    }

    fun enqueue(packet: ByteArray) {
        writeChannel.trySend(packet)
    }

    fun drainAndCancelPending() {
        while (writeChannel.tryReceive().isSuccess) {
            // Drop stale packets from previous connection before fresh initial sync.
        }
        pendingWriteAck?.complete(Unit)
        pendingCccdAck?.complete(Unit)
    }

    fun onCharacteristicWriteComplete() {
        pendingWriteAck?.complete(Unit)
    }

    fun onDescriptorWriteComplete() {
        pendingCccdAck?.complete(Unit)
    }

    suspend fun enableAckNotifications(gatt: BluetoothGatt, ack: BluetoothGattCharacteristic?) {
        if (ack == null || !BlePermissions.hasConnect(appContext)) return
        gatt.setCharacteristicNotification(ack, true)
        val cccd = ack.getDescriptor(TripperGattSpec.CCCD_UUID) ?: return
        val deferred = CompletableDeferred<Unit>()
        pendingCccdAck = deferred
        val started = writeDescriptorCompat(gatt, cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        if (started) {
            withTimeoutOrNull(TripperGattSpec.CCCD_TIMEOUT_MS) { deferred.await() }
        }
        pendingCccdAck = null
    }

    @Suppress("DEPRECATION")
    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        char: BluetoothGattCharacteristic,
        data: ByteArray
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(
                char,
                data,
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            ) == BluetoothStatusCodes.SUCCESS
        } else {
            char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            char.value = data
            gatt.writeCharacteristic(char)
        }
    }

    @Suppress("DEPRECATION")
    private fun writeDescriptorCompat(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        value: ByteArray
    ): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        } else {
            descriptor.value = value
            gatt.writeDescriptor(descriptor)
        }
    }
}
