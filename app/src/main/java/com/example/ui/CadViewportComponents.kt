package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanoramaFishEye
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.cad.CadCamera
import com.example.cad.CameraPreset
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.SketchPlane
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.BlueprintPeriwinkle
import com.example.ui.theme.BlueprintTeal
import com.example.ui.theme.HardwareCard
import com.example.ui.theme.HardwareHairline
import com.example.ui.theme.HardwareOutline
import com.example.ui.theme.HardwareShell
import com.example.ui.theme.HardwareWell
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadTool
import com.example.viewmodel.CloudSyncStatus
import java.util.Locale

@Composable
fun WorkbenchTopBar(
    projectName: String,
    canUndo: Boolean,
    canRedo: Boolean,
    syncStatus: CloudSyncStatus,
    onRenameClick: () -> Unit,
    onOpenScenesTab: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSaveNow: () -> Unit,
    onOpenGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = HardwareShell,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                // Scene Badge ("01 · SCENE NAME")
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = HardwareCard,
                    border = BorderStroke(1.dp, HardwareOutline),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(onClick = onRenameClick)
                        .testTag("scene_title_pill"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = SignalLime,
                            border = BorderStroke(1.dp, HardwareOutline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onOpenScenesTab),
                        ) {
                            Text(
                                text = "01",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = InkPrimary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = projectName.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Sync LED Pill
                val syncColor = when (syncStatus) {
                    CloudSyncStatus.SYNCED -> AxisGreen
                    CloudSyncStatus.LOCAL_SAVED -> BlueprintTeal
                    CloudSyncStatus.ERROR -> SignalCoral
                    CloudSyncStatus.DIRTY -> SignalCoral
                    CloudSyncStatus.SAVING, CloudSyncStatus.LOADING -> InkMuted
                }
                val syncTag = when (syncStatus) {
                    CloudSyncStatus.SYNCED -> "CLOUD"
                    CloudSyncStatus.LOCAL_SAVED -> "LOCAL"
                    CloudSyncStatus.SAVING -> "SAVE…"
                    CloudSyncStatus.LOADING -> "LOAD…"
                    CloudSyncStatus.DIRTY -> "EDIT*"
                    CloudSyncStatus.ERROR -> "ERR!"
                }
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = HardwareWell,
                    border = BorderStroke(1.dp, HardwareHairline),
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(onClick = onSaveNow)
                        .testTag("cloud_sync_status_button"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(syncColor),
                        )
                        Icon(
                            imageVector = if (syncStatus == CloudSyncStatus.SYNCED || syncStatus == CloudSyncStatus.LOCAL_SAVED) {
                                Icons.Rounded.CloudDone
                            } else {
                                Icons.Rounded.CloudSync
                            },
                            contentDescription = stringResource(R.string.cd_save_cloud),
                            tint = InkPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = syncTag,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary,
                        )
                    }
                }

                // Undo / Redo / Save / Guide square pads
                CompactHeaderIconPad(
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    desc = stringResource(R.string.cd_undo),
                    enabled = canUndo,
                    tag = "undo_button",
                    onClick = onUndo,
                )
                CompactHeaderIconPad(
                    icon = Icons.AutoMirrored.Rounded.Redo,
                    desc = stringResource(R.string.cd_redo),
                    enabled = canRedo,
                    tag = "redo_button",
                    onClick = onRedo,
                )
                CompactHeaderIconPad(
                    icon = Icons.Rounded.Save,
                    desc = "Save scene",
                    enabled = true,
                    tag = "save_now_button",
                    onClick = onSaveNow,
                )
                CompactHeaderIconPad(
                    icon = Icons.AutoMirrored.Rounded.HelpOutline,
                    desc = stringResource(R.string.cd_open_onboarding),
                    enabled = true,
                    tag = "onboarding_help_button",
                    onClick = onOpenGuide,
                )
            }
            HorizontalDivider(thickness = 1.dp, color = HardwareHairline)
        }
    }
}

@Composable
private fun CompactHeaderIconPad(
    icon: ImageVector,
    desc: String,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = if (enabled) HardwareCard else HardwareWell,
        border = BorderStroke(1.dp, if (enabled) HardwareOutline else HardwareHairline),
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = if (enabled) InkPrimary else InkMuted,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/**
 * Dedicated zero-overlap telemetry & camera bar sitting directly under the 3D viewfinder.
 */
@Composable
fun ViewportTelemetryStrip(
    uiState: CadEditorUiState,
    onPreset: (CameraPreset) -> Unit,
    onToggleProjection: () -> Unit,
    onFrameSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val diag = uiState.sceneDiagnostics
    val liveStatus = when {
        uiState.gizmoDeltaLabel != null -> uiState.gizmoDeltaLabel
        uiState.toastMessage != null -> uiState.toastMessage
        uiState.stylusActive -> "STYLUS ${(uiState.stylusPressure * 100).toInt()}%"
        diag.triangleCount > 0 -> String.format(Locale.US, "%d△ · %.0fmm³", diag.triangleCount, diag.volumeMm3)
        else -> "VWFNDR · ${uiState.activeTool.label.uppercase()}"
    }
    val highlightStatus = uiState.gizmoDeltaLabel != null || uiState.toastMessage != null

    Surface(
        color = HardwareWell,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = HardwareHairline)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                // Live mini XYZ axis triad
                LiveAxisTriad(
                    camera = uiState.camera,
                    modifier = Modifier.size(26.dp),
                )

                // Live telemetry / delta / toast readout pill
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = if (highlightStatus) SignalLime else HardwareCard,
                    border = BorderStroke(1.dp, if (highlightStatus) HardwareOutline else HardwareHairline),
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .testTag(if (uiState.gizmoDeltaLabel != null) "gizmo_delta_hud" else "telemetry_readout"),
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    ) {
                        Text(
                            text = liveStatus.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Compact equal-weight camera preset buttons
                CameraPreset.entries.forEach { preset ->
                    val short = when (preset) {
                        CameraPreset.ISO -> "ISO"
                        CameraPreset.TOP -> "TOP"
                        CameraPreset.FRONT -> "FRT"
                        CameraPreset.RIGHT -> "RGT"
                    }
                    HardwareSegmentChip(
                        label = short,
                        selected = false,
                        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 2.dp),
                        onClick = { onPreset(preset) },
                    )
                }

                HardwareSegmentChip(
                    label = if (uiState.camera.orthographic) "ORT" else "PRS",
                    selected = uiState.camera.orthographic,
                    activeFill = SignalLime,
                    tag = "projection_toggle_button",
                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 2.dp),
                    onClick = onToggleProjection,
                )
                HardwareSegmentChip(
                    label = "FIT",
                    selected = false,
                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 2.dp),
                    onClick = onFrameSelection,
                )
            }
            HorizontalDivider(thickness = 1.dp, color = HardwareHairline)
        }
    }
}

@Composable
private fun LiveAxisTriad(
    camera: CadCamera,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = HardwareCard,
        border = BorderStroke(1.dp, HardwareHairline),
        modifier = modifier,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val (right, up, _) = camera.basis()
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val len = size.minDimension * 0.36f
            fun drawAxis(dir: Vec3, col: Color) {
                val sx = cx + dir.dot(right) * len
                val sy = cy - dir.dot(up) * len
                drawLine(col, Offset(cx, cy), Offset(sx, sy), strokeWidth = 2.2f, cap = StrokeCap.Round)
                drawCircle(col, radius = 2.4f, center = Offset(sx, sy))
            }
            drawAxis(Vec3.UNIT_X, AxisRed)
            drawAxis(Vec3.UNIT_Y, AxisGreen)
            drawAxis(Vec3.UNIT_Z, AxisBlue)
        }
    }
}

/**
 * Zero-scroll creation deck (Primitives, Lights, 2D Sketch Curves, Plane & Grid controls).
 */
@Composable
fun AddDeckContent(
    uiState: CadEditorUiState,
    onSpawnPrimitive: (CadKind) -> Unit,
    onSelectTool: (CadTool) -> Unit,
    onSelectSketchPlane: (SketchPlane) -> Unit,
    onAlignSketchView: () -> Unit,
    onClearFacePlane: () -> Unit,
    onSelectMoveSnap: (Float) -> Unit,
    onFinishSketch: () -> Unit,
    onClearSketch: () -> Unit,
    onCreateTextSketch: (String, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeTool = uiState.activeTool
    val selected = uiState.primarySelected
    val pointCount = uiState.draftSketchPoints.size + uiState.draftCurveControlPoints.size
    val canFinish = when (activeTool) {
        CadTool.SKETCH_SPLINE -> pointCount >= 3
        CadTool.SKETCH_ARC -> uiState.draftSketchPoints.size >= 3
        CadTool.SKETCH_POLYLINE -> uiState.draftSketchPoints.size >= 3
        else -> false
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        // Row 1: 3D Solids + Light (6 equal-weight tactile pads)
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HardwarePadButton("BOX", icon = Icons.Rounded.ViewInAr, tag = "add_box_button", onClick = { onSpawnPrimitive(CadKind.BOX) }, modifier = Modifier.weight(1f))
            HardwarePadButton("CYL", icon = Icons.Rounded.Circle, tag = "add_cylinder_button", onClick = { onSpawnPrimitive(CadKind.CYLINDER) }, modifier = Modifier.weight(1f))
            HardwarePadButton("SPH", icon = Icons.Rounded.PanoramaFishEye, tag = "add_sphere_button", onClick = { onSpawnPrimitive(CadKind.SPHERE) }, modifier = Modifier.weight(1f))
            HardwarePadButton("CON", icon = Icons.Rounded.ChangeHistory, tag = "add_cone_button", onClick = { onSpawnPrimitive(CadKind.CONE) }, modifier = Modifier.weight(1f))
            HardwarePadButton("TOR", icon = Icons.Rounded.DonutLarge, tag = "add_torus_button", onClick = { onSpawnPrimitive(CadKind.TORUS) }, modifier = Modifier.weight(1f))
            HardwarePadButton("LGT", icon = Icons.Rounded.LightMode, ledColor = SignalCoral, tag = "add_light_button", onClick = { onSpawnPrimitive(CadKind.LIGHT) }, modifier = Modifier.weight(1f))
        }

        // Row 2: 2D Sketch Curves & Text (6 equal-weight tactile pads)
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HardwarePadButton("LINE", icon = Icons.AutoMirrored.Rounded.ShowChart, selected = activeTool == CadTool.SKETCH_POLYLINE, tag = "sketch_tool_line", onClick = { onSelectTool(CadTool.SKETCH_POLYLINE) }, modifier = Modifier.weight(1f))
            HardwarePadButton("CIRC", icon = Icons.Rounded.PanoramaFishEye, selected = activeTool == CadTool.SKETCH_CIRCLE, tag = "sketch_tool_circle", onClick = { onSelectTool(CadTool.SKETCH_CIRCLE) }, modifier = Modifier.weight(1f))
            HardwarePadButton("ARC", icon = Icons.Rounded.RoundedCorner, selected = activeTool == CadTool.SKETCH_ARC, tag = "sketch_tool_arc", onClick = { onSelectTool(CadTool.SKETCH_ARC) }, modifier = Modifier.weight(1f))
            HardwarePadButton("SPLN", icon = Icons.Rounded.Gesture, selected = activeTool == CadTool.SKETCH_SPLINE, tag = "sketch_tool_spline", onClick = { onSelectTool(CadTool.SKETCH_SPLINE) }, modifier = Modifier.weight(1f))
            HardwarePadButton("RECT", icon = Icons.Rounded.CropSquare, selected = activeTool == CadTool.SKETCH_RECT, tag = "sketch_tool_rect", onClick = { onSelectTool(CadTool.SKETCH_RECT) }, modifier = Modifier.weight(1f))
            HardwarePadButton("TEXT", icon = Icons.Rounded.Title, selected = activeTool == CadTool.SKETCH_TEXT, tag = "tool_sketch_text", onClick = { onSelectTool(CadTool.SKETCH_TEXT) }, modifier = Modifier.weight(1f))
        }

        // Bottom Context Row: Plane & Grid OR Text Stamp OR Curve Finish
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = HardwareCard,
            border = BorderStroke(1.dp, HardwareHairline),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(8.dp),
            ) {
                if (activeTool == CadTool.SKETCH_TEXT) {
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = textDraft,
                            onValueChange = { if (it.length <= 32) textDraft = it },
                            placeholder = { Text("Vector Text") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sketch_text_input"),
                        )
                        Button(
                            onClick = { onCreateTextSketch(textDraft, textSizeMm) },
                            colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = InkPrimary),
                            border = BorderStroke(1.dp, HardwareOutline),
                            modifier = Modifier.testTag("stamp_text_button"),
                        ) {
                            Text(if (selected?.kind == CadKind.SKETCH_TEXT) "UPD" else "STAMP", fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        listOf(10f, 16f, 24f, 32f).forEach { mm ->
                            HardwareSegmentChip(
                                label = "${mm.toInt()}mm",
                                selected = kotlin.math.abs(textSizeMm - mm) < 0.5f,
                                tag = "text_size_${mm.toInt()}",
                                onClick = { textSizeMm = mm },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                } else {
                    // Plane selector + 2D Align + Face Plane Reset
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SketchPlane.entries.forEach { plane ->
                            HardwareSegmentChip(
                                label = plane.id,
                                selected = uiState.sketchPlane == plane && uiState.customSketchPlaneFrame == null,
                                tag = "sketch_plane_${plane.id.lowercase()}",
                                onClick = { onSelectSketchPlane(plane) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        HardwareSegmentChip(
                            label = "2D",
                            selected = false,
                            tag = "sketch_align_2d_button",
                            onClick = onAlignSketchView,
                            modifier = Modifier.weight(0.9f),
                        )
                        if (uiState.customSketchPlaneFrame != null) {
                            HardwareSegmentChip(
                                label = "RST",
                                selected = true,
                                activeFill = SignalCoral.copy(alpha = 0.25f),
                                tag = "clear_face_plane_button",
                                onClick = onClearFacePlane,
                                modifier = Modifier.weight(0.9f),
                            )
                        }
                    }

                    // Bottom line: Curve Finish / Clear OR Grid Snap Presets + hint
                    if (activeTool.isCurveTapTool) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = when {
                                    activeTool == CadTool.SKETCH_ARC -> "TAP 3 PTS (START·MID·END)"
                                    activeTool == CadTool.SKETCH_SPLINE -> "TAP POINTS · FINISH ($pointCount)"
                                    else -> "TAP GRID · FINISH ($pointCount)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (pointCount > 0) {
                                HardwareSegmentChip(
                                    label = "CLR",
                                    selected = false,
                                    tag = "sketch_clear_button",
                                    onClick = onClearSketch,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (canFinish) SignalLime else HardwareWell,
                                border = BorderStroke(1.dp, if (canFinish) HardwareOutline else HardwareHairline),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 32.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = canFinish, onClick = onFinishSketch)
                                    .testTag("sketch_finish_button"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Icon(Icons.Rounded.Check, null, tint = InkPrimary, modifier = Modifier.size(13.dp))
                                    Text("FINISH", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = InkPrimary)
                                }
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("GRID", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = InkSecondary)
                            listOf(1f to "1mm", 2.5f to "2.5mm", 5f to "5mm", 10f to "10mm").forEach { (stepMm, label) ->
                                HardwareSegmentChip(
                                    label = label,
                                    selected = uiState.gridSnap && kotlin.math.abs(uiState.moveSnapMm - stepMm) < 0.01f,
                                    tag = "sketch_snap_$label",
                                    onClick = { onSelectMoveSnap(stepMm) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 6-Tab Bottom Hardware Mode Switcher (Portrait / Compact layout).
 */
@Composable
fun WorkbenchBottomTabBar(
    activeTab: WorkbenchDeckTab,
    objectCount: Int,
    onSelectTab: (WorkbenchDeckTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = HardwareShell,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = HardwareHairline)
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                WorkbenchDeckTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        WorkbenchDeckTab.TOOLS -> Icons.Rounded.Build
                        WorkbenchDeckTab.ADD -> Icons.Rounded.AddCircleOutline
                        WorkbenchDeckTab.TREE -> Icons.Rounded.AccountTree
                        WorkbenchDeckTab.MODS -> Icons.Rounded.Tune
                        WorkbenchDeckTab.STYLE -> Icons.Rounded.Palette
                        WorkbenchDeckTab.STUDIO -> Icons.Rounded.FolderSpecial
                    }
                    val label = if (tab == WorkbenchDeckTab.TREE) "TREE($objectCount)" else tab.shortLabel
                    HardwarePadButton(
                        label = label,
                        icon = icon,
                        selected = activeTab == tab,
                        activeFill = if (tab == WorkbenchDeckTab.STUDIO) BlueprintPeriwinkle.copy(alpha = 0.25f) else SignalLime,
                        ledColor = if (activeTab == tab) InkPrimary else null,
                        tag = "deck_tab_${tab.name.lowercase()}",
                        minHeight = 46.dp,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
