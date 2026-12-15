package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val FormiaIndustrialColorScheme = lightColorScheme(
    primary = InkPrimary,
    onPrimary = HardwareCard,
    primaryContainer = SignalLime,
    onPrimaryContainer = InkPrimary,
    secondary = BlueprintPeriwinkle,
    onSecondary = Color.White,
    secondaryContainer = BlueprintLavender,
    onSecondaryContainer = InkPrimary,
    tertiary = SignalCoral,
    onTertiary = Color.White,
    tertiaryContainer = SignalCoralContainer,
    onTertiaryContainer = InkPrimary,
    background = HardwareField,
    onBackground = InkPrimary,
    surface = HardwareShell,
    onSurface = InkPrimary,
    surfaceVariant = HardwareWell,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = HardwareField,
    surfaceContainerLow = HardwareWell,
    surfaceContainer = HardwareShell,
    surfaceContainerHigh = HardwareCard,
    outline = HardwareHairline,
    outlineVariant = StudioOutlineSubtle,
    error = AxisRed,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
)

val FormiaShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun FormiaTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = FormiaIndustrialColorScheme,
        typography = FormiaTypography,
        shapes = FormiaShapes,
        content = content,
    )
}
