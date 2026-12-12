package com.example.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cad.BooleanOperation
import com.example.cad.CadGizmo
import com.example.cad.CadViewportRenderer.renderScene
import com.example.cad.CameraPreset
import com.example.cad.ExportFormat
import com.example.cad.GizmoHandle
import com.example.cad.SceneHierarchy
import com.example.cad.SnapKind
import com.example.cad.Vec3
import com.example.data.CadKind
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
import com.example.viewmodel.CadEditorViewModel
import com.example.viewmodel.CadTool
import com.example.viewmodel.TransformAxis
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

@Composable
fun CadViewportScreen(
    viewModel: CadEditorViewModel,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentState by rememberUpdatedState(uiState)
    val currentDensity by rememberUpdatedState(LocalDensity.current.density)

    val gestureScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val snackbarHostState = remember { SnackbarHostState() }
    var outlinerOpen by remember { mutableStateOf(false) }
    var radialMenuOpen by remember { mutableStateOf(false) }
    var holdRingVisible by remember { mutableStateOf(false) }
    var holdRingAnchor by remember { mutableStateOf(Offset.Zero) }
    var lastViewportTapPos by remember { mutableStateOf<Offset?>(null) }
    var lastViewportTapTimeMs by remember { mutableStateOf(0L) }
    var showRenameProject by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showMatcapGallery by remember { mutableStateOf(false) }
    var numericRequest by remember { mutableStateOf<NumericEditRequest?>(null) }
    var pendingExportFormat by remember { mutableStateOf<ExportFormat?>(null) }
    var shaderError by remember { mutableStateOf<String?>(null) }

    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
    var dragSketchStart by remember { mutableStateOf<Vec3?>(null) }
    var dragSketchEnd by remember { mutableStateOf<Vec3?>(null) }
    val textMeasurer = rememberTextMeasurer()

    val handleBack = {
        viewModel.saveNow()
        onNavigateBack()
    }
    BackHandler(onBack = handleBack)

    LaunchedEffect(context) {
        viewModel.attachContextForKernel(context)
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val fmt = pendingExportFormat ?: ExportFormat.STL_BINARY
        pendingExportFormat = null
        if (uri != null) {
            val bytes = viewModel.generateExportBytes(fmt)
            runCatching {
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: error("Destination cannot be opened for writing")
                stream.use { out ->
                    out.write(bytes)
                    out.flush()
                }
            }.onSuccess {
                viewModel.showMessage("Exported ${fmt.label} (${bytes.size} bytes)")
            }.onFailure { err ->
                viewModel.showMessage("Export failed: ${err.localizedMessage ?: "Unable to write file"}")
            }
        }
    }

    val modalOpen = showRenameProject ||
        showExportDialog ||
        showMatcapGallery ||
        uiState.showOnboarding ||
        numericRequest != null ||
        uiState.activeTool == CadTool.SKETCH_TEXT

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (modalOpen || keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.One, Key.NumPad1 -> {
                        viewModel.applyCameraPreset(CameraPreset.FRONT)
                        true
                    }
                    Key.Three, Key.NumPad3 -> {
                        viewModel.applyCameraPreset(CameraPreset.RIGHT)
                        true
                    }
                    Key.Seven, Key.NumPad7 -> {
                        viewModel.applyCameraPreset(CameraPreset.TOP)
                        true
                    }
                    Key.Zero, Key.NumPad0 -> {
                        viewModel.applyCameraPreset(CameraPreset.ISO)
                        true
                    }
                    Key.M -> {
                        viewModel.setActiveTool(CadTool.MEASURE)
                        true
                    }
                    Key.X -> {
                        viewModel.setActiveTool(CadTool.EXTRUDE)
                        true
                    }
                    Key.V -> {
                        viewModel.toggleSectionView()
                        true
                    }
                    Key.U -> {
                        viewModel.undo()
                        true
                    }
                    Key.Y -> {
                        viewModel.redo()
                        true
                    }
                    Key.Tab -> {
                        outlinerOpen = !outlinerOpen
                        true
                    }
                    Key.Escape -> {
                        holdRingVisible = false
                        radialMenuOpen = false
                        viewModel.cancelPendingBoolean()
                        viewModel.setActiveTool(CadTool.SELECT)
                        true
                    }
                    else -> false
                }
            },
    ) {
        val isWideScreen = maxWidth >= 840.dp

        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ElectricCyan)
            }
            return@BoxWithConstraints
        }

        if (uiState.loadError != null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.padding(24.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(20.dp),
                    ) {
                        Text(
                            text = uiState.loadError.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onNavigateBack) {
                            Text("Back to Hub")
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                // Hardware-accelerated OpenGL ES 3.0 CAD Viewport
                CadGlViewport(
                    camera = uiState.camera,
                    objects = uiState.objects,
                    meshes = uiState.meshes,
                    selectedIds = uiState.selectedIds,
                    shadingMode = uiState.shadingMode,
                    matcapPreset = uiState.matcapPreset,
                    sectionEnabled = uiState.sectionEnabled,
                    sectionAxis = uiState.sectionAxis,
                    sectionOffsetUnits = uiState.sectionOffsetUnits,
                    onShaderError = { msg -> shaderError = msg },
                    modifier = Modifier.fillMaxSize(),
                )

                // Transparent CAD Vector Overlay Canvas (Grid, Sketches, Gizmos, Section Hatching, Measurements)
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                val downPos = firstDown.position
                                var totalDrag = 0f
                                var multiTouchActive = false
                                var gizmoDragStarted = false
                                var bevelDragStarted = false
                                var holdTriggered = false
                                val toolAtDown = currentState.activeTool
                                val w = viewportSize.width.toFloat()
                                val h = viewportSize.height.toFloat()

                                val holdJob: Job = gestureScope.launch {
                                    delay(450L)
                                    if (!multiTouchActive && totalDrag <= 7f) {
                                        holdTriggered = true
                                        holdRingAnchor = downPos
                                        holdRingVisible = true
                                    }
                                }

                                val selectedAtDown = currentState.primarySelected
                                val byIdAtDown = currentState.objects.associateBy { it.objId }
                                val hitHandle = if (
                                    selectedAtDown != null &&
                                    SceneHierarchy.isEffectivelyVisible(selectedAtDown, byIdAtDown) &&
                                    (toolAtDown == CadTool.MOVE || toolAtDown == CadTool.ROTATE || toolAtDown == CadTool.SCALE)
                                ) {
                                    val gizmoCenter = if (selectedAtDown.kind == CadKind.GROUP) {
                                        SceneHierarchy.groupCentroid(
                                            selectedAtDown.objId,
                                            currentState.objects,
                                            currentState.meshes,
                                        )
                                    } else {
                                        currentState.meshes[selectedAtDown.objId]?.center
                                            ?: Vec3(selectedAtDown.posX, selectedAtDown.posY, selectedAtDown.posZ)
                                    }
                                    CadGizmo.hitTest(
                                        screenX = downPos.x,
                                        screenY = downPos.y,
                                        width = w,
                                        height = h,
                                        camera = currentState.camera,
                                        center = gizmoCenter,
                                        tool = toolAtDown,
                                        density = currentDensity,
                                    )
                                } else {
                                    GizmoHandle.NONE
                                }

                                val hitEdgeBevel = if (
                                    selectedAtDown != null &&
                                    selectedAtDown.visible &&
                                    (toolAtDown == CadTool.FILLET || toolAtDown == CadTool.CHAMFER)
                                ) {
                                    val mesh = currentState.meshes[selectedAtDown.objId]
                                    val hitSelectedBody = currentState.camera.pickObject(
                                        downPos.x,
                                        downPos.y,
                                        w,
                                        h,
                                        listOf(selectedAtDown),
                                        currentState.meshes,
                                    ) == selectedAtDown.objId
                                    val hitBevelKnob = if (mesh != null) {
                                        val amount = if (toolAtDown == CadTool.FILLET) {
                                            selectedAtDown.filletRadius
                                        } else {
                                            selectedAtDown.chamferAmount
                                        }
                                        val tip = Vec3(mesh.center.x, mesh.boundsMax.y + 0.55f + amount * 0.8f, mesh.center.z)
                                        val tipSp = currentState.camera.project(tip, w, h)
                                        tipSp.visible && (downPos - Offset(tipSp.x, tipSp.y)).getDistance() <= 24f * currentDensity
                                    } else {
                                        false
                                    }
                                    hitSelectedBody || hitBevelKnob
                                } else {
                                    false
                                }

                                if (toolAtDown == CadTool.SKETCH_RECT || toolAtDown == CadTool.SKETCH_CIRCLE) {
                                    val hit = currentState.camera.intersectPlaneFrame(
                                        downPos.x,
                                        downPos.y,
                                        w,
                                        h,
                                        currentState.activeSketchFrame,
                                    )
                                    val snappedPair = hit?.let { viewModel.snapSketchPoint(it) }
                                    dragSketchStart = snappedPair?.first
                                    dragSketchEnd = dragSketchStart
                                    viewModel.updateSketchSnapPreview(snappedPair?.second)
                                }

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount == 0) break

                                    if (holdTriggered) {
                                        event.changes.forEach { it.consume() }
                                        continue
                                    }

                                    if (pressedCount >= 2) {
                                        multiTouchActive = true
                                        holdJob.cancel()
                                        if (gizmoDragStarted) {
                                            viewModel.endGizmoDrag()
                                            gizmoDragStarted = false
                                        }
                                        if (bevelDragStarted) {
                                            viewModel.endEdgeBevelDrag()
                                            bevelDragStarted = false
                                        }
                                        dragSketchStart = null
                                        dragSketchEnd = null
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        if (abs(zoom - 1f) > 0.004f) {
                                            viewModel.zoomCamera(zoom)
                                        }
                                        if (pan != Offset.Zero) {
                                            viewModel.panCamera(pan.x, pan.y)
                                        }
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    } else if (!multiTouchActive) {
                                        val change = event.changes.first()
                                        val delta = change.position - change.previousPosition
                                        totalDrag += delta.getDistance()
                                        if (totalDrag > 7f) {
                                            holdJob.cancel()
                                        }
                                        if (delta != Offset.Zero) {
                                            change.consume()
                                        }
                                        when (toolAtDown) {
                                            CadTool.SKETCH_RECT, CadTool.SKETCH_CIRCLE -> {
                                                val hit = currentState.camera.intersectPlaneFrame(
                                                    change.position.x,
                                                    change.position.y,
                                                    w,
                                                    h,
                                                    currentState.activeSketchFrame,
                                                )
                                                if (hit != null) {
                                                    val (snappedPt, snapGuide) = viewModel.snapSketchPoint(hit, dragSketchStart)
                                                    dragSketchEnd = snappedPt
                                                    viewModel.updateSketchSnapPreview(snapGuide)
                                                }
                                            }
                                            CadTool.MOVE, CadTool.ROTATE, CadTool.SCALE -> {
                                                if (hitHandle != GizmoHandle.NONE) {
                                                    if (!gizmoDragStarted && totalDrag > 7f) {
                                                        gizmoDragStarted = viewModel.beginGizmoDrag(hitHandle)
                                                    }
                                                    if (gizmoDragStarted) {
                                                        viewModel.updateGizmoDrag(
                                                            downPos = downPos,
                                                            currentPos = change.position,
                                                            viewportW = w,
                                                            viewportH = h,
                                                        )
                                                    }
                                                } else if (delta != Offset.Zero && totalDrag > 7f) {
                                                    viewModel.orbitCamera(delta.x, delta.y)
                                                }
                                            }
                                            CadTool.FILLET, CadTool.CHAMFER -> {
                                                if (hitEdgeBevel) {
                                                    if (!bevelDragStarted && totalDrag > 7f) {
                                                        bevelDragStarted = viewModel.beginEdgeBevelDrag()
                                                    }
                                                    if (bevelDragStarted) {
                                                        val dragSpan = (change.position.x - downPos.x) - (change.position.y - downPos.y)
                                                        viewModel.updateEdgeBevelDrag(dragSpan)
                                                    }
                                                } else if (delta != Offset.Zero && totalDrag > 7f) {
                                                    viewModel.orbitCamera(delta.x, delta.y)
                                                }
                                            }
                                            else -> {
                                                if (delta != Offset.Zero && totalDrag > 7f) {
                                                    viewModel.orbitCamera(delta.x, delta.y)
                                                }
                                            }
                                        }
                                    }
                                }

                                holdJob.cancel()

                                // Gesture ended
                                if (gizmoDragStarted) {
                                    viewModel.endGizmoDrag()
                                } else if (bevelDragStarted) {
                                    viewModel.endEdgeBevelDrag()
                                } else if (!holdTriggered && !multiTouchActive) {
                                    if ((toolAtDown == CadTool.SKETCH_RECT || toolAtDown == CadTool.SKETCH_CIRCLE) &&
                                        dragSketchStart != null && dragSketchEnd != null && totalDrag > 14f
                                    ) {
                                        viewModel.commitDraggedRectOrCircle(
                                            startWorld = dragSketchStart!!,
                                            endWorld = dragSketchEnd!!,
                                            isCircle = toolAtDown == CadTool.SKETCH_CIRCLE,
                                        )
                                    } else if (totalDrag < 12f) {
                                        if (hitHandle != GizmoHandle.NONE) {
                                            val tappedAxis = when (hitHandle) {
                                                GizmoHandle.AXIS_X -> TransformAxis.X
                                                GizmoHandle.AXIS_Y -> TransformAxis.Y
                                                GizmoHandle.AXIS_Z -> TransformAxis.Z
                                                GizmoHandle.CENTER -> TransformAxis.ALL
                                                else -> null
                                            }
                                            if (tappedAxis != null) {
                                                viewModel.setActiveAxis(tappedAxis)
                                            }
                                        } else if (toolAtDown.isCurveTapTool) {
                                            val hit = currentState.camera.intersectPlaneFrame(
                                                downPos.x,
                                                downPos.y,
                                                w,
                                                h,
                                                currentState.activeSketchFrame,
                                            )
                                            if (hit != null) {
                                                when (toolAtDown) {
                                                    CadTool.SKETCH_POLYLINE -> viewModel.addSketchLinePoint(hit)
                                                    CadTool.SKETCH_ARC -> viewModel.addArcPoint(hit)
                                                    CadTool.SKETCH_SPLINE -> viewModel.addSplinePoint(hit)
                                                    else -> Unit
                                                }
                                            }
                                        } else if (toolAtDown == CadTool.MEASURE) {
                                            viewModel.measureAtScreen(downPos.x, downPos.y, w, h, currentDensity)
                                        } else {
                                            val nowMs = System.currentTimeMillis()
                                            val prevTap = lastViewportTapPos
                                            val isDoubleTap = prevTap != null &&
                                                (nowMs - lastViewportTapTimeMs) <= 350L &&
                                                (downPos - prevTap).getDistance() <= 28f * currentDensity
                                            lastViewportTapPos = downPos
                                            lastViewportTapTimeMs = nowMs

                                            val snappedFace = if (isDoubleTap && toolAtDown == CadTool.SELECT) {
                                                viewModel.snapSketchPlaneToFaceAtScreen(downPos.x, downPos.y, w, h)
                                            } else {
                                                false
                                            }
                                            if (!snappedFace) {
                                                viewModel.selectObjectAtScreen(downPos.x, downPos.y, w, h, currentDensity)
                                            }
                                        }
                                    }
                                }
                                dragSketchStart = null
                                dragSketchEnd = null
                                if (toolAtDown == CadTool.SKETCH_RECT || toolAtDown == CadTool.SKETCH_CIRCLE) {
                                    viewModel.updateSketchSnapPreview(null)
                                }
                            }
                        },
                ) {
                    renderScene(
                        camera = uiState.camera,
                        objects = uiState.objects,
                        meshes = uiState.meshes,
                        selectedIds = uiState.selectedIds,
                        shadingMode = uiState.shadingMode,
                        matcapPreset = uiState.matcapPreset,
                        activeTool = uiState.activeTool,
                        activeAxis = uiState.activeAxis,
                        activeGizmoHandle = uiState.activeGizmoHandle,
                        sketchPlane = uiState.sketchPlane,
                        customSketchPlaneFrame = uiState.customSketchPlaneFrame,
                        draftSketchPoints = uiState.draftSketchPoints,
                        draftCurveControlPoints = uiState.draftCurveControlPoints,
                        dragSketchStart = dragSketchStart,
                        dragSketchEnd = dragSketchEnd,
                        measureTargetMode = uiState.measureTargetMode,
                        measurePicks = uiState.measurePicks,
                        measureReadout = uiState.measureReadout,
                        gridSnap = uiState.gridSnap,
                        moveSnapMm = uiState.moveSnapMm,
                        rotateSnapDeg = uiState.rotateSnapDeg,
                        snapIndicator = uiState.snapIndicator,
                        sectionEnabled = uiState.sectionEnabled,
                        sectionResult = uiState.sectionResult,
                        overlayOnly = true,
                        textMeasurer = textMeasurer,
                    )
                }

                // Floating Safe-Area HUD Overlay
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(12.dp),
                ) {
                    ViewportTopBar(
                        projectName = uiState.projectName,
                        canUndo = uiState.canUndo,
                        canRedo = uiState.canRedo,
                        syncStatus = uiState.syncStatus,
                        shadingMode = uiState.shadingMode,
                        matcapPreset = uiState.matcapPreset,
                        gridSnap = uiState.gridSnap,
                        moveSnapMm = uiState.moveSnapMm,
                        vertexSnap = uiState.vertexSnap,
                        axisSnapEnabled = uiState.axisSnapEnabled,
                        sectionEnabled = uiState.sectionEnabled,
                        onBack = handleBack,
                        onRenameClick = { showRenameProject = true },
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                        onSaveNow = { viewModel.saveNow(showToast = true) },
                        onSelectShadingMode = viewModel::setShadingMode,
                        onOpenMatcapGallery = { showMatcapGallery = true },
                        onToggleGridSnap = viewModel::toggleGridSnap,
                        onToggleVertexSnap = viewModel::toggleVertexSnap,
                        onToggleAxisSnap = viewModel::toggleAxisSnap,
                        onToggleSection = viewModel::toggleSectionView,
                        onOpenOnboarding = { viewModel.showOnboardingCoach(true) },
                        onExportClick = { showExportDialog = true },
                        onToggleOutliner = { outlinerOpen = !outlinerOpen },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    ViewCubeOverlay(
                        camera = uiState.camera,
                        onPreset = viewModel::applyCameraPreset,
                        onToggleProjection = viewModel::toggleProjection,
                        onFrameSelection = viewModel::frameSelection,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 104.dp),
                    )

                    val deltaLabel = uiState.gizmoDeltaLabel
                    val activeSnap = uiState.snapIndicator
                    if (deltaLabel != null) {
                        val snapBadgeColor = when {
                            activeSnap?.kind == SnapKind.VERTEX -> PrecisionAmber
                            activeSnap?.axis == TransformAxis.X -> AxisRed
                            activeSnap?.axis == TransformAxis.Y -> AxisGreen
                            activeSnap?.axis == TransformAxis.Z -> AxisBlue
                            else -> ElectricCyan
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StudioCarbon.copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, PrecisionAmber.copy(alpha = 0.85f)),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 104.dp)
                                .testTag("gizmo_delta_hud"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = deltaLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PrecisionAmber,
                                )
                                if (activeSnap != null) {
                                    Text(
                                        text = activeSnap.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = snapBadgeColor,
                                    )
                                } else if (uiState.gridSnap) {
                                    Text(
                                        text = "GRID",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricCyan,
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        BooleanQuickDock(
                            selectedSolidCount = uiState.selectedSolidIds.size,
                            multiSelectMode = uiState.multiSelectMode,
                            pendingOp = uiState.pendingBooleanOp,
                            isRunning = uiState.isBooleanRunning,
                            onToggleMultiSelect = viewModel::toggleMultiSelectMode,
                            onSwapOrder = viewModel::swapBooleanOrder,
                            onTriggerBoolean = viewModel::triggerBoolean,
                            onCancelPending = viewModel::cancelPendingBoolean,
                            modifier = Modifier.align(Alignment.Start),
                        )

                        ToolParameterBar(
                            uiState = uiState,
                            onSelectTool = viewModel::setActiveTool,
                            onSelectAxis = viewModel::setActiveAxis,
                            onSelectMoveSnap = viewModel::setMoveSnapMm,
                            onSelectRotateSnap = viewModel::setRotateSnapDeg,
                            onSelectScaleSnap = viewModel::setScaleSnapStep,
                            onToggleGridSnap = viewModel::toggleGridSnap,
                            onToggleVertexSnap = viewModel::toggleVertexSnap,
                            onToggleAxisSnap = viewModel::toggleAxisSnap,
                            onSelectSketchPlane = viewModel::setSketchPlane,
                            onAlignSketchView = viewModel::alignCameraToSketchPlane,
                            onFinishPolyline = viewModel::finishActiveSketch,
                            onClearPolyline = viewModel::clearDraftSketch,
                            onExtrudeChange = { dist ->
                                viewModel.updateSelectedWithLivePreview(liveInteractive = true) { obj ->
                                    if (obj.kind.isSketchKind) obj.copy(extrudeHeight = dist)
                                    else obj.copy(height = dist.coerceAtLeast(0.2f))
                                }
                            },
                            onFilletChange = { r ->
                                viewModel.updateSelectedWithLivePreview(liveInteractive = true) { obj ->
                                    obj.copy(filletRadius = r, chamferAmount = 0f)
                                }
                            },
                            onChamferChange = { c ->
                                viewModel.updateSelectedWithLivePreview(liveInteractive = true) { obj ->
                                    obj.copy(chamferAmount = c, filletRadius = 0f)
                                }
                            },
                            onBeginSliderEdit = viewModel::captureUndoForSlider,
                            onCommitSliderEdit = viewModel::finalizeInteractiveDiagnostics,
                            onResetEdgeBevel = viewModel::resetEdgeBevel,
                            supportsEdgeBevel = viewModel::supportsEdgeBevel,
                            maxBevelFor = viewModel::maxBevelFor,
                            onSelectMeasureMode = viewModel::setMeasureTargetMode,
                            onClearMeasurements = viewModel::clearMeasurements,
                            onRequestNumericInput = { req ->
                                // Wrap transform numeric updates directly
                                val tool = uiState.activeTool
                                val axis = uiState.activeAxis
                                if (tool == CadTool.MOVE || tool == CadTool.ROTATE || tool == CadTool.SCALE) {
                                    numericRequest = req.copy(
                                        onConfirm = { newVal ->
                                            viewModel.applyNumericTransform(axis, newVal)
                                        }
                                    )
                                } else {
                                    numericRequest = req
                                }
                            },
                            onClearFacePlane = viewModel::clearCustomSketchPlaneFrame,
                            onCreateTextSketch = viewModel::createTextSketch,
                            onRevolve = viewModel::revolveSelected,
                            onLoft = viewModel::loftSelectedSketches,
                            onSweep = viewModel::sweepSelected,
                            onToggleSection = viewModel::toggleSectionView,
                            onSelectSectionAxis = viewModel::setSectionAxis,
                            onSectionOffsetChange = viewModel::setSectionOffsetMm,
                            onApplySketchBoolean2D = viewModel::applySketchBoolean2D,
                        )

                        BottomCommandDock(
                            activeTool = uiState.activeTool,
                            onSelectTool = viewModel::setActiveTool,
                            onOpenRadialMenu = { radialMenuOpen = true },
                        )
                    }

                    shaderError?.let { glErr ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = BorderStroke(1.dp, AxisRed),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp)
                                .testTag("gl_shader_error_card"),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(16.dp),
                            ) {
                                Text(
                                    text = "3D Shader Initialization Error",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = glErr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                TextButton(onClick = { shaderError = null }) {
                                    Text("Dismiss", color = MaterialTheme.colorScheme.onErrorContainer)
                                }
                            }
                        }
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 104.dp),
                    )
                }

                ContextHoldRing(
                    visible = holdRingVisible,
                    anchorOffset = holdRingAnchor,
                    viewportSize = viewportSize,
                    onDismiss = { holdRingVisible = false },
                    onExtrude = { viewModel.setActiveTool(CadTool.EXTRUDE) },
                    onSketch = { viewModel.setActiveTool(CadTool.SKETCH_POLYLINE) },
                    onBoolean = { op -> viewModel.triggerBoolean(op) },
                    onClearSelection = { viewModel.selectObjectAtScreen(-1000f, -1000f, 100f, 100f) },
                    onFrame = viewModel::frameSelection,
                    onMeasure = { viewModel.setActiveTool(CadTool.MEASURE) },
                    onToggleSection = viewModel::toggleSectionView,
                )

                RadialToolWheel(
                    visible = radialMenuOpen,
                    onDismiss = { radialMenuOpen = false },
                    onSpawnPrimitive = viewModel::spawnPrimitive,
                    onSelectTool = viewModel::setActiveTool,
                )

                if (!outlinerOpen) {
                    OutlinerDockTab(
                        objectCount = uiState.objects.size,
                        onExpand = { outlinerOpen = true },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(top = 208.dp, end = 12.dp),
                    )
                }

                // Compact phone slide-over Scene Outliner
                if (!isWideScreen) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = outlinerOpen,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(top = 68.dp, bottom = 84.dp, end = 12.dp)
                            .width(296.dp),
                    ) {
                        SceneOutlinerPanel(
                            objects = uiState.objects,
                            selectedIds = uiState.selectedIds,
                            onSelectObject = viewModel::selectFromOutliner,
                            onToggleVisibility = viewModel::toggleObjectVisibility,
                            onToggleLock = viewModel::toggleObjectLock,
                            onRenameObject = viewModel::renameObject,
                            onDuplicateSelected = viewModel::duplicateSelected,
                            onDeleteObject = viewModel::deleteObject,
                            onColorChange = viewModel::setObjectColor,
                            onCreateGroup = { viewModel.createGroup(groupSelected = true) },
                            onSpawnLight = viewModel::spawnLight,
                            onToggleGroupExpanded = viewModel::toggleGroupExpanded,
                            onMoveToGroup = viewModel::moveObjectToGroup,
                            onLightIntensityChange = { lightId, intensity ->
                                viewModel.updateSelectedWithLivePreview(liveInteractive = true) { obj ->
                                    if (obj.objId == lightId) obj.copy(lightIntensity = intensity) else obj
                                }
                            },
                            onBeginLightSliderEdit = viewModel::captureUndoForSlider,
                            onCommitLightSliderEdit = viewModel::finalizeInteractiveDiagnostics,
                            onCollapsePanel = { outlinerOpen = false },
                        )
                    }
                }
            }

            // Collapsible Side Rail Scene Outliner on Tablets / Foldables
            AnimatedVisibility(visible = isWideScreen && outlinerOpen) {
                SceneOutlinerPanel(
                    objects = uiState.objects,
                    selectedIds = uiState.selectedIds,
                    onSelectObject = viewModel::selectFromOutliner,
                    onToggleVisibility = viewModel::toggleObjectVisibility,
                    onToggleLock = viewModel::toggleObjectLock,
                    onRenameObject = viewModel::renameObject,
                    onDuplicateSelected = viewModel::duplicateSelected,
                    onDeleteObject = viewModel::deleteObject,
                    onColorChange = viewModel::setObjectColor,
                    onCreateGroup = { viewModel.createGroup(groupSelected = true) },
                    onSpawnLight = viewModel::spawnLight,
                    onToggleGroupExpanded = viewModel::toggleGroupExpanded,
                    onMoveToGroup = viewModel::moveObjectToGroup,
                    onLightIntensityChange = { lightId, intensity ->
                        viewModel.updateSelectedWithLivePreview(liveInteractive = true) { obj ->
                            if (obj.objId == lightId) obj.copy(lightIntensity = intensity) else obj
                        }
                    },
                    onBeginLightSliderEdit = viewModel::captureUndoForSlider,
                    onCommitLightSliderEdit = viewModel::finalizeInteractiveDiagnostics,
                    onCollapsePanel = { outlinerOpen = false },
                    modifier = Modifier
                        .width(310.dp)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(top = 12.dp, bottom = 12.dp, end = 12.dp),
                )
            }
        }
    }

    if (showRenameProject) {
        var nameInput by remember(uiState.projectName) { mutableStateOf(uiState.projectName) }
        AlertDialog(
            onDismissRequest = { showRenameProject = false },
            containerColor = StudioElevated,
            title = { Text("Rename Scene") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { if (it.length <= 80) nameInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameProject(nameInput)
                        showRenameProject = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = Color(0xFF041318),
                    ),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameProject = false }) { Text("Cancel") }
            },
        )
    }

    numericRequest?.let { req ->
        NumericInputDialog(
            request = req,
            onDismiss = { numericRequest = null },
            onApply = { valNum -> req.onConfirm(valNum) },
        )
    }

    if (showExportDialog) {
        val totalTris = remember(uiState.meshes) {
            uiState.meshes.values.sumOf { it.triangles.size }
        }
        ExportSheetDialog(
            projectName = uiState.projectName,
            triangleCount = totalTris,
            diagnostics = uiState.sceneDiagnostics,
            onDismiss = { showExportDialog = false },
            onSaveToDevice = { format ->
                showExportDialog = false
                pendingExportFormat = format
                val slug = uiState.projectName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                    .ifBlank { "formia_model" }
                createDocLauncher.launch("$slug.${format.extension}")
            },
            onShareText = { format ->
                showExportDialog = false
                runCatching {
                    val slug = uiState.projectName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                        .ifBlank { "formia_model" }
                    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val exportFile = File(exportDir, "$slug.${format.extension}")
                    exportFile.writeBytes(viewModel.generateExportBytes(format))
                    val streamUri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        exportFile,
                    )
                    val mimeType = when (format) {
                        ExportFormat.STL_BINARY, ExportFormat.STL_ASCII -> "model/stl"
                        ExportFormat.OBJ -> "text/plain"
                    }
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_SUBJECT, "${uiState.projectName}.${format.extension}")
                        putExtra(Intent.EXTRA_STREAM, streamUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Share ${format.label}"))
                }.onFailure { err ->
                    viewModel.showMessage("Share failed: ${err.localizedMessage ?: "Unable to prepare export"}")
                }
            },
        )
    }

    if (showMatcapGallery) {
        MatcapGalleryDialog(
            selectedPreset = uiState.matcapPreset,
            shadingMode = uiState.shadingMode,
            onSelectPreset = viewModel::setMatcapPreset,
            onDismiss = { showMatcapGallery = false },
        )
    }

    if (uiState.showOnboarding) {
        OnboardingCoachDialog(
            onDismiss = { viewModel.showOnboardingCoach(false) },
            onJumpToTool = { tool ->
                viewModel.showOnboardingCoach(false)
                viewModel.setActiveTool(tool)
            },
        )
    }
}

@Composable
private fun OnboardingCoachDialog(
    onDismiss: () -> Unit,
    onJumpToTool: (CadTool) -> Unit,
) {
    val steps = remember {
        listOf(
            Triple("1-Finger Orbit & Tap", "Drag anywhere to turntable orbit (4.6°–83.1°). Tap to select, pause & tap to cycle overlapping parts.", CadTool.SELECT),
            Triple("Double-Tap Face Snap", "Double-tap any solid face in Select mode to lock the 2D sketch grid flush to that angled face.", CadTool.SKETCH_POLYLINE),
            Triple("450 ms Hold Ring & 2-Finger Nav", "Press and hold 450 ms for the 9-action radial ring. Pinch to zoom and 2-finger drag to pan.", CadTool.EXTRUDE),
            Triple("Loft, Sweep, Revolve & Section", "Build lathes, Bishop-framed rail sweeps, multi-section lofts, 45° hatched section cuts, and exact Binary STL.", CadTool.REVOLVE),
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioElevated,
        title = { Text("Formia CAD Studio Guide") },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(310.dp),
            ) {
                items(steps) { (title, desc, tool) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StudioCarbon,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ElectricCyan,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { onJumpToTool(tool) }) {
                                    Text("Try ${tool.label}", color = PrecisionAmber)
                                }
                            }
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary,
                            )
                        }
                    }
                }
                item {
                    Text(
                        text = "Keyboard shortcuts: 1/3/7/0 views · X Extrude · M Measure · V Section · U/Y Undo/Redo · Tab Outliner",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextSecondary,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = Color(0xFF041318),
                ),
            ) {
                Text("Got it")
            }
        },
    )
}
