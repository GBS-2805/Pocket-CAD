package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.CadMesh
import com.example.cad.CadTriangle
import com.example.cad.CadWeldedMesh
import com.example.cad.GeometryKernel
import com.example.cad.HybridManifoldGeometryKernel
import com.example.cad.KotlinDeterministicKernel
import com.example.cad.ManifoldRpcCodec
import com.example.cad.ManifoldRpcTransport
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max

/**
 * Cross-engine differential contract: the committed differential fixture is produced by the
 * Node Manifold kernel, replayed through the Node bridge and Kotlin codec here, and checked
 * against the Kotlin fallback kernel. Android WebView parity runs the same fixture on device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ManifoldDifferentialTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(120)

    private val fixture: JSONObject by lazy {
        val fixturesDir = checkNotNull(KernelTestPaths.fixturesFile().parentFile)
        JSONObject(fixturesDir.resolve("manifold_differential_fixtures.json").readText())
    }

    private val offlineTransport = object : ManifoldRpcTransport {
        override val isAvailable: Boolean = false
        override suspend fun call(requestId: String, requestJson: String, timeoutMs: Long): String? = null
    }

    private fun fixtureWeldedMesh(name: String): CadWeldedMesh {
        val obj = fixture.getJSONObject("meshes").getJSONObject(name)
        val verticesJson = obj.getJSONArray("vertices")
        val vertices = FloatArray(verticesJson.length()) { verticesJson.getDouble(it).toFloat() }
        val indicesJson = obj.getJSONArray("indices")
        val indices = IntArray(indicesJson.length()) { indicesJson.getInt(it) }
        return CadWeldedMesh(vertices, indices)
    }

    private fun toCadMesh(welded: CadWeldedMesh): CadMesh {
        fun vertex(index: Int): Vec3 = Vec3(
            welded.vertices[index * 3],
            welded.vertices[index * 3 + 1],
            welded.vertices[index * 3 + 2],
        )
        val triangles = ArrayList<CadTriangle>(welded.indices.size / 3)
        var i = 0
        while (i + 2 < welded.indices.size) {
            val v0 = vertex(welded.indices[i])
            val v1 = vertex(welded.indices[i + 1])
            val v2 = vertex(welded.indices[i + 2])
            val cross = (v1 - v0).cross(v2 - v0)
            if (cross.lengthSquared() > 1e-12f) {
                triangles.add(CadTriangle(v0, v1, v2, cross.normalized()))
            }
            i += 3
        }
        val verts = (0 until welded.vertices.size / 3).map { vertex(it) }
        return CadMesh(
            triangles = triangles,
            edges = emptyList(),
            boundsMin = Vec3(
                verts.minOfOrNull { it.x } ?: 0f,
                verts.minOfOrNull { it.y } ?: 0f,
                verts.minOfOrNull { it.z } ?: 0f,
            ),
            boundsMax = Vec3(
                verts.maxOfOrNull { it.x } ?: 0f,
                verts.maxOfOrNull { it.y } ?: 0f,
                verts.maxOfOrNull { it.z } ?: 0f,
            ),
        )
    }

    private suspend fun runFallbackCase(testCase: JSONObject): Triple<Float, Float, Boolean> {
        val kernel = HybridManifoldGeometryKernel(offlineTransport, fallback = KotlinDeterministicKernel)
        val request = testCase.getJSONObject("request")
        val op = request.getString("op")
        val id = request.getString("id")
        val descriptor = when (op) {
            "boolean" -> {
                val args = request.getJSONObject("args")
                val meshA = toCadMesh(fixtureWeldedMesh(testCase.getString("meshA")))
                val meshB = toCadMesh(fixtureWeldedMesh(testCase.getString("meshB")))
                kernel.booleanOperation(
                    meshA = meshA,
                    meshB = meshB,
                    operation = BooleanOperation.valueOf(args.getString("operation")),
                    resultId = id,
                    resultName = id,
                    colorHex = 0xFF22D3EEL,
                )
            }
            "hollowShell" -> {
                val args = request.getJSONObject("args")
                val mesh = toCadMesh(fixtureWeldedMesh(testCase.getString("meshA")))
                kernel.hollowShellOperation(
                    mesh = mesh,
                    wallThicknessUnits = args.getDouble("wallUnits").toFloat(),
                    resultId = id,
                    resultName = id,
                    colorHex = 0xFF22D3EEL,
                )
            }
            else -> error("Unsupported differential op: $op")
        }
        assertNotNull("Kotlin fallback must return a result for ${testCase.getString("name")}", descriptor)
        val rebuilt = MeshBuilder.buildMesh(descriptor!!)
        val volume = CadKernelMath.signedVolumeMm3(rebuilt)
        val area = CadKernelMath.surfaceAreaMm2(rebuilt)
        return Triple(volume, area, CadKernelMath.isWatertight(rebuilt))
    }

    @Test
    fun nodeBridgeAndKotlinFallback_matchDifferentialFixture() = runBlocking {
        val transport = NodeManifoldTransport()
        try {
            val validCases = fixture.getJSONArray("validCases")
            for (index in 0 until validCases.length()) {
                val testCase = validCases.getJSONObject(index)
                val name = testCase.getString("name")
                val request = testCase.getJSONObject("request")
                val expected = testCase.getJSONObject("expected")
                val id = request.getString("id")

                val raw = transport.call(id, request.toString(), 15_000L)
                assertNotNull("Node bridge returned no response for $name", raw)
                val parsed = ManifoldRpcCodec.parseResponse(raw!!)
                assertNotNull("Node bridge returned invalid JSON for $name: $raw", parsed)
                assertTrue("$name failed through Node bridge: ${parsed!!.error}", parsed.ok)
                assertEquals("$name response id", id, parsed.id)

                val descriptor = ManifoldRpcCodec.packCsgDescriptor(
                    parsed.vertices,
                    parsed.indices,
                    id,
                    id,
                    0xFF22D3EEL,
                )
                assertNotNull("$name node result failed to pack", descriptor)
                val rebuilt = MeshBuilder.buildMesh(descriptor!!)
                assertTrue("$name: node rebuild must be watertight", CadKernelMath.isWatertight(rebuilt))
                val expectedVolumeMm3 = expected.getDouble("volumeUnits3").toFloat() * 1000f
                val expectedAreaMm2 = expected.getDouble("areaUnits2").toFloat() * 100f
                assertEquals("$name node rebuilt volume", expectedVolumeMm3, CadKernelMath.signedVolumeMm3(rebuilt), max(5f, expectedVolumeMm3 * 0.001f))
                assertEquals("$name node rebuilt area", expectedAreaMm2, CadKernelMath.surfaceAreaMm2(rebuilt), max(5f, expectedAreaMm2 * 0.001f))

                val (fallbackVolume, fallbackArea, fallbackWatertight) = runFallbackCase(testCase)
                // Direct shell construction must stay watertight. The BSP fallback can leave
                // T-junctions after clipping, so boolean cases assert volume/area parity only.
                if (request.getString("op") == "hollowShell") {
                    assertTrue("$name: Kotlin fallback shell must be watertight", fallbackWatertight)
                }
                assertEquals(
                    "$name Kotlin fallback volume must match Node",
                    expectedVolumeMm3,
                    fallbackVolume,
                    max(10f, expectedVolumeMm3 * 0.02f),
                )
                assertEquals(
                    "$name Kotlin fallback area must match Node",
                    expectedAreaMm2,
                    fallbackArea,
                    max(10f, expectedAreaMm2 * 0.02f),
                )
            }

            val invalidCases = fixture.getJSONArray("invalidCases")
            for (index in 0 until invalidCases.length()) {
                val invalid = invalidCases.getJSONObject(index)
                val name = invalid.getString("name")
                val request = invalid.getJSONObject("request")
                val id = request.getString("id")
                val raw = transport.call(id, request.toString(), 8_000L)
                assertNotNull("Node bridge returned no error response for $name", raw)
                val parsed = ManifoldRpcCodec.parseResponse(raw!!)
                assertNotNull("Node bridge returned invalid error JSON for $name: $raw", parsed)
                assertFalse("$name must fail through Node bridge", parsed!!.ok)
                assertTrue(
                    "$name error must contain ${invalid.getString("errorPattern")}, got ${parsed.error}",
                    parsed.error.orEmpty().contains(invalid.getString("errorPattern"), ignoreCase = true),
                )
            }
        } finally {
            transport.dispose()
        }
    }

    @Test
    fun kotlinFallback_rejectsEmptyAndDegenerateMeshesCleanly() = runBlocking {
        val kernel: GeometryKernel = KotlinDeterministicKernel
        val empty = CadMesh(emptyList(), emptyList(), Vec3.ZERO, Vec3.ZERO)
        val validBox = toCadMesh(fixtureWeldedMesh("coplanarA"))
        assertNull(
            "Empty operand must return null",
            runCatching {
                kernel.booleanOperation(empty, validBox, BooleanOperation.UNION, "empty", "Empty", 0xFF22D3EEL)
            }.getOrNull(),
        )

        val degenerateMesh = CadMesh(
            triangles = listOf(
                CadTriangle(
                    Vec3(0f, 0f, 0f),
                    Vec3(1f, 0f, 0f),
                    Vec3(2f, 0f, 0f),
                    Vec3.UNIT_Y,
                ),
            ),
            edges = emptyList(),
            boundsMin = Vec3(0f, 0f, 0f),
            boundsMax = Vec3(2f, 0f, 0f),
        )
        assertNull(
            "Collinear-only operand must return null",
            runCatching {
                kernel.booleanOperation(degenerateMesh, validBox, BooleanOperation.UNION, "degen", "Degen", 0xFF22D3EEL)
            }.getOrNull(),
        )

        val hybrid = HybridManifoldGeometryKernel(offlineTransport, fallback = KotlinDeterministicKernel)
        assertNull(
            "Hybrid fallback must return null for empty input",
            hybrid.booleanOperation(empty, validBox, BooleanOperation.UNION, "empty_hybrid", "Empty", 0xFF22D3EEL),
        )
    }
}
