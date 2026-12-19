package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.cad.MeshBuilder
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.ui.ActiveFrostPopover
import com.example.ui.FrostBottomPillPanel
import com.example.ui.FrostContextStrip
import com.example.ui.FrostOverflowPopover
import com.example.ui.FrostThumbUtilityStrip
import com.example.ui.theme.FormiaTheme
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadTool
import com.example.viewmodel.CameraNavMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OneFingerPhoneLayoutTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun thumb_utility_strip_cycles_camera_mode_and_fires_all_one_finger_actions() {
        var undoClicks = 0
        var redoClicks = 0
        var addClicks = 0
        var multiClicks = 0
        var navMode by mutableStateOf(CameraNavMode.ORBIT)
        var multiOn by mutableStateOf(false)

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                FrostThumbUtilityStrip(
                    canUndo = true,
                    canRedo = false,
                    cameraNavMode = navMode,
                    multiSelectMode = multiOn,
                    isAddOpen = false,
                    onUndo = { undoClicks++ },
                    onRedo = { redoClicks++ },
                    onCycleCameraNavMode = {
                        val all = CameraNavMode.entries
                        navMode = all[(navMode.ordinal + 1) % all.size]
                    },
                    onToggleAdd = { addClicks++ },
                    onToggleMultiSelect = { multiOn = !multiOn },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("frost_thumb_utility_strip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("thumb_undo_button").assertIsEnabled().performClick()
        composeTestRule.onNodeWithTag("thumb_redo_button").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("thumb_add_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("thumb_multiselect_button").assertIsDisplayed().performClick()

        // Cycle ORBIT -> PAN -> ZOOM -> ORBIT
        composeTestRule.onNodeWithText("Orbit").assertIsDisplayed()
        composeTestRule.onNodeWithTag("thumb_camera_mode_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(CameraNavMode.PAN, navMode)
        composeTestRule.onNodeWithText("Pan").assertIsDisplayed()

        composeTestRule.onNodeWithTag("thumb_camera_mode_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(CameraNavMode.ZOOM, navMode)
        composeTestRule.onNodeWithText("Zoom").assertIsDisplayed()

        composeTestRule.onNodeWithTag("thumb_camera_mode_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(CameraNavMode.ORBIT, navMode)

        assertEquals(1, undoClicks)
        assertEquals(0, redoClicks)
        assertEquals(1, addClicks)
        assertTrue(multiOn)
        assertEquals(0, multiClicks) // multiOn toggled directly
    }

    @Test
    fun overflow_popover_shows_handedness_toggle_and_switches_thumb_side() {
        var leftHanded by mutableStateOf(false)
        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                FrostOverflowPopover(
                    isDarkStudio = false,
                    canUndo = true,
                    canRedo = false,
                    isIsolated = false,
                    hasSelection = true,
                    onToggleTheme = {},
                    onUndo = {},
                    onRedo = {},
                    onSaveNow = {},
                    onToggleIsolate = {},
                    onDuplicate = {},
                    onDropToFloor = {},
                    onImportMesh = {},
                    onOpenScenes = {},
                    onOpenCloud = {},
                    onOpenGuide = {},
                    leftHandedPhone = leftHanded,
                    onToggleHandedness = { leftHanded = !leftHanded },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("menu_handedness_chip").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(leftHanded)
        composeTestRule.onNodeWithText("L-HAND").assertIsDisplayed()
    }

    @Test
    fun phone_360dp_thumb_stack_renders_context_utility_and_bottom_pill_together() {
        val box = CadObjectDescriptor(objId = "b1", name = "Block", kind = CadKind.BOX, width = 2f, height = 2f, depth = 2f)
        val mesh = MeshBuilder.buildMesh(box)
        val state = CadEditorUiState(
            isLoading = false,
            objects = listOf(box),
            meshes = mapOf(box.objId to mesh),
            selectedIds = listOf(box.objId),
            activeTool = CadTool.SELECT,
            cameraNavMode = CameraNavMode.PAN,
        )

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.width(360.dp),
                ) {
                    FrostContextStrip(
                        uiState = state,
                        isParamsOpen = false,
                        onSelectTool = {},
                        onToggleToolParams = {},
                        onTriggerBoolean = {},
                        onOpenMods = {},
                        onToggleIsolate = {},
                        onDropToFloor = {},
                        onLoft = {},
                    )
                    FrostThumbUtilityStrip(
                        canUndo = true,
                        canRedo = true,
                        cameraNavMode = state.cameraNavMode,
                        multiSelectMode = false,
                        isAddOpen = false,
                        onUndo = {},
                        onRedo = {},
                        onCycleCameraNavMode = {},
                        onToggleAdd = {},
                        onToggleMultiSelect = {},
                    )
                    FrostBottomPillPanel(
                        uiState = state,
                        isWideScreen = false,
                        isPhoneExpanded = false,
                        activePopover = ActiveFrostPopover.NONE,
                        onSetPhoneExpanded = {},
                        onSelectTool = {},
                        onOpenPopover = {},
                        onToggleSection = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("frost_context_strip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("frost_thumb_utility_strip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("frost_bottom_pill_panel").assertIsDisplayed()
        composeTestRule.onNodeWithText("Fillet").assertIsDisplayed()
        composeTestRule.onNodeWithText("Chamfer").assertIsDisplayed()
    }
}
