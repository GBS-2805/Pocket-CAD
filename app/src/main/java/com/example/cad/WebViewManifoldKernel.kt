package com.example.cad

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToLong

data class CadWeldedMesh(
    val vertices: FloatArray,
    val indices: IntArray,
)

data class ManifoldRpcResponse(
    val id: String,
    val ok: Boolean,
    val vertices: FloatArray = FloatArray(0),
    val indices: IntArray = IntArray(0),
    val volumeUnits3: Double = 0.0,
    val areaUnits2: Double = 0.0,
    val error: String? = null,
    val secondaryVertices: FloatArray = FloatArray(0),
    val secondaryIndices: IntArray = IntArray(0),
)

/**
 * Pure Kotlin mesh-welding and JSON-RPC codec for Manifold 3.5.5 WebView transport.
 * Designed with zero Android dependencies so all geometry packing and RPC parsing run on JVM tests.
 */
object ManifoldRpcCodec {
    private const val WELD_QUANTIZATION = 10000.0
    private data class QuantizedVertexKey(val x: Long, val y: Long, val z: Long)

    fun weldMeshVertices(mesh: CadMesh): CadWeldedMesh? {
        if (mesh.triangles.isEmpty()) return null

        val verts = ArrayList<Float>(mesh.triangles.size * 3)
        val idxs = ArrayList<Int>(mesh.triangles.size * 3)
        val internMap = HashMap<QuantizedVertexKey, Int>(mesh.triangles.size * 2)

        fun intern(v: Vec3): Int {
            val key = QuantizedVertexKey(
                x = (v.x.toDouble() * WELD_QUANTIZATION).roundToLong(),
                y = (v.y.toDouble() * WELD_QUANTIZATION).roundToLong(),
                z = (v.z.toDouble() * WELD_QUANTIZATION).roundToLong(),
            )
            return internMap.getOrPut(key) {
                val index = verts.size / 3
                // Store the snapped position, not the raw float. Near-coplanar
                // rotated Float32 meshes can differ by 1 ULP and make Manifold
                // emit folded sliver triangles; a shared 1e-4 grid avoids that.
                verts.add((key.x / WELD_QUANTIZATION).toFloat())
                verts.add((key.y / WELD_QUANTIZATION).toFloat())
                verts.add((key.z / WELD_QUANTIZATION).toFloat())
                index
            }
        }

        for (tri in mesh.triangles) {
            if ((tri.v1 - tri.v0).cross(tri.v2 - tri.v0).lengthSquared() <= 1e-10f) continue
            val i0 = intern(tri.v0)
            val i1 = intern(tri.v1)
            val i2 = intern(tri.v2)
            if (i0 == i1 || i1 == i2 || i2 == i0) continue
            idxs.add(i0)
            idxs.add(i1)
            idxs.add(i2)
        }

        if (idxs.size < 3 || verts.size < 9) return null
        return CadWeldedMesh(
            vertices = verts.toFloatArray(),
            indices = idxs.toIntArray(),
        )
    }

    fun encodeBooleanRequest(
        id: String,
        operation: BooleanOperation,
        meshA: CadWeldedMesh,
        meshB: CadWeldedMesh,
    ): String {
        val estimatedCap = 128 + (meshA.vertices.size + meshB.vertices.size) * 9 +
            (meshA.indices.size + meshB.indices.size) * 5
        val sb = StringBuilder(estimatedCap)
        sb.append('{')
        sb.append("\"id\":").append(quoteJsonString(id)).append(',')
        sb.append("\"op\":\"boolean\",")
        sb.append("\"args\":{")
        sb.append("\"operation\":\"").append(operation.name).append("\",")
        sb.append("\"vertA\":")
        appendFloatArray(sb, meshA.vertices)
        sb.append(",\"idxA\":")
        appendIntArray(sb, meshA.indices)
        sb.append(",\"vertB\":")
        appendFloatArray(sb, meshB.vertices)
        sb.append(",\"idxB\":")
        appendIntArray(sb, meshB.indices)
        sb.append("}}")
        return sb.toString()
    }

    fun encodeHollowShellRequest(
        id: String,
        mesh: CadWeldedMesh,
        wallUnits: Float,
    ): String = buildSingleMeshRequest(
        id = id,
        op = "hollowShell",
        meshA = mesh,
        meshB = null,
    ) { sb ->
        sb.append(",\"wallUnits\":").append(if (wallUnits.isFinite()) wallUnits else 0.2f)
    }

    fun encodeSplitByPlaneRequest(
        id: String,
        mesh: CadWeldedMesh,
        normal: Vec3,
        offsetUnits: Float,
    ): String = buildSingleMeshRequest(
        id = id,
        op = "splitByPlane",
        meshA = mesh,
        meshB = null,
    ) { sb ->
        val n = normal.normalized()
        sb.append(",\"normal\":[").append(n.x).append(',').append(n.y).append(',').append(n.z).append(']')
        sb.append(",\"offset\":").append(if (offsetUnits.isFinite()) offsetUnits else 0f)
    }

    fun encodeSmoothRefineRequest(
        id: String,
        mesh: CadWeldedMesh,
        subdivisions: Int,
        creaseAngleDeg: Float,
    ): String = buildSingleMeshRequest(
        id = id,
        op = "smoothRefine",
        meshA = mesh,
        meshB = null,
    ) { sb ->
        sb.append(",\"subdivisions\":").append(subdivisions.coerceIn(2, 5))
        sb.append(",\"creaseAngleDeg\":").append(creaseAngleDeg.coerceIn(15f, 89f))
    }

    fun encodeConvexHullRequest(
        id: String,
        meshA: CadWeldedMesh,
        meshB: CadWeldedMesh? = null,
    ): String = buildSingleMeshRequest(
        id = id,
        op = "convexHull",
        meshA = meshA,
        meshB = meshB,
    )

    private inline fun buildSingleMeshRequest(
        id: String,
        op: String,
        meshA: CadWeldedMesh,
        meshB: CadWeldedMesh?,
        extraArgs: (StringBuilder) -> Unit = {},
    ): String {
        val bSize = meshB?.let { it.vertices.size * 9 + it.indices.size * 5 } ?: 0
        val estimatedCap = 128 + meshA.vertices.size * 9 + meshA.indices.size * 5 + bSize
        val sb = StringBuilder(estimatedCap)
        sb.append('{')
        sb.append("\"id\":").append(quoteJsonString(id)).append(',')
        sb.append("\"op\":").append(quoteJsonString(op)).append(',')
        sb.append("\"args\":{")
        sb.append("\"vertA\":")
        appendFloatArray(sb, meshA.vertices)
        sb.append(",\"idxA\":")
        appendIntArray(sb, meshA.indices)
        if (meshB != null) {
            sb.append(",\"vertB\":")
            appendFloatArray(sb, meshB.vertices)
            sb.append(",\"idxB\":")
            appendIntArray(sb, meshB.indices)
        }
        extraArgs(sb)
        sb.append("}}")
        return sb.toString()
    }

    fun parseResponse(json: String): ManifoldRpcResponse? {
        val scanner = JsonScanner(json)
        return runCatching { scanner.readResponseObject() }.getOrNull()
    }

    fun extractResponseId(json: String): String? {
        val idx = json.indexOf("\"id\"")
        if (idx < 0) return null
        val colon = json.indexOf(':', idx + 4)
        if (colon < 0) return null
        var p = colon + 1
        while (p < json.length && json[p].isWhitespace()) p++
        if (p >= json.length || json[p] != '"') return null
        p++
        val sb = StringBuilder()
        while (p < json.length) {
            val ch = json[p++]
            if (ch == '"') return sb.toString()
            if (ch == '\\' && p < json.length) {
                sb.append(json[p++])
            } else {
                sb.append(ch)
            }
        }
        return null
    }

    fun packCsgDescriptor(
        vertices: FloatArray,
        indices: IntArray,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (
            vertices.size < 9 ||
            indices.size < 3 ||
            vertices.size % 3 != 0 ||
            indices.size % 3 != 0
        ) return null

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        val vertCount = vertices.size / 3
        for (idx in indices) {
            if (idx < 0 || idx >= vertCount) return null
            val b = idx * 3
            val x = vertices[b]
            val y = vertices[b + 1]
            val z = vertices[b + 2]
            if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return null
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (z < minZ) minZ = z
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
            if (z > maxZ) maxZ = z
        }

        if (!minX.isFinite() || !maxX.isFinite()) return null

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f

        val packedVerts = ArrayList<Float>(vertices.size)
        var i = 0
        while (i + 2 < vertices.size) {
            packedVerts.add(vertices[i] - cx)
            packedVerts.add(vertices[i + 1] - cy)
            packedVerts.add(vertices[i + 2] - cz)
            i += 3
        }

        val packedIndices = ArrayList<Int>(indices.size)
        for (idx in indices) {
            packedIndices.add(idx)
        }

        return CadObjectDescriptor(
            objId = resultId,
            name = resultName,
            kind = CadKind.CSG_RESULT,
            posX = cx,
            posY = cy,
            posZ = cz,
            width = (maxX - minX).coerceAtLeast(0.2f),
            height = (maxY - minY).coerceAtLeast(0.2f),
            depth = (maxZ - minZ).coerceAtLeast(0.2f),
            colorHex = colorHex,
            bakedVertices = packedVerts,
            bakedIndices = packedIndices,
        )
    }

    fun quoteJsonString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') {
                    sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun appendFloatArray(sb: StringBuilder, values: FloatArray) {
        sb.append('[')
        for (i in values.indices) {
            if (i > 0) sb.append(',')
            val v = values[i]
            sb.append(if (v.isFinite()) v else 0f)
        }
        sb.append(']')
    }

    private fun appendIntArray(sb: StringBuilder, values: IntArray) {
        sb.append('[')
        for (i in values.indices) {
            if (i > 0) sb.append(',')
            sb.append(values[i])
        }
        sb.append(']')
    }

    private class JsonScanner(private val src: String) {
        private var pos = 0

        fun readResponseObject(): ManifoldRpcResponse {
            skipWhitespace()
            expect('{')
            var id = ""
            var ok = false
            var vertices = FloatArray(0)
            var indices = IntArray(0)
            var volumeUnits3 = 0.0
            var areaUnits2 = 0.0
            var error: String? = null
            var secondaryVertices = FloatArray(0)
            var secondaryIndices = IntArray(0)

            skipWhitespace()
            if (peek() == '}') {
                pos++
                return ManifoldRpcResponse(
                    id = id,
                    ok = ok,
                    vertices = vertices,
                    indices = indices,
                    volumeUnits3 = volumeUnits3,
                    areaUnits2 = areaUnits2,
                    error = error,
                    secondaryVertices = secondaryVertices,
                    secondaryIndices = secondaryIndices,
                )
            }

            while (pos < src.length) {
                val key = readString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                when (key) {
                    "id" -> id = readNullableString() ?: ""
                    "ok" -> ok = readBoolean()
                    "vertices" -> vertices = readFloatArray()
                    "indices" -> indices = readIntArray()
                    "secondaryVertices" -> secondaryVertices = readFloatArray()
                    "secondaryIndices" -> secondaryIndices = readIntArray()
                    "volumeUnits3" -> volumeUnits3 = readDouble()
                    "areaUnits2" -> areaUnits2 = readDouble()
                    "error" -> error = readNullableString()
                    else -> skipValue()
                }
                skipWhitespace()
                when (peek()) {
                    ',' -> {
                        pos++
                        skipWhitespace()
                    }
                    '}' -> {
                        pos++
                        break
                    }
                    else -> error("Unexpected token at $pos")
                }
            }
            return ManifoldRpcResponse(
                id = id,
                ok = ok,
                vertices = vertices,
                indices = indices,
                volumeUnits3 = volumeUnits3,
                areaUnits2 = areaUnits2,
                error = error,
                secondaryVertices = secondaryVertices,
                secondaryIndices = secondaryIndices,
            )
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

        private fun expect(ch: Char) {
            if (pos >= src.length || src[pos] != ch) error("Expected '$ch' at $pos")
            pos++
        }

        private fun readNullableString(): String? {
            skipWhitespace()
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            return readString()
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\' && pos < src.length) {
                    val esc = src[pos++]
                    when (esc) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> if (pos + 4 <= src.length) {
                            val code = src.substring(pos, pos + 4).toInt(16)
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun readBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else if (src.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                error("Expected boolean at $pos")
            }
        }

        private fun readNumberToken(): String {
            val start = pos
            while (pos < src.length) {
                val c = src[pos]
                if (c in '0'..'9' || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    pos++
                } else {
                    break
                }
            }
            if (pos == start) error("Expected number at $pos")
            return src.substring(start, pos)
        }

        private fun readDouble(): Double = readNumberToken().toDouble()

        private fun readFloatArray(): FloatArray {
            if (src.startsWith("null", pos)) {
                pos += 4
                return FloatArray(0)
            }
            expect('[')
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return FloatArray(0)
            }
            val list = ArrayList<Float>(64)
            while (pos < src.length) {
                skipWhitespace()
                list.add(readNumberToken().toFloat())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        break
                    }
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
            return list.toFloatArray()
        }

        private fun readIntArray(): IntArray {
            if (src.startsWith("null", pos)) {
                pos += 4
                return IntArray(0)
            }
            expect('[')
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return IntArray(0)
            }
            val list = ArrayList<Int>(64)
            while (pos < src.length) {
                skipWhitespace()
                list.add(readNumberToken().toDouble().toInt())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        break
                    }
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
            return list.toIntArray()
        }

        private fun skipValue() {
            skipWhitespace()
            when (peek()) {
                '"' -> readString()
                '{' -> {
                    pos++
                    skipWhitespace()
                    if (peek() == '}') {
                        pos++
                        return
                    }
                    while (pos < src.length) {
                        readString()
                        skipWhitespace()
                        expect(':')
                        skipValue()
                        skipWhitespace()
                        if (peek() == ',') {
                            pos++
                            skipWhitespace()
                        } else if (peek() == '}') {
                            pos++
                            break
                        } else {
                            error("Invalid object at $pos")
                        }
                    }
                }
                '[' -> {
                    pos++
                    skipWhitespace()
                    if (peek() == ']') {
                        pos++
                        return
                    }
                    while (pos < src.length) {
                        skipValue()
                        skipWhitespace()
                        if (peek() == ',') {
                            pos++
                        } else if (peek() == ']') {
                            pos++
                            break
                        } else {
                            error("Invalid array at $pos")
                        }
                    }
                }
                't' -> readBoolean()
                'f' -> readBoolean()
                'n' -> if (src.startsWith("null", pos)) pos += 4 else error("Invalid null at $pos")
                else -> readNumberToken()
            }
        }
    }
}

/**
 * Capability probe shared by the WebView transport and device tests. Old emulator
 * images can ship a WebView without WebAssembly or without the modern JavaScript
 * syntax used by manifold.js.
 */
object WebViewKernelCapability {
    val PROBE_JS: String = """
        (function() {
          try {
            if (typeof WebAssembly !== 'object' || typeof WebAssembly.instantiate !== 'function') return 'false';
            if (typeof BigInt !== 'function') return 'false';
            if (!WebAssembly.validate(new Uint8Array([0, 97, 115, 109, 1, 0, 0, 0]))) return 'false';
            try {
              var check = new Function('var o = {a: {b: 1}}; return o?.a?.b ?? 0;');
              return String(check() === 1);
            } catch (syntaxErr) {
              return 'false';
            }
          } catch (err) {
            return 'false';
          }
        })()
    """.trimIndent()

    fun supports(evaluateJavascriptResult: String?): Boolean =
        evaluateJavascriptResult?.contains("true") == true
}

interface ManifoldRpcTransport {
    val isAvailable: Boolean
    fun prewarm() {}
    suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String?
    fun dispose() {}
}

class HybridManifoldGeometryKernel(
    private val transport: ManifoldRpcTransport,
    private val fallback: GeometryKernel = KotlinDeterministicKernel,
    private val rpcTimeoutMs: Long = 8_000L,
) : GeometryKernel {
    private val seq = AtomicLong(1L)

    override val engineName: String
        get() = if (transport.isAvailable) {
            "Manifold 3.5.5 WASM (Offline WebView)"
        } else {
            "${fallback.engineName} (Fallback)"
        }

    fun prewarm() {
        transport.prewarm()
    }

    fun dispose() {
        transport.dispose()
    }

    private suspend fun callTransport(
        requestId: String,
        payload: String,
    ): ManifoldRpcResponse? {
        val rawResponse = try {
            transport.call(requestId, payload, rpcTimeoutMs)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Exception) {
            runCatching { Log.d(TAG, "Manifold transport failed for $requestId: ${err.message}") }
            null
        } ?: return null
        val parsed = ManifoldRpcCodec.parseResponse(rawResponse) ?: return null
        if (parsed.id != requestId) {
            runCatching {
                Log.d(TAG, "Ignoring Manifold response id=${parsed.id} for request id=$requestId")
            }
            return null
        }
        return parsed
    }

    override suspend fun booleanOperation(
        meshA: CadMesh,
        meshB: CadMesh,
        operation: BooleanOperation,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (transport.isAvailable) {
            val weldedA = ManifoldRpcCodec.weldMeshVertices(meshA)
            val weldedB = ManifoldRpcCodec.weldMeshVertices(meshB)
            if (weldedA != null && weldedB != null) {
                val rpcId = "bool_${seq.getAndIncrement()}"
                val payload = ManifoldRpcCodec.encodeBooleanRequest(rpcId, operation, weldedA, weldedB)
                val parsed = callTransport(rpcId, payload)
                if (parsed != null && parsed.ok) {
                    val descriptor = ManifoldRpcCodec.packCsgDescriptor(
                        vertices = parsed.vertices,
                        indices = parsed.indices,
                        resultId = resultId,
                        resultName = resultName,
                        colorHex = colorHex,
                    )
                    if (descriptor != null) {
                        return descriptor
                    }
                } else if (parsed != null && !parsed.ok) {
                    runCatching {
                        Log.d(TAG, "Manifold WASM declined op=${operation.name}: ${parsed.error}; falling back")
                    }
                }
            }
        }

        return fallback.booleanOperation(
            meshA = meshA,
            meshB = meshB,
            operation = operation,
            resultId = resultId,
            resultName = resultName,
            colorHex = colorHex,
        )
    }

    override suspend fun hollowShellOperation(
        mesh: CadMesh,
        wallThicknessUnits: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (transport.isAvailable) {
            val welded = ManifoldRpcCodec.weldMeshVertices(mesh)
            if (welded != null) {
                val rpcId = "shell_${seq.getAndIncrement()}"
                val payload = ManifoldRpcCodec.encodeHollowShellRequest(rpcId, welded, wallThicknessUnits)
                val parsed = callTransport(rpcId, payload)
                if (parsed != null && parsed.ok) {
                    ManifoldRpcCodec.packCsgDescriptor(parsed.vertices, parsed.indices, resultId, resultName, colorHex)
                        ?.let { return it }
                }
            }
        }
        return fallback.hollowShellOperation(mesh, wallThicknessUnits, resultId, resultName, colorHex)
    }

    override suspend fun planarSplitOperation(
        mesh: CadMesh,
        normal: Vec3,
        offsetUnits: Float,
        resultIdPos: String,
        resultIdNeg: String,
        baseName: String,
        colorHex: Long,
    ): Pair<CadObjectDescriptor, CadObjectDescriptor>? {
        if (transport.isAvailable) {
            val welded = ManifoldRpcCodec.weldMeshVertices(mesh)
            if (welded != null) {
                val rpcId = "split_${seq.getAndIncrement()}"
                val payload = ManifoldRpcCodec.encodeSplitByPlaneRequest(rpcId, welded, normal, offsetUnits)
                val parsed = callTransport(rpcId, payload)
                if (parsed != null && parsed.ok && parsed.secondaryVertices.isNotEmpty() && parsed.secondaryIndices.isNotEmpty()) {
                    val pos = ManifoldRpcCodec.packCsgDescriptor(
                        parsed.vertices, parsed.indices, resultIdPos, "$baseName (+)", colorHex,
                    )
                    val neg = ManifoldRpcCodec.packCsgDescriptor(
                        parsed.secondaryVertices, parsed.secondaryIndices, resultIdNeg, "$baseName (-)", colorHex,
                    )
                    if (pos != null && neg != null) return pos to neg
                }
            }
        }
        return fallback.planarSplitOperation(mesh, normal, offsetUnits, resultIdPos, resultIdNeg, baseName, colorHex)
    }

    override suspend fun smoothRefineOperation(
        mesh: CadMesh,
        subdivisions: Int,
        creaseAngleDeg: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (transport.isAvailable) {
            val welded = ManifoldRpcCodec.weldMeshVertices(mesh)
            if (welded != null) {
                val rpcId = "smooth_${seq.getAndIncrement()}"
                val payload = ManifoldRpcCodec.encodeSmoothRefineRequest(
                    rpcId, welded, (subdivisions + 1).coerceIn(2, 4), creaseAngleDeg,
                )
                val parsed = callTransport(rpcId, payload)
                if (parsed != null && parsed.ok) {
                    ManifoldRpcCodec.packCsgDescriptor(parsed.vertices, parsed.indices, resultId, resultName, colorHex)
                        ?.let { return it }
                }
            }
        }
        return fallback.smoothRefineOperation(mesh, subdivisions, creaseAngleDeg, resultId, resultName, colorHex)
    }

    override suspend fun convexHullOperation(
        meshes: List<CadMesh>,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (transport.isAvailable && meshes.isNotEmpty() && meshes.size <= 2) {
            val weldedA = ManifoldRpcCodec.weldMeshVertices(meshes[0])
            val weldedB = meshes.getOrNull(1)?.let { ManifoldRpcCodec.weldMeshVertices(it) }
            if (weldedA != null) {
                val rpcId = "hull_${seq.getAndIncrement()}"
                val payload = ManifoldRpcCodec.encodeConvexHullRequest(rpcId, weldedA, weldedB)
                val parsed = callTransport(rpcId, payload)
                if (parsed != null && parsed.ok) {
                    ManifoldRpcCodec.packCsgDescriptor(parsed.vertices, parsed.indices, resultId, resultName, colorHex)
                        ?.let { return it }
                }
            }
        }
        return fallback.convexHullOperation(meshes, resultId, resultName, colorHex)
    }

    private companion object {
        const val TAG = "HybridManifoldKernel"
    }
}

/**
 * Offline Android WebView transport serving bundled Manifold 3.5.5 WASM assets from
 * `assets/kernel/` over a local virtual origin while rejecting all external network requests.
 */
class WebViewManifoldTransport(
    context: Context,
    private val kernelAssetProvider: (String) -> InputStream = { fileName ->
        context.applicationContext.assets.open("kernel/$fileName")
    },
    private val kernelInitTimeoutMs: Long = KERNEL_INIT_TIMEOUT_MS,
    private val requireKernelCapability: Boolean = true,
    private val onAvailabilityChanged: (() -> Unit)? = null,
) : ManifoldRpcTransport {
    private val appContext = context.applicationContext
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val rpcMutex = Mutex()
    private val disposed = AtomicBoolean(false)
    private val initFailed = AtomicBoolean(false)
    private val initStarted = AtomicBoolean(false)
    private val pendingResponses = ConcurrentHashMap<String, CompletableDeferred<String?>>()
    private val readyDeferred = CompletableDeferred<Boolean>()

    private var webView: WebView? = null

    override val isAvailable: Boolean
        get() = !disposed.get() && !initFailed.get()

    override fun prewarm() {
        if (disposed.get() || initFailed.get()) return
        mainScope.launch {
            ensureInitializedOnMain()
        }
    }

    override suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String? {
        if (!isAvailable) return null
        return rpcMutex.withLock {
            if (!isAvailable) return@withLock null
            withContext(Dispatchers.Main.immediate) {
                ensureInitializedOnMain()
            }
            val ready = withTimeoutOrNull(kernelInitTimeoutMs.coerceAtLeast(1L)) {
                readyDeferred.await()
            }
            if (ready == null) {
                Log.w(TAG, "WebView kernel init timed out; using Kotlin fallback")
                failAndTearDown()
                return@withLock null
            }
            if (!ready || !isAvailable) return@withLock null

            val responseDeferred = CompletableDeferred<String?>()
            pendingResponses[requestId] = responseDeferred
            try {
                withContext(Dispatchers.Main.immediate) {
                    val view = webView
                    if (view == null || disposed.get()) {
                        responseDeferred.complete(null)
                    } else {
                        val jsArg = ManifoldRpcCodec.quoteJsonString(requestJson)
                        view.evaluateJavascript("window.formiaKernelCall($jsArg);", null)
                    }
                }
                withTimeoutOrNull(timeoutMs) {
                    responseDeferred.await()
                }
            } finally {
                pendingResponses.remove(requestId)
            }
        }
    }

    override fun dispose() {
        if (!disposed.compareAndSet(false, true)) return
        readyDeferred.complete(false)
        pendingResponses.values.forEach { it.complete(null) }
        pendingResponses.clear()
        mainScope.launch { teardownWebView() }
        notifyAvailabilityChanged()
    }

    /**
     * Marks the WebView kernel unusable, releases waiting calls, and tears down the
     * WebView. Subsequent HybridManifoldGeometryKernel calls fall back to Kotlin.
     */
    private fun failAndTearDown() {
        initFailed.set(true)
        readyDeferred.complete(false)
        pendingResponses.values.forEach { it.complete(null) }
        pendingResponses.clear()
        mainScope.launch { teardownWebView() }
        notifyAvailabilityChanged()
    }

    private fun notifyAvailabilityChanged() {
        runCatching { onAvailabilityChanged?.invoke() }
    }

    internal fun simulateRendererCrashForTest() {
        failAndTearDown()
    }

    internal fun serveAssetForTest(uri: Uri): WebResourceResponse = serveLocalAssetOrForbid(uri)

    internal fun hasWebViewForTest(): Boolean = webView != null

    private fun teardownWebView() {
        val view = webView
        webView = null
        if (view != null) {
            runCatching {
                view.removeJavascriptInterface(JS_BRIDGE_NAME)
                view.stopLoading()
                view.destroy()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureInitializedOnMain() {
        if (disposed.get() || initFailed.get()) return
        if (!initStarted.compareAndSet(false, true)) return

        runCatching {
            val view = WebView(appContext).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    databaseEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    setSupportMultipleWindows(false)
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                }
                addJavascriptInterface(KernelJsCallback(), JS_BRIDGE_NAME)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean = true

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse {
                        val url = request?.url ?: return forbiddenResponse()
                        return serveLocalAssetOrForbid(url)
                    }

                    @RequiresApi(Build.VERSION_CODES.O)
                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: RenderProcessGoneDetail?,
                    ): Boolean {
                        Log.w(TAG, "WebView renderer gone (crashed=${detail?.didCrash()}); using Kotlin kernel fallback")
                        failAndTearDown()
                        return true
                    }
                }
            }
            webView = view
            if (requireKernelCapability) {
                probeCapabilitiesAndLoad(view)
            } else {
                view.loadUrl(ENTRY_URL)
            }
        }.onFailure { err ->
            Log.w(TAG, "WebView Manifold initialization unavailable; using Kotlin kernel fallback", err)
            failAndTearDown()
        }
    }

    private fun probeCapabilitiesAndLoad(view: WebView) {
        val settled = AtomicBoolean(false)
        val timeout = Runnable {
            if (settled.compareAndSet(false, true) && !disposed.get() && !initFailed.get()) {
                Log.w(TAG, "WebView kernel capability probe timed out; using Kotlin fallback")
                failAndTearDown()
            }
        }
        view.postDelayed(timeout, KERNEL_CAPABILITY_PROBE_TIMEOUT_MS)
        view.evaluateJavascript(WebViewKernelCapability.PROBE_JS) { raw ->
            if (!settled.compareAndSet(false, true)) return@evaluateJavascript
            view.removeCallbacks(timeout)
            if (disposed.get() || initFailed.get()) return@evaluateJavascript
            if (WebViewKernelCapability.supports(raw)) {
                runCatching { view.loadUrl(ENTRY_URL) }.onFailure { err ->
                    Log.w(TAG, "WebView Manifold load failed; using Kotlin kernel fallback", err)
                    failAndTearDown()
                }
            } else {
                Log.w(TAG, "Installed WebView lacks WebAssembly or modern JavaScript (result=$raw); using Kotlin fallback")
                failAndTearDown()
            }
        }
    }

    private fun serveLocalAssetOrForbid(uri: Uri): WebResourceResponse {
        if (uri.scheme != "https" || uri.host != VIRTUAL_HOST) {
            return forbiddenResponse()
        }
        val path = uri.path ?: return forbiddenResponse()
        if (!path.startsWith(VIRTUAL_PREFIX)) return forbiddenResponse()
        val fileName = path.removePrefix(VIRTUAL_PREFIX)
        val spec = ALLOWED_ASSETS[fileName] ?: return forbiddenResponse()

        return runCatching {
            val stream = kernelAssetProvider(fileName)
            WebResourceResponse(
                spec.mimeType,
                spec.encoding,
                200,
                "OK",
                mapOf("Access-Control-Allow-Origin" to "https://$VIRTUAL_HOST"),
                stream,
            )
        }.getOrElse {
            forbiddenResponse()
        }
    }

    private fun forbiddenResponse(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "UTF-8",
        403,
        "Forbidden",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0)),
    )

    private inner class KernelJsCallback {
        @JavascriptInterface
        fun onReady() {
            if (!disposed.get()) {
                readyDeferred.complete(true)
            }
        }

        @JavascriptInterface
        fun onInitError(message: String?) {
            Log.w(TAG, "Manifold WASM init error: $message")
            failAndTearDown()
        }

        @JavascriptInterface
        fun onResult(responseJson: String?) {
            if (responseJson.isNullOrBlank()) return
            val id = ManifoldRpcCodec.extractResponseId(responseJson)
                ?: ManifoldRpcCodec.parseResponse(responseJson)?.id
                ?: return
            pendingResponses[id]?.complete(responseJson)
        }
    }

    private data class AssetSpec(val mimeType: String, val encoding: String?)

    private companion object {
        const val TAG = "WebViewManifold"
        const val JS_BRIDGE_NAME = "FormiaKernelBridge"
        const val VIRTUAL_HOST = "appassets.androidplatform.net"
        const val VIRTUAL_PREFIX = "/assets/kernel/"
        const val ENTRY_URL = "https://$VIRTUAL_HOST${VIRTUAL_PREFIX}bridge.html"
        const val KERNEL_INIT_TIMEOUT_MS = 10_000L
        const val KERNEL_CAPABILITY_PROBE_TIMEOUT_MS = 4_000L

        val ALLOWED_ASSETS = mapOf(
            "bridge.html" to AssetSpec("text/html", "UTF-8"),
            "kernel_rpc.js" to AssetSpec("application/javascript", "UTF-8"),
            "manifold.js" to AssetSpec("application/javascript", "UTF-8"),
            "manifold.wasm" to AssetSpec("application/wasm", null),
        )
    }
}

object WebViewManifoldKernel {
    fun create(
        context: Context,
        onAvailabilityChanged: (() -> Unit)? = null,
    ): HybridManifoldGeometryKernel = HybridManifoldGeometryKernel(
        WebViewManifoldTransport(
            context = context,
            onAvailabilityChanged = onAvailabilityChanged,
        ),
    )
}
