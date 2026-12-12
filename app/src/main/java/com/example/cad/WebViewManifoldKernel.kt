package com.example.cad

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Offscreen Android WebView bridge following the Manifold WASM JSON-RPC protocol:
 * Request:  { op, id, args }
 * Response: { id, ok, mesh: { positions, indices }, volume, area, isWatertight }
 *
 * Automatically checks whether `assets/pocket_cad_kernel.html` is bundled; when absent
 * or offline, deterministically delegates to [KotlinDeterministicKernel] with zero latency.
 */
class WebViewManifoldKernel(
    private val context: Context? = null,
    private val fallback: GeometryKernel = KotlinDeterministicKernel,
) : GeometryKernel {

    override val engineName: String
        get() = if (bridgeReady) "Manifold WASM Bridge" else fallback.engineName

    private var webView: WebView? = null
    @Volatile
    private var bridgeReady = false
    private val nextId = AtomicLong(1L)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()

    val hasBundledWasmHost: Boolean by lazy {
        val ctx = context ?: return@lazy false
        runCatching { ctx.assets.open("pocket_cad_kernel.html").close() }.isSuccess
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun ensureInitialized() {
        val ctx = context ?: return
        if (!hasBundledWasmHost || webView != null) return
        withContext(Dispatchers.Main) {
            if (webView != null) return@withContext
            val wv = WebView(ctx.applicationContext)
            wv.settings.javaScriptEnabled = true
            wv.settings.allowFileAccess = true
            wv.addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun onKernelResult(jsonStr: String) {
                        runCatching {
                            val obj = JSONObject(jsonStr)
                            val reqId = obj.optString("id")
                            pending.remove(reqId)?.complete(obj)
                        }
                    }

                    @JavascriptInterface
                    fun onKernelReady() {
                        bridgeReady = true
                    }
                },
                "FormiaKernelHost",
            )
            wv.loadUrl("file:///android_asset/pocket_cad_kernel.html")
            webView = wv
        }
    }

    override suspend fun booleanOperation(
        meshA: CadMesh,
        meshB: CadMesh,
        operation: BooleanOperation,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (hasBundledWasmHost) {
            ensureInitialized()
            val wv = webView
            if (wv != null && bridgeReady) {
                val bridgeOut = runBridgeBoolean(wv, meshA, meshB, operation, resultId, resultName, colorHex)
                if (bridgeOut != null) return bridgeOut
            }
        }
        return fallback.booleanOperation(meshA, meshB, operation, resultId, resultName, colorHex)
    }

    private suspend fun runBridgeBoolean(
        wv: WebView,
        meshA: CadMesh,
        meshB: CadMesh,
        operation: BooleanOperation,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        val id = nextId.getAndIncrement().toString()
        val deferred = CompletableDeferred<JSONObject>()
        pending[id] = deferred

        val payload = JSONObject().apply {
            put("id", id)
            put("op", "boolean")
            put(
                "args",
                JSONObject().apply {
                    put("operation", operation.name.lowercase())
                    put("meshA", packMeshJson(meshA))
                    put("meshB", packMeshJson(meshB))
                }
            )
        }

        withContext(Dispatchers.Main) {
            wv.evaluateJavascript("window.formiaDispatch && window.formiaDispatch($payload);", null)
        }

        val response = withTimeoutOrNull(4000L) { deferred.await() }
        pending.remove(id)
        if (response == null || !response.optBoolean("ok", false)) return null

        val meshObj = response.optJSONObject("mesh") ?: return null
        val posArr = meshObj.optJSONArray("positions") ?: return null
        val idxArr = meshObj.optJSONArray("indices") ?: return null
        if (posArr.length() < 9 || idxArr.length() < 3) return null

        val rawVerts = ArrayList<Float>(posArr.length())
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (i in 0 until posArr.length() step 3) {
            val x = posArr.optDouble(i).toFloat() * CadKernelMath.MM_TO_UNITS
            val y = posArr.optDouble(i + 1).toFloat() * CadKernelMath.MM_TO_UNITS
            val z = posArr.optDouble(i + 2).toFloat() * CadKernelMath.MM_TO_UNITS
            rawVerts.add(x); rawVerts.add(y); rawVerts.add(z)
            if (x < minX) minX = x; if (y < minY) minY = y; if (z < minZ) minZ = z
            if (x > maxX) maxX = x; if (y > maxY) maxY = y; if (z > maxZ) maxZ = z
        }

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val centered = ArrayList<Float>(rawVerts.size)
        for (i in 0 until rawVerts.size step 3) {
            centered.add(rawVerts[i] - cx)
            centered.add(rawVerts[i + 1] - cy)
            centered.add(rawVerts[i + 2] - cz)
        }
        val indices = ArrayList<Int>(idxArr.length())
        for (i in 0 until idxArr.length()) indices.add(idxArr.optInt(i))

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
            bakedVertices = centered,
            bakedIndices = indices,
        )
    }

    private fun packMeshJson(mesh: CadMesh): JSONObject {
        val pos = JSONArray()
        val idx = JSONArray()
        var vIdx = 0
        for (tri in mesh.triangles) {
            for (v in arrayOf(tri.v0, tri.v1, tri.v2)) {
                pos.put((v.x * CadKernelMath.UNITS_TO_MM).toDouble())
                pos.put((v.y * CadKernelMath.UNITS_TO_MM).toDouble())
                pos.put((v.z * CadKernelMath.UNITS_TO_MM).toDouble())
                idx.put(vIdx++)
            }
        }
        return JSONObject().apply {
            put("positions", pos)
            put("indices", idx)
        }
    }
}
