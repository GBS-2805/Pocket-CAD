package com.example

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.CadMesh
import com.example.cad.GeometryKernel
import com.example.cad.HybridManifoldGeometryKernel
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.security.MessageDigest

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
