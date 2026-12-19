package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cad.CadCamera
import com.example.cad.IsoHolePreset
import com.example.cad.LiveDimensionKind
import com.example.cad.LiveDimensionPill
import com.example.cad.SketchProEngine
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.SignalLime
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Interactive floating viewport pills anchored to the active 2D sketch's edges,
 * diameters, and corner angles. Tapping any pill opens [DimensionQuickEditDialog]
 * for exact millimeter/degree editing right inside the thumb workflow.
 */
@Composable
fun FloatingDimensionPillsOverlay(
    pills: List<LiveDimensionPill>,
    camera: CadCamera,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    selectedEdgeIndex: Int,
    onTapPill: (LiveDimensionPill) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pills.isEmpty() || viewportWidthPx <= 1f || viewportHeightPx <= 1f) return
    val density = LocalDensity.current
    val palette = LocalFormiaPalette.current

    val topSafePx = with(density) { 86.dp.toPx() }
    val bottomSafePx = with(density) { 176.dp.toPx() }
    val edgeSafePx = with(density) { 46.dp.toPx() }
    val minSepYPx = with(density) { 42.dp.toPx() }
    val minSepXPx = with(density) { 94.dp.toPx() }

    val projected = remember(pills, camera, viewportWidthPx, viewportHeightPx) {
        val raw = pills.mapNotNull { pill ->
            val sp = camera.project(pill.anchor3D, viewportWidthPx, viewportHeightPx)
            if (!sp.visible) return@mapNotNull null
            val cx = sp.x.coerceIn(edgeSafePx, viewportWidthPx - edgeSafePx)
            val cy = sp.y.coerceIn(topSafePx, (viewportHeightPx - bottomSafePx).coerceAtLeast(topSafePx + 10f))
            pill.id to (cx to cy)
        }
        SketchProEngine.resolvePillOverlap(raw, minSepY = minSepYPx, minSepX = minSepXPx)
    }

    Box(modifier = modifier.fillMaxSize()) {
        for (pill in pills) {
            val pos = projected[pill.id] ?: continue
            val isSelectedEdge = pill.edgeIndex == selectedEdgeIndex && pill.kind != LiveDimensionKind.ANGLE_DEG
            val accent = when {
                isSelectedEdge -> SignalLime
                pill.isConstrained -> PrecisionAmber
                else -> ElectricCyan
            }
            val bg = when {
                isSelectedEdge -> SignalLime.copy(alpha = 0.94f)
                else -> palette.glassCard.copy(alpha = 0.90f)
            }
            val fg = if (isSelectedEdge) palette.onAccentLime else palette.inkPrimary
            val halfPillW = with(density) { 44.dp.toPx() }
            val halfPillH = with(density) { 24.dp.toPx() }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (pos.first - halfPillW).roundToInt(),
                            y = (pos.second - halfPillH).roundToInt(),
                        )
                    }
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable { onTapPill(pill) }
                    .testTag("live_dim_pill_${pill.kind.name.lowercase()}_${pill.edgeIndex}"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = bg,
                    border = BorderStroke(1.25.dp, accent),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        if (pill.isConstrained) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Constrained",
                                tint = if (isSelectedEdge) palette.onAccentLime else PrecisionAmber,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                        Text(
                            text = pill.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            fontWeight = FontWeight.Bold,
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact tap-to-edit floating dialog for exact millimeter, diameter, or degree input
 * with thumb-friendly −/+ nudge buttons and quick standard presets.
 */
@Composable
fun DimensionQuickEditDialog(
    pill: LiveDimensionPill,
    onDismiss: () -> Unit,
    onApply: (value: Float, lockConstraint: Boolean) -> Unit,
) {
    val palette = LocalFormiaPalette.current
    val isAngle = pill.kind == LiveDimensionKind.ANGLE_DEG
    val unit = if (isAngle) "°" else "mm"
    val title = when (pill.kind) {
        LiveDimensionKind.LENGTH_MM -> "Edge ${pill.edgeIndex + 1} Length"
        LiveDimensionKind.DIAMETER_MM -> "Diameter (Ø)"
        LiveDimensionKind.RADIUS_MM -> "Radius (R)"
        LiveDimensionKind.ANGLE_DEG -> "Corner Angle"
    }

    var textValue by remember(pill.id) {
        mutableStateOf(
            if (isAngle) String.format(Locale.US, "%.0f", pill.value)
            else String.format(Locale.US, "%.2f", pill.value),
        )
    }
    var lockConstraint by remember(pill.id) { mutableStateOf(!isAngle) }

    fun currentFloat(): Float = textValue.toFloatOrNull() ?: pill.value
    fun nudge(delta: Float) {
        val next = if (isAngle) {
            (currentFloat() + delta).coerceIn(5f, 175f)
        } else {
            (currentFloat() + delta).coerceIn(0.6f, 500f)
        }
        textValue = if (isAngle) String.format(Locale.US, "%.0f", next) else String.format(Locale.US, "%.2f", next)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.glassCard,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(title, color = palette.inkPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    IconButton(
                        onClick = { nudge(if (isAngle) -5f else -0.5f) },
                        modifier = Modifier.testTag("dim_edit_minus"),
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease", tint = palette.inkPrimary)
                    }
                    OutlinedTextField(
                        value = textValue,
                        onValueChange = { if (it.length <= 10) textValue = it },
                        label = { Text("Value ($unit)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dim_edit_input"),
                    )
                    IconButton(
                        onClick = { nudge(if (isAngle) 5f else 0.5f) },
                        modifier = Modifier.testTag("dim_edit_plus"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase", tint = palette.inkPrimary)
                    }
                }

                // Quick tolerance / angle preset chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isAngle) {
                        listOf(30f, 45f, 60f, 90f, 120f).forEach { deg ->
                            HardwareSegmentChip(
                                label = "${deg.toInt()}°",
                                selected = kotlin.math.abs(currentFloat() - deg) < 0.5f,
                                tag = "dim_preset_${deg.toInt()}",
                                onClick = { textValue = String.format(Locale.US, "%.0f", deg) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        listOf(-1f to "-1", -0.2f to "-.2", 0.2f to "+.2", 1f to "+1", 5f to "+5").forEach { (delta, lbl) ->
                            HardwareSegmentChip(
                                label = lbl,
                                selected = false,
                                tag = "dim_nudge_$lbl",
                                onClick = { nudge(delta) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (!isAngle) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        HardwareSegmentChip(
                            label = if (lockConstraint) "LOCKED CONSTRAINT" else "FREE EDIT",
                            selected = lockConstraint,
                            tag = "dim_lock_constraint_toggle",
                            onClick = { lockConstraint = !lockConstraint },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = textValue.toFloatOrNull()
                    if (parsed != null) {
                        onApply(parsed, lockConstraint)
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignalLime,
                    contentColor = palette.onAccentLime,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("dim_edit_apply_button"),
            ) {
                Text("Apply", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * 2D Offset modal tailored for 3D printing tolerances & CNC wall thicknesses.
 */
@Composable
fun SketchOffsetDialog(
    onDismiss: () -> Unit,
    onApplyOffset: (offsetMm: Float, keepOriginal: Boolean) -> Unit,
) {
    val palette = LocalFormiaPalette.current
    var input by remember { mutableStateOf("0.2") }
    var keepOriginal by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.glassCard,
        title = { Text("2D Offset & Tolerance", color = palette.inkPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Positive expands for clearance; negative insets for walls.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkSecondary,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 10) input = it },
                    label = { Text("Offset (mm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("offset_mm_input"),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SketchProEngine.TOLERANCE_PRESETS.take(3).forEach { preset ->
                        HardwareSegmentChip(
                            label = preset.label.substringBefore(" "),
                            selected = input.toFloatOrNull()?.let { kotlin.math.abs(it - preset.offsetMm) < 0.01f } == true,
                            tag = "offset_preset_${preset.offsetMm}",
                            onClick = { input = preset.offsetMm.toString() },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SketchProEngine.TOLERANCE_PRESETS.drop(3).forEach { preset ->
                        HardwareSegmentChip(
                            label = "${preset.offsetMm}mm",
                            selected = input.toFloatOrNull()?.let { kotlin.math.abs(it - preset.offsetMm) < 0.01f } == true,
                            tag = "offset_preset_${preset.offsetMm}",
                            onClick = { input = preset.offsetMm.toString() },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HardwareSegmentChip(
                        label = if (keepOriginal) "KEEP ORIG" else "REPLACE",
                        selected = keepOriginal,
                        tag = "offset_keep_original_toggle",
                        onClick = { keepOriginal = !keepOriginal },
                        modifier = Modifier.weight(1.2f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val mm = input.toFloatOrNull()
                    if (mm != null && kotlin.math.abs(mm) > 0.01f) {
                        onApplyOffset(mm, keepOriginal)
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignalLime,
                    contentColor = palette.onAccentLime,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("offset_apply_button"),
            ) {
                Text("Apply Offset", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * Zero-scroll ISO 273 metric fastener clearance hole picker (M2–M8).
 */
@Composable
fun IsoHolePickerDialog(
    onDismiss: () -> Unit,
    onSelectPreset: (IsoHolePreset) -> Unit,
) {
    val palette = LocalFormiaPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.glassCard,
        title = { Text("ISO Clearance Holes", color = palette.inkPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Adds a locked-diameter circle ready for 2D cut or extrude.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkSecondary,
                )
                val rows = IsoHolePreset.entries.chunked(3)
                rows.forEach { rowPresets ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        rowPresets.forEach { preset ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = palette.glassWell,
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onSelectPreset(preset)
                                        onDismiss()
                                    }
                                    .testTag("iso_hole_${preset.code.lowercase()}"),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(4.dp),
                                ) {
                                    Text(
                                        text = preset.code,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.inkPrimary,
                                    )
                                    Text(
                                        text = "Ø${preset.clearanceDiameterMm}mm",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = palette.inkSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
