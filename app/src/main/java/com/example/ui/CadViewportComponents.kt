package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.PanoramaFishEye
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.cad.BooleanOperation
import com.example.cad.CadCamera
import com.example.cad.CadMatcapShader
import com.example.cad.CameraPreset
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.MatcapPreset
import com.example.data.ShadingMode
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.StudioCarbon
import com.example.ui.theme.StudioElevated
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioTextSecondary
import com.example.viewmodel.CadTool
import com.example.viewmodel.CloudSyncStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun ViewportTopBar(
    projectName: String,
    canUndo: Boolean,
    canRedo: Boolean,
    syncStatus: CloudSyncStatus,
    shadingMode: ShadingMode,
    matcapPreset: MatcapPreset,
    gridSnap: Boolean,
    moveSnapMm: Float,
    vertexSnap: Boolean,
    axisSnapEnabled: Boolean,
    sectionEnabled: Boolean,
    onBack: () -> Unit,
    onRenameClick: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSaveNow: () -> Unit,
    onSelectShadingMode: (ShadingMode) -> Unit,
    onOpenMatcapGallery: () -> Unit,
    onToggleGridSnap: () -> Unit,
    onToggleVertexSnap: () -> Unit,
    onToggleAxisSnap: () -> Unit,
    onToggleSection: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onExportClick: () -> Unit,
    onToggleOutliner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var shadingMenuOpen by remember { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        // Primary header glass bar
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudioCarbon.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("back_to_hub_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_to_hub),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onRenameClick)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = projectName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val syncLabel = when (syncStatus) {
                        CloudSyncStatus.ERROR -> "Sync Error · Retry"
                        else -> syncStatus.label
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onSaveNow)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("cloud_sync_status_button"),
                    ) {
                        val syncColor = when (syncStatus) {
                            CloudSyncStatus.SYNCED -> AxisGreen
                            CloudSyncStatus.LOCAL_SAVED -> ElectricCyan
                            CloudSyncStatus.ERROR -> AxisRed
                            else -> PrecisionAmber
                        }
                        Icon(
                            imageVector = if (syncStatus == CloudSyncStatus.SYNCED || syncStatus == CloudSyncStatus.LOCAL_SAVED) {
                                Icons.Rounded.CloudDone
                            } else {
                                Icons.Rounded.CloudSync
                            },
                            contentDescription = stringResource(R.string.cd_save_cloud),
                            tint = syncColor,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = syncLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (syncStatus == CloudSyncStatus.ERROR) FontWeight.SemiBold else FontWeight.Normal,
                            color = syncColor,
                        )
                    }
                }

                IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.testTag("undo_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = stringResource(R.string.cd_undo),
                        tint = if (canUndo) MaterialTheme.colorScheme.onSurface else StudioTextSecondary.copy(alpha = 0.35f),
                    )
                }
                IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.testTag("redo_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = stringResource(R.string.cd_redo),
                        tint = if (canRedo) MaterialTheme.colorScheme.onSurface else StudioTextSecondary.copy(alpha = 0.35f),
                    )
                }
                IconButton(onClick = onOpenOnboarding, modifier = Modifier.testTag("onboarding_help_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = stringResource(R.string.cd_open_onboarding),
                        tint = PrecisionAmber,
                    )
                }
                IconButton(onClick = onExportClick, modifier = Modifier.testTag("export_mesh_button")) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.cd_export),
                        tint = ElectricCyan,
                    )
                }
                IconButton(onClick = onToggleOutliner, modifier = Modifier.testTag("toggle_outliner_button")) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = stringResource(R.string.cd_outliner),
                    )
                }
            }
        }

        // Secondary compact Viewport Mode & Snap Strip
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Box {
                val activeLabel = if (shadingMode == ShadingMode.MATCAP) {
                    "Matcap · ${matcapPreset.label}"
                } else {
                    shadingMode.label
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioCarbon.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .clickable { shadingMenuOpen = true }
                        .testTag("shading_mode_chip"),
                ) {
                    Text(
                        text = activeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                DropdownMenu(
                    expanded = shadingMenuOpen,
                    onDismissRequest = { shadingMenuOpen = false },
                    containerColor = StudioElevated,
                ) {
                    ShadingMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    mode.label,
                                    color = if (mode == shadingMode) ElectricCyan else MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            onClick = {
                                shadingMenuOpen = false
                                onSelectShadingMode(mode)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Matcap Shader Gallery…",
                                color = PrecisionAmber,
                                fontWeight = FontWeight.SemiBold,
                            )
                        },
                        onClick = {
                            shadingMenuOpen = false
                            onOpenMatcapGallery()
                        },
                    )
                }
            }

            val previewSphere = remember(matcapPreset) {
                CadMatcapShader.sphereBitmap(matcapPreset, sizePx = 64)
            }
            val isMatcapActive = shadingMode == ShadingMode.MATCAP
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isMatcapActive) PrecisionAmber.copy(alpha = 0.14f) else StudioCarbon.copy(alpha = 0.86f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isMatcapActive) PrecisionAmber.copy(alpha = 0.78f) else StudioOutline,
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenMatcapGallery)
                    .testTag("matcap_gallery_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Image(
                        bitmap = previewSphere,
                        contentDescription = stringResource(R.string.cd_open_matcap_gallery),
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Shaders",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isMatcapActive) PrecisionAmber else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            val stepLabel = if (moveSnapMm % 1f == 0f) "${moveSnapMm.toInt()}mm" else "${moveSnapMm}mm"
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (gridSnap) ElectricCyan.copy(alpha = 0.16f) else StudioCarbon.copy(alpha = 0.86f),
                border = BorderStroke(1.dp, if (gridSnap) ElectricCyan else StudioOutline),
                modifier = Modifier
                    .clickable(onClick = onToggleGridSnap)
                    .testTag("grid_snap_chip"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridOn,
                        contentDescription = stringResource(R.string.cd_grid_snap),
                        tint = if (gridSnap) ElectricCyan else StudioTextSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (gridSnap) "GRID $stepLabel" else "GRID OFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (gridSnap) ElectricCyan else StudioTextSecondary,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (vertexSnap) PrecisionAmber.copy(alpha = 0.18f) else StudioCarbon.copy(alpha = 0.86f),
                border = BorderStroke(1.dp, if (vertexSnap) PrecisionAmber else StudioOutline),
                modifier = Modifier
                    .clickable(onClick = onToggleVertexSnap)
                    .testTag("vertex_snap_chip"),
            ) {
                Text(
                    text = if (vertexSnap) "VTX ON" else "VTX OFF",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (vertexSnap) PrecisionAmber else StudioTextSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (axisSnapEnabled) AxisGreen.copy(alpha = 0.18f) else StudioCarbon.copy(alpha = 0.86f),
                border = BorderStroke(1.dp, if (axisSnapEnabled) AxisGreen else StudioOutline),
                modifier = Modifier
                    .clickable(onClick = onToggleAxisSnap)
                    .testTag("axis_snap_chip"),
            ) {
                Text(
                    text = if (axisSnapEnabled) "AXIS ON" else "AXIS OFF",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (axisSnapEnabled) AxisGreen else StudioTextSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (sectionEnabled) PrecisionAmber.copy(alpha = 0.2f) else StudioCarbon.copy(alpha = 0.86f),
                border = BorderStroke(1.dp, if (sectionEnabled) PrecisionAmber else StudioOutline),
                modifier = Modifier
                    .clickable(onClick = onToggleSection)
                    .testTag("section_toggle_chip"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCut,
                        contentDescription = stringResource(R.string.cd_toggle_section),
                        tint = if (sectionEnabled) PrecisionAmber else StudioTextSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (sectionEnabled) "SEC ON" else "SEC OFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (sectionEnabled) PrecisionAmber else StudioTextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
fun ViewCubeOverlay(
    camera: CadCamera,
    onPreset: (CameraPreset) -> Unit,
    onToggleProjection: () -> Unit,
    onFrameSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioCarbon.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, StudioOutline),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(8.dp),
        ) {
            // Live Axis Orientation Triad
            Canvas(modifier = Modifier.size(48.dp)) {
                val (right, up, _) = camera.basis()
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val len = 18.dp.toPx()

                fun drawAxis(dir: Vec3, col: Color) {
                    val sx = cx + dir.dot(right) * len
                    val sy = cy - dir.dot(up) * len
                    drawLine(col, Offset(cx, cy), Offset(sx, sy), strokeWidth = 3f, cap = StrokeCap.Round)
                    drawCircle(col, radius = 3.5f, center = Offset(sx, sy))
                }
                drawAxis(Vec3.UNIT_X, AxisRed)
                drawAxis(Vec3.UNIT_Y, AxisGreen)
                drawAxis(Vec3.UNIT_Z, AxisBlue)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CameraPreset.entries.forEach { preset ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = StudioElevated,
                        modifier = Modifier.clickable { onPreset(preset) },
                    ) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (camera.orthographic) ElectricCyan.copy(alpha = 0.2f) else StudioElevated,
                    border = BorderStroke(1.dp, if (camera.orthographic) ElectricCyan else StudioOutline),
                    modifier = Modifier
                        .clickable(onClick = onToggleProjection)
                        .testTag("projection_toggle_button"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = stringResource(R.string.cd_projection),
                            tint = if (camera.orthographic) ElectricCyan else StudioTextSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (camera.orthographic) "ORTHO" else "PERSP",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (camera.orthographic) ElectricCyan else StudioTextSecondary,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = StudioElevated,
                    modifier = Modifier.clickable(onClick = onFrameSelection),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CenterFocusWeak,
                        contentDescription = "Frame selection",
                        tint = StudioTextSecondary,
                        modifier = Modifier
                            .padding(5.dp)
                            .size(15.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun BooleanQuickDock(
    selectedSolidCount: Int,
    multiSelectMode: Boolean,
    pendingOp: BooleanOperation?,
    isRunning: Boolean,
    onToggleMultiSelect: () -> Unit,
    onSwapOrder: () -> Unit,
    onTriggerBoolean: (BooleanOperation) -> Unit,
    onCancelPending: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        AnimatedVisibility(visible = isRunning || pendingOp != null || selectedSolidCount >= 2) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = when {
                    isRunning -> ElectricCyan.copy(alpha = 0.18f)
                    pendingOp != null -> PrecisionAmber.copy(alpha = 0.2f)
                    else -> StudioCarbon.copy(alpha = 0.92f)
                },
                border = BorderStroke(
                    1.dp,
                    when {
                        isRunning -> ElectricCyan
                        pendingOp != null -> PrecisionAmber
                        else -> ElectricCyan.copy(alpha = 0.65f)
                    },
                ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    when {
                        isRunning -> {
                            CircularProgressIndicator(
                                color = ElectricCyan,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Computing CSG...",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                            )
                        }
                        pendingOp != null -> {
                            Text(
                                text = "Tap 2nd solid to ${pendingOp.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = PrecisionAmber,
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel Boolean",
                                tint = PrecisionAmber,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable(onClick = onCancelPending)
                                    .testTag("boolean_cancel_button"),
                            )
                        }
                        else -> {
                            Text(
                                text = "$selectedSolidCount solids ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = PrecisionAmber.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, PrecisionAmber.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .clickable(onClick = onSwapOrder)
                                    .testTag("boolean_swap_button"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapVert,
                                        contentDescription = "Swap Target and Cutter",
                                        tint = PrecisionAmber,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "A↔B",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrecisionAmber,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = StudioCarbon.copy(alpha = 0.9f),
            border = BorderStroke(1.dp, StudioOutline),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(7.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (multiSelectMode) ElectricCyan.copy(alpha = 0.22f) else StudioElevated,
                    border = BorderStroke(1.dp, if (multiSelectMode) ElectricCyan else StudioOutline),
                    modifier = Modifier
                        .clickable(onClick = onToggleMultiSelect)
                        .testTag("viewport_multi_select_chip"),
                ) {
                    Text(
                        text = if (multiSelectMode) "Multi ON" else "+Multi",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (multiSelectMode) ElectricCyan else StudioTextSecondary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }

                Text(
                    text = "BOOLEAN",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextSecondary,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )

                BooleanPill(
                    label = "Union",
                    icon = Icons.Rounded.AddCircleOutline,
                    active = pendingOp == BooleanOperation.UNION,
                    accent = ElectricCyan,
                    tag = "boolean_union_button",
                    enabled = !isRunning,
                    onClick = { onTriggerBoolean(BooleanOperation.UNION) },
                )
                BooleanPill(
                    label = "Subtract",
                    icon = Icons.Rounded.RemoveCircleOutline,
                    active = pendingOp == BooleanOperation.DIFFERENCE,
                    accent = PrecisionAmber,
                    tag = "boolean_difference_button",
                    enabled = !isRunning,
                    onClick = { onTriggerBoolean(BooleanOperation.DIFFERENCE) },
                )
                BooleanPill(
                    label = "Intersect",
                    icon = Icons.Rounded.Adjust,
                    active = pendingOp == BooleanOperation.INTERSECT,
                    accent = AxisGreen,
                    tag = "boolean_intersect_button",
                    enabled = !isRunning,
                    onClick = { onTriggerBoolean(BooleanOperation.INTERSECT) },
                )
            }
        }
    }
}

@Composable
private fun BooleanPill(
    label: String,
    icon: ImageVector,
    active: Boolean,
    accent: Color,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) accent.copy(alpha = 0.22f) else StudioElevated,
        border = BorderStroke(1.dp, if (active) accent else StudioOutline),
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accent else accent.copy(alpha = 0.85f),
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) accent else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private data class RadialActionItem(
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit,
)

@Composable
fun RadialToolWheel(
    visible: Boolean,
    onDismiss: () -> Unit,
    onSpawnPrimitive: (CadKind) -> Unit,
    onSelectTool: (CadTool) -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.7f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
        label = "radial_scale",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.8f),
        exit = fadeOut() + scaleOut(targetScale = 0.8f),
    ) {
        val outerActions = remember {
            listOf(
                RadialActionItem("Box", Icons.Rounded.ViewInAr, ElectricCyan) {
                    onSpawnPrimitive(CadKind.BOX)
                    onDismiss()
                },
                RadialActionItem("Cylinder", Icons.Rounded.Circle, Color(0xFF38BDF8)) {
                    onSpawnPrimitive(CadKind.CYLINDER)
                    onDismiss()
                },
                RadialActionItem("Sphere", Icons.Rounded.PanoramaFishEye, Color(0xFFA78BFA)) {
                    onSpawnPrimitive(CadKind.SPHERE)
                    onDismiss()
                },
                RadialActionItem("Cone", Icons.Rounded.ChangeHistory, PrecisionAmber) {
                    onSpawnPrimitive(CadKind.CONE)
                    onDismiss()
                },
                RadialActionItem("Torus", Icons.Rounded.DonutLarge, AxisGreen) {
                    onSpawnPrimitive(CadKind.TORUS)
                    onDismiss()
                },
                RadialActionItem("Rect", Icons.Rounded.CropSquare, ElectricCyan) {
                    onSelectTool(CadTool.SKETCH_RECT)
                    onDismiss()
                },
                RadialActionItem("Circle", Icons.Rounded.PanoramaFishEye, ElectricCyan) {
                    onSelectTool(CadTool.SKETCH_CIRCLE)
                    onDismiss()
                },
                RadialActionItem("Line", Icons.AutoMirrored.Rounded.ShowChart, ElectricCyan) {
                    onSelectTool(CadTool.SKETCH_POLYLINE)
                    onDismiss()
                },
                RadialActionItem("Arc", Icons.Rounded.RoundedCorner, ElectricCyan) {
                    onSelectTool(CadTool.SKETCH_ARC)
                    onDismiss()
                },
                RadialActionItem("Spline", Icons.Rounded.Gesture, ElectricCyan) {
                    onSelectTool(CadTool.SKETCH_SPLINE)
                    onDismiss()
                },
                RadialActionItem("Text", Icons.Rounded.Title, ElectricCyan) {
                    onSelectTool(CadTool.SKETCH_TEXT)
                    onDismiss()
                },
                RadialActionItem("Light", Icons.Rounded.LightMode, PrecisionAmber) {
                    onSpawnPrimitive(CadKind.LIGHT)
                    onDismiss()
                },
            )
        }

        val innerActions = remember {
            listOf(
                RadialActionItem("Revolve", Icons.Rounded.Loop, PrecisionAmber) {
                    onSelectTool(CadTool.REVOLVE)
                    onDismiss()
                },
                RadialActionItem("Loft", Icons.Rounded.Layers, Color(0xFF38BDF8)) {
                    onSelectTool(CadTool.LOFT)
                    onDismiss()
                },
                RadialActionItem("Sweep", Icons.Rounded.Timeline, AxisGreen) {
                    onSelectTool(CadTool.SWEEP)
                    onDismiss()
                },
                RadialActionItem("Section", Icons.Rounded.ContentCut, PrecisionAmber) {
                    onSelectTool(CadTool.SECTION)
                    onDismiss()
                },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioObsidian.copy(alpha = 0.65f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(340.dp)
                    .scale(scale),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = StudioCarbon,
                    border = BorderStroke(1.5.dp, ElectricCyan.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .size(56.dp)
                        .clickable(onClick = onDismiss),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close radial menu",
                            tint = ElectricCyan,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                val innerRadiusDp = 66.dp
                innerActions.forEachIndexed { idx, item ->
                    val angle = ((idx.toFloat() / innerActions.size) * 2.0 * PI) - (PI / 4.0)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = StudioCarbon,
                        border = BorderStroke(1.dp, item.accent.copy(alpha = 0.78f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .offset {
                                val rPx = innerRadiusDp.toPx()
                                IntOffset(
                                    (cos(angle) * rPx).roundToInt(),
                                    (sin(angle) * rPx).roundToInt(),
                                )
                            }
                            .size(width = 62.dp, height = 48.dp)
                            .clickable(onClick = item.onClick),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(3.dp),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = item.accent,
                                modifier = Modifier.size(17.dp),
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }

                val outerRadiusDp = 132.dp
                outerActions.forEachIndexed { idx, item ->
                    val angle = ((idx.toFloat() / outerActions.size) * 2.0 * PI) - (PI / 2.0)
                    Surface(
                        shape = RoundedCornerShape(15.dp),
                        color = StudioElevated,
                        border = BorderStroke(1.dp, item.accent.copy(alpha = 0.65f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .offset {
                                val rPx = outerRadiusDp.toPx()
                                IntOffset(
                                    (cos(angle) * rPx).roundToInt(),
                                    (sin(angle) * rPx).roundToInt(),
                                )
                            }
                            .size(width = 60.dp, height = 50.dp)
                            .clickable(onClick = item.onClick),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(3.dp),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = item.accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class HoldRingAction(
    val tag: String,
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit,
)

/**
 * 9-item floating context radial ring opened after a 450 ms press-and-hold in the 3D viewport.
 */
@Composable
fun ContextHoldRing(
    visible: Boolean,
    anchorOffset: Offset,
    viewportSize: IntSize,
    onDismiss: () -> Unit,
    onExtrude: () -> Unit,
    onSketch: () -> Unit,
    onBoolean: (BooleanOperation) -> Unit,
    onClearSelection: () -> Unit,
    onFrame: () -> Unit,
    onMeasure: () -> Unit,
    onToggleSection: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.78f),
        exit = fadeOut() + scaleOut(targetScale = 0.78f),
    ) {
        val actions = remember {
            listOf(
                HoldRingAction("extrude", "EXTRUDE", Icons.Rounded.Height, ElectricCyan) {
                    onExtrude()
                    onDismiss()
                },
                HoldRingAction("sketch", "SKETCH", Icons.Rounded.Gesture, ElectricCyan) {
                    onSketch()
                    onDismiss()
                },
                HoldRingAction("union", "UNION", Icons.Rounded.AddCircleOutline, Color(0xFF38BDF8)) {
                    onBoolean(BooleanOperation.UNION)
                    onDismiss()
                },
                HoldRingAction("cut", "CUT", Icons.Rounded.RemoveCircleOutline, PrecisionAmber) {
                    onBoolean(BooleanOperation.DIFFERENCE)
                    onDismiss()
                },
                HoldRingAction("int", "INT", Icons.Rounded.Adjust, AxisGreen) {
                    onBoolean(BooleanOperation.INTERSECT)
                    onDismiss()
                },
                HoldRingAction("clear", "CLR SEL", Icons.Rounded.ClearAll, StudioTextSecondary) {
                    onClearSelection()
                    onDismiss()
                },
                HoldRingAction("frame", "FRAME", Icons.Rounded.CenterFocusWeak, ElectricCyan) {
                    onFrame()
                    onDismiss()
                },
                HoldRingAction("meas", "MEAS", Icons.Rounded.Straighten, PrecisionAmber) {
                    onMeasure()
                    onDismiss()
                },
                HoldRingAction("sec", "SEC", Icons.Rounded.ContentCut, PrecisionAmber) {
                    onToggleSection()
                    onDismiss()
                },
            )
        }

        val ringSizeDp = 252.dp
        val ringRadiusDp = 96.dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioObsidian.copy(alpha = 0.38f))
                .clickable(onClick = onDismiss)
                .testTag("context_hold_ring"),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset {
                        val halfPx = (ringSizeDp.toPx() * 0.5f)
                        val minX = 12f
                        val maxX = (viewportSize.width - ringSizeDp.toPx() - 12f).coerceAtLeast(minX)
                        val minY = 12f
                        val maxY = (viewportSize.height - ringSizeDp.toPx() - 12f).coerceAtLeast(minY)
                        val left = (anchorOffset.x - halfPx).coerceIn(minX, maxX)
                        val top = (anchorOffset.y - halfPx).coerceIn(minY, maxY)
                        IntOffset(left.roundToInt(), top.roundToInt())
                    }
                    .size(ringSizeDp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = StudioCarbon.copy(alpha = 0.94f),
                    border = BorderStroke(1.5.dp, ElectricCyan.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(onClick = onDismiss),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss context ring",
                            tint = ElectricCyan,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                actions.forEachIndexed { idx, item ->
                    val angle = ((idx.toFloat() / actions.size) * 2.0 * PI) - (PI / 2.0)
                    Surface(
                        shape = RoundedCornerShape(13.dp),
                        color = StudioElevated.copy(alpha = 0.96f),
                        border = BorderStroke(1.dp, item.accent.copy(alpha = 0.7f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .offset {
                                val rPx = ringRadiusDp.toPx()
                                IntOffset(
                                    (cos(angle) * rPx).roundToInt(),
                                    (sin(angle) * rPx).roundToInt(),
                                )
                            }
                            .size(width = 58.dp, height = 48.dp)
                            .clickable(onClick = item.onClick)
                            .testTag("hold_ring_${item.tag}"),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(2.dp),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = item.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OutlinerDockTab(
    objectCount: Int,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = StudioCarbon.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onExpand)
            .testTag("outliner_collapse_tab"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AccountTree,
                contentDescription = stringResource(R.string.cd_expand_outliner),
                tint = ElectricCyan,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Outliner ($objectCount)",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
