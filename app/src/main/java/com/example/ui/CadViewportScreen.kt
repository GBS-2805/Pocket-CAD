package com.example.ui

import android.app.Activity
import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.AlignVerticalBottom
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BorderStyle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Grid4x4
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.JoinFull
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cad.BooleanOperation
import com.example.cad.BrepKernel
import com.example.cad.CadGizmo
import com.example.cad.CadViewportRenderer.renderScene
import com.example.cad.CameraPreset
import com.example.cad.EdgeBevelHandle
import com.example.cad.ExportFormat
import com.example.cad.GizmoHandle
import com.example.cad.MeshImporter
import com.example.cad.SceneHierarchy
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.LocalSceneTransfer
import com.example.ui.theme.AxisRed
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import com.example.ui.theme.SlateCanvasWide
import com.example.viewmodel.CadEditorViewModel
import com.example.viewmodel.CadTool
import com.example.viewmodel.CameraNavMode
import com.example.viewmodel.ProjectsViewModel
import com.example.viewmodel.TransformAxis
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.exp

@Composable
fun CadViewportScreen(
    viewModel: CadEditorViewModel,
    projectsViewModel: ProjectsViewModel,
    activeProjectId: String,
    isCloudMode: Boolean,
    userLabel: String,
    isDarkStudio: Boolean = false,
    onToggleDarkStudio: () -> Unit = {},
    onSelectProject: (String) -> Unit,
    autoStartImport: Boolean = false,
    onAutoStartImportConsumed: () -> Unit = {},
    transferNotice: String? = null,
    onTransferNoticeShown: () -> Unit = {},
    onPendingCloudTransferChanged: (LocalSceneTransfer?) -> Unit = {},
) {
    val context = LocalContext.current
    val palette = LocalFormiaPalette.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activeEngineName by viewModel.activeEngineName.collectAsStateWithLifecycle()
    val currentState by rememberUpdatedState(uiState)
    val currentDensity by rememberUpdatedState(LocalDensity.current.density)

    val focusRequester = remember { FocusRequester() }
    var activePopover by remember { mutableStateOf(ActiveFrostPopover.NONE) }
    var phoneDrawerExpanded by remember { mutableStateOf(false) }
    var studioSubTab by remember { mutableStateOf(StudioSubTab.EXPORT) }
    var modTabTarget by remember { mutableIntStateOf(0) }
    var modFocusTarget by remember { mutableStateOf(ModifierFocus.SHELL) }
    var modFocusNonce by remember { mutableIntStateOf(0) }
    var presetCycleIndex by remember { mutableIntStateOf(0) }

    var lastViewportTapPos by remember { mutableStateOf<Offset?>(null) }
    var lastViewportTapTimeMs by remember { mutableStateOf(0L) }
    var showRenameProject by remember { mutableStateOf(false) }
    var lastStylusEventMs by remember { mutableStateOf(0L) }
    var numericRequest by remember { mutableStateOf<NumericEditRequest?>(null) }
    var editingDimPill by remember { mutableStateOf<com.example.cad.LiveDimensionPill?>(null) }
    var showOffsetDialog by remember { mutableStateOf(false) }
    var showIsoHoleDialog by remember { mutableStateOf(false) }
    var showManufacturabilityDialog by remember { mutableStateOf(false) }
    var showConstraintSheet by remember { mutableStateOf(false) }
    var timelineExpanded by remember { mutableStateOf(false) }
    var pendingExportFormat by remember { mutableStateOf<ExportFormat?>(null) }
    var completedExport by remember { mutableStateOf<CompletedExport?>(null) }
    var showSyncStatusDialog by remember { mutableStateOf(false) }
    var shaderError by remember { mutableStateOf<String?>(null) }

    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
    var dragSketchStart by remember { mutableStateOf<Vec3?>(null) }
    var dragSketchEnd by remember { mutableStateOf<Vec3?>(null) }
    val textMeasurer = rememberTextMeasurer()

    BackHandler(
        enabled = showRenameProject ||
            showSyncStatusDialog ||
            numericRequest != null ||
            editingDimPill != null ||
            showOffsetDialog ||
            showIsoHoleDialog ||
            showManufacturabilityDialog ||
            showConstraintSheet ||
            timelineExpanded ||
            activePopover != ActiveFrostPopover.NONE ||
            phoneDrawerExpanded ||
            uiState.activeTool != CadTool.SELECT
    ) {
        when {
            editingDimPill != null -> editingDimPill = null
            showOffsetDialog -> showOffsetDialog = false
            showIsoHoleDialog -> showIsoHoleDialog = false
            showManufacturabilityDialog -> showManufacturabilityDialog = false
            showConstraintSheet -> showConstraintSheet = false
            timelineExpanded -> timelineExpanded = false
            numericRequest != null -> numericRequest = null
            showRenameProject -> showRenameProject = false
            showSyncStatusDialog -> showSyncStatusDialog = false
            activePopover != ActiveFrostPopover.NONE -> activePopover = ActiveFrostPopover.NONE
            phoneDrawerExpanded -> phoneDrawerExpanded = false
            uiState.activeTool != CadTool.SELECT -> viewModel.setActiveTool(CadTool.SELECT)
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

    LaunchedEffect(transferNotice) {
        if (!transferNotice.isNullOrBlank()) {
            viewModel.showMessage(transferNotice)
            onTransferNoticeShown()
        }
    }

    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val fmt = pendingExportFormat
        pendingExportFormat = null
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && fmt != null && uri != null) {
            val bytes = viewModel.generateExportBytes(fmt)
            runCatching {
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: error("Destination cannot be opened for writing")
                stream.use { out ->
                    out.write(bytes)
                    out.flush()
                }
            }.onSuccess {
                val slug = uiState.projectName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                    .ifBlank { "formia_model" }
                completedExport = CompletedExport(
                    format = fmt,
                    uri = uri,
                    byteCount = bytes.size,
                    fileName = "$slug.${fmt.extension}",
                )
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
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = format.mimeType
            putExtra(Intent.EXTRA_TITLE, "$slug.${format.extension}")
        }
        runCatching { createDocLauncher.launch(intent) }.onFailure { err ->
            pendingExportFormat = null
            viewModel.showMessage("Export failed: ${err.localizedMessage ?: "No file picker available"}")
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val displayName = context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "imported_mesh.stl"

                val stream = context.contentResolver.openInputStream(uri)
                    ?: error("Selected file cannot be opened for reading")
                val bytes = stream.use { input ->
                    val maxBytes = MeshImporter.MAX_IMPORT_BYTES
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) {
                            error("File exceeds ${maxBytes / (1024 * 1024)} MB import limit")
                        }
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                viewModel.previewImportFromBytes(displayName, bytes)
                activePopover = ActiveFrostPopover.NONE
            }.onFailure { err ->
                viewModel.showMessage("Import failed: ${err.localizedMessage ?: "Unable to read file"}")
            }
        }
    }

    val startImportMesh: () -> Unit = {
        runCatching {
            openDocLauncher.launch(arrayOf(
                "model/stl",
                "application/sla",
                "model/obj",
                "application/vnd.ms-package.3dmanufacturing-3dmodel+xml",
                "text/plain",
                "application/octet-stream",
            ))
        }.onFailure { err ->
            viewModel.showMessage("Import failed: ${err.localizedMessage ?: "No file picker available"}")
        }
    }

    LaunchedEffect(autoStartImport, uiState.isLoading) {
        if (autoStartImport && !uiState.isLoading && uiState.loadError == null) {
            onAutoStartImportConsumed()
            startImportMesh()
        }
    }

    val shareExportUri: (android.net.Uri, ExportFormat) -> Unit = { uri, format ->
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = format.mimeType
                putExtra(Intent.EXTRA_SUBJECT, "${uiState.projectName}.${format.extension}")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share ${format.label}"))
        }.onFailure { err ->
            viewModel.showMessage("Share failed: ${err.localizedMessage ?: "Unable to prepare export"}")
        }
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
            shareExportUri(streamUri, format)
        }.onFailure { err ->
            viewModel.showMessage("Share failed: ${err.localizedMessage ?: "Unable to prepare export"}")
        }
    }

    val openCompletedExport: (CompletedExport) -> Unit = { artifact ->
        runCatching {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(artifact.uri, artifact.format.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(viewIntent)
        }.onFailure {
            viewModel.showMessage("No app can open this file. Try Share instead.")
        }
    }

    val togglePopover: (ActiveFrostPopover) -> Unit = { target ->
        phoneDrawerExpanded = false
        activePopover = if (activePopover == target) ActiveFrostPopover.NONE else target
    }

    val openStudioTab: (StudioSubTab, ActiveFrostPopover) -> Unit = { tab, pop ->
        studioSubTab = tab
        phoneDrawerExpanded = false
        activePopover = if (activePopover == pop) ActiveFrostPopover.NONE else pop
    }

    val openModifier: (ModifierFocus) -> Unit = { focus ->
        val alreadyOn = activePopover == ActiveFrostPopover.MODS && modTabTarget == 0 && modFocusTarget == focus
        modTabTarget = 0
        modFocusTarget = focus
        modFocusNonce++
        phoneDrawerExpanded = false
        activePopover = if (alreadyOn) ActiveFrostPopover.NONE else ActiveFrostPopover.MODS
    }

    val openFeatureStack: () -> Unit = {
        val alreadyOn = activePopover == ActiveFrostPopover.MODS && modTabTarget == 1
        modTabTarget = 1
        modFocusNonce++
        phoneDrawerExpanded = false
        activePopover = if (alreadyOn) ActiveFrostPopover.NONE else ActiveFrostPopover.MODS
    }

    val openSketchMode: () -> Unit = {
        if (!currentState.activeTool.isSketchTool) {
            viewModel.setActiveTool(CadTool.SKETCH_RECT)
        }
        phoneDrawerExpanded = false
        activePopover = ActiveFrostPopover.ADD
    }

    val selectToolFromPill: (CadTool) -> Unit = { tool ->
        val wasSameTool = currentState.activeTool == tool
        phoneDrawerExpanded = false
        viewModel.setActiveTool(tool)
        activePopover = when {
            tool == CadTool.SELECT -> ActiveFrostPopover.NONE
            tool.isSketchTool || tool == CadTool.SKETCH_TEXT -> ActiveFrostPopover.ADD
            wasSameTool && activePopover == ActiveFrostPopover.TOOL_PARAMS -> ActiveFrostPopover.NONE
            else -> ActiveFrostPopover.TOOL_PARAMS
        }
    }

    val toggleSectionWithControls: () -> Unit = {
        val enabling = !currentState.sectionEnabled
        viewModel.toggleSectionView()
        phoneDrawerExpanded = false
        if (enabling) {
            viewModel.setActiveTool(CadTool.SECTION)
            activePopover = ActiveFrostPopover.TOOL_PARAMS
        } else if (activePopover == ActiveFrostPopover.TOOL_PARAMS && currentState.activeTool == CadTool.SECTION) {
            activePopover = ActiveFrostPopover.NONE
        }
    }

    val jumpToTool: (CadTool) -> Unit = { tool ->
        viewModel.setActiveTool(tool)
        phoneDrawerExpanded = false
        activePopover = when {
            tool.isSketchTool || tool == CadTool.SKETCH_TEXT -> ActiveFrostPopover.ADD
            tool == CadTool.SELECT -> ActiveFrostPopover.NONE
            else -> ActiveFrostPopover.TOOL_PARAMS
        }
    }

    val cycleCameraPreset: () -> Unit = {
        val presets = listOf(CameraPreset.TOP, CameraPreset.FRONT, CameraPreset.RIGHT, CameraPreset.ISO)
        val next = presets[presetCycleIndex % presets.size]
        presetCycleIndex++
        viewModel.applyCameraPreset(next)
    }

    val modalOpen = showRenameProject ||
        uiState.cloudConflict != null ||
        numericRequest != null ||
        editingDimPill != null ||
        showOffsetDialog ||
        showIsoHoleDialog ||
        showManufacturabilityDialog ||
        showConstraintSheet ||
        uiState.activeTool == CadTool.SKETCH_TEXT

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (modalOpen || keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.One, Key.NumPad1 -> { viewModel.applyCameraPreset(CameraPreset.FRONT); true }
                    Key.Three, Key.NumPad3 -> { viewModel.applyCameraPreset(CameraPreset.RIGHT); true }
                    Key.Seven, Key.NumPad7 -> { viewModel.applyCameraPreset(CameraPreset.TOP); true }
                    Key.Zero, Key.NumPad0 -> { viewModel.applyCameraPreset(CameraPreset.ISO); true }
                    Key.F -> { togglePopover(ActiveFrostPopover.COMMANDS); true }
                    Key.M -> { viewModel.setActiveTool(CadTool.MEASURE); true }
                    Key.X -> { viewModel.setActiveTool(CadTool.EXTRUDE); true }
                    Key.V -> { viewModel.toggleSectionView(); true }
                    Key.U -> { viewModel.undo(); true }
                    Key.Y -> { viewModel.redo(); true }
                    Key.I -> { viewModel.toggleIsolateSelection(); true }
                    Key.Tab -> { togglePopover(ActiveFrostPopover.TREE); true }
                    Key.Escape -> {
                        activePopover = ActiveFrostPopover.NONE
                        phoneDrawerExpanded = false
                        viewModel.cancelPendingBoolean()
                        viewModel.setActiveTool(CadTool.SELECT)
                        true
                    }
                    else -> false
                }
            },
    ) {
        val isWideScreen = maxWidth >= 720.dp
        val backdropColor = if (isDarkStudio && isWideScreen) SlateCanvasWide else palette.canvas
        val popoverHeight = (maxHeight * 0.36f).coerceIn(220.dp, 286.dp)
        val addPopoverHeight = (popoverHeight + 38.dp).coerceAtMost(maxHeight * 0.46f)

        if (uiState.isLoading) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(backdropColor),
            ) {
                FrostedIslandSurface(cornerRadius = 24.dp, elevated = true) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
                    ) {
                        CircularProgressIndicator(
                            color = palette.inkPrimary,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "LOADING SCENE…",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkSecondary,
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
                    .background(backdropColor),
            ) {
                FrostedIslandSurface(cornerRadius = 24.dp, elevated = true, modifier = Modifier.padding(24.dp)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(20.dp),
                    ) {
                        Text(
                            text = uiState.loadError.orEmpty(),
                            color = palette.inkPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = { projectsViewModel.createStarterProject(onSelectProject) },
                            colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                            shape = RoundedCornerShape(12.dp),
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

        val commandEntries = remember(
            isDarkStudio,
            uiState.canUndo,
            uiState.canRedo,
            uiState.isIsolated,
            uiState.sectionEnabled,
            uiState.selectedIds,
            uiState.showInfiniteGrid,
            uiState.orthoViewLocked,
            uiState.gridSnap,
            uiState.moveSnapMm,
            uiState.cameraNavMode,
        ) {
            listOf(
                FrostCommandEntry("box", "Add Box", "Solid", Icons.Rounded.AddBox, "cube primitive") { viewModel.spawnPrimitive(CadKind.BOX); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("cyl", "Add Cylinder", "Solid", Icons.Rounded.AddBox, "primitive tube") { viewModel.spawnPrimitive(CadKind.CYLINDER); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("sph", "Add Sphere", "Solid", Icons.Rounded.AddBox, "ball primitive") { viewModel.spawnPrimitive(CadKind.SPHERE); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("bool_cut", "Boolean Cut (Subtract)", "Bool", Icons.Rounded.ContentCut, "difference hole") { viewModel.triggerBoolean(BooleanOperation.DIFFERENCE); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("bool_union", "Boolean Union (Join)", "Bool", Icons.Rounded.JoinFull, "combine merge") { viewModel.triggerBoolean(BooleanOperation.UNION); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("bool_int", "Boolean Intersect", "Bool", Icons.Rounded.ViewInAr, "overlap") { viewModel.triggerBoolean(BooleanOperation.INTERSECT); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("shell", "Hollow Shell", "Mod", Icons.Rounded.BorderStyle, "thickness wall") { openModifier(ModifierFocus.SHELL) },
                FrostCommandEntry("mirror", "Mirror Symmetry", "Mod", Icons.Rounded.Flip, "reflect flip") { openModifier(ModifierFocus.MIRROR) },
                FrostCommandEntry("pattern", "Linear / Circular Pattern", "Mod", Icons.Rounded.Grid4x4, "array repeat") { openModifier(ModifierFocus.LINEAR) },
                FrostCommandEntry("stack", "Feature Stack / History", "Tree", Icons.Rounded.History, "parametric edit") { openFeatureStack() },
                FrostCommandEntry("fillet", "Fillet Edge", "Tool", Icons.Rounded.RoundedCorner, "round bevel radius") { viewModel.setActiveTool(CadTool.FILLET); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("chamfer", "Chamfer Edge", "Tool", Icons.Rounded.ViewInAr, "miter bevel 45") { viewModel.setActiveTool(CadTool.CHAMFER); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("extrude", "Extrude / Pull", "Tool", Icons.Rounded.Height, "push pull height") { viewModel.setActiveTool(CadTool.EXTRUDE); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("revolve", "Revolve Profile", "Tool", Icons.Rounded.Loop, "lathe spin") { viewModel.setActiveTool(CadTool.REVOLVE); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("nurbs", "NURBS Surface (Wave/Dome/Wing)", "Surf", Icons.Rounded.Timeline, "bspline rational patch saddle") { viewModel.setActiveTool(CadTool.NURBS); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("nurbs_spawn", "Add NURBS Wave Patch", "Surf", Icons.Rounded.Timeline, "create freeform surface") { viewModel.spawnNurbsSurface(com.example.cad.NurbsPreset.WAVE); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("loft", "Loft Profiles", "Tool", Icons.Rounded.Layers, "skin blend") { viewModel.loftSelectedSketches(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("sweep", "Sweep Rail", "Tool", Icons.Rounded.Timeline, "pipe tube path") { viewModel.sweepSelected(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("sketch", "Sketch Tools (Rect/Circle/Line)", "2D", Icons.Rounded.Edit, "draw constraint") { openSketchMode() },
                FrostCommandEntry("sketch_tool_dim", "2D Live Dimension Tool", "2D", Icons.Rounded.Straighten, "tap edit mm degree angle") { jumpToTool(CadTool.SKETCH_DIM) },
                FrostCommandEntry("sketch_tool_trim", "2D Trim Segment Tool", "2D", Icons.Rounded.ContentCut, "cut overhang clip edge") { jumpToTool(CadTool.SKETCH_TRIM) },
                FrostCommandEntry("sketch_tool_extend", "2D Extend Segment Tool", "2D", Icons.AutoMirrored.Rounded.ShowChart, "reach boundary grid line") { jumpToTool(CadTool.SKETCH_EXTEND) },
                FrostCommandEntry("sketch_tool_fillet", "2D Corner Fillet Tool", "2D", Icons.Rounded.RoundedCorner, "round single corner radius") { jumpToTool(CadTool.SKETCH_FILLET) },
                FrostCommandEntry("sketch_const_par", "2D Constraint: Parallel (∥)", "2D", Icons.AutoMirrored.Rounded.ShowChart, "align two edges parallel") { viewModel.setActiveConstraintKind(com.example.data.SketchConstraintKind.PARALLEL); activePopover = ActiveFrostPopover.ADD },
                FrostCommandEntry("sketch_const_perp", "2D Constraint: Perpendicular (⊥)", "2D", Icons.Rounded.BorderStyle, "90 degree orthogonal edges") { viewModel.setActiveConstraintKind(com.example.data.SketchConstraintKind.PERPENDICULAR); activePopover = ActiveFrostPopover.ADD },
                FrostCommandEntry("sketch_const_conc", "2D Constraint: Concentric (◎)", "2D", Icons.Rounded.GridOn, "align shared center circles") { viewModel.setActiveConstraintKind(com.example.data.SketchConstraintKind.CONCENTRIC); activePopover = ActiveFrostPopover.ADD },
                FrostCommandEntry("sketch_const_eq", "2D Constraint: Equal (=)", "2D", Icons.Rounded.Straighten, "match edge length or diameter") { viewModel.setActiveConstraintKind(com.example.data.SketchConstraintKind.EQUAL_LENGTH); activePopover = ActiveFrostPopover.ADD },
                FrostCommandEntry("sketch_offset", "2D Offset (Tolerance / Wall)", "2D", Icons.Rounded.BorderStyle, "clearance inset shell fdm cnc") { showOffsetDialog = true; activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("sketch_autohv", "2D Auto-Constrain H/V", "2D", Icons.Rounded.Lock, "horizontal vertical lock") { viewModel.autoConstrainSelectedSketch(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("sketch_corner_fillet", "2D Corner Fillet (R2mm)", "2D", Icons.Rounded.RoundedCorner, "round profile corner") {
                    numericRequest = NumericEditRequest("2D Corner Fillet", "mm", 2f) { rMm -> viewModel.filletSelectedSketchCorners(rMm) }
                    activePopover = ActiveFrostPopover.NONE
                },
                FrostCommandEntry("sketch_trim", "2D Trim Selected Sketches", "2D", Icons.Rounded.ContentCut, "subtract clip boolean") { viewModel.trimSelectedSketches(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("sketch_iso_hole", "ISO Clearance Hole (M2–M8)", "CNC", Icons.Rounded.AddBox, "fastener bolt screw metric") { showIsoHoleDialog = true; activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("sketch_cleanup", "Clean & Close 2D Profile", "CNC", Icons.Rounded.Layers, "watertight manifold ccw") { viewModel.cleanupSelectedSketch(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("mfg_check", "Print & CNC Check (Wall / Overhang)", "CNC", Icons.Rounded.Straighten, "watertight open edges thin overhang") { viewModel.refreshManufacturabilityReport(); showManufacturabilityDialog = true; activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("mfg_heatmap", if (uiState.showOverhangHeatmap) "Hide Overhang Heatmap" else "Show Overhang Heatmap", "CNC", Icons.Rounded.Straighten, "fdm cnc undercut amber red angle") { viewModel.toggleOverhangHeatmap(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("mfg_mode", "Switch FDM / CNC Mode (${uiState.mfgProcessMode.label})", "CNC", Icons.Rounded.Straighten, "threshold wall overhang undercut") { viewModel.toggleMfgProcessMode(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("constraint_sheet", "Constraint Inspector (Dims / NURBS)", "2D", Icons.Rounded.Straighten, "parametric bottom sheet length radius angle") { activePopover = ActiveFrostPopover.NONE; phoneDrawerExpanded = false; showConstraintSheet = true },
                FrostCommandEntry("timeline_panel", if (timelineExpanded) "Hide Parametric Timeline" else "Show Parametric Timeline", "Edit", Icons.Rounded.History, "history undo redo regen") { activePopover = ActiveFrostPopover.NONE; phoneDrawerExpanded = false; timelineExpanded = !timelineExpanded },
                FrostCommandEntry("link_jump_sketch", "Jump to Driving Source Sketch", "Link", Icons.Rounded.Edit, "edit linked profile solid") { viewModel.selectLinkedSourceSketch(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("link_sync", "Sync Linked Sketch-to-Solid Parts", "Link", Icons.Rounded.History, "rebuild parametric revolve loft sweep") { viewModel.rebuildLinkedSolidsNow(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("link_unlink", "Unlink Selected Solid (Bake)", "Link", Icons.Rounded.LockOpen, "detach static solid") { viewModel.unlinkSelectedSolid(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("grid_toggle", if (uiState.showInfiniteGrid) "Hide Infinite Grid" else "Show Infinite Grid", "Grid", Icons.Rounded.GridOn, "infinite drafting grid floor") { viewModel.toggleInfiniteGrid(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("ortho_lock", if (uiState.orthoViewLocked) "Unlock 2D Orthographic View" else "Lock 2D Orthographic View", "2D", if (uiState.orthoViewLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, "ortho lock planar sketch") { viewModel.toggleOrthoViewLock(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("snap_cycle", "Cycle Grid Snap Step (${com.example.cad.InfiniteGridMath.formatSnapLabel(uiState.gridSnap, uiState.moveSnapMm)})", "Grid", Icons.Rounded.Grid4x4, "snap step 1mm 2.5mm 5mm 10mm free") { viewModel.cycleSnapPreset(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("measure", "Measure Distance / Angle", "Inspect", Icons.Rounded.Straighten, "ruler wall") { viewModel.setActiveTool(CadTool.MEASURE); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("section", "Toggle Section Cut", "View", Icons.Rounded.ContentCut, "slice cross hatch") { toggleSectionWithControls() },
                FrostCommandEntry("isolate", if (uiState.isIsolated) "Exit Isolate Mode" else "Isolate Selected", "View", Icons.Rounded.VisibilityOff, "hide others focus") { viewModel.toggleIsolateSelection(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("dup", "Duplicate Selected", "Edit", Icons.Rounded.ContentCopy, "copy clone") { viewModel.duplicateSelected(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("floor", "Drop to Floor (Y = 0)", "Align", Icons.Rounded.AlignVerticalBottom, "seat ground") { viewModel.dropSelectedToFloor(false); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("center", "Center on Origin Floor", "Align", Icons.Rounded.AlignVerticalBottom, "align zero") { viewModel.dropSelectedToFloor(true); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("matcap", "Matcap & Shading Modes", "Style", Icons.Rounded.Palette, "material wire xray") { togglePopover(ActiveFrostPopover.STYLE) },
                FrostCommandEntry("import", "Import STL / OBJ / 3MF", "File", Icons.Rounded.Upload, "load mesh open") { startImportMesh() },
                FrostCommandEntry("export", "Export STL / OBJ / 3MF / GLB / STEP", "File", Icons.Rounded.Download, "save share print brep stp") { openStudioTab(StudioSubTab.EXPORT, ActiveFrostPopover.EXPORT) },
                FrostCommandEntry("scenes", "Scenes & Templates", "File", Icons.Rounded.FolderOpen, "projects home") { openStudioTab(StudioSubTab.SCENES, ActiveFrostPopover.SCENES) },
                FrostCommandEntry("theme", if (isDarkStudio) "Switch to Light Frost" else "Switch to Dark Obsidian", "View", if (isDarkStudio) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, "mode") { onToggleDarkStudio(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("undo", "Undo", "Edit", Icons.AutoMirrored.Rounded.Undo, "revert") { viewModel.undo(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("redo", "Redo", "Edit", Icons.AutoMirrored.Rounded.Redo, "reapply") { viewModel.redo(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("save", "Save Scene Now", "File", Icons.Rounded.Save, "sync cloud") { viewModel.saveNow(showToast = true); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("move", "Move Tool", "Tool", Icons.Rounded.OpenWith, "grab translate") { viewModel.setActiveTool(CadTool.MOVE); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("rotate", "Rotate Tool", "Tool", Icons.AutoMirrored.Rounded.RotateRight, "spin turn") { viewModel.setActiveTool(CadTool.ROTATE); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("scale", "Scale Tool", "Tool", Icons.Rounded.AspectRatio, "resize") { viewModel.setActiveTool(CadTool.SCALE); activePopover = ActiveFrostPopover.TOOL_PARAMS },
                FrostCommandEntry("select", "Select Tool", "Tool", Icons.Rounded.NearMe, "pick pointer") { viewModel.setActiveTool(CadTool.SELECT); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("cam_mode", "Cycle 1-Finger Drag (${uiState.cameraNavMode.label})", "View", Icons.Rounded.OpenWith, "orbit pan zoom camera") { viewModel.cycleCameraNavMode(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("handedness", if (uiState.leftHandedPhone) "Switch to Right-Thumb Layout" else "Switch to Left-Thumb Layout", "View", Icons.Rounded.Flip, "hand ergonomic thumb") { viewModel.toggleLeftHandedPhone(); activePopover = ActiveFrostPopover.NONE },
                FrostCommandEntry("guide", "Studio Guide & Shortcuts", "Help", Icons.AutoMirrored.Rounded.HelpOutline, "docs") { openStudioTab(StudioSubTab.GUIDE, ActiveFrostPopover.GUIDE) },
            )
        }

        // ── LAYER 0: Full-Bleed Edge-to-Edge 3D Viewport (88%+ unobstructed!) ──
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backdropColor),
        ) {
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
                isDarkStudio = isDarkStudio,
                isWideStudio = isWideScreen,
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
                            val navModeAtDown = currentState.cameraNavMode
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

                            var bevelScreenDir = Offset(0.7071f, -0.7071f)
                            val hitEdgeBevel = if (
                                selectedAtDown != null &&
                                selectedAtDown.visible &&
                                (toolAtDown == CadTool.FILLET || toolAtDown == CadTool.CHAMFER)
                            ) {
                                val mesh = currentState.meshes[selectedAtDown.objId]
                                val handleHit = if (mesh != null && mesh.triangles.isNotEmpty()) {
                                    val isFillet = toolAtDown == CadTool.FILLET
                                    val amount = if (isFillet) selectedAtDown.filletRadius else selectedAtDown.chamferAmount
                                    val geom = EdgeBevelHandle.computeHandle(
                                        obj = selectedAtDown,
                                        mesh = mesh,
                                        camera = currentState.camera,
                                        isFillet = isFillet,
                                        amountUnits = amount,
                                    )
                                    EdgeBevelHandle.hitTestHandle(
                                        pos = downPos,
                                        geom = geom,
                                        camera = currentState.camera,
                                        w = w,
                                        h = h,
                                        density = currentDensity,
                                    )
                                } else {
                                    null
                                }
                                if (handleHit != null) {
                                    bevelScreenDir = handleHit.screenDir
                                }
                                val hitSelectedBody = currentState.camera.pickObject(
                                    downPos.x,
                                    downPos.y,
                                    w,
                                    h,
                                    listOf(selectedAtDown),
                                    currentState.meshes,
                                ) == selectedAtDown.objId
                                (handleHit?.isHit == true) || hitSelectedBody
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
                                    if (gizmoDragStarted) { viewModel.endGizmoDrag(); gizmoDragStarted = false }
                                    if (bevelDragStarted) { viewModel.endEdgeBevelDrag(); bevelDragStarted = false }
                                    dragSketchStart = null
                                    dragSketchEnd = null
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (abs(zoom - 1f) > 0.004f) viewModel.zoomCamera(zoom)
                                    if (pan != Offset.Zero) viewModel.panCamera(pan.x, pan.y)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (!multiTouchActive) {
                                    val change = stylusChange ?: pressedChanges.first()
                                    val delta = change.position - change.previousPosition
                                    totalDrag += delta.getDistance()
                                    if (delta != Offset.Zero) change.consume()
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
                                                    viewModel.updateGizmoDrag(downPos, change.position, w, h)
                                                }
                                            } else if (delta != Offset.Zero && totalDrag > 7f) {
                                                when (navModeAtDown) {
                                                    CameraNavMode.ORBIT -> if (currentState.orthoViewLocked) {
                                                        viewModel.panCamera(delta.x, delta.y)
                                                    } else {
                                                        viewModel.orbitCamera(delta.x, delta.y)
                                                    }
                                                    CameraNavMode.PAN -> viewModel.panCamera(delta.x, delta.y)
                                                    CameraNavMode.ZOOM -> viewModel.zoomCamera(exp(-delta.y * 0.008f))
                                                }
                                            }
                                        }
                                        CadTool.FILLET, CadTool.CHAMFER -> {
                                            if (hitEdgeBevel) {
                                                if (!bevelDragStarted && totalDrag > 6f) {
                                                    bevelDragStarted = viewModel.beginEdgeBevelDrag()
                                                }
                                                if (bevelDragStarted) {
                                                    val dragSpan = EdgeBevelHandle.computeDragDeltaPx(
                                                        downPos = downPos,
                                                        currentPos = change.position,
                                                        screenDir = bevelScreenDir,
                                                    )
                                                    viewModel.updateEdgeBevelDrag(dragSpan)
                                                }
                                            } else if (delta != Offset.Zero && totalDrag > 7f) {
                                                when (navModeAtDown) {
                                                    CameraNavMode.ORBIT -> if (currentState.orthoViewLocked) {
                                                        viewModel.panCamera(delta.x, delta.y)
                                                    } else {
                                                        viewModel.orbitCamera(delta.x, delta.y)
                                                    }
                                                    CameraNavMode.PAN -> viewModel.panCamera(delta.x, delta.y)
                                                    CameraNavMode.ZOOM -> viewModel.zoomCamera(exp(-delta.y * 0.008f))
                                                }
                                            }
                                        }
                                        else -> {
                                            if (delta != Offset.Zero && totalDrag > 7f) {
                                                when (navModeAtDown) {
                                                    CameraNavMode.ORBIT -> if (currentState.orthoViewLocked) {
                                                        viewModel.panCamera(delta.x, delta.y)
                                                    } else {
                                                        viewModel.orbitCamera(delta.x, delta.y)
                                                    }
                                                    CameraNavMode.PAN -> viewModel.panCamera(delta.x, delta.y)
                                                    CameraNavMode.ZOOM -> viewModel.zoomCamera(exp(-delta.y * 0.008f))
                                                }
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
                                val sStart = dragSketchStart
                                val sEnd = dragSketchEnd
                                if ((toolAtDown == CadTool.SKETCH_RECT || toolAtDown == CadTool.SKETCH_CIRCLE) &&
                                    sStart != null && sEnd != null && totalDrag > 14f
                                ) {
                                    viewModel.commitDraggedRectOrCircle(
                                        startWorld = sStart,
                                        endWorld = sEnd,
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
                                        if (tappedAxis != null) viewModel.setActiveAxis(tappedAxis)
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
                                    } else if (toolAtDown.isSketchEditTool) {
                                        val hit = currentState.camera.intersectPlaneFrame(
                                            downPos.x,
                                            downPos.y,
                                            w,
                                            h,
                                            currentState.activeSketchFrame,
                                        )
                                        if (hit != null) {
                                            when (toolAtDown) {
                                                CadTool.SKETCH_TRIM -> viewModel.trimSketchAtPlanePoint(hit)
                                                CadTool.SKETCH_EXTEND -> viewModel.extendSketchAtPlanePoint(hit)
                                                CadTool.SKETCH_FILLET -> viewModel.filletSketchCornerAtPlanePoint(hit)
                                                CadTool.SKETCH_CONSTRAINT -> viewModel.pickConstraintAtPlanePoint(hit)
                                                CadTool.SKETCH_DIM -> viewModel.pickSketchDimensionAtPlanePoint(hit)?.let { pill ->
                                                    editingDimPill = pill
                                                }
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
                                        } else false
                                        if (!snappedFace) {
                                            if (isDoubleTap) {
                                                val hitId = currentState.camera.pickObject(
                                                    downPos.x,
                                                    downPos.y,
                                                    w,
                                                    h,
                                                    currentState.objects.filter { it.visible },
                                                    currentState.meshes,
                                                )
                                                if (hitId == null) {
                                                    viewModel.frameSelection()
                                                } else {
                                                    viewModel.selectObjectAtScreen(downPos.x, downPos.y, w, h, currentDensity)
                                                }
                                            } else {
                                                viewModel.selectObjectAtScreen(downPos.x, downPos.y, w, h, currentDensity)
                                            }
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
                    showInfiniteGrid = uiState.showInfiniteGrid,
                    orthoViewLocked = uiState.orthoViewLocked,
                    moveSnapMm = uiState.moveSnapMm,
                    rotateSnapDeg = uiState.rotateSnapDeg,
                    snapIndicator = uiState.snapIndicator,
                    sectionEnabled = uiState.sectionEnabled,
                    sectionResult = uiState.sectionResult,
                    overlayOnly = true,
                    isDarkStudio = isDarkStudio,
                    textMeasurer = textMeasurer,
                    isDraggingEdgeBevel = uiState.isDraggingEdgeBevel,
                    bevelSnapStepMm = uiState.bevelSnapStepMm,
                    showStaticSketchDimBadges = false,
                    activeConstraintKind = uiState.activeConstraintKind,
                    pendingConstraintPick = uiState.pendingConstraintPick,
                    showOverhangHeatmap = uiState.showOverhangHeatmap,
                    mfgProcessMode = uiState.mfgProcessMode,
                )
            }

            // ── Interactive Floating Tap-to-Edit Viewport Dimension Pills (2D Sketches) ──
            val activeSketchForPills = uiState.primarySelected?.takeIf {
                it.kind.isSketchKind && it.kind != CadKind.SKETCH_TEXT && uiState.selectedSketchIds.size == 1 && !modalOpen
            }
            val liveDimPills = remember(activeSketchForPills, uiState.meshes, isWideScreen) {
                activeSketchForPills?.let { sk ->
                    com.example.cad.SketchProEngine.buildLiveDimensionPills(
                        obj = sk,
                        mesh = uiState.meshes[sk.objId],
                        maxPills = if (isWideScreen) 10 else 6,
                    )
                }.orEmpty()
            }
            if (liveDimPills.isNotEmpty() && activePopover == ActiveFrostPopover.NONE && !phoneDrawerExpanded) {
                FloatingDimensionPillsOverlay(
                    pills = liveDimPills,
                    camera = uiState.camera,
                    viewportWidthPx = viewportSize.width.toFloat(),
                    viewportHeightPx = viewportSize.height.toFloat(),
                    selectedEdgeIndex = uiState.selectedSketchEdgeIndex,
                    onTapPill = { pill ->
                        viewModel.selectSketchEdge(pill.edgeIndex)
                        editingDimPill = pill
                    },
                )
            }

            // ── Invisible Tap-to-Dismiss layer (ONLY when a popover/drawer is open) ──
            if (activePopover != ActiveFrostPopover.NONE || phoneDrawerExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            activePopover = ActiveFrostPopover.NONE
                            phoneDrawerExpanded = false
                        },
                )
            }

            shaderError?.let { glErr ->
                FrostedIslandSurface(
                    cornerRadius = 18.dp,
                    elevated = true,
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
                        Text("3D Shader Error", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = AxisRed)
                        Text(glErr, style = MaterialTheme.typography.labelSmall, color = palette.inkPrimary)
                        TextButton(onClick = { shaderError = null }) { Text("Dismiss") }
                    }
                }
            }

            // ── LAYER 1: Floating Milky-Frosted Edge Chrome (safeDrawing insets) ──
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                // Top-Center (tablet) / Top-Start (phone) Slim Capsule + Contextual Selection Strip + Toast Pill
                Column(
                    horizontalAlignment = if (isWideScreen) Alignment.CenterHorizontally else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(if (isWideScreen) Alignment.TopCenter else Alignment.TopStart)
                        .padding(end = if (isWideScreen) 0.dp else 58.dp),
                ) {
                    FrostTopCapsule(
                        projectName = uiState.projectName,
                        syncStatus = uiState.syncStatus,
                        isBusy = uiState.isBooleanRunning,
                        isMenuOpen = activePopover == ActiveFrostPopover.MENU,
                        isExportOpen = activePopover == ActiveFrostPopover.EXPORT,
                        onOpenScenes = { openStudioTab(StudioSubTab.SCENES, ActiveFrostPopover.SCENES) },
                        onRenameClick = { showRenameProject = true },
                        onToggleExport = { openStudioTab(StudioSubTab.EXPORT, ActiveFrostPopover.EXPORT) },
                        onToggleMenu = { togglePopover(ActiveFrostPopover.MENU) },
                        onSyncClick = { showSyncStatusDialog = true },
                    )

                    ViewportManufacturabilityHud(
                        report = uiState.manufacturabilityReport,
                        processMode = uiState.mfgProcessMode,
                        heatmapEnabled = uiState.showOverhangHeatmap,
                        onOpenReport = {
                            viewModel.refreshManufacturabilityReport()
                            showManufacturabilityDialog = true
                        },
                        onToggleHeatmap = viewModel::toggleOverhangHeatmap,
                        onToggleProcessMode = viewModel::toggleMfgProcessMode,
                        engineName = activeEngineName,
                    )

                    if (isWideScreen) {
                        FrostContextStrip(
                            uiState = uiState,
                            isParamsOpen = activePopover == ActiveFrostPopover.TOOL_PARAMS,
                            onSelectTool = { tool ->
                                viewModel.setActiveTool(tool)
                                activePopover = ActiveFrostPopover.TOOL_PARAMS
                            },
                            onToggleToolParams = { togglePopover(ActiveFrostPopover.TOOL_PARAMS) },
                            onTriggerBoolean = { op ->
                                viewModel.triggerBoolean(op)
                                activePopover = ActiveFrostPopover.NONE
                            },
                            onOpenMods = { togglePopover(ActiveFrostPopover.MODS) },
                            onToggleIsolate = viewModel::toggleIsolateSelection,
                            onDropToFloor = { viewModel.dropSelectedToFloor(false) },
                            onLoft = viewModel::loftSelectedSketches,
                            onToggleInfiniteGrid = viewModel::toggleInfiniteGrid,
                            onToggleOrthoViewLock = viewModel::toggleOrthoViewLock,
                            onCycleSnapPreset = viewModel::cycleSnapPreset,
                            onOpenSketchOffset = { showOffsetDialog = true },
                            onSketchCornerFillet = {
                                numericRequest = NumericEditRequest("2D Corner Fillet", "mm", 2f) { rMm -> viewModel.filletSelectedSketchCorners(rMm) }
                            },
                            onAutoConstrainHV = viewModel::autoConstrainSelectedSketch,
                            onOpenIsoHole = { showIsoHoleDialog = true },
                            onTrimSketches = viewModel::trimSelectedSketches,
                            onJumpToSourceSketch = { viewModel.selectLinkedSourceSketch() },
                            onJumpToLinkedSolid = { viewModel.selectFirstLinkedSolid() },
                            onOpenManufacturability = {
                                viewModel.refreshManufacturabilityReport()
                                showManufacturabilityDialog = true
                            },
                            onOpenConstraintInspector = {
                                activePopover = ActiveFrostPopover.NONE
                                phoneDrawerExpanded = false
                                showConstraintSheet = true
                            },
                        )
                    }

                    uiState.toastMessage?.let { msg ->
                        FrostCapsulePill(cornerRadius = 999.dp, elevated = true) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                // Top-Right 3D Orientation Cube + Snap Pill (+ tablet view icons)
                FrostOrientationCorner(
                    isDarkStudio = isDarkStudio,
                    gridSnap = uiState.gridSnap,
                    moveSnapMm = uiState.moveSnapMm,
                    sectionEnabled = uiState.sectionEnabled,
                    isWideScreen = isWideScreen,
                    isStyleOpen = activePopover == ActiveFrostPopover.STYLE,
                    onCycleCamera = cycleCameraPreset,
                    onToggleSnap = viewModel::toggleGridSnap,
                    onToggleStyle = { togglePopover(ActiveFrostPopover.STYLE) },
                    onToggleSection = viewModel::toggleSectionView,
                    onFrameSelection = viewModel::frameSelection,
                    orthoViewLocked = uiState.orthoViewLocked,
                    modifier = Modifier.align(Alignment.TopEnd),
                )

                // Top-Right Anchored Menu Popover
                AnimatedVisibility(
                    visible = activePopover == ActiveFrostPopover.MENU,
                    enter = fadeIn() + slideInVertically { -it / 4 },
                    exit = fadeOut() + slideOutVertically { -it / 4 },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 54.dp),
                ) {
                    FrostOverflowPopover(
                        isDarkStudio = isDarkStudio,
                        canUndo = uiState.canUndo,
                        canRedo = uiState.canRedo,
                        isIsolated = uiState.isIsolated,
                        hasSelection = uiState.selectedIds.isNotEmpty(),
                        onToggleTheme = { onToggleDarkStudio(); activePopover = ActiveFrostPopover.NONE },
                        onUndo = { viewModel.undo(); activePopover = ActiveFrostPopover.NONE },
                        onRedo = { viewModel.redo(); activePopover = ActiveFrostPopover.NONE },
                        onSaveNow = { viewModel.saveNow(showToast = true); activePopover = ActiveFrostPopover.NONE },
                        onToggleIsolate = { viewModel.toggleIsolateSelection(); activePopover = ActiveFrostPopover.NONE },
                        onDuplicate = { viewModel.duplicateSelected(); activePopover = ActiveFrostPopover.NONE },
                        onDropToFloor = { viewModel.dropSelectedToFloor(false); activePopover = ActiveFrostPopover.NONE },
                        onImportMesh = startImportMesh,
                        onOpenScenes = { openStudioTab(StudioSubTab.SCENES, ActiveFrostPopover.SCENES) },
                        onOpenCloud = { openStudioTab(StudioSubTab.CLOUD, ActiveFrostPopover.CLOUD) },
                        onOpenGuide = { openStudioTab(StudioSubTab.GUIDE, ActiveFrostPopover.GUIDE) },
                        leftHandedPhone = uiState.leftHandedPhone,
                        onToggleHandedness = { viewModel.toggleLeftHandedPhone(); activePopover = ActiveFrostPopover.NONE },
                    )
                }

                // Bottom-Center Stack: Active Popover (single at a time) + Hybrid Bottom Pill Panel
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    AnimatedVisibility(
                        visible = activePopover != ActiveFrostPopover.NONE && activePopover != ActiveFrostPopover.MENU,
                        enter = fadeIn() + slideInVertically { it / 5 },
                        exit = fadeOut() + slideOutVertically { it / 5 },
                    ) {
                        when (activePopover) {
                            ActiveFrostPopover.COMMANDS -> FrostCommandPalette(
                                commands = commandEntries,
                                onQuickBoolean = viewModel::triggerBoolean,
                                onQuickOpenModifier = openModifier,
                                onDismiss = { activePopover = ActiveFrostPopover.NONE },
                            )
                            ActiveFrostPopover.BOOL -> FrostBooleanPopover(
                                selectedSolidCount = uiState.selectedSolidIds.size,
                                multiSelectMode = uiState.multiSelectMode,
                                onToggleMultiSelect = viewModel::toggleMultiSelectMode,
                                onSwapOrder = viewModel::swapBooleanOrder,
                                onTriggerBoolean = { op ->
                                    viewModel.triggerBoolean(op)
                                    activePopover = ActiveFrostPopover.NONE
                                },
                            )
                            else -> FrostedIslandSurface(
                                cornerRadius = 24.dp,
                                elevated = true,
                                modifier = Modifier
                                    .widthIn(max = if (isWideScreen) 480.dp else 400.dp)
                                    .fillMaxWidth()
                                    .height(if (activePopover == ActiveFrostPopover.ADD) addPopoverHeight else popoverHeight),
                            ) {
                                Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                                    // Compact popover close header
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                    ) {
                                        val title = when (activePopover) {
                                            ActiveFrostPopover.TOOL_PARAMS -> uiState.activeTool.label.uppercase()
                                            ActiveFrostPopover.ADD -> "CREATE & SKETCH"
                                            ActiveFrostPopover.TREE -> "OUTLINER (${uiState.objects.size})"
                                            ActiveFrostPopover.MODS -> "MODIFIERS & FEATURE STACK"
                                            ActiveFrostPopover.STYLE -> "MATCAPS & SHADING"
                                            ActiveFrostPopover.EXPORT -> "EXPORT / IMPORT"
                                            ActiveFrostPopover.SCENES -> "SCENES & TEMPLATES"
                                            ActiveFrostPopover.CLOUD -> "CLOUD SYNC"
                                            ActiveFrostPopover.GUIDE -> "STUDIO GUIDE"
                                            else -> ""
                                        }
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.inkSecondary,
                                            modifier = Modifier.padding(start = 4.dp),
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            if (!isWideScreen) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .size(30.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .clickable(enabled = uiState.canUndo, onClick = viewModel::undo)
                                                        .testTag("popover_undo_button"),
                                                ) {
                                                    Icon(
                                                        Icons.AutoMirrored.Rounded.Undo,
                                                        contentDescription = "Undo",
                                                        tint = if (uiState.canUndo) palette.inkPrimary else palette.inkMuted,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = palette.glassWell.copy(alpha = 0.85f),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .clickable { activePopover = ActiveFrostPopover.NONE }
                                                    .testTag("popover_close_button"),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                ) {
                                                    Icon(Icons.Rounded.Check, contentDescription = "Done", tint = palette.inkPrimary, modifier = Modifier.size(14.dp))
                                                    Text("Done", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                                }
                                            }
                                        }
                                    }

                                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                        when (activePopover) {
                                            ActiveFrostPopover.TOOL_PARAMS -> ToolsDeckContent(
                                                uiState = uiState,
                                                showToolGrid = false,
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
                                                onSelectBevelSnapStep = viewModel::setBevelSnapStepMm,
                                                onNudgeEdgeBevel = viewModel::nudgeEdgeBevel,
                                                onSelectMeasureMode = viewModel::setMeasureTargetMode,
                                                onClearMeasurements = viewModel::clearMeasurements,
                                                onRequestNumericInput = { req ->
                                                    val tool = uiState.activeTool
                                                    val axis = uiState.activeAxis
                                                    if (tool == CadTool.MOVE || tool == CadTool.ROTATE || tool == CadTool.SCALE) {
                                                        numericRequest = req.copy(onConfirm = { v -> viewModel.applyNumericTransform(axis, v) })
                                                    } else numericRequest = req
                                                },
                                                onRevolve = viewModel::revolveSelected,
                                                onLoft = viewModel::loftSelectedSketches,
                                                onSweep = viewModel::sweepSelected,
                                                onToggleSection = viewModel::toggleSectionView,
                                                onSelectSectionAxis = viewModel::setSectionAxis,
                                                onSectionOffsetChange = viewModel::setSectionOffsetMm,
                                                onApplySketchBoolean2D = viewModel::applySketchBoolean2D,
                                                onOpenModifiersTab = { activePopover = ActiveFrostPopover.MODS },
                                                onAddSketchConstraint = viewModel::addSketchConstraint,
                                                onRemoveSketchConstraint = viewModel::removeSketchConstraint,
                                                onClearSketchConstraints = viewModel::clearSketchConstraints,
                                                onSpawnNurbsPreset = viewModel::spawnNurbsSurface,
                                                onConvertSketchToNurbs = viewModel::convertSelectedSplineToNurbsSurface,
                                                onUpdateNurbs = viewModel::updateSelectedNurbs,
                                                onOpenSketchOffset = { showOffsetDialog = true },
                                                onSketchCornerFillet = {
                                                    numericRequest = NumericEditRequest("2D Corner Fillet", "mm", 2f) { rMm -> viewModel.filletSelectedSketchCorners(rMm) }
                                                },
                                                onAutoConstrainHV = viewModel::autoConstrainSelectedSketch,
                                                onOpenIsoHole = { showIsoHoleDialog = true },
                                                onCleanupSketch = viewModel::cleanupSelectedSketch,
                                            )
                                            ActiveFrostPopover.ADD -> AddDeckContent(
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
                                                onToggleInfiniteGrid = viewModel::toggleInfiniteGrid,
                                                onToggleOrthoViewLock = viewModel::toggleOrthoViewLock,
                                                onToggleGridSnap = viewModel::toggleGridSnap,
                                                onSelectSketchFilletRadius = viewModel::setSketchFilletRadiusMm,
                                                onSelectConstraintKind = viewModel::setActiveConstraintKind,
                                                onClearConstraintPick = viewModel::clearPendingConstraintPick,
                                            )
                                            ActiveFrostPopover.TREE -> OutlinerDeckContent(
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
                                                rowsPerPage = if (isWideScreen) 4 else 2,
                                                showInlineRename = isWideScreen,
                                            )
                                            ActiveFrostPopover.MODS -> ModifiersDeckContent(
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
                                                onUpdateFeatureStep = viewModel::updateFeatureStep,
                                                onToggleFeatureStepSuppressed = viewModel::toggleFeatureStepSuppressed,
                                                onRemoveFeatureStep = viewModel::removeFeatureStep,
                                                onMoveFeatureStep = viewModel::moveFeatureStep,
                                                initialTab = modTabTarget,
                                                initialModifier = modFocusTarget,
                                                focusNonce = modFocusNonce,
                                            )
                                            ActiveFrostPopover.STYLE -> StyleDeckContent(
                                                selectedPreset = uiState.matcapPreset,
                                                shadingMode = uiState.shadingMode,
                                                onSelectShadingMode = viewModel::setShadingMode,
                                                onSelectPreset = viewModel::setMatcapPreset,
                                            )
                                            ActiveFrostPopover.EXPORT,
                                            ActiveFrostPopover.SCENES,
                                            ActiveFrostPopover.CLOUD,
                                            ActiveFrostPopover.GUIDE -> StudioDeckContent(
                                                subTab = studioSubTab,
                                                onSelectSubTab = { studioSubTab = it },
                                                projectsViewModel = projectsViewModel,
                                                activeProjectId = activeProjectId,
                                                activeProjectName = uiState.projectName,
                                                triangleCount = totalTris,
                                                diagnostics = uiState.sceneDiagnostics,
                                                brepStatus = remember(uiState.objects, uiState.primarySelected) {
                                                    val primary = uiState.primarySelected
                                                    if (primary != null) {
                                                        BrepKernel.inspect(primary).summary
                                                    } else {
                                                        val byId = uiState.objects.associateBy { it.objId }
                                                        val visible = uiState.objects.filter { SceneHierarchy.isEffectivelyVisible(it, byId) }
                                                        val exactCount = visible.count { BrepKernel.buildSolid(it) != null }
                                                        val meshCount = visible.size - exactCount
                                                        if (visible.isEmpty()) "B-Rep ready · 0 solids"
                                                        else if (meshCount > 0) "B-Rep · $exactCount exact, $meshCount mesh"
                                                        else "B-Rep · $exactCount exact solids"
                                                    }
                                                },
                                                isCloudMode = isCloudMode,
                                                userLabel = userLabel,
                                                onSelectProject = { id ->
                                                    activePopover = ActiveFrostPopover.NONE
                                                    onSelectProject(id)
                                                },
                                                onSaveToDevice = startSaveToDevice,
                                                onShareFile = startShareFile,
                                                onJumpToTool = jumpToTool,
                                                onImportMesh = startImportMesh,
                                                syncStatus = uiState.syncStatus,
                                                onSaveNow = { viewModel.saveNow() },
                                                localSceneTransfer = if (!isCloudMode) {
                                                    LocalSceneTransfer(
                                                        name = uiState.projectName,
                                                        shadingMode = uiState.shadingMode,
                                                        matcapPreset = uiState.matcapPreset,
                                                        gridSnap = uiState.gridSnap,
                                                        orthographic = uiState.camera.orthographic,
                                                        objects = uiState.objects,
                                                    )
                                                } else null,
                                                onPendingCloudTransferChanged = onPendingCloudTransferChanged,
                                            )
                                            else -> Unit
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Dedicated Parametric Constraint Inspector Bottom Sheet
                    AnimatedVisibility(
                        visible = showConstraintSheet,
                        enter = fadeIn() + slideInVertically { it / 3 },
                        exit = fadeOut() + slideOutVertically { it / 3 },
                    ) {
                        ParametricConstraintInspectorSheet(
                            primaryObject = uiState.primarySelected,
                            allObjects = uiState.objects,
                            meshes = uiState.meshes,
                            onDismiss = { showConstraintSheet = false },
                            onApplyDimension = viewModel::applyConstraintInspectorDimension,
                            onTapEditDimension = { pill -> editingDimPill = pill },
                            onApplyConstraintKind = { kind ->
                                viewModel.setActiveConstraintKind(kind)
                                showConstraintSheet = false
                                activePopover = ActiveFrostPopover.ADD
                            },
                            onAutoConstrainHV = viewModel::autoConstrainSelectedSketch,
                            onUpdateNurbs = viewModel::updateNurbsById,
                            onConvertToNurbs = viewModel::convertSelectedSplineToNurbsSurface,
                            onRebuildAllLinks = viewModel::rebuildLinkedSolidsNow,
                        )
                    }

                    // Expandable Parametric Timeline Panel
                    if (!showConstraintSheet && activePopover == ActiveFrostPopover.NONE && !phoneDrawerExpanded) {
                        ParametricTimelinePanel(
                            entries = uiState.timelineEntries,
                            cursor = uiState.timelineCursor,
                            expanded = timelineExpanded,
                            canUndo = uiState.canUndo,
                            canRedo = uiState.canRedo,
                            onToggleExpanded = { timelineExpanded = !timelineExpanded },
                            onUndo = viewModel::undo,
                            onRedo = viewModel::redo,
                            onJumpToIndex = viewModel::jumpToTimelineIndex,
                            onRebuildAllLinks = viewModel::rebuildLinkedSolidsNow,
                            modifier = Modifier.align(
                                if (isWideScreen) Alignment.CenterHorizontally
                                else if (uiState.leftHandedPhone) Alignment.Start
                                else Alignment.End,
                            ),
                        )
                    }

                    // Phone-first thumb zone: contextual actions + 1-finger utility strip directly above bottom pill
                    if (!isWideScreen && activePopover == ActiveFrostPopover.NONE && !phoneDrawerExpanded && !showConstraintSheet && !timelineExpanded) {
                        FrostContextStrip(
                            uiState = uiState,
                            isParamsOpen = false,
                            onSelectTool = selectToolFromPill,
                            onToggleToolParams = { togglePopover(ActiveFrostPopover.TOOL_PARAMS) },
                            onTriggerBoolean = { op ->
                                viewModel.triggerBoolean(op)
                                activePopover = ActiveFrostPopover.NONE
                            },
                            onOpenMods = { togglePopover(ActiveFrostPopover.MODS) },
                            onToggleIsolate = viewModel::toggleIsolateSelection,
                            onDropToFloor = { viewModel.dropSelectedToFloor(false) },
                            onLoft = viewModel::loftSelectedSketches,
                            onToggleInfiniteGrid = viewModel::toggleInfiniteGrid,
                            onToggleOrthoViewLock = viewModel::toggleOrthoViewLock,
                            onCycleSnapPreset = viewModel::cycleSnapPreset,
                            onOpenSketchOffset = { showOffsetDialog = true },
                            onSketchCornerFillet = {
                                numericRequest = NumericEditRequest("2D Corner Fillet", "mm", 2f) { rMm -> viewModel.filletSelectedSketchCorners(rMm) }
                            },
                            onAutoConstrainHV = viewModel::autoConstrainSelectedSketch,
                            onOpenIsoHole = { showIsoHoleDialog = true },
                            onTrimSketches = viewModel::trimSelectedSketches,
                            onJumpToSourceSketch = { viewModel.selectLinkedSourceSketch() },
                            onJumpToLinkedSolid = { viewModel.selectFirstLinkedSolid() },
                            onOpenManufacturability = {
                                viewModel.refreshManufacturabilityReport()
                                showManufacturabilityDialog = true
                            },
                            onOpenConstraintInspector = {
                                activePopover = ActiveFrostPopover.NONE
                                phoneDrawerExpanded = false
                                showConstraintSheet = true
                            },
                            modifier = Modifier.align(
                                if (uiState.leftHandedPhone) Alignment.Start else Alignment.End
                            ),
                        )
                        FrostThumbUtilityStrip(
                            canUndo = uiState.canUndo,
                            canRedo = uiState.canRedo,
                            cameraNavMode = uiState.cameraNavMode,
                            multiSelectMode = uiState.multiSelectMode,
                            isAddOpen = activePopover == ActiveFrostPopover.ADD,
                            onUndo = viewModel::undo,
                            onRedo = viewModel::redo,
                            onCycleCameraNavMode = viewModel::cycleCameraNavMode,
                            onToggleAdd = { togglePopover(ActiveFrostPopover.ADD) },
                            onToggleMultiSelect = viewModel::toggleMultiSelectMode,
                            modifier = Modifier.align(
                                if (uiState.leftHandedPhone) Alignment.Start else Alignment.End
                            ),
                        )
                    }

                    // Hybrid Frosted-Glass Bottom Pill Toolbar
                    FrostBottomPillPanel(
                        uiState = uiState,
                        isWideScreen = isWideScreen,
                        isPhoneExpanded = phoneDrawerExpanded,
                        activePopover = activePopover,
                        onSetPhoneExpanded = { expanded ->
                            if (expanded) activePopover = ActiveFrostPopover.NONE
                            phoneDrawerExpanded = expanded
                        },
                        onSelectTool = selectToolFromPill,
                        onOpenPopover = togglePopover,
                        onToggleSection = toggleSectionWithControls,
                        onSpawnPrimitive = { kind ->
                            viewModel.spawnPrimitive(kind)
                            phoneDrawerExpanded = false
                            activePopover = ActiveFrostPopover.NONE
                        },
                        onTriggerBoolean = { op ->
                            viewModel.triggerBoolean(op)
                            phoneDrawerExpanded = false
                            activePopover = ActiveFrostPopover.NONE
                        },
                        onOpenModifier = openModifier,
                        onOpenFeatureStack = openFeatureStack,
                        onOpenSketch = openSketchMode,
                        onToggleIsolate = viewModel::toggleIsolateSelection,
                        onDropToFloor = { viewModel.dropSelectedToFloor(false) },
                        onDuplicate = viewModel::duplicateSelected,
                        onToggleSnap = viewModel::toggleGridSnap,
                        onToggleInfiniteGrid = viewModel::toggleInfiniteGrid,
                        onToggleOrthoViewLock = viewModel::toggleOrthoViewLock,
                        onFrameSelection = viewModel::frameSelection,
                        onImportMesh = startImportMesh,
                        onOpenExport = { openStudioTab(StudioSubTab.EXPORT, ActiveFrostPopover.EXPORT) },
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                    )
                }
            }
        }
    }

    if (uiState.showOnboarding) {
        OnboardingCoachDialog(onDismiss = viewModel::dismissOnboardingCoach)
    }

    if (showSyncStatusDialog) {
        SyncStatusDialog(
            syncStatus = uiState.syncStatus,
            isCloudMode = isCloudMode,
            onRetry = {
                showSyncStatusDialog = false
                viewModel.retrySync()
            },
            onOpenCloud = {
                showSyncStatusDialog = false
                openStudioTab(StudioSubTab.CLOUD, ActiveFrostPopover.CLOUD)
            },
            onDismiss = { showSyncStatusDialog = false },
        )
    }

    uiState.importPreview?.let { preview ->
        ImportPreviewDialog(
            preview = preview,
            onConfirm = viewModel::confirmImportPreview,
            onDismiss = viewModel::dismissImportPreview,
        )
    }

    completedExport?.let { artifact ->
        ExportCompletionSheet(
            completed = artifact,
            onOpen = { openCompletedExport(artifact) },
            onShare = { shareExportUri(artifact.uri, artifact.format) },
            onExportAnother = {
                completedExport = null
                openStudioTab(StudioSubTab.EXPORT, ActiveFrostPopover.EXPORT)
            },
            onDismiss = { completedExport = null },
        )
    }

    if (showRenameProject) {
        var nameInput by remember(uiState.projectName) { mutableStateOf(uiState.projectName) }
        AlertDialog(
            onDismissRequest = { showRenameProject = false },
            containerColor = palette.glassCard,
            title = { Text("Rename Scene", color = palette.inkPrimary) },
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
                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                    shape = RoundedCornerShape(10.dp),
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

    editingDimPill?.let { pill ->
        DimensionQuickEditDialog(
            pill = pill,
            onDismiss = { editingDimPill = null },
            onApply = { value, lockConstraint ->
                viewModel.applyLiveSketchDimension(
                    edgeIndex = pill.edgeIndex,
                    value = value,
                    kind = pill.kind,
                    lockConstraint = lockConstraint,
                )
            },
        )
    }

    if (showOffsetDialog) {
        SketchOffsetDialog(
            onDismiss = { showOffsetDialog = false },
            onApplyOffset = { offsetMm, keepOriginal ->
                viewModel.offsetSelectedSketch(offsetMm, keepOriginal)
            },
        )
    }

    if (showIsoHoleDialog) {
        IsoHolePickerDialog(
            onDismiss = { showIsoHoleDialog = false },
            onSelectPreset = { preset ->
                viewModel.spawnIsoFastenerHole(preset)
            },
        )
    }

    if (showManufacturabilityDialog) {
        val mfgReport = uiState.manufacturabilityReport
            ?: com.example.cad.ManufacturabilityEngine.analyzeSelectionOrScene(
                uiState.objects,
                uiState.meshes,
                uiState.selectedIds,
                processMode = uiState.mfgProcessMode,
            )
        val primary = uiState.primarySelected
        val srcNames = if (primary != null) {
            com.example.cad.ParametricSketchLinkEngine.sourceSketchNamesOf(primary, uiState.objects)
        } else emptyList()
        val isLinked = primary != null && com.example.cad.ParametricSketchLinkEngine.isLinkedSolid(primary)
        if (mfgReport != null) {
            ManufacturabilitySheetDialog(
                report = mfgReport,
                sourceSketchNames = srcNames,
                onDismiss = { showManufacturabilityDialog = false },
                onJumpToSourceSketch = if (isLinked) {
                    { viewModel.selectLinkedSourceSketch() }
                } else null,
                onUnlinkSolid = if (isLinked) {
                    { viewModel.unlinkSelectedSolid() }
                } else null,
                onRebuildAllLinks = { viewModel.rebuildLinkedSolidsNow() },
            )
        } else {
            showManufacturabilityDialog = false
        }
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
