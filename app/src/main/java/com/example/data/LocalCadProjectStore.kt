package com.example.data

import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.UUID

interface CadProjectStore {
    fun observeProjects(userId: String): Flow<List<CadProject>>
    fun observeProject(userId: String, projectId: String): Flow<CadProject?>
    suspend fun loadProjectObjects(userId: String, project: CadProject): Result<List<CadObjectDescriptor>>

    suspend fun createProject(
        userId: String,
        name: String,
        shadingMode: ShadingMode = ShadingMode.MATCAP,
        matcapPreset: MatcapPreset = MatcapPreset.TITANIUM,
        gridSnap: Boolean = true,
        orthographic: Boolean = false,
        objects: List<CadObjectDescriptor> = emptyList(),
    ): Result<String>

    suspend fun renameProject(userId: String, projectId: String, newName: String): Result<Unit>

    suspend fun saveProjectScene(
        userId: String,
        projectId: String,
        name: String,
        shadingMode: ShadingMode,
        matcapPreset: MatcapPreset,
        gridSnap: Boolean,
        orthographic: Boolean,
        objects: List<CadObjectDescriptor>,
        previousChunkCount: Int = 0,
    ): Result<Pair<String, Int>>

    suspend fun duplicateProject(userId: String, source: CadProject): Result<String>
    suspend fun deleteProject(userId: String, projectId: String): Result<Unit>
}

/**
 * Fully offline, Firebase-free CAD project store backed by [LocalDraftStore].
 * Lets users create, open, edit, rename, duplicate, export, and delete scenes
 * on-device without requiring google-services.json or Google Sign-In.
 */
class LocalCadProjectStore(
    private val draftStore: LocalDraftStore,
) : CadProjectStore {

    companion object {
        const val LOCAL_USER_ID = "local_studio"
    }

    private fun generateRevision(): String =
        UUID.randomUUID().toString().replace("-", "").take(24)

    private fun LocalCadDraft.toCadProject(): CadProject {
        val ts = Timestamp(Date(savedAtMs))
        return CadProject(
            id = projectId,
            userId = userId,
            name = name,
            shadingMode = shadingMode.id,
            matcapPreset = matcapPreset.id,
            gridSnap = gridSnap,
            orthographic = orthographic,
            objectCount = objects.size.toLong(),
            chunkCount = 0,
            sceneRevision = baseCloudRevision.ifBlank { savedAtMs.toString() },
            objects = emptyList(),
            createdAt = ts,
            updatedAt = ts,
        )
    }

    override fun observeProjects(userId: String): Flow<List<CadProject>> =
        draftStore.updates
            .map {
                draftStore.listDrafts(userId).map { it.toCadProject() }
            }
            .flowOn(Dispatchers.IO)

    override fun observeProject(userId: String, projectId: String): Flow<CadProject?> =
        draftStore.updates
            .map {
                draftStore.loadDraft(userId, projectId)?.toCadProject()
            }
            .flowOn(Dispatchers.IO)

    override suspend fun loadProjectObjects(
        userId: String,
        project: CadProject,
    ): Result<List<CadObjectDescriptor>> = withContext(Dispatchers.IO) {
        val draft = draftStore.loadDraft(userId, project.id)
        if (draft == null) {
            Result.failure(IllegalStateException("Local scene \"${project.name}\" could not be found."))
        } else {
            Result.success(draft.objects)
        }
    }

    override suspend fun createProject(
        userId: String,
        name: String,
        shadingMode: ShadingMode,
        matcapPreset: MatcapPreset,
        gridSnap: Boolean,
        orthographic: Boolean,
        objects: List<CadObjectDescriptor>,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (objects.size > CadProjectRepository.MAX_SCENE_OBJECTS) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    "Scene exceeds ${CadProjectRepository.MAX_SCENE_OBJECTS} objects (${objects.size})."
                )
            )
        }
        val safeName = name.trim().take(80).ifBlank { "Untitled Scene" }
        val projectId = "local_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val revision = generateRevision()
        draftStore.saveDraft(
            LocalCadDraft(
                userId = userId,
                projectId = projectId,
                name = safeName,
                shadingMode = shadingMode,
                matcapPreset = matcapPreset,
                gridSnap = gridSnap,
                orthographic = orthographic,
                baseCloudRevision = revision,
                hasUnsyncedChanges = false,
                savedAtMs = System.currentTimeMillis(),
                objects = objects,
            )
        )
        Result.success(projectId)
    }

    override suspend fun renameProject(
        userId: String,
        projectId: String,
        newName: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeName = newName.trim().take(80)
        if (safeName.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Project name must not be empty"))
        }
        val existing = draftStore.loadDraft(userId, projectId)
            ?: return@withContext Result.failure(IllegalStateException("Local scene not found"))
        draftStore.saveDraft(
            existing.copy(
                name = safeName,
                baseCloudRevision = generateRevision(),
                savedAtMs = System.currentTimeMillis(),
            )
        )
        Result.success(Unit)
    }

    override suspend fun saveProjectScene(
        userId: String,
        projectId: String,
        name: String,
        shadingMode: ShadingMode,
        matcapPreset: MatcapPreset,
        gridSnap: Boolean,
        orthographic: Boolean,
        objects: List<CadObjectDescriptor>,
        previousChunkCount: Int,
    ): Result<Pair<String, Int>> = withContext(Dispatchers.IO) {
        if (objects.size > CadProjectRepository.MAX_SCENE_OBJECTS) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    "Scene exceeds ${CadProjectRepository.MAX_SCENE_OBJECTS} objects (${objects.size})."
                )
            )
        }
        val safeName = name.trim().take(80).ifBlank { "Untitled Scene" }
        val revision = generateRevision()
        draftStore.saveDraft(
            LocalCadDraft(
                userId = userId,
                projectId = projectId,
                name = safeName,
                shadingMode = shadingMode,
                matcapPreset = matcapPreset,
                gridSnap = gridSnap,
                orthographic = orthographic,
                baseCloudRevision = revision,
                hasUnsyncedChanges = false,
                savedAtMs = System.currentTimeMillis(),
                objects = objects,
            )
        )
        Result.success(revision to 0)
    }

    override suspend fun duplicateProject(
        userId: String,
        source: CadProject,
    ): Result<String> {
        val loadedObjects = loadProjectObjects(userId, source).getOrElse { err ->
            return Result.failure(err)
        }
        val copyName = "${source.name.take(72)} Copy"
        return createProject(
            userId = userId,
            name = copyName,
            shadingMode = source.parsedShadingMode(),
            matcapPreset = source.parsedMatcapPreset(),
            gridSnap = source.gridSnap,
            orthographic = source.orthographic,
            objects = loadedObjects,
        )
    }

    override suspend fun deleteProject(
        userId: String,
        projectId: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        draftStore.deleteDraft(userId, projectId)
        Result.success(Unit)
    }
}
