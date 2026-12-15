package com.example.cad

import com.example.data.CadObjectDescriptor
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin 3MF (Open Packaging Convention ZIP + millimeter XML) and glTF 2.0 Binary (.glb)
 * interchange exporters for mobile manufacturing, slicing, and AR/3D inspection pipelines.
 */
object InterchangeExporters {

    fun generate3mf(
        projectName: String,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): ByteArray {
        val baos = ByteArrayOutputStream(4096)
        val byId = objects.associateBy { it.objId }
        val visibleSolids = objects.filter { obj ->
            obj.kind.isGeometryKind &&
                SceneHierarchy.isEffectivelyVisible(obj, byId) &&
                (meshes[obj.objId]?.triangles?.isNotEmpty() == true)
        }

        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("[Content_Types].xml"))
            zip.write(CONTENT_TYPES_XML.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("_rels/.rels"))
            zip.write(RELS_XML.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("3D/3dmodel.model"))
            val modelXml = build3mfModelXml(projectName, visibleSolids, meshes)
            zip.write(modelXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return baos.toByteArray()
    }

    private fun build3mfModelXml(
        projectName: String,
        solids: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): String {
        val sb = StringBuilder(4096)
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<model unit="millimeter" xml:lang="en-US" xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02">""")
        sb.appendLine("""  <metadata name="Title">${escapeXml(projectName.ifBlank { "Formia CAD" })}</metadata>""")
        sb.appendLine("""  <metadata name="Application">Formia CAD</metadata>""")
        sb.appendLine("""  <resources>""")

        if (solids.isNotEmpty()) {
            sb.appendLine("""    <basematerials id="1">""")
            for (obj in solids) {
                val rgb = String.format(Locale.US, "#%06X", (obj.colorHex and 0xFFFFFFL).toInt())
                sb.appendLine("""      <base name="${escapeXml(obj.name)}" displaycolor="$rgb"/>""")
            }
            sb.appendLine("""    </basematerials>""")
        }

        val mmScale = CadKernelMath.UNITS_TO_MM
        val buildObjectIds = ArrayList<Int>(solids.size)
        solids.forEachIndexed { solidIdx, obj ->
            val mesh = meshes[obj.objId] ?: return@forEachIndexed
            val resourceId = solidIdx + 2
            buildObjectIds.add(resourceId)

            val welded = ManifoldRpcCodec.weldMeshVertices(mesh)
            sb.appendLine("""    <object id="$resourceId" name="${escapeXml(obj.name)}" type="model" pid="1" pindex="$solidIdx">""")
            sb.appendLine("""      <mesh>""")
            sb.appendLine("""        <vertices>""")
            if (welded != null) {
                val verts = welded.vertices
                var i = 0
                while (i + 2 < verts.size) {
                    sb.appendLine(
                        String.format(
                            Locale.US,
                            """          <vertex x="%.5f" y="%.5f" z="%.5f"/>""",
                            verts[i] * mmScale,
                            verts[i + 1] * mmScale,
                            verts[i + 2] * mmScale,
                        )
                    )
                    i += 3
                }
                sb.appendLine("""        </vertices>""")
                sb.appendLine("""        <triangles>""")
                val idxs = welded.indices
                var t = 0
                while (t + 2 < idxs.size) {
                    sb.appendLine("""          <triangle v1="${idxs[t]}" v2="${idxs[t + 1]}" v3="${idxs[t + 2]}"/>""")
                    t += 3
                }
            } else {
                var vBase = 0
                for (tri in mesh.triangles) {
                    sb.appendLine(String.format(Locale.US, """          <vertex x="%.5f" y="%.5f" z="%.5f"/>""", tri.v0.x * mmScale, tri.v0.y * mmScale, tri.v0.z * mmScale))
                    sb.appendLine(String.format(Locale.US, """          <vertex x="%.5f" y="%.5f" z="%.5f"/>""", tri.v1.x * mmScale, tri.v1.y * mmScale, tri.v1.z * mmScale))
                    sb.appendLine(String.format(Locale.US, """          <vertex x="%.5f" y="%.5f" z="%.5f"/>""", tri.v2.x * mmScale, tri.v2.y * mmScale, tri.v2.z * mmScale))
                }
                sb.appendLine("""        </vertices>""")
                sb.appendLine("""        <triangles>""")
                repeat(mesh.triangles.size) {
                    sb.appendLine("""          <triangle v1="$vBase" v2="${vBase + 1}" v3="${vBase + 2}"/>""")
                    vBase += 3
                }
            }
            sb.appendLine("""        </triangles>""")
            sb.appendLine("""      </mesh>""")
            sb.appendLine("""    </object>""")
        }

        sb.appendLine("""  </resources>""")
        sb.appendLine("""  <build>""")
        for (id in buildObjectIds) {
            sb.appendLine("""    <item objectid="$id"/>""")
        }
        sb.appendLine("""  </build>""")
        sb.appendLine("""</model>""")
        return sb.toString()
    }

    /**
     * Generates a compliant glTF 2.0 binary (`.glb`) in standard glTF meters (`1 unit = 10 mm = 0.01 m`).
     */
    fun generateGlb(
        projectName: String,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): ByteArray {
        val byId = objects.associateBy { it.objId }
        val visibleSolids = objects.filter { obj ->
            obj.kind.isGeometryKind &&
                SceneHierarchy.isEffectivelyVisible(obj, byId) &&
                (meshes[obj.objId]?.triangles?.isNotEmpty() == true)
        }

        // Convert Formia scene units (10 mm) to glTF canonical meters (0.01 m)
        val metersPerUnit = 0.01f
        val binStream = ByteArrayOutputStream(8192)
        val bufferViews = ArrayList<String>()
        val accessors = ArrayList<String>()
        val gltfMeshes = ArrayList<String>()
        val nodes = ArrayList<String>()
        val materials = ArrayList<String>()

        fun padBinTo4() {
            while (binStream.size() % 4 != 0) {
                binStream.write(0)
            }
        }

        visibleSolids.forEachIndexed { idx, obj ->
            val mesh = meshes[obj.objId] ?: return@forEachIndexed
            val triCount = mesh.triangles.size
            if (triCount == 0) return@forEachIndexed
            val vertCount = triCount * 3

            val posBuf = ByteBuffer.allocate(vertCount * 12).order(ByteOrder.LITTLE_ENDIAN)
            val normBuf = ByteBuffer.allocate(vertCount * 12).order(ByteOrder.LITTLE_ENDIAN)
            val idxBuf = ByteBuffer.allocate(vertCount * 4).order(ByteOrder.LITTLE_ENDIAN)

            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var minZ = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var maxZ = Float.NEGATIVE_INFINITY

            var vIndex = 0
            for (tri in mesh.triangles) {
                val n = tri.normal.normalized()
                for (pt in arrayOf(tri.v0, tri.v1, tri.v2)) {
                    val x = pt.x * metersPerUnit
                    val y = pt.y * metersPerUnit
                    val z = pt.z * metersPerUnit
                    minX = min(minX, x); maxX = max(maxX, x)
                    minY = min(minY, y); maxY = max(maxY, y)
                    minZ = min(minZ, z); maxZ = max(maxZ, z)
                    posBuf.putFloat(x).putFloat(y).putFloat(z)
                    normBuf.putFloat(n.x).putFloat(n.y).putFloat(n.z)
                    idxBuf.putInt(vIndex++)
                }
            }

            // Write POSITION buffer view + accessor
            padBinTo4()
            val posOffset = binStream.size()
            val posBytes = posBuf.array()
            binStream.write(posBytes)
            val posViewIdx = bufferViews.size
            bufferViews.add("""{"buffer":0,"byteOffset":$posOffset,"byteLength":${posBytes.size},"target":34962}""")
            val posAccIdx = accessors.size
            accessors.add(
                String.format(
                    Locale.US,
                    """{"bufferView":$posViewIdx,"componentType":5126,"count":$vertCount,"type":"VEC3","min":[%.6f,%.6f,%.6f],"max":[%.6f,%.6f,%.6f]}""",
                    minX, minY, minZ, maxX, maxY, maxZ,
                )
            )

            // Write NORMAL buffer view + accessor
            padBinTo4()
            val normOffset = binStream.size()
            val normBytes = normBuf.array()
            binStream.write(normBytes)
            val normViewIdx = bufferViews.size
            bufferViews.add("""{"buffer":0,"byteOffset":$normOffset,"byteLength":${normBytes.size},"target":34962}""")
            val normAccIdx = accessors.size
            accessors.add("""{"bufferView":$normViewIdx,"componentType":5126,"count":$vertCount,"type":"VEC3"}""")

            // Write INDICES buffer view + accessor
            padBinTo4()
            val idxOffset = binStream.size()
            val idxBytes = idxBuf.array()
            binStream.write(idxBytes)
            val idxViewIdx = bufferViews.size
            bufferViews.add("""{"buffer":0,"byteOffset":$idxOffset,"byteLength":${idxBytes.size},"target":34963}""")
            val idxAccIdx = accessors.size
            accessors.add("""{"bufferView":$idxViewIdx,"componentType":5125,"count":$vertCount,"type":"SCALAR"}""")

            val r = ((obj.colorHex ushr 16) and 0xFFL) / 255.0f
            val g = ((obj.colorHex ushr 8) and 0xFFL) / 255.0f
            val b = (obj.colorHex and 0xFFL) / 255.0f
            val matIdx = materials.size
            materials.add(
                String.format(
                    Locale.US,
                    """{"name":%s,"pbrMetallicRoughness":{"baseColorFactor":[%.4f,%.4f,%.4f,1.0],"metallicFactor":0.25,"roughnessFactor":0.45},"doubleSided":true}""",
                    ManifoldRpcCodec.quoteJsonString(obj.name),
                    r, g, b,
                )
            )

            val meshIdx = gltfMeshes.size
            gltfMeshes.add(
                """{"name":${ManifoldRpcCodec.quoteJsonString(obj.name)},"primitives":[{"attributes":{"POSITION":$posAccIdx,"NORMAL":$normAccIdx},"indices":$idxAccIdx,"material":$matIdx,"mode":4}]}"""
            )
            nodes.add("""{"name":${ManifoldRpcCodec.quoteJsonString(obj.name)},"mesh":$meshIdx}""")
        }

        padBinTo4()
        val binRaw = binStream.toByteArray()
        val nodeIndices = (0 until nodes.size).joinToString(",")
        val buffersJson = if (binRaw.isNotEmpty()) """[{"byteLength":${binRaw.size}}]""" else """[]"""

        val sceneJson = buildString {
            append("""{"asset":{"version":"2.0","generator":"Formia CAD","extras":{"project":""")
            append(ManifoldRpcCodec.quoteJsonString(projectName.ifBlank { "Formia CAD" }))
            append(""","units":"meters (1 scene unit = 10 mm)"}},""")
            append(""""scene":0,"scenes":[{"name":"Scene","nodes":[$nodeIndices]}],""")
            append(""""nodes":[${nodes.joinToString(",")}],""")
            append(""""meshes":[${gltfMeshes.joinToString(",")}],""")
            append(""""materials":[${materials.joinToString(",")}],""")
            append(""""accessors":[${accessors.joinToString(",")}],""")
            append(""""bufferViews":[${bufferViews.joinToString(",")}],""")
            append(""""buffers":$buffersJson}""")
        }

        val jsonBytesRaw = sceneJson.toByteArray(Charsets.UTF_8)
        val jsonPadding = (4 - (jsonBytesRaw.size % 4)) % 4
        val jsonChunkLen = jsonBytesRaw.size + jsonPadding
        val hasBin = binRaw.isNotEmpty()
        val totalLength = 12 + 8 + jsonChunkLen + (if (hasBin) 8 + binRaw.size else 0)

        val out = ByteBuffer.allocate(totalLength).order(ByteOrder.LITTLE_ENDIAN)
        // GLB Header
        out.putInt(0x46546C67) // "glTF"
        out.putInt(2)          // version 2
        out.putInt(totalLength)

        // JSON chunk
        out.putInt(jsonChunkLen)
        out.putInt(0x4E4F534A) // "JSON"
        out.put(jsonBytesRaw)
        repeat(jsonPadding) { out.put(0x20.toByte()) }

        // BIN chunk
        if (hasBin) {
            out.putInt(binRaw.size)
            out.putInt(0x004E4942) // "BIN\0"
            out.put(binRaw)
        }
        return out.array()
    }

    private fun escapeXml(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private const val CONTENT_TYPES_XML = """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="model" ContentType="application/vnd.ms-package.3dmanufacturing-3dmodel+xml"/>
</Types>
"""

    private const val RELS_XML = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Target="/3D/3dmodel.model" Id="rel0" Type="http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel"/>
</Relationships>
"""
}
