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
import com.example.cad.ConstraintPickRef
import com.example.cad.SketchConstraintSolver
import com.example.cad.SketchGeometricConstraints
import com.example.cad.SketchGridTools
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchConstraint
import com.example.data.SketchConstraintKind
import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import com.example.ui.AddDeckContent
import com.example.ui.theme.FormiaTheme
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SketchGeometricConstraintsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val xzFrame = SketchPlaneFrame.fromSketchPlane(SketchPlane.XZ)

    @Test
    fun parallel_constraint_aligns_target_edge_to_reference_direction_and_preserves_length() {
        val refPoly = CadObjectDescriptor(
            objId = "ref",
            name = "Guide",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPlane = SketchPlane.XZ,
            // Edge 0 goes horizontally along +u from (0, 0) -> (2, 0)
            sketchPoints = listOf(0f, 0f, 2f, 0f, 2f, 1f, 0f, 1f),
        )
        val targetPoly = CadObjectDescriptor(
            objId = "tgt",
            name = "Bracket",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPlane = SketchPlane.XZ,
            posX = 4f,
            // Edge 0 slanted (~37 deg) length 2.5
            sketchPoints = listOf(0f, 0f, 2f, 1.5f, 1f, 3f),
        )
        val origLen = SketchGridTools.getSketchLoopInFrame(targetPoly, xzFrame).let { it[0].distTo(it[1]) }

        val res = SketchGeometricConstraints.applyGeometricConstraint(
            kind = SketchConstraintKind.PARALLEL,
            first = ConstraintPickRef("ref", edgeIndex = 0),
            second = ConstraintPickRef("tgt", edgeIndex = 0),
            allObjects = listOf(refPoly, targetPoly),
            frame = xzFrame,
        )
        assertNotNull(res)
        val updated = res!!.updatedObjects.first { it.objId == "tgt" }
        val outLoop = SketchGridTools.getSketchLoopInFrame(updated, xzFrame)
        val dir = outLoop[1] - outLoop[0]
        val len = dir.length()
        assertEquals(origLen, len, 0.02f)
        // Strictly parallel to (1, 0) -> v component ~= 0
        assertEquals(0f, abs(dir.v / len), 0.01f)
        assertTrue(updated.sketchConstraints.any { it.kind == SketchConstraintKind.PARALLEL && it.partnerObjId == "ref" })

        val glyphs = SketchGeometricConstraints.buildConstraintGlyphs(res.updatedObjects, xzFrame)
        assertEquals(1, glyphs.size)
        assertEquals("∥", glyphs[0].symbol)
        assertNotNull(glyphs[0].partnerAnchor3D)
    }

    @Test
    fun perpendicular_constraint_aligns_target_edge_to_90_degrees_of_reference() {
        val refPoly = CadObjectDescriptor(
            objId = "ref",
            name = "Datum",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPlane = SketchPlane.XZ,
            // Edge 0 horizontal along +u
            sketchPoints = listOf(-1f, 0f, 1f, 0f, 0f, 1f),
        )
        val targetPoly = CadObjectDescriptor(
            objId = "tgt",
            name = "Rib",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPlane = SketchPlane.XZ,
            posX = 3f,
            // Edge 0 slanted (~45 deg)
            sketchPoints = listOf(0f, 0f, 1.2f, 1.2f, 2f, 0f),
        )
        val origLen = SketchGridTools.getSketchLoopInFrame(targetPoly, xzFrame).let { it[0].distTo(it[1]) }

        val res = SketchGeometricConstraints.applyGeometricConstraint(
            kind = SketchConstraintKind.PERPENDICULAR,
            first = ConstraintPickRef("ref", edgeIndex = 0),
            second = ConstraintPickRef("tgt", edgeIndex = 0),
            allObjects = listOf(refPoly, targetPoly),
            frame = xzFrame,
        )
        assertNotNull(res)
        val updated = res!!.updatedObjects.first { it.objId == "tgt" }
        val outLoop = SketchGridTools.getSketchLoopInFrame(updated, xzFrame)
        val dir = outLoop[1] - outLoop[0]
        val len = dir.length()
        assertEquals(origLen, len, 0.02f)
        // Perpendicular to (1, 0) -> dot with (1, 0) = u/len ~= 0
        assertEquals(0f, abs(dir.u / len), 0.01f)
        assertTrue(updated.sketchConstraints.any { it.kind == SketchConstraintKind.PERPENDICULAR && it.partnerObjId == "ref" })
    }

    @Test
    fun concentric_constraint_aligns_centers_on_active_plane_and_preserves_radii() {
        val outer = CadObjectDescriptor(
            objId = "c_ref",
            name = "Outer Bore",
            kind = CadKind.SKETCH_CIRCLE,
            sketchPlane = SketchPlane.XZ,
            posX = 2.5f,
            posZ = -1.5f,
            radius = CadUnits.fromMm(12f),
        )
        val inner = CadObjectDescriptor(
            objId = "c_tgt",
            name = "Inner Hole",
            kind = CadKind.SKETCH_CIRCLE,
            sketchPlane = SketchPlane.XZ,
            posX = -3.0f,
            posZ = 4.0f,
            radius = CadUnits.fromMm(4f),
        )
        val res = SketchGeometricConstraints.applyGeometricConstraint(
            kind = SketchConstraintKind.CONCENTRIC,
            first = ConstraintPickRef("c_ref", isCenterOrCircle = true),
            second = ConstraintPickRef("c_tgt", isCenterOrCircle = true),
            allObjects = listOf(outer, inner),
            frame = xzFrame,
        )
        assertNotNull(res)
        val moved = res!!.updatedObjects.first { it.objId == "c_tgt" }
        assertEquals(2.5f, moved.posX, 0.01f)
        assertEquals(-1.5f, moved.posZ, 0.01f)
        assertEquals(CadUnits.fromMm(4f), moved.radius, 0.01f)
        assertTrue(moved.sketchConstraints.any { it.kind == SketchConstraintKind.CONCENTRIC && it.partnerObjId == "c_ref" })
    }

    @Test
    fun equal_constraint_matches_circle_radii_and_rect_edges() {
        val cRef = CadObjectDescriptor(
            objId = "cr",
            name = "Ref Hole",
            kind = CadKind.SKETCH_CIRCLE,
            radius = CadUnits.fromMm(8f),
        )
        val cTgt = CadObjectDescriptor(
            objId = "ct",
            name = "Hole 2",
            kind = CadKind.SKETCH_CIRCLE,
            radius = CadUnits.fromMm(3f),
        )
        val eqCircles = SketchGeometricConstraints.applyGeometricConstraint(
            kind = SketchConstraintKind.EQUAL_LENGTH,
            first = ConstraintPickRef("cr", isCenterOrCircle = true),
            second = ConstraintPickRef("ct", isCenterOrCircle = true),
            allObjects = listOf(cRef, cTgt),
            frame = xzFrame,
        )
        assertNotNull(eqCircles)
        val matchedCircle = eqCircles!!.updatedObjects.first { it.objId == "ct" }
        assertEquals(8f, CadUnits.toMm(matchedCircle.radius), 0.05f)

        val rect = CadObjectDescriptor(
            objId = "r1",
            name = "Pad",
            kind = CadKind.SKETCH_RECT,
            sketchPlane = SketchPlane.XZ,
            width = CadUnits.fromMm(40f),
            depth = CadUnits.fromMm(20f),
        )
        val eqSquare = SketchGeometricConstraints.applyGeometricConstraint(
            kind = SketchConstraintKind.EQUAL_LENGTH,
            first = ConstraintPickRef("r1", edgeIndex = 0),
            second = ConstraintPickRef("r1", edgeIndex = 1),
            allObjects = listOf(rect),
            frame = xzFrame,
        )
        assertNotNull(eqSquare)
        val squared = eqSquare!!.updatedObjects.first { it.objId == "r1" }
        assertEquals(40f, CadUnits.toMm(squared.width), 0.05f)
        assertEquals(40f, CadUnits.toMm(squared.depth), 0.05f)
    }

    @Test
    fun constraint_solver_solves_intra_sketch_parallel_constraint() {
        val poly = CadObjectDescriptor(
            objId = "trap",
            name = "Trapezoid",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPlane = SketchPlane.XZ,
            // Edge 0 horizontal; edge 2 slanted
            sketchPoints = listOf(0f, 0f, 4f, 0f, 3f, 2f, 0.5f, 1.2f),
            sketchConstraints = listOf(
                SketchConstraint(
                    id = "p1",
                    kind = SketchConstraintKind.PARALLEL,
                    edgeA = 2,
                    edgeB = 0,
                ),
            ),
        )
        val solved = SketchConstraintSolver.solve(poly, iterations = 32)
        val loop = SketchGridTools.getSketchLoopInFrame(solved, xzFrame)
        val e0 = loop[1] - loop[0]
        val e2 = loop[3] - loop[2]
        val dotNorm = abs((e0.u * e2.u + e0.v * e2.v) / (e0.length() * e2.length()))
        assertTrue("Expected edges 0 and 2 parallel (|dot| > 0.99), got $dotNorm", dotNorm > 0.99f)
    }

    @Test
    fun add_deck_displays_constraint_tool_and_four_geometric_constraint_modes() {
        var state by mutableStateOf(CadEditorUiState())
        var selectedKind: SketchConstraintKind? = null
        var cleared = false

        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                Box(modifier = Modifier.width(360.dp).height(320.dp)) {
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
                        onSelectConstraintKind = { k ->
                            selectedKind = k
                            state = state.copy(activeConstraintKind = k, pendingConstraintPick = null)
                        },
                        onClearConstraintPick = {
                            cleared = true
                            state = state.copy(pendingConstraintPick = null)
                        },
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("sketch_tool_constraint").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(CadTool.SKETCH_CONSTRAINT, state.activeTool)

        composeTestRule.onNodeWithTag("constraint_mode_parallel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("constraint_mode_perpendicular").assertIsDisplayed()
        composeTestRule.onNodeWithTag("constraint_mode_concentric").assertIsDisplayed()
        composeTestRule.onNodeWithTag("constraint_mode_equal").assertIsDisplayed()

        composeTestRule.onNodeWithTag("constraint_mode_concentric").performClick()
        composeTestRule.waitForIdle()
        assertEquals(SketchConstraintKind.CONCENTRIC, selectedKind)

        // Simulate step-1 picked -> CLR chip appears and works
        state = state.copy(pendingConstraintPick = ConstraintPickRef("c1", isCenterOrCircle = true))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("constraint_pick_clear").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(cleared)
        assertNull(state.pendingConstraintPick)
    }
}
