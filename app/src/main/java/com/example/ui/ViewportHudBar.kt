package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cad.ManufacturabilityReport
import com.example.cad.ManufacturabilitySeverity
import com.example.cad.MfgProcessMode
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime

/**
 * Compact zero-scroll floating HUD capsule directly beneath the top bar showing:
 * - Real-time watertight & manufacturability warning pill with LED status dot
 * - Overhang / undercut heatmap toggle
 * - FDM / CNC threshold mode toggle
 */
@Composable
fun ViewportManufacturabilityHud(
    report: ManufacturabilityReport?,
    processMode: MfgProcessMode,
    heatmapEnabled: Boolean,
    onOpenReport: () -> Unit,
    onToggleHeatmap: () -> Unit,
    onToggleProcessMode: () -> Unit,
    engineName: String = "Manifold 3.5.5 WASM (Offline WebView)",
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val statusColor = when (report?.severity) {
        ManufacturabilitySeverity.CRITICAL -> SignalCoral
        ManufacturabilitySeverity.WARN -> PrecisionAmber
        ManufacturabilitySeverity.OK -> SignalLime
        null -> palette.inkMuted
    }
    val statusLabel = report?.shortBadge ?: "${processMode.label} --"
    val engineLabel = if (engineName.contains("Manifold", ignoreCase = true)) "MANIFOLD" else "FALLBACK"

    FrostCapsulePill(
        cornerRadius = 999.dp,
        elevated = false,
        modifier = modifier.testTag("viewport_mfg_hud"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            // Watertight / Warning status pill
            Surface(
                shape = CircleShape,
                color = if (report?.severity == ManufacturabilitySeverity.CRITICAL) {
                    SignalCoral.copy(alpha = 0.22f)
                } else if (report?.severity == ManufacturabilitySeverity.WARN) {
                    PrecisionAmber.copy(alpha = 0.22f)
                } else {
                    Color.Transparent
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = statusColor.copy(alpha = if (report != null) 0.55f else 0.25f),
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onOpenReport)
                    .testTag("hud_watertight_pill"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(statusColor, CircleShape),
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary,
                        maxLines = 1,
                    )
                }
            }

            // Overhang / Undercut heatmap toggle
            Surface(
                shape = CircleShape,
                color = if (heatmapEnabled) SignalCoral else palette.glassWell,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (heatmapEnabled) SignalCoral else palette.hairline,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onToggleHeatmap)
                    .testTag("hud_overhang_heatmap_toggle"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = if (heatmapEnabled) "Disable overhang heatmap" else "Enable overhang heatmap",
                        tint = if (heatmapEnabled) Color.White else palette.inkPrimary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = if (heatmapEnabled) "OVH ON" else "OVH",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = if (heatmapEnabled) Color.White else palette.inkPrimary,
                        maxLines = 1,
                    )
                }
            }

            // Process mode switcher (FDM / CNC)
            Surface(
                shape = CircleShape,
                color = if (processMode == MfgProcessMode.CNC) palette.accentPeriwinkle.copy(alpha = 0.24f) else palette.glassWell,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (processMode == MfgProcessMode.CNC) palette.accentPeriwinkle else palette.hairline,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onToggleProcessMode)
                    .testTag("hud_process_mode_toggle"),
            ) {
                Text(
                    text = processMode.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }

            // Active geometry kernel (Manifold WASM or Kotlin fallback)
            Surface(
                shape = CircleShape,
                color = palette.glassWell,
                border = BorderStroke(1.dp, palette.hairline),
                modifier = Modifier.clip(CircleShape),
            ) {
                Text(
                    text = engineLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .testTag("hud_active_engine"),
                )
            }
        }
    }
}
