package com.example

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * WebView lifecycle stress: overlapping calls, a renderer crash during an in-flight
 * operation, repeated create/dispose cycles with WebView release checks, and bounded
 * process memory growth.
 */
@RunWith(AndroidJUnit4::class)
class WebViewManifoldLifecycleInstrumentedTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(240)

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

    private fun expectedUnionVolume(operation: BooleanOperation): Float = when (operation) {
        BooleanOperation.UNION -> 15_000f
        BooleanOperation.INTERSECT -> 1_000f
        BooleanOperation.DIFFERENCE -> 7_000f
    }

    private fun assertValidBoxResult(descriptor: CadObjectDescriptor?, operation: BooleanOperation, id: String) {
        assertNotNull("$id: expected a descriptor", descriptor)
        assertEquals(id, descriptor!!.objId)
        val rebuilt = MeshBuilder.buildMesh(descriptor)
        assertTrue("$id: result must be watertight", CadKernelMath.isWatertight(rebuilt))
        val expected = expectedUnionVolume(operation)
        assertEquals("$id: volume", expected, CadKernelMath.signedVolumeMm3(rebuilt), 30f)
    }

    private fun releaseWebView(transport: WebViewManifoldTransport) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ManifoldAndroidTestSupport.waitForCondition(15_000, "WebView teardown") {
            var released = false
            instrumentation.runOnMainSync { released = !transport.hasWebViewForTest() }
            released
        }
    }

    @Test
    fun overlappingCalls_returnMatchingResultsWithoutCrossTalk() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val supportsRealKernel = ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context)
        val transport = WebViewManifoldTransport(context)
        val fallback = CountingFallbackKernel()
        val kernel = HybridManifoldGeometryKernel(
            transport = transport,
            fallback = fallback,
            rpcTimeoutMs = 30_000L,
        )
        try {
            val operations = listOf(
                BooleanOperation.UNION,
                BooleanOperation.INTERSECT,
                BooleanOperation.DIFFERENCE,
            )
            val results = coroutineScope {
                (0 until 9).map { index ->
                    async(Dispatchers.Default) {
                        val operation = operations[index % operations.size]
                        val id = "overlap_$index"
                        val descriptor = kernel.booleanOperation(
                            meshA = boxA,
                            meshB = boxB,
                            operation = operation,
                            resultId = id,
                            resultName = id,
                            colorHex = 0xFF22D3EEL,
                        )
                        Triple(index, operation, descriptor)
                    }
                }.awaitAll()
            }
            for ((index, operation, descriptor) in results) {
                assertValidBoxResult(descriptor, operation, "overlap_$index")
            }
            if (supportsRealKernel) {
                assertEquals("Modern WebView must serve all overlapping calls", 0, fallback.booleanCalls)
            } else {
                assertTrue("Old WebView must route all calls through fallback", fallback.booleanCalls >= 9)
            }
        } finally {
            kernel.dispose()
            releaseWebView(transport)
        }
    }

    @Test
    fun rendererCrashDuringInFlightLargeMesh_fallsBackAndRecovers() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assumeTrue(
            "This test needs WebAssembly support to prove the first call used WebView",
            ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context),
        )
        val sphere = ManifoldAndroidTestSupport.buildUvSphereMesh(radius = 1f, stacks = 16, slices = 24)
        val innerBox = MeshBuilder.buildMesh(
            CadObjectDescriptor(objId = "inner", name = "Inner", kind = CadKind.BOX, width = 0.4f, height = 0.4f, depth = 0.4f),
        )
        val sourceVolume = CadKernelMath.signedVolumeMm3(sphere)
        val transport = WebViewManifoldTransport(context)
        val fallback = CountingFallbackKernel()
        val kernel = HybridManifoldGeometryKernel(
            transport = transport,
            fallback = fallback,
            rpcTimeoutMs = 30_000L,
        )
        try {
            val inFlight = async(Dispatchers.Default) {
                kernel.booleanOperation(
                    meshA = sphere,
                    meshB = innerBox,
                    operation = BooleanOperation.UNION,
                    resultId = "crash_large_union",
                    resultName = "Crash Large Union",
                    colorHex = 0xFF22D3EEL,
                )
            }
            delay(40)
            transport.simulateRendererCrashForTest()
            assertFalse("Crash must mark transport unavailable", transport.isAvailable)
            val first = withTimeout(60_000) { inFlight.await() }
            assertNotNull("In-flight operation must complete through WebView or fallback", first)
            val rebuilt = MeshBuilder.buildMesh(first!!)
            assertTrue("In-flight result must be watertight", CadKernelMath.isWatertight(rebuilt))
            assertTrue(
                "In-flight union volume ${CadKernelMath.signedVolumeMm3(rebuilt)} must stay near source $sourceVolume",
                abs(CadKernelMath.signedVolumeMm3(rebuilt) - sourceVolume) <= sourceVolume * 0.04f,
            )

            val fallbackCallsAfterFirst = fallback.booleanCalls
            val next = kernel.booleanOperation(
                meshA = boxA,
                meshB = boxB,
                operation = BooleanOperation.UNION,
                resultId = "after_large_crash",
                resultName = "After Large Crash",
                colorHex = 0xFF22D3EEL,
            )
            assertValidBoxResult(next, BooleanOperation.UNION, "after_large_crash")
            assertEquals(
                "Next call after crash must use the fallback",
                fallbackCallsAfterFirst + 1,
                fallback.booleanCalls,
            )
        } finally {
            kernel.dispose()
            releaseWebView(transport)
        }
    }

    @Test
    fun repeatedCreateDisposeCycles_releaseWebViewsAndBoundMemory() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val supportsRealKernel = ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context)

        suspend fun runCycle(label: String) {
            val transport = WebViewManifoldTransport(context)
            val fallback = CountingFallbackKernel()
            val kernel = HybridManifoldGeometryKernel(
                transport = transport,
                fallback = fallback,
                rpcTimeoutMs = 30_000L,
            )
            try {
                assertValidBoxResult(
                    kernel.booleanOperation(
                        meshA = boxA,
                        meshB = boxB,
                        operation = BooleanOperation.UNION,
                        resultId = label,
                        resultName = label,
                        colorHex = 0xFF22D3EEL,
                    ),
                    BooleanOperation.UNION,
                    label,
                )
                if (supportsRealKernel) {
                    assertEquals("$label must use the real WebView kernel", 0, fallback.booleanCalls)
                }
            } finally {
                kernel.dispose()
            }
            assertFalse("$label: disposed transport must be unavailable", transport.isAvailable)
            releaseWebView(transport)
        }

        // Warm up WebView process initialization before measuring memory growth.
        runCycle("warmup_cycle")

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pidArray = intArrayOf(Process.myPid())
        fun totalPssKb(): Int {
            Runtime.getRuntime().gc()
            SystemClock.sleep(150)
            return activityManager.getProcessMemoryInfo(pidArray).firstOrNull()?.totalPss ?: 0
        }
        val beforePssKb = totalPssKb()
        for (cycle in 0 until 4) {
            runCycle("cycle_$cycle")
        }
        val afterPssKb = totalPssKb()
        val growthKb = afterPssKb - beforePssKb
        assertTrue(
            "PSS grew by ${growthKb}KB across create/dispose cycles (limit 192MB)",
            growthKb < 192 * 1024,
        )
    }
}
