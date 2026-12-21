package com.example

import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.CadMesh
import com.example.cad.GeometryKernel
import com.example.cad.HybridManifoldGeometryKernel
import com.example.cad.KotlinDeterministicKernel
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.cad.WebViewManifoldTransport
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * On-device failure paths for the WebView Manifold transport: call timeout, init timeout,
 * missing/corrupt WASM assets, renderer crash, fallback to the Kotlin kernel, and recovery
 * on the following calls.
 */
@RunWith(AndroidJUnit4::class)
class WebViewManifoldKernelRecoveryInstrumentedTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(120)

    private val boxA = MeshBuilder.buildMesh(
        CadObjectDescriptor(objId = "a", name = "A", kind = CadKind.BOX, width = 2f, height = 2f, depth = 2f),
    )
    private val boxB = MeshBuilder.buildMesh(
        CadObjectDescriptor(
            objId = "b",
            name = "B",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
            posX = 1f,
            posY = 1f,
            posZ = 1f,
        ),
    )

    private class CountingFallbackKernel(
        private val delegate: GeometryKernel = KotlinDeterministicKernel,
    ) : GeometryKernel {
        override val engineName: String = "CountingFallback"
        var booleanCalls: Int = 0

        override suspend fun booleanOperation(
            meshA: CadMesh,
            meshB: CadMesh,
            operation: BooleanOperation,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? {
            booleanCalls++
            return delegate.booleanOperation(meshA, meshB, operation, resultId, resultName, colorHex)
        }

        override suspend fun hollowShellOperation(
            mesh: CadMesh,
            wallThicknessUnits: Float,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? =
            delegate.hollowShellOperation(mesh, wallThicknessUnits, resultId, resultName, colorHex)

        override suspend fun planarSplitOperation(
            mesh: CadMesh,
            normal: Vec3,
            offsetUnits: Float,
            resultIdPos: String,
            resultIdNeg: String,
            baseName: String,
            colorHex: Long,
        ): Pair<CadObjectDescriptor, CadObjectDescriptor>? =
            delegate.planarSplitOperation(mesh, normal, offsetUnits, resultIdPos, resultIdNeg, baseName, colorHex)

        override suspend fun smoothRefineOperation(
            mesh: CadMesh,
            subdivisions: Int,
            creaseAngleDeg: Float,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? =
            delegate.smoothRefineOperation(mesh, subdivisions, creaseAngleDeg, resultId, resultName, colorHex)

        override suspend fun convexHullOperation(
            meshes: List<CadMesh>,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? = delegate.convexHullOperation(meshes, resultId, resultName, colorHex)
    }

    private fun provider(
        context: Context,
        overrides: Map<String, ByteArray?>,
    ): (String) -> InputStream = { name ->
        if (overrides.containsKey(name)) {
            val bytes = overrides[name] ?: throw FileNotFoundException("injected missing $name")
            ByteArrayInputStream(bytes)
        } else {
            context.applicationContext.assets.open("kernel/$name")
        }
    }

    private fun assertValidUnion(descriptor: CadObjectDescriptor?, label: String) {
        assertNotNull("$label: fallback must return a result", descriptor)
        val rebuilt = MeshBuilder.buildMesh(descriptor!!)
        assertTrue("$label: fallback mesh must be watertight", CadKernelMath.isWatertight(rebuilt))
        assertEquals("$label: fallback union volume", 15_000f, CadKernelMath.signedVolumeMm3(rebuilt), 20f)
    }

    private suspend fun union(
        kernel: HybridManifoldGeometryKernel,
        resultId: String,
    ): CadObjectDescriptor? = kernel.booleanOperation(
        meshA = boxA,
        meshB = boxB,
        operation = BooleanOperation.UNION,
        resultId = resultId,
        resultName = resultId,
        colorHex = 0xFF22D3EEL,
    )

    @Test
    fun webViewCallTimeout_fallsBackAndNextCallWorks() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val silentBridge = """
            <!DOCTYPE html>
            <html><body><script>
              window.formiaKernelCall = function () { /* intentionally never replies */ };
              window.FormiaKernelBridge.onReady();
            </script></body></html>
        """.trimIndent().toByteArray()
        val transport = WebViewManifoldTransport(
            context = context,
            kernelAssetProvider = provider(context, mapOf("bridge.html" to silentBridge)),
            kernelInitTimeoutMs = 5_000L,
        )
        val fallback = CountingFallbackKernel()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = fallback, rpcTimeoutMs = 300L)
        try {
            val firstStarted = SystemClock.elapsedRealtime()
            val first = union(kernel, "timeout_first")
            val firstElapsed = SystemClock.elapsedRealtime() - firstStarted
            assertValidUnion(first, "first call after WebView timeout")
            assertEquals("Timed-out call must use the fallback", 1, fallback.booleanCalls)
            assertTrue("Timeout fallback took ${firstElapsed}ms", firstElapsed < 10_000L)

            val second = union(kernel, "timeout_second")
            assertValidUnion(second, "second call after WebView timeout")
            assertEquals("Next call must still complete through fallback", 2, fallback.booleanCalls)
        } finally {
            kernel.dispose()
        }
    }

    @Test
    fun webViewInitTimeout_fallsBackAndNextCallWorks() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val neverReadyBridge = "<!DOCTYPE html><html><body>no kernel here</body></html>".toByteArray()
        val transport = WebViewManifoldTransport(
            context = context,
            kernelAssetProvider = provider(context, mapOf("bridge.html" to neverReadyBridge)),
            kernelInitTimeoutMs = 400L,
        )
        val fallback = CountingFallbackKernel()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = fallback, rpcTimeoutMs = 1_000L)
        try {
            val started = SystemClock.elapsedRealtime()
            assertValidUnion(union(kernel, "init_timeout_first"), "first call after init timeout")
            val elapsed = SystemClock.elapsedRealtime() - started
            assertEquals(1, fallback.booleanCalls)
            assertTrue("Init timeout fallback took ${elapsed}ms", elapsed < 10_000L)

            assertValidUnion(union(kernel, "init_timeout_second"), "second call after init timeout")
            assertEquals(2, fallback.booleanCalls)
        } finally {
            kernel.dispose()
        }
    }

    @Test
    fun missingAndCorruptWasm_fallBackAndHealthyTransportRecovers() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cases = listOf<Pair<String, ByteArray?>>(
            "missing" to null,
            "corrupt" to "this is not a wasm module".toByteArray(),
        )
        for ((label, wasmBytes) in cases) {
            val transport = WebViewManifoldTransport(
                context = context,
                kernelAssetProvider = provider(context, mapOf("manifold.wasm" to wasmBytes)),
                kernelInitTimeoutMs = 2_000L,
            )
            val fallback = CountingFallbackKernel()
            val kernel = HybridManifoldGeometryKernel(transport, fallback = fallback, rpcTimeoutMs = 2_000L)
            try {
                assertValidUnion(union(kernel, "${label}_first"), "$label asset first call")
                assertEquals("$label asset must trigger fallback", 1, fallback.booleanCalls)
                assertFalse("$label asset must disable the WebView transport", transport.isAvailable)

                assertValidUnion(union(kernel, "${label}_second"), "$label asset second call")
                assertEquals("$label asset next call must still work via fallback", 2, fallback.booleanCalls)
            } finally {
                kernel.dispose()
            }
        }

        // A fresh transport after the failure uses the real WebView kernel again when supported.
        val healthyTransport = WebViewManifoldTransport(context)
        val healthyFallback = CountingFallbackKernel()
        val healthyKernel = HybridManifoldGeometryKernel(
            healthyTransport,
            fallback = healthyFallback,
            rpcTimeoutMs = 20_000L,
        )
        try {
            assertValidUnion(union(healthyKernel, "healthy_after_asset_failure"), "healthy transport")
            if (ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context)) {
                assertEquals("Healthy WebView transport must not use fallback", 0, healthyFallback.booleanCalls)
            }
        } finally {
            healthyKernel.dispose()
        }
    }

    @Test
    fun rendererCrash_fallsBackImmediatelyAndNextCallsWork() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assumeTrue(
            "This test needs WebAssembly support to prove the first call used WebView",
            ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context),
        )
        val transport = WebViewManifoldTransport(context)
        val fallback = CountingFallbackKernel()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = fallback, rpcTimeoutMs = 20_000L)
        try {
            assertValidUnion(union(kernel, "crash_before"), "call before renderer crash")
            assertEquals("First call must use the real WebView kernel", 0, fallback.booleanCalls)

            transport.simulateRendererCrashForTest()
            assertFalse("Renderer crash must mark transport unavailable", transport.isAvailable)

            val started = SystemClock.elapsedRealtime()
            assertValidUnion(union(kernel, "crash_after_first"), "first call after renderer crash")
            val elapsed = SystemClock.elapsedRealtime() - started
            assertEquals("Crash must route to fallback", 1, fallback.booleanCalls)
            assertTrue("Crash fallback took ${elapsed}ms", elapsed < 5_000L)

            assertValidUnion(union(kernel, "crash_after_second"), "second call after renderer crash")
            assertEquals("Next call must still work through fallback", 2, fallback.booleanCalls)
        } finally {
            kernel.dispose()
        }
    }

    @Test
    fun legacyWebView_failsCapabilityProbeQuicklyAndUsesFallback() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assumeTrue(
            "Only exercises WebViews without WebAssembly or modern JavaScript",
            !ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context),
        )
        val transport = WebViewManifoldTransport(context)
        val fallback = CountingFallbackKernel()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = fallback, rpcTimeoutMs = 2_000L)
        try {
            val started = SystemClock.elapsedRealtime()
            assertValidUnion(union(kernel, "legacy_probe_first"), "first call on legacy WebView")
            val elapsed = SystemClock.elapsedRealtime() - started
            assertEquals("Legacy WebView must route through fallback", 1, fallback.booleanCalls)
            assertFalse(
                "Capability probe must disable unsupported WebView transport",
                transport.isAvailable,
            )
            assertTrue(
                "Legacy WebView capability fallback took ${elapsed}ms (must avoid the 10s kernel init timeout)",
                elapsed < 6_000L,
            )

            assertValidUnion(union(kernel, "legacy_probe_second"), "second call on legacy WebView")
            assertEquals("Next call must stay on fallback", 2, fallback.booleanCalls)
        } finally {
            kernel.dispose()
        }
    }
}
