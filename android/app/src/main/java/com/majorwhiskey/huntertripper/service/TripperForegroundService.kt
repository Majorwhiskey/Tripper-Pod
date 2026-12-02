package com.majorwhiskey.huntertripper.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.majorwhiskey.huntertripper.MainActivity
import com.majorwhiskey.huntertripper.ble.BleConnectionState
import com.majorwhiskey.huntertripper.ble.TripperBleManager
import com.majorwhiskey.huntertripper.data.TripperRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the BLE GATT client alive in the background across screen-off rides
 * and automatic ignition reconnects.
 */
class TripperForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var bleManager: TripperBleManager
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        bleManager = TripperBleManager.getInstance(applicationContext)
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureNotificationChannel()

        scope.launch {
            combine(TripperRepository.bleState, TripperRepository.negotiatedMtu) { state, mtu ->
                state to mtu
            }.collect { (state, mtu) ->
                notificationManager.notify(NOTIFICATION_ID, buildNotification(state, mtu))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                TripperRepository.appendLog("SVC", "Stopping foreground service")
                bleManager.disconnect()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DISCONNECT -> {
                if (!promoteToForeground()) return START_NOT_STICKY
                TripperRepository.appendLog("SVC", "Disconnect requested")
                bleManager.disconnect()
            }
            ACTION_START_SCAN -> {
                if (!promoteToForeground()) return START_NOT_STICKY
                TripperRepository.refreshListenerStatus(applicationContext)
                TripperRepository.appendLog("SVC", "Scan requested")
                bleManager.startScan()
            }
            else -> {
                if (!promoteToForeground()) return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun promoteToForeground(): Boolean {
        val notification = buildNotification(
            bleManager.connectionState.value,
            bleManager.negotiatedMtu.value
        )
        return try {
            val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
            true
        } catch (_: SecurityException) {
            stopSelf()
            false
        }
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Hunter Tripper BLE Link",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Maintains Bluetooth connection to the handlebar display"
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: BleConnectionState, mtu: Int): Notification {
        val statusText = when (state) {
            BleConnectionState.DISCONNECTED -> "Disconnected"
            BleConnectionState.SCANNING -> "Scanning for HunterTripper..."
            BleConnectionState.CONNECTING -> "Connecting to HunterTripper..."
            BleConnectionState.CONNECTED -> "Connected (MTU $mtu)"
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleAction = if (state == BleConnectionState.DISCONNECTED) {
            NotificationCompat.Action(
                0,
                "Scan",
                servicePendingIntent(ACTION_START_SCAN, 1)
            )
        } else {
            NotificationCompat.Action(
                0,
                "Disconnect",
                servicePendingIntent(ACTION_DISCONNECT, 2)
            )
        }

        val stopAction = NotificationCompat.Action(
            0,
            "Stop",
            servicePendingIntent(ACTION_STOP_SERVICE, 3)
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Hunter Tripper")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(toggleAction)
            .addAction(stopAction)
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TripperForegroundService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val CHANNEL_ID = "hunter_tripper_ble"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START_SCAN = "com.majorwhiskey.huntertripper.action.START_SCAN"
        const val ACTION_DISCONNECT = "com.majorwhiskey.huntertripper.action.DISCONNECT"
        const val ACTION_STOP_SERVICE = "com.majorwhiskey.huntertripper.action.STOP_SERVICE"

        fun startScan(context: Context) {
            val intent = Intent(context, TripperForegroundService::class.java)
                .setAction(ACTION_START_SCAN)
            ContextCompat.startForegroundService(context, intent)
        }

        fun disconnect(context: Context) {
            val intent = Intent(context, TripperForegroundService::class.java)
                .setAction(ACTION_DISCONNECT)
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, TripperForegroundService::class.java)
                .setAction(ACTION_STOP_SERVICE)
            context.startService(intent)
        }
    }
}
