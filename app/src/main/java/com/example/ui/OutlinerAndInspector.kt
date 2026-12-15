package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cad.BooleanOperation
import com.example.cad.CadUnits
import com.example.cad.ExportFormat
import com.example.cad.KernelMeshDiagnostics
import com.example.cad.MeasurePickKind
import com.example.cad.MeasureTargetMode
import com.example.cad.MeshExporter
import com.example.cad.SectionAxis
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchConstraintKind
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.BlueprintPeriwinkle
import com.example.ui.theme.HardwareCard
import com.example.ui.theme.HardwareHairline
import com.example.ui.theme.HardwareOutline
import com.example.ui.theme.HardwareWell
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadTool
import com.example.viewmodel.TransformAxis
import java.util.Locale

data class NumericEditRequest(
    val title: String,
    val unit: String,
    val initialValue: Float,
    val onConfirm: (Float) -> Unit,
)

/**
 * Non-scrolling 2x6 CAD Tool Grid + Boolean Quick Strip + Contextual Parameter Deck.
 */
@Composable
fun ToolsDeckContent(
    uiState: CadEditorUiState,
    showToolGrid: Boolean = true,
    onSelectTool: (CadTool) -> Unit,
    onSelectAxis: (TransformAxis) -> Unit,
    onSelectMoveSnap: (Float) -> Unit,
    onSelectRotateSnap: (Float) -> Unit,
    onSelectScaleSnap: (Float) -> Unit,
    onToggleGridSnap: () -> Unit,
    onToggleVertexSnap: () -> Unit,
    onToggleAxisSnap: () -> Unit,
    onToggleMultiSelect: () -> Unit,
    onSwapBooleanOrder: () -> Unit,
    onTriggerBoolean: (BooleanOperation) -> Unit,
    onCancelBoolean: () -> Unit,
    onExtrudeChange: (Float) -> Unit,
    onFilletChange: (Float) -> Unit,
    onChamferChange: (Float) -> Unit,
    onBeginSliderEdit: () -> Unit,
    onCommitSliderEdit: () -> Unit,
    onResetEdgeBevel: () -> Unit,
    supportsEdgeBevel: (CadObjectDescriptor) -> Boolean,
    maxBevelFor: (CadObjectDescriptor) -> Float,
    onSelectMeasureMode: (MeasureTargetMode) -> Unit,
    onClearMeasurements: () -> Unit,
    onRequestNumericInput: (NumericEditRequest) -> Unit,
    onRevolve: (Float, String) -> Unit,
    onLoft: () -> Unit,
    onSweep: () -> Unit,
    onToggleSection: () -> Unit,
    onSelectSectionAxis: (SectionAxis) -> Unit,
    onSectionOffsetChange: (Float) -> Unit,
    onApplySketchBoolean2D: (BooleanOperation) -> Unit,
    onOpenModifiersTab: () -> Unit,
    onAddSketchConstraint: (SketchConstraintKind, Int, Int, Float) -> Unit,
    onRemoveSketchConstraint: (String) -> Unit,
    onClearSketchConstraints: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        if (showToolGrid) {
            // Row 1: Select, Transform & Edge Bevels
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                HardwarePadButton("SEL", icon = Icons.Rounded.NearMe, selected = uiState.activeTool == CadTool.SELECT, tag = "tool_select", onClick = { onSelectTool(CadTool.SELECT) }, modifier = Modifier.weight(1f))
                HardwarePadButton("MOV", icon = Icons.Rounded.OpenWith, selected = uiState.activeTool == CadTool.MOVE, tag = "tool_move", onClick = { onSelectTool(CadTool.MOVE) }, modifier = Modifier.weight(1f))
                HardwarePadButton("ROT", icon = Icons.AutoMirrored.Rounded.RotateRight, selected = uiState.activeTool == CadTool.ROTATE, tag = "tool_rotate", onClick = { onSelectTool(CadTool.ROTATE) }, modifier = Modifier.weight(1f))
                HardwarePadButton("SCL", icon = Icons.Rounded.AspectRatio, selected = uiState.activeTool == CadTool.SCALE, tag = "tool_scale", onClick = { onSelectTool(CadTool.SCALE) }, modifier = Modifier.weight(1f))
                HardwarePadButton("FIL", icon = Icons.Rounded.RoundedCorner, selected = uiState.activeTool == CadTool.FILLET, tag = "tool_fillet", onClick = { onSelectTool(CadTool.FILLET) }, modifier = Modifier.weight(1f))
                HardwarePadButton("CHM", icon = Icons.Rounded.ViewInAr, selected = uiState.activeTool == CadTool.CHAMFER, tag = "tool_chamfer", onClick = { onSelectTool(CadTool.CHAMFER) }, modifier = Modifier.weight(1f))
            }

            // Row 2: Solid Modeling, Curves, Section, Measure
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                HardwarePadButton("EXT", icon = Icons.Rounded.Height, selected = uiState.activeTool == CadTool.EXTRUDE, tag = "tool_extrude", onClick = { onSelectTool(CadTool.EXTRUDE) }, modifier = Modifier.weight(1f))
                HardwarePadButton("REV", icon = Icons.Rounded.Loop, selected = uiState.activeTool == CadTool.REVOLVE, tag = "tool_revolve", onClick = { onSelectTool(CadTool.REVOLVE) }, modifier = Modifier.weight(1f))
                HardwarePadButton("LFT", icon = Icons.Rounded.Layers, selected = uiState.activeTool == CadTool.LOFT, tag = "tool_loft", onClick = { onSelectTool(CadTool.LOFT) }, modifier = Modifier.weight(1f))
                HardwarePadButton("SWP", icon = Icons.Rounded.Timeline, selected = uiState.activeTool == CadTool.SWEEP, tag = "tool_sweep", onClick = { onSelectTool(CadTool.SWEEP) }, modifier = Modifier.weight(1f))
                HardwarePadButton("SEC", icon = Icons.Rounded.ContentCut, selected = uiState.activeTool == CadTool.SECTION, ledColor = if (uiState.sectionEnabled) SignalCoral else null, tag = "tool_section", onClick = { onSelectTool(CadTool.SECTION) }, modifier = Modifier.weight(1f))
                HardwarePadButton("MEA", icon = Icons.Rounded.Straighten, selected = uiState.activeTool == CadTool.MEASURE, tag = "tool_measure", onClick = { onSelectTool(CadTool.MEASURE) }, modifier = Modifier.weight(1f))
            }
        }

        // Boolean Quick Strip (non-scrolling)
        BooleanStripBar(
            selectedSolidCount = uiState.selectedSolidIds.size,
            multiSelectMode = uiState.multiSelectMode,
            pendingOp = uiState.pendingBooleanOp,
            isRunning = uiState.isBooleanRunning,
            onToggleMultiSelect = onToggleMultiSelect,
            onSwapOrder = onSwapBooleanOrder,
            onTriggerBoolean = onTriggerBoolean,
            onCancelPending = onCancelBoolean,
        )

        // Contextual Parameter Plate (non-scrolling)
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = HardwareCard,
            border = BorderStroke(1.dp, HardwareHairline),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            ToolParameterInspector(
                uiState = uiState,
                onSelectAxis = onSelectAxis,
                onSelectMoveSnap = onSelectMoveSnap,
                onSelectRotateSnap = onSelectRotateSnap,
                onSelectScaleSnap = onSelectScaleSnap,
                onToggleGridSnap = onToggleGridSnap,
                onToggleVertexSnap = onToggleVertexSnap,
                onToggleAxisSnap = onToggleAxisSnap,
                onExtrudeChange = onExtrudeChange,
                onFilletChange = onFilletChange,
                onChamferChange = onChamferChange,
                onBeginSliderEdit = onBeginSliderEdit,
                onCommitSliderEdit = onCommitSliderEdit,
                onResetEdgeBevel = onResetEdgeBevel,
                supportsEdgeBevel = supportsEdgeBevel,
                maxBevelFor = maxBevelFor,
                onSelectMeasureMode = onSelectMeasureMode,
                onClearMeasurements = onClearMeasurements,
                onRequestNumericInput = onRequestNumericInput,
                onRevolve = onRevolve,
                onLoft = onLoft,
                onSweep = onSweep,
                onToggleSection = onToggleSection,
                onSelectSectionAxis = onSelectSectionAxis,
                onSectionOffsetChange = onSectionOffsetChange,
                onApplySketchBoolean2D = onApplySketchBoolean2D,
                onOpenModifiersTab = onOpenModifiersTab,
                onAddSketchConstraint = onAddSketchConstraint,
                onRemoveSketchConstraint = onRemoveSketchConstraint,
                onClearSketchConstraints = onClearSketchConstraints,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun BooleanStripBar(
    selectedSolidCount: Int,
    multiSelectMode: Boolean,
    pendingOp: BooleanOperation?,
    isRunning: Boolean,
    onToggleMultiSelect: () -> Unit,
    onSwapOrder: () -> Unit,
    onTriggerBoolean: (BooleanOperation) -> Unit,
    onCancelPending: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        HardwareSegmentChip(
            label = if (multiSelectMode) "MULTI*" else "+MULTI",
            selected = multiSelectMode,
            activeFill = SignalLime,
            tag = "viewport_multi_select_chip",
            onClick = onToggleMultiSelect,
            modifier = Modifier.weight(1f),
        )
        if (isRunning) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = SignalLime,
                border = BorderStroke(1.dp, HardwareOutline),
                modifier = Modifier
                    .weight(3.2f)
                    .height(32.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    CircularProgressIndicator(color = InkPrimary, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("COMPUTING CSG…", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = InkPrimary)
                }
            }
        } else if (pendingOp != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = SignalCoral.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, HardwareOutline),
                modifier = Modifier
                    .weight(2.4f)
                    .height(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "TAP 2ND FOR ${pendingOp.label.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        maxLines = 1,
                    )
                }
            }
            HardwareSegmentChip(
                label = "CANCEL",
                selected = false,
                tag = "boolean_cancel_button",
                onClick = onCancelPending,
                modifier = Modifier.weight(0.9f),
            )
        } else {
            HardwareSegmentChip(
                label = "UNION",
                selected = false,
                tag = "boolean_union_button",
                onClick = { onTriggerBoolean(BooleanOperation.UNION) },
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = "SUB",
                selected = false,
                tag = "boolean_difference_button",
                onClick = { onTriggerBoolean(BooleanOperation.DIFFERENCE) },
                modifier = Modifier.weight(0.9f),
            )
            HardwareSegmentChip(
                label = "INT",
                selected = false,
                tag = "boolean_intersect_button",
                onClick = { onTriggerBoolean(BooleanOperation.INTERSECT) },
                modifier = Modifier.weight(0.9f),
            )
            if (selectedSolidCount >= 2) {
                HardwareSegmentChip(
                    label = "A↔B",
                    selected = true,
                    activeFill = SignalCoral.copy(alpha = 0.26f),
                    tag = "boolean_swap_button",
                    onClick = onSwapOrder,
                    modifier = Modifier.weight(0.8f),
                )
            }
        }
    }
}

@Composable
private fun ToolParameterInspector(
    uiState: CadEditorUiState,
    onSelectAxis: (TransformAxis) -> Unit,
    onSelectMoveSnap: (Float) -> Unit,
    onSelectRotateSnap: (Float) -> Unit,
    onSelectScaleSnap: (Float) -> Unit,
    onToggleGridSnap: () -> Unit,
    onToggleVertexSnap: () -> Unit,
    onToggleAxisSnap: () -> Unit,
    onExtrudeChange: (Float) -> Unit,
    onFilletChange: (Float) -> Unit,
    onChamferChange: (Float) -> Unit,
    onBeginSliderEdit: () -> Unit,
    onCommitSliderEdit: () -> Unit,
    onResetEdgeBevel: () -> Unit,
    supportsEdgeBevel: (CadObjectDescriptor) -> Boolean,
    maxBevelFor: (CadObjectDescriptor) -> Float,
    onSelectMeasureMode: (MeasureTargetMode) -> Unit,
    onClearMeasurements: () -> Unit,
    onRequestNumericInput: (NumericEditRequest) -> Unit,
    onRevolve: (Float, String) -> Unit,
    onLoft: () -> Unit,
    onSweep: () -> Unit,
    onToggleSection: () -> Unit,
    onSelectSectionAxis: (SectionAxis) -> Unit,
    onSectionOffsetChange: (Float) -> Unit,
    onApplySketchBoolean2D: (BooleanOperation) -> Unit,
    onOpenModifiersTab: () -> Unit,
    onAddSketchConstraint: (SketchConstraintKind, Int, Int, Float) -> Unit,
    onRemoveSketchConstraint: (String) -> Unit,
    onClearSketchConstraints: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = uiState.primarySelected
    val tool = uiState.activeTool

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier,
    ) {
        when (tool) {
            CadTool.MOVE, CadTool.ROTATE, CadTool.SCALE -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TransformAxis.entries.forEach { axis ->
                        val activeCol = when (axis) {
                            TransformAxis.X -> AxisRed.copy(alpha = 0.24f)
                            TransformAxis.Y -> AxisGreen.copy(alpha = 0.24f)
                            TransformAxis.Z -> AxisBlue.copy(alpha = 0.24f)
                            TransformAxis.ALL -> SignalLime
                        }
                        HardwareSegmentChip(
                            label = axis.label,
                            selected = uiState.activeAxis == axis,
                            activeFill = activeCol,
                            onClick = { onSelectAxis(axis) },
                            modifier = Modifier.weight(0.8f),
                        )
                    }
                    if (selected != null) {
                        val currentVal = when (tool) {
                            CadTool.MOVE -> when (uiState.activeAxis) {
                                TransformAxis.X -> selected.posX * 10f
                                TransformAxis.Z -> selected.posZ * 10f
                                else -> selected.posY * 10f
                            }
                            CadTool.ROTATE -> when (uiState.activeAxis) {
                                TransformAxis.X -> selected.rotX
                                TransformAxis.Z -> selected.rotZ
                                else -> selected.rotY
                            }
                            else -> when (uiState.activeAxis) {
                                TransformAxis.X -> selected.scaleX
                                TransformAxis.Z -> selected.scaleZ
                                else -> selected.scaleY
                            }
                        }
                        val unit = when (tool) {
                            CadTool.MOVE -> "mm"
                            CadTool.ROTATE -> "°"
                            else -> "x"
                        }
                        HardwareSegmentChip(
                            label = String.format(Locale.US, "NUM %.1f%s", currentVal, unit),
                            selected = true,
                            activeFill = SignalLime,
                            tag = "numeric_input_chip",
                            onClick = {
                                onRequestNumericInput(
                                    NumericEditRequest(
                                        title = "${tool.label} (${uiState.activeAxis.label})",
                                        unit = unit,
                                        initialValue = currentVal,
                                        onConfirm = { _ -> },
                                    )
                                )
                            },
                            modifier = Modifier.weight(1.7f),
                        )
                    }
                }

                // Snap steps row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    HardwareSegmentChip(
                        label = if (uiState.gridSnap) "SNP" else "FREE",
                        selected = uiState.gridSnap,
                        tag = "param_snap_toggle",
                        onClick = onToggleGridSnap,
                        modifier = Modifier.weight(1f),
                    )
                    when (tool) {
                        CadTool.MOVE -> {
                            HardwareSegmentChip(
                                label = "VTX",
                                selected = uiState.vertexSnap,
                                tag = "param_vtx_snap_toggle",
                                onClick = onToggleVertexSnap,
                                modifier = Modifier.weight(0.8f),
                            )
                            HardwareSegmentChip(
                                label = "AXS",
                                selected = uiState.axisSnapEnabled,
                                tag = "param_axis_snap_toggle",
                                onClick = onToggleAxisSnap,
                                modifier = Modifier.weight(0.8f),
                            )
                            listOf(1f to "1", 2.5f to "2.5", 5f to "5", 10f to "10").forEach { (stepMm, label) ->
                                HardwareSegmentChip(
                                    label = label,
                                    selected = uiState.gridSnap && kotlin.math.abs(uiState.moveSnapMm - stepMm) < 0.01f,
                                    tag = "snap_move_${label}mm",
                                    onClick = { onSelectMoveSnap(stepMm) },
                                    modifier = Modifier.weight(0.75f),
                                )
                            }
                        }
                        CadTool.ROTATE -> {
                            listOf(5f to "5°", 15f to "15°", 45f to "45°", 90f to "90°").forEach { (stepDeg, label) ->
                                HardwareSegmentChip(
                                    label = label,
                                    selected = uiState.gridSnap && kotlin.math.abs(uiState.rotateSnapDeg - stepDeg) < 0.01f,
                                    tag = "snap_rotate_$label",
                                    onClick = { onSelectRotateSnap(stepDeg) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        else -> {
                            listOf(0.1f to "0.1x", 0.25f to "0.25", 0.5f to "0.5x", 1f to "1.0x").forEach { (stepScale, label) ->
                                HardwareSegmentChip(
                                    label = label,
                                    selected = uiState.gridSnap && kotlin.math.abs(uiState.scaleSnapStep - stepScale) < 0.01f,
                                    tag = "snap_scale_$label",
                                    onClick = { onSelectScaleSnap(stepScale) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            CadTool.EXTRUDE -> {
                if (selected == null) {
                    CenteredHint("Select a 2D sketch or 3D solid to adjust height/extrude.")
                } else {
                    val currentH = if (selected.kind.isSketchKind) selected.extrudeHeight else selected.height
                    val maxH = 6f
                    var sliderUndoCaptured by remember(selected.objId) { mutableStateOf(false) }
                    CompactSliderRow(
                        label = if (selected.kind.isSketchKind) "EXT" else "HGT",
                        valueText = String.format(Locale.US, "%.1fmm", currentH * 10f),
                        sliderValue = currentH.coerceIn(0f, maxH),
                        valueRange = 0f..maxH,
                        onSliderChange = { valH ->
                            if (!sliderUndoCaptured) {
                                onBeginSliderEdit()
                                sliderUndoCaptured = true
                            }
                            onExtrudeChange(valH)
                        },
                        onSliderFinished = {
                            sliderUndoCaptured = false
                            onCommitSliderEdit()
                        },
                        onNumericClick = {
                            onRequestNumericInput(
                                NumericEditRequest(
                                    title = if (selected.kind.isSketchKind) "Extrude Distance" else "Solid Height",
                                    unit = "mm",
                                    initialValue = currentH * 10f,
                                    onConfirm = { mm ->
                                        onBeginSliderEdit()
                                        onExtrudeChange((mm / 10f).coerceIn(0f, 12f))
                                        onCommitSliderEdit()
                                    },
                                )
                            )
                        },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(5f, 10f, 15f, 20f, 30f).forEach { mm ->
                            val units = mm / 10f
                            val label = "${mm.toInt()}mm"
                            HardwareSegmentChip(
                                label = label,
                                selected = kotlin.math.abs(currentH - units) < 0.04f,
                                tag = "extrude_preset_$label",
                                onClick = {
                                    onBeginSliderEdit()
                                    onExtrudeChange(units)
                                    onCommitSliderEdit()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            CadTool.FILLET, CadTool.CHAMFER -> {
                val isFillet = tool == CadTool.FILLET
                if (selected == null || !supportsEdgeBevel(selected)) {
                    CenteredHint("Select a Box, Cylinder, Cone, or Extrusion to ${if (isFillet) "fillet" else "chamfer"} edges.")
                } else {
                    val maxB = maxBevelFor(selected)
                    val curVal = if (isFillet) selected.filletRadius else selected.chamferAmount
                    var sliderUndoCaptured by remember(tool, selected.objId) { mutableStateOf(false) }

                    CompactSliderRow(
                        label = if (isFillet) "FIL" else "CHM",
                        valueText = String.format(Locale.US, "%.1fmm", curVal * 10f),
                        sliderValue = curVal.coerceIn(0f, maxB),
                        valueRange = 0f..maxB,
                        onSliderChange = { newVal ->
                            if (!sliderUndoCaptured) {
                                onBeginSliderEdit()
                                sliderUndoCaptured = true
                            }
                            if (isFillet) onFilletChange(newVal) else onChamferChange(newVal)
                        },
                        onSliderFinished = {
                            sliderUndoCaptured = false
                            onCommitSliderEdit()
                        },
                        onNumericClick = {
                            onRequestNumericInput(
                                NumericEditRequest(
                                    title = if (isFillet) "Fillet Radius" else "Chamfer Width",
                                    unit = "mm",
                                    initialValue = curVal * 10f,
                                    onConfirm = { mm ->
                                        onBeginSliderEdit()
                                        val clamped = (mm / 10f).coerceIn(0f, maxB)
                                        if (isFillet) onFilletChange(clamped) else onChamferChange(clamped)
                                        onCommitSliderEdit()
                                    },
                                )
                            )
                        },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        HardwareSegmentChip(
                            label = "0mm",
                            selected = curVal <= 0.005f,
                            tag = "bevel_reset_button",
                            onClick = onResetEdgeBevel,
                            modifier = Modifier.weight(1f),
                        )
                        listOf(1f, 2f, 3.5f, 5f).forEach { mm ->
                            val units = (mm / 10f).coerceAtMost(maxB)
                            val label = if (mm % 1f == 0f) "${mm.toInt()}mm" else "${mm}mm"
                            HardwareSegmentChip(
                                label = label,
                                selected = kotlin.math.abs(curVal - units) < 0.015f && curVal > 0.005f,
                                tag = "${tool.name.lowercase()}_preset_$label",
                                onClick = {
                                    onBeginSliderEdit()
                                    if (isFillet) onFilletChange(units) else onChamferChange(units)
                                    onCommitSliderEdit()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            CadTool.REVOLVE -> {
                var revAngle by remember(selected?.objId) {
                    mutableStateOf(selected?.takeIf { it.kind == CadKind.REVOLVE }?.revolveAngleDeg ?: 360f)
                }
                var revAxis by remember(selected?.objId) {
                    mutableStateOf(selected?.takeIf { it.kind == CadKind.REVOLVE }?.revolveAxis ?: "Y")
                }
                CompactSliderRow(
                    label = "REV",
                    valueText = "${revAngle.toInt()}°",
                    sliderValue = revAngle.coerceIn(10f, 360f),
                    valueRange = 10f..360f,
                    onSliderChange = { revAngle = it },
                    onSliderFinished = {},
                    onNumericClick = {},
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Y", "X").forEach { ax ->
                        HardwareSegmentChip(
                            label = "$ax AX",
                            selected = revAxis == ax,
                            tag = "revolve_axis_${ax.lowercase()}",
                            onClick = { revAxis = ax },
                            modifier = Modifier.weight(0.85f),
                        )
                    }
                    listOf(90f, 180f, 360f).forEach { deg ->
                        HardwareSegmentChip(
                            label = "${deg.toInt()}°",
                            selected = kotlin.math.abs(revAngle - deg) < 2f,
                            tag = "revolve_deg_${deg.toInt()}",
                            onClick = { revAngle = deg },
                            modifier = Modifier.weight(0.85f),
                        )
                    }
                    HardwareSegmentChip(
                        label = "REVOLVE",
                        selected = true,
                        activeFill = SignalLime,
                        tag = "apply_revolve_button",
                        onClick = { onRevolve(revAngle, revAxis) },
                        modifier = Modifier.weight(1.3f),
                    )
                }
            }

            CadTool.LOFT -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text(
                        text = if (uiState.selectedSketchIds.size >= 2) {
                            "${uiState.selectedSketchIds.size} profiles selected — ready to skin"
                        } else {
                            "Select 2+ sketches or tap LOFT SOLID for sample transition."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onLoft,
                        colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = InkPrimary),
                        border = BorderStroke(1.dp, HardwareOutline),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("apply_loft_button"),
                    ) {
                        Text("LOFT SOLID", fontWeight = FontWeight.Bold)
                    }
                }
            }

            CadTool.SWEEP -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text(
                        text = "Sweeps active 2D profile along twist-free Bishop frames.",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onSweep,
                        colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = InkPrimary),
                        border = BorderStroke(1.dp, HardwareOutline),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("apply_sweep_button"),
                    ) {
                        Text("SWEEP RAIL", fontWeight = FontWeight.Bold)
                    }
                }
            }

            CadTool.SECTION -> {
                val offsetMm = uiState.sectionOffsetUnits * 10f
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    HardwareSegmentChip(
                        label = if (uiState.sectionEnabled) "CUT ON" else "CUT OFF",
                        selected = uiState.sectionEnabled,
                        activeFill = SignalCoral.copy(alpha = 0.28f),
                        tag = "section_panel_toggle",
                        onClick = onToggleSection,
                        modifier = Modifier.weight(1.1f),
                    )
                    SectionAxis.entries.forEach { ax ->
                        HardwareSegmentChip(
                            label = ax.label,
                            selected = uiState.sectionAxis == ax,
                            tag = "section_axis_${ax.name.lowercase()}",
                            onClick = { onSelectSectionAxis(ax) },
                            modifier = Modifier.weight(0.8f),
                        )
                    }
                    uiState.sectionResult?.let { sec ->
                        HardwareReadoutPill(
                            label = "AREA",
                            value = String.format(Locale.US, "%.0fmm²", sec.areaMm2),
                        )
                    }
                }
                CompactSliderRow(
                    label = "POS",
                    valueText = String.format(Locale.US, "%.1fmm", offsetMm),
                    sliderValue = offsetMm.coerceIn(-40f, 40f),
                    valueRange = -40f..40f,
                    onSliderChange = onSectionOffsetChange,
                    onSliderFinished = {},
                    onNumericClick = {},
                )
            }

            CadTool.MEASURE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    MeasureTargetMode.entries.forEach { mode ->
                        val short = when (mode) {
                            MeasureTargetMode.AUTO -> "AUTO"
                            MeasureTargetMode.VERTEX -> "VTX"
                            MeasureTargetMode.FACE -> "FACE"
                            MeasureTargetMode.ANGLE_3PT -> "ANG3"
                        }
                        HardwareSegmentChip(
                            label = short,
                            selected = uiState.measureTargetMode == mode,
                            tag = "measure_mode_${mode.name.lowercase()}",
                            onClick = { onSelectMeasureMode(mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (uiState.measurePicks.isNotEmpty()) {
                        HardwareSegmentChip(
                            label = "CLR(${uiState.measurePicks.size})",
                            selected = true,
                            activeFill = SignalCoral.copy(alpha = 0.28f),
                            tag = "measure_clear_button",
                            onClick = onClearMeasurements,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                val picks = uiState.measurePicks
                val readout = uiState.measureReadout
                if (picks.isEmpty() || readout == null) {
                    CenteredHint("Tap vertices or faces in the 3D viewfinder to measure distance, angle, or wall thickness.")
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("measure_readout_row"),
                    ) {
                        readout.distanceMm?.let {
                            HardwareReadoutPill(if (picks.size >= 3) "P1–3" else "DIST", String.format(Locale.US, "%.2fmm", it), modifier = Modifier.weight(1f))
                        }
                        readout.angleDeg?.let {
                            HardwareReadoutPill("ANG", String.format(Locale.US, "%.1f°", it), modifier = Modifier.weight(1f))
                        }
                        readout.wallThicknessAMm?.let {
                            HardwareReadoutPill("WALL", String.format(Locale.US, "%.2fmm", it), modifier = Modifier.weight(1f))
                        }
                        if (readout.distanceMm == null && readout.angleDeg == null && readout.wallThicknessAMm == null && picks.size == 1) {
                            val pt = picks.first().point
                            HardwareReadoutPill(
                                label = if (picks.first().kind == MeasurePickKind.FACE) "FACE" else "VTX",
                                value = String.format(Locale.US, "%.1f, %.1f, %.1fmm", pt.x * 10f, pt.y * 10f, pt.z * 10f),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            else -> {
                // SELECT / Contextual Inspector (zero-scroll)
                val selectedSketchCount = uiState.selectedSketchIds.size
                val solidObjs = uiState.selectedSolidIds.mapNotNull { id -> uiState.objects.firstOrNull { it.objId == id } }

                if (selectedSketchCount >= 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("2D BOOL", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = InkSecondary, modifier = Modifier.align(Alignment.CenterVertically))
                        BooleanOperation.entries.forEach { op ->
                            HardwareSegmentChip(
                                label = op.label.uppercase(),
                                selected = false,
                                tag = "polybool_2d_${op.name.lowercase()}",
                                onClick = { onApplySketchBoolean2D(op) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                } else if (solidObjs.size >= 2) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        HardwareReadoutPill("A", solidObjs.first().name, modifier = Modifier.weight(1f))
                        HardwareReadoutPill("B", if (solidObjs.size == 2) solidObjs[1].name else "+${solidObjs.size - 1}", accent = SignalCoral, modifier = Modifier.weight(1f))
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = selected?.name?.uppercase() ?: "TAP OBJECT IN VIEWFINDER",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected != null) {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%.0f×%.0f×%.0f mm",
                                    selected.width * 10f,
                                    (if (selected.kind.isSketchKind) selected.extrudeHeight else selected.height) * 10f,
                                    selected.depth * 10f,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSecondary,
                            )
                        }
                    }
                }

                if (selected != null && selected.kind.isSketchKind && selected.kind != CadKind.SKETCH_TEXT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        SketchConstraintKind.entries.forEach { kind ->
                            HardwareSegmentChip(
                                label = kind.shortBadge,
                                selected = selected.sketchConstraints.any { it.kind == kind },
                                tag = "constraint_${kind.id}",
                                onClick = {
                                    if (kind == SketchConstraintKind.FIXED_LENGTH || kind == SketchConstraintKind.FIXED_RADIUS) {
                                        val defaultMm = if (kind == SketchConstraintKind.FIXED_RADIUS) {
                                            CadUnits.toMm(selected.radius).coerceAtLeast(5f)
                                        } else {
                                            20f
                                        }
                                        onRequestNumericInput(
                                            NumericEditRequest(
                                                title = kind.label,
                                                unit = "mm",
                                                initialValue = defaultMm,
                                                onConfirm = { mm -> onAddSketchConstraint(kind, 0, -1, mm) },
                                            )
                                        )
                                    } else {
                                        onAddSketchConstraint(kind, 0, -1, 0f)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (selected.sketchConstraints.isNotEmpty()) {
                            HardwareSegmentChip(
                                label = "CLR",
                                selected = false,
                                tag = "constraint_clear",
                                onClick = onClearSketchConstraints,
                                modifier = Modifier.weight(0.8f),
                            )
                        }
                    }
                } else {
                    val diag = uiState.sceneDiagnostics
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        HardwareReadoutPill("VOL", String.format(Locale.US, "%.0fmm³", diag.volumeMm3), modifier = Modifier.weight(1f))
                        HardwareReadoutPill("MESH", if (diag.isWatertight) "SOLID ${diag.triangleCount}△" else "OPEN ${diag.triangleCount}△", accent = if (diag.isWatertight) AxisGreen else SignalCoral, modifier = Modifier.weight(1.2f))
                        if (selected != null && (uiState.meshes[selected.objId]?.triangles?.isNotEmpty() == true)) {
                            HardwareSegmentChip(
                                label = if (selected.parametricSpec != null) "TREE*" else "MODS",
                                selected = selected.parametricSpec != null,
                                activeFill = BlueprintPeriwinkle.copy(alpha = 0.22f),
                                tag = "open_modifiers_sheet_button",
                                onClick = onOpenModifiersTab,
                                modifier = Modifier.weight(0.85f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    valueText: String,
    sliderValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onSliderChange: (Float) -> Unit,
    onSliderFinished: () -> Unit,
    onNumericClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = InkPrimary)
        Slider(
            value = sliderValue,
            onValueChange = onSliderChange,
            onValueChangeFinished = onSliderFinished,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = InkPrimary,
                activeTrackColor = SignalLime,
                inactiveTrackColor = HardwareHairline,
            ),
            modifier = Modifier
                .weight(1f)
                .height(24.dp),
        )
        Surface(
            shape = RoundedCornerShape(5.dp),
            color = HardwareWell,
            border = BorderStroke(1.dp, HardwareOutline),
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .clickable(onClick = onNumericClick),
        ) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = InkPrimary,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun CenteredHint(text: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun NumericInputDialog(
    request: NumericEditRequest,
    onDismiss: () -> Unit,
    onApply: (Float) -> Unit,
) {
    var input by remember(request) {
        mutableStateOf(String.format(Locale.US, "%.2f", request.initialValue))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HardwareCard,
        title = { Text(request.title, color = InkPrimary) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Value (${request.unit})") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = input.toFloatOrNull()
                    if (parsed != null) onApply(parsed)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = InkPrimary),
                border = BorderStroke(1.dp, HardwareOutline),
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
 * Compact zero-scroll Mesh Export inspector embedded cleanly inside STUDIO -> EXPORT.
 */
@Composable
fun ExportDeckSection(
    projectName: String,
    triangleCount: Int,
    diagnostics: KernelMeshDiagnostics,
    onSaveToDevice: (ExportFormat) -> Unit,
    onShareFile: (ExportFormat) -> Unit,
) {
    var selectedFormat by remember { mutableStateOf(ExportFormat.STL_BINARY) }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            HardwareReadoutPill("TRI", "$triangleCount", modifier = Modifier.weight(0.9f))
            HardwareReadoutPill("VOL", String.format(Locale.US, "%.0fmm³", diagnostics.volumeMm3), modifier = Modifier.weight(1.1f))
            HardwareReadoutPill("MESH", if (diagnostics.isWatertight) "SOLID" else "OPEN", accent = if (diagnostics.isWatertight) AxisGreen else SignalCoral, modifier = Modifier.weight(0.9f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            ExportFormat.entries.forEach { fmt ->
                val short = when (fmt) {
                    ExportFormat.STL_BINARY -> "STL-B"
                    ExportFormat.STL_ASCII -> "STL-A"
                    ExportFormat.OBJ -> "OBJ"
                    ExportFormat.THREE_MF -> "3MF"
                    ExportFormat.GLB -> "GLB"
                }
                HardwareSegmentChip(
                    label = short,
                    selected = selectedFormat == fmt,
                    activeFill = SignalLime,
                    onClick = { selectedFormat = fmt },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = HardwareCard,
            border = BorderStroke(1.dp, HardwareHairline),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(10.dp),
            ) {
                Text(
                    text = "${selectedFormat.label.uppercase()} · 1 unit = 10 mm" +
                        if (selectedFormat == ExportFormat.STL_BINARY) " · ${MeshExporter.expectedBinaryStlBytes(triangleCount)}B" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSaveToDevice(selectedFormat) },
                        colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = InkPrimary),
                        border = BorderStroke(1.dp, HardwareOutline),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .testTag("export_save_${selectedFormat.name.lowercase()}"),
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("SAVE .${selectedFormat.extension.uppercase()}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { onShareFile(selectedFormat) },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, HardwareOutline),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(38.dp),
                    ) {
                        Icon(Icons.Rounded.Share, null, tint = InkPrimary, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("SHARE", style = MaterialTheme.typography.labelSmall, color = InkPrimary)
                    }
                }
            }
        }
    }
}
