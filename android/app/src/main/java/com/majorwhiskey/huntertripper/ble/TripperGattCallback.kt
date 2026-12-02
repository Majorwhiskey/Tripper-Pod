package com.majorwhiskey.huntertripper.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import com.majorwhiskey.huntertripper.protocol.TripperProtocol

/**
 * Bridges Android BluetoothGattCallback events into TripperBleManager and BlePacketWriter.
 */
@SuppressLint("MissingPermission")
internal class TripperGattCallback(
    private val appContext: Context,
    private val packetWriter: BlePacketWriter,
    private val onMtuNegotiated: (Int) -> Unit,
    private val onServicesReady: (BluetoothGatt, BluetoothGattCharacteristic, BluetoothGattCharacteristic?) -> Unit,
    private val onDisconnected: (Int) -> Unit,
    private val onLog: (String) -> Unit
) : BluetoothGattCallback() {

    override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
        if (newState == BluetoothProfile.STATE_CONNECTED) {
            onLog("GATT connected (status=$status); requesting MTU ${TripperGattSpec.TARGET_MTU}")
            if (BlePermissions.hasConnect(appContext)) {
                gatt.requestMtu(TripperGattSpec.TARGET_MTU)
            }
        } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
            onDisconnected(status)
        }
    }

    override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
        onMtuNegotiated(mtu)
        onLog("MTU negotiated: $mtu (status=$status); discovering services")
        if (BlePermissions.hasConnect(appContext)) {
            gatt.discoverServices()
        }
    }

    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            onLog("Service discovery failed: status=$status")
            return
        }
        val service = gatt.getService(TripperGattSpec.SERVICE_UUID)
        val nav = service?.getCharacteristic(TripperGattSpec.NAV_CHAR_UUID)
        if (service == null || nav == null) {
            onLog("HunterTripper GATT service or Nav characteristic missing")
            return
        }
        nav.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        val ack = service.getCharacteristic(TripperGattSpec.ACK_CHAR_UUID)
        onServicesReady(gatt, nav, ack)
    }

    override fun onDescriptorWrite(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        status: Int
    ) {
        packetWriter.onDescriptorWriteComplete()
    }

    override fun onCharacteristicWrite(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        status: Int
    ) {
        packetWriter.onCharacteristicWriteComplete()
    }

    @Deprecated("Deprecated in API 33")
    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic
    ) {
        if (characteristic.uuid == TripperGattSpec.ACK_CHAR_UUID) {
            val bytes = characteristic.value ?: return
            onLog("ACK RX: ${TripperProtocol.toUpperHex(bytes)}")
        }
    }

    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ) {
        if (characteristic.uuid == TripperGattSpec.ACK_CHAR_UUID) {
            onLog("ACK RX: ${TripperProtocol.toUpperHex(value)}")
        }
    }
}
