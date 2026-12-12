package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.CsgSolver
import com.example.cad.EarcutTriangulator
import com.example.cad.MeshBuilder
import com.example.cad.MeshExporter
import com.example.cad.PolyBool2D
import com.example.cad.SectionAxis
import com.example.cad.SectionCutter
import com.example.cad.SurfacingBuilders
import com.example.cad.Vec2
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.StarterScenes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class CadKernelAndSurfacingTest {

    @Test
    fun earcut_triangulatesSquareWithHoleCorrectly() {
        val outer = listOf(
            Vec2(-2f, -2f),
            Vec2(2f, -2f),
            Vec2(2f, 2f),
            Vec2(-2f, 2f),
        )
        val hole = listOf(
            Vec2(-1f, -1f),
            Vec2(-1f, 1f),
            Vec2(1f, 1f),
            Vec2(1f, -1f),
        )
        val (verts, indices) = EarcutTriangulator.triangulateWithHoles(outer, listOf(hole))
        assertTrue(indices.size >= 24)

        var area = 0f
        var i = 0
        while (i + 2 < indices.size) {
            val a = verts[indices[i]]
            val b = verts[indices[i + 1]]
            val c = verts[indices[i + 2]]
            area += abs((b.u - a.u) * (c.v - a.v) - (c.u - a.u) * (b.v - a.v)) * 0.5f
            i += 3
        }
        // 4x4 outer (16) - 2x2 hole (4) = 12
        assertEquals(12.0f, area, 0.05f)
    }

    @Test
    fun polyBool2D_unionIntersectAndHoleDifference() {
        val bigSquare = listOf(Vec2(-2f, -2f), Vec2(2f, -2f), Vec2(2f, 2f), Vec2(-2f, 2f))
        val innerSquare = listOf(Vec2(-0.8f, -0.8f), Vec2(0.8f, -0.8f), Vec2(0.8f, 0.8f), Vec2(-0.8f, 0.8f))

        val diffRes = PolyBool2D.execute(bigSquare, innerSquare, BooleanOperation.DIFFERENCE)
        assertEquals(1, diffRes.outers.size)
        assertEquals(1, diffRes.holes.size)

        val unionRes = PolyBool2D.execute(bigSquare, innerSquare, BooleanOperation.UNION)
        assertEquals(1, unionRes.outers.size)
        assertTrue(unionRes.holes.isEmpty())

        val overlapA = listOf(Vec2(-2f, -1f), Vec2(1f, -1f), Vec2(1f, 1f), Vec2(-2f, 1f))
        val overlapB = listOf(Vec2(-1f, -1f), Vec2(2f, -1f), Vec2(2f, 1f), Vec2(-1f, 1f))
        val interRes = PolyBool2D.execute(overlapA, overlapB, BooleanOperation.INTERSECT)
        assertEquals(1, interRes.outers.size)
        val interArea = abs(EarcutTriangulator.signedArea(interRes.outers.first()))
        // Intersection is x in [-1, 1], y in [-1, 1] -> area = 4.0
        assertEquals(4.0f, interArea, 0.1f)
    }

    @Test
    fun revolve360And180_areWatertightAndProportional() {
        val profile = listOf(
            0.4f, -0.6f,
            1.1f, -0.6f,
            1.1f, 0.6f,
            0.4f, 0.6f,
        )
        val fullObj = CadObjectDescriptor(
            objId = "rev_360",
            name = "Full Lathe",
            kind = CadKind.REVOLVE,
            revolveAngleDeg = 360f,
            revolveAxis = "Y",
            sketchPoints = profile,
        )
        val halfObj = fullObj.copy(objId = "rev_180", revolveAngleDeg = 180f)

        val fullMesh = MeshBuilder.buildMesh(fullObj)
        val halfMesh = MeshBuilder.buildMesh(halfObj)

        assertTrue(fullMesh.triangles.isNotEmpty())
        assertTrue(halfMesh.triangles.isNotEmpty())
        assertTrue(CadKernelMath.isWatertight(fullMesh))
        assertTrue(CadKernelMath.isWatertight(halfMesh))

        val volFull = CadKernelMath.signedVolumeMm3(fullMesh)
        val volHalf = CadKernelMath.signedVolumeMm3(halfMesh)
        val expectedVolMm3 = (PI * (11.0 * 11.0 - 4.0 * 4.0) * 12.0).toFloat()
        assertEquals(expectedVolMm3, volFull, 150f)
        assertEquals(volFull * 0.5f, volHalf, volFull * 0.08f)
    }

    @Test
    fun loftAndSweep_produceClosedWatertightSurfaces() {
        val baseRing = listOf(
            Vec3(-1f, 0f, -1f),
            Vec3(1f, 0f, -1f),
            Vec3(1f, 0f, 1f),
            Vec3(-1f, 0f, 1f),
        )
        val topRing = (0 until 12).map { i ->
            val a = (i / 12f) * (2f * PI.toFloat())
            Vec3(cos(a) * 0.6f, 2f, sin(a) * 0.6f)
        }
        val loftObj = CadObjectDescriptor(
            objId = "loft_test",
            name = "Loft",
            kind = CadKind.LOFT,
            surfacingData = SurfacingBuilders.packLoftSections(listOf(baseRing, topRing)),
        )
        val loftMesh = MeshBuilder.buildMesh(loftObj)
        assertTrue(loftMesh.triangles.size >= 36)
        assertTrue(CadKernelMath.isWatertight(loftMesh))
        assertTrue(CadKernelMath.signedVolumeMm3(loftMesh) > 1000f)

        val sec = (0 until 12).flatMap { i ->
            val a = (i / 12f) * (2f * PI.toFloat())
            listOf(cos(a) * 0.2f, sin(a) * 0.2f)
        }
        val rail = listOf(
            -1.2f, 0f, 0f,
            -0.4f, 0.8f, 0.3f,
            0.4f, 0.8f, -0.3f,
            1.2f, 0f, 0f,
        )
        val sweepObj = CadObjectDescriptor(
            objId = "sweep_test",
            name = "Sweep",
            kind = CadKind.SWEEP,
            sketchPoints = sec,
            surfacingData = rail,
        )
        val sweepMesh = MeshBuilder.buildMesh(sweepObj)
        assertTrue(sweepMesh.triangles.size >= 40)
        assertTrue(CadKernelMath.isWatertight(sweepMesh))
        assertTrue(CadKernelMath.signedVolumeMm3(sweepMesh) > 100f)
    }

    @Test
    fun acceptanceBenchmark_boxCylinderSagittaBinaryStlAndCsgDifference() {
        // 1. Sagitta chordal rule for r = 12 mm (24 mm diameter), tolerance t = 0.01 mm
        val segs = CadKernelMath.sagittaSegments(radiusMm = 12f, toleranceMm = 0.01f)
        assertEquals(77, segs)

        // 2. Acceptance benchmark objects: 48x22x32 mm Box + Ø24x28 mm Cylinder
        val boxObj = CadObjectDescriptor(
            objId = "bench_box",
            name = "Block 48x22x32",
            kind = CadKind.BOX,
            posY = 1.1f,
            width = 4.8f,
            height = 2.2f,
            depth = 3.2f,
        )
        val cylObj = CadObjectDescriptor(
            objId = "bench_cyl",
            name = "Cyl 24x28",
            kind = CadKind.CYLINDER,
            posY = 1.4f,
            radius = 1.2f,
            height = 2.8f,
        )
        val boxMesh = MeshBuilder.buildMesh(boxObj)
        val cylMesh = MeshBuilder.buildMesh(cylObj)

        // 48 * 22 * 32 = 33792 mm³
        val boxVol = CadKernelMath.signedVolumeMm3(boxMesh)
        assertTrue(CadKernelMath.isWatertight(boxMesh))
        assertEquals(33792f, boxVol, 5f)

        // Ø24x28 mm cylinder: n = 77 => 304 triangles, binary STL size = 84 + 50 * 304 = 15284 bytes
        assertEquals(304, cylMesh.triangles.size)
        assertTrue(CadKernelMath.isWatertight(cylMesh))
        val cylVol = CadKernelMath.signedVolumeMm3(cylMesh)
        val expectedCylVol = (PI * 12.0 * 12.0 * 28.0).toFloat()
        assertEquals(expectedCylVol, cylVol, 200f)

        val stlBytes = MeshExporter.trianglesToBinaryStlBytes("CylBenchmark", cylMesh.triangles)
        assertEquals(15284, stlBytes.size)
        val leTriCount = ByteBuffer.wrap(stlBytes, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(304, leTriCount)

        // Verify section cut of 48x32mm box yields 1536 mm² cross-section area + 45-degree hatch segments
        val secResult = SectionCutter.slice(
            objects = listOf(boxObj),
            meshes = mapOf(boxObj.objId to boxMesh),
            axis = SectionAxis.Y,
            offsetUnits = 1.1f,
        )
        assertEquals(1536f, secResult.areaMm2, 4f)
        assertFalse(secResult.contours.isEmpty())
        assertFalse(secResult.hatchSegments.isEmpty())

        // 3. CSG boolean subtraction of Ø24 cylinder through 48x22x32 block reduces volume cleanly
        val cutDesc = CsgSolver.execute(
            meshA = boxMesh,
            meshB = cylMesh,
            operation = BooleanOperation.DIFFERENCE,
            resultId = "bench_cut",
            resultName = "Bench Block Cut",
            colorHex = 0xFF22D3EEL,
        )
        assertNotNull(cutDesc)
        val cutMesh = MeshBuilder.buildMesh(cutDesc!!)
        val cutVol = CadKernelMath.signedVolumeMm3(cutMesh)
        // Expected subtracted core ~ pi * 12^2 * 22 ≈ 9952 mm³ -> remaining ~ 23840 mm³
        assertTrue(cutVol in 21000f..27000f)
    }

    @Test
    fun curatedSampleTemplates_allProduceValidGeometry() {
        assertEquals(5, StarterScenes.curatedSamples.size)
        for (sample in StarterScenes.curatedSamples) {
            val objs = sample.objectsBuilder()
            assertTrue("Sample ${sample.id} should have objects", objs.isNotEmpty())
            val meshes = objs.associate { it.objId to MeshBuilder.buildMesh(it) }
            val diag = CadKernelMath.inspectScene(objs, meshes)
            assertTrue("Sample ${sample.id} should have triangles", diag.triangleCount > 0)
            assertTrue("Sample ${sample.id} should have positive volume", diag.volumeMm3 > 0f)
        }
    }
}
