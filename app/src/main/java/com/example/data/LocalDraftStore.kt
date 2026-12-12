package com.example.data

import android.content.Context
import android.util.Log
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
 * Atomic on-device draft persistence so work edited right before process termination
 * or while offline is immediately recoverable on next launch without silent data loss.
 */
class LocalDraftStore(private val draftsDir: File) {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, "cad_drafts"))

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
        }.onFailure { err ->
            runCatching { Log.w(TAG, "Failed writing local CAD draft for ${draft.projectId}", err) }
        }
    }

    fun loadDraft(userId: String, projectId: String): LocalCadDraft? {
        if (userId.isBlank() || projectId.isBlank()) return null
        val target = draftFile(userId, projectId)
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
            runCatching { Log.w(TAG, "Failed loading local CAD draft for $projectId", err) }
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
            draftFile(userId, projectId).delete()
        }
    }

    private fun draftFile(userId: String, projectId: String): File =
        File(draftsDir, safeFileName(userId, projectId))

    private fun safeFileName(userId: String, projectId: String): String {
        val sanitize = { s: String -> s.replace(Regex("[^a-zA-Z0-9._-]"), "_") }
        return "${sanitize(userId)}__${sanitize(projectId)}.draft"
    }

    private companion object {
        const val TAG = "LocalDraftStore"
        const val MAGIC = 0x464D4431 // "FMD1"
        const val VERSION = 1
    }
}
