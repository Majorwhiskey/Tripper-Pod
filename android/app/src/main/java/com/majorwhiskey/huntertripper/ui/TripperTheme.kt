package com.majorwhiskey.huntertripper.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object TripperColors {
    val Background = Color(0xFF000000)
    val Card = Color(0xFF121417)
    val CardBorder = Color(0xFF262B33)
    val ConsoleBg = Color(0xFF0A0C0E)
    val Amber = Color(0xFFFF6B00)
    val Green = Color(0xFF00E676)
    val ErrorRed = Color(0xFFFF5252)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextMuted = Color(0xFF9BA3B0)
}

private val HunterDarkColorScheme = darkColorScheme(
    primary = TripperColors.Amber,
    onPrimary = Color.Black,
    secondary = TripperColors.Green,
    onSecondary = Color.Black,
    background = TripperColors.Background,
    onBackground = TripperColors.TextPrimary,
    surface = TripperColors.Card,
    onSurface = TripperColors.TextPrimary,
    surfaceVariant = TripperColors.ConsoleBg,
    onSurfaceVariant = TripperColors.TextMuted,
    error = TripperColors.ErrorRed,
    onError = Color.Black
)

@Composable
fun HunterTripperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HunterDarkColorScheme,
        content = content
    )
}
