package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

internal data class CloudSceneChunk(
    val chunkIndex: Long?,
    val payload: String?,
)

/**
 * Selects payloads for indices 0 until [declaredChunkCount]. Docs outside that range are
 * stale extras and are ignored; any gap, duplicate, or corrupt entry in the declared range fails.
 */
internal fun selectDeclaredSceneChunkPayloads(
    declaredChunkCount: Int,
    chunks: List<CloudSceneChunk>,
): List<String> {
    require(declaredChunkCount in 1..CadSceneCodec.MAX_CHUNKS) {
        "Invalid cloud scene chunk count: $declaredChunkCount"
    }
    val payloadByIndex = HashMap<Int, String>(declaredChunkCount)
    for (chunk in chunks) {
        val index = chunk.chunkIndex
        require(index != null && index >= 0L && index < CadSceneCodec.MAX_CHUNKS.toLong()) {
            "Invalid cloud scene chunk index: $index"
        }
        if (index >= declaredChunkCount.toLong()) continue
        val slot = index.toInt()
        require(slot !in payloadByIndex) { "Duplicate cloud scene chunk index: $slot" }
        val payload = chunk.payload
        require(!payload.isNullOrEmpty()) { "Missing cloud scene chunk payload at index $slot" }
        payloadByIndex[slot] = payload
    }
    require(payloadByIndex.size == declaredChunkCount) {
        "Incomplete cloud scene chunks (${payloadByIndex.size}/$declaredChunkCount)."
    }
    return List(declaredChunkCount) { payloadByIndex.getValue(it) }
}

class CadProjectRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) : CadProjectStore {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val MAX_SCENE_OBJECTS = 500
    }

    private fun requireUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user Firestore operation." }
        return uid
    }

    private fun generateRevision(): String =
        UUID.randomUUID().toString().replace("-", "").take(24)

    override fun observeProjects(userId: String): Flow<List<CadProject>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/projects"
        emitAll(
            db.collection("users").document(uid).collection("projects")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CadProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeProject(userId: String, projectId: String): Flow<CadProject?> = flow {
        val uid = requireUserId(userId)
        require(projectId.isNotBlank()) { "Project ID must not be blank" }
        val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        CadProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    override suspend fun loadProjectObjects(userId: String, project: CadProject): Result<List<CadObjectDescriptor>> {
        if (project.chunkCount < 0 || project.chunkCount > CadSceneCodec.MAX_CHUNKS) {
            return Result.failure(
                IllegalArgumentException("Invalid cloud scene chunk count: ${project.chunkCount}")
            )
        }
        if (project.chunkCount == 0) {
            return Result.success(project.parsedObjects())
        }
        val uid = requireUserId(userId)
        require(project.id.isNotBlank()) { "Project ID must not be blank" }
        val chunksPath = "users/$uid/projects/${project.id}/chunks"
        return try {
            val snap = db.collection("users").document(uid)
                .collection("projects").document(project.id)
                .collection("chunks")
                .orderBy("chunkIndex")
                .get()
                .await()
            val orderedPayloads = selectDeclaredSceneChunkPayloads(
                declaredChunkCount = project.chunkCount,
                chunks = snap.documents.map { doc ->
                    CloudSceneChunk(
                        chunkIndex = doc.getLong("chunkIndex"),
                        payload = doc.getString("payload"),
                    )
                },
            )
            val decoded = CadSceneCodec.decodeFromChunks(orderedPayloads)
            Result.success(decoded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, chunksPath)
            Result.failure(e)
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
    ): Result<String> {
        var docPath = "users/$userId/projects"
        return try {
            val uid = requireUserId(userId)
            if (objects.size > MAX_SCENE_OBJECTS) {
                return Result.failure(
                    IllegalArgumentException("Scene exceeds $MAX_SCENE_OBJECTS objects (${objects.size}).")
                )
            }
            val safeName = name.trim().take(80).ifBlank { "Untitled Scene" }
            val docRef = db.collection("users").document(uid).collection("projects").document()
            docPath = docRef.path
            val chunks = CadSceneCodec.encodeToChunks(objects)
            val revision = generateRevision()
            val batch = db.batch()
            val payload = mapOf(
                "userId" to uid,
                "name" to safeName,
                "shadingMode" to shadingMode.id,
                "matcapPreset" to matcapPreset.id,
                "gridSnap" to gridSnap,
                "orthographic" to orthographic,
                "objectCount" to objects.size,
                "chunkCount" to chunks.size,
                "sceneRevision" to revision,
                "objects" to emptyList<Map<String, Any>>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            batch.set(docRef, payload)
            chunks.forEachIndexed { index, chunkPayload ->
                val chunkRef = docRef.collection("chunks").document("chunk_$index")
                batch.set(
                    chunkRef,
                    mapOf(
                        "userId" to uid,
                        "projectId" to docRef.id,
                        "chunkIndex" to index,
                        "payload" to chunkPayload,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun renameProject(userId: String, projectId: String, newName: String): Result<Unit> {
        var docPath = "users/$userId/projects/$projectId"
        return try {
            val uid = requireUserId(userId)
            require(projectId.isNotBlank()) { "Project ID must not be blank" }
            val safeName = newName.trim().take(80)
            require(safeName.isNotEmpty()) { "Project name must not be empty" }
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "name" to safeName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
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
    ): Result<Pair<String, Int>> {
        var docPath = "users/$userId/projects/$projectId"
        return try {
            val uid = requireUserId(userId)
            require(projectId.isNotBlank()) { "Project ID must not be blank" }
            if (objects.size > MAX_SCENE_OBJECTS) {
                return Result.failure(
                    IllegalArgumentException("Scene exceeds $MAX_SCENE_OBJECTS objects (${objects.size}).")
                )
            }
            val safeName = name.trim().take(80).ifBlank { "Untitled Scene" }
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            val chunks = CadSceneCodec.encodeToChunks(objects)
            val revision = generateRevision()
            val batch = db.batch()
            val chunksCol = docRef.collection("chunks")

            chunks.forEachIndexed { index, chunkPayload ->
                batch.set(
                    chunksCol.document("chunk_$index"),
                    mapOf(
                        "userId" to uid,
                        "projectId" to projectId,
                        "chunkIndex" to index,
                        "payload" to chunkPayload,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            for (staleIdx in chunks.size until previousChunkCount.coerceAtMost(CadSceneCodec.MAX_CHUNKS)) {
                batch.delete(chunksCol.document("chunk_$staleIdx"))
            }

            batch.update(
                docRef,
                mapOf(
                    "name" to safeName,
                    "shadingMode" to shadingMode.id,
                    "matcapPreset" to matcapPreset.id,
                    "gridSnap" to gridSnap,
                    "orthographic" to orthographic,
                    "objectCount" to objects.size,
                    "chunkCount" to chunks.size,
                    "sceneRevision" to revision,
                    "objects" to emptyList<Map<String, Any>>(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(revision to chunks.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun duplicateProject(userId: String, source: CadProject): Result<String> {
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

    override suspend fun deleteProject(userId: String, projectId: String): Result<Unit> {
        var docPath = "users/$userId/projects/$projectId"
        return try {
            val uid = requireUserId(userId)
            require(projectId.isNotBlank()) { "Project ID must not be blank" }
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            val chunkSnap = docRef.collection("chunks").get().await()
            val batch = db.batch()
            for (chunkDoc in chunkSnap.documents) {
                batch.delete(chunkDoc.reference)
            }
            batch.delete(docRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
