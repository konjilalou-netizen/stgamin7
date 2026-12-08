package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val CrownDarkColorScheme = darkColorScheme(
    primary = NeonViolet,
    onPrimary = Color.White,
    primaryContainer = NeonVioletContainer,
    onPrimaryContainer = TextPrimary,
    secondary = NeonPink,
    onSecondary = Color.White,
    secondaryContainer = NeonPinkSoft,
    onSecondaryContainer = TextPrimary,
    tertiary = EmeraldActive,
    onTertiary = Color(0xFF042219),
    tertiaryContainer = EmeraldActiveBg,
    onTertiaryContainer = EmeraldActive,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = ObsidianElevated,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianElevated,
    surfaceContainer = SurfaceCard,
    surfaceContainerHigh = SurfaceCardAlt,
    outline = SurfaceBorder,
    outlineVariant = SurfaceBorderBright,
    error = CrimsonStop,
    onError = Color.White,
    errorContainer = CrimsonStopBg,
    onErrorContainer = CrimsonStop
)

private val CrownShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CrownGamingTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CrownDarkColorScheme,
        typography = CrownTypography,
        shapes = CrownShapes,
        content = content
    )
}
