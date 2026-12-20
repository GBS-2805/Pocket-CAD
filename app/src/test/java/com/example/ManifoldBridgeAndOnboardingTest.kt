package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.CadMesh
import com.example.cad.GeometryKernel
import com.example.cad.HybridManifoldGeometryKernel
import com.example.cad.ManifoldRpcCodec
import com.example.cad.ManifoldRpcTransport
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.LocalCadProjectStore
import com.example.data.LocalDraftStore
import com.example.data.MatcapPreset
import com.example.data.OnboardingPreferences
import com.example.data.ShadingMode
import com.example.viewmodel.CadEditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class ManifoldBridgeAndOnboardingTest {

    @Test
    fun weldMeshVertices_deduplicatesBoxCornersAndEncodesValidRpc() {
        val box = CadObjectDescriptor(
            objId = "box_a",
            name = "Box A",
            kind = CadKind.BOX,
            width = 4.8f,
            height = 2.2f,
            depth = 3.2f,
        )
        val cyl = CadObjectDescriptor(
            objId = "cyl_b",
            name = "Cyl B",
            kind = CadKind.CYLINDER,
            radius = 1.2f,
            height = 2.8f,
        )

        val meshA = MeshBuilder.buildMesh(box)
        val meshB = MeshBuilder.buildMesh(cyl)

        val weldedA = ManifoldRpcCodec.weldMeshVertices(meshA)
        val weldedB = ManifoldRpcCodec.weldMeshVertices(meshB)
        assertNotNull(weldedA)
        assertNotNull(weldedB)

        // Box has 8 unique corner vertices and 12 triangles (36 indices)
        assertEquals(8 * 3, weldedA!!.vertices.size)
        assertEquals(36, weldedA.indices.size)
        assertTrue(weldedB!!.vertices.size >= 9)
        assertEquals(0, weldedB.indices.size % 3)

        val rpcJson = ManifoldRpcCodec.encodeBooleanRequest(
            id = "req_1",
            operation = BooleanOperation.DIFFERENCE,
            meshA = weldedA,
            meshB = weldedB,
        )
        assertTrue(rpcJson.contains("\"id\":\"req_1\""))
        assertTrue(rpcJson.contains("\"op\":\"boolean\""))
        assertTrue(rpcJson.contains("\"operation\":\"DIFFERENCE\""))
        assertTrue(rpcJson.contains("\"vertA\":["))
        assertTrue(rpcJson.contains("\"idxB\":["))
    }

    @Test
    fun parseResponseAndPackDescriptor_roundTripsCenterAndDimensions() {
        val rawResponse = """
            {
              "id": "bool_42",
              "ok": true,
              "volumeUnits3": 1.0,
              "areaUnits2": 6.0,
              "vertices": [
                1.0, 2.0, 3.0,
                3.0, 2.0, 3.0,
                3.0, 4.0, 3.0,
                1.0, 4.0, 3.0,
                1.0, 2.0, 5.0,
                3.0, 2.0, 5.0,
                3.0, 4.0, 5.0,
                1.0, 4.0, 5.0
              ],
              "indices": [
                0, 2, 1, 0, 3, 2,
                4, 5, 6, 4, 6, 7,
                0, 1, 5, 0, 5, 4,
                2, 3, 7, 2, 7, 6,
                0, 4, 7, 0, 7, 3,
                1, 2, 6, 1, 6, 5
              ],
              "error": null
            }
        """.trimIndent()

        assertEquals("bool_42", ManifoldRpcCodec.extractResponseId(rawResponse))
        val parsed = ManifoldRpcCodec.parseResponse(rawResponse)
        assertNotNull(parsed)
        assertTrue(parsed!!.ok)
        assertEquals(24, parsed.vertices.size)
        assertEquals(36, parsed.indices.size)
        assertEquals(1.0, parsed.volumeUnits3, 1e-6)

        val desc = ManifoldRpcCodec.packCsgDescriptor(
            vertices = parsed.vertices,
            indices = parsed.indices,
            resultId = "res_box",
            resultName = "Result",
            colorHex = 0xFF22D3EEL,
        )
        assertNotNull(desc)
        assertEquals(CadKind.CSG_RESULT, desc!!.kind)
        assertEquals(2f, desc.posX, 1e-4f)
        assertEquals(3f, desc.posY, 1e-4f)
        assertEquals(4f, desc.posZ, 1e-4f)
        assertEquals(2f, desc.width, 1e-4f)
        assertEquals(2f, desc.height, 1e-4f)
        assertEquals(2f, desc.depth, 1e-4f)

        val rebuilt = MeshBuilder.buildMesh(desc)
        assertEquals(12, rebuilt.triangles.size)
        assertTrue(CadKernelMath.isWatertight(rebuilt))
        assertEquals(8000f, CadKernelMath.signedVolumeMm3(rebuilt), 15f)
    }

    @Test
    fun hybridKernel_usesTransportWhenAvailableAndFallsBackOnErrorOrTimeout() = runBlocking {
        val box = MeshBuilder.buildMesh(
            CadObjectDescriptor(objId = "a", name = "A", kind = CadKind.BOX, width = 3f, height = 3f, depth = 3f),
        )
        val innerBox = MeshBuilder.buildMesh(
            CadObjectDescriptor(objId = "b", name = "B", kind = CadKind.BOX, width = 1.4f, height = 4f, depth = 1.4f),
        )

        val successTransport = object : ManifoldRpcTransport {
            override val isAvailable: Boolean = true
            override suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String {
                val welded = ManifoldRpcCodec.weldMeshVertices(box)!!
                val verts = welded.vertices.joinToString(",")
                val idxs = welded.indices.joinToString(",")
                return """{"id":"$requestId","ok":true,"vertices":[$verts],"indices":[$idxs],"volumeUnits3":27.0,"areaUnits2":54.0}"""
            }
        }
        val wasmKernel = HybridManifoldGeometryKernel(successTransport)
        assertTrue(wasmKernel.engineName.contains("Manifold"))
        val wasmOut = wasmKernel.booleanOperation(box, innerBox, BooleanOperation.DIFFERENCE, "w1", "Wasm", 0xFFFFFFFFL)
        assertNotNull(wasmOut)
        assertEquals("w1", wasmOut!!.objId)

        var fallbackCalled = false
        val fakeFallback = object : GeometryKernel {
            override val engineName: String = "FakeFallback"
            override suspend fun booleanOperation(
                meshA: com.example.cad.CadMesh,
                meshB: com.example.cad.CadMesh,
                operation: BooleanOperation,
                resultId: String,
                resultName: String,
                colorHex: Long,
            ): CadObjectDescriptor {
                fallbackCalled = true
                return CadObjectDescriptor(objId = resultId, name = resultName, kind = CadKind.CSG_RESULT)
            }
        }
        val failingTransport = object : ManifoldRpcTransport {
            override val isAvailable: Boolean = true
            override suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String =
                """{"id":"$requestId","ok":false,"error":"Non-manifold input"}"""
        }
        val hybrid = HybridManifoldGeometryKernel(failingTransport, fallback = fakeFallback)
        val fallbackOut = hybrid.booleanOperation(box, innerBox, BooleanOperation.DIFFERENCE, "f1", "Fallback", 0xFFFFFFFFL)
        assertTrue(fallbackCalled)
        assertNotNull(fallbackOut)
        assertEquals("f1", fallbackOut!!.objId)

        // Also verify real Kotlin fallback computes valid cutaway volume when transport is offline
        val offlineKernel = HybridManifoldGeometryKernel(
            object : ManifoldRpcTransport {
                override val isAvailable: Boolean = false
                override suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String? = null
            },
        )
        val realFallbackOut = offlineKernel.booleanOperation(box, innerBox, BooleanOperation.DIFFERENCE, "f2", "RealFallback", 0xFFFFFFFFL)
        assertNotNull(realFallbackOut)
        val volMm3 = CadKernelMath.signedVolumeMm3(MeshBuilder.buildMesh(realFallbackOut!!))
        assertTrue("Expected volume < 27000 mm3 after subtraction, was $volMm3", abs(volMm3 - 21120f) < 500f)
    }

    @Test
    fun hybridKernel_realManifoldWasm_booleanOperationsUseRealKernelOutput() = runBlocking {
        val meshA = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "box_a",
                name = "Box A",
                kind = CadKind.BOX,
                width = 2f,
                height = 2f,
                depth = 2f,
            ),
        )
        val meshB = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "box_b",
                name = "Box B",
                kind = CadKind.BOX,
                width = 2f,
                height = 2f,
                depth = 2f,
                posX = 1f,
                posY = 1f,
                posZ = 1f,
            ),
        )
        val transport = NodeManifoldTransport()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = FailOnFallbackKernel())
        try {
            assertTrue(transport.isAvailable)
            assertEquals("Manifold 3.5.5 WASM (Offline WebView)", kernel.engineName)
            val expected = listOf(
                Triple(BooleanOperation.UNION, 15f, 42f),
                Triple(BooleanOperation.INTERSECT, 1f, 6f),
                Triple(BooleanOperation.DIFFERENCE, 7f, 24f),
            )
            for ((operation, expectedVolumeUnits3, expectedAreaUnits2) in expected) {
                val result = kernel.booleanOperation(
                    meshA = meshA,
                    meshB = meshB,
                    operation = operation,
                    resultId = "wasm_${operation.name.lowercase()}",
                    resultName = "WASM ${operation.name}",
                    colorHex = 0xFF22D3EEL,
                )
                assertNotNull("Expected real WASM result for ${operation.name}", result)
                assertEquals(CadKind.CSG_RESULT, result!!.kind)
                val rebuilt = MeshBuilder.buildMesh(result)
                assertTrue(
                    "Expected watertight WASM mesh for ${operation.name}",
                    CadKernelMath.isWatertight(rebuilt),
                )
                assertEquals(
                    "Unexpected WASM volume for ${operation.name}",
                    expectedVolumeUnits3 * 1000f,
                    CadKernelMath.signedVolumeMm3(rebuilt),
                    5f,
                )
                assertEquals(
                    "Unexpected WASM area for ${operation.name}",
                    expectedAreaUnits2 * 100f,
                    CadKernelMath.surfaceAreaMm2(rebuilt),
                    5f,
                )
            }
        } finally {
            kernel.dispose()
        }
    }

    @Test
    fun hybridKernel_realManifoldWasm_coversHullSplitSmoothAndHollowShell() = runBlocking {
        val mesh = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "box",
                name = "Box",
                kind = CadKind.BOX,
                width = 2f,
                height = 2f,
                depth = 2f,
            ),
        )
        val hullMeshA = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "hull_a",
                name = "Hull A",
                kind = CadKind.BOX,
                width = 1f,
                height = 1f,
                depth = 1f,
            ),
        )
        val hullMeshB = MeshBuilder.buildMesh(
            CadObjectDescriptor(
                objId = "hull_b",
                name = "Hull B",
                kind = CadKind.BOX,
                width = 1f,
                height = 1f,
                depth = 1f,
                posX = 1f,
            ),
        )
        val transport = NodeManifoldTransport()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = FailOnFallbackKernel())
        try {
            val split = kernel.planarSplitOperation(
                mesh = mesh,
                normal = Vec3.UNIT_X,
                offsetUnits = 0f,
                resultIdPos = "split_pos",
                resultIdNeg = "split_neg",
                baseName = "Split",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM split result", split)
            val (positive, negative) = split!!
            assertEquals("split_pos", positive.objId)
            assertEquals("Split (+)", positive.name)
            assertEquals("split_neg", negative.objId)
            assertEquals("Split (-)", negative.name)
            for (half in listOf(positive, negative)) {
                val halfMesh = MeshBuilder.buildMesh(half)
                assertTrue("Expected watertight split half", CadKernelMath.isWatertight(halfMesh))
                assertEquals(4_000f, CadKernelMath.signedVolumeMm3(halfMesh), 5f)
                assertEquals(1_600f, CadKernelMath.surfaceAreaMm2(halfMesh), 5f)
            }

            val hull = kernel.convexHullOperation(
                meshes = listOf(hullMeshA, hullMeshB),
                resultId = "hull",
                resultName = "Hull",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM convex hull result", hull)
            val hullMesh = MeshBuilder.buildMesh(hull!!)
            assertTrue("Expected watertight convex hull", CadKernelMath.isWatertight(hullMesh))
            assertEquals(2_000f, CadKernelMath.signedVolumeMm3(hullMesh), 5f)
            assertEquals(1_000f, CadKernelMath.surfaceAreaMm2(hullMesh), 5f)

            val smooth = kernel.smoothRefineOperation(
                mesh = mesh,
                subdivisions = 1,
                creaseAngleDeg = 45f,
                resultId = "smooth",
                resultName = "Smooth",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM smooth refine result", smooth)
            val smoothMesh = MeshBuilder.buildMesh(smooth!!)
            assertTrue(
                "Expected refined mesh to have more triangles than the source",
                smoothMesh.triangles.size > mesh.triangles.size,
            )
            assertEquals(8_000f, CadKernelMath.signedVolumeMm3(smoothMesh), 10f)
            assertEquals(2_400f, CadKernelMath.surfaceAreaMm2(smoothMesh), 10f)

            val shell = kernel.hollowShellOperation(
                mesh = mesh,
                wallThicknessUnits = 0.2f,
                resultId = "shell",
                resultName = "Shell",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM hollow shell result", shell)
            val shellMesh = MeshBuilder.buildMesh(shell!!)
            assertTrue("Expected watertight hollow shell", CadKernelMath.isWatertight(shellMesh))
            val shellVolumeMm3 = CadKernelMath.signedVolumeMm3(shellMesh)
            assertTrue(
                "Expected hollow shell volume between 1000 and 7000 mm3, got $shellVolumeMm3",
                shellVolumeMm3 in 1_000f..7_000f,
            )
            assertEquals(2_567.4f, shellVolumeMm3, 20f)
        } finally {
            kernel.dispose()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun cadEditorViewModel_autoShowsOnboardingOnceAndPersistsSeenFlag() = runBlocking {
        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        val tempDir = Files.createTempDirectory("formia_onboarding_vm_test").toFile()
        try {
            val draftStore = LocalDraftStore(tempDir)
            val store = LocalCadProjectStore(draftStore)
            val userId = LocalCadProjectStore.LOCAL_USER_ID
            val projectId = store.createProject(
                userId = userId,
                name = "First Launch Test",
                shadingMode = ShadingMode.MATCAP,
                matcapPreset = MatcapPreset.TITANIUM,
                gridSnap = true,
                orthographic = false,
                objects = listOf(
                    CadObjectDescriptor(objId = "box_1", name = "Box", kind = CadKind.BOX),
                ),
            ).getOrThrow()

            var seen = false
            val prefs = object : OnboardingPreferences {
                override fun hasSeenOnboarding(): Boolean = seen
                override fun markOnboardingSeen() {
                    seen = true
                }
            }

            // First launch -> shows onboarding automatically once and marks it seen
            val firstVm = CadEditorViewModel(
                repository = store,
                currentUserId = userId,
                projectId = projectId,
                localDraftStore = draftStore,
                onboardingPreferences = prefs,
            )
            kotlinx.coroutines.withTimeout(5_000L) {
                while (firstVm.uiState.value.isLoading) {
                    kotlinx.coroutines.delay(15L)
                }
            }
            assertFalse(firstVm.uiState.value.isLoading)
            assertTrue("Expected onboarding dialog to auto-open on first launch", firstVm.uiState.value.showOnboarding)
            assertTrue("Expected onboarding preference to be marked seen", seen)

            firstVm.dismissOnboardingCoach()
            assertFalse(firstVm.uiState.value.showOnboarding)

            // Re-opening manually via '?' help button still works
            firstVm.showOnboardingCoach(true)
            assertTrue(firstVm.uiState.value.showOnboarding)
            firstVm.dismissOnboardingCoach()
            assertFalse(firstVm.uiState.value.showOnboarding)

            // Subsequent launch -> does not auto-open onboarding again
            val secondVm = CadEditorViewModel(
                repository = store,
                currentUserId = userId,
                projectId = projectId,
                localDraftStore = draftStore,
                onboardingPreferences = prefs,
            )
            kotlinx.coroutines.withTimeout(5_000L) {
                while (secondVm.uiState.value.isLoading) {
                    kotlinx.coroutines.delay(15L)
                }
            }
            assertFalse(secondVm.uiState.value.isLoading)
            assertFalse("Expected onboarding to remain hidden on subsequent launches", secondVm.uiState.value.showOnboarding)
        } finally {
            tempDir.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    private class FailOnFallbackKernel : GeometryKernel {
        override val engineName: String = "FailOnFallback"

        override suspend fun booleanOperation(
            meshA: CadMesh,
            meshB: CadMesh,
            operation: BooleanOperation,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? = error("Fallback must not be used when the real Manifold kernel is available")

        override suspend fun hollowShellOperation(
            mesh: CadMesh,
            wallThicknessUnits: Float,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? = error("Fallback must not be used when the real Manifold kernel is available")

        override suspend fun planarSplitOperation(
            mesh: CadMesh,
            normal: Vec3,
            offsetUnits: Float,
            resultIdPos: String,
            resultIdNeg: String,
            baseName: String,
            colorHex: Long,
        ): Pair<CadObjectDescriptor, CadObjectDescriptor>? = error("Fallback must not be used when the real Manifold kernel is available")

        override suspend fun smoothRefineOperation(
            mesh: CadMesh,
            subdivisions: Int,
            creaseAngleDeg: Float,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? = error("Fallback must not be used when the real Manifold kernel is available")

        override suspend fun convexHullOperation(
            meshes: List<CadMesh>,
            resultId: String,
            resultName: String,
            colorHex: Long,
        ): CadObjectDescriptor? = error("Fallback must not be used when the real Manifold kernel is available")
    }

    private class NodeManifoldTransport : ManifoldRpcTransport {
        private val process: Process
        private val writer: BufferedWriter
        private val reader: BufferedReader
        private val stderr = StringBuilder()
        private val stderrThread: Thread

        init {
            val scriptPath = System.getProperty("formia.kernelBridgeScript")
                ?: error("Missing formia.kernelBridgeScript system property")
            val scriptFile = File(scriptPath)
            require(scriptFile.isFile) { "Missing Manifold kernel bridge script: ${scriptFile.absolutePath}" }
            process = ProcessBuilder("node", scriptFile.absolutePath)
                .directory(scriptFile.parentFile?.parentFile)
                .redirectErrorStream(false)
                .start()
            writer = process.outputStream.bufferedWriter()
            reader = process.inputStream.bufferedReader()
            stderrThread = Thread {
                runCatching {
                    process.errorStream.bufferedReader().forEachLine { line ->
                        synchronized(stderr) { stderr.appendLine(line) }
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }
        }

        override val isAvailable: Boolean
            get() = process.isAlive

        override suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String? {
            synchronized(this) {
                if (!process.isAlive) {
                    error("Manifold kernel bridge exited before $requestId: $stderr")
                }
                writer.write(requestJson)
                writer.newLine()
                writer.flush()
                return reader.readLine()
                    ?: error("Manifold kernel bridge returned no response for $requestId: $stderr")
            }
        }

        override fun dispose() {
            runCatching { writer.close() }
            runCatching { reader.close() }
            if (process.isAlive) {
                process.destroy()
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                }
            }
            stderrThread.join(500)
        }
    }
}
