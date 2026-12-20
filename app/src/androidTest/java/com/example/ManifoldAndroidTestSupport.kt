package com.example

import android.content.Context
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cad.CadMesh
import com.example.cad.CadTriangle
import com.example.cad.CadWeldedMesh
import com.example.cad.Vec3
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object ManifoldAndroidTestSupport {

    fun fixtureJson(): JSONObject {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val text = instrumentation.context.assets
            .open("manifold_kernel_fixtures.json")
            .bufferedReader()
            .use { it.readText() }
        return JSONObject(text)
    }

    fun fixtureMesh(fixture: JSONObject, name: String): CadWeldedMesh {
        val obj = fixture.getJSONObject("meshes").getJSONObject(name)
        val verticesJson = obj.getJSONArray("vertices")
        val vertices = FloatArray(verticesJson.length()) { verticesJson.getDouble(it).toFloat() }
        val indicesJson = obj.getJSONArray("indices")
        val indices = IntArray(indicesJson.length()) { indicesJson.getInt(it) }
        return CadWeldedMesh(vertices, indices)
    }

    /**
     * Feature-detects the WebView capabilities the bundled kernel needs. Old emulator
     * images (API 24/28) can ship a WebView without WebAssembly or without the modern
     * JavaScript syntax used by manifold.js; those runs still exercise the Kotlin fallback,
     * recovery paths, and app-flow tests while strict real-kernel tests are skipped.
     */
    fun webViewSupportsWebAssembly(context: Context): Boolean {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var result: String? = null
        var view: WebView? = null
        instrumentation.runOnMainSync {
            val webView = WebView(context.applicationContext)
            view = webView
            webView.settings.javaScriptEnabled = true
            val script = """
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
            webView.evaluateJavascript(script) { value ->
                result = value
                latch.countDown()
            }
        }
        val completed = latch.await(10, TimeUnit.SECONDS)
        instrumentation.runOnMainSync { runCatching { view?.destroy() } }
        return completed && result?.contains("true") == true
    }

    fun waitForCondition(timeoutMs: Long, label: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(25L)
        }
        check(condition()) { "Timed out after ${timeoutMs}ms waiting for $label" }
    }

    /** Builds a closed UV sphere mesh with outward-facing triangles for large-mesh tests. */
    fun buildUvSphereMesh(radius: Float, stacks: Int, slices: Int): CadMesh {
        fun point(stack: Int, slice: Int): Vec3 {
            val phi = stack.toFloat() / stacks * PI.toFloat()
            val theta = (slice % slices).toFloat() / slices * 2f * PI.toFloat()
            val sinPhi = sin(phi)
            return Vec3(
                radius * sinPhi * cos(theta),
                radius * cos(phi),
                radius * sinPhi * sin(theta),
            )
        }

        val triangles = ArrayList<CadTriangle>(stacks * slices * 2)
        fun addTriangle(a: Vec3, b: Vec3, c: Vec3) {
            val cross = (b - a).cross(c - a)
            if (cross.lengthSquared() <= 1e-12f) return
            val centroid = (a + b + c) * (1f / 3f)
            if (cross.dot(centroid) < 0f) {
                triangles.add(CadTriangle(a, c, b, cross.normalized() * -1f))
            } else {
                triangles.add(CadTriangle(a, b, c, cross.normalized()))
            }
        }

        for (stack in 0 until stacks) {
            for (slice in 0 until slices) {
                val p00 = point(stack, slice)
                val p01 = point(stack, slice + 1)
                val p10 = point(stack + 1, slice)
                val p11 = point(stack + 1, slice + 1)
                addTriangle(p00, p10, p11)
                addTriangle(p00, p11, p01)
            }
        }
        return CadMesh(
            triangles = triangles,
            edges = emptyList(),
            boundsMin = Vec3(-radius, -radius, -radius),
            boundsMax = Vec3(radius, radius, radius),
        )
    }
}
