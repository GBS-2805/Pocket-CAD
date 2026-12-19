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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.cad.CadCamera
import com.example.cad.CadUnits
import com.example.cad.IsoHolePreset
import com.example.cad.LiveDimensionKind
import com.example.cad.LiveDimensionPill
import com.example.cad.SketchProEngine
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchConstraintKind
import com.example.data.SketchPlane
import com.example.ui.DimensionQuickEditDialog
import com.example.ui.FloatingDimensionPillsOverlay
import com.example.ui.FrostContextStrip
import com.example.ui.IsoHolePickerDialog
import com.example.ui.SketchOffsetDialog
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
class ProSketchAndLiveDimensionsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun offset_rect_and_circle_match_exact_3d_print_tolerance_dimensions() {
        val rect = CadObjectDescriptor(
            objId = "r1",
            name = "Enclosure Base",
            kind = CadKind.SKETCH_RECT,
            sketchPlane = SketchPlane.XZ,
            width = CadUnits.fromMm(40f),
            depth = CadUnits.fromMm(20f),
        )
        val outward = SketchProEngine.createOffsetSketch(rect, offsetMm = 0.2f, newId = "r_out")
        assertNotNull(outward)
        assertEquals(40.4f, CadUnits.toMm(outward!!.width), 0.05f)
        assertEquals(20.4f, CadUnits.toMm(outward.depth), 0.05f)

        val inwardWall = SketchProEngine.createOffsetSketch(rect, offsetMm = -2.0f, newId = "r_in")
        assertNotNull(inwardWall)
        assertEquals(36.0f, CadUnits.toMm(inwardWall!!.width), 0.05f)
        assertEquals(16.0f, CadUnits.toMm(inwardWall.depth), 0.05f)

        // Collapsing inward offset must safely return null
        assertNull(SketchProEngine.createOffsetSketch(rect, offsetMm = -15f, newId = "r_bad"))

        val circle = CadObjectDescriptor(
            objId = "c1",
            name = "Boss",
            kind = CadKind.SKETCH_CIRCLE,
            radius = CadUnits.fromMm(5f),
        )
        val cOut = SketchProEngine.createOffsetSketch(circle, offsetMm = 0.2f, newId = "c_out")
        assertNotNull(cOut)
        assertEquals(5.2f, CadUnits.toMm(cOut!!.radius), 0.05f)
        assertTrue(cOut.sketchConstraints.any { it.kind == SketchConstraintKind.FIXED_RADIUS })
    }

    @Test
    fun offset_polygon_and_corner_fillet_produce_clean_watertight_loops() {
        // 40mm x 30mm CCW square in scene units (4.0 x 3.0)
        val sq = listOf(
            com.example.cad.Vec2(-2f, -1.5f),
            com.example.cad.Vec2(2f, -1.5f),
            com.example.cad.Vec2(2f, 1.5f),
            com.example.cad.Vec2(-2f, 1.5f),
        )
        val expanded = SketchProEngine.offsetContour2D(sq, offsetUnits = 0.2f)
        assertNotNull(expanded)
        assertEquals(4.4f, expanded!!.maxOf { it.u } - expanded.minOf { it.u }, 0.05f)
        assertEquals(3.4f, expanded.maxOf { it.v } - expanded.minOf { it.v }, 0.05f)

        val filleted = SketchProEngine.filletPolygon2D(sq, radiusUnits = 0.4f, arcSegments = 4)
        assertNotNull(filleted)
        assertTrue("Fillet should add arc vertices, got ${filleted!!.size}", filleted.size >= 16)
    }

    @Test
    fun live_dimension_edits_update_length_diameter_and_corner_angles_precisely() {
        val rect = CadObjectDescriptor(
            objId = "r_edit",
            name = "Bracket",
            kind = CadKind.SKETCH_RECT,
            width = CadUnits.fromMm(30f),
            depth = CadUnits.fromMm(20f),
        )
        val editedRect = SketchProEngine.applyLiveDimensionEdit(
            obj = rect,
            edgeIndex = 0,
            kind = LiveDimensionKind.LENGTH_MM,
            value = 48f,
            lockConstraint = true,
        )
        assertEquals(48f, CadUnits.toMm(editedRect.width), 0.1f)
        assertTrue(editedRect.sketchConstraints.any { it.kind == SketchConstraintKind.FIXED_LENGTH && abs(it.targetMm - 48f) < 0.1f })

        val circle = CadObjectDescriptor(
            objId = "c_edit",
            name = "Hole",
            kind = CadKind.SKETCH_CIRCLE,
            radius = CadUnits.fromMm(2f),
        )
        val editedCircle = SketchProEngine.applyLiveDimensionEdit(
            obj = circle,
            edgeIndex = 0,
            kind = LiveDimensionKind.DIAMETER_MM,
            value = 8.4f,
            lockConstraint = true,
        )
        assertEquals(4.2f, CadUnits.toMm(editedCircle.radius), 0.05f)

        // Right-angled triangle rotated at corner 0 to 45 degrees
        val tri = CadObjectDescriptor(
            objId = "tri",
            name = "Gusset",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPoints = listOf(0f, 0f, 2f, 0f, 0f, 2f),
        )
        val rotated = SketchProEngine.applyCornerAngleEdit(tri, cornerIndex = 0, targetDeg = 45f)
        val pts = SketchProEngine.extractLocalPoints2D(rotated)
        val measured = SketchProEngine.interiorAngleDeg(pts[2], pts[0], pts[1])
        assertNotNull(measured)
        assertEquals(45f, measured!!, 1.5f)
    }

    @Test
    fun auto_constrain_hv_locks_near_axis_segments_and_skips_diagonals() {
        val poly = CadObjectDescriptor(
            objId = "p_hv",
            name = "Slanted",
            kind = CadKind.SKETCH_POLYLINE,
            // Edge 0 almost horizontal (~2.8 deg), Edge 1 vertical, Edge 2 diagonal (~45 deg)
            sketchPoints = listOf(0f, 0f, 2f, 0.1f, 2f, 2f),
        )
        val (constrained, added) = SketchProEngine.autoConstrainHV(poly)
        assertEquals(2, added)
        assertTrue(constrained.sketchConstraints.any { it.kind == SketchConstraintKind.HORIZONTAL && it.edgeA == 0 })
        assertTrue(constrained.sketchConstraints.any { it.kind == SketchConstraintKind.VERTICAL && it.edgeA == 1 })
        val status = SketchProEngine.inspectConstraintStatus(constrained)
        assertEquals(2, status.totalConstraints)
        assertTrue(status.isClosedManifoldReady)
    }

    @Test
    fun pill_overlap_resolver_separates_colliding_screen_anchors() {
        val resolved = SketchProEngine.resolvePillOverlap(
            anchors = listOf(
                "a" to (180f to 200f),
                "b" to (185f to 210f),
            ),
            minSepY = 60f,
            minSepX = 100f,
        )
        val dy = abs(resolved["a"]!!.second - resolved["b"]!!.second)
        assertTrue("Overlapping pills should separate vertically, got dy=$dy", dy >= 58f)
    }

    @Test
    fun floating_dimension_pills_and_quick_edit_dialog_apply_mm_values() {
        val rect = CadObjectDescriptor(
            objId = "r_ui",
            name = "Plate",
            kind = CadKind.SKETCH_RECT,
            sketchPlane = SketchPlane.XZ,
            width = CadUnits.fromMm(40f),
            depth = CadUnits.fromMm(25f),
        )
        val pills = SketchProEngine.buildLiveDimensionPills(rect, mesh = null)
        assertEquals(2, pills.size)

        var tappedPill by mutableStateOf<LiveDimensionPill?>(null)
        var appliedResult: Pair<Float, Boolean>? = null

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp).height(640.dp)) {
                    FloatingDimensionPillsOverlay(
                        pills = pills,
                        camera = CadCamera(yawDeg = 0f, pitchDeg = 89f, distance = 14f, orthographic = true),
                        viewportWidthPx = 360f,
                        viewportHeightPx = 640f,
                        selectedEdgeIndex = 0,
                        onTapPill = { tappedPill = it },
                    )
                    tappedPill?.let { active ->
                        DimensionQuickEditDialog(
                            pill = active,
                            onDismiss = { tappedPill = null },
                            onApply = { v, locked -> appliedResult = v to locked },
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("live_dim_pill_length_mm_0").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dim_edit_plus").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("dim_edit_apply_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        val result = appliedResult
        assertNotNull(result)
        assertEquals(40.5f, result!!.first, 0.05f)
        assertTrue(result.second)
    }

    @Test
    fun sketch_context_strip_exposes_offset_autohv_and_iso_hole_chips() {
        var offsetOpened = false
        var holeOpened = false
        var autoHvClicked = false

        val sketch = CadObjectDescriptor(
            objId = "sk_1",
            name = "Mount",
            kind = CadKind.SKETCH_RECT,
            width = CadUnits.fromMm(50f),
            depth = CadUnits.fromMm(30f),
        )

        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                FrostContextStrip(
                    uiState = CadEditorUiState(
                        isLoading = false,
                        objects = listOf(sketch),
                        selectedIds = listOf(sketch.objId),
                        activeTool = CadTool.SELECT,
                    ),
                    isParamsOpen = false,
                    onSelectTool = {},
                    onToggleToolParams = {},
                    onTriggerBoolean = {},
                    onOpenMods = {},
                    onToggleIsolate = {},
                    onDropToFloor = {},
                    onLoft = {},
                    onOpenSketchOffset = { offsetOpened = true },
                    onAutoConstrainHV = { autoHvClicked = true },
                    onOpenIsoHole = { holeOpened = true },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ctx_sketch_offset").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("ctx_sketch_autohv").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("ctx_sketch_hole").assertIsDisplayed().performClick()
        assertTrue(offsetOpened && autoHvClicked && holeOpened)
    }

    @Test
    fun offset_dialog_applies_3d_print_wall_preset_and_keeps_original_loop() {
        var appliedOffset: Pair<Float, Boolean>? = null
        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                SketchOffsetDialog(
                    onDismiss = {},
                    onApplyOffset = { mm, keep -> appliedOffset = mm to keep },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("offset_preset_-1.6").performClick()
        composeTestRule.onNodeWithTag("offset_apply_button").performClick()
        assertEquals(-1.6f to true, appliedOffset)
    }

    @Test
    fun iso_hole_picker_selects_exact_m3_clearance_diameter() {
        var chosenHole: IsoHolePreset? = null
        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                IsoHolePickerDialog(
                    onDismiss = {},
                    onSelectPreset = { chosenHole = it },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Ø3.2mm").assertIsDisplayed()
        composeTestRule.onNodeWithTag("iso_hole_m3").performClick()
        assertEquals(IsoHolePreset.M3, chosenHole)
    }
}
