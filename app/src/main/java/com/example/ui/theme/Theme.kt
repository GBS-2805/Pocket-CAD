package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class FormiaStudioPalette(
    val isDark: Boolean,
    val canvas: Color,
    val glassShell: Color,
    val glassCard: Color,
    val glassWell: Color,
    val hairline: Color,
    val specularBorder: Color,
    val activeOutline: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val accentLime: Color,
    val onAccentLime: Color,
    val accentCoral: Color,
    val accentPeriwinkle: Color,
    val accentTeal: Color,
    val selectionYellow: Color,
)

val LightFrostPalette = FormiaStudioPalette(
    isDark = false,
    canvas = FrostCanvas,
    glassShell = FrostShell,
    glassCard = FrostCard,
    glassWell = FrostWell,
    hairline = FrostBorder,
    specularBorder = FrostSpecular,
    activeOutline = FrostOutline,
    inkPrimary = FrostInkPrimary,
    inkSecondary = FrostInkSecondary,
    inkMuted = FrostInkMuted,
    accentLime = SignalLime,
    onAccentLime = FrostInkPrimary,
    accentCoral = SignalCoral,
    accentPeriwinkle = BlueprintPeriwinkle,
    accentTeal = BlueprintTeal,
    selectionYellow = SelectionYellow,
)

val DarkOpticalPalette = FormiaStudioPalette(
    isDark = true,
    canvas = ObsidianCanvas,
    glassShell = ObsidianShell,
    glassCard = ObsidianCard,
    glassWell = ObsidianWell,
    hairline = ObsidianBorder,
    specularBorder = ObsidianSpecular,
    activeOutline = ObsidianInkPrimary,
    inkPrimary = ObsidianInkPrimary,
    inkSecondary = ObsidianInkSecondary,
    inkMuted = ObsidianInkMuted,
    accentLime = SignalLime,
    onAccentLime = FrostInkPrimary,
    accentCoral = SignalCoral,
    accentPeriwinkle = BlueprintPeriwinkle,
    accentTeal = BlueprintTeal,
    selectionYellow = SelectionYellow,
)

val LocalFormiaPalette = staticCompositionLocalOf { LightFrostPalette }

private val FormiaLightColorScheme = lightColorScheme(
    primary = FrostInkPrimary,
    onPrimary = FrostCard,
    primaryContainer = SignalLime,
    onPrimaryContainer = FrostInkPrimary,
    secondary = BlueprintPeriwinkle,
    onSecondary = Color.White,
    secondaryContainer = BlueprintLavender,
    onSecondaryContainer = FrostInkPrimary,
    tertiary = SignalCoral,
    onTertiary = FrostInkPrimary,
    tertiaryContainer = SignalCoralContainer,
    onTertiaryContainer = FrostInkPrimary,
    background = FrostCanvas,
    onBackground = FrostInkPrimary,
    surface = FrostShell,
    onSurface = FrostInkPrimary,
    surfaceVariant = FrostWell,
    onSurfaceVariant = FrostInkSecondary,
    surfaceContainerLowest = FrostCanvas,
    surfaceContainerLow = FrostWell,
    surfaceContainer = FrostShell,
    surfaceContainerHigh = FrostCard,
    outline = FrostBorder,
    outlineVariant = StudioOutlineSubtle,
    error = AxisRed,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
)

private val FormiaDarkColorScheme = darkColorScheme(
    primary = ObsidianInkPrimary,
    onPrimary = ObsidianCanvas,
    primaryContainer = SignalLime,
    onPrimaryContainer = FrostInkPrimary,
    secondary = BlueprintPeriwinkle,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2B2A4A),
    onSecondaryContainer = ObsidianInkPrimary,
    tertiary = SignalCoral,
    onTertiary = FrostInkPrimary,
    tertiaryContainer = Color(0xFF4B231B),
    onTertiaryContainer = ObsidianInkPrimary,
    background = ObsidianCanvas,
    onBackground = ObsidianInkPrimary,
    surface = ObsidianShell,
    onSurface = ObsidianInkPrimary,
    surfaceVariant = ObsidianWell,
    onSurfaceVariant = ObsidianInkSecondary,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = ObsidianWell,
    surfaceContainer = ObsidianShell,
    surfaceContainerHigh = ObsidianCard,
    outline = ObsidianBorder,
    outlineVariant = Color(0x26FFFFFF),
    error = AxisRed,
    onError = Color.White,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
)

val FormiaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun FormiaTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkOpticalPalette else LightFrostPalette
    val colorScheme = if (darkTheme) FormiaDarkColorScheme else FormiaLightColorScheme
    CompositionLocalProvider(LocalFormiaPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FormiaTypography,
            shapes = FormiaShapes,
            content = content,
        )
    }
}
