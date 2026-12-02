package com.majorwhiskey.huntertripper.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.majorwhiskey.huntertripper.data.LiveNavSnapshot
import com.majorwhiskey.huntertripper.parser.NavMode
import com.majorwhiskey.huntertripper.protocol.IconBitmapEncoder
import com.majorwhiskey.huntertripper.protocol.TripperProtocol

@Composable
fun PodPreviewCard(navState: LiveNavSnapshot) {
    val previewBitmap = remember(navState.iconBitmap512) {
        navState.iconBitmap512?.let { bytes ->
            IconBitmapEncoder.decodeToPreviewBitmap(
                bitmap512 = bytes,
                foregroundColor = AndroidColor.WHITE,
                backgroundColor = AndroidColor.BLACK
            ).asImageBitmap()
        }
    }

    val (modeLabel, modeColor) = when (navState.mode) {
        NavMode.FULL_NAV -> "FULL NAV" to TripperColors.Green
        NavMode.TEXT_ONLY -> "TEXT-ONLY" to TripperColors.Amber
        NavMode.NO_DATA -> "NO DATA" to TripperColors.ErrorRed
        NavMode.IDLE -> "IDLE" to TripperColors.TextMuted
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE POD PREVIEW",
                    color = TripperColors.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                StatusPill(label = modeLabel, color = modeColor)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .border(2.dp, TripperColors.CardBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = "64x64 1-bpp pod arrow preview",
                            modifier = Modifier.size(128.dp),
                            contentScale = ContentScale.FillBounds,
                            filterQuality = FilterQuality.None
                        )
                    } else {
                        Text(
                            text = if (navState.mode == NavMode.IDLE) "IDLE" else "NO ICON",
                            color = TripperColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = navState.instr.ifBlank { "--" },
                        color = TripperColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    MetricRow(
                        label = "dist_m",
                        value = if (navState.distM == TripperProtocol.UNKNOWN_DIST_M) {
                            "--"
                        } else {
                            "${navState.distM} m"
                        }
                    )
                    MetricRow(
                        label = "eta_min",
                        value = if (navState.etaMin == TripperProtocol.UNKNOWN_ETA_MIN) {
                            "--"
                        } else {
                            "${navState.etaMin} min"
                        }
                    )
                    MetricRow(
                        label = "rem_m",
                        value = if (navState.remainingM == TripperProtocol.UNKNOWN_REMAINING_M) {
                            "--"
                        } else {
                            "${navState.remainingM} m"
                        }
                    )
                    MetricRow(
                        label = "icon_seq",
                        value = navState.iconSeq.toString()
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = TripperColors.TextMuted,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp
        )
        Text(
            text = value,
            color = TripperColors.Amber,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun StatusPill(label: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
