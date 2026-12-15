package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Tactile Warm-Mineral Industrial Hardware Palette (Formia CAD)
val HardwareField = Color(0xFFD4D3CE)        // Matte mineral stone canvas
val HardwareShell = Color(0xFFEAE8E1)        // Translucent frosted sand shell
val HardwareWell = Color(0xFFDCDBD3)         // Recessed circular/pill well
val HardwareCard = Color(0xFFF3F1EA)         // Warm cream drafting plate
val HardwareOutline = Color(0xFF1E2024)      // Crisp drafting ink border
val HardwareHairline = Color(0xFFB5B2A8)     // Subtle panel divider

val InkPrimary = Color(0xFF151619)           // Primary technical ink
val InkSecondary = Color(0xFF4F5158)         // Secondary ink
val InkMuted = Color(0xFF74767E)             // Muted telemetry ink

// Hardware Signal LEDs & Drafting Accents
val SignalLime = Color(0xFFD6F345)           // Active LED / Viewfinder crosshair
val SignalLimeDeep = Color(0xFF5A7300)       // High-contrast lime text on stone
val SignalCoral = Color(0xFFE96245)          // Coral hardware pill / warning LED
val SignalCoralContainer = Color(0xFFFADAD2)
val BlueprintPeriwinkle = Color(0xFF5D57D6)  // Geometric technical accent
val BlueprintLavender = Color(0xFFBEB4FC)
val BlueprintTeal = Color(0xFF0E7490)        // High-contrast CAD teal ink on stone
val BlueprintAmber = Color(0xFFB45309)       // Precision ochre/amber on stone

// Legacy-compatible aliases mapped to warm industrial palette
val StudioObsidian = HardwareField
val StudioCarbon = HardwareShell
val StudioElevated = HardwareCard
val StudioSurfaceBright = Color(0xFFF9F8F3)
val StudioOutline = HardwareHairline
val StudioOutlineSubtle = Color(0xFFC8C5BC)

val ElectricCyan = BlueprintTeal
val ElectricCyanDark = Color(0xFF155E75)
val ElectricCyanContainer = Color(0xFFD2ECF2)
val ElectricCyanOnContainer = InkPrimary

val PrecisionAmber = BlueprintAmber
val PrecisionAmberContainer = Color(0xFFF7E5C8)
val PrecisionAmberOnContainer = InkPrimary

val CurveViolet = BlueprintPeriwinkle
val CurveVioletContainer = Color(0xFFE5E1FC)
val CurveVioletOnContainer = InkPrimary

val StudioTextPrimary = InkPrimary
val StudioTextSecondary = InkSecondary
val StudioTextMuted = InkMuted

// CAD Axes & Semantic Colors (Crisp against #D4D3CE matte mineral backdrop)
val AxisRed = Color(0xFFD93829)
val AxisGreen = Color(0xFF1E8E3E)
val AxisBlue = Color(0xFF2563EB)
val ErrorContainerLight = Color(0xFFFADCD7)
val OnErrorContainerLight = Color(0xFF6B140C)
