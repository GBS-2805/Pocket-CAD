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
import com.example.cad.ExportFormat
import com.example.cad.GeometryKernel
import com.example.cad.GizmoHandle
import com.example.cad.HybridManifoldGeometryKernel
import com.example.cad.IndustrialModifiers
import com.example.cad.InterchangeExporters
import com.example.cad.KernelLimitException
import com.example.cad.KernelMeshDiagnostics
import com.example.cad.KernelOpOutcome
import com.example.cad.KotlinDeterministicKernel
import com.example.cad.MeasurePick
import com.example.cad.MeasureReadout
import com.example.cad.MeasureTargetMode
import com.example.cad.MeshBuilder
import com.example.cad.MeshExporter
import com.example.cad.ParametricFeatureEvaluator
import com.example.cad.PolyBool2D
import com.example.cad.SceneHierarchy
import com.example.cad.SectionAxis
import com.example.cad.SectionCutResult
import com.example.cad.SectionCutter
import com.example.cad.SketchConstraintSolver
import com.example.cad.SketchCurveEngine
import com.example.cad.SnapIndicator
import com.example.cad.SnapKind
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
    SKETCH_TEXT("Text", "Stamp 2D vector text onto active plane"),
    EXTRUDE("Extrude", "Push/pull sketch or solid height"),
    REVOLVE("Revolve", "Lathe closed profile around Y or X axis"),
    LOFT("Loft", "Skin selected cross-sections into smooth solid"),
    SWEEP("Sweep", "Sweep cross-section along 3D Bishop-framed rail"),
    FILLET("Fillet", "Round edges with G1 circular blend"),
    CHAMFER("Chamfer", "Bevel edges with crisp G0 facet"),
    SECTION("Section", "Slice solids with live 45° hatched plane"),
    MEASURE("Measure", "Tap vertices or faces for distance, angle & wall thickness");

    val isSketchTool: Boolean
        get() = this == SKETCH_RECT ||
            this == SKETCH_CIRCLE ||
            this == SKETCH_POLYLINE ||
            this == SKETCH_ARC ||
            this == SKETCH_SPLINE

    val isCurveTapTool: Boolean
        get() = this == SKETCH_POLYLINE || this == SKETCH_ARC || this == SKETCH_SPLINE
}

enum class TransformAxis(val label: String) {
    ALL("Free"),
    X("X"),
    Y("Y"),
    Z("Z"),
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
    val sketchPlane: SketchPlane = SketchPlane.XZ,
    val customSketchPlaneFrame: SketchPlaneFrame? = null,
    val draftSketchPoints: List<Vec3> = emptyList(),
    val draftCurveControlPoints: List<Vec3> = emptyList(),
    val shadingMode: ShadingMode = ShadingMode.MATCAP,
    val matcapPreset: MatcapPreset = MatcapPreset.TITANIUM,
    val gridSnap: Boolean = true,
    val vertexSnap: Boolean = true,
    val axisSnapEnabled: Boolean = true,
    val snapIndicator: SnapIndicator? = null,
    val camera: CadCamera = CadCamera(),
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
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val syncStatus: CloudSyncStatus = CloudSyncStatus.LOADING,
    val cloudConflict: CloudSyncConflict? = null,
    val stylusActive: Boolean = false,
    val stylusPressure: Float = 1.0f,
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
            val kernel = WebViewManifoldKernel.create(appContext)
            kernel.prewarm()
            manifoldKernel = kernel
            geometryKernel = kernel
        }
        maybeAutoShowOnboarding()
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
            prefs.markOnboardingSeen()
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
        val newMeshes = rebuildChangedMeshes(prev, currentState.meshes, newObjects)
        val diagnostics = if (liveInteractive) {
            currentState.sceneDiagnostics
        } else {
            CadKernelMath.inspectScene(newObjects, newMeshes)
        }
        isDirty = true

        _uiState.update {
            it.copy(
                objects = newObjects,
                meshes = newMeshes,
                selectedIds = cleanedSelection,
                sceneDiagnostics = diagnostics,
                sectionResult = if (liveInteractive) {
                    it.sectionResult
                } else {
                    computeSectionIfActive(
                        newObjects,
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
                toastMessage = toast ?: it.toastMessage,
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
        isDirty = true
        _uiState.update {
            it.copy(
                objects = prev,
                meshes = meshes,
                sceneDiagnostics = diagnostics,
                sectionResult = computeSectionIfActive(prev, meshes, it.sectionEnabled, it.sectionAxis, it.sectionOffsetUnits),
                selectedIds = it.selectedIds.filter { id -> id in validIds },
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
        isDirty = true
        _uiState.update {
            it.copy(
                objects = next,
                meshes = meshes,
                sceneDiagnostics = diagnostics,
                sectionResult = computeSectionIfActive(next, meshes, it.sectionEnabled, it.sectionAxis, it.sectionOffsetUnits),
                selectedIds = it.selectedIds.filter { id -> id in validIds },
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

    fun toggleProjection() {
        isDirty = true
        _uiState.update {
            val nextOrtho = !it.camera.orthographic
            it.copy(
                camera = it.camera.copy(orthographic = nextOrtho),
                syncStatus = CloudSyncStatus.DIRTY,
                toastMessage = if (nextOrtho) "Orthographic camera" else "Perspective camera",
            )
        }
        persistLocalDraftAsync(unsynced = true)
        scheduleAutoSave()
    }

    fun applyCameraPreset(preset: CameraPreset) {
        _uiState.update {
            it.copy(
                camera = it.camera.copy(
                    yawDeg = preset.yaw,
                    pitchDeg = preset.pitch,
                ),
            )
        }
    }

    fun orbitCamera(deltaX: Float, deltaY: Float) {
        _uiState.update {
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
                pendingBooleanOp = null,
            )
        }
    }

    fun setActiveAxis(axis: TransformAxis) {
        _uiState.update { it.copy(activeAxis = axis) }
    }

    fun setSketchPlane(plane: SketchPlane) {
        _uiState.update {
            it.copy(
                sketchPlane = plane,
                customSketchPlaneFrame = null,
                draftSketchPoints = emptyList(),
                draftCurveControlPoints = emptyList(),
                snapIndicator = null,
                toastMessage = "Sketch plane: ${plane.label}",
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
        val preset = when (state.sketchPlane) {
            SketchPlane.XZ -> CameraPreset.TOP
            SketchPlane.XY -> CameraPreset.FRONT
            SketchPlane.YZ -> CameraPreset.RIGHT
        }
        _uiState.update {
            it.copy(
                camera = it.camera.copy(
                    target = state.customSketchPlaneFrame?.origin ?: Vec3.ZERO,
                    yawDeg = preset.yaw,
                    pitchDeg = preset.pitch,
                    orthographic = true,
                ),
                toastMessage = "2D Orthographic view (${state.activeSketchFrame.label})",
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
        _uiState.update { it.copy(selectedIds = next) }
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

    fun maxBevelFor(obj: CadObjectDescriptor): Float = when (obj.kind) {
        CadKind.BOX -> (min(obj.width, min(obj.height, obj.depth)) * 0.5f * 0.45f).coerceIn(0.1f, 0.75f)
        CadKind.CYLINDER -> (min(obj.radius * 0.4f, obj.height * 0.5f * 0.4f)).coerceIn(0.1f, 0.65f)
        CadKind.CONE -> (min(obj.radius * 0.35f, obj.height * 0.25f)).coerceIn(0.1f, 0.55f)
        CadKind.SKETCH_RECT,
        CadKind.SKETCH_CIRCLE,
        CadKind.SKETCH_POLYLINE,
        CadKind.SKETCH_ARC,
        CadKind.SKETCH_SPLINE ->
            (obj.extrudeHeight * 0.35f).coerceIn(0.1f, 0.6f)
        else -> 0.5f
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
        val raw = (startVal + (totalDeltaPx * pressureGain) / 260f).coerceIn(0f, maxVal)
        val snapped = if (state.gridSnap) {
            (round(raw * 20f) / 20f).coerceIn(0f, maxVal) // 0.5 mm increments
        } else {
            raw
        }

        val updated = if (isFillet) {
            startObj.copy(filletRadius = snapped, chamferAmount = 0f)
        } else {
            startObj.copy(chamferAmount = snapped, filletRadius = 0f)
        }
        val nextList = state.objects.map { if (it.objId == startObj.objId) updated else it }
        commitObjectsChange(nextList, state.selectedIds, recordUndo = false, liveInteractive = true)
        val label = if (isFillet) {
            String.format(Locale.US, "Fillet R %.1f mm", snapped * 10f)
        } else {
            String.format(Locale.US, "Chamfer %.1f mm", snapped * 10f)
        }
        _uiState.update { it.copy(gizmoDeltaLabel = label) }
    }

    fun endEdgeBevelDrag() {
        bevelDragStartObj = null
        _uiState.update { it.copy(gizmoDeltaLabel = null) }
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
            val pts2D: List<Float> = when (selected.kind) {
                CadKind.SKETCH_RECT -> {
                    val hw = max(0.25f, selected.width * 0.5f)
                    val hd = max(0.25f, selected.depth * 0.5f)
                    val offsetR = max(0.35f, abs(selected.posX) + hw + 0.25f)
                    listOf(
                        offsetR - hw, -hd,
                        offsetR + hw, -hd,
                        offsetR + hw, hd,
                        offsetR - hw, hd,
                    )
                }
                CadKind.SKETCH_CIRCLE -> {
                    val r = max(0.2f, selected.radius)
                    val offsetR = max(0.35f + r, abs(selected.posX) + r)
                    (0 until 18).flatMap { i ->
                        val a = (i / 18f) * (2f * PI.toFloat())
                        listOf(offsetR + cos(a) * r, sin(a) * r)
                    }
                }
                else -> {
                    val raw = selected.sketchPoints
                    val out = ArrayList<Float>(raw.size)
                    var i = 0
                    while (i + 1 < raw.size) {
                        out.add(abs(raw[i]) + 0.55f)
                        out.add(raw[i + 1])
                        i += 2
                    }
                    out
                }
            }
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
            )
            commitObjectsChange(
                newObjects = state.objects + revObj,
                newSelectedIds = listOf(revObj.objId),
                toast = "Revolved ${selected.name} (${angleDeg.toInt()}° around $axis)",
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
                val mesh = state.meshes[sk.objId]
                mesh?.sketchLoops?.firstOrNull()?.takeIf { it.size >= 3 }
                    ?: mesh?.edges?.map { it.a }?.takeIf { it.size >= 3 }
            }.sortedBy { ring -> ring.map { it.y }.average() }
            if (loops.size >= 2) {
                val loftObj = CadObjectDescriptor(
                    objId = "loft_${System.currentTimeMillis()}",
                    name = "Loft (${loops.size} sections)",
                    kind = CadKind.LOFT,
                    parentId = sketchObjs.first().parentId,
                    surfacingData = SurfacingBuilders.packLoftSections(loops),
                    colorHex = 0xFF38BDF8L,
                )
                commitObjectsChange(
                    newObjects = state.objects + loftObj,
                    newSelectedIds = listOf(loftObj.objId),
                    toast = "Lofted ${loops.size} selected sketches",
                )
                return
            }
        }
        val single = sketchObjs.firstOrNull()
        if (single != null) {
            val baseLoop = state.meshes[single.objId]?.sketchLoops?.firstOrNull()
            if (baseLoop != null && baseLoop.size >= 3) {
                val cx = baseLoop.map { it.x }.average().toFloat()
                val cy = baseLoop.map { it.y }.average().toFloat()
                val cz = baseLoop.map { it.z }.average().toFloat()
                val topLoop = baseLoop.map { p ->
                    Vec3(cx + (p.x - cx) * 0.65f, cy + 1.8f, cz + (p.z - cz) * 0.65f)
                }
                val loftObj = CadObjectDescriptor(
                    objId = "loft_${System.currentTimeMillis()}",
                    name = "${single.name} Loft".take(64),
                    kind = CadKind.LOFT,
                    parentId = single.parentId,
                    surfacingData = SurfacingBuilders.packLoftSections(listOf(baseLoop, topLoop)),
                    colorHex = 0xFF38BDF8L,
                )
                commitObjectsChange(
                    newObjects = state.objects + loftObj,
                    newSelectedIds = listOf(loftObj.objId),
                    toast = "Lofted ${single.name} to tapered crown",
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
            val sec: List<Float> = when (selected.kind) {
                CadKind.SKETCH_RECT -> {
                    val hw = (selected.width * 0.25f).coerceIn(0.1f, 0.6f)
                    val hd = (selected.depth * 0.25f).coerceIn(0.1f, 0.6f)
                    listOf(-hw, -hd, hw, -hd, hw, hd, -hw, hd)
                }
                CadKind.SKETCH_CIRCLE -> {
                    val r = selected.radius.coerceIn(0.12f, 0.55f)
                    (0 until 14).flatMap { i ->
                        val a = (i / 14f) * (2f * PI.toFloat())
                        listOf(cos(a) * r, sin(a) * r)
                    }
                }
                else -> selected.sketchPoints.take(80)
            }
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
            )
            commitObjectsChange(
                newObjects = state.objects + sweepObj,
                newSelectedIds = listOf(sweepObj.objId),
                toast = "Swept ${selected.name} along 3D Bishop rail",
            )
            return
        }
        spawnPrimitive(CadKind.SWEEP)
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
        }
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
