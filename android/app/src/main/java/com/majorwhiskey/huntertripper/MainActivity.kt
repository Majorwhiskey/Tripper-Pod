package com.majorwhiskey.huntertripper

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.majorwhiskey.huntertripper.ble.TripperBleManager
import com.majorwhiskey.huntertripper.data.TripperRepository
import com.majorwhiskey.huntertripper.service.TripperForegroundService
import com.majorwhiskey.huntertripper.ui.HunterTripperTheme
import com.majorwhiskey.huntertripper.ui.MainScreen
import com.majorwhiskey.huntertripper.ui.TripperColors

class MainActivity : ComponentActivity() {

    private var permissionsGranted by mutableStateOf(false)
    private var pendingScanAfterGrant = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val granted = hasAllRuntimePermissions()
        permissionsGranted = granted
        if (granted && pendingScanAfterGrant) {
            pendingScanAfterGrant = false
            TripperForegroundService.startScan(this)
        } else {
            pendingScanAfterGrant = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        permissionsGranted = hasAllRuntimePermissions()
        TripperRepository.refreshListenerStatus(this)
        if (!permissionsGranted) {
            permissionLauncher.launch(requiredPermissions())
        }

        setContent {
            HunterTripperTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = TripperColors.Background
                ) {
                    MainScreen(
                        permissionsGranted = permissionsGranted,
                        onRequestPermissions = {
                            permissionLauncher.launch(requiredPermissions())
                        },
                        onStartScan = {
                            if (hasAllRuntimePermissions()) {
                                TripperForegroundService.startScan(this)
                            } else {
                                pendingScanAfterGrant = true
                                permissionLauncher.launch(requiredPermissions())
                            }
                        },
                        onDisconnect = {
                            TripperBleManager.getInstance(this).disconnect()
                        },
                        onSendStatus = {
                            TripperBleManager.getInstance(this).sendStatusNow()
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        permissionsGranted = hasAllRuntimePermissions()
        TripperRepository.refreshListenerStatus(this)
    }

    private fun hasAllRuntimePermissions(): Boolean {
        return requiredPermissions().all { perm ->
            ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requiredPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.POST_NOTIFICATIONS
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
            else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
}
