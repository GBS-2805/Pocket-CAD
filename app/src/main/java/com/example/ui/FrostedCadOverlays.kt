package com.example.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AlignVerticalBottom
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BorderStyle
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ControlCamera
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Grid4x4
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.JoinFull
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PanoramaFishEye
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cad.BooleanOperation
import com.example.cad.BrepKernel
import com.example.cad.InfiniteGridMath
import com.example.cad.ManufacturabilitySeverity
import com.example.cad.ParametricSketchLinkEngine
import com.example.data.CadKind
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.ObsidianInkPrimary
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadTool
import com.example.viewmodel.CameraNavMode
import com.example.viewmodel.CloudSyncStatus

enum class ActiveFrostPopover {
    NONE,
    COMMANDS,
    BOOL,
    TOOL_PARAMS,
    ADD,
    TREE,
    MODS,
    STYLE,
    EXPORT,
    SCENES,
    CLOUD,
    GUIDE,
    MENU,
}

enum class FrostToolCategory(val label: String, val tag: String) {
    ALL("ALL", "pill_cat_all"),
    FORM("FORM", "pill_cat_form"),
    MOD("MOD", "pill_cat_mod"),
    VIEW("VIEW", "pill_cat_view"),
}

/**
 * Single ultra-slim frosted-glass top floating capsule (milky alabaster in Light, smoked black in Dark):
 * [Home] [Scene Name] [LED] [Export] [...]
 */
@Composable
fun FrostTopCapsule(
    projectName: String,
    syncStatus: CloudSyncStatus,
    isBusy: Boolean,
    isMenuOpen: Boolean,
    isExportOpen: Boolean,
    onOpenScenes: () -> Unit,
    onRenameClick: () -> Unit,
    onToggleExport: () -> Unit,
    onToggleMenu: () -> Unit,
    onSyncClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val ledColor = when {
        isBusy -> SignalLime
        syncStatus == CloudSyncStatus.SYNCED -> AxisGreen
        syncStatus == CloudSyncStatus.LOCAL_SAVED -> SignalCoral
        syncStatus == CloudSyncStatus.SAVING || syncStatus == CloudSyncStatus.LOADING -> SignalLime
        else -> SignalCoral
    }

    FrostCapsulePill(
        cornerRadius = 999.dp,
        elevated = true,
        modifier = modifier
            .widthIn(max = 420.dp)
            .testTag("frost_top_capsule"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenScenes)
                    .testTag("top_scenes_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = "Scenes",
                    tint = palette.inkPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }

            Text(
                text = projectName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = 48.dp, max = 160.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onRenameClick)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .testTag("scene_title_pill"),
            )

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onSyncClick)
                    .padding(horizontal = 2.dp)
                    .semantics { contentDescription = "Save status: ${syncStatus.label}" }
                    .testTag("cloud_sync_status_button"),
            ) {
                FrostStatusLedDot(color = ledColor, size = 8.dp)
            }

            Surface(
                shape = CircleShape,
                color = if (isExportOpen) SignalLime else palette.glassWell.copy(alpha = 0.78f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onToggleExport)
                    .testTag("top_export_button"),
            ) {
                Text(
                    text = "Export",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isExportOpen) palette.onAccentLime else palette.inkPrimary,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isMenuOpen) SignalLime else Color.Transparent)
                    .clickable(onClick = onToggleMenu)
                    .testTag("top_menu_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "More actions",
                    tint = if (isMenuOpen) palette.onAccentLime else palette.inkPrimary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

/**
 * Shapr3D-inspired contextual chip strip sitting softly beneath the top capsule.
 * Surfaces only 2–4 high-probability actions for the active selection or tool.
 */
@Composable
fun FrostContextStrip(
    uiState: CadEditorUiState,
    isParamsOpen: Boolean,
    onSelectTool: (CadTool) -> Unit,
    onToggleToolParams: () -> Unit,
    onTriggerBoolean: (BooleanOperation) -> Unit,
    onOpenMods: () -> Unit,
    onToggleIsolate: () -> Unit,
    onDropToFloor: () -> Unit,
    onLoft: () -> Unit,
    onToggleInfiniteGrid: () -> Unit = {},
    onToggleOrthoViewLock: () -> Unit = {},
    onCycleSnapPreset: () -> Unit = {},
    onOpenSketchOffset: () -> Unit = {},
    onSketchCornerFillet: () -> Unit = {},
    onAutoConstrainHV: () -> Unit = {},
    onOpenIsoHole: () -> Unit = {},
    onTrimSketches: () -> Unit = {},
    onJumpToSourceSketch: () -> Unit = {},
    onJumpToLinkedSolid: () -> Unit = {},
    onOpenManufacturability: () -> Unit = {},
    onOpenConstraintInspector: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val solidCount = uiState.selectedSolidIds.size
    val sketchCount = uiState.selectedSketchIds.size
    val activeTool = uiState.activeTool
    val primaryObj = uiState.primarySelected
    val linkedSolidCount = if (primaryObj != null && primaryObj.kind.isSketchKind) {
        ParametricSketchLinkEngine.linkedSolidCountForSketch(primaryObj.objId, uiState.objects)
    } else 0
    val isLinkedDerivedSolid = primaryObj != null && ParametricSketchLinkEngine.isLinkedSolid(primaryObj)
    val mfgReport = uiState.manufacturabilityReport

    val hasToolBadge = activeTool != CadTool.SELECT
    val hasOrthoLock = uiState.orthoViewLocked
    val hasSelectionChips = solidCount >= 1 || sketchCount >= 1 || uiState.isIsolated
    val hasMfgChip = mfgReport != null && (solidCount >= 1 || mfgReport.severity != ManufacturabilitySeverity.OK)
    if (!hasToolBadge && !hasSelectionChips && !hasOrthoLock && !hasMfgChip) return

    FrostCapsulePill(
        cornerRadius = 999.dp,
        modifier = modifier.testTag("frost_context_strip"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        ) {
            if (hasToolBadge) {
                ContextPillChip(
                    label = "${activeTool.label} ▾",
                    selected = isParamsOpen,
                    tag = "context_tool_params_chip",
                    onClick = onToggleToolParams,
                )
            }

            when {
                uiState.isIsolated -> {
                    ContextPillChip(
                        label = "Exit Isolate",
                        selected = true,
                        activeColor = SignalCoral,
                        tag = "context_isolate_chip",
                        onClick = onToggleIsolate,
                    )
                }
                solidCount >= 2 -> {
                    ContextPillChip("Union", tag = "ctx_union") { onTriggerBoolean(BooleanOperation.UNION) }
                    ContextPillChip("Cut", tag = "ctx_sub") { onTriggerBoolean(BooleanOperation.DIFFERENCE) }
                    ContextPillChip("Int", tag = "ctx_int") { onTriggerBoolean(BooleanOperation.INTERSECT) }
                }
                sketchCount >= 2 -> {
                    ContextPillChip("Trim", tag = "ctx_trim", onClick = onTrimSketches)
                    ContextPillChip("Loft", tag = "ctx_loft", onClick = onLoft)
                    ContextPillChip("2D Bool", tag = "ctx_2d_bool", onClick = onToggleToolParams)
                }
                sketchCount == 1 -> {
                    ContextPillChip("Offset", tag = "ctx_sketch_offset", onClick = onOpenSketchOffset)
                    ContextPillChip("Fillet", tag = "ctx_sketch_fillet", onClick = onSketchCornerFillet)
                    ContextPillChip("Auto HV", tag = "ctx_sketch_autohv", onClick = onAutoConstrainHV)
                    ContextPillChip("Hole", tag = "ctx_sketch_hole", onClick = onOpenIsoHole)
                    ContextPillChip("Extrude", selected = activeTool == CadTool.EXTRUDE, tag = "ctx_sketch_extrude") { onSelectTool(CadTool.EXTRUDE) }
                    if (linkedSolidCount > 0) {
                        ContextPillChip(
                            label = "↗ $linkedSolidCount Solid",
                            selected = true,
                            activeColor = SignalLime,
                            tag = "ctx_linked_solid_chip",
                            onClick = onJumpToLinkedSolid,
                        )
                    }
                    ContextPillChip(
                        label = "Inspect",
                        tag = "ctx_constraint_inspector_chip",
                        onClick = onOpenConstraintInspector,
                    )
                }
                solidCount == 1 -> {
                    if (isLinkedDerivedSolid) {
                        ContextPillChip(
                            label = "↗ Sketch",
                            selected = true,
                            activeColor = SignalLime,
                            tag = "ctx_source_sketch_chip",
                            onClick = onJumpToSourceSketch,
                        )
                    } else if (!hasToolBadge) {
                        ContextPillChip("Fillet", onClick = { onSelectTool(CadTool.FILLET) })
                        ContextPillChip("Chamfer", onClick = { onSelectTool(CadTool.CHAMFER) })
                        ContextPillChip("Mods", onClick = onOpenMods)
                    }
                    if (isLinkedDerivedSolid || primaryObj?.kind == CadKind.NURBS_SURFACE) {
                        ContextPillChip(
                            label = "Inspect",
                            tag = "ctx_constraint_inspector_chip",
                            onClick = onOpenConstraintInspector,
                        )
                    }
                    ContextPillChip(
                        label = "Isolate",
                        tag = "context_isolate_chip",
                        onClick = onToggleIsolate,
                    )
                }
                activeTool.isSketchTool || hasOrthoLock -> {
                    ContextPillChip(
                        label = if (uiState.orthoViewLocked) "2D Lock" else "2D",
                        selected = uiState.orthoViewLocked,
                        tag = "context_ortho_lock_chip",
                        onClick = onToggleOrthoViewLock,
                    )
                    ContextPillChip(
                        label = if (uiState.showInfiniteGrid) "Grid" else "No Grid",
                        selected = uiState.showInfiniteGrid,
                        tag = "context_grid_toggle_chip",
                        onClick = onToggleInfiniteGrid,
                    )
                    ContextPillChip(
                        label = InfiniteGridMath.formatSnapLabel(uiState.gridSnap, uiState.moveSnapMm),
                        selected = uiState.gridSnap,
                        tag = "context_snap_cycle_chip",
                        onClick = onCycleSnapPreset,
                    )
                }
            }
            if (hasMfgChip && mfgReport != null) {
                val badgeColor = when (mfgReport.severity) {
                    ManufacturabilitySeverity.OK -> SignalLime
                    ManufacturabilitySeverity.WARN -> PrecisionAmber
                    ManufacturabilitySeverity.CRITICAL -> SignalCoral
                }
                ContextPillChip(
                    label = mfgReport.shortBadge,
                    selected = mfgReport.severity != ManufacturabilitySeverity.OK,
                    activeColor = badgeColor,
                    tag = "ctx_mfg_status_chip",
                    onClick = onOpenManufacturability,
                )
            }
        }
    }
}

@Composable
private fun ContextPillChip(
    label: String,
    selected: Boolean = false,
    activeColor: Color = SignalLime,
    tag: String? = null,
    onClick: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        shape = CircleShape,
        color = if (selected) activeColor else Color.Transparent,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .let { if (tag != null) it.testTag(tag) else it },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) palette.onAccentLime else palette.inkPrimary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
        )
    }
}

/**
 * One-finger phone thumb utility bar positioned directly above the bottom pill toolbar.
 * Keeps Undo, Redo, 1-finger camera mode (Orbit/Pan/Zoom), Add (+), and Multi-Select (+Sel)
 * effortlessly inside the thumb arc with 48.dp interactive touch targets.
 */
@Composable
fun FrostThumbUtilityStrip(
    canUndo: Boolean,
    canRedo: Boolean,
    cameraNavMode: CameraNavMode,
    multiSelectMode: Boolean,
    isAddOpen: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCycleCameraNavMode: () -> Unit,
    onToggleAdd: () -> Unit,
    onToggleMultiSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val navIcon = when (cameraNavMode) {
        CameraNavMode.ORBIT -> Icons.Rounded.ControlCamera
        CameraNavMode.PAN -> Icons.Rounded.PanTool
        CameraNavMode.ZOOM -> Icons.Rounded.ZoomIn
    }
    val navActive = cameraNavMode != CameraNavMode.ORBIT

    FrostCapsulePill(
        cornerRadius = 999.dp,
        elevated = false,
        modifier = modifier
            .widthIn(max = 396.dp)
            .testTag("frost_thumb_utility_strip"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canUndo, onClick = onUndo)
                    .testTag("thumb_undo_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = "Undo",
                    tint = if (canUndo) palette.inkPrimary else palette.inkMuted,
                    modifier = Modifier.size(19.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canRedo, onClick = onRedo)
                    .testTag("thumb_redo_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Redo,
                    contentDescription = "Redo",
                    tint = if (canRedo) palette.inkPrimary else palette.inkMuted,
                    modifier = Modifier.size(19.dp),
                )
            }
            Surface(
                shape = CircleShape,
                color = if (navActive) SignalLime else palette.glassWell.copy(alpha = 0.78f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onCycleCameraNavMode)
                    .testTag("thumb_camera_mode_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = navIcon,
                        contentDescription = "Camera drag mode: ${cameraNavMode.label}",
                        tint = if (navActive) palette.onAccentLime else palette.inkPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = cameraNavMode.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (navActive) palette.onAccentLime else palette.inkPrimary,
                        maxLines = 1,
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isAddOpen) SignalLime else palette.glassWell.copy(alpha = 0.72f))
                    .clickable(onClick = onToggleAdd)
                    .testTag("thumb_add_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add primitive or sketch",
                    tint = if (isAddOpen) palette.onAccentLime else palette.inkPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Surface(
                shape = CircleShape,
                color = if (multiSelectMode) SignalLime else palette.glassWell.copy(alpha = 0.72f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onToggleMultiSelect)
                    .testTag("thumb_multiselect_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryAddCheck,
                        contentDescription = "Multi-select mode",
                        tint = if (multiSelectMode) palette.onAccentLime else palette.inkPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (multiSelectMode) "Multi" else "+Sel",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (multiSelectMode) palette.onAccentLime else palette.inkPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Top-right compact 3D Orientation Cube (tap to cycle Top / Front / Right / Iso)
 * + Snap pill (+ optional 4-icon view bar on tablet landscape).
 */
@Composable
fun FrostOrientationCorner(
    isDarkStudio: Boolean,
    gridSnap: Boolean,
    moveSnapMm: Float,
    sectionEnabled: Boolean,
    isWideScreen: Boolean,
    isStyleOpen: Boolean,
    onCycleCamera: () -> Unit,
    onToggleSnap: () -> Unit,
    onToggleStyle: () -> Unit,
    onToggleSection: () -> Unit,
    onFrameSelection: () -> Unit,
    orthoViewLocked: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val edgeColor = if (isDarkStudio) ObsidianInkPrimary.copy(alpha = 0.72f) else palette.inkPrimary.copy(alpha = 0.72f)
    val faceFill = if (isDarkStudio) Color(0xFF1D222A).copy(alpha = 0.78f) else Color.White.copy(alpha = 0.65f)
    val labelColor = if (isDarkStudio) ObsidianInkPrimary.copy(alpha = 0.85f) else palette.inkPrimary.copy(alpha = 0.85f)

    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(50.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onCycleCamera)
                .testTag("view_cube_button"),
        ) {
            Canvas(modifier = Modifier.size(44.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f + 1.dp.toPx()
                val r = 13.5.dp.toPx()
                val top = Offset(cx, cy - r)
                val tr = Offset(cx + r * 0.86f, cy - r * 0.5f)
                val br = Offset(cx + r * 0.86f, cy + r * 0.5f)
                val bot = Offset(cx, cy + r)
                val bl = Offset(cx - r * 0.86f, cy + r * 0.5f)
                val tl = Offset(cx - r * 0.86f, cy - r * 0.5f)
                val mid = Offset(cx, cy)

                val cubePath = Path().apply {
                    moveTo(top.x, top.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y)
                    lineTo(bot.x, bot.y); lineTo(bl.x, bl.y); lineTo(tl.x, tl.y); close()
                }
                drawPath(cubePath, color = faceFill)
                drawPath(cubePath, color = edgeColor, style = Stroke(width = 1.2.dp.toPx()))
                drawLine(edgeColor, tl, mid, strokeWidth = 1.dp.toPx())
                drawLine(edgeColor, tr, mid, strokeWidth = 1.dp.toPx())
                drawLine(edgeColor, bot, mid, strokeWidth = 1.dp.toPx())

                drawLine(AxisRed, br, Offset(br.x + 6.dp.toPx(), br.y + 3.dp.toPx()), strokeWidth = 1.8.dp.toPx())
                drawLine(AxisGreen, bl, Offset(bl.x - 6.dp.toPx(), bl.y + 3.dp.toPx()), strokeWidth = 1.8.dp.toPx())
                drawLine(AxisBlue, top, Offset(top.x, top.y - 6.dp.toPx()), strokeWidth = 1.8.dp.toPx())
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                if (orthoViewLocked) {
                    FrostStatusLedDot(color = SignalLime, size = 5.dp)
                }
                Text(
                    text = if (orthoViewLocked) "2D" else "3D",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                    fontWeight = FontWeight.Bold,
                    color = if (orthoViewLocked) SignalLime else labelColor,
                )
            }
        }

        FrostCapsulePill(
            cornerRadius = 999.dp,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable(onClick = onToggleSnap)
                .testTag("snap_corner_pill"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                if (gridSnap) {
                    FrostStatusLedDot(color = SignalLime, size = 6.dp)
                }
                val snapText = if (gridSnap) {
                    if (moveSnapMm % 1f == 0f) "${moveSnapMm.toInt()}mm" else "${moveSnapMm}mm"
                } else "Free"
                Text(
                    text = snapText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkPrimary,
                )
            }
        }

        if (isWideScreen) {
            FrostCapsulePill(cornerRadius = 16.dp) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(4.dp),
                ) {
                    FrostCircleButton(
                        icon = Icons.Rounded.Palette,
                        label = "Shade",
                        showLabel = false,
                        buttonSize = 36.dp,
                        selected = isStyleOpen,
                        tag = "wide_style_button",
                        onClick = onToggleStyle,
                    )
                    FrostCircleButton(
                        icon = Icons.Rounded.GridOn,
                        label = "Snap",
                        showLabel = false,
                        buttonSize = 36.dp,
                        selected = gridSnap,
                        onClick = onToggleSnap,
                    )
                    FrostCircleButton(
                        icon = Icons.Rounded.ContentCut,
                        label = "Cut",
                        showLabel = false,
                        buttonSize = 36.dp,
                        selected = sectionEnabled,
                        activeFill = SignalCoral,
                        onClick = onToggleSection,
                    )
                    FrostCircleButton(
                        icon = Icons.Rounded.ViewInAr,
                        label = "Fit",
                        showLabel = false,
                        buttonSize = 36.dp,
                        onClick = onFrameSelection,
                    )
                }
            }
        }
    }
}

/**
 * Hybrid Frosted-Glass Bottom Pill Toolbar (milky alabaster in Light, smoked obsidian black in Dark):
 * - Phone (`!isWideScreen`): Collapsed ultra-slim 1×6 pill that expands (tap handle or swipe UP) into
 *   a zero-scroll drawer with Search + Hybrid Tool Category tabs (`ALL`, `FORM`, `MOD`, `VIEW`).
 * - Tablet (`isWideScreen`): Always-visible compact 2×6 frosted pill with direct modifier/stack routing.
 */
@Composable
fun FrostBottomPillPanel(
    uiState: CadEditorUiState,
    isWideScreen: Boolean,
    isPhoneExpanded: Boolean,
    activePopover: ActiveFrostPopover,
    onSetPhoneExpanded: (Boolean) -> Unit,
    onSelectTool: (CadTool) -> Unit,
    onOpenPopover: (ActiveFrostPopover) -> Unit,
    onToggleSection: () -> Unit,
    onSpawnPrimitive: (CadKind) -> Unit = {},
    onTriggerBoolean: (BooleanOperation) -> Unit = {},
    onOpenModifier: (ModifierFocus) -> Unit = { onOpenPopover(ActiveFrostPopover.MODS) },
    onOpenFeatureStack: () -> Unit = { onOpenPopover(ActiveFrostPopover.MODS) },
    onOpenSketch: () -> Unit = { onOpenPopover(ActiveFrostPopover.ADD) },
    onToggleIsolate: () -> Unit = {},
    onDropToFloor: () -> Unit = {},
    onDuplicate: () -> Unit = {},
    onToggleSnap: () -> Unit = {},
    onToggleInfiniteGrid: () -> Unit = {},
    onToggleOrthoViewLock: () -> Unit = {},
    onFrameSelection: () -> Unit = {},
    onImportMesh: () -> Unit = {},
    onOpenExport: () -> Unit = { onOpenPopover(ActiveFrostPopover.EXPORT) },
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val selected = uiState.primarySelected
    val diag = uiState.sceneDiagnostics
    val readoutText = remember(selected, diag, uiState.selectedCount) {
        when {
            uiState.selectedCount >= 2 -> "${uiState.selectedCount} selected · ${diag.triangleCount}△"
            selected != null -> {
                val wMm = (selected.width * 10f).toInt()
                val hMm = ((if (selected.kind.isSketchKind) selected.extrudeHeight else selected.height) * 10f).toInt()
                val dMm = (selected.depth * 10f).toInt()
                val brep = BrepKernel.inspect(selected)
                val topoTag = brep.solid?.let { "V${it.vertexCount} E${it.edgeCount} F${it.faceCount} χ${it.eulerCharacteristic}" }
                    ?: "Mesh"
                "$wMm×$hMm×$dMm mm · $topoTag"
            }
            diag.triangleCount > 0 -> "${uiState.objects.size} items · ${diag.triangleCount}△"
            else -> "Tap Search or expand pill to start"
        }
    }

    var dragAccum by remember { mutableFloatStateOf(0f) }
    var activeCategory by remember { mutableStateOf(FrostToolCategory.ALL) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (!isPhoneExpanded || isWideScreen) {
            FrostCapsulePill(
                cornerRadius = 999.dp,
                modifier = Modifier.testTag("frost_micro_readout"),
            ) {
                Text(
                    text = readoutText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }

        FrostedIslandSurface(
            cornerRadius = if (isPhoneExpanded || isWideScreen) 28.dp else 32.dp,
            elevated = false,
            modifier = Modifier
                .widthIn(max = if (isWideScreen) 520.dp else 396.dp)
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                )
                .let { mod ->
                    if (!isWideScreen) {
                        mod.pointerInput(isPhoneExpanded) {
                            detectVerticalDragGestures(
                                onDragStart = { dragAccum = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    dragAccum += dragAmount
                                },
                                onDragEnd = {
                                    if (dragAccum < -28f) onSetPhoneExpanded(true)
                                    else if (dragAccum > 28f) onSetPhoneExpanded(false)
                                    dragAccum = 0f
                                },
                            )
                        }
                    } else mod
                }
                .testTag("frost_bottom_pill_panel"),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 10.dp,
                        vertical = if (!isWideScreen && !isPhoneExpanded) 7.dp else 9.dp,
                    ),
            ) {
                // Grab handle on phone to slide between 1-row pill & expandable hybrid category drawer
                if (!isWideScreen) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clip(CircleShape)
                            .clickable { onSetPhoneExpanded(!isPhoneExpanded) }
                            .testTag("bottom_drawer_handle"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 42.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(palette.inkPrimary.copy(alpha = 0.30f)),
                        )
                    }
                }

                if (isWideScreen) {
                    // Tablet: Always-visible compact 2×6 tool pill
                    PillButtonRow {
                        FrostCircleButton(Icons.Rounded.NearMe, "Select", selected = uiState.activeTool == CadTool.SELECT, tag = "tool_select", onClick = { onSelectTool(CadTool.SELECT) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.OpenWith, "Move", selected = uiState.activeTool == CadTool.MOVE, tag = "tool_move", onClick = { onSelectTool(CadTool.MOVE) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.AutoMirrored.Rounded.RotateRight, "Rotate", selected = uiState.activeTool == CadTool.ROTATE, tag = "tool_rotate", onClick = { onSelectTool(CadTool.ROTATE) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.AspectRatio, "Scale", selected = uiState.activeTool == CadTool.SCALE, tag = "tool_scale", onClick = { onSelectTool(CadTool.SCALE) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.Height, "Extrude", selected = uiState.activeTool == CadTool.EXTRUDE, tag = "tool_extrude", onClick = { onSelectTool(CadTool.EXTRUDE) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.Edit, "Sketch", selected = activePopover == ActiveFrostPopover.ADD || uiState.activeTool.isSketchTool, tag = "pill_add_button", onClick = onOpenSketch, modifier = Modifier.weight(1f))
                    }
                    PillButtonRow {
                        FrostCircleButton(Icons.Rounded.RoundedCorner, "Fillet", selected = uiState.activeTool == CadTool.FILLET, tag = "tool_fillet", onClick = { onSelectTool(CadTool.FILLET) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.JoinFull, "Bool", selected = activePopover == ActiveFrostPopover.BOOL || uiState.pendingBooleanOp != null, ledColor = if (uiState.pendingBooleanOp != null) SignalCoral else null, tag = "pill_bool_button", onClick = { onOpenPopover(ActiveFrostPopover.BOOL) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.BorderStyle, "Shell", selected = activePopover == ActiveFrostPopover.MODS, tag = "pill_mods_button", onClick = { onOpenModifier(ModifierFocus.SHELL) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.Layers, "Layers", selected = activePopover == ActiveFrostPopover.TREE, tag = "pill_tree_button", onClick = { onOpenPopover(ActiveFrostPopover.TREE) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.History, "Stack", selected = activePopover == ActiveFrostPopover.MODS, tag = "pill_stack_button", onClick = onOpenFeatureStack, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.Search, "Search", selected = activePopover == ActiveFrostPopover.COMMANDS, tag = "pill_search_button", onClick = { onOpenPopover(ActiveFrostPopover.COMMANDS) }, modifier = Modifier.weight(1f))
                    }
                } else if (!isPhoneExpanded) {
                    // Phone Collapsed: Ultra-slim 1×6 pill (~88% open viewport)
                    PillButtonRow {
                        FrostCircleButton(Icons.Rounded.NearMe, "Select", showLabel = false, buttonSize = 42.dp, selected = uiState.activeTool == CadTool.SELECT, tag = "tool_select", onClick = { onSelectTool(CadTool.SELECT) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.OpenWith, "Move", showLabel = false, buttonSize = 42.dp, selected = uiState.activeTool == CadTool.MOVE, tag = "tool_move", onClick = { onSelectTool(CadTool.MOVE) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.Height, "Extrude", showLabel = false, buttonSize = 42.dp, selected = uiState.activeTool == CadTool.EXTRUDE, tag = "tool_extrude", onClick = { onSelectTool(CadTool.EXTRUDE) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.RoundedCorner, "Fillet", showLabel = false, buttonSize = 42.dp, selected = uiState.activeTool == CadTool.FILLET, tag = "tool_fillet", onClick = { onSelectTool(CadTool.FILLET) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.JoinFull, "Bool", showLabel = false, buttonSize = 42.dp, selected = activePopover == ActiveFrostPopover.BOOL || uiState.pendingBooleanOp != null, ledColor = if (uiState.pendingBooleanOp != null) SignalCoral else null, tag = "pill_bool_button", onClick = { onOpenPopover(ActiveFrostPopover.BOOL) }, modifier = Modifier.weight(1f))
                        FrostCircleButton(Icons.Rounded.Search, "Search", showLabel = false, buttonSize = 42.dp, selected = activePopover == ActiveFrostPopover.COMMANDS, tag = "pill_search_button", onClick = { onOpenPopover(ActiveFrostPopover.COMMANDS) }, modifier = Modifier.weight(1f))
                    }
                } else {
                    // Phone Expanded: Search bar + Hybrid Category Switcher (ALL / FORM / MOD / VIEW) + zero-scroll grid
                    Surface(
                        shape = CircleShape,
                        color = palette.glassWell.copy(alpha = 0.85f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .clip(CircleShape)
                            .clickable {
                                onSetPhoneExpanded(false)
                                onOpenPopover(ActiveFrostPopover.COMMANDS)
                            }
                            .testTag("drawer_search_trigger"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search tools", tint = palette.inkSecondary, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Search tools & commands…",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkSecondary,
                            )
                        }
                    }

                    // Expandable Hybrid Category Tabs
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pill_category_row"),
                    ) {
                        FrostToolCategory.entries.forEach { cat ->
                            val isCatActive = activeCategory == cat
                            Surface(
                                shape = CircleShape,
                                color = if (isCatActive) SignalLime else palette.glassWell.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .clickable { activeCategory = cat }
                                    .testTag(cat.tag),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = cat.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        fontWeight = if (isCatActive) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isCatActive) palette.onAccentLime else palette.inkSecondary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    val runCloseDrawer: (() -> Unit) -> Unit = { action ->
                        onSetPhoneExpanded(false)
                        action()
                    }

                    when (activeCategory) {
                        FrostToolCategory.ALL -> {
                            PillButtonRow {
                                FrostCircleButton(Icons.Rounded.NearMe, "Select", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.SELECT, tag = "tool_select", onClick = { runCloseDrawer { onSelectTool(CadTool.SELECT) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.OpenWith, "Move", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.MOVE, tag = "tool_move", onClick = { runCloseDrawer { onSelectTool(CadTool.MOVE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.AutoMirrored.Rounded.RotateRight, "Rotate", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.ROTATE, tag = "tool_rotate", onClick = { runCloseDrawer { onSelectTool(CadTool.ROTATE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.AspectRatio, "Scale", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.SCALE, tag = "tool_scale", onClick = { runCloseDrawer { onSelectTool(CadTool.SCALE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Height, "Extrude", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.EXTRUDE, tag = "tool_extrude", onClick = { runCloseDrawer { onSelectTool(CadTool.EXTRUDE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Straighten, "Measure", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.MEASURE, tag = "tool_measure", onClick = { runCloseDrawer { onSelectTool(CadTool.MEASURE) } }, modifier = Modifier.weight(1f))
                            }
                            PillButtonRow {
                                FrostCircleButton(Icons.Rounded.RoundedCorner, "Fillet", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.FILLET, tag = "tool_fillet", onClick = { runCloseDrawer { onSelectTool(CadTool.FILLET) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.ViewInAr, "Chamfer", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.CHAMFER, tag = "tool_chamfer", onClick = { runCloseDrawer { onSelectTool(CadTool.CHAMFER) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.JoinFull, "Bool", buttonSize = 40.dp, selected = activePopover == ActiveFrostPopover.BOOL, tag = "pill_bool_button", onClick = { runCloseDrawer { onOpenPopover(ActiveFrostPopover.BOOL) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.BorderStyle, "Shell", buttonSize = 40.dp, tag = "pill_shell_button", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.SHELL) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Flip, "Mirror", buttonSize = 40.dp, tag = "pill_mirror_button", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.MIRROR) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Grid4x4, "Pattern", buttonSize = 40.dp, tag = "pill_pattern_button", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.LINEAR) } }, modifier = Modifier.weight(1f))
                            }
                            PillButtonRow {
                                FrostCircleButton(Icons.Rounded.Add, "Add", buttonSize = 40.dp, selected = activePopover == ActiveFrostPopover.ADD, tag = "pill_add_button", onClick = { runCloseDrawer { onOpenPopover(ActiveFrostPopover.ADD) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Edit, "Sketch", buttonSize = 40.dp, selected = uiState.activeTool.isSketchTool, tag = "pill_sketch_button", onClick = { runCloseDrawer { onOpenSketch() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Layers, "Layers", buttonSize = 40.dp, selected = activePopover == ActiveFrostPopover.TREE, tag = "pill_tree_button", onClick = { runCloseDrawer { onOpenPopover(ActiveFrostPopover.TREE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Palette, "Matcap", buttonSize = 40.dp, selected = activePopover == ActiveFrostPopover.STYLE, tag = "pill_style_button", onClick = { runCloseDrawer { onOpenPopover(ActiveFrostPopover.STYLE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.ContentCut, "Section", buttonSize = 40.dp, selected = uiState.sectionEnabled, activeFill = SignalCoral, tag = "pill_section_button", onClick = { runCloseDrawer { onToggleSection() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.History, "Stack", buttonSize = 40.dp, tag = "pill_stack_button", onClick = { runCloseDrawer { onOpenFeatureStack() } }, modifier = Modifier.weight(1f))
                            }
                        }

                        FrostToolCategory.FORM -> {
                            PillButtonRow {
                                FrostCircleButton(Icons.Rounded.ViewInAr, "Box", buttonSize = 40.dp, tag = "cat_add_box", onClick = { runCloseDrawer { onSpawnPrimitive(CadKind.BOX) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Circle, "Cyl", buttonSize = 40.dp, tag = "cat_add_cylinder", onClick = { runCloseDrawer { onSpawnPrimitive(CadKind.CYLINDER) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.PanoramaFishEye, "Sphere", buttonSize = 40.dp, tag = "cat_add_sphere", onClick = { runCloseDrawer { onSpawnPrimitive(CadKind.SPHERE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Timeline, "NURBS", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.NURBS, tag = "cat_nurbs", onClick = { runCloseDrawer { onSelectTool(CadTool.NURBS) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.CropSquare, "Rect", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.SKETCH_RECT, tag = "cat_sketch_rect", onClick = { runCloseDrawer { onSelectTool(CadTool.SKETCH_RECT) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.PanoramaFishEye, "Circle", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.SKETCH_CIRCLE, tag = "cat_sketch_circle", onClick = { runCloseDrawer { onSelectTool(CadTool.SKETCH_CIRCLE) } }, modifier = Modifier.weight(1f))
                            }
                            PillButtonRow {
                                FrostCircleButton(Icons.Rounded.Height, "Extrude", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.EXTRUDE, tag = "cat_extrude", onClick = { runCloseDrawer { onSelectTool(CadTool.EXTRUDE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Loop, "Revolve", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.REVOLVE, tag = "cat_revolve", onClick = { runCloseDrawer { onSelectTool(CadTool.REVOLVE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Layers, "Loft", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.LOFT, tag = "cat_loft", onClick = { runCloseDrawer { onSelectTool(CadTool.LOFT) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Timeline, "Sweep", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.SWEEP, tag = "cat_sweep", onClick = { runCloseDrawer { onSelectTool(CadTool.SWEEP) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.RoundedCorner, "Fillet", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.FILLET, tag = "cat_fillet", onClick = { runCloseDrawer { onSelectTool(CadTool.FILLET) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.ViewInAr, "Chamfer", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.CHAMFER, tag = "cat_chamfer", onClick = { runCloseDrawer { onSelectTool(CadTool.CHAMFER) } }, modifier = Modifier.weight(1f))
                            }
                        }

                        FrostToolCategory.MOD -> {
                            PillButtonRow {
                                FrostCircleButton(Icons.Rounded.JoinFull, "Union", buttonSize = 40.dp, tag = "cat_bool_union", onClick = { runCloseDrawer { onTriggerBoolean(BooleanOperation.UNION) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.ContentCut, "Cut", buttonSize = 40.dp, ledColor = SignalCoral, tag = "cat_bool_cut", onClick = { runCloseDrawer { onTriggerBoolean(BooleanOperation.DIFFERENCE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.ViewInAr, "Int", buttonSize = 40.dp, tag = "cat_bool_int", onClick = { runCloseDrawer { onTriggerBoolean(BooleanOperation.INTERSECT) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.BorderStyle, "Shell", buttonSize = 40.dp, tag = "cat_mod_shell", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.SHELL) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Flip, "Mirror", buttonSize = 40.dp, tag = "cat_mod_mirror", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.MIRROR) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Grid4x4, "Linear", buttonSize = 40.dp, tag = "cat_mod_linear", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.LINEAR) } }, modifier = Modifier.weight(1f))
                            }
                            PillButtonRow {
                                FrostCircleButton(Icons.Rounded.Loop, "Radial", buttonSize = 40.dp, tag = "cat_mod_circular", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.CIRCULAR) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.ContentCut, "Split", buttonSize = 40.dp, tag = "cat_mod_split", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.SPLIT) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.RoundedCorner, "Smooth", buttonSize = 40.dp, tag = "cat_mod_smooth", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.SMOOTH) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.ViewInAr, "Hull", buttonSize = 40.dp, tag = "cat_mod_hull", onClick = { runCloseDrawer { onOpenModifier(ModifierFocus.HULL) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.History, "Stack", buttonSize = 40.dp, tag = "cat_mod_stack", onClick = { runCloseDrawer { onOpenFeatureStack() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.AlignVerticalBottom, "Floor", buttonSize = 40.dp, enabled = uiState.selectedIds.isNotEmpty(), tag = "cat_mod_floor", onClick = { runCloseDrawer { onDropToFloor() } }, modifier = Modifier.weight(1f))
                            }
                        }

                        FrostToolCategory.VIEW -> {
                            PillButtonRow {
                                FrostCircleButton(Icons.Rounded.Layers, "Layers", buttonSize = 40.dp, tag = "cat_view_layers", onClick = { runCloseDrawer { onOpenPopover(ActiveFrostPopover.TREE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Palette, "Matcap", buttonSize = 40.dp, tag = "cat_view_style", onClick = { runCloseDrawer { onOpenPopover(ActiveFrostPopover.STYLE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.ContentCut, "Section", buttonSize = 40.dp, selected = uiState.sectionEnabled, activeFill = SignalCoral, tag = "cat_view_section", onClick = { runCloseDrawer { onToggleSection() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Straighten, "Measure", buttonSize = 40.dp, selected = uiState.activeTool == CadTool.MEASURE, tag = "cat_view_measure", onClick = { runCloseDrawer { onSelectTool(CadTool.MEASURE) } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(if (uiState.isIsolated) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, if (uiState.isIsolated) "Show" else "Isolate", buttonSize = 40.dp, selected = uiState.isIsolated, activeFill = SignalCoral, enabled = uiState.isIsolated || uiState.selectedIds.isNotEmpty(), tag = "cat_view_isolate", onClick = { runCloseDrawer { onToggleIsolate() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.ViewInAr, "Fit", buttonSize = 40.dp, tag = "cat_view_fit", onClick = { runCloseDrawer { onFrameSelection() } }, modifier = Modifier.weight(1f))
                            }
                            PillButtonRow {
                                FrostCircleButton(Icons.Rounded.ContentCopy, "Copy", buttonSize = 40.dp, enabled = uiState.selectedIds.isNotEmpty(), tag = "cat_view_copy", onClick = { runCloseDrawer { onDuplicate() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.GridOn, "Grid", buttonSize = 40.dp, selected = uiState.showInfiniteGrid, tag = "cat_view_grid", onClick = { runCloseDrawer { onToggleInfiniteGrid() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(if (uiState.orthoViewLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, if (uiState.orthoViewLocked) "Unlock" else "2D Lock", buttonSize = 40.dp, selected = uiState.orthoViewLocked, tag = "cat_view_ortho_lock", onClick = { runCloseDrawer { onToggleOrthoViewLock() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Grid4x4, "Snap", buttonSize = 40.dp, selected = uiState.gridSnap, tag = "cat_view_snap", onClick = { runCloseDrawer { onToggleSnap() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Upload, "Import", buttonSize = 40.dp, tag = "cat_view_import", onClick = { runCloseDrawer { onImportMesh() } }, modifier = Modifier.weight(1f))
                                FrostCircleButton(Icons.Rounded.Download, "Export", buttonSize = 40.dp, tag = "cat_view_export", onClick = { runCloseDrawer { onOpenExport() } }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Glowing peach-coral / lime hardware LED bar at bottom edge
                FrostStatusLedBar(
                    color = if (uiState.isBooleanRunning || uiState.isIsolated) SignalLime else SignalCoral,
                    width = 48.dp,
                    height = 5.dp,
                )
            }
        }
    }
}

@Composable
private fun PillButtonRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
        content = content,
    )
}
