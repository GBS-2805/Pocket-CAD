package com.example.viewmodel

import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cad.BooleanOperation
import com.example.cad.CadCamera
import com.example.cad.CadGizmoMath
import com.example.cad.CadKernelMath
import com.example.cad.CadMeasurement
import com.example.cad.CadMesh
import com.example.cad.CadUnits
import com.example.cad.CameraPreset
import com.example.cad.CsgSolver
import com.example.cad.EdgeBevelHandle
import com.example.cad.ExportFormat
import com.example.cad.GeometryKernel
import com.example.cad.GizmoHandle
import com.example.cad.HybridManifoldGeometryKernel
import com.example.cad.IndustrialModifiers
import com.example.cad.InfiniteGridMath
import com.example.cad.InterchangeExporters
import com.example.cad.IsoHolePreset
import com.example.cad.KernelLimitException
import com.example.cad.KernelMeshDiagnostics
import com.example.cad.KernelOpOutcome
import com.example.cad.KotlinDeterministicKernel
import com.example.cad.LiveDimensionKind
import com.example.cad.MeasurePick
import com.example.cad.MeasureReadout
import com.example.cad.MeasureTargetMode
import com.example.cad.MeshBuilder
import com.example.cad.MeshExporter
import com.example.cad.MeshImporter
import com.example.cad.NurbsEngine
import com.example.cad.NurbsPreset
import com.example.cad.NurbsSurfaceSpec
import com.example.cad.ParametricFeatureEvaluator
import com.example.cad.PolyBool2D
import com.example.cad.SceneHierarchy
import com.example.cad.SectionAxis
import com.example.cad.SectionCutResult
import com.example.cad.SectionCutter
import com.example.cad.ConstraintPickRef
import com.example.cad.ManufacturabilityEngine
import com.example.cad.ManufacturabilityReport
import com.example.cad.MfgProcessMode
import com.example.cad.ParametricSketchLinkEngine
import com.example.cad.ParametricTimeline
import com.example.cad.ParametricTimelineEntry
import com.example.cad.TimelineRegenStatus
import com.example.cad.SketchConstraintSolver
import com.example.cad.SketchCurveEngine
import com.example.cad.SketchGeometricConstraints
import com.example.cad.SketchGridTools
import com.example.cad.SketchProEngine
import com.example.cad.LiveDimensionPill
import com.example.cad.SnapIndicator
import com.example.cad.SnapKind
import com.example.cad.StepExporter
import com.example.cad.SurfacingBuilders
import com.example.cad.Vec2
import com.example.cad.Vec3
import com.example.cad.WebViewManifoldKernel
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.CadProject
import com.example.data.CadProjectRepository
import com.example.data.CadProjectStore
import com.example.data.CloudSyncConflict
import com.example.data.FeatureOpKind
import com.example.data.ImportPreview
import com.example.data.LocalCadDraft
import com.example.data.LocalCadProjectStore
import com.example.data.LocalDraftStore
import com.example.data.MatcapPreset
import com.example.data.OnboardingPreferences
import com.example.data.ParametricFeatureSpec
import com.example.data.ShadingMode
import com.example.data.SharedPrefsOnboardingPreferences
import com.example.data.SketchConstraint
import com.example.data.SketchConstraintKind
import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

enum class CadTool(val label: String, val shortHint: String) {
    SELECT("Select", "Tap geometry to select, double-tap face to snap plane"),
    MOVE("Move", "Drag axis or enter X/Y/Z offset"),
    ROTATE("Rotate", "Drag to rotate around active axis"),
    SCALE("Scale", "Drag to scale along active axis"),
    SKETCH_RECT("Rect", "Drag corner-to-corner on 2D grid"),
    SKETCH_CIRCLE("Circle", "Drag radius on 2D grid"),
    SKETCH_POLYLINE("Line", "Tap points on 2D grid, tap Finish"),
    SKETCH_ARC("Arc", "Tap 3 points (Start -> Mid -> End) on 2D grid"),
    SKETCH_SPLINE("Spline", "Tap control points for smooth spline"),
    SKETCH_DIM("Dim", "Tap any sketch edge or corner to edit mm / °"),
    SKETCH_TRIM("Trim", "Tap overhanging segment on 2D grid to trim"),
    SKETCH_EXTEND("Extend", "Tap segment end to extend to boundary or grid"),
    SKETCH_FILLET("2D Fillet", "Tap any sketch corner to round with radius R"),
    SKETCH_CONSTRAINT("Constrain", "Tap 2 sketch edges or profiles to apply ∥ ⊥ ◎ ="),
    SKETCH_TEXT("Text", "Stamp 2D vector text onto active plane"),
    EXTRUDE("Extrude", "Push/pull sketch or solid height"),
    REVOLVE("Revolve", "Lathe closed profile around Y or X axis"),
    LOFT("Loft", "Skin selected cross-sections into smooth solid"),
    SWEEP("Sweep", "Sweep cross-section along 3D Bishop-framed rail"),
    NURBS("NURBS", "Sculpt rational B-spline surface with weights & degree"),
    FILLET("Fillet", "Round edges with G1 circular blend"),
    CHAMFER("Chamfer", "Bevel edges with crisp G0 facet"),
    SECTION("Section", "Slice solids with live 45° hatched plane"),
    MEASURE("Measure", "Tap vertices or faces for distance, angle & wall thickness");

    val isSketchTool: Boolean
        get() = this == SKETCH_RECT ||
            this == SKETCH_CIRCLE ||
            this == SKETCH_POLYLINE ||
            this == SKETCH_ARC ||
            this == SKETCH_SPLINE ||
            this == SKETCH_DIM ||
            this == SKETCH_TRIM ||
            this == SKETCH_EXTEND ||
            this == SKETCH_FILLET ||
            this == SKETCH_CONSTRAINT

    val isCurveTapTool: Boolean
        get() = this == SKETCH_POLYLINE || this == SKETCH_ARC || this == SKETCH_SPLINE

    val isSketchEditTool: Boolean
        get() = this == SKETCH_DIM ||
            this == SKETCH_TRIM ||
            this == SKETCH_EXTEND ||
            this == SKETCH_FILLET ||
            this == SKETCH_CONSTRAINT
}

enum class TransformAxis(val label: String) {
    ALL("Free"),
    X("X"),
    Y("Y"),
    Z("Z"),
}

enum class CameraNavMode(val label: String) {
    ORBIT("Orbit"),
    PAN("Pan"),
    ZOOM("Zoom"),
}

enum class CloudSyncStatus(val label: String) {
    LOADING("Loading"),
    SYNCED("Synced"),
    LOCAL_SAVED("Local Saved"),
    DIRTY("Pending"),
    SAVING("Saving"),
    ERROR("Sync Error"),
}

data class CadEditorUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val projectName: String = "Untitled Scene",
    val objects: List<CadObjectDescriptor> = emptyList(),
    val meshes: Map<String, CadMesh> = emptyMap(),
    val selectedIds: List<String> = emptyList(),
    val activeTool: CadTool = CadTool.SELECT,
    val activeAxis: TransformAxis = TransformAxis.Y,
    val activeGizmoHandle: GizmoHandle = GizmoHandle.NONE,
    val gizmoDeltaLabel: String? = null,
    val moveSnapMm: Float = 2.5f,
    val rotateSnapDeg: Float = 15f,
    val scaleSnapStep: Float = 0.25f,
    val bevelSnapStepMm: Float = 0.5f,
    val isDraggingEdgeBevel: Boolean = false,
    val sketchPlane: SketchPlane = SketchPlane.XZ,
    val customSketchPlaneFrame: SketchPlaneFrame? = null,
    val draftSketchPoints: List<Vec3> = emptyList(),
    val draftCurveControlPoints: List<Vec3> = emptyList(),
    val selectedSketchEdgeIndex: Int = 0,
    val sketchFilletRadiusMm: Float = 2.0f,
    val activeConstraintKind: SketchConstraintKind = SketchConstraintKind.PARALLEL,
    val pendingConstraintPick: ConstraintPickRef? = null,
    val manufacturabilityReport: ManufacturabilityReport? = null,
    val lastRebuiltLinkedCount: Int = 0,
    val showOverhangHeatmap: Boolean = false,
    val mfgProcessMode: MfgProcessMode = MfgProcessMode.FDM,
    val timelineEntries: List<ParametricTimelineEntry> = emptyList(),
    val timelineCursor: Int = -1,
    val shadingMode: ShadingMode = ShadingMode.MATCAP,
    val matcapPreset: MatcapPreset = MatcapPreset.TITANIUM,
    val gridSnap: Boolean = true,
    val showInfiniteGrid: Boolean = true,
    val vertexSnap: Boolean = true,
    val axisSnapEnabled: Boolean = true,
    val snapIndicator: SnapIndicator? = null,
    val camera: CadCamera = CadCamera(),
    val orthoViewLocked: Boolean = false,
    val cameraNavMode: CameraNavMode = CameraNavMode.ORBIT,
    val leftHandedPhone: Boolean = false,
    val multiSelectMode: Boolean = false,
    val pendingBooleanOp: BooleanOperation? = null,
    val isBooleanRunning: Boolean = false,
    val measureTargetMode: MeasureTargetMode = MeasureTargetMode.AUTO,
    val measurePicks: List<MeasurePick> = emptyList(),
    val measureReadout: MeasureReadout? = null,
    val sectionEnabled: Boolean = false,
    val sectionAxis: SectionAxis = SectionAxis.Y,
    val sectionOffsetUnits: Float = 0.8f,
    val sectionResult: SectionCutResult? = null,
    val sceneDiagnostics: KernelMeshDiagnostics = KernelMeshDiagnostics(0, 0f, 0f, false, Vec3.ZERO, Vec3.ZERO),
    val sketchTextDraft: String = "FORMIA",
    val sketchTextSizeMm: Float = 16f,
    val showOnboarding: Boolean = false,
    val importPreview: ImportPreview? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val syncStatus: CloudSyncStatus = CloudSyncStatus.LOADING,
    val cloudConflict: CloudSyncConflict? = null,
    val stylusActive: Boolean = false,
    val stylusPressure: Float = 1.0f,
    val isIsolated: Boolean = false,
    val toastMessage: String? = null,
) {
    val primarySelected: CadObjectDescriptor?
        get() = selectedIds.lastOrNull()?.let { id -> objects.firstOrNull { it.objId == id } }

    val selectedCount: Int
        get() = selectedIds.size

    val selectedSolidIds: List<String>
        get() = selectedIds.filter { id ->
            objects.any { it.objId == id } && (meshes[id]?.triangles?.isNotEmpty() == true)
        }

    val selectedSketchIds: List<String>
        get() = selectedIds.filter { id ->
            objects.firstOrNull { it.objId == id }?.kind?.isSketchKind == true
        }

    val activeSketchFrame: SketchPlaneFrame
        get() = customSketchPlaneFrame ?: SketchPlaneFrame.fromSketchPlane(sketchPlane)

    val hasUnsavedChanges: Boolean
        get() = syncStatus == CloudSyncStatus.DIRTY ||
            syncStatus == CloudSyncStatus.SAVING ||
            syncStatus == CloudSyncStatus.ERROR
}

@OptIn(ExperimentalCoroutinesApi::class)
class CadEditorViewModel(
    private val repository: CadProjectStore,
    private val currentUserId: String,
    private val projectId: String,
    localDraftStore: LocalDraftStore? = null,
    onboardingPreferences: OnboardingPreferences? = null,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val isCloudBacked: Boolean = currentUserId != LocalCadProjectStore.LOCAL_USER_ID

    private val _uiState = MutableStateFlow(CadEditorUiState())
    val uiState: StateFlow<CadEditorUiState> = _uiState.asStateFlow()

    private var activeDraftStore: LocalDraftStore? = localDraftStore
    private var activeOnboardingPrefs: OnboardingPreferences? = onboardingPreferences
    private var onboardingAutoCheckDone = false
    private val undoStack = ArrayDeque<List<CadObjectDescriptor>>()
    private val redoStack = ArrayDeque<List<CadObjectDescriptor>>()
    private var preIsolateVisibility: Map<String, Boolean>? = null
    private var autoSaveJob: Job? = null
    private var remoteReloadJob: Job? = null
    private val saveMutex = Mutex()
    private val draftIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var pendingResave = false
    private var isDirty = false
    private var isSaving = false
    private var lastSyncedRevision = ""
    private var lastCloudChunkCount = 0
    private var lastNotifiedRemoteRevision = ""
    private var initialized = false
    private var dragStartObject: CadObjectDescriptor? = null
    private var dragStartMeshCenter: Vec3 = Vec3.ZERO
    private var dragStartAnchors: List<Vec3> = emptyList()
    private var dragTargetVertices: List<Vec3> = emptyList()
    private var dragGroupDescendantsStart: Map<String, CadObjectDescriptor> = emptyMap()
    private var bevelDragStartObj: CadObjectDescriptor? = null
    private var lastTapPos: Offset? = null
    private var lastTapTimeMs: Long = 0L
    private var manifoldKernel: HybridManifoldGeometryKernel? = null
    private var geometryKernel: GeometryKernel = KotlinDeterministicKernel
    private val _activeEngineName = MutableStateFlow(geometryKernel.engineName)
    val activeEngineName: StateFlow<String> = _activeEngineName.asStateFlow()

    init {
        startLiveCloudSync()
    }

    fun attachContextForKernel(context: android.content.Context) {
        val appContext = context.applicationContext
        if (activeDraftStore == null) {
            activeDraftStore = LocalDraftStore(appContext)
        }
        if (activeOnboardingPrefs == null) {
            activeOnboardingPrefs = SharedPrefsOnboardingPreferences(appContext)
        }
        if (manifoldKernel == null) {
            val kernel = WebViewManifoldKernel.create(appContext) { syncActiveEngineName() }
            manifoldKernel = kernel
            geometryKernel = kernel
            kernel.prewarm()
        }
        syncActiveEngineName()
        maybeAutoShowOnboarding()
    }

    private fun syncActiveEngineName() {
        _activeEngineName.value = geometryKernel.engineName
    }

    fun showOnboardingCoach(show: Boolean) {
        if (!show) {
            activeOnboardingPrefs?.markOnboardingSeen()
        }
        _uiState.update { it.copy(showOnboarding = show) }
    }

    fun dismissOnboardingCoach() {
        activeOnboardingPrefs?.markOnboardingSeen()
        _uiState.update { it.copy(showOnboarding = false) }
    }

    private fun maybeAutoShowOnboarding() {
        if (!initialized || onboardingAutoCheckDone) return
        val prefs = activeOnboardingPrefs ?: return
        onboardingAutoCheckDone = true
        if (!prefs.hasSeenOnboarding()) {
            // Mark the guide as seen only when the user finishes or skips it.
            _uiState.update { it.copy(showOnboarding = true) }
        }
    }

    private fun computeSectionIfActive(
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
        enabled: Boolean,
        axis: SectionAxis,
        offsetUnits: Float,
    ): SectionCutResult? = if (enabled) {
        SectionCutter.slice(objects, meshes, axis, offsetUnits)
    } else {
        null
    }

    private fun buildDraftSnapshot(unsynced: Boolean, state: CadEditorUiState = _uiState.value): LocalCadDraft =
        LocalCadDraft(
            userId = currentUserId,
            projectId = projectId,
            name = state.projectName,
            shadingMode = state.shadingMode,
            matcapPreset = state.matcapPreset,
            gridSnap = state.gridSnap,
            orthographic = state.camera.orthographic,
            baseCloudRevision = lastSyncedRevision,
            hasUnsyncedChanges = unsynced,
            savedAtMs = System.currentTimeMillis(),
            objects = state.objects,
        )

    private fun persistLocalDraftAsync(unsynced: Boolean) {
        if (!initialized) return
        val store = activeDraftStore ?: return
        val snapshot = buildDraftSnapshot(unsynced)
        draftIoScope.launch {
            store.saveDraft(snapshot).onFailure { err -> onLocalDraftWriteFailed(err) }
        }
    }

    private fun persistLocalDraftSync(unsynced: Boolean) {
        if (!initialized) return
        val store = activeDraftStore ?: return
        store.saveDraft(buildDraftSnapshot(unsynced)).onFailure { err ->
            runCatching { Log.w(TAG, "Failed writing local draft on exit for $projectId", err) }
        }
    }

    private fun onLocalDraftWriteFailed(err: Throwable) {
        val detail = err.localizedMessage?.takeIf { it.isNotBlank() }
        _uiState.update {
            it.copy(
                syncStatus = CloudSyncStatus.ERROR,
                toastMessage = if (detail != null) {
                    "Local draft save failed: $detail"
                } else {
                    "Local draft save failed"
                },
            )
        }
    }

    private fun startLiveCloudSync() {
        viewModelScope.launch {
            repository.observeProject(currentUserId, projectId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Cloud observer error for $projectId", rootError)
                    if (!initialized) {
                        val localDraft = activeDraftStore?.loadDraft(currentUserId, projectId)
                        if (localDraft != null) {
                            val meshes = rebuildAllMeshes(localDraft.objects)
                            val diagnostics = CadKernelMath.inspectScene(localDraft.objects, meshes)
                            initialized = true
                            isDirty = true
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    loadError = null,
                                    projectName = localDraft.name,
                                    objects = localDraft.objects,
                                    meshes = meshes,
                                    sceneDiagnostics = diagnostics,
                                    selectedIds = localDraft.objects.firstOrNull()?.let { f -> listOf(f.objId) } ?: emptyList(),
                                    shadingMode = localDraft.shadingMode,
                                    matcapPreset = localDraft.matcapPreset,
                                    gridSnap = localDraft.gridSnap,
                                    camera = it.camera.copy(orthographic = localDraft.orthographic),
                                    syncStatus = CloudSyncStatus.ERROR,
                                    toastMessage = "Loaded offline local draft — tap Sync Error to retry",
                                )
                            }
                            maybeAutoShowOnboarding()
                            return@catch
                        }
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                loadError = rootError.localizedMessage ?: "Failed to load CAD scene",
                                syncStatus = CloudSyncStatus.ERROR,
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                syncStatus = CloudSyncStatus.ERROR,
                                toastMessage = rootError.localizedMessage ?: "Cloud sync interrupted",
                            )
                        }
                    }
                }
                .collect { project ->
                    if (project == null) {
                        if (!initialized) {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    loadError = if (isCloudBacked) {
                                        "Project could not be found in your cloud workspace."
                                    } else {
                                        "Local CAD scene could not be found."
                                    },
                                    syncStatus = CloudSyncStatus.ERROR,
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    syncStatus = CloudSyncStatus.ERROR,
                                    toastMessage = "Project missing from cloud — local edits retained",
                                )
                            }
                        }
                        return@collect
                    }

                    if (!initialized) {
                        val localDraft = activeDraftStore?.loadDraft(currentUserId, projectId)
                        lastSyncedRevision = project.sceneRevision
                        lastCloudChunkCount = project.chunkCount

                        if (localDraft != null && localDraft.hasUnsyncedChanges) {
                            val meshes = rebuildAllMeshes(localDraft.objects)
                            val diagnostics = CadKernelMath.inspectScene(localDraft.objects, meshes)
                            initialized = true
                            isDirty = true
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    loadError = null,
                                    projectName = localDraft.name,
                                    objects = localDraft.objects,
                                    meshes = meshes,
                                    sceneDiagnostics = diagnostics,
                                    selectedIds = localDraft.objects.firstOrNull()?.let { f -> listOf(f.objId) } ?: emptyList(),
                                    shadingMode = localDraft.shadingMode,
                                    matcapPreset = localDraft.matcapPreset,
                                    gridSnap = localDraft.gridSnap,
                                    camera = it.camera.copy(orthographic = localDraft.orthographic),
                                    syncStatus = CloudSyncStatus.DIRTY,
                                    toastMessage = "Recovered unsaved local draft",
                                )
                            }
                            scheduleAutoSave(delayMs = 250L)
                            maybeAutoShowOnboarding()
                            return@collect
                        }

                        val objsResult = repository.loadProjectObjects(currentUserId, project)
                        objsResult.onSuccess { objs ->
                            val meshes = rebuildAllMeshes(objs)
                            val diagnostics = CadKernelMath.inspectScene(objs, meshes)
                            initialized = true
                            isDirty = false
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    loadError = null,
                                    projectName = project.name,
                                    objects = objs,
                                    meshes = meshes,
                                    sceneDiagnostics = diagnostics,
                                    selectedIds = objs.firstOrNull()?.let { first -> listOf(first.objId) } ?: emptyList(),
                                    shadingMode = project.parsedShadingMode(),
                                    matcapPreset = project.parsedMatcapPreset(),
                                    gridSnap = project.gridSnap,
                                    camera = it.camera.copy(orthographic = project.orthographic),
                                    syncStatus = if (isCloudBacked) CloudSyncStatus.SYNCED else CloudSyncStatus.LOCAL_SAVED,
                                )
                            }
                            persistLocalDraftAsync(unsynced = false)
                            maybeAutoShowOnboarding()
                        }.onFailure { err ->
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    loadError = err.localizedMessage ?: "Failed to load CAD scene geometry",
                                    syncStatus = CloudSyncStatus.ERROR,
                                )
                            }
                        }
                        return@collect
                    }

                    // Live remote update handling after initial load
                    val remoteRev = project.sceneRevision
                    val cur = _uiState.value
                    val isEchoOfOurSave = remoteRev.isNotBlank() && remoteRev == lastSyncedRevision
                    val metadataMatches = project.name == cur.projectName &&
                        project.parsedShadingMode() == cur.shadingMode &&
                        project.parsedMatcapPreset() == cur.matcapPreset &&
                        project.gridSnap == cur.gridSnap &&
                        project.orthographic == cur.camera.orthographic
                    if (isEchoOfOurSave || (remoteRev.isBlank() && metadataMatches)) {
                        return@collect
                    }

                    if (isDirty || isSaving || saveMutex.isLocked) {
                        if (remoteRev.isNotBlank() && remoteRev != lastNotifiedRemoteRevision) {
                            lastNotifiedRemoteRevision = remoteRev
                            launchCloudConflictInspection(project, remoteRev)
                        }
                        return@collect
                    }

                    remoteReloadJob?.cancel()
                    remoteReloadJob = viewModelScope.launch {
                        val remoteObjs = repository.loadProjectObjects(currentUserId, project).getOrNull()
                            ?: return@launch
                        if (isDirty || isSaving || saveMutex.isLocked) return@launch
                        val latestState = _uiState.value
                        val newMeshes = rebuildChangedMeshes(latestState.objects, latestState.meshes, remoteObjs)
                        val diagnostics = CadKernelMath.inspectScene(remoteObjs, newMeshes)
                        lastSyncedRevision = remoteRev
                        lastCloudChunkCount = project.chunkCount
                        val validIds = remoteObjs.mapTo(HashSet(remoteObjs.size)) { it.objId }
                        _uiState.update {
                            it.copy(
                                projectName = project.name,
                                objects = remoteObjs,
                                meshes = newMeshes,
                                sceneDiagnostics = diagnostics,
                                sectionResult = computeSectionIfActive(
                                    remoteObjs,
                                    newMeshes,
                                    it.sectionEnabled,
                                    it.sectionAxis,
                                    it.sectionOffsetUnits,
                                ),
                                selectedIds = it.selectedIds.filter { id -> id in validIds },
                                shadingMode = project.parsedShadingMode(),
                                matcapPreset = project.parsedMatcapPreset(),
                                gridSnap = project.gridSnap,
                                camera = it.camera.copy(orthographic = project.orthographic),
                                syncStatus = if (isCloudBacked) CloudSyncStatus.SYNCED else CloudSyncStatus.LOCAL_SAVED,
                                toastMessage = if (isCloudBacked) "Synced latest cloud changes" else it.toastMessage,
                            )
                        }
                        persistLocalDraftAsync(unsynced = false)
                    }
                }
        }
    }

    private fun rebuildAllMeshes(objects: List<CadObjectDescriptor>): Map<String, CadMesh> {
        val result = LinkedHashMap<String, CadMesh>(objects.size)
        for (obj in objects) {
            result[obj.objId] = MeshBuilder.buildMesh(obj)
        }
        return result
    }

    /**
     * Reuses existing [CadMesh] object references for unmodified objects so the OpenGL ES
     * renderer keeps GPU/FloatBuffer caches hot during interactive drags and edits.
     */
    private fun rebuildChangedMeshes(
        prevObjects: List<CadObjectDescriptor>,
        prevMeshes: Map<String, CadMesh>,
        nextObjects: List<CadObjectDescriptor>,
    ): Map<String, CadMesh> {
        val prevById = prevObjects.associateBy { it.objId }
        val result = LinkedHashMap<String, CadMesh>(nextObjects.size)
        for (obj in nextObjects) {
            val prevObj = prevById[obj.objId]
            val prevMesh = prevMeshes[obj.objId]
            if (prevObj != null && prevMesh != null && hasSameGeometry(prevObj, obj)) {
                result[obj.objId] = prevMesh
            } else {
                result[obj.objId] = MeshBuilder.buildMesh(obj)
            }
        }
        return result
    }

    private fun hasSameGeometry(a: CadObjectDescriptor, b: CadObjectDescriptor): Boolean =
        a.kind == b.kind &&
            a.posX == b.posX &&
            a.posY == b.posY &&
            a.posZ == b.posZ &&
            a.rotX == b.rotX &&
            a.rotY == b.rotY &&
            a.rotZ == b.rotZ &&
            a.scaleX == b.scaleX &&
            a.scaleY == b.scaleY &&
            a.scaleZ == b.scaleZ &&
            a.width == b.width &&
            a.height == b.height &&
            a.depth == b.depth &&
            a.radius == b.radius &&
            a.extrudeHeight == b.extrudeHeight &&
            a.filletRadius == b.filletRadius &&
            a.chamferAmount == b.chamferAmount &&
            a.revolveAngleDeg == b.revolveAngleDeg &&
            a.revolveAxis == b.revolveAxis &&
            a.sketchText == b.sketchText &&
            a.textSizeMm == b.textSizeMm &&
            a.sketchPlane == b.sketchPlane &&
            a.customPlaneFrame == b.customPlaneFrame &&
            a.sketchPoints == b.sketchPoints &&
            a.surfacingData == b.surfacingData &&
            a.holeLoops == b.holeLoops &&
            a.bakedVertices == b.bakedVertices &&
            a.bakedIndices == b.bakedIndices &&
            a.sketchConstraints == b.sketchConstraints &&
            a.parametricSpec == b.parametricSpec

    private fun pushUndoSnapshot(previousObjects: List<CadObjectDescriptor>) {
        if (undoStack.size >= 60) {
            undoStack.removeFirst()
        }
        undoStack.addLast(previousObjects)
        redoStack.clear()
    }

    private fun commitObjectsChange(
        newObjects: List<CadObjectDescriptor>,
        newSelectedIds: List<String> = _uiState.value.selectedIds,
        recordUndo: Boolean = true,
        toast: String? = null,
        liveInteractive: Boolean = false,
    ): Boolean {
        if (newObjects.size > CadProjectRepository.MAX_SCENE_OBJECTS) {
            _uiState.update {
                it.copy(toastMessage = "Scene limit reached (${CadProjectRepository.MAX_SCENE_OBJECTS} objects)")
            }
            return false
        }
        val currentState = _uiState.value
        val prev = currentState.objects
        if (recordUndo) {
            pushUndoSnapshot(prev)
        }
        val validIds = newObjects.mapTo(HashSet(newObjects.size)) { it.objId }
        val cleanedSelection = newSelectedIds.filter { it in validIds }
        val linkResult = ParametricSketchLinkEngine.propagateSketchLinks(prev, newObjects)
        val propagatedObjects = linkResult.updatedObjects
        val rebuiltCount = linkResult.rebuiltSolidIds.size
        val newMeshes = rebuildChangedMeshes(prev, currentState.meshes, propagatedObjects)
        val diagnostics = if (liveInteractive) {
            currentState.sceneDiagnostics
        } else {
            CadKernelMath.inspectScene(propagatedObjects, newMeshes)
        }
        val mfgReport = if (liveInteractive) {
            currentState.manufacturabilityReport
        } else {
            ManufacturabilityEngine.analyzeSelectionOrScene(
                propagatedObjects,
                newMeshes,
                cleanedSelection,
                processMode = currentState.mfgProcessMode,
            )
        }
        val enrichedToast = when {
            rebuiltCount > 0 && toast != null ->
                "$toast · Updated $rebuiltCount linked solid${if (rebuiltCount == 1) "" else "s"}"
            rebuiltCount > 0 ->
                "Updated $rebuiltCount linked solid${if (rebuiltCount == 1) "" else "s"}"
            else -> toast
        }
        val (nextTimeline, nextCursor) = if (liveInteractive || !recordUndo) {
            currentState.timelineEntries to currentState.timelineCursor
        } else {
            val tlLabel = (toast ?: "Scene edit").take(38)
            val tlDetail = buildString {
                if (rebuiltCount > 0) append("Rebuilt $rebuiltCount solid${if (rebuiltCount == 1) "" else "s"}")
                if (mfgReport != null) {
                    if (isNotEmpty()) append(" · ")
                    append(mfgReport.shortBadge)
                }
            }
            ParametricTimeline.append(
                entries = currentState.timelineEntries,
                cursor = currentState.timelineCursor,
                label = tlLabel,
                detail = tlDetail,
                regenStatus = ParametricTimeline.statusFrom(rebuiltCount, mfgReport),
                rebuiltSolidCount = rebuiltCount,
                snapshotObjects = propagatedObjects,
                snapshotSelectedIds = cleanedSelection,
            )
        }
        isDirty = true

        _uiState.update {
            it.copy(
                objects = propagatedObjects,
                meshes = newMeshes,
                selectedIds = cleanedSelection,
                sceneDiagnostics = diagnostics,
                manufacturabilityReport = mfgReport,
                lastRebuiltLinkedCount = rebuiltCount,
                timelineEntries = nextTimeline,
                timelineCursor = nextCursor,
                sectionResult = if (liveInteractive) {
                    it.sectionResult
                } else {
                    computeSectionIfActive(
                        propagatedObjects,
                        newMeshes,
                        it.sectionEnabled,
                        it.sectionAxis,
                        it.sectionOffsetUnits,
                    )
                },
                measurePicks = emptyList(),
                measureReadout = null,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                syncStatus = CloudSyncStatus.DIRTY,
                toastMessage = enrichedToast ?: it.toastMessage,
            )
        }
        if (!liveInteractive) {
            persistLocalDraftAsync(unsynced = true)
            scheduleAutoSave()
        }
        return true
    }

    private fun commitAsyncSceneEdit(
        expectedSources: List<CadObjectDescriptor>,
        expectedSelectedIds: List<String>,
        operationLabel: String,
        newSelectedIds: (CadEditorUiState) -> List<String>,
        buildNewObjects: (List<CadObjectDescriptor>) -> List<CadObjectDescriptor>,
        toast: String,
    ): Boolean {
        val latest = _uiState.value
        val latestById = latest.objects.associateBy { it.objId }
        val sourcesUnchanged = expectedSources.isNotEmpty() &&
            expectedSources.all { expected -> latestById[expected.objId] === expected }
        if (!sourcesUnchanged) {
            showMessage("Scene changed while $operationLabel was running — kept newer edits")
            return false
        }
        return commitObjectsChange(
            newObjects = buildNewObjects(latest.objects),
            newSelectedIds = if (latest.selectedIds == expectedSelectedIds) {
                newSelectedIds(latest)
            } else {
                latest.selectedIds
            },
            toast = toast,
        )
    }

    fun finalizeInteractiveDiagnostics() {
        val state = _uiState.value
        val diagnostics = CadKernelMath.inspectScene(state.objects, state.meshes)
        val mfgReport = ManufacturabilityEngine.analyzeSelectionOrScene(
            state.objects,
            state.meshes,
            state.selectedIds,
            processMode = state.mfgProcessMode,
        )
        val sec = computeSectionIfActive(
            state.objects,
            state.meshes,
            state.sectionEnabled,
            state.sectionAxis,
            state.sectionOffsetUnits,
        )
        _uiState.update {
            it.copy(
                sceneDiagnostics = diagnostics,
                manufacturabilityReport = mfgReport,
                sectionResult = sec,
            )
        }
        if (isDirty) {
            persistLocalDraftAsync(unsynced = true)
            scheduleAutoSave()
        }
    }

    private fun scheduleAutoSave(delayMs: Long = 1100L) {
        if (!initialized) return
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(delayMs)
            saveNow()
        }
    }

    fun retrySync() = saveNow(showToast = true)

    fun saveNow(showToast: Boolean = false) {
        if (!initialized) return
        autoSaveJob?.cancel()
        pendingResave = true
        persistLocalDraftAsync(unsynced = true)
        _uiState.update { it.copy(syncStatus = CloudSyncStatus.SAVING) }

        viewModelScope.launch {
            saveMutex.withLock {
                while (pendingResave) {
                    pendingResave = false
                    isSaving = true
                    val snap = _uiState.value
                    val result = repository.saveProjectScene(
                        userId = currentUserId,
                        projectId = projectId,
                        name = snap.projectName,
                        shadingMode = snap.shadingMode,
                        matcapPreset = snap.matcapPreset,
                        gridSnap = snap.gridSnap,
                        orthographic = snap.camera.orthographic,
                        objects = snap.objects,
                        previousChunkCount = lastCloudChunkCount,
                    )
                    isSaving = false

                    if (result.isSuccess) {
                        val (savedRevision, savedChunks) = result.getOrThrow()
                        lastSyncedRevision = savedRevision
                        lastCloudChunkCount = savedChunks
                        val latest = _uiState.value
                        val unchangedSinceSnapshot = latest.objects === snap.objects &&
                            latest.projectName == snap.projectName &&
                            latest.shadingMode == snap.shadingMode &&
                            latest.matcapPreset == snap.matcapPreset &&
                            latest.gridSnap == snap.gridSnap &&
                            latest.camera.orthographic == snap.camera.orthographic
                        if (!pendingResave && unchangedSinceSnapshot) {
                            // LocalCadProjectStore already wrote the draft with synced metadata.
                            val markResult = if (isCloudBacked) {
                                activeDraftStore?.markSynced(currentUserId, projectId, savedRevision)
                            } else {
                                null
                            }
                            if (markResult?.isFailure == true) {
                                isDirty = true
                                onLocalDraftWriteFailed(
                                    markResult.exceptionOrNull()
                                        ?: IllegalStateException("Local draft metadata update failed")
                                )
                            } else {
                                isDirty = false
                                _uiState.update {
                                    it.copy(
                                        syncStatus = if (isCloudBacked) CloudSyncStatus.SYNCED else CloudSyncStatus.LOCAL_SAVED,
                                        toastMessage = when {
                                            !showToast -> it.toastMessage
                                            isCloudBacked -> "Synced to cloud"
                                            else -> "Saved locally"
                                        },
                                    )
                                }
                            }
                        } else {
                            pendingResave = true
                        }
                    } else {
                        val err = result.exceptionOrNull()
                        pendingResave = false
                        isDirty = true
                        persistLocalDraftAsync(unsynced = true)
                        _uiState.update {
                            it.copy(
                                syncStatus = CloudSyncStatus.ERROR,
                                toastMessage = err?.localizedMessage
                                    ?: "Save failed — tap Sync Error to retry",
                            )
                        }
                    }
                }
            }
        }
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        val cur = _uiState.value
        redoStack.addLast(cur.objects)
        val meshes = rebuildChangedMeshes(cur.objects, cur.meshes, prev)
        val diagnostics = CadKernelMath.inspectScene(prev, meshes)
        val validIds = prev.mapTo(HashSet(prev.size)) { it.objId }
        val nextSelected = cur.selectedIds.filter { id -> id in validIds }
        val mfgReport = ManufacturabilityEngine.analyzeSelectionOrScene(prev, meshes, nextSelected, processMode = cur.mfgProcessMode)
        val nextCursor = if (cur.timelineEntries.isEmpty()) -1 else (cur.timelineCursor - 1).coerceAtLeast(-1)
        isDirty = true
        _uiState.update {
            it.copy(
                objects = prev,
                meshes = meshes,
                sceneDiagnostics = diagnostics,
                manufacturabilityReport = mfgReport,
                timelineCursor = nextCursor,
                sectionResult = computeSectionIfActive(prev, meshes, it.sectionEnabled, it.sectionAxis, it.sectionOffsetUnits),
                selectedIds = nextSelected,
                measurePicks = emptyList(),
                measureReadout = null,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                syncStatus = CloudSyncStatus.DIRTY,
                toastMessage = "Undid action",
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        val cur = _uiState.value
        undoStack.addLast(cur.objects)
        val meshes = rebuildChangedMeshes(cur.objects, cur.meshes, next)
        val diagnostics = CadKernelMath.inspectScene(next, meshes)
        val validIds = next.mapTo(HashSet(next.size)) { it.objId }
        val nextSelected = cur.selectedIds.filter { id -> id in validIds }
        val mfgReport = ManufacturabilityEngine.analyzeSelectionOrScene(next, meshes, nextSelected, processMode = cur.mfgProcessMode)
        val nextCursor = if (cur.timelineEntries.isEmpty()) -1 else (cur.timelineCursor + 1).coerceAtMost(cur.timelineEntries.lastIndex)
        isDirty = true
        _uiState.update {
            it.copy(
                objects = next,
                meshes = meshes,
                sceneDiagnostics = diagnostics,
                manufacturabilityReport = mfgReport,
                timelineCursor = nextCursor,
                sectionResult = computeSectionIfActive(next, meshes, it.sectionEnabled, it.sectionAxis, it.sectionOffsetUnits),
                selectedIds = nextSelected,
                measurePicks = emptyList(),
                measureReadout = null,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                syncStatus = CloudSyncStatus.DIRTY,
                toastMessage = "Redid action",
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun renameProject(newName: String) {
        val safe = newName.trim().take(80)
        if (safe.isEmpty()) return
        isDirty = true
        _uiState.update { it.copy(projectName = safe, syncStatus = CloudSyncStatus.DIRTY) }
        saveNow(showToast = true)
    }

    fun setShadingMode(mode: ShadingMode) {
        isDirty = true
        _uiState.update { it.copy(shadingMode = mode, syncStatus = CloudSyncStatus.DIRTY) }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun setMatcapPreset(preset: MatcapPreset) {
        isDirty = true
        _uiState.update {
            it.copy(
                shadingMode = ShadingMode.MATCAP,
                matcapPreset = preset,
                syncStatus = CloudSyncStatus.DIRTY,
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun toggleGridSnap() {
        isDirty = true
        _uiState.update {
            val nextSnap = !it.gridSnap
            it.copy(
                gridSnap = nextSnap,
                syncStatus = CloudSyncStatus.DIRTY,
                toastMessage = if (nextSnap) "Grid Snap ON" else "Grid Snap OFF",
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun toggleVertexSnap() {
        _uiState.update {
            val nextVtx = !it.vertexSnap
            it.copy(
                vertexSnap = nextVtx,
                toastMessage = if (nextVtx) "Vertex Snap ON" else "Vertex Snap OFF",
            )
        }
    }

    fun toggleAxisSnap() {
        _uiState.update {
            val nextAxis = !it.axisSnapEnabled
            it.copy(
                axisSnapEnabled = nextAxis,
                toastMessage = if (nextAxis) "Axis Snap Guides ON" else "Axis Snap Guides OFF",
            )
        }
    }

    fun setMoveSnapMm(mm: Float) {
        isDirty = true
        _uiState.update {
            it.copy(
                moveSnapMm = mm,
                gridSnap = true,
                syncStatus = CloudSyncStatus.DIRTY,
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun setRotateSnapDeg(deg: Float) {
        isDirty = true
        _uiState.update {
            it.copy(
                rotateSnapDeg = deg,
                gridSnap = true,
                syncStatus = CloudSyncStatus.DIRTY,
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun setScaleSnapStep(step: Float) {
        isDirty = true
        _uiState.update {
            it.copy(
                scaleSnapStep = step,
                gridSnap = true,
                syncStatus = CloudSyncStatus.DIRTY,
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun toggleInfiniteGrid() {
        _uiState.update {
            val nextVisible = !it.showInfiniteGrid
            it.copy(
                showInfiniteGrid = nextVisible,
                toastMessage = if (nextVisible) "Infinite grid ON" else "Infinite grid OFF",
            )
        }
    }

    fun setShowInfiniteGrid(visible: Boolean) {
        _uiState.update {
            it.copy(
                showInfiniteGrid = visible,
                toastMessage = if (visible) "Infinite grid ON" else "Infinite grid OFF",
            )
        }
    }

    fun cycleSnapPreset() {
        isDirty = true
        _uiState.update {
            val (nextGridSnap, nextMm) = InfiniteGridMath.nextSnapPreset(it.gridSnap, it.moveSnapMm)
            val label = InfiniteGridMath.formatSnapLabel(nextGridSnap, nextMm)
            it.copy(
                gridSnap = nextGridSnap,
                moveSnapMm = nextMm,
                syncStatus = CloudSyncStatus.DIRTY,
                toastMessage = if (nextGridSnap) "Grid snap: $label" else "Grid snap: Free",
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun toggleProjection() {
        isDirty = true
        _uiState.update {
            val nextOrtho = !it.camera.orthographic
            it.copy(
                camera = it.camera.copy(orthographic = nextOrtho),
                orthoViewLocked = if (nextOrtho) it.orthoViewLocked else false,
                syncStatus = CloudSyncStatus.DIRTY,
                toastMessage = if (nextOrtho) "Orthographic camera" else "Perspective camera",
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun toggleOrthoViewLock() {
        val state = _uiState.value
        if (state.orthoViewLocked) {
            _uiState.update {
                it.copy(
                    orthoViewLocked = false,
                    toastMessage = "2D Ortho unlocked",
                )
            }
        } else {
            val preset = InfiniteGridMath.orthoPresetForPlane(state.sketchPlane)
            _uiState.update {
                it.copy(
                    camera = it.camera.copy(
                        target = state.customSketchPlaneFrame?.origin ?: it.camera.target,
                        yawDeg = preset.yaw,
                        pitchDeg = preset.pitch,
                        orthographic = true,
                    ),
                    orthoViewLocked = true,
                    showInfiniteGrid = true,
                    toastMessage = "2D Ortho locked (${state.activeSketchFrame.label})",
                )
            }
        }
    }

    fun setOrthoViewLocked(locked: Boolean) {
        if (locked == _uiState.value.orthoViewLocked) return
        toggleOrthoViewLock()
    }

    fun applyCameraPreset(preset: CameraPreset) {
        _uiState.update {
            val unlockTo3D = preset == CameraPreset.ISO
            it.copy(
                camera = it.camera.copy(
                    yawDeg = preset.yaw,
                    pitchDeg = preset.pitch,
                    orthographic = if (unlockTo3D && it.orthoViewLocked) false else it.camera.orthographic,
                ),
                orthoViewLocked = if (unlockTo3D) false else it.orthoViewLocked,
                toastMessage = if (unlockTo3D && it.orthoViewLocked) "3D Perspective (unlocked)" else it.toastMessage,
            )
        }
    }

    fun orbitCamera(deltaX: Float, deltaY: Float) {
        _uiState.update {
            if (it.orthoViewLocked) {
                return@update it
            }
            val nextYaw = it.camera.yawDeg - deltaX * 0.35f
            val nextPitch = (it.camera.pitchDeg + deltaY * 0.35f).coerceIn(
                CadCamera.MIN_TURNTABLE_PITCH_DEG,
                CadCamera.MAX_TURNTABLE_PITCH_DEG,
            )
            it.copy(camera = it.camera.copy(yawDeg = nextYaw, pitchDeg = nextPitch))
        }
    }

    fun panCamera(deltaX: Float, deltaY: Float) {
        _uiState.update {
            val cam = it.camera
            val (right, up, _) = cam.basis()
            val speed = cam.distance * 0.0016f
            val nextTarget = cam.target - right * (deltaX * speed) + up * (deltaY * speed)
            it.copy(camera = cam.copy(target = nextTarget))
        }
    }

    fun zoomCamera(scaleFactor: Float) {
        _uiState.update {
            val cam = it.camera
            val nextDist = (cam.distance / scaleFactor).coerceIn(0.6f, 250f)
            it.copy(camera = cam.copy(distance = nextDist))
        }
    }

    fun setCameraNavMode(mode: CameraNavMode) {
        _uiState.update {
            it.copy(
                cameraNavMode = mode,
                toastMessage = "1-finger drag: ${mode.label}",
            )
        }
    }

    fun cycleCameraNavMode() {
        val order = CameraNavMode.entries
        val cur = _uiState.value.cameraNavMode
        val next = order[(cur.ordinal + 1) % order.size]
        setCameraNavMode(next)
    }

    fun toggleLeftHandedPhone() {
        _uiState.update {
            val next = !it.leftHandedPhone
            it.copy(
                leftHandedPhone = next,
                toastMessage = if (next) "Left-thumb layout" else "Right-thumb layout",
            )
        }
    }

    fun frameSelection() {
        val state = _uiState.value
        val selected = state.primarySelected
        val byId = state.objects.associateBy { it.objId }

        val targetMeshes: List<CadMesh> = when {
            selected == null -> state.objects
                .filter { it.kind.isGeometryKind && SceneHierarchy.isEffectivelyVisible(it, byId) }
                .mapNotNull { state.meshes[it.objId] }
            selected.kind == CadKind.GROUP -> SceneHierarchy.descendantIds(selected.objId, state.objects)
                .mapNotNull { state.meshes[it] }
            else -> listOfNotNull(state.meshes[selected.objId])
        }

        val (newTarget, halfExtent) = if (targetMeshes.isNotEmpty()) {
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var minZ = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var maxZ = Float.NEGATIVE_INFINITY
            for (m in targetMeshes) {
                minX = min(minX, m.boundsMin.x)
                minY = min(minY, m.boundsMin.y)
                minZ = min(minZ, m.boundsMin.z)
                maxX = max(maxX, m.boundsMax.x)
                maxY = max(maxY, m.boundsMax.y)
                maxZ = max(maxZ, m.boundsMax.z)
            }
            val center = Vec3((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f)
            val dx = maxX - minX
            val dy = maxY - minY
            val dz = maxZ - minZ
            val radius = (sqrt(dx * dx + dy * dy + dz * dz) * 0.5f).coerceAtLeast(0.75f)
            center to radius
        } else {
            val fallbackTarget = selected?.let { Vec3(it.posX, it.posY, it.posZ) } ?: Vec3(0f, 0.5f, 0f)
            fallbackTarget to 2.2f
        }

        val halfFovRad = (state.camera.fovDeg * 0.5f) * (PI.toFloat() / 180f)
        val fitDist = ((halfExtent / max(0.1f, sin(halfFovRad))) * 1.25f).coerceIn(1.8f, 220f)
        _uiState.update {
            it.copy(camera = it.camera.copy(target = newTarget, distance = fitDist))
        }
    }

    fun setActiveTool(tool: CadTool) {
        dragStartObject = null
        dragStartAnchors = emptyList()
        dragTargetVertices = emptyList()
        bevelDragStartObj = null
        _uiState.update { state ->
            val activeFrame = state.activeSketchFrame
            val bakedBase = if (
                tool.isCurveTapTool &&
                state.activeTool == CadTool.SKETCH_SPLINE &&
                tool != CadTool.SKETCH_SPLINE &&
                state.draftCurveControlPoints.size >= 2
            ) {
                val spline2D = SketchCurveEngine.sampleCatmullRomSpline(
                    controlPoints = state.draftCurveControlPoints.map { activeFrame.toPlane2D(it) },
                    closed = false,
                    subdivisionsPerSegment = 10,
                )
                val openSpline = spline2D.map { activeFrame.toWorld3D(it) }
                if (state.draftSketchPoints.isNotEmpty() && (state.draftSketchPoints.last() - openSpline.first()).length() < 0.05f) {
                    state.draftSketchPoints + openSpline.drop(1)
                } else {
                    state.draftSketchPoints + openSpline
                }
            } else {
                state.draftSketchPoints
            }

            val enableSec = if (tool == CadTool.SECTION) true else state.sectionEnabled
            state.copy(
                activeTool = tool,
                activeGizmoHandle = GizmoHandle.NONE,
                gizmoDeltaLabel = null,
                snapIndicator = null,
                sectionEnabled = enableSec,
                sectionResult = computeSectionIfActive(
                    state.objects,
                    state.meshes,
                    enableSec,
                    state.sectionAxis,
                    state.sectionOffsetUnits,
                ),
                draftSketchPoints = if (tool.isCurveTapTool) bakedBase else emptyList(),
                draftCurveControlPoints = if (tool == state.activeTool && tool.isCurveTapTool) state.draftCurveControlPoints else emptyList(),
                pendingConstraintPick = if (tool == CadTool.SKETCH_CONSTRAINT) state.pendingConstraintPick else null,
                pendingBooleanOp = null,
            )
        }
    }

    fun setActiveAxis(axis: TransformAxis) {
        _uiState.update { it.copy(activeAxis = axis) }
    }

    fun setSketchPlane(plane: SketchPlane) {
        _uiState.update {
            val nextCamera = if (it.orthoViewLocked) {
                val preset = InfiniteGridMath.orthoPresetForPlane(plane)
                it.camera.copy(
                    yawDeg = preset.yaw,
                    pitchDeg = preset.pitch,
                    orthographic = true,
                )
            } else {
                it.camera
            }
            it.copy(
                sketchPlane = plane,
                customSketchPlaneFrame = null,
                draftSketchPoints = emptyList(),
                draftCurveControlPoints = emptyList(),
                snapIndicator = null,
                camera = nextCamera,
                toastMessage = if (it.orthoViewLocked) {
                    "2D Ortho locked (${plane.label})"
                } else {
                    "Sketch plane: ${plane.label}"
                },
            )
        }
    }

    fun clearCustomSketchPlaneFrame() {
        _uiState.update {
            it.copy(
                customSketchPlaneFrame = null,
                draftSketchPoints = emptyList(),
                draftCurveControlPoints = emptyList(),
                toastMessage = "Returned to ${it.sketchPlane.label} plane",
            )
        }
    }

    fun snapSketchPlaneToFaceAtScreen(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
    ): Boolean {
        val state = _uiState.value
        val hit = state.camera.pickSurfaceHit(screenX, screenY, width, height, state.objects, state.meshes)
            ?: return false
        val targetName = state.objects.firstOrNull { it.objId == hit.objId }?.name ?: "Face"
        val frame = SketchPlaneFrame.fromSurfaceHit(
            point = hit.point,
            surfaceNormal = hit.normal,
            faceName = targetName,
        )
        _uiState.update {
            val nextTool = if (it.activeTool.isSketchTool) it.activeTool else CadTool.SKETCH_POLYLINE
            it.copy(
                customSketchPlaneFrame = frame,
                activeTool = nextTool,
                selectedIds = listOf(hit.objId),
                draftSketchPoints = emptyList(),
                draftCurveControlPoints = emptyList(),
                snapIndicator = null,
                toastMessage = "2D plane snapped flush to $targetName face",
            )
        }
        return true
    }

    fun alignCameraToSketchPlane() {
        val state = _uiState.value
        val preset = InfiniteGridMath.orthoPresetForPlane(state.sketchPlane)
        _uiState.update {
            it.copy(
                camera = it.camera.copy(
                    target = state.customSketchPlaneFrame?.origin ?: Vec3.ZERO,
                    yawDeg = preset.yaw,
                    pitchDeg = preset.pitch,
                    orthographic = true,
                ),
                orthoViewLocked = true,
                showInfiniteGrid = true,
                toastMessage = "2D Ortho locked (${state.activeSketchFrame.label})",
            )
        }
    }

    fun snapValue(value: Float): Float {
        val state = _uiState.value
        val step = (state.moveSnapMm / 10f).coerceAtLeast(0.05f)
        return if (state.gridSnap) {
            round(value / step) * step
        } else {
            value
        }
    }

    fun snapVec(v: Vec3): Vec3 = Vec3(snapValue(v.x), snapValue(v.y), snapValue(v.z))

    fun snapSketchPoint(rawPt: Vec3, referencePt: Vec3? = null): Pair<Vec3, SnapIndicator?> {
        val state = _uiState.value
        val frame = state.activeSketchFrame
        val tol = (state.camera.distance * 0.032f).coerceIn(0.16f, 0.4f)
        val raw2D = frame.toPlane2D(rawPt)

        fun projectOntoSketchFrame(pt: Vec3): Vec3 {
            val uv = frame.toPlane2D(pt)
            return frame.toWorld3D(uv)
        }

        if (state.vertexSnap) {
            var bestTarget: Vec3? = null
            var bestProjected: Vec3? = null
            var bestDist = tol
            val byId = state.objects.associateBy { it.objId }
            for (obj in state.objects) {
                if (!obj.kind.isGeometryKind || !SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
                val mesh = state.meshes[obj.objId] ?: continue
                for (v in CadMeasurement.collectDistinctVertices(mesh)) {
                    val onPlane = projectOntoSketchFrame(v)
                    val d = (onPlane - rawPt).length()
                    if (d < bestDist) {
                        bestDist = d
                        bestTarget = v
                        bestProjected = onPlane
                    }
                }
            }
            for (pt in state.draftSketchPoints + state.draftCurveControlPoints) {
                val d = (pt - rawPt).length()
                if (d < bestDist) {
                    bestDist = d
                    bestTarget = pt
                    bestProjected = pt
                }
            }
            if (bestProjected != null && bestTarget != null) {
                return bestProjected to SnapIndicator(
                    kind = SnapKind.VERTEX,
                    axis = TransformAxis.ALL,
                    anchorPoint = bestProjected,
                    targetPoint = bestTarget,
                    label = "VTX SNAP",
                )
            }
        }

        if (state.axisSnapEnabled) {
            val ref3 = referencePt ?: state.draftSketchPoints.lastOrNull() ?: frame.origin
            val ref2D = frame.toPlane2D(ref3)
            val snapped2D = Vec2(snapValue(raw2D.u), snapValue(raw2D.v))
            val du = abs(raw2D.u - ref2D.u)
            val dv = abs(raw2D.v - ref2D.v)
            if (du < tol && dv >= du) {
                val pt = frame.toWorld3D(Vec2(ref2D.u, snapped2D.v))
                return pt to SnapIndicator(SnapKind.AXIS_ALIGN, TransformAxis.Z, pt, ref3, "ALIGN V")
            }
            if (dv < tol && du > dv) {
                val pt = frame.toWorld3D(Vec2(snapped2D.u, ref2D.v))
                return pt to SnapIndicator(SnapKind.AXIS_ALIGN, TransformAxis.X, pt, ref3, "ALIGN U")
            }
        }

        val gridPt = if (state.customSketchPlaneFrame != null) {
            frame.toWorld3D(Vec2(snapValue(raw2D.u), snapValue(raw2D.v)))
        } else {
            snapVec(rawPt)
        }
        val indicator = if (state.gridSnap) {
            SnapIndicator(
                kind = SnapKind.GRID,
                axis = TransformAxis.ALL,
                anchorPoint = gridPt,
                targetPoint = gridPt,
                label = "GRID ${state.moveSnapMm}mm",
            )
        } else {
            null
        }
        return gridPt to indicator
    }

    fun updateSketchSnapPreview(indicator: SnapIndicator?) {
        _uiState.update { it.copy(snapIndicator = indicator) }
    }

    fun clearDraftSketch() {
        _uiState.update {
            it.copy(
                draftSketchPoints = emptyList(),
                draftCurveControlPoints = emptyList(),
                snapIndicator = null,
            )
        }
    }

    fun addSketchLinePoint(worldPt: Vec3) {
        val state = _uiState.value
        val closureTol = (state.camera.distance * 0.032f).coerceIn(0.16f, 0.42f)
        val existing = state.draftSketchPoints
        if (existing.size >= 3 && (worldPt - existing.first()).length() < closureTol) {
            finishActiveSketch()
            return
        }
        val (snapped, indicator) = snapSketchPoint(worldPt)
        if (existing.size >= 3 && (snapped - existing.first()).length() < 0.02f) {
            finishActiveSketch()
            return
        }
        _uiState.update {
            it.copy(
                draftSketchPoints = it.draftSketchPoints + snapped,
                snapIndicator = indicator,
            )
        }
    }

    fun addSketchPoint(worldPt: Vec3) = addSketchLinePoint(worldPt)

    fun addArcPoint(worldPt: Vec3) {
        val state = _uiState.value
        val ref = state.draftCurveControlPoints.lastOrNull() ?: state.draftSketchPoints.lastOrNull()
        val (snapped, indicator) = snapSketchPoint(worldPt, referencePt = ref)

        val currentCtrl = if (state.draftCurveControlPoints.isEmpty() && state.draftSketchPoints.isNotEmpty()) {
            listOf(state.draftSketchPoints.last(), snapped)
        } else {
            state.draftCurveControlPoints + snapped
        }

        if (currentCtrl.size < 3) {
            val msg = if (currentCtrl.size == 1) {
                "Arc 1/3 placed — tap midpoint on arc"
            } else {
                "Arc 2/3 placed — tap arc end point"
            }
            _uiState.update {
                it.copy(
                    draftCurveControlPoints = currentCtrl,
                    snapIndicator = indicator,
                    toastMessage = msg,
                )
            }
            return
        }

        val frame = state.activeSketchFrame
        val arc2D = SketchCurveEngine.sampleThreePointArc(
            start = frame.toPlane2D(currentCtrl[0]),
            mid = frame.toPlane2D(currentCtrl[1]),
            end = frame.toPlane2D(currentCtrl[2]),
            segments = 16,
        )
        val arcPts = arc2D.map { frame.toWorld3D(it) }
        val merged = if (state.draftSketchPoints.isNotEmpty()) {
            state.draftSketchPoints + arcPts.drop(1)
        } else {
            arcPts
        }
        _uiState.update {
            it.copy(
                draftSketchPoints = merged,
                draftCurveControlPoints = emptyList(),
                snapIndicator = indicator,
                toastMessage = "Arc added to profile — tap Finish to close or continue",
            )
        }
    }

    fun addSplinePoint(worldPt: Vec3) {
        val state = _uiState.value
        val ctrl = state.draftCurveControlPoints
        val closureTol = (state.camera.distance * 0.032f).coerceIn(0.16f, 0.42f)
        if (state.draftSketchPoints.isEmpty() && ctrl.size >= 3 && (worldPt - ctrl.first()).length() < closureTol) {
            finishActiveSketch()
            return
        }
        val ref = ctrl.lastOrNull() ?: state.draftSketchPoints.lastOrNull()
        val (snapped, indicator) = snapSketchPoint(worldPt, referencePt = ref)
        if (state.draftSketchPoints.isEmpty() && ctrl.size >= 3 && (snapped - ctrl.first()).length() < 0.02f) {
            finishActiveSketch()
            return
        }
        _uiState.update {
            it.copy(
                draftCurveControlPoints = ctrl + snapped,
                snapIndicator = indicator,
            )
        }
    }

    fun finishActiveSketch() {
        val state = _uiState.value
        val baseChain = state.draftSketchPoints
        val ctrl = state.draftCurveControlPoints
        val frame = state.activeSketchFrame

        val combinedRaw: List<Vec3> = when (state.activeTool) {
            CadTool.SKETCH_SPLINE -> {
                if (baseChain.isEmpty() && ctrl.size >= 3) {
                    SketchCurveEngine.sampleCatmullRomSpline(
                        controlPoints = ctrl.map { frame.toPlane2D(it) },
                        closed = true,
                        subdivisionsPerSegment = 10,
                    ).map { frame.toWorld3D(it) }
                } else if (ctrl.size >= 2) {
                    val openSpline = SketchCurveEngine.sampleCatmullRomSpline(
                        controlPoints = ctrl.map { frame.toPlane2D(it) },
                        closed = false,
                        subdivisionsPerSegment = 10,
                    ).map { frame.toWorld3D(it) }
                    if (baseChain.isNotEmpty() && (baseChain.last() - openSpline.first()).length() < 0.05f) {
                        baseChain + openSpline.drop(1)
                    } else {
                        baseChain + openSpline
                    }
                } else {
                    baseChain + ctrl
                }
            }
            CadTool.SKETCH_ARC -> baseChain + ctrl
            else -> baseChain
        }

        val cleaned = SketchCurveEngine.deduplicateSequential3D(combinedRaw, minDist = 0.015f)
        if (cleaned.size < 3) {
            _uiState.update {
                it.copy(
                    draftSketchPoints = emptyList(),
                    draftCurveControlPoints = emptyList(),
                    toastMessage = "Add at least 3 points for a closed 2D profile",
                )
            }
            return
        }

        val flat2D = ArrayList<Float>(cleaned.size * 2)
        val center = cleaned.fold(Vec3.ZERO) { acc, p -> acc + p } / cleaned.size.toFloat()
        for (p in cleaned) {
            val uv = frame.toPlane2D(p - center + frame.origin)
            flat2D.add(uv.u)
            flat2D.add(uv.v)
        }

        val kind = when {
            state.activeTool == CadTool.SKETCH_SPLINE && baseChain.isEmpty() -> CadKind.SKETCH_SPLINE
            state.activeTool == CadTool.SKETCH_ARC && baseChain.isNotEmpty() && ctrl.isEmpty() && cleaned.size >= 8 -> CadKind.SKETCH_ARC
            else -> CadKind.SKETCH_POLYLINE
        }
        val count = state.objects.count { it.kind.isSketchKind } + 1
        val namePrefix = when (kind) {
            CadKind.SKETCH_SPLINE -> "Spline"
            CadKind.SKETCH_ARC -> "Arc Profile"
            else -> "Line Profile"
        }
        val activeGroupId = state.primarySelected?.takeIf { it.kind == CadKind.GROUP }?.objId
        val storedFrame = state.customSketchPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f)
        val newObj = CadObjectDescriptor(
            objId = "sketch_${System.currentTimeMillis()}",
            name = "$namePrefix $count",
            kind = kind,
            parentId = activeGroupId,
            posX = center.x,
            posY = center.y,
            posZ = center.z,
            extrudeHeight = 0f,
            sketchPlane = state.sketchPlane,
            customPlaneFrame = storedFrame,
            sketchPoints = flat2D,
            colorHex = 0xFF22D3EEL,
        )
        _uiState.update {
            it.copy(
                draftSketchPoints = emptyList(),
                draftCurveControlPoints = emptyList(),
                snapIndicator = null,
                activeTool = CadTool.EXTRUDE,
            )
        }
        commitObjectsChange(
            newObjects = state.objects + newObj,
            newSelectedIds = listOf(newObj.objId),
            toast = "${newObj.name} closed — pull Extrude to solidify",
        )
    }

    fun finishPolylineSketch() = finishActiveSketch()

    fun commitDraggedRectOrCircle(startWorld: Vec3, endWorld: Vec3, isCircle: Boolean) {
        val state = _uiState.value
        val frame = state.activeSketchFrame
        val s2 = frame.toPlane2D(startWorld)
        val e2 = frame.toPlane2D(endWorld)

        val count = state.objects.count { it.kind.isSketchKind } + 1
        val storedFrame = state.customSketchPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f)
        val newObj = if (isCircle) {
            val du = e2.u - s2.u
            val dv = e2.v - s2.v
            val dragRadius = sqrt(du * du + dv * dv)
            if (dragRadius < 0.25f) return
            val center = frame.toWorld3D(s2, offset = 0.004f)
            CadObjectDescriptor(
                objId = "circle_${System.currentTimeMillis()}",
                name = "Circle $count",
                kind = CadKind.SKETCH_CIRCLE,
                posX = center.x,
                posY = center.y,
                posZ = center.z,
                radius = dragRadius.coerceIn(0.25f, 12f),
                extrudeHeight = 0f,
                sketchPlane = state.sketchPlane,
                customPlaneFrame = storedFrame,
                colorHex = 0xFF22D3EEL,
            )
        } else {
            val center2 = (s2 + e2) * 0.5f
            val center = frame.toWorld3D(center2, offset = 0.004f)
            val uSpan = abs(e2.u - s2.u)
            val vSpan = abs(e2.v - s2.v)
            if (max(uSpan, vSpan) < 0.25f) return
            CadObjectDescriptor(
                objId = "rect_${System.currentTimeMillis()}",
                name = "Rect $count",
                kind = CadKind.SKETCH_RECT,
                posX = center.x,
                posY = center.y,
                posZ = center.z,
                width = uSpan.coerceIn(0.3f, 12f),
                depth = vSpan.coerceIn(0.3f, 12f),
                extrudeHeight = 0f,
                sketchPlane = state.sketchPlane,
                customPlaneFrame = storedFrame,
                colorHex = 0xFF22D3EEL,
            )
        }
        _uiState.update { it.copy(activeTool = CadTool.EXTRUDE) }
        commitObjectsChange(
            newObjects = state.objects + newObj,
            newSelectedIds = listOf(newObj.objId),
            toast = "${newObj.name} created — pull Extrude to build solid",
        )
    }

    fun spawnPrimitive(kind: CadKind) {
        val state = _uiState.value
        if (state.objects.size >= CadProjectRepository.MAX_SCENE_OBJECTS) {
            _uiState.update {
                it.copy(toastMessage = "Scene limit reached (${CadProjectRepository.MAX_SCENE_OBJECTS} objects)")
            }
            return
        }
        val activeGroupId = state.primarySelected?.takeIf { it.kind == CadKind.GROUP }?.objId
        val idx = state.objects.size + 1
        val offset = ((idx % 4) - 1.5f) * 0.35f
        val obj = when (kind) {
            CadKind.BOX -> CadObjectDescriptor(
                objId = "box_${System.currentTimeMillis()}",
                name = "Box $idx",
                kind = CadKind.BOX,
                parentId = activeGroupId,
                posX = offset,
                posY = 0.8f,
                posZ = 0f,
                width = 1.8f,
                height = 1.6f,
                depth = 1.8f,
                colorHex = 0xFF94A3B8L,
            )
            CadKind.CYLINDER -> CadObjectDescriptor(
                objId = "cyl_${System.currentTimeMillis()}",
                name = "Cylinder $idx",
                kind = CadKind.CYLINDER,
                parentId = activeGroupId,
                posX = offset,
                posY = 0.9f,
                posZ = 0f,
                radius = 0.85f,
                height = 1.8f,
                colorHex = 0xFF38BDF8L,
            )
            CadKind.SPHERE -> CadObjectDescriptor(
                objId = "sph_${System.currentTimeMillis()}",
                name = "Sphere $idx",
                kind = CadKind.SPHERE,
                parentId = activeGroupId,
                posX = offset,
                posY = 1.0f,
                posZ = 0f,
                radius = 1.0f,
                colorHex = 0xFFA78BFAL,
            )
            CadKind.CONE -> CadObjectDescriptor(
                objId = "cone_${System.currentTimeMillis()}",
                name = "Cone $idx",
                kind = CadKind.CONE,
                parentId = activeGroupId,
                posX = offset,
                posY = 1.0f,
                posZ = 0f,
                radius = 1.0f,
                height = 2.0f,
                colorHex = 0xFFF59E0BL,
            )
            CadKind.TORUS -> CadObjectDescriptor(
                objId = "torus_${System.currentTimeMillis()}",
                name = "Torus $idx",
                kind = CadKind.TORUS,
                parentId = activeGroupId,
                posX = offset,
                posY = 0.5f,
                posZ = 0f,
                radius = 1.1f,
                height = 0.32f,
                colorHex = 0xFF34D399L,
            )
            CadKind.SKETCH_RECT -> CadObjectDescriptor(
                objId = "rect_${System.currentTimeMillis()}",
                name = "Rect Sketch $idx",
                kind = CadKind.SKETCH_RECT,
                parentId = activeGroupId,
                posX = 0f,
                posY = 0.02f,
                posZ = 0f,
                width = 2.6f,
                depth = 2.0f,
                sketchPlane = state.sketchPlane,
                colorHex = 0xFF22D3EEL,
            )
            CadKind.SKETCH_CIRCLE -> CadObjectDescriptor(
                objId = "circle_${System.currentTimeMillis()}",
                name = "Circle Sketch $idx",
                kind = CadKind.SKETCH_CIRCLE,
                parentId = activeGroupId,
                posX = 0f,
                posY = 0.02f,
                posZ = 0f,
                radius = 1.3f,
                sketchPlane = state.sketchPlane,
                colorHex = 0xFF22D3EEL,
            )
            CadKind.LIGHT -> {
                val lightIdx = state.objects.count { it.kind == CadKind.LIGHT } + 1
                CadObjectDescriptor(
                    objId = "light_${System.currentTimeMillis()}",
                    name = "Point Light $lightIdx",
                    kind = CadKind.LIGHT,
                    parentId = activeGroupId,
                    posX = ((lightIdx % 3) - 1f) * 2.4f,
                    posY = 4.2f,
                    posZ = if (lightIdx % 2 == 0) -2.6f else 2.8f,
                    lightIntensity = 1.1f,
                    colorHex = if (lightIdx % 2 == 0) 0xFF93C5FDL else 0xFFFFE4B5L,
                )
            }
            CadKind.SKETCH_TEXT -> CadObjectDescriptor(
                objId = "text_${System.currentTimeMillis()}",
                name = "Text $idx",
                kind = CadKind.SKETCH_TEXT,
                parentId = activeGroupId,
                posX = state.activeSketchFrame.originX,
                posY = state.activeSketchFrame.originY + 0.02f,
                posZ = state.activeSketchFrame.originZ,
                sketchText = state.sketchTextDraft.ifBlank { "FORMIA" },
                textSizeMm = state.sketchTextSizeMm,
                extrudeHeight = 0.4f,
                sketchPlane = state.sketchPlane,
                customPlaneFrame = state.customSketchPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f),
                colorHex = 0xFF22D3EEL,
            )
            CadKind.REVOLVE -> CadObjectDescriptor(
                objId = "revolve_${System.currentTimeMillis()}",
                name = "Revolved Flange $idx",
                kind = CadKind.REVOLVE,
                parentId = activeGroupId,
                posX = offset,
                posY = 0.65f,
                posZ = 0f,
                revolveAngleDeg = 360f,
                revolveAxis = "Y",
                sketchPoints = listOf(
                    0.35f, -0.55f,
                    1.25f, -0.55f,
                    1.25f, -0.25f,
                    0.85f, -0.10f,
                    0.85f, 0.25f,
                    1.05f, 0.45f,
                    1.05f, 0.65f,
                    0.35f, 0.65f,
                ),
                colorHex = 0xFFF59E0BL,
            )
            CadKind.LOFT -> {
                val baseRing = listOf(
                    Vec3(-1.1f, 0f, -0.75f),
                    Vec3(1.1f, 0f, -0.75f),
                    Vec3(1.1f, 0f, 0.75f),
                    Vec3(-1.1f, 0f, 0.75f),
                )
                val topRing = (0 until 12).map { i ->
                    val a = (i / 12f) * (2f * PI.toFloat())
                    Vec3(cos(a) * 0.65f, 1.8f, sin(a) * 0.45f)
                }
                CadObjectDescriptor(
                    objId = "loft_${System.currentTimeMillis()}",
                    name = "Loft Transition $idx",
                    kind = CadKind.LOFT,
                    parentId = activeGroupId,
                    posX = offset,
                    posY = 0f,
                    posZ = 0f,
                    surfacingData = SurfacingBuilders.packLoftSections(listOf(baseRing, topRing)),
                    colorHex = 0xFF38BDF8L,
                )
            }
            CadKind.SWEEP -> {
                val r = 0.22f
                val sec = (0 until 14).flatMap { i ->
                    val a = (i / 14f) * (2f * PI.toFloat())
                    listOf(cos(a) * r, sin(a) * r)
                }
                val rail = listOf(
                    -1.4f, 0.22f, 0f,
                    -0.5f, 1.15f, 0.4f,
                    0.5f, 1.25f, -0.35f,
                    1.4f, 0.22f, 0f,
                )
                CadObjectDescriptor(
                    objId = "sweep_${System.currentTimeMillis()}",
                    name = "Swept Tube $idx",
                    kind = CadKind.SWEEP,
                    parentId = activeGroupId,
                    posX = offset,
                    posY = 0f,
                    posZ = 0f,
                    sketchPoints = sec,
                    surfacingData = rail,
                    colorHex = 0xFF34D399L,
                )
            }
            CadKind.NURBS_SURFACE -> {
                val spec = NurbsSurfaceSpec(preset = NurbsPreset.WAVE)
                CadObjectDescriptor(
                    objId = "nurbs_${System.currentTimeMillis()}",
                    name = "NURBS Wave $idx",
                    kind = CadKind.NURBS_SURFACE,
                    parentId = activeGroupId,
                    posX = offset,
                    posY = 0f,
                    posZ = 0f,
                    width = spec.widthUnits,
                    depth = spec.depthUnits,
                    height = spec.crownLiftMm / 10f,
                    surfacingData = NurbsEngine.packSpec(spec),
                    colorHex = 0xFF818CF8L,
                )
            }
            CadKind.GROUP -> {
                createGroup(groupSelected = false)
                return
            }
            else -> return
        }
        val expandedList = if (activeGroupId != null) {
            state.objects.map { if (it.objId == activeGroupId) it.copy(collapsed = false) else it }
        } else {
            state.objects
        }
        commitObjectsChange(
            newObjects = expandedList + obj,
            newSelectedIds = listOf(obj.objId),
            toast = "Added ${obj.name}",
        )
    }

    fun spawnNurbsSurface(preset: NurbsPreset = NurbsPreset.WAVE) {
        val state = _uiState.value
        val activeGroupId = state.primarySelected?.let { sel ->
            if (sel.kind == CadKind.GROUP) sel.objId else sel.parentId
        }
        val offset = ((state.objects.size % 5) - 2) * 0.55f
        val idx = state.objects.count { it.kind == CadKind.NURBS_SURFACE } + 1
        val spec = NurbsSurfaceSpec(preset = preset)
        val obj = CadObjectDescriptor(
            objId = "nurbs_${System.currentTimeMillis()}",
            name = "NURBS ${preset.label} $idx",
            kind = CadKind.NURBS_SURFACE,
            parentId = activeGroupId,
            posX = offset,
            posY = 0f,
            posZ = 0f,
            width = spec.widthUnits,
            depth = spec.depthUnits,
            height = spec.crownLiftMm / 10f,
            surfacingData = NurbsEngine.packSpec(spec),
            colorHex = 0xFF818CF8L,
        )
        val expandedList = if (activeGroupId != null) {
            state.objects.map { if (it.objId == activeGroupId) it.copy(collapsed = false) else it }
        } else {
            state.objects
        }
        _uiState.update { it.copy(activeTool = CadTool.NURBS) }
        commitObjectsChange(
            newObjects = expandedList + obj,
            newSelectedIds = listOf(obj.objId),
            toast = "Added ${obj.name}",
        )
    }

    fun updateSelectedNurbs(
        liveInteractive: Boolean = false,
        transform: (NurbsSurfaceSpec) -> NurbsSurfaceSpec,
    ) {
        val selected = _uiState.value.primarySelected ?: return
        if (selected.kind != CadKind.NURBS_SURFACE) return
        val current = NurbsEngine.unpackSpec(selected.surfacingData) ?: NurbsSurfaceSpec()
        val updated = transform(current).copy(controlNet = emptyList())
        val packed = NurbsEngine.packSpec(updated)
        updateSelectedWithLivePreview(liveInteractive = liveInteractive) { obj ->
            if (obj.objId == selected.objId) {
                obj.copy(
                    surfacingData = packed,
                    width = updated.widthUnits,
                    depth = updated.depthUnits,
                    height = (updated.crownLiftMm / 10f).coerceAtLeast(0.2f),
                )
            } else {
                obj
            }
        }
    }

    fun updateNurbsById(
        objId: String,
        liveInteractive: Boolean = false,
        transform: (NurbsSurfaceSpec) -> NurbsSurfaceSpec,
    ) {
        val state = _uiState.value
        val target = state.objects.firstOrNull { it.objId == objId && it.kind == CadKind.NURBS_SURFACE } ?: return
        val current = NurbsEngine.unpackSpec(target.surfacingData) ?: NurbsSurfaceSpec()
        val updated = transform(current).copy(controlNet = emptyList())
        val packed = NurbsEngine.packSpec(updated)
        val nextObjects = state.objects.map { obj ->
            if (obj.objId == objId) {
                obj.copy(
                    surfacingData = packed,
                    width = updated.widthUnits,
                    depth = updated.depthUnits,
                    height = (updated.crownLiftMm / 10f).coerceAtLeast(0.2f),
                )
            } else {
                obj
            }
        }
        commitObjectsChange(
            newObjects = nextObjects,
            newSelectedIds = state.selectedIds,
            recordUndo = !liveInteractive,
            liveInteractive = liveInteractive,
            toast = if (liveInteractive) null else "Updated NURBS ${target.name}",
        )
    }

    fun convertSelectedSplineToNurbsSurface() {
        val selected = _uiState.value.primarySelected ?: return
        if (!selected.kind.isSketchKind || selected.sketchPoints.size < 6) {
            showMessage("Select a spline or closed sketch first")
            return
        }
        val spec = NurbsEngine.buildSurfaceSpecFromSpline(selected.sketchPoints)
        val idx = _uiState.value.objects.count { it.kind == CadKind.NURBS_SURFACE } + 1
        val obj = CadObjectDescriptor(
            objId = "nurbs_${System.currentTimeMillis()}",
            name = "NURBS Ribbon $idx",
            kind = CadKind.NURBS_SURFACE,
            parentId = selected.parentId,
            posX = selected.posX,
            posY = selected.posY,
            posZ = selected.posZ,
            surfacingData = NurbsEngine.packSpec(spec),
            colorHex = 0xFF818CF8L,
            parametricSpec = ParametricSketchLinkEngine.createNurbsLinkSpec(selected),
        )
        _uiState.update { it.copy(activeTool = CadTool.NURBS) }
        commitObjectsChange(
            newObjects = _uiState.value.objects + obj,
            newSelectedIds = listOf(obj.objId),
            toast = "Linked NURBS surface from ${selected.name}",
        )
    }

    fun spawnLight() = spawnPrimitive(CadKind.LIGHT)

    fun createGroup(groupSelected: Boolean = true) {
        val state = _uiState.value
        if (state.objects.size >= CadProjectRepository.MAX_SCENE_OBJECTS) {
            _uiState.update {
                it.copy(toastMessage = "Scene limit reached (${CadProjectRepository.MAX_SCENE_OBJECTS} objects)")
            }
            return
        }
        val groupIdx = state.objects.count { it.kind == CadKind.GROUP } + 1
        val newGroupId = "grp_${System.currentTimeMillis()}"
        val selectedSet = if (groupSelected) state.selectedIds.toSet() else emptySet()
        val byId = state.objects.associateBy { it.objId }

        val validSelected = state.objects.filter { obj ->
            obj.objId in selectedSet &&
                obj.objId != newGroupId &&
                !SceneHierarchy.isEffectivelyLocked(obj, byId)
        }

        // Preserve shared parent if all selected items share one, else place at root
        val commonParent = if (validSelected.isNotEmpty()) {
            val parents = validSelected.map { it.parentId }.toSet()
            parents.singleOrNull()
        } else {
            null
        }

        val groupObj = CadObjectDescriptor(
            objId = newGroupId,
            name = "Group $groupIdx",
            kind = CadKind.GROUP,
            parentId = commonParent,
            collapsed = false,
            colorHex = 0xFF22D3EEL,
        )

        val reparentIds = validSelected.map { it.objId }.toSet()
        val updatedExisting = state.objects.map { obj ->
            if (obj.objId in reparentIds) obj.copy(parentId = newGroupId) else obj
        }

        val firstIdx = updatedExisting.indexOfFirst { it.objId in reparentIds }
        val nextObjects = if (firstIdx >= 0) {
            updatedExisting.toMutableList().apply { add(firstIdx, groupObj) }
        } else {
            updatedExisting + groupObj
        }

        commitObjectsChange(
            newObjects = nextObjects,
            newSelectedIds = listOf(newGroupId),
            toast = if (reparentIds.isNotEmpty()) {
                "Grouped ${reparentIds.size} item(s) into ${groupObj.name}"
            } else {
                "Created ${groupObj.name}"
            },
        )
    }

    fun toggleGroupExpanded(groupId: String) {
        isDirty = true
        val next = _uiState.value.objects.map { obj ->
            if (obj.objId == groupId && obj.kind == CadKind.GROUP) {
                obj.copy(collapsed = !obj.collapsed)
            } else {
                obj
            }
        }
        _uiState.update {
            it.copy(
                objects = next,
                syncStatus = CloudSyncStatus.DIRTY,
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun moveObjectToGroup(objId: String, targetGroupId: String?) {
        val state = _uiState.value
        val byId = state.objects.associateBy { it.objId }
        val target = byId[objId] ?: return
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }
        if (targetGroupId != null && byId[targetGroupId]?.kind != CadKind.GROUP) return
        if (SceneHierarchy.wouldCreateCycle(objId, targetGroupId, byId)) {
            _uiState.update { it.copy(toastMessage = "Cannot move a group inside itself") }
            return
        }
        if (target.parentId == targetGroupId) return

        val next = state.objects.map { obj ->
            when {
                obj.objId == objId -> obj.copy(parentId = targetGroupId)
                targetGroupId != null && obj.objId == targetGroupId -> obj.copy(collapsed = false)
                else -> obj
            }
        }
        val destName = targetGroupId?.let { byId[it]?.name } ?: "Scene Root"
        commitObjectsChange(
            newObjects = next,
            newSelectedIds = state.selectedIds,
            toast = "Moved \"${target.name}\" to $destName",
        )
    }

    fun toggleMultiSelectMode() {
        _uiState.update {
            val next = !it.multiSelectMode
            it.copy(
                multiSelectMode = next,
                pendingBooleanOp = null,
                toastMessage = if (next) "Multi-select ON — tap 3D solids to combine" else "Single-select mode",
            )
        }
    }

    fun swapBooleanOrder() {
        _uiState.update { state ->
            val solids = state.selectedSolidIds
            if (solids.size < 2) return@update state
            val swapped = listOf(solids[1], solids[0]) + solids.drop(2)
            state.copy(
                selectedIds = swapped,
                toastMessage = "Swapped Target (A) and Cutter (B)",
            )
        }
    }

    fun selectObjectAtScreen(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        density: Float = 2.5f,
    ) {
        val state = _uiState.value
        val hits = state.camera.pickAllIntersectingObjects(screenX, screenY, width, height, state.objects, state.meshes)
        val nowMs = System.currentTimeMillis()
        val prevTap = lastTapPos
        val tapRadiusPx = 24f * density.coerceAtLeast(1f)
        val isRepeatedTapSameSpot = prevTap != null &&
            kotlin.math.hypot((screenX - prevTap.x).toDouble(), (screenY - prevTap.y).toDouble()) <= tapRadiusPx &&
            (nowMs - lastTapTimeMs) <= 700L

        lastTapPos = Offset(screenX, screenY)
        lastTapTimeMs = nowMs

        if (hits.isEmpty()) {
            if (state.pendingBooleanOp != null) {
                _uiState.update { it.copy(pendingBooleanOp = null, toastMessage = "Boolean cancelled") }
            } else {
                _uiState.update { it.copy(selectedIds = emptyList(), multiSelectMode = false) }
            }
            return
        }

        val hitId = if (!state.multiSelectMode &&
            hits.size > 1 &&
            isRepeatedTapSameSpot &&
            state.selectedIds.size == 1 &&
            state.selectedIds.first() in hits
        ) {
            val nextIdx = (hits.indexOf(state.selectedIds.first()) + 1) % hits.size
            hits[nextIdx]
        } else {
            hits.first()
        }

        val pendingOp = state.pendingBooleanOp
        if (pendingOp != null) {
            val primaryId = state.selectedSolidIds.firstOrNull() ?: state.selectedIds.firstOrNull()
            if (primaryId != null && primaryId != hitId) {
                executeMultiBoolean(listOf(primaryId, hitId), pendingOp)
                return
            }
        }

        if (state.multiSelectMode) {
            val next = if (hitId in state.selectedIds) {
                if (state.selectedIds.size > 1) state.selectedIds - hitId else state.selectedIds
            } else {
                (state.selectedIds + hitId).takeLast(6)
            }
            _uiState.update { it.copy(selectedIds = next) }
        } else {
            val cycleToast = if (hits.size > 1 && isRepeatedTapSameSpot) {
                val objName = state.objects.firstOrNull { it.objId == hitId }?.name ?: "Object"
                "Cycled selection (${hits.indexOf(hitId) + 1}/${hits.size}): $objName"
            } else {
                null
            }
            _uiState.update {
                it.copy(
                    selectedIds = listOf(hitId),
                    toastMessage = cycleToast ?: it.toastMessage,
                )
            }
        }
    }

    fun setMeasureTargetMode(mode: MeasureTargetMode) {
        _uiState.update { state ->
            val trimmed = if (mode != MeasureTargetMode.ANGLE_3PT && state.measurePicks.size > 2) {
                state.measurePicks.takeLast(2)
            } else {
                state.measurePicks
            }
            state.copy(
                measureTargetMode = mode,
                measurePicks = trimmed,
                measureReadout = CadMeasurement.evaluate(trimmed),
            )
        }
    }

    fun clearMeasurements() {
        _uiState.update {
            it.copy(
                measurePicks = emptyList(),
                measureReadout = null,
            )
        }
    }

    fun measureAtScreen(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        density: Float,
    ) {
        val state = _uiState.value
        val pick = CadMeasurement.pickTarget(
            screenX = screenX,
            screenY = screenY,
            width = width,
            height = height,
            camera = state.camera,
            objects = state.objects,
            meshes = state.meshes,
            mode = state.measureTargetMode,
            density = density,
        )

        if (pick == null) {
            val msg = if (state.measureTargetMode == MeasureTargetMode.VERTEX) {
                "No vertex near tap — try Auto or Face mode"
            } else {
                "Tap a vertex or face on a 3D solid"
            }
            _uiState.update { it.copy(toastMessage = msg) }
            return
        }

        val maxPicks = if (state.measureTargetMode == MeasureTargetMode.ANGLE_3PT) 3 else 2
        val nextPicks = if (state.measurePicks.size >= maxPicks) {
            listOf(pick)
        } else {
            state.measurePicks + pick
        }
        val readout = CadMeasurement.evaluate(nextPicks)

        _uiState.update {
            it.copy(
                measurePicks = nextPicks,
                measureReadout = readout,
                selectedIds = listOf(pick.objId),
            )
        }
    }

    fun selectFromOutliner(objId: String, additive: Boolean = false) {
        val state = _uiState.value
        val pendingOp = state.pendingBooleanOp
        if (pendingOp != null && state.selectedIds.isNotEmpty() && state.selectedIds.first() != objId) {
            executeMultiBoolean(listOf(state.selectedIds.first(), objId), pendingOp)
            return
        }
        val useAdditive = additive || state.multiSelectMode
        val next = if (useAdditive) {
            if (objId in state.selectedIds) state.selectedIds - objId
            else (state.selectedIds + objId).takeLast(6)
        } else {
            listOf(objId)
        }
        _uiState.update {
            it.copy(
                selectedIds = next,
                manufacturabilityReport = ManufacturabilityEngine.analyzeSelectionOrScene(
                    it.objects,
                    it.meshes,
                    next,
                    processMode = it.mfgProcessMode,
                ),
            )
        }
    }

    fun triggerBoolean(op: BooleanOperation) {
        val state = _uiState.value
        if (state.isBooleanRunning) return
        val solidIds = state.selectedSolidIds
        if (solidIds.size >= 2) {
            executeMultiBoolean(solidIds, op)
            return
        }
        if (solidIds.size == 1) {
            val byId = state.objects.associateBy { it.objId }
            val otherSolids = state.objects.filter {
                it.objId != solidIds[0] &&
                    SceneHierarchy.isEffectivelyVisible(it, byId) &&
                    (state.meshes[it.objId]?.triangles?.isNotEmpty() == true)
            }
            if (otherSolids.isEmpty()) {
                _uiState.update { it.copy(toastMessage = "Add another 3D solid to run ${op.label}") }
            } else {
                _uiState.update {
                    it.copy(
                        pendingBooleanOp = if (it.pendingBooleanOp == op) null else op,
                        toastMessage = if (it.pendingBooleanOp == op) {
                            "Boolean cancelled"
                        } else {
                            "Tap 2nd solid in viewport to ${op.label}"
                        },
                    )
                }
            }
        } else {
            _uiState.update { it.copy(toastMessage = "Select a 3D solid first (or enable Multi)") }
        }
    }

    fun cancelPendingBoolean() {
        _uiState.update { it.copy(pendingBooleanOp = null) }
    }

    private fun executeMultiBoolean(solidIds: List<String>, op: BooleanOperation) {
        val state = _uiState.value
        if (state.isBooleanRunning || solidIds.size < 2) return
        val involved = solidIds.mapNotNull { id -> state.objects.firstOrNull { it.objId == id } }
        if (involved.size < 2) return

        if (involved.any { it.locked }) {
            _uiState.update {
                it.copy(
                    pendingBooleanOp = null,
                    toastMessage = "Unlock all selected solids before Boolean ${op.label}",
                )
            }
            return
        }

        val initialMesh = state.meshes[involved.first().objId] ?: return
        val partnerMeshes = involved.drop(1).mapNotNull { state.meshes[it.objId] }
        if (partnerMeshes.size != involved.size - 1) return

        _uiState.update { it.copy(isBooleanRunning = true, pendingBooleanOp = null) }

        viewModelScope.launch {
            val outcome = withContext(computeDispatcher) {
                try {
                    var currentDesc: CadObjectDescriptor? = null
                    var currentMesh = initialMesh
                    val baseObj = involved.first()
                    for ((idx, cutterMesh) in partnerMeshes.withIndex()) {
                        val out = geometryKernel.booleanOperation(
                            meshA = currentMesh,
                            meshB = cutterMesh,
                            operation = op,
                            resultId = "csg_${System.currentTimeMillis()}_$idx",
                            resultName = "${baseObj.name} (${op.label})".take(64),
                            colorHex = baseObj.colorHex,
                        )
                        if (out == null) {
                            return@withContext KernelOpOutcome.Failure(
                                "Boolean ${op.label} produced empty geometry — ensure solids overlap"
                            )
                        }
                        currentDesc = out
                        if (idx < partnerMeshes.lastIndex) {
                            currentMesh = MeshBuilder.buildMesh(out)
                        }
                    }
                    if (currentDesc != null) {
                        KernelOpOutcome.Success(currentDesc)
                    } else {
                        KernelOpOutcome.Failure("Boolean ${op.label} produced empty geometry — ensure solids overlap")
                    }
                } catch (limit: KernelLimitException) {
                    KernelOpOutcome.Failure(limit.message ?: "Boolean ${op.label} exceeded geometry limit")
                }
            }

            if (outcome is KernelOpOutcome.Failure) {
                _uiState.update {
                    it.copy(
                        isBooleanRunning = false,
                        pendingBooleanOp = null,
                        toastMessage = outcome.reason,
                    )
                }
                return@launch
            }
            val resultObj = (outcome as KernelOpOutcome.Success).value

            val parametricResult = resultObj.copy(
                parametricSpec = ParametricFeatureSpec(
                    featureId = "feat_${System.currentTimeMillis()}",
                    opKind = FeatureOpKind.BOOLEAN,
                    operationName = op.name,
                    sourceOperands = involved,
                )
            )
            val consumedIds = involved.map { it.objId }.toSet()
            _uiState.update {
                it.copy(
                    isBooleanRunning = false,
                    pendingBooleanOp = null,
                )
            }
            val applied = commitAsyncSceneEdit(
                expectedSources = involved,
                expectedSelectedIds = state.selectedIds,
                operationLabel = "Boolean ${op.label}",
                newSelectedIds = { listOf(parametricResult.objId) },
                buildNewObjects = { latest -> latest.filter { it.objId !in consumedIds } + parametricResult },
                toast = "Applied ${op.label} to ${involved.size} solids",
            )
            if (applied) {
                _uiState.update { it.copy(multiSelectMode = false) }
            }
        }
    }

    fun supportsEdgeBevel(obj: CadObjectDescriptor): Boolean = when (obj.kind) {
        CadKind.BOX, CadKind.CYLINDER, CadKind.CONE -> true
        CadKind.SKETCH_RECT,
        CadKind.SKETCH_CIRCLE,
        CadKind.SKETCH_POLYLINE,
        CadKind.SKETCH_ARC,
        CadKind.SKETCH_SPLINE -> obj.extrudeHeight > 0.02f
        else -> false
    }

    fun maxBevelFor(obj: CadObjectDescriptor): Float = EdgeBevelHandle.computeMaxBevelUnits(obj)

    fun setBevelSnapStepMm(stepMm: Float) {
        _uiState.update { it.copy(bevelSnapStepMm = stepMm.coerceIn(0.05f, 5f)) }
    }

    fun nudgeEdgeBevel(deltaMm: Float) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        if (!supportsEdgeBevel(target)) return
        val isFillet = state.activeTool != CadTool.CHAMFER
        val maxVal = maxBevelFor(target)
        val current = if (isFillet) target.filletRadius else target.chamferAmount
        val next = (current + deltaMm / CadKernelMath.UNITS_TO_MM).coerceIn(0f, maxVal)
        updateSelectedWithLivePreview(recordUndoNow = true) { obj ->
            if (isFillet) obj.copy(filletRadius = next, chamferAmount = 0f)
            else obj.copy(chamferAmount = next, filletRadius = 0f)
        }
    }

    fun captureUndoForSlider() {
        pushUndoSnapshot(_uiState.value.objects)
        _uiState.update {
            it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty())
        }
    }

    fun resetEdgeBevel() {
        updateSelectedWithLivePreview(recordUndoNow = true) { obj ->
            obj.copy(filletRadius = 0f, chamferAmount = 0f)
        }
    }

    fun beginEdgeBevelDrag(): Boolean {
        val state = _uiState.value
        val target = state.primarySelected ?: return false
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return false
        }
        if (!supportsEdgeBevel(target)) {
            _uiState.update {
                it.copy(toastMessage = "Edge fillet/chamfer supports boxes, cylinders, cones, and extrusions")
            }
            return false
        }
        bevelDragStartObj = target
        pushUndoSnapshot(state.objects)
        val startVal = if (state.activeTool == CadTool.FILLET) target.filletRadius else target.chamferAmount
        val label = if (state.activeTool == CadTool.FILLET) {
            String.format(Locale.US, "Fillet R %.1f mm", startVal * 10f)
        } else {
            String.format(Locale.US, "Chamfer %.1f mm", startVal * 10f)
        }
        _uiState.update {
            it.copy(
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                isDraggingEdgeBevel = true,
                gizmoDeltaLabel = label,
            )
        }
        return true
    }

    fun updateEdgeBevelDrag(totalDeltaPx: Float) {
        val startObj = bevelDragStartObj ?: return
        val state = _uiState.value
        val tool = state.activeTool
        if (tool != CadTool.FILLET && tool != CadTool.CHAMFER) return

        val isFillet = tool == CadTool.FILLET
        val startVal = if (isFillet) startObj.filletRadius else startObj.chamferAmount
        val maxVal = maxBevelFor(startObj)
        val pressureGain = if (state.stylusActive) {
            (0.45f + 0.65f * state.stylusPressure.coerceIn(0.15f, 1.0f))
        } else {
            1.0f
        }
        val raw = (startVal + (totalDeltaPx * pressureGain) / EdgeBevelHandle.DRAG_PX_PER_UNIT_DEFAULT).coerceIn(0f, maxVal)
        val snapped = EdgeBevelHandle.snapBevelUnits(
            rawUnits = raw,
            maxUnits = maxVal,
            stepMm = state.bevelSnapStepMm,
            snapEnabled = state.gridSnap,
        )

        val updated = if (isFillet) {
            startObj.copy(filletRadius = snapped, chamferAmount = 0f)
        } else {
            startObj.copy(chamferAmount = snapped, filletRadius = 0f)
        }
        val nextList = state.objects.map { if (it.objId == startObj.objId) updated else it }
        commitObjectsChange(nextList, state.selectedIds, recordUndo = false, liveInteractive = true)
        val label = if (isFillet) {
            "Fillet ${EdgeBevelHandle.formatLabel(true, snapped)}"
        } else {
            "Chamfer ${EdgeBevelHandle.formatLabel(false, snapped)}"
        }
        _uiState.update { it.copy(gizmoDeltaLabel = label) }
    }

    fun endEdgeBevelDrag() {
        bevelDragStartObj = null
        _uiState.update { it.copy(isDraggingEdgeBevel = false, gizmoDeltaLabel = null) }
        finalizeInteractiveDiagnostics()
    }

    fun updateSelectedWithLivePreview(
        recordUndoNow: Boolean = false,
        liveInteractive: Boolean = false,
        transform: (CadObjectDescriptor) -> CadObjectDescriptor,
    ) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }
        val updated = transform(target)
        val nextList = state.objects.map { if (it.objId == target.objId) updated else it }
        commitObjectsChange(
            newObjects = nextList,
            newSelectedIds = state.selectedIds,
            recordUndo = recordUndoNow,
            liveInteractive = liveInteractive,
        )
    }

    fun beginGizmoDrag(handle: GizmoHandle): Boolean {
        val state = _uiState.value
        val target = state.primarySelected ?: return false
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return false
        }
        dragStartObject = target
        val startMesh = state.meshes[target.objId]
        dragStartMeshCenter = if (target.kind == CadKind.GROUP) {
            SceneHierarchy.groupCentroid(target.objId, state.objects, state.meshes)
        } else {
            startMesh?.center ?: Vec3(target.posX, target.posY, target.posZ)
        }
        dragStartAnchors = if (target.kind == CadKind.GROUP) {
            listOf(dragStartMeshCenter)
        } else {
            CadGizmoMath.collectMoveAnchors(startMesh, dragStartMeshCenter)
        }

        val groupDescIds = if (target.kind == CadKind.GROUP) {
            SceneHierarchy.descendantIds(target.objId, state.objects)
        } else {
            emptySet()
        }
        dragGroupDescendantsStart = if (groupDescIds.isNotEmpty()) {
            state.objects.filter { it.objId in groupDescIds }.associateBy { it.objId }
        } else {
            emptyMap()
        }

        // Precompute distinct vertices of other visible geometry objects + origin for fast 60fps vertex snapping
        val targets = mutableListOf(Vec3.ZERO)
        for (obj in state.objects) {
            if (!obj.kind.isGeometryKind ||
                !SceneHierarchy.isEffectivelyVisible(obj, byId) ||
                obj.objId == target.objId ||
                obj.objId in groupDescIds
            ) {
                continue
            }
            val mesh = state.meshes[obj.objId] ?: continue
            targets.addAll(CadMeasurement.collectDistinctVertices(mesh))
        }
        dragTargetVertices = targets

        pushUndoSnapshot(state.objects)
        val mappedAxis = when (handle) {
            GizmoHandle.AXIS_X -> TransformAxis.X
            GizmoHandle.AXIS_Y -> TransformAxis.Y
            GizmoHandle.AXIS_Z -> TransformAxis.Z
            GizmoHandle.CENTER -> TransformAxis.ALL
            else -> state.activeAxis
        }
        _uiState.update {
            it.copy(
                activeGizmoHandle = handle,
                activeAxis = mappedAxis,
                snapIndicator = null,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        return true
    }

    fun updateGizmoDrag(
        downPos: Offset,
        currentPos: Offset,
        viewportW: Float,
        viewportH: Float,
    ) {
        val startObj = dragStartObject ?: return
        val state = _uiState.value
        val handle = state.activeGizmoHandle
        if (handle == GizmoHandle.NONE) return

        val result = CadGizmoMath.applyDrag(
            startObj = startObj,
            center = dragStartMeshCenter,
            handle = handle,
            tool = state.activeTool,
            camera = state.camera,
            downPos = downPos,
            currentPos = currentPos,
            viewportW = viewportW,
            viewportH = viewportH,
            gridSnap = state.gridSnap,
            moveSnapMm = state.moveSnapMm,
            rotateSnapDeg = state.rotateSnapDeg,
            scaleSnapStep = state.scaleSnapStep,
            vertexSnap = state.vertexSnap,
            axisSnapEnabled = state.axisSnapEnabled,
            snapTargetVertices = dragTargetVertices,
            sourceAnchors = dragStartAnchors,
        )
        val nextList = if (startObj.kind == CadKind.GROUP && state.activeTool == CadTool.MOVE) {
            val dx = result.descriptor.posX - startObj.posX
            val dy = result.descriptor.posY - startObj.posY
            val dz = result.descriptor.posZ - startObj.posZ
            state.objects.map { obj ->
                when {
                    obj.objId == startObj.objId -> result.descriptor
                    obj.objId in dragGroupDescendantsStart -> {
                        val orig = dragGroupDescendantsStart.getValue(obj.objId)
                        orig.copy(
                            posX = orig.posX + dx,
                            posY = orig.posY + dy,
                            posZ = orig.posZ + dz,
                        )
                    }
                    else -> obj
                }
            }
        } else {
            state.objects.map { if (it.objId == startObj.objId) result.descriptor else it }
        }
        commitObjectsChange(nextList, state.selectedIds, recordUndo = false, liveInteractive = true)
        _uiState.update {
            it.copy(
                gizmoDeltaLabel = result.deltaLabel,
                snapIndicator = result.snapIndicator,
            )
        }
    }

    fun endGizmoDrag() {
        dragStartObject = null
        dragStartAnchors = emptyList()
        dragTargetVertices = emptyList()
        dragGroupDescendantsStart = emptyMap()
        _uiState.update {
            it.copy(
                activeGizmoHandle = GizmoHandle.NONE,
                gizmoDeltaLabel = null,
                snapIndicator = null,
            )
        }
        finalizeInteractiveDiagnostics()
    }

    fun toggleObjectVisibility(objId: String) {
        val state = _uiState.value
        val next = state.objects.map {
            if (it.objId == objId) it.copy(visible = !it.visible) else it
        }
        commitObjectsChange(next, state.selectedIds)
    }

    fun toggleObjectLock(objId: String) {
        val state = _uiState.value
        val next = state.objects.map {
            if (it.objId == objId) it.copy(locked = !it.locked) else it
        }
        commitObjectsChange(next, state.selectedIds)
    }

    fun renameObject(objId: String, newName: String) {
        val safe = newName.trim().take(64)
        if (safe.isEmpty()) return
        val state = _uiState.value
        val next = state.objects.map {
            if (it.objId == objId) it.copy(name = safe) else it
        }
        commitObjectsChange(next, state.selectedIds)
    }

    fun setObjectColor(objId: String, colorHex: Long) {
        val state = _uiState.value
        val next = state.objects.map {
            if (it.objId == objId) it.copy(colorHex = colorHex) else it
        }
        commitObjectsChange(next, state.selectedIds)
    }

    fun createTextSketch(text: String, sizeMm: Float) {
        val clean = text.trim().ifBlank { "FORMIA" }.take(32)
        val clampedMm = sizeMm.coerceIn(5f, 60f)
        val state = _uiState.value
        val frame = state.activeSketchFrame
        val selected = state.primarySelected
        if (selected != null && selected.kind == CadKind.SKETCH_TEXT) {
            updateSelectedWithLivePreview(recordUndoNow = true) { obj ->
                obj.copy(sketchText = clean, textSizeMm = clampedMm, name = "Text: $clean".take(64))
            }
            _uiState.update { it.copy(sketchTextDraft = clean, sketchTextSizeMm = clampedMm) }
            return
        }
        val activeGroupId = selected?.takeIf { it.kind == CadKind.GROUP }?.objId
        val newObj = CadObjectDescriptor(
            objId = "text_${System.currentTimeMillis()}",
            name = "Text: $clean".take(64),
            kind = CadKind.SKETCH_TEXT,
            parentId = activeGroupId,
            posX = frame.originX,
            posY = frame.originY + 0.01f,
            posZ = frame.originZ,
            sketchText = clean,
            textSizeMm = clampedMm,
            extrudeHeight = 0.4f,
            sketchPlane = state.sketchPlane,
            customPlaneFrame = state.customSketchPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f),
            colorHex = 0xFF22D3EEL,
        )
        _uiState.update {
            it.copy(
                sketchTextDraft = clean,
                sketchTextSizeMm = clampedMm,
                activeTool = CadTool.EXTRUDE,
            )
        }
        commitObjectsChange(
            newObjects = state.objects + newObj,
            newSelectedIds = listOf(newObj.objId),
            toast = "Stamped \"$clean\" — adjust Extrude or bevel",
        )
    }

    fun revolveSelected(angleDeg: Float = 360f, axis: String = "Y") {
        val state = _uiState.value
        val selected = state.primarySelected
        if (selected != null && selected.kind == CadKind.REVOLVE) {
            updateSelectedWithLivePreview(recordUndoNow = true) { obj ->
                obj.copy(
                    revolveAngleDeg = angleDeg.coerceIn(10f, 360f),
                    revolveAxis = if (axis == "X") "X" else "Y",
                )
            }
            return
        }
        if (selected != null && selected.kind.isSketchKind && selected.kind != CadKind.SKETCH_TEXT) {
            val pts2D = ParametricSketchLinkEngine.extractRevolveProfile2D(selected)
            val revObj = CadObjectDescriptor(
                objId = "revolve_${System.currentTimeMillis()}",
                name = "${selected.name} Revolve".take(64),
                kind = CadKind.REVOLVE,
                parentId = selected.parentId,
                posX = 0f,
                posY = max(0.6f, selected.posY),
                posZ = 0f,
                revolveAngleDeg = angleDeg.coerceIn(10f, 360f),
                revolveAxis = if (axis == "X") "X" else "Y",
                sketchPoints = pts2D,
                colorHex = 0xFFF59E0BL,
                parametricSpec = ParametricSketchLinkEngine.createRevolveLinkSpec(selected, angleDeg, axis),
            )
            commitObjectsChange(
                newObjects = state.objects + revObj,
                newSelectedIds = listOf(revObj.objId),
                toast = "Linked Revolve of ${selected.name} (${angleDeg.toInt()}° around $axis)",
            )
            return
        }
        spawnPrimitive(CadKind.REVOLVE)
    }

    fun loftSelectedSketches() {
        val state = _uiState.value
        val sketchObjs = state.selectedSketchIds.mapNotNull { id ->
            state.objects.firstOrNull { it.objId == id && it.kind != CadKind.SKETCH_TEXT }
        }
        if (sketchObjs.size >= 2) {
            val loops = sketchObjs.mapNotNull { sk ->
                ParametricSketchLinkEngine.extractWorldLoop3D(sk).takeIf { it.size >= 3 }
                    ?: state.meshes[sk.objId]?.sketchLoops?.firstOrNull()?.takeIf { it.size >= 3 }
            }.sortedBy { ring -> ring.map { it.y }.average() }
            if (loops.size >= 2) {
                val loftObj = CadObjectDescriptor(
                    objId = "loft_${System.currentTimeMillis()}",
                    name = "Loft (${loops.size} sections)",
                    kind = CadKind.LOFT,
                    parentId = sketchObjs.first().parentId,
                    surfacingData = SurfacingBuilders.packLoftSections(loops),
                    colorHex = 0xFF38BDF8L,
                    parametricSpec = ParametricSketchLinkEngine.createLoftLinkSpec(sketchObjs),
                )
                commitObjectsChange(
                    newObjects = state.objects + loftObj,
                    newSelectedIds = listOf(loftObj.objId),
                    toast = "Linked Loft from ${loops.size} sketches",
                )
                return
            }
        }
        val single = sketchObjs.firstOrNull()
        if (single != null) {
            val baseLoop = ParametricSketchLinkEngine.extractWorldLoop3D(single).takeIf { it.size >= 3 }
                ?: state.meshes[single.objId]?.sketchLoops?.firstOrNull()
            if (baseLoop != null && baseLoop.size >= 3) {
                val cx = baseLoop.map { it.x }.average().toFloat()
                val cy = baseLoop.map { it.y }.average().toFloat()
                val cz = baseLoop.map { it.z }.average().toFloat()
                val topHeight = max(1.0f, single.extrudeHeight.takeIf { it > 0.2f } ?: 1.8f)
                val topLoop = baseLoop.map { p ->
                    Vec3(cx + (p.x - cx) * 0.65f, cy + topHeight, cz + (p.z - cz) * 0.65f)
                }
                val loftObj = CadObjectDescriptor(
                    objId = "loft_${System.currentTimeMillis()}",
                    name = "${single.name} Loft".take(64),
                    kind = CadKind.LOFT,
                    parentId = single.parentId,
                    surfacingData = SurfacingBuilders.packLoftSections(listOf(baseLoop, topLoop)),
                    colorHex = 0xFF38BDF8L,
                    parametricSpec = ParametricSketchLinkEngine.createLoftLinkSpec(listOf(single)),
                )
                commitObjectsChange(
                    newObjects = state.objects + loftObj,
                    newSelectedIds = listOf(loftObj.objId),
                    toast = "Linked Loft from ${single.name}",
                )
                return
            }
        }
        spawnPrimitive(CadKind.LOFT)
    }

    fun sweepSelected() {
        val state = _uiState.value
        val selected = state.primarySelected
        if (selected != null && selected.kind.isSketchKind && selected.kind != CadKind.SKETCH_TEXT) {
            val sec = ParametricSketchLinkEngine.extractSweepSection2D(selected)
            val rail = listOf(
                -1.4f, 0.3f, 0f,
                -0.5f, 1.3f, 0.35f,
                0.5f, 1.3f, -0.35f,
                1.4f, 0.3f, 0f,
            )
            val sweepObj = CadObjectDescriptor(
                objId = "sweep_${System.currentTimeMillis()}",
                name = "${selected.name} Sweep".take(64),
                kind = CadKind.SWEEP,
                parentId = selected.parentId,
                sketchPoints = sec,
                surfacingData = rail,
                colorHex = 0xFF34D399L,
                parametricSpec = ParametricSketchLinkEngine.createSweepLinkSpec(selected),
            )
            commitObjectsChange(
                newObjects = state.objects + sweepObj,
                newSelectedIds = listOf(sweepObj.objId),
                toast = "Linked Sweep of ${selected.name}",
            )
            return
        }
        spawnPrimitive(CadKind.SWEEP)
    }

    fun refreshManufacturabilityReport(): ManufacturabilityReport? {
        val state = _uiState.value
        val report = ManufacturabilityEngine.analyzeSelectionOrScene(
            state.objects,
            state.meshes,
            state.selectedIds,
            processMode = state.mfgProcessMode,
        )
        _uiState.update { it.copy(manufacturabilityReport = report) }
        return report
    }

    fun toggleOverhangHeatmap() {
        _uiState.update { cur ->
            val next = !cur.showOverhangHeatmap
            val report = cur.manufacturabilityReport
                ?: ManufacturabilityEngine.analyzeSelectionOrScene(
                    cur.objects,
                    cur.meshes,
                    cur.selectedIds,
                    processMode = cur.mfgProcessMode,
                )
            cur.copy(
                showOverhangHeatmap = next,
                manufacturabilityReport = report,
                toastMessage = if (next) {
                    "${cur.mfgProcessMode.label} overhang heatmap ON (>${cur.mfgProcessMode.overhangThresholdDeg.toInt()}°)"
                } else {
                    "Overhang heatmap OFF"
                },
            )
        }
    }

    fun toggleMfgProcessMode() {
        val cur = _uiState.value
        val nextMode = if (cur.mfgProcessMode == MfgProcessMode.FDM) MfgProcessMode.CNC else MfgProcessMode.FDM
        val report = ManufacturabilityEngine.analyzeSelectionOrScene(
            cur.objects,
            cur.meshes,
            cur.selectedIds,
            processMode = nextMode,
        )
        _uiState.update {
            it.copy(
                mfgProcessMode = nextMode,
                manufacturabilityReport = report,
                toastMessage = "Manufacturability mode: ${nextMode.label} (wall ≥ ${nextMode.minWallMm}mm, ovh > ${nextMode.overhangThresholdDeg.toInt()}°)",
            )
        }
    }

    fun jumpToTimelineIndex(targetIndex: Int) {
        val cur = _uiState.value
        val entries = cur.timelineEntries
        if (targetIndex !in entries.indices) return
        val entry = entries[targetIndex]
        val prevCursor = cur.timelineCursor
        if (targetIndex == prevCursor) return

        // Keep undoStack / redoStack aligned with the chosen timeline point
        if (targetIndex < prevCursor) {
            if (prevCursor in entries.indices) {
                redoStack.addLast(cur.objects)
                for (i in (prevCursor - 1) downTo (targetIndex + 1)) {
                    redoStack.addLast(entries[i].snapshotObjects)
                    if (undoStack.isNotEmpty()) undoStack.removeLast()
                }
                if (undoStack.isNotEmpty()) undoStack.removeLast()
            }
        } else {
            val start = if (prevCursor < 0) 0 else prevCursor + 1
            for (i in start..targetIndex) {
                undoStack.addLast(if (i == prevCursor + 1) cur.objects else entries[i - 1].snapshotObjects)
                if (redoStack.isNotEmpty()) redoStack.removeLast()
            }
        }

        val targetObjs = entry.snapshotObjects
        val validIds = targetObjs.mapTo(HashSet(targetObjs.size)) { it.objId }
        val nextSelected = entry.snapshotSelectedIds.filter { it in validIds }
        val meshes = rebuildChangedMeshes(cur.objects, cur.meshes, targetObjs)
        val diagnostics = CadKernelMath.inspectScene(targetObjs, meshes)
        val mfgReport = ManufacturabilityEngine.analyzeSelectionOrScene(
            targetObjs,
            meshes,
            nextSelected,
            processMode = cur.mfgProcessMode,
        )
        isDirty = true
        _uiState.update {
            it.copy(
                objects = targetObjs,
                meshes = meshes,
                selectedIds = nextSelected,
                sceneDiagnostics = diagnostics,
                manufacturabilityReport = mfgReport,
                timelineCursor = targetIndex,
                sectionResult = computeSectionIfActive(targetObjs, meshes, it.sectionEnabled, it.sectionAxis, it.sectionOffsetUnits),
                measurePicks = emptyList(),
                measureReadout = null,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                syncStatus = CloudSyncStatus.DIRTY,
                toastMessage = "Jumped to #${entry.stepNumber}: ${entry.label}",
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun applyConstraintInspectorDimension(
        targetSketchId: String,
        edgeIndex: Int,
        value: Float,
        kind: LiveDimensionKind,
        lockConstraint: Boolean = true,
    ) {
        val state = _uiState.value
        val target = state.objects.firstOrNull { it.objId == targetSketchId } ?: return
        if (!target.kind.isSketchKind || target.kind == CadKind.SKETCH_TEXT) return
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }
        val updated = SketchProEngine.applyLiveDimensionEdit(
            obj = target,
            edgeIndex = edgeIndex,
            kind = kind,
            value = value,
            lockConstraint = lockConstraint,
        )
        val unitLabel = when (kind) {
            LiveDimensionKind.ANGLE_DEG -> "${value.toInt()}°"
            LiveDimensionKind.DIAMETER_MM -> "Ø${SketchProEngine.formatMmCompact(value)}"
            else -> SketchProEngine.formatMmCompact(value)
        }
        val next = state.objects.map { if (it.objId == target.objId) updated else it }
        commitObjectsChange(
            newObjects = next,
            newSelectedIds = state.selectedIds,
            toast = "${target.name}: $unitLabel",
        )
    }

    fun selectLinkedSourceSketch(): Boolean {
        val state = _uiState.value
        val selected = state.primarySelected ?: return false
        val srcId = ParametricSketchLinkEngine.sourceSketchIdsOf(selected).firstOrNull() ?: return false
        val src = state.objects.firstOrNull { it.objId == srcId } ?: return false
        _uiState.update {
            it.copy(
                selectedIds = listOf(src.objId),
                activeTool = CadTool.SKETCH_DIM,
                manufacturabilityReport = ManufacturabilityEngine.analyzeSelectionOrScene(
                    it.objects,
                    it.meshes,
                    listOf(src.objId),
                    processMode = it.mfgProcessMode,
                ),
                toastMessage = "Editing linked sketch \"${src.name}\"",
            )
        }
        return true
    }

    fun selectFirstLinkedSolid(): Boolean {
        val state = _uiState.value
        val selected = state.primarySelected ?: return false
        val solid = ParametricSketchLinkEngine.linkedSolidsForSketch(selected.objId, state.objects).firstOrNull()
            ?: return false
        _uiState.update {
            it.copy(
                selectedIds = listOf(solid.objId),
                manufacturabilityReport = ManufacturabilityEngine.analyzeSelectionOrScene(
                    it.objects,
                    it.meshes,
                    listOf(solid.objId),
                    processMode = it.mfgProcessMode,
                ),
                toastMessage = "Selected linked solid \"${solid.name}\"",
            )
        }
        return true
    }

    fun unlinkSelectedSolid(): Boolean {
        val state = _uiState.value
        val selected = state.primarySelected ?: return false
        if (!ParametricSketchLinkEngine.isLinkedSolid(selected)) return false
        val unlinked = ParametricSketchLinkEngine.unlinkSolid(selected)
        commitObjectsChange(
            newObjects = state.objects.map { if (it.objId == selected.objId) unlinked else it },
            newSelectedIds = listOf(selected.objId),
            toast = "Unlinked \"${selected.name}\" (now static solid)",
        )
        return true
    }

    fun rebuildLinkedSolidsNow() {
        val state = _uiState.value
        val res = ParametricSketchLinkEngine.propagateSketchLinks(state.objects, state.objects, forceAll = true)
        if (res.rebuiltSolidIds.isEmpty()) {
            _uiState.update { it.copy(toastMessage = "No linked sketch-to-solid objects found") }
            return
        }
        commitObjectsChange(
            newObjects = res.updatedObjects,
            newSelectedIds = state.selectedIds,
            recordUndo = false,
            toast = "Rebuilt ${res.rebuiltSolidIds.size} linked solid${if (res.rebuiltSolidIds.size == 1) "" else "s"}",
        )
    }

    fun applySketchBoolean2D(op: BooleanOperation) {
        val state = _uiState.value
        val sketchIds = state.selectedSketchIds
        if (sketchIds.size < 2) {
            _uiState.update { it.copy(toastMessage = "Select 2 coplanar 2D sketches to run 2D ${op.label}") }
            return
        }
        val aObj = state.objects.firstOrNull { it.objId == sketchIds[0] } ?: return
        val bObj = state.objects.firstOrNull { it.objId == sketchIds[1] } ?: return
        val frame = state.activeSketchFrame

        fun objToPoly2D(o: CadObjectDescriptor): List<Vec2> {
            val mesh = state.meshes[o.objId]
            val loop = mesh?.sketchLoops?.firstOrNull()
            if (loop != null && loop.size >= 3) {
                return loop.map { frame.toPlane2D(it) }
            }
            return emptyList()
        }

        val polyA = objToPoly2D(aObj)
        val polyB = objToPoly2D(bObj)
        if (polyA.size < 3 || polyB.size < 3) return

        val res = PolyBool2D.execute(polyA, polyB, op)
        val primaryOuter = res.outers.firstOrNull()
        if (primaryOuter == null || primaryOuter.size < 3) {
            _uiState.update { it.copy(toastMessage = "2D ${op.label} produced empty region") }
            return
        }
        val c2 = primaryOuter.fold(Vec2(0f, 0f)) { acc, p -> acc + p } * (1f / primaryOuter.size)
        val center3 = frame.toWorld3D(c2)
        val outerFlat = primaryOuter.flatMap { listOf(it.u - c2.u, it.v - c2.v) }
        val holesFlat = res.holes.map { h -> h.flatMap { listOf(it.u - c2.u, it.v - c2.v) } }

        val combined = CadObjectDescriptor(
            objId = "poly2d_${System.currentTimeMillis()}",
            name = "${aObj.name} 2D ${op.label}".take(64),
            kind = CadKind.SKETCH_POLYLINE,
            sketchPlane = state.sketchPlane,
            customPlaneFrame = state.customSketchPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f),
            posX = center3.x,
            posY = center3.y,
            posZ = center3.z,
            sketchPoints = outerFlat,
            holeLoops = holesFlat,
            extrudeHeight = max(aObj.extrudeHeight, bObj.extrudeHeight),
            colorHex = 0xFF22D3EEL,
        )
        val consumed = setOf(aObj.objId, bObj.objId)
        commitObjectsChange(
            newObjects = state.objects.filter { it.objId !in consumed } + combined,
            newSelectedIds = listOf(combined.objId),
            toast = "2D ${op.label} applied (${res.holes.size} hole loop${if (res.holes.size == 1) "" else "s"})",
        )
    }

    fun toggleSectionView() {
        _uiState.update { state ->
            val nextEnabled = !state.sectionEnabled
            state.copy(
                sectionEnabled = nextEnabled,
                sectionResult = computeSectionIfActive(
                    state.objects,
                    state.meshes,
                    nextEnabled,
                    state.sectionAxis,
                    state.sectionOffsetUnits,
                ),
                toastMessage = if (nextEnabled) "Section Cut ON (${state.sectionAxis.label})" else "Section Cut OFF",
            )
        }
    }

    fun setSectionAxis(axis: SectionAxis) {
        _uiState.update { state ->
            state.copy(
                sectionEnabled = true,
                sectionAxis = axis,
                sectionResult = computeSectionIfActive(
                    state.objects,
                    state.meshes,
                    true,
                    axis,
                    state.sectionOffsetUnits,
                ),
            )
        }
    }

    fun setSectionOffsetMm(offsetMm: Float) {
        val units = (offsetMm / CadKernelMath.UNITS_TO_MM).coerceIn(-6f, 6f)
        _uiState.update { state ->
            state.copy(
                sectionEnabled = true,
                sectionOffsetUnits = units,
                sectionResult = computeSectionIfActive(
                    state.objects,
                    state.meshes,
                    true,
                    state.sectionAxis,
                    units,
                ),
            )
        }
    }

    fun applyNumericTransform(axis: TransformAxis, value: Float) {
        val tool = _uiState.value.activeTool
        updateSelectedWithLivePreview(recordUndoNow = true) { obj ->
            when (tool) {
                CadTool.MOVE -> {
                    val units = value / CadKernelMath.UNITS_TO_MM
                    when (axis) {
                        TransformAxis.X -> obj.copy(posX = units)
                        TransformAxis.Z -> obj.copy(posZ = units)
                        else -> obj.copy(posY = units)
                    }
                }
                CadTool.ROTATE -> when (axis) {
                    TransformAxis.X -> obj.copy(rotX = value % 360f)
                    TransformAxis.Z -> obj.copy(rotZ = value % 360f)
                    else -> obj.copy(rotY = value % 360f)
                }
                CadTool.SCALE -> {
                    val s = value.coerceIn(0.15f, 6f)
                    when (axis) {
                        TransformAxis.ALL -> obj.copy(scaleX = s, scaleY = s, scaleZ = s)
                        TransformAxis.X -> obj.copy(scaleX = s)
                        TransformAxis.Y -> obj.copy(scaleY = s)
                        TransformAxis.Z -> obj.copy(scaleZ = s)
                    }
                }
                else -> obj
            }
        }
    }

    fun duplicateSelected() {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        if (target.kind == CadKind.GROUP) {
            _uiState.update { it.copy(toastMessage = "Duplicate individual items or create a new group") }
            return
        }
        if (state.objects.size >= CadProjectRepository.MAX_SCENE_OBJECTS) {
            _uiState.update {
                it.copy(toastMessage = "Scene limit reached (${CadProjectRepository.MAX_SCENE_OBJECTS} objects)")
            }
            return
        }
        val copy = target.copy(
            objId = "dup_${System.currentTimeMillis()}",
            name = "${target.name.take(56)} Copy",
            posX = target.posX + 0.5f,
            posZ = target.posZ + 0.5f,
            locked = false,
        )
        commitObjectsChange(
            newObjects = state.objects + copy,
            newSelectedIds = listOf(copy.objId),
            toast = "Duplicated ${target.name}",
        )
    }

    fun deleteObject(objId: String) {
        val state = _uiState.value
        val byId = state.objects.associateBy { it.objId }
        val target = byId[objId] ?: return
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "Unlock \"${target.name}\" before deleting") }
            return
        }
        val next = state.objects
            .filter { it.objId != objId }
            .map { obj ->
                if (target.kind == CadKind.GROUP && obj.parentId == objId) {
                    obj.copy(parentId = target.parentId)
                } else {
                    obj
                }
            }
        commitObjectsChange(
            newObjects = next,
            newSelectedIds = state.selectedIds - objId,
            toast = if (target.kind == CadKind.GROUP) {
                "Ungrouped & removed ${target.name}"
            } else {
                "Removed ${target.name}"
            },
        )
    }

    fun updateStylusState(active: Boolean, pressure: Float) {
        val clamped = pressure.coerceIn(0.1f, 1.0f)
        val cur = _uiState.value
        if (cur.stylusActive != active || abs(cur.stylusPressure - clamped) > 0.04f) {
            _uiState.update { it.copy(stylusActive = active, stylusPressure = clamped) }
        }
    }

    private fun launchCloudConflictInspection(project: CadProject, remoteRev: String) {
        viewModelScope.launch {
            val remoteObjs = repository.loadProjectObjects(currentUserId, project).getOrNull()
                ?: return@launch
            val curObjs = _uiState.value.objects
            val localById = curObjs.associateBy { it.objId }
            val remoteById = remoteObjs.associateBy { it.objId }

            val addedInCloud = remoteObjs.filter { it.objId !in localById }
            val removedInCloud = curObjs.filter { it.objId !in remoteById }
            val modifiedInBoth = remoteObjs.filter { r ->
                val l = localById[r.objId]
                l != null && l != r
            }
            val conflict = CloudSyncConflict(
                remoteRevision = remoteRev,
                remoteProject = project,
                remoteObjects = remoteObjs,
                addedInCloud = addedInCloud,
                modifiedInBoth = modifiedInBoth,
                removedInCloud = removedInCloud,
            )
            _uiState.update {
                it.copy(
                    cloudConflict = conflict,
                    toastMessage = "Remote cloud revision detected — resolve conflict",
                )
            }
        }
    }

    fun resolveConflictKeepLocal() {
        val conflict = _uiState.value.cloudConflict ?: return
        lastNotifiedRemoteRevision = conflict.remoteRevision
        _uiState.update { it.copy(cloudConflict = null) }
        saveNow(showToast = true)
    }

    fun resolveConflictLoadCloud() {
        val conflict = _uiState.value.cloudConflict ?: return
        val latest = _uiState.value
        pushUndoSnapshot(latest.objects)
        autoSaveJob?.cancel()
        pendingResave = false
        isDirty = false
        val newMeshes = rebuildChangedMeshes(latest.objects, latest.meshes, conflict.remoteObjects)
        val diagnostics = CadKernelMath.inspectScene(conflict.remoteObjects, newMeshes)
        val project = conflict.remoteProject
        lastSyncedRevision = conflict.remoteRevision
        lastNotifiedRemoteRevision = conflict.remoteRevision
        lastCloudChunkCount = project.chunkCount
        val validIds = conflict.remoteObjects.mapTo(HashSet(conflict.remoteObjects.size)) { it.objId }
        _uiState.update {
            it.copy(
                projectName = project.name,
                objects = conflict.remoteObjects,
                meshes = newMeshes,
                sceneDiagnostics = diagnostics,
                sectionResult = computeSectionIfActive(
                    conflict.remoteObjects,
                    newMeshes,
                    it.sectionEnabled,
                    it.sectionAxis,
                    it.sectionOffsetUnits,
                ),
                selectedIds = it.selectedIds.filter { id -> id in validIds },
                shadingMode = project.parsedShadingMode(),
                matcapPreset = project.parsedMatcapPreset(),
                gridSnap = project.gridSnap,
                camera = it.camera.copy(orthographic = project.orthographic),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                syncStatus = if (isCloudBacked) CloudSyncStatus.SYNCED else CloudSyncStatus.LOCAL_SAVED,
                cloudConflict = null,
                toastMessage = "Loaded cloud revision (Undo available)",
            )
        }
        persistLocalDraftAsync(unsynced = false)
    }

    fun resolveConflictMergeBoth() {
        val state = _uiState.value
        val conflict = state.cloudConflict ?: return
        val merged = state.objects.toMutableList()
        val existingIds = merged.mapTo(HashSet(merged.size + conflict.remoteObjects.size)) { it.objId }

        for (added in conflict.addedInCloud) {
            if (merged.size >= CadProjectRepository.MAX_SCENE_OBJECTS) break
            val nextId = if (added.objId in existingIds) {
                "${added.objId}_cloud_${System.currentTimeMillis()}"
            } else {
                added.objId
            }
            existingIds.add(nextId)
            merged.add(added.copy(objId = nextId))
        }
        for (mod in conflict.modifiedInBoth) {
            if (merged.size >= CadProjectRepository.MAX_SCENE_OBJECTS) break
            val nextId = "${mod.objId}_cloud_${System.currentTimeMillis()}"
            existingIds.add(nextId)
            merged.add(
                mod.copy(
                    objId = nextId,
                    name = "${mod.name.take(54)} (Cloud)",
                    posX = mod.posX + 0.6f,
                )
            )
        }

        lastNotifiedRemoteRevision = conflict.remoteRevision
        _uiState.update { it.copy(cloudConflict = null) }
        commitObjectsChange(
            newObjects = merged,
            newSelectedIds = state.selectedIds,
            toast = "Merged local & cloud objects",
        )
        saveNow(showToast = true)
    }

    fun addSketchConstraint(
        kind: SketchConstraintKind,
        edgeA: Int = 0,
        edgeB: Int = -1,
        targetMm: Float = 0f,
    ) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        if (!target.kind.isSketchKind || target.kind == CadKind.SKETCH_TEXT) {
            _uiState.update { it.copy(toastMessage = "Select a 2D sketch to apply geometric constraints") }
            return
        }
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }

        val resolvedMm = if (targetMm > 0.1f) {
            targetMm
        } else {
            val dims = SketchConstraintSolver.extractSegmentDimensions(target, state.meshes[target.objId])
            when (kind) {
                SketchConstraintKind.FIXED_RADIUS -> CadUnits.toMm(target.radius).coerceAtLeast(1f)
                SketchConstraintKind.FIXED_LENGTH ->
                    dims.firstOrNull { it.edgeIndex == edgeA }?.lengthMm
                        ?: dims.firstOrNull()?.lengthMm
                        ?: 20f
                else -> 0f
            }
        }

        val constraint = SketchConstraint(
            id = "sc_${System.currentTimeMillis()}",
            kind = kind,
            edgeA = edgeA,
            edgeB = edgeB,
            targetMm = resolvedMm,
        )
        val filtered = target.sketchConstraints.filterNot {
            it.kind == kind && it.edgeA == edgeA && it.edgeB == edgeB
        }
        val withConstraint = target.copy(sketchConstraints = filtered + constraint)
        val solved = SketchConstraintSolver.solve(withConstraint)
        val next = state.objects.map { if (it.objId == target.objId) solved else it }
        commitObjectsChange(
            newObjects = next,
            newSelectedIds = state.selectedIds,
            toast = "Applied ${kind.label} constraint (${kind.shortBadge})",
        )
    }

    fun removeSketchConstraint(constraintId: String) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        val nextConstraints = target.sketchConstraints.filterNot { it.id == constraintId }
        val updated = target.copy(sketchConstraints = nextConstraints)
        val next = state.objects.map { if (it.objId == target.objId) updated else it }
        commitObjectsChange(
            newObjects = next,
            newSelectedIds = state.selectedIds,
            toast = "Removed constraint",
        )
    }

    fun clearSketchConstraints() {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        if (target.sketchConstraints.isEmpty()) return
        val next = state.objects.map {
            if (it.objId == target.objId) it.copy(sketchConstraints = emptyList()) else it
        }
        commitObjectsChange(
            newObjects = next,
            newSelectedIds = state.selectedIds,
            toast = "Cleared sketch constraints",
        )
    }

    fun selectSketchEdge(edgeIndex: Int) {
        _uiState.update { it.copy(selectedSketchEdgeIndex = edgeIndex.coerceAtLeast(0)) }
    }

    fun applyLiveSketchDimension(
        edgeIndex: Int,
        value: Float,
        kind: LiveDimensionKind,
        lockConstraint: Boolean = true,
    ) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        if (!target.kind.isSketchKind || target.kind == CadKind.SKETCH_TEXT) return
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }

        val updated = SketchProEngine.applyLiveDimensionEdit(
            obj = target,
            edgeIndex = edgeIndex,
            kind = kind,
            value = value,
            lockConstraint = lockConstraint,
        )
        val unitLabel = when (kind) {
            LiveDimensionKind.ANGLE_DEG -> "${value.toInt()}°"
            LiveDimensionKind.DIAMETER_MM -> "Ø${SketchProEngine.formatMmCompact(value)}"
            else -> SketchProEngine.formatMmCompact(value)
        }
        val next = state.objects.map { if (it.objId == target.objId) updated else it }
        commitObjectsChange(
            newObjects = next,
            newSelectedIds = state.selectedIds,
            toast = if (lockConstraint && kind != LiveDimensionKind.ANGLE_DEG) "Dimension locked: $unitLabel" else "Updated dimension: $unitLabel",
        )
        _uiState.update { it.copy(selectedSketchEdgeIndex = edgeIndex.coerceAtLeast(0)) }
    }

    fun offsetSelectedSketch(offsetMm: Float, keepOriginal: Boolean = true) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        if (!target.kind.isSketchKind || target.kind == CadKind.SKETCH_TEXT) {
            _uiState.update { it.copy(toastMessage = "Select a 2D sketch to apply offset") }
            return
        }
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }
        val newId = if (keepOriginal) "off_${System.currentTimeMillis()}" else target.objId
        val offsetObj = SketchProEngine.createOffsetSketch(target, offsetMm, newId)
        if (offsetObj == null) {
            _uiState.update { it.copy(toastMessage = "Offset collapses profile below minimum printable size (0.6mm)") }
            return
        }
        val nextObjects = if (keepOriginal) {
            state.objects + offsetObj
        } else {
            state.objects.map { if (it.objId == target.objId) offsetObj else it }
        }
        val sign = if (offsetMm >= 0f) "+" else ""
        commitObjectsChange(
            newObjects = nextObjects,
            newSelectedIds = listOf(offsetObj.objId),
            toast = "2D Offset ${sign}${offsetMm}mm${if (keepOriginal) " (new loop)" else ""}",
        )
    }

    fun filletSelectedSketchCorners(radiusMm: Float) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        if (!target.kind.isSketchKind || target.kind == CadKind.SKETCH_TEXT || target.kind == CadKind.SKETCH_CIRCLE) {
            _uiState.update { it.copy(toastMessage = "Select a rectangular or polygonal 2D sketch") }
            return
        }
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }
        val pts = SketchProEngine.extractLocalPoints2D(target)
        val filleted = SketchProEngine.filletPolygon2D(pts, CadUnits.fromMm(radiusMm))
        if (filleted == null) {
            _uiState.update { it.copy(toastMessage = "Corner radius too large for selected sketch") }
            return
        }
        val updated = target.copy(
            kind = CadKind.SKETCH_POLYLINE,
            sketchPoints = filleted.flatMap { listOf(it.u, it.v) },
            sketchConstraints = emptyList(),
        )
        commitObjectsChange(
            newObjects = state.objects.map { if (it.objId == target.objId) updated else it },
            newSelectedIds = listOf(updated.objId),
            toast = "2D Corner Fillet R${SketchProEngine.formatMmCompact(radiusMm)}",
        )
    }

    fun trimSelectedSketches() {
        applySketchBoolean2D(BooleanOperation.DIFFERENCE)
    }

    fun cleanupSelectedSketch() {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        if (!target.kind.isSketchKind) return
        val cleaned = SketchProEngine.cleanupClosedContour(target)
        commitObjectsChange(
            newObjects = state.objects.map { if (it.objId == target.objId) cleaned else it },
            newSelectedIds = state.selectedIds,
            toast = "Profile cleaned & closed (manifold ready)",
        )
    }

    fun autoConstrainSelectedSketch() {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        if (!target.kind.isSketchKind || target.kind == CadKind.SKETCH_TEXT) {
            _uiState.update { it.copy(toastMessage = "Select a 2D sketch to auto-constrain") }
            return
        }
        val (constrained, addedCount) = SketchProEngine.autoConstrainHV(target)
        if (addedCount == 0) {
            _uiState.update { it.copy(toastMessage = "All H/V edges are already constrained") }
            return
        }
        commitObjectsChange(
            newObjects = state.objects.map { if (it.objId == target.objId) constrained else it },
            newSelectedIds = state.selectedIds,
            toast = "Locked $addedCount H/V constraint${if (addedCount == 1) "" else "s"}",
        )
    }

    fun spawnIsoFastenerHole(preset: IsoHolePreset) {
        val state = _uiState.value
        val frame = state.activeSketchFrame
        val anchor = state.primarySelected?.let { Vec3(it.posX, it.posY, it.posZ) } ?: frame.origin
        val rUnits = CadUnits.fromMm(preset.clearanceDiameterMm * 0.5f)
        val objId = "hole_${preset.code.lowercase()}_${System.currentTimeMillis()}"
        val holeSketch = CadObjectDescriptor(
            objId = objId,
            name = "${preset.code} Hole (Ø${preset.clearanceDiameterMm}mm)",
            kind = CadKind.SKETCH_CIRCLE,
            sketchPlane = state.sketchPlane,
            customPlaneFrame = state.customSketchPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f),
            posX = anchor.x,
            posY = anchor.y,
            posZ = anchor.z,
            radius = rUnits,
            extrudeHeight = 0.6f,
            colorHex = 0xFF22D3EEL,
            sketchConstraints = listOf(
                SketchConstraint(
                    id = "sc_iso_${System.currentTimeMillis()}",
                    kind = SketchConstraintKind.FIXED_RADIUS,
                    edgeA = 0,
                    targetMm = preset.clearanceDiameterMm * 0.5f,
                ),
            ),
        )
        commitObjectsChange(
            newObjects = state.objects + holeSketch,
            newSelectedIds = listOf(holeSketch.objId),
            toast = "Added ${preset.code} clearance hole (Ø${preset.clearanceDiameterMm}mm)",
        )
    }

    fun setSketchFilletRadiusMm(radiusMm: Float) {
        val clamped = radiusMm.coerceIn(0.3f, 50f)
        _uiState.update {
            it.copy(
                sketchFilletRadiusMm = clamped,
                toastMessage = "2D Fillet radius: R${SketchProEngine.formatMmCompact(clamped)}",
            )
        }
    }

    fun trimSketchAtPlanePoint(worldHit: Vec3): Boolean {
        val state = _uiState.value
        val frame = state.activeSketchFrame
        val tapUv = frame.toPlane2D(worldHit)
        val sketches = state.objects.filter { it.visible && it.kind.isSketchKind && it.kind != CadKind.SKETCH_TEXT }
        val tol = (state.camera.distance * 0.085f).coerceIn(0.35f, 1.4f)
        val hit = SketchGridTools.findNearestSketchEdge(tapUv, sketches, frame, maxDistUnits = tol)
        if (hit == null) {
            _uiState.update { it.copy(toastMessage = "Tap closer to a 2D sketch edge to trim") }
            return false
        }
        val target = sketches.firstOrNull { it.objId == hit.objId } ?: return false
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return false
        }
        val result = SketchGridTools.trimSegmentAtTap(target, hit.edgeIndex, hit.tAlong, sketches, frame)
        if (result == null) {
            _uiState.update { it.copy(toastMessage = "Select a rectangular or polygonal sketch edge to trim") }
            return false
        }
        if (result.cutPoint2D == null) {
            _uiState.update { it.copy(toastMessage = result.message) }
            return false
        }
        commitObjectsChange(
            newObjects = state.objects.map { if (it.objId == target.objId) result.updatedObj else it },
            newSelectedIds = listOf(result.updatedObj.objId),
            toast = result.message,
        )
        return true
    }

    fun extendSketchAtPlanePoint(worldHit: Vec3): Boolean {
        val state = _uiState.value
        val frame = state.activeSketchFrame
        val tapUv = frame.toPlane2D(worldHit)
        val sketches = state.objects.filter { it.visible && it.kind.isSketchKind && it.kind != CadKind.SKETCH_TEXT }
        val tol = (state.camera.distance * 0.085f).coerceIn(0.35f, 1.4f)
        val hit = SketchGridTools.findNearestSketchEdge(tapUv, sketches, frame, maxDistUnits = tol)
        if (hit == null) {
            _uiState.update { it.copy(toastMessage = "Tap closer to a 2D sketch edge end to extend") }
            return false
        }
        val target = sketches.firstOrNull { it.objId == hit.objId } ?: return false
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return false
        }
        val step = (state.moveSnapMm / 10f).coerceAtLeast(0.1f)
        val result = SketchGridTools.extendSegmentAtTap(target, hit.edgeIndex, hit.tAlong, sketches, frame, gridStepUnits = step)
        if (result == null) {
            _uiState.update { it.copy(toastMessage = "Tap a polygonal or rectangular sketch edge to extend") }
            return false
        }
        commitObjectsChange(
            newObjects = state.objects.map { if (it.objId == target.objId) result.updatedObj else it },
            newSelectedIds = listOf(result.updatedObj.objId),
            toast = result.message,
        )
        return true
    }

    fun filletSketchCornerAtPlanePoint(worldHit: Vec3): Boolean {
        val state = _uiState.value
        val frame = state.activeSketchFrame
        val tapUv = frame.toPlane2D(worldHit)
        val sketches = state.objects.filter { it.visible && it.kind.isSketchKind && it.kind != CadKind.SKETCH_TEXT }
        val tol = (state.camera.distance * 0.10f).coerceIn(0.42f, 1.6f)
        val hit = SketchGridTools.findNearestSketchCorner(tapUv, sketches, frame, maxDistUnits = tol)
        if (hit == null) {
            _uiState.update { it.copy(toastMessage = "Tap a sketch corner vertex to fillet") }
            return false
        }
        val target = sketches.firstOrNull { it.objId == hit.objId } ?: return false
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return false
        }
        val result = SketchGridTools.filletSingleCorner(target, hit.cornerIndex, state.sketchFilletRadiusMm, frame)
        if (result == null) {
            _uiState.update { it.copy(toastMessage = "Corner angle or edge too short for fillet") }
            return false
        }
        commitObjectsChange(
            newObjects = state.objects.map { if (it.objId == target.objId) result.updatedObj else it },
            newSelectedIds = listOf(result.updatedObj.objId),
            toast = result.message,
        )
        return true
    }

    fun pickSketchDimensionAtPlanePoint(worldHit: Vec3): LiveDimensionPill? {
        val state = _uiState.value
        val frame = state.activeSketchFrame
        val tapUv = frame.toPlane2D(worldHit)
        val sketches = state.objects.filter { it.visible && it.kind.isSketchKind && it.kind != CadKind.SKETCH_TEXT }
        val tol = (state.camera.distance * 0.095f).coerceIn(0.4f, 1.5f)
        val cornerHit = SketchGridTools.findNearestSketchCorner(tapUv, sketches, frame, maxDistUnits = tol * 0.65f)
        val edgeHit = SketchGridTools.findNearestSketchEdge(tapUv, sketches, frame, maxDistUnits = tol)

        if (cornerHit != null && (edgeHit == null || cornerHit.distUnits < edgeHit.distUnits * 0.85f)) {
            val target = sketches.firstOrNull { it.objId == cornerHit.objId } ?: return null
            val deg = SketchProEngine.interiorAngleDeg(cornerHit.prev, cornerHit.corner, cornerHit.next) ?: return null
            _uiState.update {
                it.copy(
                    selectedIds = listOf(target.objId),
                    selectedSketchEdgeIndex = cornerHit.cornerIndex,
                )
            }
            return LiveDimensionPill(
                id = "${target.objId}_ang_${cornerHit.cornerIndex}",
                objectId = target.objId,
                edgeIndex = cornerHit.cornerIndex,
                kind = com.example.cad.LiveDimensionKind.ANGLE_DEG,
                anchor3D = frame.toWorld3D(cornerHit.corner),
                value = deg,
                label = "${deg.toInt()}°",
                isConstrained = false,
            )
        }

        if (edgeHit != null) {
            val target = sketches.firstOrNull { it.objId == edgeHit.objId } ?: return null
            _uiState.update {
                it.copy(
                    selectedIds = listOf(target.objId),
                    selectedSketchEdgeIndex = edgeHit.edgeIndex,
                )
            }
            val pills = SketchProEngine.buildLiveDimensionPills(target, state.meshes[target.objId], maxPills = 12)
            return pills.firstOrNull { it.edgeIndex == edgeHit.edgeIndex && it.kind != com.example.cad.LiveDimensionKind.ANGLE_DEG }
                ?: pills.firstOrNull()
        }

        _uiState.update { it.copy(toastMessage = "Tap any 2D sketch edge or corner to dimension") }
        return null
    }

    fun setActiveConstraintKind(kind: SketchConstraintKind) {
        if (!SketchGeometricConstraints.isSupported(kind)) return
        _uiState.update { state ->
            state.copy(
                activeTool = CadTool.SKETCH_CONSTRAINT,
                activeConstraintKind = kind,
                pendingConstraintPick = null,
                toastMessage = "${kind.shortBadge} ${kind.label}: tap first sketch ${if (kind == SketchConstraintKind.CONCENTRIC) "center" else "edge / circle"}",
            )
        }
    }

    fun clearPendingConstraintPick() {
        _uiState.update {
            it.copy(
                pendingConstraintPick = null,
                toastMessage = "Constraint selection cleared",
            )
        }
    }

    fun pickConstraintAtPlanePoint(worldHit: Vec3): Boolean {
        val state = _uiState.value
        val frame = state.activeSketchFrame
        val tapUv = frame.toPlane2D(worldHit)
        val kind = state.activeConstraintKind
        val sketches = state.objects.filter { it.visible && it.kind.isSketchKind && it.kind != CadKind.SKETCH_TEXT }
        val edgeTol = (state.camera.distance * 0.095f).coerceIn(0.42f, 1.5f)
        val centerTol = (state.camera.distance * 0.14f).coerceIn(0.65f, 2.4f)

        val picked: ConstraintPickRef? = when (kind) {
            SketchConstraintKind.CONCENTRIC -> {
                SketchGridTools.findNearestSketchCenter(tapUv, sketches, frame, maxDistUnits = centerTol)?.let {
                    ConstraintPickRef(objId = it.objId, edgeIndex = 0, isCenterOrCircle = true)
                }
            }
            SketchConstraintKind.EQUAL_LENGTH -> {
                val circleSketches = sketches.filter { it.kind == CadKind.SKETCH_CIRCLE }
                val circleHit = SketchGridTools.findNearestSketchCenter(tapUv, circleSketches, frame, maxDistUnits = edgeTol * 1.15f)
                val edgeSketches = sketches.filter { it.kind != CadKind.SKETCH_CIRCLE }
                val edgeHit = SketchGridTools.findNearestSketchEdge(tapUv, edgeSketches, frame, maxDistUnits = edgeTol)
                when {
                    circleHit != null && (edgeHit == null || circleHit.distUnits <= edgeHit.distUnits) ->
                        ConstraintPickRef(objId = circleHit.objId, edgeIndex = 0, isCenterOrCircle = true)
                    edgeHit != null ->
                        ConstraintPickRef(objId = edgeHit.objId, edgeIndex = edgeHit.edgeIndex, isCenterOrCircle = false)
                    else -> null
                }
            }
            else -> {
                val polySketches = sketches.filter { it.kind != CadKind.SKETCH_CIRCLE }
                SketchGridTools.findNearestSketchEdge(tapUv, polySketches, frame, maxDistUnits = edgeTol)?.let {
                    ConstraintPickRef(objId = it.objId, edgeIndex = it.edgeIndex, isCenterOrCircle = false)
                }
            }
        }

        if (picked == null) {
            val hint = when (kind) {
                SketchConstraintKind.CONCENTRIC -> "Tap near a sketch center or circle ring"
                SketchConstraintKind.EQUAL_LENGTH -> "Tap a sketch edge or circle"
                else -> "Tap a polygonal or rectangular sketch edge"
            }
            _uiState.update { it.copy(toastMessage = hint) }
            return false
        }

        val first = state.pendingConstraintPick
        if (first == null) {
            val refObj = sketches.firstOrNull { it.objId == picked.objId }
            val stepLabel = if (picked.isCenterOrCircle) {
                "\"${refObj?.name ?: "Profile"}\""
            } else {
                "\"${refObj?.name ?: "Sketch"}\" E${picked.edgeIndex + 1}"
            }
            _uiState.update {
                it.copy(
                    pendingConstraintPick = picked,
                    selectedIds = listOf(picked.objId),
                    selectedSketchEdgeIndex = picked.edgeIndex,
                    toastMessage = "${kind.shortBadge} Ref: $stepLabel — now tap target",
                )
            }
            return true
        }

        // Clicking the exact same entity cancels/resets selection cleanly
        if (first.objId == picked.objId && first.edgeIndex == picked.edgeIndex && first.isCenterOrCircle == picked.isCenterOrCircle) {
            _uiState.update {
                it.copy(
                    pendingConstraintPick = null,
                    toastMessage = "Reference unselected",
                )
            }
            return false
        }

        return applyConstraintBetweenPicks(kind, first, picked)
    }

    fun applyConstraintBetweenPicks(
        kind: SketchConstraintKind,
        first: ConstraintPickRef,
        second: ConstraintPickRef,
    ): Boolean {
        val state = _uiState.value
        val byId = state.objects.associateBy { it.objId }
        val target = byId[second.objId] ?: return false
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update {
                it.copy(
                    pendingConstraintPick = null,
                    toastMessage = "\"${target.name}\" is locked",
                )
            }
            return false
        }
        val result = SketchGeometricConstraints.applyGeometricConstraint(
            kind = kind,
            first = first,
            second = second,
            allObjects = state.objects,
            frame = state.activeSketchFrame,
        )
        if (result == null) {
            _uiState.update {
                it.copy(
                    pendingConstraintPick = null,
                    toastMessage = "Incompatible entities for ${kind.label}",
                )
            }
            return false
        }
        _uiState.update { it.copy(pendingConstraintPick = null) }
        commitObjectsChange(
            newObjects = result.updatedObjects,
            newSelectedIds = listOf(second.objId),
            toast = result.message,
        )
        return true
    }

    fun applyMirrorModifier(axis: String = "YZ", planeOffsetMm: Float = 0f, keepOriginal: Boolean = true) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        val mesh = state.meshes[target.objId]?.takeIf { it.triangles.isNotEmpty() } ?: return
        if (state.isBooleanRunning) return
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }

        _uiState.update { it.copy(isBooleanRunning = true) }
        viewModelScope.launch {
            val outcome = withContext(computeDispatcher) {
                try {
                    val mirrored = IndustrialModifiers.mirror(
                        mesh = mesh,
                        axis = axis,
                        planeOffsetUnits = CadUnits.fromMm(planeOffsetMm),
                        keepOriginal = keepOriginal,
                        resultId = "mirror_${System.currentTimeMillis()}",
                        resultName = "${target.name.take(52)} Mirror",
                        colorHex = target.colorHex,
                    )?.copy(
                        parentId = target.parentId,
                        parametricSpec = ParametricFeatureSpec(
                            featureId = "feat_${System.currentTimeMillis()}",
                            opKind = FeatureOpKind.MIRROR,
                            axis = axis,
                            paramA = planeOffsetMm,
                            paramB = if (keepOriginal) 1f else 0f,
                            sourceOperands = listOf(target),
                        ),
                    )
                    if (mirrored != null) KernelOpOutcome.Success(mirrored)
                    else KernelOpOutcome.Failure("Mirror failed on selected solid")
                } catch (limit: KernelLimitException) {
                    KernelOpOutcome.Failure(limit.message ?: "Mirror exceeded geometry limit")
                }
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val out = (outcome as KernelOpOutcome.Success).value
            commitAsyncSceneEdit(
                expectedSources = listOf(target),
                expectedSelectedIds = state.selectedIds,
                operationLabel = "Mirror",
                newSelectedIds = { listOf(out.objId) },
                buildNewObjects = { latest -> latest.map { if (it.objId == target.objId) out else it } },
                toast = "Mirrored ${target.name} across $axis",
            )
        }
    }

    fun applyLinearPatternModifier(axis: String = "X", count: Int = 3, spacingMm: Float = 25f) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        val mesh = state.meshes[target.objId]?.takeIf { it.triangles.isNotEmpty() } ?: return
        if (state.isBooleanRunning) return
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }

        val safeCount = count.coerceIn(2, 16)
        val safeSpacingMm = spacingMm.coerceIn(1f, 300f)
        _uiState.update { it.copy(isBooleanRunning = true) }
        viewModelScope.launch {
            val outcome = withContext(computeDispatcher) {
                try {
                    val pat = IndustrialModifiers.linearPattern(
                        mesh = mesh,
                        axis = axis,
                        count = safeCount,
                        spacingUnits = CadUnits.fromMm(safeSpacingMm),
                        resultId = "lpat_${System.currentTimeMillis()}",
                        resultName = "${target.name.take(46)} Array x$safeCount",
                        colorHex = target.colorHex,
                    )?.copy(
                        parentId = target.parentId,
                        parametricSpec = ParametricFeatureSpec(
                            featureId = "feat_${System.currentTimeMillis()}",
                            opKind = FeatureOpKind.PATTERN_LINEAR,
                            axis = axis,
                            count = safeCount,
                            paramA = safeSpacingMm,
                            sourceOperands = listOf(target),
                        ),
                    )
                    if (pat != null) KernelOpOutcome.Success(pat)
                    else KernelOpOutcome.Failure("Linear array failed")
                } catch (limit: KernelLimitException) {
                    KernelOpOutcome.Failure(limit.message ?: "Linear array exceeded geometry limit")
                }
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val out = (outcome as KernelOpOutcome.Success).value
            commitAsyncSceneEdit(
                expectedSources = listOf(target),
                expectedSelectedIds = state.selectedIds,
                operationLabel = "Linear array",
                newSelectedIds = { listOf(out.objId) },
                buildNewObjects = { latest -> latest.map { if (it.objId == target.objId) out else it } },
                toast = "Linear array: $safeCount × $axis (${safeSpacingMm.toInt()} mm)",
            )
        }
    }

    fun applyCircularPatternModifier(axis: String = "Y", count: Int = 6, totalAngleDeg: Float = 360f) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        val mesh = state.meshes[target.objId]?.takeIf { it.triangles.isNotEmpty() } ?: return
        if (state.isBooleanRunning) return
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }

        val safeCount = count.coerceIn(2, 20)
        val safeAngle = totalAngleDeg.coerceIn(15f, 360f)
        _uiState.update { it.copy(isBooleanRunning = true) }
        viewModelScope.launch {
            val outcome = withContext(computeDispatcher) {
                try {
                    val pat = IndustrialModifiers.circularPattern(
                        mesh = mesh,
                        axis = axis,
                        count = safeCount,
                        totalAngleDeg = safeAngle,
                        resultId = "cpat_${System.currentTimeMillis()}",
                        resultName = "${target.name.take(44)} Radial x$safeCount",
                        colorHex = target.colorHex,
                    )?.copy(
                        parentId = target.parentId,
                        parametricSpec = ParametricFeatureSpec(
                            featureId = "feat_${System.currentTimeMillis()}",
                            opKind = FeatureOpKind.PATTERN_CIRCULAR,
                            axis = axis,
                            count = safeCount,
                            paramA = safeAngle,
                            sourceOperands = listOf(target),
                        ),
                    )
                    if (pat != null) KernelOpOutcome.Success(pat)
                    else KernelOpOutcome.Failure("Circular array failed")
                } catch (limit: KernelLimitException) {
                    KernelOpOutcome.Failure(limit.message ?: "Circular array exceeded geometry limit")
                }
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val out = (outcome as KernelOpOutcome.Success).value
            commitAsyncSceneEdit(
                expectedSources = listOf(target),
                expectedSelectedIds = state.selectedIds,
                operationLabel = "Circular array",
                newSelectedIds = { listOf(out.objId) },
                buildNewObjects = { latest -> latest.map { if (it.objId == target.objId) out else it } },
                toast = "Circular array: $safeCount around $axis (${safeAngle.toInt()}°)",
            )
        }
    }

    fun applyHollowShellModifier(wallThicknessMm: Float = 2.0f) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        val mesh = state.meshes[target.objId]?.takeIf { it.triangles.isNotEmpty() } ?: return
        if (state.isBooleanRunning) return
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }

        val safeWallMm = wallThicknessMm.coerceIn(0.5f, 40f)
        _uiState.update { it.copy(isBooleanRunning = true) }
        viewModelScope.launch {
            val outcome = withContext(computeDispatcher) {
                try {
                    val shelled = geometryKernel.hollowShellOperation(
                        mesh = mesh,
                        wallThicknessUnits = CadUnits.fromMm(safeWallMm),
                        resultId = "shell_${System.currentTimeMillis()}",
                        resultName = "${target.name.take(52)} Shell",
                        colorHex = target.colorHex,
                    )?.copy(
                        parentId = target.parentId,
                        parametricSpec = ParametricFeatureSpec(
                            featureId = "feat_${System.currentTimeMillis()}",
                            opKind = FeatureOpKind.SHELL,
                            paramA = safeWallMm,
                            sourceOperands = listOf(target),
                        ),
                    )
                    if (shelled != null) KernelOpOutcome.Success(shelled)
                    else KernelOpOutcome.Failure("Hollow shell failed — thickness may exceed solid")
                } catch (limit: KernelLimitException) {
                    KernelOpOutcome.Failure(limit.message ?: "Hollow shell exceeded geometry limit")
                }
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val out = (outcome as KernelOpOutcome.Success).value
            commitAsyncSceneEdit(
                expectedSources = listOf(target),
                expectedSelectedIds = state.selectedIds,
                operationLabel = "Hollow shell",
                newSelectedIds = { listOf(out.objId) },
                buildNewObjects = { latest -> latest.map { if (it.objId == target.objId) out else it } },
                toast = String.format(Locale.US, "Shelled %s (%.1f mm wall)", target.name, safeWallMm),
            )
        }
    }

    fun applyPlanarSplitModifier(axis: String = "Y", offsetMm: Float = 0f) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        val mesh = state.meshes[target.objId]?.takeIf { it.triangles.isNotEmpty() } ?: return
        if (state.isBooleanRunning) return
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }

        val normal = when (axis.uppercase()) {
            "X" -> Vec3.UNIT_X
            "Z" -> Vec3.UNIT_Z
            else -> Vec3.UNIT_Y
        }
        val offsetUnits = CadUnits.fromMm(offsetMm)
        _uiState.update { it.copy(isBooleanRunning = true) }
        viewModelScope.launch {
            val outcome = withContext(computeDispatcher) {
                try {
                    val ts = System.currentTimeMillis()
                    val splitHalves = geometryKernel.planarSplitOperation(
                        mesh = mesh,
                        normal = normal,
                        offsetUnits = offsetUnits,
                        resultIdPos = "split_p_$ts",
                        resultIdNeg = "split_n_$ts",
                        baseName = target.name.take(54),
                        colorHex = target.colorHex,
                    )
                    if (splitHalves != null) KernelOpOutcome.Success(splitHalves)
                    else KernelOpOutcome.Failure("Split plane did not intersect \"${target.name}\"")
                } catch (limit: KernelLimitException) {
                    KernelOpOutcome.Failure(limit.message ?: "Planar split exceeded geometry limit")
                }
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val (posHalf, negHalf) = (outcome as KernelOpOutcome.Success).value
            val ts = System.currentTimeMillis()
            val posSpec = ParametricFeatureSpec(
                featureId = "feat_p_$ts",
                opKind = FeatureOpKind.PLANAR_SPLIT,
                operationName = "POS",
                axis = axis,
                paramA = offsetMm,
                sourceOperands = listOf(target),
            )
            val negSpec = posSpec.copy(featureId = "feat_n_$ts", operationName = "NEG")
            val posFinal = posHalf.copy(parentId = target.parentId, parametricSpec = posSpec)
            val negFinal = negHalf.copy(parentId = target.parentId, parametricSpec = negSpec)
            commitAsyncSceneEdit(
                expectedSources = listOf(target),
                expectedSelectedIds = state.selectedIds,
                operationLabel = "Planar split",
                newSelectedIds = { listOf(posFinal.objId, negFinal.objId) },
                buildNewObjects = { latest ->
                    latest.flatMap { obj ->
                        if (obj.objId == target.objId) listOf(posFinal, negFinal) else listOf(obj)
                    }
                },
                toast = "Split ${target.name} into 2 closed solids",
            )
        }
    }

    fun applySmoothRefineModifier(subdivisions: Int = 1, creaseDeg: Float = 45f) {
        val state = _uiState.value
        val target = state.primarySelected ?: return
        val mesh = state.meshes[target.objId]?.takeIf { it.triangles.isNotEmpty() } ?: return
        if (state.isBooleanRunning) return
        val byId = state.objects.associateBy { it.objId }
        if (SceneHierarchy.isEffectivelyLocked(target, byId)) {
            _uiState.update { it.copy(toastMessage = "\"${target.name}\" is locked") }
            return
        }

        val safeSub = subdivisions.coerceIn(1, 2)
        val safeCrease = creaseDeg.coerceIn(15f, 89f)
        _uiState.update { it.copy(isBooleanRunning = true) }
        viewModelScope.launch {
            val outcome = withContext(computeDispatcher) {
                try {
                    val refined = geometryKernel.smoothRefineOperation(
                        mesh = mesh,
                        subdivisions = safeSub,
                        creaseAngleDeg = safeCrease,
                        resultId = "smooth_${System.currentTimeMillis()}",
                        resultName = "${target.name.take(52)} Smooth",
                        colorHex = target.colorHex,
                    )?.copy(
                        parentId = target.parentId,
                        parametricSpec = ParametricFeatureSpec(
                            featureId = "feat_${System.currentTimeMillis()}",
                            opKind = FeatureOpKind.SMOOTH_REFINE,
                            count = safeSub,
                            paramA = safeCrease,
                            sourceOperands = listOf(target),
                        ),
                    )
                    if (refined != null) KernelOpOutcome.Success(refined)
                    else KernelOpOutcome.Failure("Smooth/Refine failed")
                } catch (limit: KernelLimitException) {
                    KernelOpOutcome.Failure(limit.message ?: "Smooth/Refine exceeded geometry limit")
                }
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val out = (outcome as KernelOpOutcome.Success).value
            commitAsyncSceneEdit(
                expectedSources = listOf(target),
                expectedSelectedIds = state.selectedIds,
                operationLabel = "Smooth/Refine",
                newSelectedIds = { listOf(out.objId) },
                buildNewObjects = { latest -> latest.map { if (it.objId == target.objId) out else it } },
                toast = "Refined ${target.name} (x$safeSub)",
            )
        }
    }

    fun applyConvexHullModifier() {
        val state = _uiState.value
        val solidIds = state.selectedSolidIds
        if (solidIds.isEmpty() || state.isBooleanRunning) {
            if (solidIds.isEmpty()) showMessage("Select 1+ solids for Convex Hull")
            return
        }
        val involved = solidIds.mapNotNull { id -> state.objects.firstOrNull { it.objId == id } }
        val meshes = involved.mapNotNull { state.meshes[it.objId]?.takeIf { m -> m.triangles.isNotEmpty() } }
        if (meshes.isEmpty()) return

        _uiState.update { it.copy(isBooleanRunning = true) }
        viewModelScope.launch {
            val lead = involved.first()
            val outcome = withContext(computeDispatcher) {
                try {
                    val hull = geometryKernel.convexHullOperation(
                        meshes = meshes,
                        resultId = "hull_${System.currentTimeMillis()}",
                        resultName = if (involved.size > 1) "Convex Hull (${involved.size})" else "${lead.name.take(54)} Hull",
                        colorHex = lead.colorHex,
                    )?.copy(
                        parentId = lead.parentId,
                        parametricSpec = ParametricFeatureSpec(
                            featureId = "feat_${System.currentTimeMillis()}",
                            opKind = FeatureOpKind.CONVEX_HULL,
                            sourceOperands = involved,
                        ),
                    )
                    if (hull != null) KernelOpOutcome.Success(hull)
                    else KernelOpOutcome.Failure("Convex hull failed on selected geometry")
                } catch (limit: KernelLimitException) {
                    KernelOpOutcome.Failure(limit.message ?: "Convex hull exceeded geometry limit")
                }
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val out = (outcome as KernelOpOutcome.Success).value
            val consumed = involved.mapTo(HashSet(involved.size)) { it.objId }
            commitAsyncSceneEdit(
                expectedSources = involved,
                expectedSelectedIds = state.selectedIds,
                operationLabel = "Convex Hull",
                newSelectedIds = { listOf(out.objId) },
                buildNewObjects = { latest -> latest.filter { it.objId !in consumed } + out },
                toast = "Generated Convex Hull",
            )
        }
    }

    fun recomputeParametricFeature(objId: String, updatedSpec: ParametricFeatureSpec) {
        val state = _uiState.value
        val target = state.objects.firstOrNull { it.objId == objId } ?: return
        if (state.isBooleanRunning) return
        _uiState.update { it.copy(isBooleanRunning = true) }
        viewModelScope.launch {
            val outcome = withContext(computeDispatcher) {
                ParametricFeatureEvaluator.recomputeWithOutcome(target, updatedSpec, geometryKernel)
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val rebuilt = (outcome as KernelOpOutcome.Success).value
            commitAsyncSceneEdit(
                expectedSources = listOf(target),
                expectedSelectedIds = state.selectedIds,
                operationLabel = "Parametric recompute",
                newSelectedIds = { it.selectedIds },
                buildNewObjects = { latest -> latest.map { if (it.objId == objId) rebuilt else it } },
                toast = "Recomputed ${updatedSpec.opKind.label}",
            )
        }
    }

    fun toggleParametricSuppressed(objId: String) {
        val state = _uiState.value
        val target = state.objects.firstOrNull { it.objId == objId } ?: return
        val spec = target.parametricSpec ?: return
        recomputeParametricFeature(objId, spec.copy(suppressed = !spec.suppressed))
    }

    fun unpackParametricOperands(objId: String) {
        val state = _uiState.value
        val target = state.objects.firstOrNull { it.objId == objId } ?: return
        val unpacked = ParametricFeatureEvaluator.unpackSourceOperands(target)
        if (unpacked.isEmpty()) {
            showMessage("No source operands stored in feature node")
            return
        }
        val existingIds = state.objects.filter { it.objId != objId }.mapTo(HashSet()) { it.objId }
        val normalized = unpacked.mapIndexed { idx, op ->
            if (op.objId in existingIds) op.copy(objId = "${op.objId}_unpacked_${System.currentTimeMillis()}_$idx") else op
        }
        val next = state.objects.flatMap { obj ->
            if (obj.objId == objId) normalized else listOf(obj)
        }
        commitObjectsChange(
            newObjects = next,
            newSelectedIds = normalized.map { it.objId },
            toast = "Unpacked ${normalized.size} parametric operand${if (normalized.size == 1) "" else "s"}",
        )
    }

    fun updateFeatureStep(objId: String, featureId: String, updatedStep: ParametricFeatureSpec) {
        val state = _uiState.value
        val target = state.objects.firstOrNull { it.objId == objId } ?: return
        val topSpec = target.parametricSpec ?: return
        val nextSpec = ParametricFeatureEvaluator.updateFeatureInChain(topSpec, featureId) { updatedStep }
        recomputeParametricFeature(objId, nextSpec)
    }

    fun toggleFeatureStepSuppressed(objId: String, featureId: String) {
        val state = _uiState.value
        val target = state.objects.firstOrNull { it.objId == objId } ?: return
        val topSpec = target.parametricSpec ?: return
        val nextSpec = ParametricFeatureEvaluator.updateFeatureInChain(topSpec, featureId) { step ->
            step.copy(suppressed = !step.suppressed)
        }
        recomputeParametricFeature(objId, nextSpec)
    }

    fun removeFeatureStep(objId: String, featureId: String) {
        val state = _uiState.value
        val target = state.objects.firstOrNull { it.objId == objId } ?: return
        if (state.isBooleanRunning) return
        val updated = ParametricFeatureEvaluator.removeFeatureFromChain(target, featureId)
        if (updated == null) {
            showMessage("Unable to remove this feature step")
            return
        }
        val nextSpec = updated.parametricSpec
        if (nextSpec == null) {
            commitObjectsChange(
                newObjects = state.objects.map { if (it.objId == objId) updated else it },
                newSelectedIds = listOf(objId),
                toast = "Removed step — reverted to base geometry",
            )
            return
        }
        _uiState.update { it.copy(isBooleanRunning = true) }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.Default) {
                ParametricFeatureEvaluator.recomputeWithOutcome(updated, nextSpec, geometryKernel)
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val rebuilt = (outcome as KernelOpOutcome.Success).value
            commitObjectsChange(
                newObjects = state.objects.map { if (it.objId == objId) rebuilt else it },
                newSelectedIds = listOf(objId),
                toast = "Removed feature step & rebuilt",
            )
        }
    }

    fun moveFeatureStep(objId: String, featureId: String, moveUp: Boolean) {
        val state = _uiState.value
        val target = state.objects.firstOrNull { it.objId == objId } ?: return
        val topSpec = target.parametricSpec ?: return
        val reordered = ParametricFeatureEvaluator.moveFeatureInChain(topSpec, featureId, moveUp)
        if (reordered == null) {
            showMessage("Only adjacent single-operand modifiers can be reordered")
            return
        }
        recomputeParametricFeature(objId, reordered)
    }

    fun importMeshFromBytes(fileName: String, bytes: ByteArray) {
        val state = _uiState.value
        if (state.isBooleanRunning) return
        _uiState.update { it.copy(isBooleanRunning = true, importPreview = null) }
        viewModelScope.launch {
            val objId = "imp_${System.currentTimeMillis()}"
            val outcome = withContext(Dispatchers.Default) {
                MeshImporter.importFromBytes(
                    fileName = fileName,
                    bytes = bytes,
                    objId = objId,
                )
            }
            _uiState.update { it.copy(isBooleanRunning = false) }
            if (outcome is KernelOpOutcome.Failure) {
                showMessage(outcome.reason)
                return@launch
            }
            val result = (outcome as KernelOpOutcome.Success).value
            val status = if (result.isWatertight) "solid" else "open"
            commitObjectsChange(
                newObjects = _uiState.value.objects + result.descriptor,
                newSelectedIds = listOf(result.descriptor.objId),
                toast = "Imported ${result.formatLabel}: ${result.triangleCount}△ ($status)",
            )
        }
    }

    /** Parses a mesh and shows a confirmation preview. The scene is unchanged until confirmed. */
    fun previewImportFromBytes(fileName: String, bytes: ByteArray) {
        val state = _uiState.value
        if (state.isBooleanRunning) return
        _uiState.update { it.copy(isBooleanRunning = true, importPreview = null) }
        viewModelScope.launch {
            val objId = "imp_${System.currentTimeMillis()}"
            val outcome = withContext(Dispatchers.Default) {
                MeshImporter.importFromBytes(
                    fileName = fileName,
                    bytes = bytes,
                    objId = objId,
                )
            }
            if (outcome is KernelOpOutcome.Failure) {
                _uiState.update { it.copy(isBooleanRunning = false, importPreview = null) }
                showMessage("Import failed: ${outcome.reason}")
                return@launch
            }
            val result = (outcome as KernelOpOutcome.Success).value
            _uiState.update {
                it.copy(
                    isBooleanRunning = false,
                    importPreview = ImportPreview(
                        fileName = fileName,
                        sizeBytes = bytes.size,
                        formatLabel = result.formatLabel,
                        triangleCount = result.triangleCount,
                        vertexCount = result.vertexCount,
                        isWatertight = result.isWatertight,
                        descriptor = result.descriptor,
                    ),
                )
            }
        }
    }

    fun confirmImportPreview() {
        val state = _uiState.value
        val preview = state.importPreview ?: return
        if (state.isBooleanRunning) return
        val status = if (preview.isWatertight) "solid" else "open"
        _uiState.update { it.copy(importPreview = null) }
        commitObjectsChange(
            newObjects = state.objects + preview.descriptor,
            newSelectedIds = listOf(preview.descriptor.objId),
            toast = "Imported ${preview.formatLabel}: ${preview.triangleCount}△ ($status)",
        )
    }

    fun dismissImportPreview() {
        _uiState.update { it.copy(importPreview = null) }
    }

    fun generateExportBytes(format: ExportFormat): ByteArray {
        val state = _uiState.value
        return when (format) {
            ExportFormat.STL_BINARY -> MeshExporter.generateBinaryStl(state.projectName, state.objects, state.meshes)
            ExportFormat.STL_ASCII -> MeshExporter.generateStl(state.projectName, state.objects, state.meshes)
                .toByteArray(Charsets.UTF_8)
            ExportFormat.OBJ -> MeshExporter.generateObj(state.projectName, state.objects, state.meshes)
                .toByteArray(Charsets.UTF_8)
            ExportFormat.THREE_MF -> InterchangeExporters.generate3mf(state.projectName, state.objects, state.meshes)
            ExportFormat.GLB -> InterchangeExporters.generateGlb(state.projectName, state.objects, state.meshes)
            ExportFormat.STEP -> StepExporter.generateStepBytes(state.projectName, state.objects)
        }
    }

    fun generateExportContent(format: ExportFormat): String {
        val state = _uiState.value
        return when (format) {
            ExportFormat.OBJ -> MeshExporter.generateObj(state.projectName, state.objects, state.meshes)
            ExportFormat.STL_ASCII, ExportFormat.STL_BINARY ->
                MeshExporter.generateStl(state.projectName, state.objects, state.meshes)
            ExportFormat.THREE_MF ->
                "Binary 3MF Archive (${state.projectName}) — use Save File or Share File"
            ExportFormat.GLB ->
                "Binary glTF 2.0 (.glb) (${state.projectName}) — use Save File or Share File"
            ExportFormat.STEP ->
                StepExporter.generateStep(state.projectName, state.objects)
        }
    }

    fun toggleIsolateSelection() {
        val state = _uiState.value
        val saved = preIsolateVisibility
        if (saved != null) {
            preIsolateVisibility = null
            val restored = state.objects.map { obj ->
                val wasVisible = saved[obj.objId]
                if (wasVisible != null) obj.copy(visible = wasVisible) else obj
            }
            _uiState.update { it.copy(isIsolated = false) }
            commitObjectsChange(
                newObjects = restored,
                newSelectedIds = state.selectedIds,
                recordUndo = false,
                toast = "Exited Isolate",
            )
            return
        }
        val selectedSet = state.selectedIds.toSet()
        if (selectedSet.isEmpty()) {
            showMessage("Select an object to isolate")
            return
        }
        // Keep parent groups visible so isolated children remain effectively visible
        val byId = state.objects.associateBy { it.objId }
        val keepVisible = HashSet<String>(selectedSet)
        for (id in selectedSet) {
            var parentId = byId[id]?.parentId
            while (parentId != null) {
                keepVisible.add(parentId)
                parentId = byId[parentId]?.parentId
            }
        }
        preIsolateVisibility = state.objects.associate { it.objId to it.visible }
        val isolated = state.objects.map { obj ->
            obj.copy(visible = obj.objId in keepVisible)
        }
        _uiState.update { it.copy(isIsolated = true) }
        commitObjectsChange(
            newObjects = isolated,
            newSelectedIds = state.selectedIds,
            recordUndo = false,
            toast = "Isolated ${selectedSet.size} item${if (selectedSet.size == 1) "" else "s"}",
        )
    }

    fun dropSelectedToFloor(centerXZ: Boolean = false) {
        val state = _uiState.value
        val selected = state.primarySelected ?: run {
            showMessage("Select a solid to align")
            return
        }
        val mesh = state.meshes[selected.objId] ?: run {
            showMessage("Selected item has no mesh bounds")
            return
        }
        val dy = -mesh.boundsMin.y
        val dx = if (centerXZ) -mesh.center.x else 0f
        val dz = if (centerXZ) -mesh.center.z else 0f
        if (abs(dy) < 1e-4f && abs(dx) < 1e-4f && abs(dz) < 1e-4f) {
            showMessage(if (centerXZ) "Already centered on floor" else "Already on floor (Y = 0)")
            return
        }
        val updated = state.objects.map { obj ->
            if (obj.objId == selected.objId) {
                obj.copy(
                    posX = obj.posX + dx,
                    posY = obj.posY + dy,
                    posZ = obj.posZ + dz,
                )
            } else obj
        }
        commitObjectsChange(
            newObjects = updated,
            newSelectedIds = state.selectedIds,
            toast = if (centerXZ) "Centered ${selected.name} on floor" else "Dropped ${selected.name} to Y = 0",
        )
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    override fun onCleared() {
        super.onCleared()
        autoSaveJob?.cancel()
        if (initialized && isDirty) {
            persistLocalDraftSync(unsynced = true)
        }
        manifoldKernel?.dispose()
        manifoldKernel = null
    }

    private companion object {
        const val TAG = "CadEditorVM"
    }
}
