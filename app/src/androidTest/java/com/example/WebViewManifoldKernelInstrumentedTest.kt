package com.example

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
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
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.security.MessageDigest
import kotlin.math.max

@RunWith(AndroidJUnit4::class)
class WebViewManifoldKernelInstrumentedTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(90)

    private val kernelAssetNames = listOf(
        "bridge.html",
        "kernel_rpc.js",
        "manifold.js",
        "manifold.wasm",
        "LICENSE",
        "kernel-manifest.json",
    )

    @Test
    fun bundledKernelAssets_arePackagedInTargetApkWithPinnedHashes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packagedNames = context.assets.list("kernel").orEmpty().toSet()
        for (name in kernelAssetNames) {
            assertTrue("APK assets/kernel is missing $name", name in packagedNames)
        }

        val manifestText = context.assets.open("kernel/kernel-manifest.json")
            .bufferedReader()
            .use { it.readText() }
        val manifest = JSONObject(manifestText)
        assertEquals("3.5.5", manifest.getString("version"))
        val files = manifest.getJSONObject("files")
        for (fileName in files.keys()) {
            val expected = files.getJSONObject(fileName)
            val bytes = context.assets.open("kernel/$fileName").use { it.readBytes() }
            assertEquals("APK size for $fileName", expected.getInt("bytes"), bytes.size)
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { byte -> "%02x".format(byte) }
            assertEquals("APK SHA-256 for $fileName", expected.getString("sha256"), digest)
        }
    }

    @Test
    fun webViewKernel_runsBooleanOperationWithoutFallback() = runBlocking {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(
            "Installed WebView does not support WebAssembly",
            ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context),
        )
        val meshA = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "webview_a",
                name = "WebView A",
                kind = CadKind.BOX,
                width = 2f,
                height = 2f,
                depth = 2f,
            ),
        )
        val meshB = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "webview_b",
                name = "WebView B",
                kind = CadKind.BOX,
                width = 2f,
                height = 2f,
                depth = 2f,
                posX = 1f,
                posY = 1f,
                posZ = 1f,
            ),
        )
        val transport = WebViewManifoldTransport(context)
        val kernel = HybridManifoldGeometryKernel(
            transport = transport,
            fallback = StrictWebViewFallbackKernel(),
            rpcTimeoutMs = 20_000L,
        )
        try {
            assertTrue("WebView transport must be available", transport.isAvailable)
            assertEquals("Manifold 3.5.5 WASM (Offline WebView)", kernel.engineName)
            val result = kernel.booleanOperation(
                meshA = meshA,
                meshB = meshB,
                operation = BooleanOperation.UNION,
                resultId = "webview_union",
                resultName = "WebView Union",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WebView Manifold result without fallback", result)
            assertEquals("webview_union", result!!.objId)
            assertEquals(CadKind.CSG_RESULT, result.kind)
            val rebuilt = MeshBuilder.buildMesh(result)
            assertTrue("WebView result must be watertight", CadKernelMath.isWatertight(rebuilt))
            assertEquals(15_000f, CadKernelMath.signedVolumeMm3(rebuilt), 5f)
            assertEquals(4_200f, CadKernelMath.surfaceAreaMm2(rebuilt), 5f)
        } finally {
            kernel.dispose()
        }
    }

    @Test
    fun webViewKernel_handlesLargeMeshWithinTimeAndMemoryBudget() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        assumeTrue(
            "Installed WebView does not support WebAssembly",
            ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context),
        )
        val sphereMesh = ManifoldAndroidTestSupport.buildUvSphereMesh(radius = 1f, stacks = 64, slices = 128)
        val sourceVolume = CadKernelMath.signedVolumeMm3(sphereMesh)
        val innerBox = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "large_inner_box",
                name = "Inner Box",
                kind = CadKind.BOX,
                width = 0.4f,
                height = 0.4f,
                depth = 0.4f,
            ),
        )
        val transport = WebViewManifoldTransport(context)
        val kernel = HybridManifoldGeometryKernel(
            transport = transport,
            fallback = StrictWebViewFallbackKernel(),
            rpcTimeoutMs = 60_000L,
        )
        try {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val pidArray = intArrayOf(Process.myPid())
            val beforePssKb = activityManager.getProcessMemoryInfo(pidArray).firstOrNull()?.totalPss ?: 0
            val started = SystemClock.elapsedRealtime()
            val result = kernel.booleanOperation(
                meshA = sphereMesh,
                meshB = innerBox,
                operation = BooleanOperation.UNION,
                resultId = "large_union",
                resultName = "Large Union",
                colorHex = 0xFF22D3EEL,
            )
            val elapsedMs = SystemClock.elapsedRealtime() - started
            assertNotNull("Expected real WebView result for large mesh", result)
            val rebuilt = MeshBuilder.buildMesh(result!!)
            assertTrue("Large mesh result must be watertight", CadKernelMath.isWatertight(rebuilt))
            assertTrue("Large mesh result should keep the dense tessellation", rebuilt.triangles.size >= 10_000)
            assertEquals(
                "Large mesh union volume matches the source sphere",
                sourceVolume,
                CadKernelMath.signedVolumeMm3(rebuilt),
                max(50f, sourceVolume * 0.02f),
            )
            assertTrue("Large mesh took ${elapsedMs}ms (limit 30000ms)", elapsedMs < 30_000L)
            val afterPssKb = activityManager.getProcessMemoryInfo(pidArray).firstOrNull()?.totalPss ?: 0
            val growthKb = afterPssKb - beforePssKb
            assertTrue("Process PSS grew by ${growthKb}KB (limit 256MB)", growthKb < 256 * 1024)
            Log.i(
                "FormiaKernelPerf",
                "FORMIA_KERNEL_METRIC " + JSONObject()
                    .put("test", "webViewLargeMeshUnion")
                    .put("engine", "Manifold 3.5.5 WASM")
                    .put("apiLevel", Build.VERSION.SDK_INT)
                    .put("webViewVersion", ManifoldAndroidTestSupport.webViewVersion(context))
                    .put("sourceTriangles", sphereMesh.triangles.size)
                    .put("resultTriangles", rebuilt.triangles.size)
                    .put("elapsedMs", elapsedMs)
                    .put("pssGrowthKb", growthKb)
                    .toString(),
            )
            Unit
        } finally {
            kernel.dispose()
        }
    }

    @Test
    fun kotlinFallback_emitsPerformanceMetric() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val meshA = MeshBuilder.buildMesh(
            CadObjectDescriptor(objId = "perf_a", name = "Perf A", kind = CadKind.BOX, width = 2f, height = 2f, depth = 2f),
        )
        val meshB = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "perf_b",
                name = "Perf B",
                kind = CadKind.BOX,
                width = 2f,
                height = 2f,
                depth = 2f,
                posX = 1f,
                posY = 1f,
                posZ = 1f,
            ),
        )
        runCatching {
            KotlinDeterministicKernel.booleanOperation(meshA, meshB, BooleanOperation.UNION, "perf_warm", "Perf Warm", 0xFF22D3EEL)
        }.getOrThrow()
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pidArray = intArrayOf(Process.myPid())
        val beforePssKb = activityManager.getProcessMemoryInfo(pidArray).firstOrNull()?.totalPss ?: 0
        val started = SystemClock.elapsedRealtime()
        val result = KotlinDeterministicKernel.booleanOperation(
            meshA, meshB, BooleanOperation.UNION, "perf_fallback", "Perf Fallback", 0xFF22D3EEL,
        )
        val elapsedMs = SystemClock.elapsedRealtime() - started
        assertNotNull("Kotlin fallback must return a result", result)
        val rebuilt = MeshBuilder.buildMesh(result!!)
        assertTrue("Kotlin fallback result must be watertight", CadKernelMath.isWatertight(rebuilt))
        assertEquals(15_000f, CadKernelMath.signedVolumeMm3(rebuilt), 30f)
        val afterPssKb = activityManager.getProcessMemoryInfo(pidArray).firstOrNull()?.totalPss ?: 0
        val growthKb = afterPssKb - beforePssKb
        Log.i(
            "FormiaKernelPerf",
            "FORMIA_KERNEL_METRIC " + JSONObject()
                .put("test", "kotlinFallbackUnion")
                .put("engine", "Formia Deterministic Kernel")
                .put("apiLevel", Build.VERSION.SDK_INT)
                .put("webViewVersion", ManifoldAndroidTestSupport.webViewVersion(context))
                .put("sourceTriangles", meshA.triangles.size + meshB.triangles.size)
                .put("resultTriangles", rebuilt.triangles.size)
                .put("elapsedMs", elapsedMs)
                .put("pssGrowthKb", growthKb)
                .toString(),
        )
        Unit
    }

    private class StrictWebViewFallbackKernel : GeometryKernel {
        override val engineName: String = "StrictWebViewFallback"

        override suspend fun booleanOperation(
            meshA: CadMesh,
            meshB: CadMesh,
            operation: BooleanOperation,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? = error("Fallback must not be used when the WebView Manifold kernel is available")

        override suspend fun hollowShellOperation(
            mesh: CadMesh,
            wallThicknessUnits: Float,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? = error("Fallback must not be used when the WebView Manifold kernel is available")

        override suspend fun planarSplitOperation(
            mesh: CadMesh,
            normal: Vec3,
            offsetUnits: Float,
            resultIdPos: String,
            resultIdNeg: String,
            baseName: String,
            colorHex: Long,
        ): Pair<CadObjectDescriptor, CadObjectDescriptor>? = error("Fallback must not be used when the WebView Manifold kernel is available")

        override suspend fun smoothRefineOperation(
            mesh: CadMesh,
            subdivisions: Int,
            creaseAngleDeg: Float,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? = error("Fallback must not be used when the WebView Manifold kernel is available")

        override suspend fun convexHullOperation(
            meshes: List<CadMesh>,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? = error("Fallback must not be used when the WebView Manifold kernel is available")
    }
}
