package com.majorwhiskey.huntertripper.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.majorwhiskey.huntertripper.ble.BleConnectionState
import com.majorwhiskey.huntertripper.data.TripperRepository

@Composable
fun MainScreen(
    permissionsGranted: Boolean,
    onRequestPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onDisconnect: () -> Unit,
    onSendStatus: () -> Unit
) {
    val context = LocalContext.current
    val bleState by TripperRepository.bleState.collectAsState()
    val mtu by TripperRepository.negotiatedMtu.collectAsState()
    val listenerEnabled by TripperRepository.listenerEnabled.collectAsState()
    val navState by TripperRepository.liveNavState.collectAsState()
    val logs by TripperRepository.logs.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TripperColors.Background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "HUNTER TRIPPER",
            color = TripperColors.Amber,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )

        StatusAndControlsCard(
            bleState = bleState,
            mtu = mtu,
            listenerEnabled = listenerEnabled,
            permissionsGranted = permissionsGranted,
            onRequestPermissions = onRequestPermissions,
            onStartScan = onStartScan,
            onDisconnect = onDisconnect,
            onSendStatus = onSendStatus
        )

        if (!listenerEnabled) {
            ListenerWarningCard(context = context)
        }

        PodPreviewCard(navState = navState)
        TestVectorPanel()
        DebugConsoleCard(context = context, logs = logs)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusAndControlsCard(
    bleState: BleConnectionState,
    mtu: Int,
    listenerEnabled: Boolean,
    permissionsGranted: Boolean,
    onRequestPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onDisconnect: () -> Unit,
    onSendStatus: () -> Unit
) {
    val (bleLabel, bleColor) = when (bleState) {
        BleConnectionState.DISCONNECTED -> "DISCONNECTED" to TripperColors.ErrorRed
        BleConnectionState.SCANNING -> "SCANNING" to TripperColors.Amber
        BleConnectionState.CONNECTING -> "CONNECTING" to TripperColors.Amber
        BleConnectionState.CONNECTED -> "CONNECTED (MTU $mtu)" to TripperColors.Green
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = TripperColors.Card),
        border = BorderStroke(1.dp, TripperColors.CardBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(label = bleLabel, color = bleColor)
                StatusPill(
                    label = if (listenerEnabled) "LISTENER ACTIVE" else "LISTENER OFF",
                    color = if (listenerEnabled) TripperColors.Green else TripperColors.ErrorRed
                )
            }

            if (!permissionsGranted) {
                OutlinedButton(
                    onClick = onRequestPermissions,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, TripperColors.Amber),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TripperColors.Amber)
                ) {
                    Text("Grant BLE & Notification Permissions", fontWeight = FontWeight.SemiBold)
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartScan,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TripperColors.Amber,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Start Service / Scan", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, TripperColors.CardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TripperColors.TextPrimary)
                ) {
                    Text("Disconnect")
                }
                OutlinedButton(
                    onClick = onSendStatus,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, TripperColors.CardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TripperColors.TextPrimary)
                ) {
                    Text("Send STATUS")
                }
            }
        }
    }
}

@Composable
private fun ListenerWarningCard(context: Context) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF231311)),
        border = BorderStroke(1.dp, TripperColors.ErrorRed)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "NOTIFICATION LISTENER ACCESS REQUIRED",
                color = TripperColors.ErrorRed,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Enable Hunter Tripper under Notification Access to mirror Google Maps turns. " +
                    "For sideloaded APKs on Android 13+: open App Info -> 3-dot menu -> Allow restricted settings.",
                color = TripperColors.TextPrimary,
                fontSize = 12.sp
            )
            Button(
                onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    } catch (_: Exception) {
                        Toast.makeText(context, "Unable to open settings", Toast.LENGTH_SHORT).show()
                    }
                },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TripperColors.ErrorRed,
                    contentColor = Color.Black
                )
            ) {
                Text("Grant Notification Access", fontWeight = FontWeight.Bold)
            }
        }
    }
}
