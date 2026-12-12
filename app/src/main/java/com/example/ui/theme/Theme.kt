package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val FormiaDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = Color(0xFF041318),
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = ElectricCyanOnContainer,
    secondary = PrecisionAmber,
    onSecondary = Color(0xFF1E1302),
    secondaryContainer = PrecisionAmberContainer,
    onSecondaryContainer = PrecisionAmberOnContainer,
    tertiary = CurveViolet,
    onTertiary = Color(0xFF1A1033),
    tertiaryContainer = CurveVioletContainer,
    onTertiaryContainer = CurveVioletOnContainer,
    background = StudioObsidian,
    onBackground = StudioTextPrimary,
    surface = StudioCarbon,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioElevated,
    onSurfaceVariant = StudioTextSecondary,
    surfaceContainerLowest = StudioObsidian,
    surfaceContainerLow = StudioCarbon,
    surfaceContainer = StudioElevated,
    surfaceContainerHigh = StudioSurfaceBright,
    outline = StudioOutline,
    outlineVariant = StudioOutlineSubtle,
    error = AxisRed,
    onError = Color.White,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
)

val FormiaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun FormiaTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = FormiaDarkColorScheme,
        typography = FormiaTypography,
        shapes = FormiaShapes,
        content = content,
    )
}
