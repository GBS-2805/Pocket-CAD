package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.CadMesh
import com.example.cad.CadWeldedMesh
import com.example.cad.ManifoldRpcCodec
import com.example.cad.ManifoldRpcResponse
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.data.CadKind
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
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
import kotlin.math.abs
import kotlin.math.max

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ManifoldSharedFixturesTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(180)

    private val fixture: JSONObject by lazy {
        JSONObject(KernelTestPaths.fixturesFile().readText())
    }
    private val meshes: JSONObject by lazy { fixture.getJSONObject("meshes") }
    private val expectations: JSONObject by lazy { fixture.getJSONObject("expectations") }

    private fun fixtureMesh(name: String): CadWeldedMesh {
        val obj = meshes.getJSONObject(name)
        val verticesJson = obj.getJSONArray("vertices")
        val vertices = FloatArray(verticesJson.length()) { verticesJson.getDouble(it).toFloat() }
        val indicesJson = obj.getJSONArray("indices")
        val indices = IntArray(indicesJson.length()) { indicesJson.getInt(it) }
        return CadWeldedMesh(vertices, indices)
    }

    private fun assertClose(actual: Double, expected: Double, epsilon: Double, message: String) {
        assertTrue("$message: expected $expected +/- $epsilon, got $actual", abs(actual - expected) <= epsilon)
    }

    private suspend fun rpc(
        transport: NodeManifoldTransport,
        requestId: String,
        payload: String,
    ): ManifoldRpcResponse {
        val raw = transport.call(requestId, payload, 8_000L)
        assertNotNull("No response for $requestId. stderr=${transport.stderrText()}", raw)
        assertEquals("extractResponseId for $requestId", requestId, ManifoldRpcCodec.extractResponseId(raw!!))
        val parsed = ManifoldRpcCodec.parseResponse(raw)
        assertNotNull("parseResponse failed for $requestId: $raw", parsed)
        assertEquals("parsed response id", requestId, parsed!!.id)
        return parsed
    }

    private fun rebuildMesh(parsed: ManifoldRpcResponse, resultId: String): CadMesh {
        val descriptor = ManifoldRpcCodec.packCsgDescriptor(
            vertices = parsed.vertices,
            indices = parsed.indices,
            resultId = resultId,
            resultName = resultId,
            colorHex = 0xFF22D3EEL,
        )
        assertNotNull("packCsgDescriptor failed for $resultId", descriptor)
        assertEquals("packed descriptor kind", CadKind.CSG_RESULT, descriptor!!.kind)
        return MeshBuilder.buildMesh(descriptor)
    }

    private fun assertVolumeMm3(rebuilt: CadMesh, expectedUnits3: Double, toleranceMm3: Float, label: String) {
        val expected = expectedUnits3.toFloat() * 1000f
        val tolerance = max(toleranceMm3, expected * 1e-4f)
        assertEquals("$label rebuilt volume mm^3", expected, CadKernelMath.signedVolumeMm3(rebuilt), tolerance)
    }

    private fun assertAreaMm2(rebuilt: CadMesh, expectedUnits2: Double, toleranceMm2: Float, label: String) {
        val expected = expectedUnits2.toFloat() * 100f
        val tolerance = max(toleranceMm2, expected * 1e-4f)
        assertEquals("$label rebuilt area mm^2", expected, CadKernelMath.surfaceAreaMm2(rebuilt), tolerance)
    }

    @Test
    fun booleanFixtures_flowThroughKotlinParserAndMeshRebuild() = runBlocking {
        val transport = NodeManifoldTransport()
        try {
            data class BooleanGroup(
                val expectationKey: String,
                val meshA: String,
                val meshB: String,
                val tolerance: Float,
                val operationKeys: List<String>,
            )
            val allOperations = listOf("union", "intersect", "difference")
            val booleanGroups = listOf(
                BooleanGroup("booleanUnit", "box2", "box2Shifted", 5f, allOperations),
                BooleanGroup("mmScale", "mmBoxA", "mmBoxB", 0.5f, allOperations),
                BooleanGroup("farTranslated", "farBox2", "farBox2Shifted", 5f, listOf("union")),
            )
            val operationByName = mapOf(
                "union" to BooleanOperation.UNION,
                "intersect" to BooleanOperation.INTERSECT,
                "difference" to BooleanOperation.DIFFERENCE,
            )
            val operations = operationByName.entries.map { it.key to it.value }
            for (group in booleanGroups) {
                val expectationKey = group.expectationKey
                val tolerance = group.tolerance
                val groupExpectation = expectations.getJSONObject(expectationKey)
                val meshA = fixtureMesh(group.meshA)
                val meshB = fixtureMesh(group.meshB)
                for (key in group.operationKeys) {
                    val operation = operationByName.getValue(key)
                    val expected = groupExpectation.getJSONObject(key)
                    val id = "jvm_${expectationKey}_${operation.name.lowercase()}"
                    val payload = ManifoldRpcCodec.encodeBooleanRequest(id, operation, meshA, meshB)
                    val parsed = rpc(transport, id, payload)
                    assertTrue("$id failed: ${parsed.error}", parsed.ok)
                    assertClose(parsed.volumeUnits3, expected.getDouble("volumeUnits3"), 1e-4, "$id parsed volume")
                    assertClose(parsed.areaUnits2, expected.getDouble("areaUnits2"), 1e-4, "$id parsed area")
                    val rebuilt = rebuildMesh(parsed, id)
                    assertTrue("$id rebuilt mesh must be watertight", CadKernelMath.isWatertight(rebuilt))
                    assertVolumeMm3(rebuilt, expected.getDouble("volumeUnits3"), tolerance, id)
                    assertAreaMm2(rebuilt, expected.getDouble("areaUnits2"), tolerance, id)
                    if (expectationKey == "farTranslated") {
                        assertEquals("$id keeps translated bounds", 1000f, rebuilt.boundsMin.x, 0.1f)
                    }
                }
            }

            val rotatedExpectation = expectations.getJSONObject("rotatedBoxes")
            val rotatedA = fixtureMesh("rotatedBoxA")
            val rotatedB = fixtureMesh("rotatedBoxB")
            for ((key, operation) in operations) {
                val expected = rotatedExpectation.getJSONObject(key)
                val id = "jvm_rotated_${operation.name.lowercase()}"
                val payload = ManifoldRpcCodec.encodeBooleanRequest(id, operation, rotatedA, rotatedB)
                val parsed = rpc(transport, id, payload)
                assertTrue("$id failed: ${parsed.error}", parsed.ok)
                val rebuilt = rebuildMesh(parsed, id)
                assertTrue("$id rebuilt mesh must be watertight", CadKernelMath.isWatertight(rebuilt))
                assertVolumeMm3(rebuilt, expected.getDouble("volumeUnits3"), 5f, id)
                assertAreaMm2(rebuilt, expected.getDouble("areaUnits2"), 5f, id)
            }

            val seamExpected = expectations.getJSONObject("seamBox").getJSONObject("unionWithAdjacent")
            val seamId = "jvm_seam_union"
            val seamPayload = ManifoldRpcCodec.encodeBooleanRequest(
                seamId,
                BooleanOperation.UNION,
                fixtureMesh("seamBox1"),
                fixtureMesh("box1ShiftedX"),
            )
            val seamParsed = rpc(transport, seamId, seamPayload)
            assertTrue("$seamId failed: ${seamParsed.error}", seamParsed.ok)
            val seamRebuilt = rebuildMesh(seamParsed, seamId)
            assertTrue(CadKernelMath.isWatertight(seamRebuilt))
            assertVolumeMm3(seamRebuilt, seamExpected.getDouble("volumeUnits3"), 5f, seamId)
            assertAreaMm2(seamRebuilt, seamExpected.getDouble("areaUnits2"), 5f, seamId)

            // Split response exercises secondaryVertices/secondaryIndices parsing and rebuild.
            val splitExpectation = expectations.getJSONObject("rotatedSplit")
            val normalJson = splitExpectation.getJSONArray("normal")
            val normal = Vec3(
                normalJson.getDouble(0).toFloat(),
                normalJson.getDouble(1).toFloat(),
                normalJson.getDouble(2).toFloat(),
            )
            val splitId = "jvm_rotated_split"
            val splitPayload = ManifoldRpcCodec.encodeSplitByPlaneRequest(
                splitId,
                rotatedA,
                normal,
                splitExpectation.getDouble("offset").toFloat(),
            )
            val splitParsed = rpc(transport, splitId, splitPayload)
            assertTrue("$splitId failed: ${splitParsed.error}", splitParsed.ok)
            assertTrue("split response needs secondary vertices", splitParsed.secondaryVertices.isNotEmpty())
            assertTrue("split response needs secondary indices", splitParsed.secondaryIndices.isNotEmpty())
            val positiveExpected = splitExpectation.getJSONObject("positive")
            val negativeExpected = splitExpectation.getJSONObject("negative")
            val positiveMesh = rebuildMesh(splitParsed, "${splitId}_pos")
            val negativeMesh = rebuildMesh(
                splitParsed.copy(
                    vertices = splitParsed.secondaryVertices,
                    indices = splitParsed.secondaryIndices,
                ),
                "${splitId}_neg",
            )
            for ((label, mesh, expected) in listOf(
                Triple("split positive", positiveMesh, positiveExpected),
                Triple("split negative", negativeMesh, negativeExpected),
            )) {
                assertTrue("$label must be watertight", CadKernelMath.isWatertight(mesh))
                assertVolumeMm3(mesh, expected.getDouble("volumeUnits3"), 5f, label)
                assertAreaMm2(mesh, expected.getDouble("areaUnits2"), 5f, label)
            }

            val missedId = "jvm_missed_split"
            val missedPayload = ManifoldRpcCodec.encodeSplitByPlaneRequest(missedId, rotatedA, Vec3.UNIT_X, 500f)
            val missedParsed = rpc(transport, missedId, missedPayload)
            assertFalse("missed split must return ok=false", missedParsed.ok)
            assertNotNull("missed split must return an error", missedParsed.error)
            assertTrue(
                "missed split error: ${missedParsed.error}",
                missedParsed.error!!.contains("missed solid geometry", ignoreCase = true),
            )
        } finally {
            transport.dispose()
        }
    }

    @Test
    fun allOperations_flowThroughKotlinParserAndMeshRebuild() = runBlocking {
        val transport = NodeManifoldTransport()
        try {
            val hullExpectation = expectations.getJSONObject("hull").getJSONObject("twoBoxes")
            val hullId = "jvm_hull"
            val hullPayload = ManifoldRpcCodec.encodeConvexHullRequest(
                hullId,
                fixtureMesh("box1"),
                fixtureMesh("box1ShiftedX"),
            )
            val hullParsed = rpc(transport, hullId, hullPayload)
            assertTrue("$hullId failed: ${hullParsed.error}", hullParsed.ok)
            val hullMesh = rebuildMesh(hullParsed, hullId)
            assertTrue(CadKernelMath.isWatertight(hullMesh))
            assertVolumeMm3(hullMesh, hullExpectation.getDouble("volumeUnits3"), 5f, hullId)
            assertAreaMm2(hullMesh, hullExpectation.getDouble("areaUnits2"), 5f, hullId)

            val cubeSmoothExpected = expectations.getJSONObject("smooth").getJSONObject("cube")
            val smoothId = "jvm_smooth_cube"
            val smoothPayload = ManifoldRpcCodec.encodeSmoothRefineRequest(
                smoothId,
                fixtureMesh("box2"),
                cubeSmoothExpected.getInt("subdivisions"),
                cubeSmoothExpected.getDouble("creaseAngleDeg").toFloat(),
            )
            val smoothParsed = rpc(transport, smoothId, smoothPayload)
            assertTrue("$smoothId failed: ${smoothParsed.error}", smoothParsed.ok)
            val smoothMesh = rebuildMesh(smoothParsed, smoothId)
            assertTrue("$smoothId rebuilt mesh must be watertight", CadKernelMath.isWatertight(smoothMesh))
            assertEquals(cubeSmoothExpected.getInt("triangleCount"), smoothMesh.triangles.size)
            assertVolumeMm3(smoothMesh, cubeSmoothExpected.getDouble("volumeUnits3"), 5f, smoothId)
            assertAreaMm2(smoothMesh, cubeSmoothExpected.getDouble("areaUnits2"), 5f, smoothId)

            val sphereSmoothExpected = expectations.getJSONObject("smooth").getJSONObject("sphere")
            val smoothSphereId = "jvm_smooth_sphere"
            val smoothSpherePayload = ManifoldRpcCodec.encodeSmoothRefineRequest(
                smoothSphereId,
                fixtureMesh("seamSphere"),
                sphereSmoothExpected.getInt("subdivisions"),
                sphereSmoothExpected.getDouble("creaseAngleDeg").toFloat(),
            )
            val smoothSphereParsed = rpc(transport, smoothSphereId, smoothSpherePayload)
            assertTrue("$smoothSphereId failed: ${smoothSphereParsed.error}", smoothSphereParsed.ok)
            val smoothSphereMesh = rebuildMesh(smoothSphereParsed, smoothSphereId)
            assertTrue("$smoothSphereId rebuilt mesh must be watertight", CadKernelMath.isWatertight(smoothSphereMesh))
            assertEquals(sphereSmoothExpected.getInt("triangleCount"), smoothSphereMesh.triangles.size)
            val smoothSphereVolume = smoothSphereParsed.volumeUnits3
            val smoothSphereArea = smoothSphereParsed.areaUnits2
            val analyticVolume = sphereSmoothExpected.getDouble("analyticVolumeUnits3")
            val analyticArea = sphereSmoothExpected.getDouble("analyticAreaUnits2")
            assertTrue(
                "smoothed sphere volume $smoothSphereVolume outside analytic tolerance",
                abs(smoothSphereVolume - analyticVolume) / analyticVolume <=
                    sphereSmoothExpected.getDouble("volumeToleranceFraction"),
            )
            assertTrue(
                "smoothed sphere area $smoothSphereArea outside analytic tolerance",
                abs(smoothSphereArea - analyticArea) / analyticArea <=
                    sphereSmoothExpected.getDouble("areaToleranceFraction"),
            )

            val shellExpectations = expectations.getJSONObject("shell")
            val shellWalls = shellExpectations.getJSONArray("walls")
            for (index in 0 until shellWalls.length()) {
                val wall = shellWalls.getJSONObject(index)
                val wallUnits = wall.getDouble("wallUnits")
                val shellId = "jvm_shell_$index"
                val payload = ManifoldRpcCodec.encodeHollowShellRequest(
                    shellId,
                    fixtureMesh("box2"),
                    wallUnits.toFloat(),
                )
                val parsed = rpc(transport, shellId, payload)
                assertTrue("$shellId failed: ${parsed.error}", parsed.ok)
                val rebuilt = rebuildMesh(parsed, shellId)
                assertTrue("$shellId rebuilt mesh must be watertight", CadKernelMath.isWatertight(rebuilt))
                assertVolumeMm3(rebuilt, wall.getDouble("volumeUnits3"), 3f, shellId)
                assertAreaMm2(rebuilt, wall.getDouble("areaUnits2"), 3f, shellId)
            }

            val fallbackExpectation = shellExpectations.getJSONObject("fallbackTooThick")
            val fallbackId = "jvm_shell_fallback"
            val fallbackPayload = ManifoldRpcCodec.encodeHollowShellRequest(
                fallbackId,
                fixtureMesh("box2"),
                fallbackExpectation.getDouble("wallUnits").toFloat(),
            )
            val fallbackParsed = rpc(transport, fallbackId, fallbackPayload)
            assertTrue("$fallbackId failed: ${fallbackParsed.error}", fallbackParsed.ok)
            val fallbackMesh = rebuildMesh(fallbackParsed, fallbackId)
            assertTrue(CadKernelMath.isWatertight(fallbackMesh))
            assertVolumeMm3(fallbackMesh, fallbackExpectation.getDouble("volumeUnits3"), 3f, fallbackId)
            assertAreaMm2(fallbackMesh, fallbackExpectation.getDouble("areaUnits2"), 3f, fallbackId)

            val sphereShellExpectation = shellExpectations.getJSONObject("sphere")
            val sphereShellId = "jvm_shell_sphere"
            val sphereShellPayload = ManifoldRpcCodec.encodeHollowShellRequest(
                sphereShellId,
                fixtureMesh("seamSphere"),
                sphereShellExpectation.getDouble("wallUnits").toFloat(),
            )
            val sphereShellParsed = rpc(transport, sphereShellId, sphereShellPayload)
            assertTrue("$sphereShellId failed: ${sphereShellParsed.error}", sphereShellParsed.ok)
            val sphereShellMesh = rebuildMesh(sphereShellParsed, sphereShellId)
            assertTrue(CadKernelMath.isWatertight(sphereShellMesh))
            val sphereShellVolumeMm3 = CadKernelMath.signedVolumeMm3(sphereShellMesh)
            assertTrue(
                "sphere shell volume $sphereShellVolumeMm3 mm^3 outside expected range",
                sphereShellVolumeMm3 in
                    (sphereShellExpectation.getDouble("minVolumeUnits3") * 1000.0).toFloat()..
                    (sphereShellExpectation.getDouble("maxVolumeUnits3") * 1000.0).toFloat(),
            )
            val analyticSphereShellMm3 = sphereShellExpectation.getDouble("analyticVolumeUnits3") * 1000.0
            assertTrue(
                "sphere shell volume $sphereShellVolumeMm3 mm^3 outside analytic band",
                abs(sphereShellVolumeMm3 - analyticSphereShellMm3) / analyticSphereShellMm3 < 0.08,
            )
        } finally {
            transport.dispose()
        }
    }

    @Test
    fun parserRejectsMalformedJsonAndInvalidPackingInputs() {
        assertNull(ManifoldRpcCodec.parseResponse("{not json"))
        assertNull(ManifoldRpcCodec.parseResponse(""))
        assertNull(ManifoldRpcCodec.parseResponse("{\"id\":\"x\",\"ok\":true"))
        assertNull(ManifoldRpcCodec.extractResponseId("{\"ok\":true}"))
        assertNull(ManifoldRpcCodec.packCsgDescriptor(FloatArray(0), IntArray(0), "empty", "Empty", 0L))

        val vertices = floatArrayOf(
            0f, 0f, 0f,
            1f, 0f, 0f,
            0f, 1f, 0f,
        )
        val validIndices = intArrayOf(0, 1, 2)
        assertNotNull(ManifoldRpcCodec.packCsgDescriptor(vertices, validIndices, "ok", "Ok", 0L))
        assertNull("out-of-range index must be rejected", ManifoldRpcCodec.packCsgDescriptor(vertices, intArrayOf(0, 1, 99), "bad", "Bad", 0L))
        assertNull("negative index must be rejected", ManifoldRpcCodec.packCsgDescriptor(vertices, intArrayOf(-1, 0, 1), "bad", "Bad", 0L))
        assertNull("partial triangle must be rejected", ManifoldRpcCodec.packCsgDescriptor(vertices, intArrayOf(0, 1), "bad", "Bad", 0L))
        assertNull("non-triangle index count must be rejected", ManifoldRpcCodec.packCsgDescriptor(vertices, intArrayOf(0, 1, 2, 0), "bad", "Bad", 0L))
        val nonFinite = vertices.copyOf().also { it[0] = Float.NaN }
        assertNull("NaN vertex must be rejected", ManifoldRpcCodec.packCsgDescriptor(nonFinite, validIndices, "bad", "Bad", 0L))
        val infinite = vertices.copyOf().also { it[4] = Float.POSITIVE_INFINITY }
        assertNull("Infinite vertex must be rejected", ManifoldRpcCodec.packCsgDescriptor(infinite, validIndices, "bad", "Bad", 0L))
        assertNull("vertex count not divisible by three must be rejected", ManifoldRpcCodec.packCsgDescriptor(floatArrayOf(0f, 0f), validIndices, "bad", "Bad", 0L))
    }
}
