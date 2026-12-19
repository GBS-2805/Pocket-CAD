package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.cad.CadCamera
import com.example.cad.EdgeBevelHandle
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.ui.ToolsDeckContent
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
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EdgeBevelHandleTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun box_handle_anchors_on_camera_facing_edge_and_extends_outward() {
        val box = CadObjectDescriptor(
            objId = "box-1",
            name = "Block",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
            filletRadius = 0.25f,
        )
        val mesh = MeshBuilder.buildMesh(box)
        val camera = CadCamera()
        val geom = EdgeBevelHandle.computeHandle(box, mesh, camera, isFillet = true, amountUnits = 0.25f)

        assertFalse(geom.isCircularRim)
        assertTrue("Handle tip must lie outward from edge midpoint", (geom.handleTip - geom.edgeMid).length() > EdgeBevelHandle.MIN_HANDLE_LENGTH_UNITS)
        assertEquals(1f, geom.handleDir.length(), 1e-3f)
        // Edge must lie on the top plane of the box (y = +1.0)
        assertEquals(1f, geom.edgeMid.y, 1e-3f)

        val arcPts = EdgeBevelHandle.buildCrossSectionPreview(geom, segments = 12)
        assertEquals(13, arcPts.size)
        // Every point on the fillet arc must be equidistant (radius 0.25) from arc center
        val arcCenter = geom.edgeMid - geom.faceNormalA * 0.25f - geom.faceNormalB * 0.25f
        for (p in arcPts) {
            assertEquals(0.25f, (p - arcCenter).length(), 1e-3f)
        }
    }

    @Test
    fun cylinder_handle_uses_circular_rim_and_chamfer_preview_is_linear_45_deg() {
        val cyl = CadObjectDescriptor(
            objId = "cyl-1",
            name = "Pin",
            kind = CadKind.CYLINDER,
            radius = 1.2f,
            height = 2.4f,
            chamferAmount = 0.2f,
        )
        val mesh = MeshBuilder.buildMesh(cyl)
        val camera = CadCamera()
        val geom = EdgeBevelHandle.computeHandle(cyl, mesh, camera, isFillet = false, amountUnits = 0.2f)

        assertTrue(geom.isCircularRim)
        assertTrue(geom.rimCirclePoints.size >= 36)
        val miter = EdgeBevelHandle.buildCrossSectionPreview(geom)
        assertEquals(2, miter.size)
        // Both setbacks equal chamfer amount (0.2) from edgeMid -> chord length = 0.2 * sqrt(2)
        val chord = (miter[1] - miter[0]).length()
        assertEquals(0.2f * kotlin.math.sqrt(2f), chord, 1e-3f)
    }

    @Test
    fun hit_test_and_directional_drag_projection_respond_accurately() {
        val box = CadObjectDescriptor(
            objId = "box-2",
            name = "Block",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
            filletRadius = 0.2f,
        )
        val mesh = MeshBuilder.buildMesh(box)
        val camera = CadCamera()
        val geom = EdgeBevelHandle.computeHandle(box, mesh, camera, isFillet = true, amountUnits = 0.2f)
        val proj = EdgeBevelHandle.projectHandleScreenDirection(geom, camera, 1080f, 1920f)
        assertNotNull(proj)
        val (_, tip, dir) = proj!!

        val hit = EdgeBevelHandle.hitTestHandle(tip, geom, camera, 1080f, 1920f, density = 2f)
        assertNotNull(hit)
        assertTrue("Pointer right on grab ring must hit knob", hit!!.hitKnob)

        val outwardPos = Offset(tip.x + dir.x * 100f, tip.y + dir.y * 100f)
        val inwardPos = Offset(tip.x - dir.x * 60f, tip.y - dir.y * 60f)
        assertEquals(100f, EdgeBevelHandle.computeDragDeltaPx(tip, outwardPos, dir), 0.5f)
        assertEquals(-60f, EdgeBevelHandle.computeDragDeltaPx(tip, inwardPos, dir), 0.5f)
    }

    @Test
    fun snap_and_format_helpers_enforce_millimeter_precision_and_bounds() {
        val snapped = EdgeBevelHandle.snapBevelUnits(rawUnits = 0.23f, maxUnits = 0.45f, stepMm = 0.5f, snapEnabled = true)
        assertEquals(0.25f, snapped, 1e-4f)
        val fineSnapped = EdgeBevelHandle.snapBevelUnits(rawUnits = 0.233f, maxUnits = 0.45f, stepMm = 0.1f, snapEnabled = true)
        assertEquals(0.23f, fineSnapped, 1e-4f)
        assertEquals("R 2.5 mm", EdgeBevelHandle.formatLabel(true, 0.25f))
        assertEquals("C 1.5 mm", EdgeBevelHandle.formatLabel(false, 0.15f))
    }

    @Test
    fun box_mesh_chamfer_produces_exact_45_degree_bevel_and_fillet_is_smooth() {
        val chamferBox = CadObjectDescriptor(
            objId = "cb",
            name = "ChamferBox",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
            chamferAmount = 0.2f,
        )
        val filletBox = chamferBox.copy(objId = "fb", chamferAmount = 0f, filletRadius = 0.2f)
        val chamferMesh = MeshBuilder.buildMesh(chamferBox)
        val filletMesh = MeshBuilder.buildMesh(filletBox)

        // Fillet (5 segments per corner) has significantly more triangles than crisp 1-segment chamfer
        assertTrue(
            "Fillet mesh (${filletMesh.triangles.size}) should be smoother than chamfer (${chamferMesh.triangles.size})",
            filletMesh.triangles.size > chamferMesh.triangles.size * 4,
        )
        // On chamfered box, verify top-right edge bevel midpoint satisfies |dx| + |dy| = 0.2 around inner=0.8
        val inner = 0.8f
        val bevelVerts = chamferMesh.triangles.flatMap { listOf(it.v0, it.v1, it.v2) }
            .filter { it.x > inner + 0.01f && it.y > inner + 0.01f && abs(it.z) <= inner + 1e-3f }
        assertTrue("Expected chamfer bevel vertices along edge", bevelVerts.isNotEmpty())
        for (v in bevelVerts) {
            val sumDelta = (v.x - inner) + (v.y - inner)
            assertEquals("Chamfer edge must lie on exact 45-degree L1 plane", 0.2f, sumDelta, 1e-3f)
        }
    }

    @Test
    fun tools_deck_fillet_inspector_mode_toggle_step_and_nudge_callbacks_work() {
        val box = CadObjectDescriptor(
            objId = "box-ui",
            name = "Bracket",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
            filletRadius = 0.2f,
        )
        val state = CadEditorUiState(
            isLoading = false,
            objects = listOf(box),
            selectedIds = listOf(box.objId),
            activeTool = CadTool.FILLET,
            bevelSnapStepMm = 0.5f,
        )
        var switchedTool: CadTool? = null
        var selectedStep: Float? = null
        var nudgedMm: Float? = null

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp).height(250.dp)) {
                    ToolsDeckContent(
                        uiState = state,
                        showToolGrid = false,
                        onSelectTool = { switchedTool = it },
                        onSelectAxis = {},
                        onSelectMoveSnap = {},
                        onSelectRotateSnap = {},
                        onSelectScaleSnap = {},
                        onToggleGridSnap = {},
                        onToggleVertexSnap = {},
                        onToggleAxisSnap = {},
                        onToggleMultiSelect = {},
                        onSwapBooleanOrder = {},
                        onTriggerBoolean = {},
                        onCancelBoolean = {},
                        onExtrudeChange = {},
                        onFilletChange = {},
                        onChamferChange = {},
                        onBeginSliderEdit = {},
                        onCommitSliderEdit = {},
                        onResetEdgeBevel = {},
                        supportsEdgeBevel = { it.kind == CadKind.BOX },
                        maxBevelFor = EdgeBevelHandle::computeMaxBevelUnits,
                        onSelectBevelSnapStep = { selectedStep = it },
                        onNudgeEdgeBevel = { nudgedMm = it },
                        onSelectMeasureMode = {},
                        onClearMeasurements = {},
                        onRequestNumericInput = {},
                        onRevolve = { _, _ -> },
                        onLoft = {},
                        onSweep = {},
                        onToggleSection = {},
                        onSelectSectionAxis = {},
                        onSectionOffsetChange = {},
                        onApplySketchBoolean2D = {},
                        onOpenModifiersTab = {},
                        onAddSketchConstraint = { _, _, _, _ -> },
                        onRemoveSketchConstraint = {},
                        onClearSketchConstraints = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("bevel_mode_chamfer").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("bevel_step_0_1").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("bevel_nudge_plus").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertEquals(CadTool.CHAMFER, switchedTool)
        assertEquals(0.1f, selectedStep!!, 1e-4f)
        assertEquals(0.5f, nudgedMm!!, 1e-4f)
    }
}
