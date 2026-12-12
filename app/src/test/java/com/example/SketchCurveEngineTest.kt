package com.example

import com.example.cad.MeshBuilder
import com.example.cad.SketchCurveEngine
import com.example.cad.Vec2
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchPlane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SketchCurveEngineTest {

    @Test
    fun sampleThreePointArc_passesThroughStartMidAndEndOnCircle() {
        // Semicircle of radius 2 centered at (0, 0): (-2, 0) -> (0, 2) -> (2, 0)
        val start = Vec2(-2f, 0f)
        val mid = Vec2(0f, 2f)
        val end = Vec2(2f, 0f)

        val arc = SketchCurveEngine.sampleThreePointArc(start, mid, end, segments = 16)
        assertEquals(17, arc.size)
        assertEquals(0f, arc.first().distTo(start), 0.01f)
        assertEquals(0f, arc.last().distTo(end), 0.01f)

        // All sampled points lie on radius 2 circle and pass through top half (v >= -0.01f)
        for (pt in arc) {
            assertEquals(2f, pt.length(), 0.02f)
            assertTrue("Expected upper semicircle arc, got v=${pt.v}", pt.v >= -0.02f)
        }
        assertEquals(0f, arc[8].distTo(mid), 0.02f)
    }

    @Test
    fun sampleThreePointArc_cwSweep_picksLowerArcWhenMidIsBottom() {
        val start = Vec2(-2f, 0f)
        val mid = Vec2(0f, -2f)
        val end = Vec2(2f, 0f)

        val arc = SketchCurveEngine.sampleThreePointArc(start, mid, end, segments = 16)
        assertEquals(17, arc.size)
        for (pt in arc) {
            assertEquals(2f, pt.length(), 0.02f)
            assertTrue("Expected lower semicircle arc, got v=${pt.v}", pt.v <= 0.02f)
        }
        assertEquals(0f, arc[8].distTo(mid), 0.02f)
    }

    @Test
    fun sampleThreePointArc_collinearFallback_returnsThreeControlPoints() {
        val start = Vec2(0f, 0f)
        val mid = Vec2(1f, 1f)
        val end = Vec2(2f, 2f)

        val pts = SketchCurveEngine.sampleThreePointArc(start, mid, end, segments = 12)
        assertEquals(listOf(start, mid, end), pts)
    }

    @Test
    fun sampleCatmullRomSpline_openAndClosed_interpolatesControlPointsSmoothly() {
        val controls = listOf(
            Vec2(-2f, -1f),
            Vec2(0f, 2f),
            Vec2(2f, 1f),
            Vec2(1.5f, -2f),
        )

        val openSpline = SketchCurveEngine.sampleCatmullRomSpline(
            controlPoints = controls,
            closed = false,
            subdivisionsPerSegment = 8,
        )
        assertTrue(openSpline.size >= 20)
        assertEquals(0f, openSpline.first().distTo(controls.first()), 0.01f)
        assertEquals(0f, openSpline.last().distTo(controls.last()), 0.01f)
        for (cp in controls) {
            val minDist = openSpline.minOf { it.distTo(cp) }
            assertTrue("Open spline missed control point $cp (dist=$minDist)", minDist < 0.02f)
        }

        val closedSpline = SketchCurveEngine.sampleCatmullRomSpline(
            controlPoints = controls,
            closed = true,
            subdivisionsPerSegment = 8,
        )
        assertTrue(closedSpline.size >= 28)
        for (cp in controls) {
            val minDist = closedSpline.minOf { it.distTo(cp) }
            assertTrue("Closed spline missed control point $cp (dist=$minDist)", minDist < 0.02f)
        }
    }

    @Test
    fun planeConversion_roundTripsAcrossAllThreePlanes() {
        val sample = Vec2(1.75f, -2.5f)
        for (plane in SketchPlane.entries) {
            val world = SketchCurveEngine.toWorld3D(sample, plane)
            val back = SketchCurveEngine.toPlane2D(world, plane)
            assertEquals(sample.u, back.u, 0.001f)
            assertEquals(sample.v, back.v, 0.001f)
        }
    }

    @Test
    fun buildMesh_extrudesClosedSplineAndArcProfilesWithBevels() {
        val splineControls = listOf(
            Vec2(-1.5f, -1.2f),
            Vec2(0f, 1.8f),
            Vec2(1.6f, 0.4f),
            Vec2(0.8f, -1.5f),
        )
        val sampledSpline = SketchCurveEngine.sampleCatmullRomSpline(
            controlPoints = splineControls,
            closed = true,
            subdivisionsPerSegment = 6,
        )
        val splineFlat = sampledSpline.flatMap { listOf(it.u, it.v) }

        val splineSketch = CadObjectDescriptor(
            objId = "spline_test",
            name = "Spline 1",
            kind = CadKind.SKETCH_SPLINE,
            sketchPlane = SketchPlane.XY,
            sketchPoints = splineFlat,
            extrudeHeight = 1.4f,
            filletRadius = 0.2f,
        )
        val splineMesh = MeshBuilder.buildMesh(splineSketch)
        assertTrue("Extruded spline should produce solid triangles", splineMesh.triangles.size > 40)
        assertTrue(abs(splineMesh.boundsMax.z - splineMesh.boundsMin.z) >= 1.2f)

        // Hybrid arc-closed profile on YZ plane with chamfer
        val arcTop = SketchCurveEngine.sampleThreePointArc(
            start = Vec2(-1.5f, 0f),
            mid = Vec2(0f, 1.5f),
            end = Vec2(1.5f, 0f),
            segments = 10,
        )
        val arcLoop = SketchCurveEngine.deduplicateSequential(
            arcTop + listOf(Vec2(1.5f, -1.0f), Vec2(-1.5f, -1.0f))
        )
        val arcFlat = arcLoop.flatMap { listOf(it.u, it.v) }
        val arcSketch = CadObjectDescriptor(
            objId = "arc_test",
            name = "Arc Profile 1",
            kind = CadKind.SKETCH_ARC,
            sketchPlane = SketchPlane.YZ,
            sketchPoints = arcFlat,
            extrudeHeight = 1.2f,
            chamferAmount = 0.15f,
        )
        val arcMesh = MeshBuilder.buildMesh(arcSketch)
        assertTrue("Extruded arc profile should produce solid triangles", arcMesh.triangles.size > 30)
        assertTrue(abs(arcMesh.boundsMax.x - arcMesh.boundsMin.x) >= 1.0f)
    }
}
