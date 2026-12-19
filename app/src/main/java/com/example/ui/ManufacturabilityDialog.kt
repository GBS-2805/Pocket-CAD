package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.cad.ManufacturabilityEngine
import com.example.cad.ManufacturabilityReport
import com.example.cad.ManufacturabilitySeverity
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import java.util.Locale

/**
 * Zero-scroll 3D Printing & CNC manufacturability pre-flight dialog displaying:
 * watertightness/open-edge count, min wall thickness, overhang angle/area, and
 * parametric sketch-to-solid link controls.
 */
@Composable
fun ManufacturabilitySheetDialog(
    report: ManufacturabilityReport,
    sourceSketchNames: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onJumpToSourceSketch: (() -> Unit)? = null,
    onUnlinkSolid: (() -> Unit)? = null,
    onRebuildAllLinks: (() -> Unit)? = null,
) {
    val palette = LocalFormiaPalette.current
    val accent = when (report.severity) {
        ManufacturabilitySeverity.OK -> SignalLime
        ManufacturabilitySeverity.WARN -> PrecisionAmber
        ManufacturabilitySeverity.CRITICAL -> SignalCoral
    }
    val statusIcon = when (report.severity) {
        ManufacturabilitySeverity.OK -> Icons.Rounded.CheckCircle
        ManufacturabilitySeverity.WARN -> Icons.Rounded.WarningAmber
        ManufacturabilitySeverity.CRITICAL -> Icons.Rounded.ErrorOutline
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.glassShell,
            border = BorderStroke(1.dp, palette.hairline),
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("manufacturability_dialog"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = report.shortBadge,
                            tint = accent,
                            modifier = Modifier.size(22.dp),
                        )
                        Column {
                            Text(
                                text = "Print & CNC Check",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                            )
                            Text(
                                text = "${report.subjectLabel} · ${report.triangleCount} tris",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("mfg_dialog_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.inkSecondary)
                    }
                }

                // 3 compact metric cards (Watertight, Min Wall, Overhang)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MfgMetricCard(
                        title = "MESH",
                        value = if (report.isWatertight) "SOLID" else "OPEN",
                        sub = if (report.isWatertight) "0 open" else "${report.openEdgeCount} edges",
                        accent = if (report.isWatertight) SignalLime else SignalCoral,
                        tag = "mfg_metric_watertight",
                        modifier = Modifier.weight(1f),
                    )
                    MfgMetricCard(
                        title = "MIN WALL",
                        value = String.format(Locale.US, "%.1fmm", report.minWallThicknessMm),
                        sub = if (report.hasThinWallWarning) "< ${ManufacturabilityEngine.MIN_WALL_MM}mm" else "Safe",
                        accent = if (report.hasThinWallWarning) PrecisionAmber else SignalLime,
                        tag = "mfg_metric_wall",
                        modifier = Modifier.weight(1f),
                    )
                    MfgMetricCard(
                        title = "OVERHANG",
                        value = String.format(Locale.US, "%.0f%%", report.overhangPercent),
                        sub = String.format(Locale.US, "Max %.0f°", report.maxOverhangDeg),
                        accent = if (report.hasOverhangWarning) PrecisionAmber else SignalLime,
                        tag = "mfg_metric_overhang",
                        modifier = Modifier.weight(1f),
                    )
                }

                // Issue list (if any warnings or critical errors)
                if (report.issues.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(10.dp),
                        ) {
                            report.issues.forEach { msg ->
                                Text(
                                    text = "• $msg",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.inkPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SignalLime.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, SignalLime.copy(alpha = 0.42f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Watertight manifold mesh with safe wall thickness and overhangs.",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.inkPrimary,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                // Live parametric sketch-to-solid link controls
                if (sourceSketchNames.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.glassWell,
                        border = BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.Link, contentDescription = null, tint = SignalLime, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Linked to: ${sourceSketchNames.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (onJumpToSourceSketch != null) {
                                    Button(
                                        onClick = {
                                            onDismiss()
                                            onJumpToSourceSketch()
                                        },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.accentLime,
                                            contentColor = palette.onAccentLime,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("mfg_edit_linked_sketch_button"),
                                    ) {
                                        Text("Edit Sketch", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (onUnlinkSolid != null) {
                                    OutlinedButton(
                                        onClick = {
                                            onUnlinkSolid()
                                            onDismiss()
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("mfg_unlink_solid_button"),
                                    ) {
                                        Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Text("Unlink", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (onRebuildAllLinks != null && sourceSketchNames.isEmpty()) {
                        OutlinedButton(
                            onClick = {
                                onRebuildAllLinks()
                                onDismiss()
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mfg_rebuild_links_button"),
                        ) {
                            Text("Sync Links", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.inkPrimary,
                            contentColor = palette.canvas,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mfg_done_button"),
                    ) {
                        Text("Done", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MfgMetricCard(
    title: String,
    value: String,
    sub: String,
    accent: Color,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.glassWell,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier.testTag(tag),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = palette.inkSecondary, maxLines = 1)
            Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = palette.inkPrimary, maxLines = 1)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = accent, maxLines = 1)
        }
    }
}
