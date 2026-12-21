package com.example.data

/**
 * Snapshot of an on-device scene that can be uploaded after Google sign-in.
 * Kept in memory across the workspace switch; the original local draft is never deleted.
 */
data class LocalSceneTransfer(
    val name: String,
    val shadingMode: ShadingMode,
    val matcapPreset: MatcapPreset,
    val gridSnap: Boolean,
    val orthographic: Boolean,
    val objects: List<CadObjectDescriptor>,
)

/**
 * Parsed import waiting for the user to confirm. No geometry is added to the scene yet.
 */
data class ImportPreview(
    val fileName: String,
    val sizeBytes: Int,
    val formatLabel: String,
    val triangleCount: Int,
    val vertexCount: Int,
    val isWatertight: Boolean,
    val descriptor: CadObjectDescriptor,
)
