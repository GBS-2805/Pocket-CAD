package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ── Modern Spatial Hardware Palette: Light Frost ────────────────────────────────
val FrostCanvas = Color(0xFFDCE0DE)          // Cool matte light-grey studio canvas
val FrostShell = Color(0xDCEAE7DF)           // Milky warm-alabaster frosted silicone shell
val FrostCard = Color(0xE8F3F1EC)            // Soft frosted pearl inner plate / button
val FrostWell = Color(0xCCDAD7CE)            // Gently recessed frosted silicone well
val FrostBorder = Color(0x45FFFFFF)          // Whisper-thin translucent specular edge
val FrostSpecular = Color(0x99FFFFFF)        // Soft top diffused rim highlight
val FrostOutline = Color(0xFF1A1E24)         // Crisp active hardware ink border
val FrostInkPrimary = Color(0xFF171B20)      // Primary crisp dark charcoal ink
val FrostInkSecondary = Color(0xFF474E57)    // Secondary technical slate ink
val FrostInkMuted = Color(0xFF6B727B)        // Muted telemetry ink

// ── Modern Spatial Hardware Palette: Dark Obsidian Frosted Glass ────────────────
val ObsidianCanvas = Color(0xFF0B0E12)       // Deep smoked obsidian 3D viewport canvas
val SlateCanvasWide = Color(0xFF10141A)      // Wide-screen obsidian CAD studio backdrop
val ObsidianShell = Color(0xCC161A20)        // Smoked translucent frosted black glass shell
val ObsidianCard = Color(0xE0232831)         // Matte smoked obsidian frosted button/card
val ObsidianWell = Color(0xC20E1116)         // Deep recessed dark frosted silicone well
val ObsidianBorder = Color(0x28FFFFFF)       // Whisper-thin cool specular glass edge
val ObsidianSpecular = Color(0x40FFFFFF)     // Subtle dark-glass rim highlight
val ObsidianOutline = Color(0x42FFFFFF)      // Crisp subtle border inside dark frosted shells
val ObsidianInkPrimary = Color(0xFFF3F6FA)   // Crisp ice-white ink on dark frosted glass & canvas
val ObsidianInkSecondary = Color(0xFFA9B4C0) // Cool silver-graphite secondary ink
val ObsidianInkMuted = Color(0xFF72808F)     // Muted dark telemetry ink

// ── Signature Hardware Signal Accents ───────────────────────────────────────────
val SignalLime = Color(0xFFD8F768)           // Backlit chartreuse-lime active glow
val SignalLimeGlow = Color(0x66D8F768)       // Soft diffused lime LED halo
val SignalLimeDeep = Color(0xFF4C6300)       // High-contrast lime ink on light frost
val SignalCoral = Color(0xFFFF9B82)          // Softly glowing peach-coral status LED
val SignalCoralGlow = Color(0x66FF9B82)      // Diffused coral LED halo
val SignalCoralDeep = Color(0xFFD94A2F)      // High-contrast coral on light surfaces
val SignalCoralContainer = Color(0xFFFCE2DC)
val SelectionYellow = Color(0xFFF5E960)      // Luminous Rhino/viewfinder selection highlight
val BlueprintPeriwinkle = Color(0xFF6B66E6)  // Geometric technical accent
val BlueprintLavender = Color(0xFFC5BCFD)
val BlueprintTeal = Color(0xFF1282A2)        // Crisp technical CAD teal
val BlueprintAmber = Color(0xFFD97706)       // Precision drafting amber

// ── Legacy-compatible aliases (default to Light Frost for non-Composable code) ──
val HardwareField = FrostCanvas
val HardwareShell = FrostShell
val HardwareWell = FrostWell
val HardwareCard = FrostCard
val HardwareOutline = FrostOutline
val HardwareHairline = FrostBorder

val InkPrimary = FrostInkPrimary
val InkSecondary = FrostInkSecondary
val InkMuted = FrostInkMuted

val StudioObsidian = FrostCanvas
val StudioCarbon = FrostShell
val StudioElevated = FrostCard
val StudioSurfaceBright = Color(0xFFFFFFFF)
val StudioOutline = FrostBorder
val StudioOutlineSubtle = Color(0xFFCDD3D6)

val ElectricCyan = BlueprintTeal
val ElectricCyanDark = Color(0xFF155E75)
val ElectricCyanContainer = Color(0xFFD2ECF2)
val ElectricCyanOnContainer = FrostInkPrimary

val PrecisionAmber = BlueprintAmber
val PrecisionAmberContainer = Color(0xFFF7E5C8)
val PrecisionAmberOnContainer = FrostInkPrimary

val CurveViolet = BlueprintPeriwinkle
val CurveVioletContainer = Color(0xFFE5E1FC)
val CurveVioletOnContainer = FrostInkPrimary

val StudioTextPrimary = FrostInkPrimary
val StudioTextSecondary = FrostInkSecondary
val StudioTextMuted = FrostInkMuted

// ── CAD Axes & Semantic Colors ──────────────────────────────────────────────────
val AxisRed = Color(0xFFE0483E)
val AxisGreen = Color(0xFF28A745)
val AxisBlue = Color(0xFF3B82F6)
val ErrorContainerLight = Color(0xFFFADCD7)
val OnErrorContainerLight = Color(0xFF6B140C)
val ErrorContainerDark = Color(0xFF471B18)
val OnErrorContainerDark = Color(0xFFFFDAD6)
