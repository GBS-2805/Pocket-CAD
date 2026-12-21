package com.example.cad

import com.example.data.CadObjectDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

enum class ExportFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val isBinary: Boolean,
) {
    STL_BINARY("stl", "application/octet-stream", "Binary STL (.stl)", true),
    STL_ASCII("stl", "text/plain", "ASCII STL (.stl)", false),
    OBJ("obj", "text/plain", "Wavefront OBJ (.obj)", false),
    THREE_MF("3mf", "application/vnd.ms-package.3dmanufacturing-3dmodel+xml", "3MF Manufacturing (.3mf)", true),
    GLB("glb", "model/gltf-binary", "glTF 2.0 Binary (.glb)", true),
    STEP("stp", "application/step", "STEP AP214 (.stp)", false),
}

/**
 * 3D mesh exporter supporting Three.js-compatible little-endian Binary STL (`84 + 50·n` bytes),
 * ASCII STL, and Wavefront OBJ scaled at exact millimeter coordinates (`1 scene unit = 10 mm`).
 */
object MeshExporter {

    fun generateBinaryStl(
        projectName: String,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): ByteArray {
        val byId = objects.associateBy { it.objId }
        val tris = ArrayList<CadTriangle>(1024)
        for (obj in objects) {
            if (!SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = meshes[obj.objId] ?: continue
            if (mesh.triangles.isNotEmpty()) {
                tris.addAll(mesh.triangles)
            }
        }
        return trianglesToBinaryStlBytes(projectName, tris)
    }

    fun trianglesToBinaryStlBytes(
        headerTitle: String,
        triangles: List<CadTriangle>,
    ): ByteArray {
        val triCount = triangles.size
        val byteLen = 84 + 50 * triCount
        val buffer = ByteBuffer.allocate(byteLen).order(ByteOrder.LITTLE_ENDIAN)

        // 80-byte ASCII header
        val headerBytes = ("Formia Binary STL | 1 unit = 1 mm | ${headerTitle.take(40)}")
            .toByteArray(Charsets.US_ASCII)
        val header80 = ByteArray(80)
        headerBytes.copyInto(header80, endIndex = minOf(headerBytes.size, 80))
        buffer.put(header80)

        // 4-byte unsigned little-endian triangle count
        buffer.putInt(triCount)

        // 50 bytes per triangle: normal (12) + v0 (12) + v1 (12) + v2 (12) + attribute byte count (2)
        val mmScale = CadKernelMath.UNITS_TO_MM
        for (tri in triangles) {
            val n = tri.normal
            buffer.putFloat(n.x)
            buffer.putFloat(n.y)
            buffer.putFloat(n.z)

            buffer.putFloat(tri.v0.x * mmScale)
            buffer.putFloat(tri.v0.y * mmScale)
            buffer.putFloat(tri.v0.z * mmScale)

            buffer.putFloat(tri.v1.x * mmScale)
            buffer.putFloat(tri.v1.y * mmScale)
            buffer.putFloat(tri.v1.z * mmScale)

            buffer.putFloat(tri.v2.x * mmScale)
            buffer.putFloat(tri.v2.y * mmScale)
            buffer.putFloat(tri.v2.z * mmScale)

            buffer.putShort(0)
        }
        return buffer.array()
    }

    fun expectedBinaryStlBytes(triangleCount: Int): Int = 84 + 50 * triangleCount

    fun generateObj(
        projectName: String,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# Formia CAD Export: $projectName")
        sb.appendLine("# Units: Millimeters (1 scene unit = 10 mm)")
        var vertexOffset = 1
        val byId = objects.associateBy { it.objId }

        for (obj in objects) {
            if (!SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = meshes[obj.objId] ?: continue
            if (mesh.triangles.isEmpty()) continue

            val safeGroup = obj.name.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            sb.appendLine("o $safeGroup")

            for (tri in mesh.triangles) {
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "v %.5f %.5f %.5f",
                        tri.v0.x * 10f,
                        tri.v0.y * 10f,
                        tri.v0.z * 10f,
                    )
                )
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "v %.5f %.5f %.5f",
                        tri.v1.x * 10f,
                        tri.v1.y * 10f,
                        tri.v1.z * 10f,
                    )
                )
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "v %.5f %.5f %.5f",
                        tri.v2.x * 10f,
                        tri.v2.y * 10f,
                        tri.v2.z * 10f,
                    )
                )
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "vn %.5f %.5f %.5f",
                        tri.normal.x,
                        tri.normal.y,
                        tri.normal.z,
                    )
                )
            }

            val vnBase = ((vertexOffset - 1) / 3) + 1
            for (tIdx in mesh.triangles.indices) {
                val v0 = vertexOffset + tIdx * 3
                val v1 = v0 + 1
                val v2 = v0 + 2
                val vn = vnBase + tIdx
                sb.appendLine("f $v0//$vn $v1//$vn $v2//$vn")
            }
            vertexOffset += mesh.triangles.size * 3
        }
        return sb.toString()
    }

    fun generateStl(
        projectName: String,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): String {
        val safeName = projectName.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "formia_model" }
        val sb = StringBuilder()
        sb.appendLine("solid $safeName")
        val byId = objects.associateBy { it.objId }

        for (obj in objects) {
            if (!SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = meshes[obj.objId] ?: continue
            for (tri in mesh.triangles) {
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "  facet normal %.6f %.6f %.6f",
                        tri.normal.x,
                        tri.normal.y,
                        tri.normal.z,
                    )
                )
                sb.appendLine("    outer loop")
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "      vertex %.5f %.5f %.5f",
                        tri.v0.x * 10f,
                        tri.v0.y * 10f,
                        tri.v0.z * 10f,
                    )
                )
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "      vertex %.5f %.5f %.5f",
                        tri.v1.x * 10f,
                        tri.v1.y * 10f,
                        tri.v1.z * 10f,
                    )
                )
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "      vertex %.5f %.5f %.5f",
                        tri.v2.x * 10f,
                        tri.v2.y * 10f,
                        tri.v2.z * 10f,
                    )
                )
                sb.appendLine("    endloop")
                sb.appendLine("  endfacet")
            }
        }
        sb.appendLine("endsolid $safeName")
        return sb.toString()
    }
}
