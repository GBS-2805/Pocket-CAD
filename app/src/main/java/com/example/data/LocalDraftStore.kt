package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

data class LocalCadDraft(
    val userId: String,
    val projectId: String,
    val name: String,
    val shadingMode: ShadingMode,
    val matcapPreset: MatcapPreset,
    val gridSnap: Boolean,
    val orthographic: Boolean,
    val baseCloudRevision: String,
    val hasUnsyncedChanges: Boolean,
    val savedAtMs: Long,
    val objects: List<CadObjectDescriptor>,
)

/**
 * Atomic on-device draft and local-workspace persistence so scenes edited offline,
 * without Firebase/Sign-In, or right before process termination are preserved cleanly.
 */
class LocalDraftStore(private val draftsDir: File) {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, "cad_drafts"))

    private val _updates = MutableStateFlow(0L)
    val updates: StateFlow<Long> = _updates.asStateFlow()

    fun saveDraft(draft: LocalCadDraft) {
        if (draft.userId.isBlank() || draft.projectId.isBlank()) return
        runCatching {
            if (!draftsDir.exists()) draftsDir.mkdirs()
            val target = draftFile(draft.userId, draft.projectId)
            val tmp = File(draftsDir, "${safeFileName(draft.userId, draft.projectId)}.tmp")
            val serializedObjects = CadSceneCodec.serializeObjectsBinary(draft.objects)
            val baos = ByteArrayOutputStream(serializedObjects.size + 256)
            DataOutputStream(baos).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(VERSION)
                out.writeUTF(draft.userId)
                out.writeUTF(draft.projectId)
                out.writeUTF(draft.name)
                out.writeUTF(draft.shadingMode.id)
                out.writeUTF(draft.matcapPreset.id)
                out.writeBoolean(draft.gridSnap)
                out.writeBoolean(draft.orthographic)
                out.writeUTF(draft.baseCloudRevision)
                out.writeBoolean(draft.hasUnsyncedChanges)
                out.writeLong(draft.savedAtMs)
                out.writeInt(serializedObjects.size)
                out.write(serializedObjects)
            }
            tmp.writeBytes(baos.toByteArray())
            if (!tmp.renameTo(target)) {
                target.writeBytes(baos.toByteArray())
                tmp.delete()
            }
            _updates.update { it + 1L }
        }.onFailure { err ->
            runCatching { Log.w(TAG, "Failed writing local CAD draft for ${draft.projectId}", err) }
        }
    }

    fun loadDraft(userId: String, projectId: String): LocalCadDraft? {
        if (userId.isBlank() || projectId.isBlank()) return null
        val target = draftFile(userId, projectId)
        return loadDraftFromFile(target)
    }

    fun listDrafts(userId: String): List<LocalCadDraft> {
        if (userId.isBlank() || !draftsDir.exists() || !draftsDir.isDirectory) return emptyList()
        val prefix = "${sanitizeSegment(userId)}__"
        val files = draftsDir.listFiles { file ->
            file.isFile && file.name.startsWith(prefix) && file.name.endsWith(".draft")
        } ?: return emptyList()
        return files
            .mapNotNull { loadDraftFromFile(it) }
            .filter { it.userId == userId }
            .sortedByDescending { it.savedAtMs }
    }

    private fun loadDraftFromFile(target: File): LocalCadDraft? {
        if (!target.exists() || !target.isFile) return null
        return runCatching {
            val raw = target.readBytes()
            DataInputStream(ByteArrayInputStream(raw)).use { input ->
                val magic = input.readInt()
                require(magic == MAGIC) { "Invalid draft header" }
                val version = input.readInt()
                require(version == VERSION) { "Unsupported draft version $version" }
                val uid = input.readUTF()
                val pid = input.readUTF()
                val name = input.readUTF()
                val shadingMode = ShadingMode.fromId(input.readUTF())
                val matcapPreset = MatcapPreset.fromId(input.readUTF())
                val gridSnap = input.readBoolean()
                val orthographic = input.readBoolean()
                val baseRev = input.readUTF()
                val unsynced = input.readBoolean()
                val savedAtMs = input.readLong()
                val objBytesLen = input.readInt()
                require(objBytesLen in 0..32_000_000) { "Corrupt draft payload size" }
                val objBytes = ByteArray(objBytesLen)
                input.readFully(objBytes)
                val objects = CadSceneCodec.deserializeObjectsBinary(objBytes)
                LocalCadDraft(
                    userId = uid,
                    projectId = pid,
                    name = name,
                    shadingMode = shadingMode,
                    matcapPreset = matcapPreset,
                    gridSnap = gridSnap,
                    orthographic = orthographic,
                    baseCloudRevision = baseRev,
                    hasUnsyncedChanges = unsynced,
                    savedAtMs = savedAtMs,
                    objects = objects,
                )
            }
        }.onFailure { err ->
            runCatching { Log.w(TAG, "Failed loading local CAD draft ${target.name}", err) }
        }.getOrNull()
    }

    fun markSynced(userId: String, projectId: String, syncedRevision: String) {
        val current = loadDraft(userId, projectId) ?: return
        saveDraft(
            current.copy(
                baseCloudRevision = syncedRevision,
                hasUnsyncedChanges = false,
                savedAtMs = System.currentTimeMillis(),
            )
        )
    }

    fun deleteDraft(userId: String, projectId: String) {
        if (userId.isBlank() || projectId.isBlank()) return
        runCatching {
            if (draftFile(userId, projectId).delete()) {
                _updates.update { it + 1L }
            }
        }
    }

    private fun draftFile(userId: String, projectId: String): File =
        File(draftsDir, safeFileName(userId, projectId))

    private fun sanitizeSegment(segment: String): String =
        segment.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    private fun safeFileName(userId: String, projectId: String): String =
        "${sanitizeSegment(userId)}__${sanitizeSegment(projectId)}.draft"

    private companion object {
        const val TAG = "LocalDraftStore"
        const val MAGIC = 0x464D4431 // "FMD1"
        const val VERSION = 1
    }
}
