package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.HybridManifoldGeometryKernel
import com.example.cad.ManifoldRpcCodec
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ManifoldRealShapesTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(120)

    private fun box(
        id: String,
        width: Float,
        height: Float,
        depth: Float,
        posX: Float = 0f,
        posY: Float = 0f,
        posZ: Float = 0f,
        rotZ: Float = 0f,
    ) = CadObjectDescriptor(
        objId = id,
        name = id,
        kind = CadKind.BOX,
        width = width,
        height = height,
        depth = depth,
        posX = posX,
        posY = posY,
        posZ = posZ,
        rotZ = rotZ,
    )

    private fun fixture(): JSONObject = JSONObject(KernelTestPaths.fixturesFile().readText())

    @Test
    fun meshBuilderCylinder_usesRealKernelWithoutFallbackAndWeldsSeams() = runBlocking {
        val cylinder = CadObjectDescriptor(
            objId = "cylinder",
            name = "Cylinder",
            kind = CadKind.CYLINDER,
            radius = 1.2f,
            height = 2.8f,
        )
        val box = box("box", 1f, 4f, 1f)
        val cylinderMesh = MeshBuilder.buildMesh(cylinder)
        val boxMesh = MeshBuilder.buildMesh(box)

        val rawVertexSlots = cylinderMesh.triangles.size * 3
        val weldedCylinder = ManifoldRpcCodec.weldMeshVertices(cylinderMesh)
        assertNotNull("Cylinder must weld", weldedCylinder)
        assertTrue(
            "Cylinder seams must weld more than raw duplicate vertices (${weldedCylinder!!.vertices.size / 3} vs $rawVertexSlots)",
            weldedCylinder.vertices.size / 3 < rawVertexSlots,
        )
        assertTrue("Cylinder mesh must be watertight", CadKernelMath.isWatertight(cylinderMesh))
        val cylinderVolume = CadKernelMath.signedVolumeMm3(cylinderMesh)

        val transport = NodeManifoldTransport()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = FailOnFallbackKernel())
        try {
            assertTrue(transport.isAvailable)
            assertEquals("Manifold 3.5.5 WASM (Offline WebView)", kernel.engineName)

            val intersection = kernel.booleanOperation(
                meshA = cylinderMesh,
                meshB = boxMesh,
                operation = BooleanOperation.INTERSECT,
                resultId = "cyl_box_intersect",
                resultName = "Intersection",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM cylinder/box intersection", intersection)
            val intersectionMesh = MeshBuilder.buildMesh(intersection!!)
            assertTrue("Cylinder/box intersection must be watertight", CadKernelMath.isWatertight(intersectionMesh))
            // The 1x1 box is fully inside cylinder radius 1.2 and shares its Y span [-1.4, 1.4].
            // Intersection = 1 x 2.8 x 1 = 2.8 units^3 = 2800 mm^3, area 13.2 units^2 = 1320 mm^2.
            assertEquals(2_800f, CadKernelMath.signedVolumeMm3(intersectionMesh), 2f)
            assertEquals(1_320f, CadKernelMath.surfaceAreaMm2(intersectionMesh), 5f)

            val union = kernel.booleanOperation(
                meshA = cylinderMesh,
                meshB = boxMesh,
                operation = BooleanOperation.UNION,
                resultId = "cyl_box_union",
                resultName = "Union",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM cylinder/box union", union)
            val unionMesh = MeshBuilder.buildMesh(union!!)
            assertTrue("Cylinder/box union must be watertight", CadKernelMath.isWatertight(unionMesh))
            assertEquals(
                "Cylinder union volume",
                cylinderVolume + 1_200f,
                CadKernelMath.signedVolumeMm3(unionMesh),
                40f,
            )

            val difference = kernel.booleanOperation(
                meshA = cylinderMesh,
                meshB = boxMesh,
                operation = BooleanOperation.DIFFERENCE,
                resultId = "cyl_box_difference",
                resultName = "Difference",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM cylinder/box difference", difference)
            val differenceMesh = MeshBuilder.buildMesh(difference!!)
            assertTrue("Cylinder/box difference must be watertight", CadKernelMath.isWatertight(differenceMesh))
            assertEquals(
                "Cylinder difference volume",
                cylinderVolume - 2_800f,
                CadKernelMath.signedVolumeMm3(differenceMesh),
                40f,
            )
        } finally {
            kernel.dispose()
        }
    }

    @Test
    fun meshBuilderSphere_smoothsAndShellsThroughRealKernelWithoutFallback() = runBlocking {
        val sphere = CadObjectDescriptor(
            objId = "sphere",
            name = "Sphere",
            kind = CadKind.SPHERE,
            radius = 1f,
        )
        val sphereMesh = MeshBuilder.buildMesh(sphere)
        val rawVertexSlots = sphereMesh.triangles.size * 3
        val weldedSphere = ManifoldRpcCodec.weldMeshVertices(sphereMesh)
        assertNotNull(weldedSphere)
        assertTrue(
            "Sphere seams must weld (${weldedSphere!!.vertices.size / 3} vs $rawVertexSlots)",
            weldedSphere.vertices.size / 3 < rawVertexSlots,
        )
        val sourceVolume = CadKernelMath.signedVolumeMm3(sphereMesh)
        val analyticVolumeMm3 = 4.0 / 3.0 * PI * 1000.0
        val analyticAreaMm2 = 4.0 * PI * 100.0
        assertTrue(
            "Sphere mesh volume $sourceVolume near analytic $analyticVolumeMm3",
            abs(sourceVolume - analyticVolumeMm3) < 100.0,
        )

        val transport = NodeManifoldTransport()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = FailOnFallbackKernel())
        try {
            val smooth = kernel.smoothRefineOperation(
                mesh = sphereMesh,
                subdivisions = 1,
                creaseAngleDeg = 45f,
                resultId = "smooth_sphere",
                resultName = "Smooth Sphere",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM sphere smooth result", smooth)
            val smoothMesh = MeshBuilder.buildMesh(smooth!!)
            assertTrue("Smoothed sphere must be watertight", CadKernelMath.isWatertight(smoothMesh))
            assertTrue(
                "Smoothed sphere must add triangles (${smoothMesh.triangles.size} vs ${sphereMesh.triangles.size})",
                smoothMesh.triangles.size > sphereMesh.triangles.size,
            )
            val smoothVolume = CadKernelMath.signedVolumeMm3(smoothMesh)
            val smoothArea = CadKernelMath.surfaceAreaMm2(smoothMesh)
            assertTrue(
                "Smoothed sphere volume $smoothVolume must stay near $analyticVolumeMm3",
                abs(smoothVolume - analyticVolumeMm3) / analyticVolumeMm3 < 0.06,
            )
            assertTrue(
                "Smoothed sphere area $smoothArea must stay near $analyticAreaMm2",
                abs(smoothArea - analyticAreaMm2) / analyticAreaMm2 < 0.04,
            )

            val hull = kernel.convexHullOperation(
                meshes = listOf(sphereMesh),
                resultId = "hull_sphere",
                resultName = "Sphere Hull",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM sphere hull result", hull)
            val hullMesh = MeshBuilder.buildMesh(hull!!)
            assertTrue("Sphere hull must be watertight", CadKernelMath.isWatertight(hullMesh))
            assertEquals(
                "Sphere hull volume matches source mesh",
                sourceVolume,
                CadKernelMath.signedVolumeMm3(hullMesh),
                20f,
            )

            val shell = kernel.hollowShellOperation(
                mesh = sphereMesh,
                wallThicknessUnits = 0.2f,
                resultId = "shell_sphere",
                resultName = "Sphere Shell",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM sphere shell result", shell)
            val shellMesh = MeshBuilder.buildMesh(shell!!)
            assertTrue("Sphere shell must be watertight", CadKernelMath.isWatertight(shellMesh))
            val shellVolume = CadKernelMath.signedVolumeMm3(shellMesh)
            assertTrue(
                "Sphere shell volume $shellVolume must sit near the analytic shell",
                shellVolume in 1_850f..2_150f,
            )
            val analyticShell = 4.0 / 3.0 * PI * (1.0 - 0.8 * 0.8 * 0.8) * 1000.0
            assertTrue(
                "Sphere shell volume $shellVolume must stay within 8% of $analyticShell",
                abs(shellVolume - analyticShell) / analyticShell < 0.08,
            )
        } finally {
            kernel.dispose()
        }
    }

    @Test
    fun rotatedAndTranslatedMeshBuilderBoxes_matchSharedFixtureExpectations() = runBlocking {
        val expectation = fixture().getJSONObject("expectations")
        val rotated = expectation.getJSONObject("rotatedBoxes")
        val centerA = rotated.getJSONObject("centers").getJSONArray("a")
        val centerB = rotated.getJSONObject("centers").getJSONArray("b")
        val a = box(
            id = "rotated_a",
            width = 2f,
            height = 2f,
            depth = 2f,
            posX = centerA.getDouble(0).toFloat(),
            posY = centerA.getDouble(1).toFloat(),
            posZ = centerA.getDouble(2).toFloat(),
            rotZ = rotated.getDouble("rotationZDeg").toFloat(),
        )
        val b = box(
            id = "rotated_b",
            width = 2f,
            height = 2f,
            depth = 2f,
            posX = centerB.getDouble(0).toFloat(),
            posY = centerB.getDouble(1).toFloat(),
            posZ = centerB.getDouble(2).toFloat(),
            rotZ = rotated.getDouble("rotationZDeg").toFloat(),
        )
        val meshA = MeshBuilder.buildMesh(a)
        val meshB = MeshBuilder.buildMesh(b)
        assertEquals(8_000f, CadKernelMath.signedVolumeMm3(meshA), 20f)
        assertTrue("Rotated box A must be watertight", CadKernelMath.isWatertight(meshA))
        assertTrue("Rotated box B must be watertight", CadKernelMath.isWatertight(meshB))

        val transport = NodeManifoldTransport()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = FailOnFallbackKernel())
        try {
            for ((operation, key) in listOf(
                BooleanOperation.UNION to "union",
                BooleanOperation.INTERSECT to "intersect",
                BooleanOperation.DIFFERENCE to "difference",
            )) {
                val expected = rotated.getJSONObject(key)
                val result = kernel.booleanOperation(
                    meshA = meshA,
                    meshB = meshB,
                    operation = operation,
                    resultId = "rotated_${operation.name.lowercase()}",
                    resultName = "Rotated ${operation.name}",
                    colorHex = 0xFF22D3EEL,
                )
                assertNotNull("Expected real WASM rotated ${operation.name}", result)
                val rebuilt = MeshBuilder.buildMesh(result!!)
                assertTrue("Rotated ${operation.name} must be watertight", CadKernelMath.isWatertight(rebuilt))
                assertEquals(
                    "Rotated ${operation.name} volume",
                    expected.getDouble("volumeUnits3").toFloat() * 1000f,
                    CadKernelMath.signedVolumeMm3(rebuilt),
                    10f,
                )
                assertEquals(
                    "Rotated ${operation.name} area",
                    expected.getDouble("areaUnits2").toFloat() * 100f,
                    CadKernelMath.surfaceAreaMm2(rebuilt),
                    10f,
                )
            }

            val splitExpectation = expectation.getJSONObject("rotatedSplit")
            val normalJson = splitExpectation.getJSONArray("normal")
            val split = kernel.planarSplitOperation(
                mesh = meshA,
                normal = Vec3(
                    normalJson.getDouble(0).toFloat(),
                    normalJson.getDouble(1).toFloat(),
                    normalJson.getDouble(2).toFloat(),
                ),
                offsetUnits = splitExpectation.getDouble("offset").toFloat(),
                resultIdPos = "rotated_split_pos",
                resultIdNeg = "rotated_split_neg",
                baseName = "Rotated Split",
                colorHex = 0xFF22D3EEL,
            )
            assertNotNull("Expected real WASM rotated split result", split)
            val (positive, negative) = split!!
            assertEquals("Rotated Split (+)", positive.name)
            assertEquals("Rotated Split (-)", negative.name)
            for ((label, descriptor, key) in listOf(
                Triple("split positive", positive, "positive"),
                Triple("split negative", negative, "negative"),
            )) {
                val expected = splitExpectation.getJSONObject(key)
                val rebuilt = MeshBuilder.buildMesh(descriptor)
                assertTrue("$label must be watertight", CadKernelMath.isWatertight(rebuilt))
                assertEquals(
                    "$label volume",
                    expected.getDouble("volumeUnits3").toFloat() * 1000f,
                    CadKernelMath.signedVolumeMm3(rebuilt),
                    10f,
                )
                assertEquals(
                    "$label area",
                    expected.getDouble("areaUnits2").toFloat() * 100f,
                    CadKernelMath.surfaceAreaMm2(rebuilt),
                    10f,
                )
            }
        } finally {
            kernel.dispose()
        }
    }

    @Test
    fun millimeterScaleMeshBuilderBoxes_useRealKernelWithoutFallback() = runBlocking {
        val expectation = fixture().getJSONObject("expectations")
        val mmExpectation = expectation.getJSONObject("mmScale")
        val boxA = box("mm_a", width = 0.5f, height = 0.5f, depth = 0.5f)
        val boxB = box("mm_b", width = 0.5f, height = 0.5f, depth = 0.5f, posX = 0.25f)
        val meshA = MeshBuilder.buildMesh(boxA)
        val meshB = MeshBuilder.buildMesh(boxB)

        val transport = NodeManifoldTransport()
        val kernel = HybridManifoldGeometryKernel(transport, fallback = FailOnFallbackKernel())
        try {
            for ((operation, key) in listOf(
                BooleanOperation.UNION to "union",
                BooleanOperation.INTERSECT to "intersect",
                BooleanOperation.DIFFERENCE to "difference",
            )) {
                val expected = mmExpectation.getJSONObject(key)
                val result = kernel.booleanOperation(
                    meshA = meshA,
                    meshB = meshB,
                    operation = operation,
                    resultId = "mm_${operation.name.lowercase()}",
                    resultName = "MM ${operation.name}",
                    colorHex = 0xFF22D3EEL,
                )
                assertNotNull("Expected real WASM mm ${operation.name}", result)
                val rebuilt = MeshBuilder.buildMesh(result!!)
                assertTrue("MM ${operation.name} must be watertight", CadKernelMath.isWatertight(rebuilt))
                assertEquals(
                    "MM ${operation.name} volume mm^3",
                    expected.getDouble("volumeUnits3").toFloat() * 1000f,
                    CadKernelMath.signedVolumeMm3(rebuilt),
                    0.5f,
                )
                assertEquals(
                    "MM ${operation.name} area mm^2",
                    expected.getDouble("areaUnits2").toFloat() * 100f,
                    CadKernelMath.surfaceAreaMm2(rebuilt),
                    1f,
                )
            }
        } finally {
            kernel.dispose()
        }
    }
}
