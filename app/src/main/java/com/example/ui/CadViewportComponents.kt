package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanoramaFishEye
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.data.SketchConstraintKind
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadTool
import com.example.viewmodel.CloudSyncStatus
import java.util.Locale

/**
 * Floating translucent frosted-glass capsule header bar:
 * `01 — SCENE NAME`, glowing soft-coral / green sync LED pill,
 * Light Frost / Dark Obsidian toggle, Undo/Redo, Save, and Help.
 */
@Composable
fun WorkbenchTopBar(
    projectName: String,
    canUndo: Boolean,
    canRedo: Boolean,
    syncStatus: CloudSyncStatus,
    isDarkStudio: Boolean,
    onToggleDarkStudio: () -> Unit,
    onRenameClick: () -> Unit,
    onOpenScenesTab: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSaveNow: () -> Unit,
    onOpenGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val syncColor = when (syncStatus) {
        CloudSyncStatus.SYNCED -> AxisGreen
        CloudSyncStatus.LOCAL_SAVED -> palette.accentTeal
        CloudSyncStatus.ERROR, CloudSyncStatus.DIRTY -> SignalCoral
        CloudSyncStatus.SAVING, CloudSyncStatus.LOADING -> palette.inkMuted
    }
    val syncTag = when (syncStatus) {
        CloudSyncStatus.SYNCED -> "CLOUD"
        CloudSyncStatus.LOCAL_SAVED -> "LOCAL"
        CloudSyncStatus.SAVING -> "SAVE…"
        CloudSyncStatus.LOADING -> "LOAD…"
        CloudSyncStatus.DIRTY -> "EDIT*"
        CloudSyncStatus.ERROR -> "ERR!"
    }
    val isSyncAlert = syncStatus == CloudSyncStatus.DIRTY || syncStatus == CloudSyncStatus.ERROR

    FrostedIslandSurface(
        cornerRadius = 16.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isCompactPhone = maxWidth < 520.dp

            val titlePill: @Composable (Modifier) -> Unit = { pillMod ->
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = palette.glassWell,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = pillMod
                        .height(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable(onClick = onRenameClick)
                        .testTag("scene_title_pill"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = palette.accentLime,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .clickable(onClick = onOpenScenesTab),
                        ) {
                            Text(
                                text = "01",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.onAccentLime,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            text = projectName.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            val syncPill: @Composable () -> Unit = {
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = if (isSyncAlert) {
                        SignalCoral.copy(alpha = if (palette.isDark) 0.24f else 0.28f)
                    } else {
                        palette.glassWell
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isSyncAlert) SignalCoral.copy(alpha = 0.7f) else palette.hairline,
                    ),
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable(onClick = onSaveNow)
                        .testTag("cloud_sync_status_button"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 9.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(syncColor),
                        )
                        Text(
                            text = syncTag,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary,
                        )
                    }
                }
            }

            if (isCompactPhone) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        titlePill(Modifier.weight(1f))
                        syncPill()
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CompactHeaderActionButton(
                            icon = if (isDarkStudio) Icons.Rounded.WbSunny else Icons.Rounded.DarkMode,
                            shortLabel = if (isDarkStudio) "LIGHT" else "DARK",
                            desc = if (isDarkStudio) "Switch to Light Frost studio" else "Switch to Dark Obsidian studio",
                            enabled = true,
                            highlighted = isDarkStudio,
                            tag = "studio_theme_toggle",
                            onClick = onToggleDarkStudio,
                            modifier = Modifier.weight(1f),
                        )
                        CompactHeaderActionButton(
                            icon = Icons.AutoMirrored.Rounded.Undo,
                            shortLabel = "UNDO",
                            desc = stringResource(R.string.cd_undo),
                            enabled = canUndo,
                            tag = "undo_button",
                            onClick = onUndo,
                            modifier = Modifier.weight(1f),
                        )
                        CompactHeaderActionButton(
                            icon = Icons.AutoMirrored.Rounded.Redo,
                            shortLabel = "REDO",
                            desc = stringResource(R.string.cd_redo),
                            enabled = canRedo,
                            tag = "redo_button",
                            onClick = onRedo,
                            modifier = Modifier.weight(1f),
                        )
                        CompactHeaderActionButton(
                            icon = Icons.Rounded.Save,
                            shortLabel = "SAVE",
                            desc = "Save scene",
                            enabled = true,
                            tag = "save_now_button",
                            onClick = onSaveNow,
                            modifier = Modifier.weight(1f),
                        )
                        CompactHeaderActionButton(
                            icon = Icons.AutoMirrored.Rounded.HelpOutline,
                            shortLabel = "HELP",
                            desc = stringResource(R.string.cd_open_onboarding),
                            enabled = true,
                            tag = "onboarding_help_button",
                            onClick = onOpenGuide,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    titlePill(Modifier.weight(1f))
                    syncPill()
                    CompactHeaderIconPad(
                        icon = if (isDarkStudio) Icons.Rounded.WbSunny else Icons.Rounded.DarkMode,
                        desc = if (isDarkStudio) "Switch to Light Frost studio" else "Switch to Dark Obsidian studio",
                        enabled = true,
                        highlighted = isDarkStudio,
                        tag = "studio_theme_toggle",
                        onClick = onToggleDarkStudio,
                    )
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
            }
        }
    }
}

@Composable
private fun CompactHeaderActionButton(
    icon: ImageVector,
    shortLabel: String,
    desc: String,
    enabled: Boolean,
    highlighted: Boolean = false,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val shape = RoundedCornerShape(10.dp)
    val bg = when {
        !enabled -> palette.glassWell.copy(alpha = 0.45f)
        highlighted -> palette.accentLime
        else -> palette.glassCard
    }
    val fg = when {
        !enabled -> palette.inkMuted
        highlighted -> palette.onAccentLime
        else -> palette.inkPrimary
    }
    Surface(
        shape = shape,
        color = bg,
        border = BorderStroke(1.dp, if (highlighted) palette.accentLime else palette.hairline),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 42.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = fg,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = shortLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

@Composable
private fun CompactHeaderIconPad(
    icon: ImageVector,
    desc: String,
    enabled: Boolean,
    highlighted: Boolean = false,
    tag: String,
    onClick: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    val shape = RoundedCornerShape(10.dp)
    val bg = when {
        !enabled -> palette.glassWell.copy(alpha = 0.45f)
        highlighted -> palette.accentLime
        else -> palette.glassCard
    }
    val fg = when {
        !enabled -> palette.inkMuted
        highlighted -> palette.onAccentLime
        else -> palette.inkPrimary
    }
    Surface(
        shape = shape,
        color = bg,
        border = BorderStroke(1.dp, if (highlighted) palette.accentLime else palette.hairline),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Floating left vertical frosted-glass geometric CAD tool rail.
 * Sits cleanly beside the unobstructed 3D viewport with zero overlap.
 */
@Composable
fun ViewportToolRail(
    activeTool: CadTool,
    gridSnap: Boolean,
    sectionEnabled: Boolean,
    isWideScreen: Boolean,
    onSelectTool: (CadTool) -> Unit,
    onToggleGridSnap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    FrostedIslandSurface(
        cornerRadius = 16.dp,
        modifier = modifier.width(56.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val tightRail = maxHeight < 350.dp
            val itemGap = if (tightRail) 2.dp else 4.dp
            val btnMod: androidx.compose.foundation.layout.ColumnScope.() -> Modifier = {
                if (tightRail) {
                    Modifier.weight(1f, fill = false).heightIn(min = 32.dp, max = 44.dp)
                } else {
                    Modifier
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 5.dp, horizontal = 4.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(itemGap),
                    modifier = if (tightRail) Modifier.weight(1f) else Modifier,
                ) {
                    GeometricToolRailButton(
                        icon = Icons.Rounded.NearMe,
                        label = "Select",
                        selected = activeTool == CadTool.SELECT,
                        tag = "tool_select",
                        onClick = { onSelectTool(CadTool.SELECT) },
                        modifier = btnMod(),
                    )
                    GeometricToolRailButton(
                        icon = Icons.Rounded.OpenWith,
                        label = "Move",
                        selected = activeTool == CadTool.MOVE,
                        tag = "tool_move",
                        onClick = { onSelectTool(CadTool.MOVE) },
                        modifier = btnMod(),
                    )
                    GeometricToolRailButton(
                        icon = Icons.AutoMirrored.Rounded.RotateRight,
                        label = "Rotate",
                        selected = activeTool == CadTool.ROTATE,
                        tag = "tool_rotate",
                        onClick = { onSelectTool(CadTool.ROTATE) },
                        modifier = btnMod(),
                    )
                    GeometricToolRailButton(
                        icon = Icons.Rounded.AspectRatio,
                        label = "Scale",
                        selected = activeTool == CadTool.SCALE,
                        tag = "tool_scale",
                        onClick = { onSelectTool(CadTool.SCALE) },
                        modifier = btnMod(),
                    )
                    GeometricToolRailButton(
                        icon = Icons.Rounded.Height,
                        label = "Extrude",
                        selected = activeTool == CadTool.EXTRUDE,
                        tag = "tool_extrude",
                        onClick = { onSelectTool(CadTool.EXTRUDE) },
                        modifier = btnMod(),
                    )
                    GeometricToolRailButton(
                        icon = Icons.Rounded.Straighten,
                        label = "Measure",
                        selected = activeTool == CadTool.MEASURE,
                        tag = "tool_measure",
                        onClick = { onSelectTool(CadTool.MEASURE) },
                        modifier = btnMod(),
                    )
                    if (isWideScreen) {
                        GeometricToolRailButton(
                            icon = Icons.Rounded.ContentCut,
                            label = "Section Cut",
                            selected = activeTool == CadTool.SECTION,
                            ledColor = if (sectionEnabled) SignalCoral else null,
                            tag = "rail_tool_section",
                            onClick = { onSelectTool(CadTool.SECTION) },
                            modifier = btnMod(),
                        )
                    }
                }

                // Bottom quick SNAP LED indicator button
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (gridSnap) palette.glassCard else palette.glassWell,
                    border = BorderStroke(1.dp, if (gridSnap) palette.accentLime.copy(alpha = 0.85f) else palette.hairline),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(width = 44.dp, height = if (tightRail) 32.dp else 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleGridSnap)
                        .testTag("rail_snap_toggle"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.GridOn,
                            contentDescription = if (gridSnap) "Grid snap on" else "Grid snap off",
                            tint = if (gridSnap) {
                                if (palette.isDark) palette.accentLime else palette.inkPrimary
                            } else {
                                palette.inkMuted
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating frosted-glass telemetry & camera preset capsule strip directly beneath the 3D viewfinder.
 */
@Composable
fun ViewportTelemetryStrip(
    uiState: CadEditorUiState,
    onPreset: (CameraPreset) -> Unit,
    onToggleProjection: () -> Unit,
    onFrameSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val diag = uiState.sceneDiagnostics
    val liveStatus = when {
        uiState.gizmoDeltaLabel != null -> uiState.gizmoDeltaLabel
        uiState.toastMessage != null -> uiState.toastMessage
        uiState.stylusActive -> "STYLUS ${(uiState.stylusPressure * 100).toInt()}%"
        diag.triangleCount > 0 -> String.format(Locale.US, "%d△ · %.0fmm³", diag.triangleCount, diag.volumeMm3)
        else -> "VWFNDR · ${uiState.activeTool.label.uppercase()}"
    }
    val highlightStatus = uiState.gizmoDeltaLabel != null || uiState.toastMessage != null

    FrostedIslandSurface(
        cornerRadius = 14.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 6.dp, vertical = 3.dp),
        ) {
            // Live mini XYZ RGB axis triad
            LiveAxisTriad(
                camera = uiState.camera,
                modifier = Modifier.size(28.dp),
            )

            // Live telemetry / delta / toast readout pill
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = if (highlightStatus) palette.accentLime else palette.glassWell,
                border = BorderStroke(1.dp, if (highlightStatus) palette.accentLime else palette.hairline),
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .testTag(if (uiState.gizmoDeltaLabel != null) "gizmo_delta_hud" else "telemetry_readout"),
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.padding(horizontal = 7.dp),
                ) {
                    Text(
                        text = liveStatus.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (highlightStatus) palette.onAccentLime else palette.inkPrimary,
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
    }
}

@Composable
private fun LiveAxisTriad(
    camera: CadCamera,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = palette.glassWell,
        border = BorderStroke(1.dp, palette.hairline),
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
    onToggleInfiniteGrid: () -> Unit = {},
    onToggleOrthoViewLock: () -> Unit = {},
    onToggleGridSnap: () -> Unit = {},
    onSelectSketchFilletRadius: (Float) -> Unit = {},
    onSelectConstraintKind: (SketchConstraintKind) -> Unit = {},
    onClearConstraintPick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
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

        // Row 3: 2D Grid Edit & Constraint Tools (Dim, Trim, Extend, Fillet, Constrain)
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val compactPad = PaddingValues(horizontal = 2.dp, vertical = 5.dp)
            HardwareSegmentChip(
                label = "DIM",
                selected = activeTool == CadTool.SKETCH_DIM,
                activeFill = ElectricCyan,
                tag = "sketch_tool_dim",
                contentPadding = compactPad,
                onClick = { onSelectTool(CadTool.SKETCH_DIM) },
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = "TRIM",
                selected = activeTool == CadTool.SKETCH_TRIM,
                activeFill = SignalCoral,
                tag = "sketch_tool_trim",
                contentPadding = compactPad,
                onClick = { onSelectTool(CadTool.SKETCH_TRIM) },
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = "EXT",
                selected = activeTool == CadTool.SKETCH_EXTEND,
                activeFill = SignalLime,
                tag = "sketch_tool_extend",
                contentPadding = compactPad,
                onClick = { onSelectTool(CadTool.SKETCH_EXTEND) },
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = "FILLET",
                selected = activeTool == CadTool.SKETCH_FILLET,
                activeFill = SignalLime,
                tag = "sketch_tool_fillet",
                contentPadding = compactPad,
                onClick = { onSelectTool(CadTool.SKETCH_FILLET) },
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = "CONST",
                selected = activeTool == CadTool.SKETCH_CONSTRAINT,
                activeFill = PrecisionAmber,
                tag = "sketch_tool_constraint",
                contentPadding = compactPad,
                onClick = { onSelectTool(CadTool.SKETCH_CONSTRAINT) },
                modifier = Modifier.weight(1f),
            )
        }

        // Bottom Context Plate: Plane & Grid OR Text Stamp OR Curve Finish
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.glassCard,
            border = BorderStroke(1.dp, palette.hairline),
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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accentLime,
                                contentColor = palette.onAccentLime,
                            ),
                            shape = RoundedCornerShape(10.dp),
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
                            label = if (uiState.orthoViewLocked) "LOCK" else "2D",
                            selected = uiState.orthoViewLocked,
                            tag = "sketch_align_2d_button",
                            onClick = {
                                if (uiState.orthoViewLocked) onToggleOrthoViewLock() else onAlignSketchView()
                            },
                            modifier = Modifier.weight(0.95f),
                        )
                        HardwareSegmentChip(
                            label = if (uiState.showInfiniteGrid) "GRID" else "NO GRD",
                            selected = uiState.showInfiniteGrid,
                            tag = "infinite_grid_toggle_chip",
                            onClick = onToggleInfiniteGrid,
                            modifier = Modifier.weight(1.05f),
                        )
                        if (uiState.customSketchPlaneFrame != null) {
                            HardwareSegmentChip(
                                label = "RST",
                                selected = true,
                                activeFill = SignalCoral,
                                tag = "clear_face_plane_button",
                                onClick = onClearFacePlane,
                                modifier = Modifier.weight(0.85f),
                            )
                        }
                    }

                    // Bottom line: Sketch Edit Presets OR Curve Finish / Clear OR Grid Snap Presets
                    if (activeTool.isSketchEditTool) {
                        when (activeTool) {
                            CadTool.SKETCH_FILLET -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "TAP CORNER",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(end = 2.dp),
                                    )
                                    listOf(1f, 2f, 3f, 5f).forEach { rMm ->
                                        val label = "R${rMm.toInt()}"
                                        HardwareSegmentChip(
                                            label = label,
                                            selected = kotlin.math.abs(uiState.sketchFilletRadiusMm - rMm) < 0.1f,
                                            activeFill = SignalLime,
                                            tag = "sketch_fillet_r${rMm.toInt()}",
                                            onClick = { onSelectSketchFilletRadius(rMm) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                            CadTool.SKETCH_TRIM -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "TAP EDGE TO TRIM",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    HardwareSegmentChip(
                                        label = if (uiState.showInfiniteGrid) "GRID" else "NO GRD",
                                        selected = uiState.showInfiniteGrid,
                                        tag = "sketch_edit_grid_chip",
                                        onClick = onToggleInfiniteGrid,
                                    )
                                }
                            }
                            CadTool.SKETCH_EXTEND -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "TAP END TO EXTEND",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    HardwareSegmentChip(
                                        label = if (uiState.showInfiniteGrid) "GRID" else "NO GRD",
                                        selected = uiState.showInfiniteGrid,
                                        tag = "sketch_edit_grid_chip",
                                        onClick = onToggleInfiniteGrid,
                                    )
                                }
                            }
                            CadTool.SKETCH_DIM -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "TAP EDGE / CORNER · mm / °",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    HardwareSegmentChip(
                                        label = if (uiState.orthoViewLocked) "LOCK" else "2D",
                                        selected = uiState.orthoViewLocked,
                                        tag = "sketch_edit_ortho_chip",
                                        onClick = {
                                            if (uiState.orthoViewLocked) onToggleOrthoViewLock() else onAlignSketchView()
                                        },
                                    )
                                }
                            }
                            CadTool.SKETCH_CONSTRAINT -> {
                                val cPad = PaddingValues(horizontal = 2.dp, vertical = 5.dp)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    HardwareSegmentChip(
                                        label = "∥ PAR",
                                        selected = uiState.activeConstraintKind == SketchConstraintKind.PARALLEL,
                                        activeFill = ElectricCyan,
                                        tag = "constraint_mode_parallel",
                                        contentPadding = cPad,
                                        onClick = { onSelectConstraintKind(SketchConstraintKind.PARALLEL) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    HardwareSegmentChip(
                                        label = "⊥ PERP",
                                        selected = uiState.activeConstraintKind == SketchConstraintKind.PERPENDICULAR,
                                        activeFill = PrecisionAmber,
                                        tag = "constraint_mode_perpendicular",
                                        contentPadding = cPad,
                                        onClick = { onSelectConstraintKind(SketchConstraintKind.PERPENDICULAR) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    HardwareSegmentChip(
                                        label = "◎ CONC",
                                        selected = uiState.activeConstraintKind == SketchConstraintKind.CONCENTRIC,
                                        activeFill = SignalCoral,
                                        tag = "constraint_mode_concentric",
                                        contentPadding = cPad,
                                        onClick = { onSelectConstraintKind(SketchConstraintKind.CONCENTRIC) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    HardwareSegmentChip(
                                        label = "= EQ",
                                        selected = uiState.activeConstraintKind == SketchConstraintKind.EQUAL_LENGTH,
                                        activeFill = SignalLime,
                                        tag = "constraint_mode_equal",
                                        contentPadding = cPad,
                                        onClick = { onSelectConstraintKind(SketchConstraintKind.EQUAL_LENGTH) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (uiState.pendingConstraintPick != null) {
                                        HardwareSegmentChip(
                                            label = "CLR",
                                            selected = false,
                                            tag = "constraint_pick_clear",
                                            contentPadding = cPad,
                                            onClick = onClearConstraintPick,
                                        )
                                    }
                                }
                            }
                            else -> Unit
                        }
                    } else if (activeTool.isCurveTapTool) {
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
                                color = palette.inkSecondary,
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
                                shape = RoundedCornerShape(9.dp),
                                color = if (canFinish) palette.accentLime else palette.glassWell,
                                border = BorderStroke(1.dp, if (canFinish) palette.accentLime else palette.hairline),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 32.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable(enabled = canFinish, onClick = onFinishSketch)
                                    .testTag("sketch_finish_button"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    val finishFg = if (canFinish) palette.onAccentLime else palette.inkMuted
                                    Icon(Icons.Rounded.Check, null, tint = finishFg, modifier = Modifier.size(13.dp))
                                    Text("FINISH", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = finishFg)
                                }
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            HardwareSegmentChip(
                                label = "Free",
                                selected = !uiState.gridSnap,
                                tag = "sketch_snap_free",
                                onClick = {
                                    if (uiState.gridSnap) onToggleGridSnap()
                                },
                                modifier = Modifier.weight(0.95f),
                            )
                            listOf(1f to "1mm", 2.5f to "2.5", 5f to "5mm", 10f to "10").forEach { (stepMm, label) ->
                                val tagLabel = if (stepMm == 2.5f) "2.5mm" else if (stepMm == 10f) "10mm" else label
                                HardwareSegmentChip(
                                    label = label,
                                    selected = uiState.gridSnap && kotlin.math.abs(uiState.moveSnapMm - stepMm) < 0.01f,
                                    tag = "sketch_snap_$tagLabel",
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
 * Floating 6-Tab Bottom Spatial Dock Bar (Portrait / Compact layout).
 */
@Composable
fun WorkbenchBottomTabBar(
    activeTab: WorkbenchDeckTab,
    objectCount: Int,
    onSelectTab: (WorkbenchDeckTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    FrostedIslandSurface(
        cornerRadius = 16.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 5.dp, vertical = 4.dp),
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
                    activeFill = if (tab == WorkbenchDeckTab.STUDIO) palette.accentPeriwinkle else SignalLime,
                    ledColor = if (activeTab == tab) palette.onAccentLime else null,
                    tag = "deck_tab_${tab.name.lowercase()}",
                    minHeight = 48.dp,
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
