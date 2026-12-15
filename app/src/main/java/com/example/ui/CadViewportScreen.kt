package com.example.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerType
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
import com.example.cad.CadGizmo
import com.example.cad.CadViewportRenderer.renderScene
import com.example.cad.CameraPreset
import com.example.cad.ExportFormat
import com.example.cad.GizmoHandle
import com.example.cad.SceneHierarchy
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.ui.theme.AxisRed
import com.example.ui.theme.HardwareCard
import com.example.ui.theme.HardwareField
import com.example.ui.theme.HardwareHairline
import com.example.ui.theme.HardwareOutline
import com.example.ui.theme.HardwareShell
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SignalLime
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadEditorViewModel
import com.example.viewmodel.CadTool
import com.example.viewmodel.ProjectsViewModel
import com.example.viewmodel.TransformAxis
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs

@Composable
fun CadViewportScreen(
    viewModel: CadEditorViewModel,
    projectsViewModel: ProjectsViewModel,
    activeProjectId: String,
    isCloudMode: Boolean,
    userLabel: String,
    onSelectProject: (String) -> Unit,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentState by rememberUpdatedState(uiState)
    val currentDensity by rememberUpdatedState(LocalDensity.current.density)

    val focusRequester = remember { FocusRequester() }
    var activeDeckTab by remember { mutableStateOf(WorkbenchDeckTab.TOOLS) }
    var leftWideTab by remember { mutableStateOf(WorkbenchDeckTab.TOOLS) }
    var rightWideTab by remember { mutableStateOf(WorkbenchDeckTab.TREE) }
    var studioSubTab by remember { mutableStateOf(StudioSubTab.SCENES) }

    var lastViewportTapPos by remember { mutableStateOf<Offset?>(null) }
    var lastViewportTapTimeMs by remember { mutableStateOf(0L) }
    var showRenameProject by remember { mutableStateOf(false) }
    var lastStylusEventMs by remember { mutableStateOf(0L) }
    var numericRequest by remember { mutableStateOf<NumericEditRequest?>(null) }
    var pendingExportFormat by remember { mutableStateOf<ExportFormat?>(null) }
    var shaderError by remember { mutableStateOf<String?>(null) }

    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
    var dragSketchStart by remember { mutableStateOf<Vec3?>(null) }
    var dragSketchEnd by remember { mutableStateOf<Vec3?>(null) }
    val textMeasurer = rememberTextMeasurer()

    BackHandler(enabled = showRenameProject || numericRequest != null || activeDeckTab != WorkbenchDeckTab.TOOLS) {
        when {
            numericRequest != null -> numericRequest = null
            showRenameProject -> showRenameProject = false
            activeDeckTab != WorkbenchDeckTab.TOOLS -> activeDeckTab = WorkbenchDeckTab.TOOLS
        }
    }

    LaunchedEffect(context) {
        viewModel.attachContextForKernel(context)
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(uiState.toastMessage) {
        if (uiState.toastMessage != null) {
            delay(2600L)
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

    val startSaveToDevice: (ExportFormat) -> Unit = { format ->
        pendingExportFormat = format
        val slug = uiState.projectName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            .ifBlank { "formia_model" }
        createDocLauncher.launch("$slug.${format.extension}")
    }

    val startShareFile: (ExportFormat) -> Unit = { format ->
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
                ExportFormat.THREE_MF -> "application/vnd.ms-package.3dmanufacturing-3dmodel+xml"
                ExportFormat.GLB -> "model/gltf-binary"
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
    }

    val modalOpen = showRenameProject ||
        uiState.cloudConflict != null ||
        numericRequest != null ||
        uiState.activeTool == CadTool.SKETCH_TEXT

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(HardwareField)
            .windowInsetsPadding(WindowInsets.safeDrawing)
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
                        activeDeckTab = WorkbenchDeckTab.TOOLS
                        leftWideTab = WorkbenchDeckTab.TOOLS
                        true
                    }
                    Key.X -> {
                        viewModel.setActiveTool(CadTool.EXTRUDE)
                        activeDeckTab = WorkbenchDeckTab.TOOLS
                        leftWideTab = WorkbenchDeckTab.TOOLS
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
                        activeDeckTab = if (activeDeckTab == WorkbenchDeckTab.TREE) {
                            WorkbenchDeckTab.TOOLS
                        } else {
                            WorkbenchDeckTab.TREE
                        }
                        rightWideTab = WorkbenchDeckTab.TREE
                        true
                    }
                    Key.Escape -> {
                        viewModel.cancelPendingBoolean()
                        viewModel.setActiveTool(CadTool.SELECT)
                        true
                    }
                    else -> false
                }
            },
    ) {
        val isWideScreen = maxWidth >= 720.dp

        if (uiState.isLoading) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(HardwareField),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = HardwareCard,
                    border = BorderStroke(1.dp, HardwareOutline),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                    ) {
                        CircularProgressIndicator(
                            color = InkPrimary,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "LOADING SCENE…",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = InkSecondary,
                        )
                    }
                }
            }
            return@BoxWithConstraints
        }

        if (uiState.loadError != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(HardwareField),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, HardwareOutline),
                    modifier = Modifier.padding(24.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(20.dp),
                    ) {
                        Text(
                            text = uiState.loadError.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = { projectsViewModel.createStarterProject(onSelectProject) },
                            colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = InkPrimary),
                            border = BorderStroke(1.dp, HardwareOutline),
                        ) {
                            Text("Create Fresh Scene", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }

        val totalTris = remember(uiState.meshes) {
            uiState.meshes.values.sumOf { it.triangles.size }
        }

        val openScenesTab: () -> Unit = {
            studioSubTab = StudioSubTab.SCENES
            activeDeckTab = WorkbenchDeckTab.STUDIO
            rightWideTab = WorkbenchDeckTab.STUDIO
        }

        val openGuideTab: () -> Unit = {
            studioSubTab = StudioSubTab.GUIDE
            activeDeckTab = WorkbenchDeckTab.STUDIO
            rightWideTab = WorkbenchDeckTab.STUDIO
        }

        val openModifiersTab: () -> Unit = {
            activeDeckTab = WorkbenchDeckTab.MODS
            rightWideTab = WorkbenchDeckTab.MODS
        }

        val jumpToTool: (CadTool) -> Unit = { tool ->
            viewModel.setActiveTool(tool)
            if (tool.isSketchTool || tool == CadTool.SKETCH_TEXT) {
                activeDeckTab = WorkbenchDeckTab.ADD
                leftWideTab = WorkbenchDeckTab.ADD
            } else {
                activeDeckTab = WorkbenchDeckTab.TOOLS
                leftWideTab = WorkbenchDeckTab.TOOLS
            }
        }

        val renderToolsDeck: @Composable () -> Unit = {
            ToolsDeckContent(
                uiState = uiState,
                showToolGrid = true,
                onSelectTool = viewModel::setActiveTool,
                onSelectAxis = viewModel::setActiveAxis,
                onSelectMoveSnap = viewModel::setMoveSnapMm,
                onSelectRotateSnap = viewModel::setRotateSnapDeg,
                onSelectScaleSnap = viewModel::setScaleSnapStep,
                onToggleGridSnap = viewModel::toggleGridSnap,
                onToggleVertexSnap = viewModel::toggleVertexSnap,
                onToggleAxisSnap = viewModel::toggleAxisSnap,
                onToggleMultiSelect = viewModel::toggleMultiSelectMode,
                onSwapBooleanOrder = viewModel::swapBooleanOrder,
                onTriggerBoolean = viewModel::triggerBoolean,
                onCancelBoolean = viewModel::cancelPendingBoolean,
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
                    val tool = uiState.activeTool
                    val axis = uiState.activeAxis
                    if (tool == CadTool.MOVE || tool == CadTool.ROTATE || tool == CadTool.SCALE) {
                        numericRequest = req.copy(
                            onConfirm = { newVal -> viewModel.applyNumericTransform(axis, newVal) }
                        )
                    } else {
                        numericRequest = req
                    }
                },
                onRevolve = viewModel::revolveSelected,
                onLoft = viewModel::loftSelectedSketches,
                onSweep = viewModel::sweepSelected,
                onToggleSection = viewModel::toggleSectionView,
                onSelectSectionAxis = viewModel::setSectionAxis,
                onSectionOffsetChange = viewModel::setSectionOffsetMm,
                onApplySketchBoolean2D = viewModel::applySketchBoolean2D,
                onOpenModifiersTab = openModifiersTab,
                onAddSketchConstraint = viewModel::addSketchConstraint,
                onRemoveSketchConstraint = viewModel::removeSketchConstraint,
                onClearSketchConstraints = viewModel::clearSketchConstraints,
            )
        }

        val renderAddDeck: @Composable () -> Unit = {
            AddDeckContent(
                uiState = uiState,
                onSpawnPrimitive = viewModel::spawnPrimitive,
                onSelectTool = viewModel::setActiveTool,
                onSelectSketchPlane = viewModel::setSketchPlane,
                onAlignSketchView = viewModel::alignCameraToSketchPlane,
                onClearFacePlane = viewModel::clearCustomSketchPlaneFrame,
                onSelectMoveSnap = viewModel::setMoveSnapMm,
                onFinishSketch = viewModel::finishActiveSketch,
                onClearSketch = viewModel::clearDraftSketch,
                onCreateTextSketch = viewModel::createTextSketch,
            )
        }

        val renderTreeDeck: @Composable (Int) -> Unit = { rows ->
            OutlinerDeckContent(
                objects = uiState.objects,
                selectedIds = uiState.selectedIds,
                multiSelectMode = uiState.multiSelectMode,
                onToggleMultiSelect = viewModel::toggleMultiSelectMode,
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
                rowsPerPage = rows,
            )
        }

        val renderModsDeck: @Composable () -> Unit = {
            ModifiersDeckContent(
                selected = uiState.primarySelected,
                selectedSolidCount = uiState.selectedSolidIds.size,
                onMirror = viewModel::applyMirrorModifier,
                onLinearPattern = viewModel::applyLinearPatternModifier,
                onCircularPattern = viewModel::applyCircularPatternModifier,
                onHollowShell = viewModel::applyHollowShellModifier,
                onPlanarSplit = viewModel::applyPlanarSplitModifier,
                onSmoothRefine = viewModel::applySmoothRefineModifier,
                onConvexHull = viewModel::applyConvexHullModifier,
                onRecomputeParametric = viewModel::recomputeParametricFeature,
                onToggleSuppressed = viewModel::toggleParametricSuppressed,
                onUnpackOperands = viewModel::unpackParametricOperands,
            )
        }

        val renderStyleDeck: @Composable () -> Unit = {
            StyleDeckContent(
                selectedPreset = uiState.matcapPreset,
                shadingMode = uiState.shadingMode,
                onSelectShadingMode = viewModel::setShadingMode,
                onSelectPreset = viewModel::setMatcapPreset,
            )
        }

        val renderStudioDeck: @Composable () -> Unit = {
            StudioDeckContent(
                subTab = studioSubTab,
                onSelectSubTab = { studioSubTab = it },
                projectsViewModel = projectsViewModel,
                activeProjectId = activeProjectId,
                activeProjectName = uiState.projectName,
                triangleCount = totalTris,
                diagnostics = uiState.sceneDiagnostics,
                isCloudMode = isCloudMode,
                userLabel = userLabel,
                onSelectProject = onSelectProject,
                onSaveToDevice = startSaveToDevice,
                onShareFile = startShareFile,
                onJumpToTool = jumpToTool,
            )
        }

        val renderViewfinderPane: @Composable (Modifier) -> Unit = { paneModifier ->
            Box(modifier = paneModifier) {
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

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                val nowMsAtDown = System.currentTimeMillis()
                                if (firstDown.type == PointerType.Stylus) {
                                    lastStylusEventMs = nowMsAtDown
                                    viewModel.updateStylusState(true, firstDown.pressure)
                                } else if (firstDown.type == PointerType.Touch && (nowMsAtDown - lastStylusEventMs) < 350L) {
                                    while (true) {
                                        val palmEvent = awaitPointerEvent()
                                        if (palmEvent.changes.none { it.pressed }) break
                                        palmEvent.changes.forEach { it.consume() }
                                    }
                                    return@awaitEachGesture
                                }

                                val downPos = firstDown.position
                                var totalDrag = 0f
                                var multiTouchActive = false
                                var gizmoDragStarted = false
                                var bevelDragStarted = false
                                val toolAtDown = currentState.activeTool
                                val w = viewportSize.width.toFloat()
                                val h = viewportSize.height.toFloat()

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
                                    val pressedChanges = event.changes.filter { it.pressed }
                                    if (pressedChanges.isEmpty()) break

                                    val stylusChange = pressedChanges.firstOrNull { it.type == PointerType.Stylus }
                                    if (stylusChange != null) {
                                        lastStylusEventMs = System.currentTimeMillis()
                                        viewModel.updateStylusState(true, stylusChange.pressure)
                                    }

                                    if (pressedChanges.size >= 2 && stylusChange == null) {
                                        multiTouchActive = true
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
                                        val change = stylusChange ?: pressedChanges.first()
                                        val delta = change.position - change.previousPosition
                                        totalDrag += delta.getDistance()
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

                                if (gizmoDragStarted) {
                                    viewModel.endGizmoDrag()
                                } else if (bevelDragStarted) {
                                    viewModel.endEdgeBevelDrag()
                                } else if (!multiTouchActive) {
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

                shaderError?.let { glErr ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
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
            }
        }

        if (isWideScreen) {
            // Landscape / Tablet: 3-column hardware studio (zero overlap, zero scroll)
            Row(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = HardwareShell,
                    modifier = Modifier
                        .width(276.dp)
                        .fillMaxHeight(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            HardwareSegmentChip(
                                label = "TOOLS",
                                selected = leftWideTab == WorkbenchDeckTab.TOOLS,
                                activeFill = SignalLime,
                                onClick = { leftWideTab = WorkbenchDeckTab.TOOLS },
                                modifier = Modifier.weight(1f),
                            )
                            HardwareSegmentChip(
                                label = "ADD",
                                selected = leftWideTab == WorkbenchDeckTab.ADD,
                                activeFill = SignalLime,
                                onClick = { leftWideTab = WorkbenchDeckTab.ADD },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (leftWideTab == WorkbenchDeckTab.ADD) renderAddDeck() else renderToolsDeck()
                        }
                    }
                }

                VerticalDivider(thickness = 1.dp, color = HardwareHairline)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    WorkbenchTopBar(
                        projectName = uiState.projectName,
                        canUndo = uiState.canUndo,
                        canRedo = uiState.canRedo,
                        syncStatus = uiState.syncStatus,
                        onRenameClick = { showRenameProject = true },
                        onOpenScenesTab = openScenesTab,
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                        onSaveNow = { viewModel.saveNow(showToast = true) },
                        onOpenGuide = openGuideTab,
                    )
                    renderViewfinderPane(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    ViewportTelemetryStrip(
                        uiState = uiState,
                        onPreset = viewModel::applyCameraPreset,
                        onToggleProjection = viewModel::toggleProjection,
                        onFrameSelection = viewModel::frameSelection,
                    )
                }

                VerticalDivider(thickness = 1.dp, color = HardwareHairline)

                Surface(
                    color = HardwareShell,
                    modifier = Modifier
                        .width(288.dp)
                        .fillMaxHeight(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            listOf(
                                WorkbenchDeckTab.TREE,
                                WorkbenchDeckTab.MODS,
                                WorkbenchDeckTab.STYLE,
                                WorkbenchDeckTab.STUDIO,
                            ).forEach { tab ->
                                val label = if (tab == WorkbenchDeckTab.TREE) {
                                    "TREE(${uiState.objects.size})"
                                } else {
                                    tab.shortLabel
                                }
                                HardwareSegmentChip(
                                    label = label,
                                    selected = rightWideTab == tab,
                                    activeFill = SignalLime,
                                    tag = "wide_tab_${tab.name.lowercase()}",
                                    onClick = { rightWideTab = tab },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when (rightWideTab) {
                                WorkbenchDeckTab.MODS -> renderModsDeck()
                                WorkbenchDeckTab.STYLE -> renderStyleDeck()
                                WorkbenchDeckTab.STUDIO -> renderStudioDeck()
                                else -> renderTreeDeck(4)
                            }
                        }
                    }
                }
            }
        } else {
            // Portrait / Compact: TopBar -> Viewfinder -> TelemetryStrip -> Docked Deck -> BottomTabBar
            Column(modifier = Modifier.fillMaxSize()) {
                WorkbenchTopBar(
                    projectName = uiState.projectName,
                    canUndo = uiState.canUndo,
                    canRedo = uiState.canRedo,
                    syncStatus = uiState.syncStatus,
                    onRenameClick = { showRenameProject = true },
                    onOpenScenesTab = openScenesTab,
                    onUndo = viewModel::undo,
                    onRedo = viewModel::redo,
                    onSaveNow = { viewModel.saveNow(showToast = true) },
                    onOpenGuide = openGuideTab,
                )

                renderViewfinderPane(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )

                ViewportTelemetryStrip(
                    uiState = uiState,
                    onPreset = viewModel::applyCameraPreset,
                    onToggleProjection = viewModel::toggleProjection,
                    onFrameSelection = viewModel::frameSelection,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(252.dp)
                        .background(HardwareShell)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    when (activeDeckTab) {
                        WorkbenchDeckTab.TOOLS -> renderToolsDeck()
                        WorkbenchDeckTab.ADD -> renderAddDeck()
                        WorkbenchDeckTab.TREE -> renderTreeDeck(2)
                        WorkbenchDeckTab.MODS -> renderModsDeck()
                        WorkbenchDeckTab.STYLE -> renderStyleDeck()
                        WorkbenchDeckTab.STUDIO -> renderStudioDeck()
                    }
                }

                WorkbenchBottomTabBar(
                    activeTab = activeDeckTab,
                    objectCount = uiState.objects.size,
                    onSelectTab = { activeDeckTab = it },
                )
            }
        }
    }

    if (showRenameProject) {
        var nameInput by remember(uiState.projectName) { mutableStateOf(uiState.projectName) }
        AlertDialog(
            onDismissRequest = { showRenameProject = false },
            containerColor = HardwareCard,
            title = { Text("Rename Scene", color = InkPrimary) },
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
                        containerColor = SignalLime,
                        contentColor = InkPrimary,
                    ),
                    border = BorderStroke(1.dp, HardwareOutline),
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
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

    uiState.cloudConflict?.let { conflict ->
        CloudConflictDialog(
            conflict = conflict,
            onKeepLocal = viewModel::resolveConflictKeepLocal,
            onLoadCloud = viewModel::resolveConflictLoadCloud,
            onMergeBoth = viewModel::resolveConflictMergeBoth,
        )
    }
}
