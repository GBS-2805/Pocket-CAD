package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cad.BooleanOperation
import com.example.cad.ExportFormat
import com.example.cad.KernelMeshDiagnostics
import com.example.cad.MeasurePickKind
import com.example.cad.MeasureTargetMode
import com.example.cad.MeshExporter
import com.example.cad.SectionAxis
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.ContinuityGrade
import com.example.data.SketchPlane
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.StudioCarbon
import com.example.ui.theme.StudioElevated
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioTextSecondary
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

@Composable
fun ToolParameterBar(
    uiState: CadEditorUiState,
    onSelectTool: (CadTool) -> Unit,
    onSelectAxis: (TransformAxis) -> Unit,
    onSelectMoveSnap: (Float) -> Unit,
    onSelectRotateSnap: (Float) -> Unit,
    onSelectScaleSnap: (Float) -> Unit,
    onToggleGridSnap: () -> Unit,
    onToggleVertexSnap: () -> Unit,
    onToggleAxisSnap: () -> Unit,
    onSelectSketchPlane: (SketchPlane) -> Unit,
    onAlignSketchView: () -> Unit,
    onFinishPolyline: () -> Unit,
    onClearPolyline: () -> Unit,
    onExtrudeChange: (Float) -> Unit,
    onFilletChange: (Float) -> Unit,
    onChamferChange: (Float) -> Unit,
    onBeginSliderEdit: () -> Unit,
    onCommitSliderEdit: () -> Unit = {},
    onResetEdgeBevel: () -> Unit,
    supportsEdgeBevel: (CadObjectDescriptor) -> Boolean,
    maxBevelFor: (CadObjectDescriptor) -> Float,
    onSelectMeasureMode: (MeasureTargetMode) -> Unit,
    onClearMeasurements: () -> Unit,
    onRequestNumericInput: (NumericEditRequest) -> Unit,
    onClearFacePlane: () -> Unit = {},
    onCreateTextSketch: (String, Float) -> Unit = { _, _ -> },
    onRevolve: (Float, String) -> Unit = { _, _ -> },
    onLoft: () -> Unit = {},
    onSweep: () -> Unit = {},
    onToggleSection: () -> Unit = {},
    onSelectSectionAxis: (SectionAxis) -> Unit = {},
    onSectionOffsetChange: (Float) -> Unit = {},
    onApplySketchBoolean2D: (BooleanOperation) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val selected = uiState.primarySelected
    val tool = uiState.activeTool

    val showBar = tool != CadTool.SELECT || selected != null || uiState.customSketchPlaneFrame != null || uiState.sectionEnabled
    if (!showBar) return

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioCarbon.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, StudioOutline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            uiState.customSketchPlaneFrame?.let { faceFrame ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = PrecisionAmber.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, PrecisionAmber.copy(alpha = 0.7f)),
                    ) {
                        Text(
                            text = "FACE PLANE · ${faceFrame.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = PrecisionAmber,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = StudioElevated,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier
                            .clickable(onClick = onClearFacePlane)
                            .testTag("clear_face_plane_button"),
                    ) {
                        Text(
                            text = "Reset Plane",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            when (tool) {
                CadTool.MOVE, CadTool.ROTATE, CadTool.SCALE -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = tool.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                        )
                        TransformAxis.entries.forEach { axis ->
                            val axisColor = when (axis) {
                                TransformAxis.X -> AxisRed
                                TransformAxis.Y -> AxisGreen
                                TransformAxis.Z -> AxisBlue
                                TransformAxis.ALL -> ElectricCyan
                            }
                            val active = uiState.activeAxis == axis
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (active) axisColor.copy(alpha = 0.22f) else StudioElevated,
                                border = BorderStroke(1.dp, if (active) axisColor else StudioOutline),
                                modifier = Modifier.clickable { onSelectAxis(axis) },
                            ) {
                                Text(
                                    text = axis.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) axisColor else StudioTextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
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
                                CadTool.SCALE -> when (uiState.activeAxis) {
                                    TransformAxis.X -> selected.scaleX
                                    TransformAxis.Z -> selected.scaleZ
                                    else -> selected.scaleY
                                }
                                else -> 0f
                            }
                            val unit = when (tool) {
                                CadTool.MOVE -> "mm"
                                CadTool.ROTATE -> "°"
                                CadTool.SCALE -> "x"
                                else -> ""
                            }
                            val openNumericPrompt = {
                                onRequestNumericInput(
                                    NumericEditRequest(
                                        title = "${tool.label} (${uiState.activeAxis.label})",
                                        unit = unit,
                                        initialValue = currentVal,
                                        onConfirm = { _ -> },
                                    )
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = PrecisionAmber.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, PrecisionAmber.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .clickable(onClick = openNumericPrompt)
                                        .testTag("numeric_input_chip"),
                                ) {
                                    Text(
                                        text = "NUM",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = PrecisionAmber,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                                NumericPill(
                                    text = String.format(Locale.US, "%.1f %s", currentVal, unit),
                                    onClick = openNumericPrompt,
                                )
                            }
                        }
                    }

                    // Snap increment selector row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (uiState.gridSnap) PrecisionAmber.copy(alpha = 0.2f) else StudioElevated,
                            border = BorderStroke(
                                1.dp,
                                if (uiState.gridSnap) PrecisionAmber else StudioOutline,
                            ),
                            modifier = Modifier
                                .clickable(onClick = onToggleGridSnap)
                                .testTag("param_snap_toggle"),
                        ) {
                            Text(
                                text = if (uiState.gridSnap) "SNAP ON" else "SNAP OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.gridSnap) PrecisionAmber else StudioTextSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            )
                        }

                        when (tool) {
                            CadTool.MOVE -> {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (uiState.vertexSnap) PrecisionAmber.copy(alpha = 0.2f) else StudioElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (uiState.vertexSnap) PrecisionAmber else StudioOutline,
                                    ),
                                    modifier = Modifier
                                        .clickable(onClick = onToggleVertexSnap)
                                        .testTag("param_vtx_snap_toggle"),
                                ) {
                                    Text(
                                        text = if (uiState.vertexSnap) "VTX" else "NO VTX",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (uiState.vertexSnap) PrecisionAmber else StudioTextSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (uiState.axisSnapEnabled) AxisGreen.copy(alpha = 0.2f) else StudioElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (uiState.axisSnapEnabled) AxisGreen else StudioOutline,
                                    ),
                                    modifier = Modifier
                                        .clickable(onClick = onToggleAxisSnap)
                                        .testTag("param_axis_snap_toggle"),
                                ) {
                                    Text(
                                        text = if (uiState.axisSnapEnabled) "AXIS" else "FREE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (uiState.axisSnapEnabled) AxisGreen else StudioTextSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                                val presets = listOf(1f to "1mm", 2.5f to "2.5mm", 5f to "5mm", 10f to "10mm")
                                presets.forEach { (stepMm, label) ->
                                    val selectedStep = uiState.gridSnap && kotlin.math.abs(uiState.moveSnapMm - stepMm) < 0.01f
                                    SnapStepChip(
                                        label = label,
                                        selected = selectedStep,
                                        tag = "snap_move_$label",
                                        onClick = { onSelectMoveSnap(stepMm) },
                                    )
                                }
                            }
                            CadTool.ROTATE -> {
                                val presets = listOf(5f to "5°", 15f to "15°", 45f to "45°", 90f to "90°")
                                presets.forEach { (stepDeg, label) ->
                                    val selectedStep = uiState.gridSnap && kotlin.math.abs(uiState.rotateSnapDeg - stepDeg) < 0.01f
                                    SnapStepChip(
                                        label = label,
                                        selected = selectedStep,
                                        tag = "snap_rotate_$label",
                                        onClick = { onSelectRotateSnap(stepDeg) },
                                    )
                                }
                            }
                            CadTool.SCALE -> {
                                val presets = listOf(0.1f to "0.1x", 0.25f to "0.25x", 0.5f to "0.5x", 1f to "1.0x")
                                presets.forEach { (stepScale, label) ->
                                    val selectedStep = uiState.gridSnap && kotlin.math.abs(uiState.scaleSnapStep - stepScale) < 0.01f
                                    SnapStepChip(
                                        label = label,
                                        selected = selectedStep,
                                        tag = "snap_scale_$label",
                                        onClick = { onSelectScaleSnap(stepScale) },
                                    )
                                }
                            }
                            else -> Unit
                        }
                    }
                }

                CadTool.SKETCH_RECT,
                CadTool.SKETCH_CIRCLE,
                CadTool.SKETCH_POLYLINE,
                CadTool.SKETCH_ARC,
                CadTool.SKETCH_SPLINE -> {
                    val pointCount = uiState.draftSketchPoints.size + uiState.draftCurveControlPoints.size
                    val canFinish = when (tool) {
                        CadTool.SKETCH_SPLINE -> (uiState.draftSketchPoints.size + uiState.draftCurveControlPoints.size) >= 3
                        CadTool.SKETCH_ARC -> uiState.draftSketchPoints.size >= 3
                        CadTool.SKETCH_POLYLINE -> uiState.draftSketchPoints.size >= 3
                        else -> false
                    }

                    // Row 1: 2D Curve Drawing Tool Selector + Finish / Clear Actions
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        val sketchTools = listOf(
                            CadTool.SKETCH_POLYLINE to "sketch_tool_line",
                            CadTool.SKETCH_CIRCLE to "sketch_tool_circle",
                            CadTool.SKETCH_ARC to "sketch_tool_arc",
                            CadTool.SKETCH_SPLINE to "sketch_tool_spline",
                            CadTool.SKETCH_RECT to "sketch_tool_rect",
                        )
                        sketchTools.forEach { (curveTool, tag) ->
                            SnapStepChip(
                                label = curveTool.label,
                                selected = tool == curveTool,
                                tag = tag,
                                onClick = { onSelectTool(curveTool) },
                            )
                        }
                        if (pointCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = StudioElevated,
                                border = BorderStroke(1.dp, StudioOutline),
                                modifier = Modifier
                                    .clickable(onClick = onClearPolyline)
                                    .testTag("sketch_clear_button"),
                            ) {
                                Text(
                                    text = "Clear",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                        if (tool.isCurveTapTool) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (canFinish) ElectricCyan else StudioElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (canFinish) ElectricCyan else StudioOutline,
                                ),
                                modifier = Modifier
                                    .clickable(enabled = canFinish, onClick = onFinishPolyline)
                                    .testTag("sketch_finish_button"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = if (canFinish) Color(0xFF041318) else StudioTextSecondary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (pointCount > 0) "Finish ($pointCount)" else "Finish",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (canFinish) Color(0xFF041318) else StudioTextSecondary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }

                    // Row 2: 2D Sketch Plane selector, 2D Ortho View, Snapping & Grid Cell Step
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = "PLANE",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                        )
                        SketchPlane.entries.forEach { plane ->
                            val active = uiState.sketchPlane == plane
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (active) ElectricCyan.copy(alpha = 0.2f) else StudioElevated,
                                border = BorderStroke(1.dp, if (active) ElectricCyan else StudioOutline),
                                modifier = Modifier
                                    .clickable { onSelectSketchPlane(plane) }
                                    .testTag("sketch_plane_${plane.id.lowercase()}"),
                            ) {
                                Text(
                                    text = plane.id,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) ElectricCyan else StudioTextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PrecisionAmber.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, PrecisionAmber.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .clickable(onClick = onAlignSketchView)
                                .testTag("sketch_align_2d_button"),
                        ) {
                            Text(
                                text = "2D View",
                                style = MaterialTheme.typography.labelSmall,
                                color = PrecisionAmber,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (uiState.vertexSnap) PrecisionAmber.copy(alpha = 0.2f) else StudioElevated,
                            border = BorderStroke(1.dp, if (uiState.vertexSnap) PrecisionAmber else StudioOutline),
                            modifier = Modifier.clickable(onClick = onToggleVertexSnap),
                        ) {
                            Text(
                                text = if (uiState.vertexSnap) "VTX ON" else "VTX OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.vertexSnap) PrecisionAmber else StudioTextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (uiState.axisSnapEnabled) AxisGreen.copy(alpha = 0.2f) else StudioElevated,
                            border = BorderStroke(1.dp, if (uiState.axisSnapEnabled) AxisGreen else StudioOutline),
                            modifier = Modifier.clickable(onClick = onToggleAxisSnap),
                        ) {
                            Text(
                                text = if (uiState.axisSnapEnabled) "AXIS ON" else "AXIS OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.axisSnapEnabled) AxisGreen else StudioTextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                        val presets = listOf(1f to "1mm", 2.5f to "2.5mm", 5f to "5mm", 10f to "10mm")
                        presets.forEach { (stepMm, label) ->
                            val selectedStep = uiState.gridSnap && kotlin.math.abs(uiState.moveSnapMm - stepMm) < 0.01f
                            SnapStepChip(
                                label = label,
                                selected = selectedStep,
                                tag = "sketch_snap_$label",
                                onClick = { onSelectMoveSnap(stepMm) },
                            )
                        }
                    }

                    Text(
                        text = when {
                            tool == CadTool.SKETCH_ARC && uiState.draftCurveControlPoints.isEmpty() && uiState.draftSketchPoints.isEmpty() ->
                                "Tap 3 points on the 2D grid (Start → Mid → End) to draw an arc"
                            tool == CadTool.SKETCH_ARC && uiState.draftCurveControlPoints.isEmpty() ->
                                "Tap Mid and End on 2D grid to chain an arc onto your profile"
                            tool == CadTool.SKETCH_ARC && uiState.draftCurveControlPoints.size == 1 ->
                                "Arc 1/3 placed — tap midpoint on arc"
                            tool == CadTool.SKETCH_ARC ->
                                "Arc 2/3 placed — tap arc end point"
                            tool == CadTool.SKETCH_SPLINE ->
                                "Tap spline control points on 2D grid, then tap Finish (or tap start to close)"
                            tool == CadTool.SKETCH_POLYLINE ->
                                "Tap points on 2D grid (tap start point or Finish to close & extrude)"
                            else -> tool.shortHint
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                CadTool.EXTRUDE -> {
                    if (selected != null) {
                        val currentH = if (selected.kind.isSketchKind) selected.extrudeHeight else selected.height
                        val maxH = 6f
                        var sliderUndoCaptured by remember(selected.objId) { mutableStateOf(false) }
                        ParameterSliderRow(
                            label = if (selected.kind.isSketchKind) "EXTRUDE" else "HEIGHT",
                            valueMm = currentH * 10f,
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            val presetsMm = listOf(5f, 10f, 15f, 20f, 30f)
                            presetsMm.forEach { mm ->
                                val units = mm / 10f
                                val selectedMatch = kotlin.math.abs(currentH - units) < 0.04f
                                val label = "${mm.toInt()}mm"
                                SnapStepChip(
                                    label = label,
                                    selected = selectedMatch,
                                    tag = "extrude_preset_$label",
                                    onClick = {
                                        onBeginSliderEdit()
                                        onExtrudeChange(units)
                                        onCommitSliderEdit()
                                    },
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Select a sketch or solid to extrude",
                            style = MaterialTheme.typography.labelSmall,
                            color = PrecisionAmber,
                        )
                    }
                }

                CadTool.FILLET, CadTool.CHAMFER -> {
                    val isFillet = tool == CadTool.FILLET
                    val accent = if (isFillet) ElectricCyan else PrecisionAmber
                    if (selected == null) {
                        Text(
                            text = if (isFillet) {
                                "Select a box, cylinder, cone, or extrusion to round edges"
                            } else {
                                "Select a box, cylinder, cone, or extrusion to bevel edges"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = PrecisionAmber,
                        )
                    } else if (!supportsEdgeBevel(selected)) {
                        Text(
                            text = "${selected.kind.label} has no parametric sharp edges — select a Box, Cylinder, Cone, or Extrusion",
                            style = MaterialTheme.typography.labelSmall,
                            color = PrecisionAmber,
                        )
                    } else {
                        val maxB = maxBevelFor(selected)
                        val curVal = if (isFillet) selected.filletRadius else selected.chamferAmount
                        var sliderUndoCaptured by remember(tool, selected.objId) { mutableStateOf(false) }

                        ParameterSliderRow(
                            label = if (isFillet) "FILLET R" else "CHAMFER",
                            valueMm = curVal * 10f,
                            sliderValue = curVal.coerceIn(0f, maxB),
                            valueRange = 0f..maxB,
                            accent = accent,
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

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (curVal <= 0.005f) accent.copy(alpha = 0.2f) else StudioElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (curVal <= 0.005f) accent else StudioOutline,
                                ),
                                modifier = Modifier
                                    .clickable(onClick = onResetEdgeBevel)
                                    .testTag("bevel_reset_button"),
                            ) {
                                Text(
                                    text = "0 mm",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (curVal <= 0.005f) accent else StudioTextSecondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                )
                            }

                            val presetsMm = listOf(1f, 2f, 3.5f, 5f)
                            presetsMm.forEach { mm ->
                                val units = mm / 10f
                                if (units <= maxB + 0.02f) {
                                    val clampedUnits = units.coerceAtMost(maxB)
                                    val isMatch = kotlin.math.abs(curVal - clampedUnits) < 0.015f
                                    val label = if (mm % 1f == 0f) "${mm.toInt()}mm" else "${mm}mm"
                                    SnapStepChip(
                                        label = label,
                                        selected = isMatch,
                                        tag = "${tool.name.lowercase()}_preset_$label",
                                        onClick = {
                                            onBeginSliderEdit()
                                            if (isFillet) onFilletChange(clampedUnits) else onChamferChange(clampedUnits)
                                            onCommitSliderEdit()
                                        },
                                    )
                                }
                            }

                            val continuity = if (isFillet) ContinuityGrade.G1_APPROX else ContinuityGrade.G0_CHAMFER
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = accent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                            ) {
                                Text(
                                    text = continuity.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                )
                            }

                            Text(
                                text = "Drag solid to bevel",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }

                CadTool.SKETCH_TEXT -> {
                    var textDraft by remember(selected?.objId) {
                        mutableStateOf(
                            selected?.takeIf { it.kind == CadKind.SKETCH_TEXT }?.sketchText?.ifBlank { uiState.sketchTextDraft }
                                ?: uiState.sketchTextDraft
                        )
                    }
                    var textSizeMm by remember(selected?.objId) {
                        mutableStateOf(
                            selected?.takeIf { it.kind == CadKind.SKETCH_TEXT }?.textSizeMm ?: uiState.sketchTextSizeMm
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = textDraft,
                            onValueChange = { if (it.length <= 32) textDraft = it },
                            label = { Text("Vector Text") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sketch_text_input"),
                        )
                        Button(
                            onClick = { onCreateTextSketch(textDraft, textSizeMm) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = Color(0xFF041318),
                            ),
                            modifier = Modifier.testTag("stamp_text_button"),
                        ) {
                            Text(if (selected?.kind == CadKind.SKETCH_TEXT) "Update" else "Stamp")
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Text("SIZE", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                        listOf(10f, 16f, 24f, 32f).forEach { mm ->
                            SnapStepChip(
                                label = "${mm.toInt()}mm",
                                selected = kotlin.math.abs(textSizeMm - mm) < 0.5f,
                                tag = "text_size_${mm.toInt()}",
                                onClick = { textSizeMm = mm },
                            )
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("REVOLVE", style = MaterialTheme.typography.labelSmall, color = PrecisionAmber)
                        Slider(
                            value = revAngle.coerceIn(10f, 360f),
                            onValueChange = { revAngle = it },
                            valueRange = 10f..360f,
                            colors = SliderDefaults.colors(
                                thumbColor = PrecisionAmber,
                                activeTrackColor = PrecisionAmber,
                                inactiveTrackColor = StudioOutline,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${revAngle.toInt()}°",
                            style = MaterialTheme.typography.labelMedium,
                            color = PrecisionAmber,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        listOf("Y", "X").forEach { ax ->
                            SnapStepChip(
                                label = "$ax Axis",
                                selected = revAxis == ax,
                                tag = "revolve_axis_${ax.lowercase()}",
                                onClick = { revAxis = ax },
                            )
                        }
                        listOf(90f, 180f, 360f).forEach { deg ->
                            SnapStepChip(
                                label = "${deg.toInt()}°",
                                selected = kotlin.math.abs(revAngle - deg) < 2f,
                                tag = "revolve_deg_${deg.toInt()}",
                                onClick = { revAngle = deg },
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Button(
                            onClick = { onRevolve(revAngle, revAxis) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PrecisionAmber,
                                contentColor = Color(0xFF041318),
                            ),
                            modifier = Modifier.testTag("apply_revolve_button"),
                        ) {
                            Text("Revolve")
                        }
                    }
                }

                CadTool.LOFT -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "LOFT SURFACE",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                            )
                            Text(
                                text = if (uiState.selectedSketchIds.size >= 2) {
                                    "${uiState.selectedSketchIds.size} profiles selected — ready to skin"
                                } else {
                                    "Select 1–2+ closed sketches or tap Loft Solid for sample transition"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary,
                            )
                        }
                        Button(
                            onClick = onLoft,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = Color(0xFF041318),
                            ),
                            modifier = Modifier.testTag("apply_loft_button"),
                        ) {
                            Text("Loft Solid")
                        }
                    }
                }

                CadTool.SWEEP -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "BISHOP RAIL SWEEP",
                                style = MaterialTheme.typography.labelSmall,
                                color = AxisGreen,
                            )
                            Text(
                                text = "Sweeps active 2D profile along twist-free 3D Bishop frames",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary,
                            )
                        }
                        Button(
                            onClick = onSweep,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AxisGreen,
                                contentColor = Color(0xFF041318),
                            ),
                            modifier = Modifier.testTag("apply_sweep_button"),
                        ) {
                            Text("Sweep Rail")
                        }
                    }
                }

                CadTool.SECTION -> {
                    val offsetMm = uiState.sectionOffsetUnits * 10f
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (uiState.sectionEnabled) PrecisionAmber.copy(alpha = 0.22f) else StudioElevated,
                            border = BorderStroke(1.dp, if (uiState.sectionEnabled) PrecisionAmber else StudioOutline),
                            modifier = Modifier
                                .clickable(onClick = onToggleSection)
                                .testTag("section_panel_toggle"),
                        ) {
                            Text(
                                text = if (uiState.sectionEnabled) "CUT ON" else "CUT OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.sectionEnabled) PrecisionAmber else StudioTextSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            )
                        }
                        SectionAxis.entries.forEach { ax ->
                            SnapStepChip(
                                label = "${ax.label} Plane",
                                selected = uiState.sectionAxis == ax,
                                tag = "section_axis_${ax.name.lowercase()}",
                                onClick = { onSelectSectionAxis(ax) },
                            )
                        }
                        uiState.sectionResult?.let { sec ->
                            MeasureMetricBadge(
                                label = "AREA",
                                value = String.format(Locale.US, "%.1f mm²", sec.areaMm2),
                                accent = ElectricCyan,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("OFFSET", style = MaterialTheme.typography.labelSmall, color = PrecisionAmber)
                        Slider(
                            value = offsetMm.coerceIn(-40f, 40f),
                            onValueChange = onSectionOffsetChange,
                            valueRange = -40f..40f,
                            colors = SliderDefaults.colors(
                                thumbColor = PrecisionAmber,
                                activeTrackColor = PrecisionAmber,
                                inactiveTrackColor = StudioOutline,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f mm", offsetMm),
                            style = MaterialTheme.typography.labelMedium,
                            color = PrecisionAmber,
                        )
                    }
                }

                CadTool.MEASURE -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = "MEASURE",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                        )
                        MeasureTargetMode.entries.forEach { mode ->
                            val active = uiState.measureTargetMode == mode
                            SnapStepChip(
                                label = mode.label,
                                selected = active,
                                tag = "measure_mode_${mode.name.lowercase()}",
                                onClick = { onSelectMeasureMode(mode) },
                            )
                        }
                        if (uiState.measurePicks.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = PrecisionAmber.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, PrecisionAmber.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .clickable(onClick = onClearMeasurements)
                                    .testTag("measure_clear_button"),
                            ) {
                                Text(
                                    text = "Clear (${uiState.measurePicks.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrecisionAmber,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    val picks = uiState.measurePicks
                    val readout = uiState.measureReadout
                    if (picks.isEmpty() || readout == null) {
                        Text(
                            text = when (uiState.measureTargetMode) {
                                MeasureTargetMode.VERTEX -> "Tap 2 vertices to inspect exact distance & ΔX/ΔY/ΔZ"
                                MeasureTargetMode.FACE -> "Tap faces to inspect wall thickness, gap & surface angle"
                                MeasureTargetMode.ANGLE_3PT -> "Tap 3 vertices/points (P1 → P2 → P3) to inspect corner angle"
                                MeasureTargetMode.AUTO -> "Tap vertices or faces to inspect distance, angle & wall thickness"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary,
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .testTag("measure_readout_row"),
                        ) {
                            readout.distanceMm?.let { dist ->
                                MeasureMetricBadge(
                                    label = if (picks.size >= 3) "P1–P3" else "DIST",
                                    value = String.format(Locale.US, "%.2f mm", dist),
                                    accent = ElectricCyan,
                                )
                            }
                            readout.angleDeg?.let { deg ->
                                MeasureMetricBadge(
                                    label = readout.angleLabel?.uppercase() ?: "ANGLE",
                                    value = String.format(Locale.US, "%.1f°", deg),
                                    accent = PrecisionAmber,
                                )
                            }
                            readout.wallThicknessAMm?.let { wt ->
                                MeasureMetricBadge(
                                    label = if (readout.wallThicknessBMm != null) "WALL 1" else "WALL",
                                    value = String.format(Locale.US, "%.2f mm", wt),
                                    accent = AxisGreen,
                                )
                            }
                            readout.wallThicknessBMm?.let { wtB ->
                                MeasureMetricBadge(
                                    label = "WALL 2",
                                    value = String.format(Locale.US, "%.2f mm", wtB),
                                    accent = AxisGreen,
                                )
                            }
                            readout.planeClearanceMm?.let { gap ->
                                MeasureMetricBadge(
                                    label = "GAP",
                                    value = String.format(Locale.US, "%.2f mm", gap),
                                    accent = ElectricCyan,
                                )
                            }
                            if (readout.legABMm != null && readout.legBCMm != null) {
                                MeasureMetricBadge(
                                    label = "LEGS",
                                    value = String.format(Locale.US, "%.1f / %.1f mm", readout.legABMm, readout.legBCMm),
                                    accent = StudioTextSecondary,
                                )
                            }
                            if (readout.deltaXMm != null && readout.deltaYMm != null && readout.deltaZMm != null) {
                                MeasureMetricBadge(
                                    label = "ΔXYZ",
                                    value = String.format(
                                        Locale.US,
                                        "%.1f · %.1f · %.1f",
                                        readout.deltaXMm,
                                        readout.deltaYMm,
                                        readout.deltaZMm,
                                    ),
                                    accent = StudioTextSecondary,
                                )
                            } else if (picks.size == 1) {
                                val p = picks.first()
                                val pt = p.point
                                MeasureMetricBadge(
                                    label = if (p.kind == MeasurePickKind.FACE) "${p.objName} FACE" else "${p.objName} VTX",
                                    value = String.format(Locale.US, "%.1f, %.1f, %.1f mm", pt.x * 10f, pt.y * 10f, pt.z * 10f),
                                    accent = ElectricCyan,
                                )
                            }
                        }
                    }
                }

                CadTool.SELECT -> {
                    if (uiState.selectedSketchIds.size >= 2) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            Text(
                                text = "2D POLYBOOL",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                            )
                            BooleanOperation.entries.forEach { op ->
                                SnapStepChip(
                                    label = op.label,
                                    selected = false,
                                    tag = "polybool_2d_${op.name.lowercase()}",
                                    onClick = { onApplySketchBoolean2D(op) },
                                )
                            }
                        }
                    }
                    val solidObjs = uiState.selectedSolidIds.mapNotNull { id ->
                        uiState.objects.firstOrNull { it.objId == id }
                    }
                    if (solidObjs.size >= 2) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "A: ${solidObjs.first().name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Text(
                                text = "→",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary,
                            )
                            Text(
                                text = if (solidObjs.size == 2) "B: ${solidObjs[1].name}" else "+${solidObjs.size - 1} Cutters",
                                style = MaterialTheme.typography.labelMedium,
                                color = PrecisionAmber,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = selected?.name ?: "Viewport",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected != null) {
                                Text(
                                    text = "${selected.kind.label}  ·  ${String.format(Locale.US, "%.0f×%.0f×%.0f mm", selected.width * 10f, (if (selected.kind.isSketchKind) selected.extrudeHeight else selected.height) * 10f, selected.depth * 10f)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextSecondary,
                                )
                            }
                        }
                    }

                    val diag = uiState.sceneDiagnostics
                    if (diag.triangleCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            MeasureMetricBadge(
                                label = "VOL",
                                value = String.format(Locale.US, "%.0f mm³", diag.volumeMm3),
                                accent = ElectricCyan,
                            )
                            MeasureMetricBadge(
                                label = "AREA",
                                value = String.format(Locale.US, "%.0f mm²", diag.surfaceAreaMm2),
                                accent = StudioTextSecondary,
                            )
                            MeasureMetricBadge(
                                label = "MESH",
                                value = if (diag.isWatertight) "Watertight (${diag.triangleCount}△)" else "Open (${diag.triangleCount}△)",
                                accent = if (diag.isWatertight) AxisGreen else PrecisionAmber,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParameterSliderRow(
    label: String,
    valueMm: Float,
    sliderValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onSliderChange: (Float) -> Unit,
    onNumericClick: () -> Unit,
    accent: Color = ElectricCyan,
    onSliderFinished: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Slider(
            value = sliderValue,
            onValueChange = onSliderChange,
            onValueChangeFinished = onSliderFinished,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = StudioOutline,
            ),
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        NumericPill(
            text = String.format(Locale.US, "%.1f mm", valueMm),
            onClick = onNumericClick,
        )
    }
}

@Composable
private fun SnapStepChip(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) ElectricCyan.copy(alpha = 0.2f) else StudioElevated,
        border = BorderStroke(1.dp, if (selected) ElectricCyan else StudioOutline),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) ElectricCyan else StudioTextSecondary,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun MeasureMetricBadge(
    label: String,
    value: String,
    accent: Color,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = StudioElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun NumericPill(
    text: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = StudioElevated,
        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = ElectricCyan,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun BottomCommandDock(
    activeTool: CadTool,
    onSelectTool: (CadTool) -> Unit,
    onOpenRadialMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = StudioCarbon.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, StudioOutline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            // Central Radial Add/Spawn trigger button
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ElectricCyan,
                modifier = Modifier
                    .size(48.dp)
                    .clickable(onClick = onOpenRadialMenu)
                    .testTag("radial_menu_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Open radial creation palette",
                        tint = Color(0xFF041318),
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
            ) {
                DockToolChip(Icons.Rounded.NearMe, CadTool.SELECT, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.OpenWith, CadTool.MOVE, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.RotateRight, CadTool.ROTATE, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.AspectRatio, CadTool.SCALE, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.CropSquare, CadTool.SKETCH_RECT, activeTool, onSelectTool)
                DockToolChip(
                    icon = Icons.Rounded.Gesture,
                    tool = CadTool.SKETCH_POLYLINE,
                    activeTool = activeTool,
                    onSelect = onSelectTool,
                    labelOverride = "Sketch",
                    activeOverride = activeTool == CadTool.SKETCH_POLYLINE ||
                        activeTool == CadTool.SKETCH_CIRCLE ||
                        activeTool == CadTool.SKETCH_ARC ||
                        activeTool == CadTool.SKETCH_SPLINE,
                )
                DockToolChip(Icons.Rounded.Height, CadTool.EXTRUDE, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.Loop, CadTool.REVOLVE, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.Layers, CadTool.LOFT, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.Timeline, CadTool.SWEEP, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.Title, CadTool.SKETCH_TEXT, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.RoundedCorner, CadTool.FILLET, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.ViewInAr, CadTool.CHAMFER, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.ContentCut, CadTool.SECTION, activeTool, onSelectTool)
                DockToolChip(Icons.Rounded.Straighten, CadTool.MEASURE, activeTool, onSelectTool)
            }
        }
    }
}

@Composable
private fun DockToolChip(
    icon: ImageVector,
    tool: CadTool,
    activeTool: CadTool,
    onSelect: (CadTool) -> Unit,
    labelOverride: String? = null,
    activeOverride: Boolean? = null,
) {
    val active = activeOverride ?: (activeTool == tool)
    val displayLabel = labelOverride ?: tool.label
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) ElectricCyan.copy(alpha = 0.2f) else Color.Transparent,
        border = if (active) BorderStroke(1.dp, ElectricCyan) else null,
        modifier = Modifier
            .height(48.dp)
            .clickable { onSelect(tool) }
            .testTag("tool_${tool.name.lowercase()}"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = displayLabel,
                tint = if (active) ElectricCyan else StudioTextSecondary,
                modifier = Modifier.size(19.dp),
            )
            Text(
                text = displayLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) ElectricCyan else StudioTextSecondary,
            )
        }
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
        containerColor = StudioElevated,
        title = { Text(request.title) },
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
                    if (parsed != null) {
                        onApply(parsed)
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = Color(0xFF041318),
                ),
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun ExportSheetDialog(
    projectName: String,
    triangleCount: Int,
    diagnostics: KernelMeshDiagnostics = KernelMeshDiagnostics(
        triangleCount = triangleCount,
        volumeMm3 = 0f,
        surfaceAreaMm2 = 0f,
        isWatertight = true,
        boundsMinMm = com.example.cad.Vec3.ZERO,
        boundsMaxMm = com.example.cad.Vec3.ZERO,
    ),
    onDismiss: () -> Unit,
    onSaveToDevice: (ExportFormat) -> Unit,
    onShareText: (ExportFormat) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioElevated,
        title = { Text("Export 3D CAD Mesh") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$projectName · $triangleCount triangles (1 unit = 10 mm)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioTextSecondary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    MeasureMetricBadge(
                        label = "VOL",
                        value = String.format(Locale.US, "%.1f mm³", diagnostics.volumeMm3),
                        accent = ElectricCyan,
                    )
                    MeasureMetricBadge(
                        label = "AREA",
                        value = String.format(Locale.US, "%.1f mm²", diagnostics.surfaceAreaMm2),
                        accent = StudioTextSecondary,
                    )
                    MeasureMetricBadge(
                        label = "STATUS",
                        value = if (diagnostics.isWatertight) "Watertight" else "Open Shell",
                        accent = if (diagnostics.isWatertight) AxisGreen else PrecisionAmber,
                    )
                }
                ExportFormat.entries.forEach { format ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = StudioCarbon,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Text(
                                text = format.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = ElectricCyan,
                            )
                            if (format == ExportFormat.STL_BINARY) {
                                Text(
                                    text = "Little-endian binary · ${MeshExporter.expectedBinaryStlBytes(triangleCount)} bytes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTextSecondary,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onSaveToDevice(format) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricCyan,
                                        contentColor = Color(0xFF041318),
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_save_${format.name.lowercase()}"),
                                ) {
                                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Save File")
                                }
                                OutlinedButton(
                                    onClick = { onShareText(format) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
