package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PhoneStationColorScheme = darkColorScheme(
    primary = SignalRed,
    onPrimary = CrispWhite,
    primaryContainer = SignalRedDim,
    onPrimaryContainer = CrispWhite,
    secondary = CrispWhite,
    onSecondary = PitchBlack,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = SoftWhite,
    tertiary = TextSecondary,
    onTertiary = PitchBlack,
    background = PitchBlack,
    onBackground = CrispWhite,
    surface = SurfaceObsidian,
    onSurface = CrispWhite,
    surfaceVariant = SurfaceGraphite,
    onSurfaceVariant = TextSecondary,
    outline = BorderStrong,
    outlineVariant = BorderHairline,
    error = SignalRedSoft,
    onError = PitchBlack,
)

val PhoneStationShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PhoneStationTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = PhoneStationColorScheme,
        typography = PhoneStationTypography,
        shapes = PhoneStationShapes,
        content = content,
    )
}
