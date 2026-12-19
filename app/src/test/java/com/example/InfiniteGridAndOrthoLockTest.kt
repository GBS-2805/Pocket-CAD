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
import com.example.cad.CameraPreset
import com.example.cad.InfiniteGridMath
import com.example.cad.Vec3
import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import com.example.ui.AddDeckContent
import com.example.ui.FrostContextStrip
import com.example.ui.FrostOrientationCorner
import com.example.ui.theme.FormiaTheme
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InfiniteGridAndOrthoLockTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun infinite_grid_follows_panned_camera_without_clamping_to_origin() {
        val farCamera = CadCamera(
            yawDeg = 35f,
            pitchDeg = 30f,
            distance = 12f,
            target = Vec3(120f, 0f, -90f),
            orthographic = false,
        )
        val spec = InfiniteGridMath.computeBounds(
            camera = farCamera,
            viewW = 1080f,
            viewH = 2400f,
            frame = SketchPlaneFrame.fromSketchPlane(SketchPlane.XZ),
        )
        // Center must track the panned target (world-anchored near 120, -90) rather than staying at 0
        assertTrue("centerU should follow camera target x=120, got ${spec.centerU}", abs(spec.centerU - 120f) <= spec.majorStepUnits)
        assertTrue("centerV should follow camera target z=-90, got ${spec.centerV}", abs(spec.centerV - (-90f)) <= spec.majorStepUnits)
        assertFalse("origin should not be inside grid bounds when panned far away", spec.originInBounds)
        assertTrue("min/max line count must stay bounded", (spec.maxUIdx - spec.minUIdx) <= 60)
    }

    @Test
    fun infinite_grid_scales_spacing_adaptively_with_zoom_and_fades_smoothly() {
        val closeSpec = InfiniteGridMath.computeBounds(
            camera = CadCamera(distance = 2.5f, orthographic = true),
            viewW = 1080f,
            viewH = 2400f,
            explicitSnapMm = 1f,
        )
        val farSpec = InfiniteGridMath.computeBounds(
            camera = CadCamera(distance = 120f, orthographic = true),
            viewW = 1080f,
            viewH = 2400f,
            explicitSnapMm = 1f,
        )
        assertTrue(
            "Zoomed-out grid step (${farSpec.minorStepUnits}) must exceed zoomed-in step (${closeSpec.minorStepUnits})",
            farSpec.minorStepUnits > closeSpec.minorStepUnits,
        )
        assertEquals(1f, closeSpec.fadeAlpha(closeSpec.centerU, closeSpec.centerV), 0.001f)
        val midFade = closeSpec.fadeAlpha(
            closeSpec.centerU + (closeSpec.fadeStartUnits + closeSpec.halfExtentUnits) * 0.5f,
            closeSpec.centerV,
        )
        assertTrue("Mid fade should be strictly between 0 and 1, got $midFade", midFade in 0.05f..0.95f)
        assertEquals(
            0f,
            closeSpec.fadeAlpha(closeSpec.centerU + closeSpec.halfExtentUnits * 1.1f, closeSpec.centerV),
            0.001f,
        )
    }

    @Test
    fun snap_preset_cycle_steps_through_all_increments_and_free() {
        val seq = mutableListOf<String>()
        var snap = true
        var mm = 1f
        seq.add(InfiniteGridMath.formatSnapLabel(snap, mm))
        repeat(5) {
            val next = InfiniteGridMath.nextSnapPreset(snap, mm)
            snap = next.first
            mm = next.second
            seq.add(InfiniteGridMath.formatSnapLabel(snap, mm))
        }
        assertEquals(listOf("1mm", "2.5mm", "5mm", "10mm", "Free", "1mm"), seq)
        assertEquals(CameraPreset.TOP, InfiniteGridMath.orthoPresetForPlane(SketchPlane.XZ))
        assertEquals(CameraPreset.FRONT, InfiniteGridMath.orthoPresetForPlane(SketchPlane.XY))
        assertEquals(CameraPreset.RIGHT, InfiniteGridMath.orthoPresetForPlane(SketchPlane.YZ))
    }

    @Test
    fun add_deck_shows_infinite_grid_toggle_ortho_lock_and_free_snap_chips() {
        var uiState by mutableStateOf(
            CadEditorUiState(
                isLoading = false,
                activeTool = CadTool.SKETCH_RECT,
                gridSnap = true,
                moveSnapMm = 2.5f,
                showInfiniteGrid = true,
                orthoViewLocked = false,
            ),
        )
        var alignedCalls = 0
        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                Box(modifier = Modifier.width(360.dp).height(250.dp)) {
                    AddDeckContent(
                        uiState = uiState,
                        onSpawnPrimitive = {},
                        onSelectTool = { uiState = uiState.copy(activeTool = it) },
                        onSelectSketchPlane = { uiState = uiState.copy(sketchPlane = it) },
                        onAlignSketchView = {
                            alignedCalls++
                            uiState = uiState.copy(orthoViewLocked = true, camera = uiState.camera.copy(orthographic = true))
                        },
                        onClearFacePlane = {},
                        onSelectMoveSnap = { uiState = uiState.copy(gridSnap = true, moveSnapMm = it) },
                        onFinishSketch = {},
                        onClearSketch = {},
                        onCreateTextSketch = { _, _ -> },
                        onToggleInfiniteGrid = { uiState = uiState.copy(showInfiniteGrid = !uiState.showInfiniteGrid) },
                        onToggleOrthoViewLock = { uiState = uiState.copy(orthoViewLocked = !uiState.orthoViewLocked) },
                        onToggleGridSnap = { uiState = uiState.copy(gridSnap = !uiState.gridSnap) },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("infinite_grid_toggle_chip").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertFalse(uiState.showInfiniteGrid)
        composeTestRule.onNodeWithText("NO GRD").assertIsDisplayed()

        composeTestRule.onNodeWithTag("sketch_align_2d_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, alignedCalls)
        assertTrue(uiState.orthoViewLocked)
        composeTestRule.onNodeWithText("LOCK").assertIsDisplayed()

        composeTestRule.onNodeWithTag("sketch_snap_free").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertFalse(uiState.gridSnap)

        composeTestRule.onNodeWithTag("sketch_snap_10mm").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(uiState.gridSnap)
        assertEquals(10f, uiState.moveSnapMm, 0.001f)
    }

    @Test
    fun context_strip_and_cube_expose_one_thumb_ortho_lock_grid_and_snap_controls() {
        var uiState by mutableStateOf(
            CadEditorUiState(
                isLoading = false,
                activeTool = CadTool.SELECT,
                orthoViewLocked = true,
                showInfiniteGrid = true,
                gridSnap = true,
                moveSnapMm = 5f,
            ),
        )
        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                FrostContextStrip(
                    uiState = uiState,
                    isParamsOpen = false,
                    onSelectTool = {},
                    onToggleToolParams = {},
                    onTriggerBoolean = {},
                    onOpenMods = {},
                    onToggleIsolate = {},
                    onDropToFloor = {},
                    onLoft = {},
                    onToggleInfiniteGrid = { uiState = uiState.copy(showInfiniteGrid = !uiState.showInfiniteGrid) },
                    onToggleOrthoViewLock = { uiState = uiState.copy(orthoViewLocked = !uiState.orthoViewLocked) },
                    onCycleSnapPreset = {
                        val (s, m) = InfiniteGridMath.nextSnapPreset(uiState.gridSnap, uiState.moveSnapMm)
                        uiState = uiState.copy(gridSnap = s, moveSnapMm = m)
                    },
                )
            }
        }
        composeTestRule.waitForIdle()

        // Even in SELECT mode with nothing selected, active orthoViewLocked surfaces the thumb-zone unlock pill
        composeTestRule.onNodeWithTag("context_ortho_lock_chip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("context_grid_toggle_chip").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertFalse(uiState.showInfiniteGrid)

        composeTestRule.onNodeWithTag("context_snap_cycle_chip").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(10f, uiState.moveSnapMm, 0.001f)

        composeTestRule.onNodeWithTag("context_ortho_lock_chip").performClick()
        composeTestRule.waitForIdle()
        assertFalse(uiState.orthoViewLocked)
    }

    @Test
    fun orientation_cube_displays_2d_label_when_ortho_locked() {
        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                FrostOrientationCorner(
                    isDarkStudio = true,
                    gridSnap = true,
                    moveSnapMm = 2.5f,
                    sectionEnabled = false,
                    isWideScreen = false,
                    isStyleOpen = false,
                    onCycleCamera = {},
                    onToggleSnap = {},
                    onToggleStyle = {},
                    onToggleSection = {},
                    onFrameSelection = {},
                    orthoViewLocked = true,
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("2D").assertIsDisplayed()
        composeTestRule.onNodeWithText("2.5mm").assertIsDisplayed()
    }
}
