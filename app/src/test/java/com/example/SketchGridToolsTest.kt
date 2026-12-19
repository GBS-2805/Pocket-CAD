package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.cad.CadUnits
import com.example.cad.SketchGridTools
import com.example.cad.Vec2
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import com.example.ui.AddDeckContent
import com.example.ui.theme.FormiaTheme
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SketchGridToolsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val xzFrame = SketchPlaneFrame.fromSketchPlane(SketchPlane.XZ)

    @Test
    fun trim_segment_clips_end_overshoot_at_crossing_boundary_and_converts_rect() {
        val targetRect = CadObjectDescriptor(
            objId = "t1",
            name = "Base Plate",
            kind = CadKind.SKETCH_RECT,
            sketchPlane = SketchPlane.XZ,
            width = CadUnits.fromMm(40f),   // -2.0 .. +2.0
            depth = CadUnits.fromMm(20f),   // -1.0 .. +1.0
        )
        // Cutter vertical bar crossing targetRect's bottom & top edges at u = +1.0
        val cutter = CadObjectDescriptor(
            objId = "c1",
            name = "Trim Guide",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPlane = SketchPlane.XZ,
            sketchPoints = listOf(
                1.0f, -2.0f,
                1.8f, -2.0f,
                1.8f, 2.0f,
                1.0f, 2.0f,
            ),
        )

        val loop = SketchGridTools.getSketchLoopInFrame(targetRect, xzFrame)
        assertEquals(4, loop.size)
        // Edge 0 runs along v = -1.0 from (-2, -1) to (+2, -1) (or similar horizontal edge)
        val horizEdge = loop.indices.first { i ->
            val a = loop[i]
            val b = loop[(i + 1) % loop.size]
            kotlin.math.abs(a.v - b.v) < 0.01f && a.u < b.u
        }

        val res = SketchGridTools.trimSegmentAtTap(
            target = targetRect,
            edgeIndex = horizEdge,
            tapT = 0.97f, // beyond cutter at u = 1.8f (t = 0.95f)
            allSketches = listOf(targetRect, cutter),
            frame = xzFrame,
        )
        assertNotNull(res)
        assertEquals(CadKind.SKETCH_POLYLINE, res!!.updatedObj.kind)
        assertNotNull(res.cutPoint2D)
        assertEquals(1.8f, res.cutPoint2D!!.u, 0.05f)

        val innerRes = SketchGridTools.trimSegmentAtTap(
            target = targetRect,
            edgeIndex = horizEdge,
            tapT = 0.85f, // between cutter edges u = 1.0f (t = 0.75f) and u = 1.8f (t = 0.95f)
            allSketches = listOf(targetRect, cutter),
            frame = xzFrame,
        )
        assertNotNull(innerRes)
        assertEquals(CadKind.SKETCH_POLYLINE, innerRes!!.updatedObj.kind)
        assertNotNull(innerRes.cutPoint2D)
        assertEquals(1.4f, innerRes.cutPoint2D!!.u, 0.05f)
    }

    @Test
    fun trim_segment_without_intersection_removes_edge_on_quad_and_keeps_triangle() {
        val quad = CadObjectDescriptor(
            objId = "q1",
            name = "Quad",
            kind = CadKind.SKETCH_RECT,
            sketchPlane = SketchPlane.XZ,
            width = CadUnits.fromMm(30f),
            depth = CadUnits.fromMm(20f),
        )
        val trimmedQuad = SketchGridTools.trimSegmentAtTap(
            target = quad,
            edgeIndex = 0,
            tapT = 0.2f,
            allSketches = listOf(quad),
            frame = xzFrame,
        )
        assertNotNull(trimmedQuad)
        assertEquals(3, SketchGridTools.getSketchLoopInFrame(trimmedQuad!!.updatedObj, xzFrame).size)

        val tri = trimmedQuad.updatedObj
        val trimmedTri = SketchGridTools.trimSegmentAtTap(
            target = tri,
            edgeIndex = 0,
            tapT = 0.5f,
            allSketches = listOf(tri),
            frame = xzFrame,
        )
        assertNotNull(trimmedTri)
        assertEquals(3, SketchGridTools.getSketchLoopInFrame(trimmedTri!!.updatedObj, xzFrame).size)
    }

    @Test
    fun extend_segment_hits_coplanar_boundary_and_falls_back_to_grid_when_open() {
        val source = CadObjectDescriptor(
            objId = "s1",
            name = "Short Tab",
            kind = CadKind.SKETCH_RECT,
            sketchPlane = SketchPlane.XZ,
            width = CadUnits.fromMm(20f), // -1.0 .. +1.0
            depth = CadUnits.fromMm(10f), // -0.5 .. +0.5
        )
        val wall = CadObjectDescriptor(
            objId = "w1",
            name = "Boundary Wall",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPlane = SketchPlane.XZ,
            sketchPoints = listOf(
                3.0f, -2.0f,
                3.5f, -2.0f,
                3.5f, 2.0f,
                3.0f, 2.0f,
            ),
        )

        val loop = SketchGridTools.getSketchLoopInFrame(source, xzFrame)
        val rightDirectedEdge = loop.indices.first { i ->
            val a = loop[i]
            val b = loop[(i + 1) % loop.size]
            kotlin.math.abs(a.v - b.v) < 0.01f && b.u > a.u
        }

        val hitRes = SketchGridTools.extendSegmentAtTap(
            target = source,
            edgeIndex = rightDirectedEdge,
            tapT = 0.9f,
            allSketches = listOf(source, wall),
            frame = xzFrame,
            gridStepUnits = 0.5f,
        )
        assertNotNull(hitRes)
        assertTrue(hitRes!!.hitBoundary)
        assertEquals(3.0f, hitRes.targetPoint2D.u, 0.05f)
        assertEquals(20f, hitRes.deltaMm, 0.5f)

        val gridRes = SketchGridTools.extendSegmentAtTap(
            target = source,
            edgeIndex = rightDirectedEdge,
            tapT = 0.9f,
            allSketches = listOf(source),
            frame = xzFrame,
            gridStepUnits = 0.5f,
        )
        assertNotNull(gridRes)
        assertFalse(gridRes!!.hitBoundary)
        assertTrue("Expected positive extension to next major grid line", gridRes.targetPoint2D.u > 1.0f)
        assertEquals(2.0f, gridRes.targetPoint2D.u, 0.05f)
    }

    @Test
    fun fillet_single_corner_rounds_only_tapped_vertex_and_clamps_large_radius() {
        val rect = CadObjectDescriptor(
            objId = "r1",
            name = "Corner Plate",
            kind = CadKind.SKETCH_RECT,
            sketchPlane = SketchPlane.XZ,
            width = CadUnits.fromMm(40f),
            depth = CadUnits.fromMm(20f),
        )
        val res = SketchGridTools.filletSingleCorner(
            target = rect,
            cornerIndex = 0,
            radiusMm = 3.0f,
            frame = xzFrame,
            arcSegments = 6,
        )
        assertNotNull(res)
        assertEquals(CadKind.SKETCH_POLYLINE, res!!.updatedObj.kind)
        assertEquals(3.0f, res.effectiveRadiusMm, 0.05f)
        val outLoop = SketchGridTools.getSketchLoopInFrame(res.updatedObj, xzFrame)
        // 3 untouched corners + 7 arc points (6 segments) = 10 vertices
        assertEquals(10, outLoop.size)

        // Check clamping when radius exceeds 45% of shortest edge (20mm -> max ~9mm)
        val clamped = SketchGridTools.filletSingleCorner(
            target = rect,
            cornerIndex = 1,
            radiusMm = 50f,
            frame = xzFrame,
            arcSegments = 6,
        )
        assertNotNull(clamped)
        assertTrue("Expected clamped radius <= 9.1mm, got ${clamped!!.effectiveRadiusMm}", clamped.effectiveRadiusMm <= 9.1f)
        assertTrue("Expected clamped radius >= 8.5mm, got ${clamped.effectiveRadiusMm}", clamped.effectiveRadiusMm >= 8.5f)
    }

    @Test
    fun draft_segment_callouts_compute_exact_mm_and_right_angle_degree() {
        val pts = listOf(
            xzFrame.toWorld3D(Vec2(0f, 0f)),
            xzFrame.toWorld3D(Vec2(2.0f, 0f)), // 20 mm
            xzFrame.toWorld3D(Vec2(2.0f, 1.0f)), // 10 mm, 90° corner
        )
        val callouts = SketchGridTools.buildDraftSegmentCallouts(pts, xzFrame)
        assertEquals(2, callouts.size)
        assertEquals(20f, callouts[0].lengthMm, 0.05f)
        assertEquals(10f, callouts[1].lengthMm, 0.05f)
        assertNotNull(callouts[1].angleDeg)
        assertEquals(90f, callouts[1].angleDeg!!, 0.5f)
    }

    @Test
    fun add_deck_displays_sketch_edit_tools_and_fillet_radius_presets() {
        var state by mutableStateOf(CadEditorUiState())
        var selectedRadiusMm = -1f

        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                Box(modifier = Modifier.width(360.dp).height(300.dp)) {
                    AddDeckContent(
                        uiState = state,
                        onSpawnPrimitive = {},
                        onSelectTool = { tool -> state = state.copy(activeTool = tool) },
                        onSelectSketchPlane = {},
                        onAlignSketchView = {},
                        onClearFacePlane = {},
                        onSelectMoveSnap = {},
                        onFinishSketch = {},
                        onClearSketch = {},
                        onCreateTextSketch = { _, _ -> },
                        onSelectSketchFilletRadius = { r ->
                            selectedRadiusMm = r
                            state = state.copy(sketchFilletRadiusMm = r)
                        },
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("sketch_tool_dim").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sketch_tool_trim").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sketch_tool_extend").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sketch_tool_fillet").assertIsDisplayed()

        composeTestRule.onNodeWithTag("sketch_tool_fillet").performClick()
        composeTestRule.waitForIdle()
        assertEquals(CadTool.SKETCH_FILLET, state.activeTool)

        composeTestRule.onNodeWithTag("sketch_fillet_r1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sketch_fillet_r2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sketch_fillet_r3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sketch_fillet_r5").assertIsDisplayed()

        composeTestRule.onNodeWithTag("sketch_fillet_r5").performClick()
        composeTestRule.waitForIdle()
        assertEquals(5f, selectedRadiusMm, 0.01f)
    }
}
