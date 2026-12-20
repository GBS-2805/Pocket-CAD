package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.ManifoldRpcCodec
import com.example.cad.ManifoldRpcResponse
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.cad.WebViewManifoldTransport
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
import kotlin.math.abs
import kotlin.math.max

/**
 * Three-way parity contract: Node generated the canonical volumes and areas in the shared
 * fixture, the JVM suite checks the Node bridge through the Kotlin codec, and this device
 * suite checks the real Android WebView bridge through the same Kotlin codec and rebuild.
 */
@RunWith(AndroidJUnit4::class)
class ManifoldParityInstrumentedTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(180)

    private suspend fun call(
        transport: WebViewManifoldTransport,
        id: String,
        payload: String,
    ): ManifoldRpcResponse {
        val raw = transport.call(id, payload, 20_000L)
        assertNotNull("No WebView response for $id", raw)
        assertEquals("Response ID for $id", id, ManifoldRpcCodec.extractResponseId(raw!!))
        val parsed = ManifoldRpcCodec.parseResponse(raw)
        assertNotNull("Unparseable WebView response for $id: $raw", parsed)
        assertEquals(id, parsed!!.id)
        assertTrue("$id failed: ${parsed.error}", parsed.ok)
        return parsed
    }

    private fun assertClose(actual: Double, expected: Double, epsilon: Double, label: String) {
        assertTrue("$label: expected $expected +/- $epsilon, got $actual", abs(actual - expected) <= epsilon)
    }

    private fun assertMeshMatches(
        parsed: ManifoldRpcResponse,
        expected: JSONObject,
        label: String,
        checkTriangleCount: Boolean = false,
        checkReported: Boolean = true,
    ) {
        val descriptor = ManifoldRpcCodec.packCsgDescriptor(
            vertices = parsed.vertices,
            indices = parsed.indices,
            resultId = label,
            resultName = label,
            colorHex = 0xFF22D3EEL,
        )
        assertNotNull("$label: packCsgDescriptor failed", descriptor)
        val rebuilt = MeshBuilder.buildMesh(descriptor!!)
        assertTrue("$label: rebuilt mesh must be watertight", CadKernelMath.isWatertight(rebuilt))

        val expectedVolumeUnits = expected.getDouble("volumeUnits3")
        val expectedAreaUnits = expected.getDouble("areaUnits2")
        if (checkReported) {
            assertClose(
                parsed.volumeUnits3,
                expectedVolumeUnits,
                max(0.01, expectedVolumeUnits * 0.001),
                "$label reported volume units",
            )
            assertClose(
                parsed.areaUnits2,
                expectedAreaUnits,
                max(0.05, expectedAreaUnits * 0.001),
                "$label reported area units",
            )
        }
        val expectedVolumeMm3 = expectedVolumeUnits.toFloat() * 1000f
        val expectedAreaMm2 = expectedAreaUnits.toFloat() * 100f
        assertEquals(
            "$label rebuilt volume mm^3",
            expectedVolumeMm3,
            CadKernelMath.signedVolumeMm3(rebuilt),
            max(5f, expectedVolumeMm3 * 0.002f),
        )
        assertEquals(
            "$label rebuilt area mm^2",
            expectedAreaMm2,
            CadKernelMath.surfaceAreaMm2(rebuilt),
            max(5f, expectedAreaMm2 * 0.002f),
        )
        if (checkTriangleCount) {
            assertEquals("$label triangle count", expected.getInt("triangleCount"), rebuilt.triangles.size)
        }
    }

    @Test
    fun webViewResults_matchNodeAndJvmSharedFixtures() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assumeTrue(
            "Installed WebView does not support WebAssembly",
            ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context),
        )
        val fixture = ManifoldAndroidTestSupport.fixtureJson()
        val expectations = fixture.getJSONObject("expectations")
        val transport = WebViewManifoldTransport(context)
        try {
            val box2 = ManifoldAndroidTestSupport.fixtureMesh(fixture, "box2")
            val box2Shifted = ManifoldAndroidTestSupport.fixtureMesh(fixture, "box2Shifted")
            val unitExpected = expectations.getJSONObject("booleanUnit")
            for ((key, operation) in listOf(
                "union" to BooleanOperation.UNION,
                "intersect" to BooleanOperation.INTERSECT,
                "difference" to BooleanOperation.DIFFERENCE,
            )) {
                val id = "parity_unit_$key"
                val parsed = call(
                    transport,
                    id,
                    ManifoldRpcCodec.encodeBooleanRequest(id, operation, box2, box2Shifted),
                )
                assertMeshMatches(parsed, unitExpected.getJSONObject(key), id)
            }

            val rotated = expectations.getJSONObject("rotatedBoxes")
            val rotatedId = "parity_rotated_union"
            val rotatedParsed = call(
                transport,
                rotatedId,
                ManifoldRpcCodec.encodeBooleanRequest(
                    rotatedId,
                    BooleanOperation.UNION,
                    ManifoldAndroidTestSupport.fixtureMesh(fixture, "rotatedBoxA"),
                    ManifoldAndroidTestSupport.fixtureMesh(fixture, "rotatedBoxB"),
                ),
            )
            assertMeshMatches(rotatedParsed, rotated.getJSONObject("union"), rotatedId)

            val hullId = "parity_hull"
            val hullParsed = call(
                transport,
                hullId,
                ManifoldRpcCodec.encodeConvexHullRequest(
                    hullId,
                    ManifoldAndroidTestSupport.fixtureMesh(fixture, "box1"),
                    ManifoldAndroidTestSupport.fixtureMesh(fixture, "box1ShiftedX"),
                ),
            )
            assertMeshMatches(
                hullParsed,
                expectations.getJSONObject("hull").getJSONObject("twoBoxes"),
                hullId,
            )

            val splitExpected = expectations.getJSONObject("rotatedSplit")
            val splitNormalJson = splitExpected.getJSONArray("normal")
            val splitId = "parity_rotated_split"
            val splitParsed = call(
                transport,
                splitId,
                ManifoldRpcCodec.encodeSplitByPlaneRequest(
                    splitId,
                    ManifoldAndroidTestSupport.fixtureMesh(fixture, "rotatedBoxA"),
                    Vec3(
                        splitNormalJson.getDouble(0).toFloat(),
                        splitNormalJson.getDouble(1).toFloat(),
                        splitNormalJson.getDouble(2).toFloat(),
                    ),
                    splitExpected.getDouble("offset").toFloat(),
                ),
            )
            assertMeshMatches(splitParsed, splitExpected.getJSONObject("positive"), "$splitId positive")
            val negativeParsed = splitParsed.copy(
                vertices = splitParsed.secondaryVertices,
                indices = splitParsed.secondaryIndices,
            )
            // The split RPC reports volume/area only for the primary half; the secondary half
            // is validated through the rebuilt mesh against the shared fixture expectation.
            assertMeshMatches(
                negativeParsed,
                splitExpected.getJSONObject("negative"),
                "$splitId negative",
                checkReported = false,
            )

            val smoothExpected = expectations.getJSONObject("smooth").getJSONObject("cube")
            val smoothId = "parity_smooth_cube"
            val smoothParsed = call(
                transport,
                smoothId,
                ManifoldRpcCodec.encodeSmoothRefineRequest(
                    smoothId,
                    box2,
                    smoothExpected.getInt("subdivisions"),
                    smoothExpected.getDouble("creaseAngleDeg").toFloat(),
                ),
            )
            assertMeshMatches(smoothParsed, smoothExpected, smoothId, checkTriangleCount = true)

            val walls = expectations.getJSONObject("shell").getJSONArray("walls")
            val wall02 = (0 until walls.length())
                .map { walls.getJSONObject(it) }
                .first { abs(it.getDouble("wallUnits") - 0.2) < 1e-9 }
            val shellId = "parity_shell_wall_02"
            val shellParsed = call(
                transport,
                shellId,
                ManifoldRpcCodec.encodeHollowShellRequest(shellId, box2, 0.2f),
            )
            assertMeshMatches(shellParsed, wall02, shellId)
        } finally {
            transport.dispose()
        }
    }
}
