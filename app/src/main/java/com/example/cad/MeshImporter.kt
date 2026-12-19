package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToLong

data class ImportedMeshResult(
    val descriptor: CadObjectDescriptor,
    val triangleCount: Int,
    val vertexCount: Int,
    val isWatertight: Boolean,
    val formatLabel: String,
)

/**
 * Pure-Kotlin mesh importer for Binary STL, ASCII STL, Wavefront OBJ, and 3MF (ZIP/XML).
 * Coordinates are converted from millimeters into Formia scene units (1 unit = 10 mm),
 * centered horizontally around origin, and rested on Y = 0.
 *
 * Enforces explicit hard limits with descriptive [KernelOpOutcome.Failure] diagnostics
 * instead of silently truncating imported geometry.
 */
object MeshImporter {
    const val MAX_IMPORT_TRIANGLES: Int = CsgSolver.MAX_TRIANGLES
    const val MAX_IMPORT_BYTES: Int = 25 * 1024 * 1024
    const val MAX_MODEL_XML_BYTES: Int = 24 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES: Int = 64

    fun importFromBytes(
        fileName: String,
        bytes: ByteArray,
        objId: String = "imp_${System.currentTimeMillis()}",
        colorHex: Long = 0xFF9FB8CC,
    ): KernelOpOutcome<ImportedMeshResult> {
        if (bytes.isEmpty()) {
            return KernelOpOutcome.Failure("Imported file is empty.")
        }
        if (bytes.size > MAX_IMPORT_BYTES) {
            return KernelOpOutcome.Failure("File exceeds the ${MAX_IMPORT_BYTES / (1024 * 1024)} MB import limit.")
        }

        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.US)
        return when {
            ext == "3mf" || (ext.isEmpty() && isZipHeader(bytes)) ->
                parse3mf(fileName, bytes, objId, colorHex)
            ext == "obj" ->
                parseObj(fileName, bytes, objId, colorHex)
            ext == "stl" ->
                parseStl(fileName, bytes, objId, colorHex)
            else -> {
                // Header-based fallback for URIs without file extensions
                when {
                    isZipHeader(bytes) -> parse3mf(fileName, bytes, objId, colorHex)
                    looksLikeExactBinaryStl(bytes) -> parseBinaryStl(fileName, bytes, objId, colorHex)
                    else -> {
                        val preview = String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8)
                        when {
                            preview.contains("facet normal", ignoreCase = true) ||
                                preview.trimStart().startsWith("solid ", ignoreCase = true) ->
                                parseAsciiStl(fileName, bytes, objId, colorHex)
                            preview.contains("\nv ") || preview.trimStart().startsWith("v ") ||
                                preview.contains("\nf ") ->
                                parseObj(fileName, bytes, objId, colorHex)
                            else ->
                                KernelOpOutcome.Failure("Unsupported mesh format. Choose an .stl, .obj, or .3mf file.")
                        }
                    }
                }
            }
        }
    }

    private fun isZipHeader(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 'P'.code.toByte() &&
            bytes[1] == 'K'.code.toByte() &&
            bytes[2] == 3.toByte() &&
            bytes[3] == 4.toByte()

    private fun readUInt32LE(bytes: ByteArray, offset: Int): Long {
        val b0 = bytes[offset].toLong() and 0xFFL
        val b1 = bytes[offset + 1].toLong() and 0xFFL
        val b2 = bytes[offset + 2].toLong() and 0xFFL
        val b3 = bytes[offset + 3].toLong() and 0xFFL
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun looksLikeExactBinaryStl(bytes: ByteArray): Boolean {
        if (bytes.size < 84) return false
        val triCount = readUInt32LE(bytes, 80)
        if (triCount <= 0L) return false
        return 84L + 50L * triCount == bytes.size.toLong()
    }

    private fun parseStl(
        fileName: String,
        bytes: ByteArray,
        objId: String,
        colorHex: Long,
    ): KernelOpOutcome<ImportedMeshResult> {
        // Check exact Binary STL byte length first because some binary STLs start with "solid".
        if (looksLikeExactBinaryStl(bytes)) {
            return parseBinaryStl(fileName, bytes, objId, colorHex)
        }
        val asciiHead = String(bytes, 0, minOf(bytes.size, 1024), Charsets.UTF_8)
        if (asciiHead.trimStart().startsWith("solid", ignoreCase = true) &&
            asciiHead.contains("facet", ignoreCase = true)
        ) {
            return parseAsciiStl(fileName, bytes, objId, colorHex)
        }
        if (bytes.size >= 84) {
            return parseBinaryStl(fileName, bytes, objId, colorHex)
        }
        return parseAsciiStl(fileName, bytes, objId, colorHex)
    }

    private fun parseBinaryStl(
        fileName: String,
        bytes: ByteArray,
        objId: String,
        colorHex: Long,
    ): KernelOpOutcome<ImportedMeshResult> {
        if (bytes.size < 84) {
            return KernelOpOutcome.Failure("Binary STL header is truncated.")
        }
        val triCount = readUInt32LE(bytes, 80)
        if (triCount <= 0L) {
            return KernelOpOutcome.Failure("Binary STL contains zero triangles.")
        }
        if (triCount > MAX_IMPORT_TRIANGLES.toLong()) {
            return KernelOpOutcome.Failure(
                "Binary STL has $triCount triangles, exceeding the $MAX_IMPORT_TRIANGLES-triangle import limit."
            )
        }
        val expectedSize = 84L + 50L * triCount
        if (bytes.size.toLong() < expectedSize) {
            return KernelOpOutcome.Failure(
                "Binary STL is truncated (expected $expectedSize bytes, got ${bytes.size})."
            )
        }

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(84)
        val rawVerts = ArrayList<Vec3>(triCount.toInt() * 3)
        for (i in 0 until triCount.toInt()) {
            // Skip facet normal (3 floats) — recomputed cleanly from winding
            buf.float
            buf.float
            buf.float
            val v0x = buf.float
            val v0y = buf.float
            val v0z = buf.float
            val v1x = buf.float
            val v1y = buf.float
            val v1z = buf.float
            val v2x = buf.float
            val v2y = buf.float
            val v2z = buf.float
            buf.short // attribute byte count
            if (!v0x.isFinite() || !v0y.isFinite() || !v0z.isFinite() ||
                !v1x.isFinite() || !v1y.isFinite() || !v1z.isFinite() ||
                !v2x.isFinite() || !v2y.isFinite() || !v2z.isFinite()
            ) {
                return KernelOpOutcome.Failure("Binary STL contains invalid non-finite vertex coordinates.")
            }
            rawVerts.add(Vec3(v0x, v0y, v0z))
            rawVerts.add(Vec3(v1x, v1y, v1z))
            rawVerts.add(Vec3(v2x, v2y, v2z))
        }

        return finalizeMesh(
            fileName = fileName,
            objId = objId,
            colorHex = colorHex,
            formatLabel = "Binary STL",
            unitToMm = 1f,
            triangleVerticesMm = rawVerts,
        )
    }

    private fun parseAsciiStl(
        fileName: String,
        bytes: ByteArray,
        objId: String,
        colorHex: Long,
    ): KernelOpOutcome<ImportedMeshResult> {
        val text = String(bytes, Charsets.UTF_8)
        val rawVerts = ArrayList<Vec3>(256)
        val currentTri = ArrayList<Vec3>(3)

        val whitespace = Regex("\\s+")
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (!line.startsWith("vertex", ignoreCase = true)) continue
            val parts = line.split(whitespace)
            if (parts.size < 4) {
                return KernelOpOutcome.Failure("ASCII STL has a malformed vertex line: \"$line\"")
            }
            val x = parts[1].toFloatOrNull()
            val y = parts[2].toFloatOrNull()
            val z = parts[3].toFloatOrNull()
            if (x == null || y == null || z == null || !x.isFinite() || !y.isFinite() || !z.isFinite()) {
                return KernelOpOutcome.Failure("ASCII STL contains invalid vertex coordinates: \"$line\"")
            }
            currentTri.add(Vec3(x, y, z))
            if (currentTri.size == 3) {
                val nextTriCount = (rawVerts.size / 3) + 1
                if (nextTriCount > MAX_IMPORT_TRIANGLES) {
                    return KernelOpOutcome.Failure(
                        "ASCII STL exceeds the $MAX_IMPORT_TRIANGLES-triangle import limit."
                    )
                }
                rawVerts.addAll(currentTri)
                currentTri.clear()
            }
        }

        if (rawVerts.isEmpty()) {
            return KernelOpOutcome.Failure("ASCII STL contains no valid triangle facets.")
        }
        return finalizeMesh(
            fileName = fileName,
            objId = objId,
            colorHex = colorHex,
            formatLabel = "ASCII STL",
            unitToMm = 1f,
            triangleVerticesMm = rawVerts,
        )
    }

    private fun parseObj(
        fileName: String,
        bytes: ByteArray,
        objId: String,
        colorHex: Long,
    ): KernelOpOutcome<ImportedMeshResult> {
        val text = String(bytes, Charsets.UTF_8)
        val positions = ArrayList<Vec3>(256)
        val rawVerts = ArrayList<Vec3>(512)
        val whitespace = Regex("\\s+")

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith('#')) continue
            if (line.startsWith("v ") || line.startsWith("v\t")) {
                val parts = line.split(whitespace)
                if (parts.size < 4) {
                    return KernelOpOutcome.Failure("OBJ contains a malformed vertex line: \"$line\"")
                }
                val x = parts[1].toFloatOrNull()
                val y = parts[2].toFloatOrNull()
                val z = parts[3].toFloatOrNull()
                if (x == null || y == null || z == null || !x.isFinite() || !y.isFinite() || !z.isFinite()) {
                    return KernelOpOutcome.Failure("OBJ contains invalid vertex coordinates: \"$line\"")
                }
                positions.add(Vec3(x, y, z))
            } else if (line.startsWith("f ") || line.startsWith("f\t")) {
                val parts = line.split(whitespace)
                if (parts.size < 4) continue
                val poly = ArrayList<Int>(parts.size - 1)
                for (i in 1 until parts.size) {
                    val idxToken = parts[i].substringBefore('/')
                    val rawIdx = idxToken.toIntOrNull()
                        ?: return KernelOpOutcome.Failure("OBJ contains a malformed face index: \"${parts[i]}\"")
                    val resolved = if (rawIdx < 0) positions.size + rawIdx else rawIdx - 1
                    if (resolved !in positions.indices) {
                        return KernelOpOutcome.Failure("OBJ face index $rawIdx is out of range (${positions.size} vertices).")
                    }
                    poly.add(resolved)
                }
                for (i in 1 until poly.size - 1) {
                    val nextTriCount = (rawVerts.size / 3) + 1
                    if (nextTriCount > MAX_IMPORT_TRIANGLES) {
                        return KernelOpOutcome.Failure(
                            "OBJ exceeds the $MAX_IMPORT_TRIANGLES-triangle import limit."
                        )
                    }
                    rawVerts.add(positions[poly[0]])
                    rawVerts.add(positions[poly[i]])
                    rawVerts.add(positions[poly[i + 1]])
                }
            }
        }

        if (rawVerts.isEmpty()) {
            return KernelOpOutcome.Failure("OBJ file contains no valid triangle faces.")
        }
        return finalizeMesh(
            fileName = fileName,
            objId = objId,
            colorHex = colorHex,
            formatLabel = "Wavefront OBJ",
            unitToMm = 1f,
            triangleVerticesMm = rawVerts,
        )
    }

    private fun parse3mf(
        fileName: String,
        bytes: ByteArray,
        objId: String,
        colorHex: Long,
    ): KernelOpOutcome<ImportedMeshResult> {
        val modelXmlPayloads = ArrayList<ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entriesRead = 0
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entriesRead++
                    if (entriesRead > MAX_ZIP_ENTRIES) {
                        return KernelOpOutcome.Failure("3MF archive contains too many entries (limit: $MAX_ZIP_ENTRIES).")
                    }
                    val entryName = entry.name.lowercase(Locale.US)
                    if (!entry.isDirectory && entryName.endsWith(".model")) {
                        val content = readBoundedStream(zis, MAX_MODEL_XML_BYTES)
                            ?: return KernelOpOutcome.Failure(
                                "3MF model XML exceeds the ${MAX_MODEL_XML_BYTES / (1024 * 1024)} MB safety limit."
                            )
                        modelXmlPayloads.add(content)
                    }
                    zis.closeEntry()
                }
            }
        } catch (err: Exception) {
            return KernelOpOutcome.Failure("Failed to read 3MF archive: ${err.localizedMessage ?: "corrupt ZIP"}")
        }

        if (modelXmlPayloads.isEmpty()) {
            return KernelOpOutcome.Failure("3MF archive does not contain a .model mesh file.")
        }

        val rawVerts = ArrayList<Vec3>(512)
        var detectedUnitToMm = 1f
        for (payload in modelXmlPayloads) {
            val doc = try {
                val factory = DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = false
                    isExpandEntityReferences = false
                    runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                    runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                    runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                }
                factory.newDocumentBuilder().parse(ByteArrayInputStream(payload))
            } catch (err: Exception) {
                return KernelOpOutcome.Failure("Invalid 3MF model XML: ${err.localizedMessage ?: "parse error"}")
            }

            val root = doc.documentElement
            val unitAttr = root?.getAttribute("unit")?.lowercase(Locale.US).orEmpty()
            detectedUnitToMm = when (unitAttr) {
                "micron" -> 0.001f
                "centimeter" -> 10f
                "meter" -> 1000f
                "inch" -> 25.4f
                "foot" -> 304.8f
                else -> 1f // millimeter default per 3MF spec
            }

            val meshNodes = doc.getElementsByTagName("mesh")
            for (mIdx in 0 until meshNodes.length) {
                val meshEl = meshNodes.item(mIdx) as? Element ?: continue
                val localVerts = ArrayList<Vec3>(128)
                val vNodes = meshEl.getElementsByTagName("vertex")
                for (vIdx in 0 until vNodes.length) {
                    val vEl = vNodes.item(vIdx) as? Element ?: continue
                    val x = vEl.getAttribute("x").toFloatOrNull()
                    val y = vEl.getAttribute("y").toFloatOrNull()
                    val z = vEl.getAttribute("z").toFloatOrNull()
                    if (x == null || y == null || z == null || !x.isFinite() || !y.isFinite() || !z.isFinite()) {
                        return KernelOpOutcome.Failure("3MF mesh contains invalid vertex coordinates.")
                    }
                    localVerts.add(Vec3(x * detectedUnitToMm, y * detectedUnitToMm, z * detectedUnitToMm))
                }

                val tNodes = meshEl.getElementsByTagName("triangle")
                for (tIdx in 0 until tNodes.length) {
                    val tEl = tNodes.item(tIdx) as? Element ?: continue
                    val i1 = tEl.getAttribute("v1").toIntOrNull()
                    val i2 = tEl.getAttribute("v2").toIntOrNull()
                    val i3 = tEl.getAttribute("v3").toIntOrNull()
                    if (i1 == null || i2 == null || i3 == null ||
                        i1 !in localVerts.indices || i2 !in localVerts.indices || i3 !in localVerts.indices
                    ) {
                        return KernelOpOutcome.Failure("3MF triangle references an out-of-range vertex index.")
                    }
                    val nextTriCount = (rawVerts.size / 3) + 1
                    if (nextTriCount > MAX_IMPORT_TRIANGLES) {
                        return KernelOpOutcome.Failure(
                            "3MF exceeds the $MAX_IMPORT_TRIANGLES-triangle import limit."
                        )
                    }
                    rawVerts.add(localVerts[i1])
                    rawVerts.add(localVerts[i2])
                    rawVerts.add(localVerts[i3])
                }
            }
        }

        if (rawVerts.isEmpty()) {
            return KernelOpOutcome.Failure("3MF model contains no triangle geometry.")
        }
        return finalizeMesh(
            fileName = fileName,
            objId = objId,
            colorHex = colorHex,
            formatLabel = "3MF",
            unitToMm = 1f, // already converted using model unit attribute
            triangleVerticesMm = rawVerts,
        )
    }

    private fun readBoundedStream(input: ZipInputStream, maxBytes: Int): ByteArray? {
        val baos = ByteArrayOutputStream(8192)
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            baos.write(buffer, 0, read)
        }
        return baos.toByteArray()
    }

    private fun finalizeMesh(
        fileName: String,
        objId: String,
        colorHex: Long,
        formatLabel: String,
        unitToMm: Float,
        triangleVerticesMm: List<Vec3>,
    ): KernelOpOutcome<ImportedMeshResult> {
        if (triangleVerticesMm.size < 3 || triangleVerticesMm.size % 3 != 0) {
            return KernelOpOutcome.Failure("$formatLabel did not produce complete triangles.")
        }

        val mmToUnits = unitToMm * CadKernelMath.MM_TO_UNITS
        var bMin = Vec3(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        var bMax = Vec3(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)

        val sceneVerts = ArrayList<Vec3>(triangleVerticesMm.size)
        for (v in triangleVerticesMm) {
            val sv = Vec3(v.x * mmToUnits, v.y * mmToUnits, v.z * mmToUnits)
            sceneVerts.add(sv)
            bMin = Vec3.min(bMin, sv)
            bMax = Vec3.max(bMax, sv)
        }

        val offsetX = (bMin.x + bMax.x) * 0.5f
        val offsetY = bMin.y
        val offsetZ = (bMin.z + bMax.z) * 0.5f

        val quantScale = 10_000f // 0.0001 scene unit = 0.001 mm weld tolerance
        val vertexMap = HashMap<Triple<Long, Long, Long>, Int>(sceneVerts.size / 2)
        val bakedVerts = ArrayList<Float>(sceneVerts.size)
        val bakedIdxs = ArrayList<Int>(sceneVerts.size)

        fun intern(v: Vec3): Int {
            val x = v.x - offsetX
            val y = v.y - offsetY
            val z = v.z - offsetZ
            val key = Triple(
                (x * quantScale).roundToLong(),
                (y * quantScale).roundToLong(),
                (z * quantScale).roundToLong(),
            )
            return vertexMap.getOrPut(key) {
                val idx = bakedVerts.size / 3
                bakedVerts.add(x)
                bakedVerts.add(y)
                bakedVerts.add(z)
                idx
            }
        }

        var t = 0
        while (t + 2 < sceneVerts.size) {
            val i0 = intern(sceneVerts[t])
            val i1 = intern(sceneVerts[t + 1])
            val i2 = intern(sceneVerts[t + 2])
            if (i0 != i1 && i1 != i2 && i2 != i0) {
                bakedIdxs.add(i0)
                bakedIdxs.add(i1)
                bakedIdxs.add(i2)
            }
            t += 3
        }

        val triCount = bakedIdxs.size / 3
        if (triCount == 0) {
            return KernelOpOutcome.Failure("$formatLabel contained only degenerate zero-area triangles.")
        }

        val cleanName = fileName
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .replace(Regex("[_\\-]+"), " ")
            .trim()
            .ifBlank { "Imported Mesh" }
            .take(48)

        val descriptor = CadObjectDescriptor(
            objId = objId,
            name = cleanName,
            kind = CadKind.CSG_RESULT,
            width = (bMax.x - bMin.x).coerceAtLeast(0.05f),
            height = (bMax.y - bMin.y).coerceAtLeast(0.05f),
            depth = (bMax.z - bMin.z).coerceAtLeast(0.05f),
            colorHex = colorHex,
            bakedVertices = bakedVerts,
            bakedIndices = bakedIdxs,
        )

        val builtMesh = MeshBuilder.buildMesh(descriptor)
        val watertight = CadKernelMath.isWatertight(builtMesh)

        return KernelOpOutcome.Success(
            ImportedMeshResult(
                descriptor = descriptor,
                triangleCount = triCount,
                vertexCount = bakedVerts.size / 3,
                isWatertight = watertight,
                formatLabel = formatLabel,
            )
        )
    }
}
