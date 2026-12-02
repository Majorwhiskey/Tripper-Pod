package com.majorwhiskey.huntertripper.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.majorwhiskey.huntertripper.ble.TripperBleManager
import com.majorwhiskey.huntertripper.data.LiveNavSnapshot
import com.majorwhiskey.huntertripper.data.TripperRepository
import com.majorwhiskey.huntertripper.parser.NavMode
import com.majorwhiskey.huntertripper.protocol.TripperProtocol

private object ProtocolVectorHex {
    const val BASIC_NAV =
        "01012100012C0100000C00681000005475726E206C656674206F6E746F204D4720526F6164"
    const val TEXT_ONLY =
        "0101150002FFFFFFFFFFFFFFFFFFFF48656164206E6F727468"
    const val NO_DATA =
        "01010B0000FFFFFFFFFFFFFFFFFFFF"
    const val KANNADA_NAV =
        "0101300003B0040000190044480000E0B2ACE0B2B2E0B295E0B38DE0B295E0B38620E0B2A4E0B2BFE0B2B0E0B381E0B297E0B2BF"
    const val NAV_END = "01030000"
    const val STATUS_IST = "0120070050E8D1076B4A01"

    const val ARROW_DATA_0 =
        "0000000000000000000000000000000000000000000000000000000000000000" +
            "0000000000000000000000000000000000000000000000000000000000000000" +
            "0000000000000000000000000000000000000000000000000000000000020000" +
            "00000000000300000000000000038000000000000003C000000000000003E000"
    const val ARROW_DATA_1 =
        "000000000003F000000000000003F800000000000003FC00000000000003FE00" +
            "0003FFFFFFFFFF000003FFFFFFFFFF800003FFFFFFFFFFC00003FFFFFFFFFFE0" +
            "0003FFFFFFFFFFF00003FFFFFFFFFFF80003FFFFFFFFFFFC0003FFFFFFFFFFF8" +
            "0003FFFFFFFFFFF00003FFFFFFFFFFE00003FFFFFFFFFFC00003FFFFFFFFFF80"
    const val ARROW_DATA_2 =
        "0003FFC00003FF000003FFC00003FE000003FFC00003FC000003FFC00003F800" +
            "0003FFC00003F0000003FFC00003E0000003FFC00003C0000003FFC000038000" +
            "0003FFC0000300000003FFC0000200000003FFC0000000000003FFC000000000" +
            "0003FFC0000000000003FFC0000000000003FFC0000000000003FFC000000000"
    const val ARROW_DATA_3 =
        "0003FFC0000000000003FFC0000000000003FFC0000000000003FFC000000000" +
            "0003FFC0000000000003FFC0000000000003FFC0000000000003FFC000000000" +
            "0003FFC0000000000003FFC0000000000003FFC0000000000003FFC000000000" +
            "0000000000000000000000000000000000000000000000000000000000000000"

    const val ARROW_CHUNK_0 = "01028300010004$ARROW_DATA_0"
    const val ARROW_CHUNK_1 = "01028300010104$ARROW_DATA_1"
    const val ARROW_CHUNK_2 = "01028300010204$ARROW_DATA_2"
    const val ARROW_CHUNK_3 = "01028300010304$ARROW_DATA_3"

    fun arrowBitmap512(): ByteArray =
        TripperProtocol.fromHex(ARROW_DATA_0 + ARROW_DATA_1 + ARROW_DATA_2 + ARROW_DATA_3)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TestVectorPanel() {
    val context = LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = TripperColors.Card),
        border = BorderStroke(1.dp, TripperColors.CardBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "PROTOCOL TEST VECTORS (v1)",
                color = TripperColors.TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VectorButton("Basic Nav") {
                    sendSingle(
                        context = context,
                        label = "Basic Nav",
                        hex = ProtocolVectorHex.BASIC_NAV,
                        preview = LiveNavSnapshot(
                            mode = NavMode.TEXT_ONLY,
                            iconSeq = 1u,
                            distM = 300u,
                            etaMin = 12u,
                            remainingM = 4200u,
                            instr = "Turn left onto MG Road"
                        )
                    )
                }
                VectorButton("Text-Only") {
                    sendSingle(
                        context = context,
                        label = "Text-Only",
                        hex = ProtocolVectorHex.TEXT_ONLY,
                        preview = LiveNavSnapshot(
                            mode = NavMode.TEXT_ONLY,
                            iconSeq = 2u,
                            instr = "Head north"
                        )
                    )
                }
                VectorButton("No-Data") {
                    sendSingle(
                        context = context,
                        label = "No-Data",
                        hex = ProtocolVectorHex.NO_DATA,
                        preview = LiveNavSnapshot(mode = NavMode.NO_DATA, iconSeq = 0u)
                    )
                }
                VectorButton("Kannada UTF-8") {
                    sendSingle(
                        context = context,
                        label = "Kannada UTF-8",
                        hex = ProtocolVectorHex.KANNADA_NAV,
                        preview = LiveNavSnapshot(
                            mode = NavMode.TEXT_ONLY,
                            iconSeq = 3u,
                            distM = 1200u,
                            etaMin = 25u,
                            remainingM = 18500u,
                            instr = "\u0CAC\u0CB2\u0C95\u0CCD\u0C95\u0CC6 \u0CA4\u0CBF\u0CB0\u0CC1\u0C97\u0CBF"
                        )
                    )
                }
                VectorButton("Right-Turn Arrow (Text + 4x Icon)") {
                    sendRightTurnArrow(context)
                }
                VectorButton("NAV_END") {
                    sendSingle(
                        context = context,
                        label = "NAV_END",
                        hex = ProtocolVectorHex.NAV_END,
                        preview = LiveNavSnapshot(mode = NavMode.IDLE)
                    )
                }
                VectorButton("STATUS (IST 80%)") {
                    sendSingle(
                        context = context,
                        label = "STATUS (IST 80%)",
                        hex = ProtocolVectorHex.STATUS_IST,
                        preview = null
                    )
                }
            }
        }
    }
}

@Composable
private fun VectorButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, TripperColors.Amber.copy(alpha = 0.7f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = TripperColors.TextPrimary)
    ) {
        Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

private fun sendSingle(
    context: Context,
    label: String,
    hex: String,
    preview: LiveNavSnapshot?
) {
    TripperRepository.appendLog("VEC", "Vector [$label] -> $hex")
    preview?.let { TripperRepository.setPreviewFromVector(it) }
    TripperBleManager.getInstance(context).sendRawPackets(
        packets = listOf(TripperProtocol.fromHex(hex)),
        label = label
    )
}

private fun sendRightTurnArrow(context: Context) {
    val packets = listOf(
        TripperProtocol.fromHex(ProtocolVectorHex.BASIC_NAV),
        TripperProtocol.fromHex(ProtocolVectorHex.ARROW_CHUNK_0),
        TripperProtocol.fromHex(ProtocolVectorHex.ARROW_CHUNK_1),
        TripperProtocol.fromHex(ProtocolVectorHex.ARROW_CHUNK_2),
        TripperProtocol.fromHex(ProtocolVectorHex.ARROW_CHUNK_3)
    )
    TripperRepository.appendLog("VEC", "Vector [Right-Turn Arrow] -> NAV_TEXT + 4x NAV_ICON")
    TripperRepository.setPreviewFromVector(
        LiveNavSnapshot(
            mode = NavMode.FULL_NAV,
            iconSeq = 1u,
            distM = 300u,
            etaMin = 12u,
            remainingM = 4200u,
            instr = "Turn left onto MG Road",
            iconBitmap512 = ProtocolVectorHex.arrowBitmap512()
        )
    )
    TripperBleManager.getInstance(context).sendRawPackets(packets, "Right-Turn Arrow")
}
