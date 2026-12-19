package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.cad.ExportFormat
import com.example.cad.KernelMeshDiagnostics
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.FeatureOpKind
import com.example.data.ParametricFeatureSpec
import com.example.data.SharedPrefsStudioThemePreferences
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BorderStyle
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.JoinFull
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.ui.test.performTextInput
import com.example.ui.ActiveFrostPopover
import com.example.ui.ExportDeckSection
import com.example.ui.FrostBottomPillPanel
import com.example.ui.FrostCommandEntry
import com.example.ui.FrostCommandPalette
import com.example.ui.FrostContextStrip
import com.example.ui.FrostOverflowPopover
import com.example.ui.FrostTopCapsule
import com.example.ui.ModifiersDeckContent
import androidx.compose.ui.graphics.luminance
import com.example.ui.ModifierFocus
import com.example.ui.OutlinerDeckContent
import com.example.ui.WorkbenchTopBar
import com.example.ui.theme.DarkOpticalPalette
import com.example.ui.theme.FormiaTheme
import com.example.ui.theme.LightFrostPalette
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadTool
import com.example.viewmodel.CloudSyncStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ViewportUiRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun sharedPrefsStudioThemePreferences_persistsDarkStudioAcrossInstances() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("formia_studio_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val prefsA = SharedPrefsStudioThemePreferences(context)
        assertFalse(prefsA.isDarkStudio())

        prefsA.setDarkStudio(true)
        assertTrue(prefsA.isDarkStudio())

        val prefsB = SharedPrefsStudioThemePreferences(context)
        assertTrue(prefsB.isDarkStudio())

        prefsB.setDarkStudio(false)
        assertFalse(SharedPrefsStudioThemePreferences(context).isDarkStudio())
    }

    @Test
    fun workbenchTopBar_compactPhoneRendersAllActionsAndTogglesTheme() {
        var darkState by mutableStateOf(false)
        var toggleCount = 0

        composeTestRule.setContent {
            FormiaTheme(darkTheme = darkState) {
                Box(modifier = Modifier.width(360.dp)) {
                    WorkbenchTopBar(
                        projectName = "Bracket Rev2",
                        canUndo = true,
                        canRedo = false,
                        syncStatus = CloudSyncStatus.LOCAL_SAVED,
                        isDarkStudio = darkState,
                        onToggleDarkStudio = {
                            toggleCount++
                            darkState = !darkState
                        },
                        onRenameClick = {},
                        onOpenScenesTab = {},
                        onUndo = {},
                        onRedo = {},
                        onSaveNow = {},
                        onOpenGuide = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("scene_title_pill").assertIsDisplayed()
        composeTestRule.onNodeWithTag("cloud_sync_status_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("studio_theme_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("undo_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("redo_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_now_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("onboarding_help_button").assertIsDisplayed()

        composeTestRule.onNodeWithTag("studio_theme_toggle").performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, toggleCount)
        assertTrue(darkState)
    }

    @Test
    fun modifiersDeck_showsMultiStepFeatureStackAndDispatchesMoveDown() {
        val base = CadObjectDescriptor(objId = "b", name = "Base", kind = CadKind.BOX)
        val step1 = base.copy(
            objId = "s1",
            parametricSpec = ParametricFeatureSpec(
                featureId = "f_shell",
                opKind = FeatureOpKind.SHELL,
                paramA = 2.0f,
                sourceOperands = listOf(base),
            ),
        )
        val top = step1.copy(
            objId = "s2",
            name = "Shelled Mirror",
            parametricSpec = ParametricFeatureSpec(
                featureId = "f_mirror",
                opKind = FeatureOpKind.MIRROR,
                axis = "YZ",
                paramB = 1f,
                sourceOperands = listOf(step1),
            ),
        )

        var movedFeatureId: String? = null
        var movedUp: Boolean? = null

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp).height(240.dp)) {
                    ModifiersDeckContent(
                        selected = top,
                        selectedSolidCount = 1,
                        onMirror = { _, _, _ -> },
                        onLinearPattern = { _, _, _ -> },
                        onCircularPattern = { _, _, _ -> },
                        onHollowShell = {},
                        onPlanarSplit = { _, _ -> },
                        onSmoothRefine = { _, _ -> },
                        onConvexHull = {},
                        onRecomputeParametric = { _, _ -> },
                        onToggleSuppressed = {},
                        onUnpackOperands = {},
                        onMoveFeatureStep = { _, featureId, up ->
                            movedFeatureId = featureId
                            movedUp = up
                        },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tab_feature_tree")
            .assertIsDisplayed()
            .assertTextContains("FEATURE STACK (2)")
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("feature_stack_pager").assertIsDisplayed()
        composeTestRule.onNodeWithText("STEP 2: MIRROR").assertIsDisplayed()
        composeTestRule.onNodeWithTag("feature_move_down_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertEquals("f_mirror", movedFeatureId)
        assertEquals(false, movedUp)
    }

    @Test
    fun exportDeck_showsImportButtonAndTriggersCallback() {
        var importClicked = false
        val diag = KernelMeshDiagnostics(
            triangleCount = 12,
            volumeMm3 = 24000f,
            surfaceAreaMm2 = 5200f,
            isWatertight = true,
            boundsMinMm = Vec3(-10f, 0f, -20f),
            boundsMaxMm = Vec3(10f, 30f, 20f),
        )

        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                Box(modifier = Modifier.width(360.dp).height(230.dp)) {
                    ExportDeckSection(
                        projectName = "Bracket",
                        triangleCount = 12,
                        diagnostics = diag,
                        onSaveToDevice = { _: ExportFormat -> },
                        onShareFile = { _: ExportFormat -> },
                        onImportMesh = { importClicked = true },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("import_mesh_button")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        assertTrue(importClicked)
    }

    @Test
    fun outlinerDeck_rendersObjectRowWithAccessibleControls() {
        val objects = listOf(
            CadObjectDescriptor(objId = "o1", name = "Main Housing", kind = CadKind.BOX),
        )

        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                Box(modifier = Modifier.width(360.dp).height(240.dp)) {
                    OutlinerDeckContent(
                        objects = objects,
                        selectedIds = listOf("o1"),
                        multiSelectMode = false,
                        onToggleMultiSelect = {},
                        onSelectObject = { _, _ -> },
                        onToggleVisibility = {},
                        onToggleLock = {},
                        onRenameObject = { _, _ -> },
                        onDuplicateSelected = {},
                        onDeleteObject = {},
                        onColorChange = { _, _ -> },
                        onCreateGroup = {},
                        onSpawnLight = {},
                        onToggleGroupExpanded = {},
                        onMoveToGroup = { _, _ -> },
                        onLightIntensityChange = { _, _ -> },
                        onBeginLightSliderEdit = {},
                        onCommitLightSliderEdit = {},
                        rowsPerPage = 2,
                        showInlineRename = false,
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("scene_outliner_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("outliner_visibility_o1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("outliner_more_o1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("outliner_rename_o1").assertDoesNotExist()
    }

    @Test
    fun frostTopCapsule_compactPhoneRendersAllControlsInDarkFrostMode() {
        var exportClicked = false
        var menuClicked = false

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(290.dp)) {
                    FrostTopCapsule(
                        projectName = "Bracket Assembly",
                        syncStatus = CloudSyncStatus.LOCAL_SAVED,
                        isBusy = false,
                        isMenuOpen = false,
                        isExportOpen = false,
                        onOpenScenes = {},
                        onRenameClick = {},
                        onToggleExport = { exportClicked = true },
                        onToggleMenu = { menuClicked = true },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("frost_top_capsule").assertIsDisplayed()
        composeTestRule.onNodeWithTag("top_scenes_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scene_title_pill").assertIsDisplayed()
        composeTestRule.onNodeWithTag("cloud_sync_status_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("top_export_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("top_menu_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertTrue(exportClicked)
        assertTrue(menuClicked)
    }

    @Test
    fun frostBottomPillPanel_phoneTogglesBetweenCollapsedAndExpandedDrawer() {
        var expanded by mutableStateOf(false)
        val state = CadEditorUiState(
            objects = listOf(CadObjectDescriptor(objId = "b1", name = "Block", kind = CadKind.BOX)),
            selectedIds = listOf("b1"),
            activeTool = CadTool.SELECT,
        )

        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                Box(modifier = Modifier.width(360.dp)) {
                    FrostBottomPillPanel(
                        uiState = state,
                        isWideScreen = false,
                        isPhoneExpanded = expanded,
                        activePopover = ActiveFrostPopover.NONE,
                        onSetPhoneExpanded = { expanded = it },
                        onSelectTool = {},
                        onOpenPopover = {},
                        onToggleSection = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("frost_bottom_pill_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_select").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pill_search_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pill_mirror_button").assertDoesNotExist()

        composeTestRule.onNodeWithTag("bottom_drawer_handle").performClick()
        composeTestRule.waitForIdle()

        assertTrue(expanded)
        composeTestRule.onNodeWithTag("drawer_search_trigger").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pill_mirror_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pill_section_button").assertIsDisplayed()
    }

    @Test
    fun frostBottomPillPanel_tabletShowsAlwaysVisibleTwoRowPill() {
        val state = CadEditorUiState(activeTool = CadTool.ROTATE)

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(840.dp)) {
                    FrostBottomPillPanel(
                        uiState = state,
                        isWideScreen = true,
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

        composeTestRule.onNodeWithTag("tool_rotate").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pill_stack_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pill_search_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_drawer_handle").assertDoesNotExist()
    }

    @Test
    fun frostCommandPalette_filtersCommandsBySearchQuery() {
        var ranShell = false
        val commands = listOf(
            FrostCommandEntry("extrude", "Extrude Sketch", "E", Icons.Rounded.Height, "push pull") {},
            FrostCommandEntry("fillet", "Fillet Edges", "R", Icons.Rounded.RoundedCorner, "round bevel") {},
            FrostCommandEntry("boolean", "Boolean Union", "U", Icons.Rounded.JoinFull, "combine") {},
            FrostCommandEntry("shell", "Hollow Shell", "S", Icons.Rounded.BorderStyle, "wall thin") { ranShell = true },
        )

        composeTestRule.setContent {
            FormiaTheme(darkTheme = false) {
                Box(modifier = Modifier.width(360.dp)) {
                    FrostCommandPalette(
                        commands = commands,
                        onQuickBoolean = {},
                        onQuickOpenModifier = {},
                        onDismiss = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("command_row_extrude").assertIsDisplayed()
        composeTestRule.onNodeWithTag("command_search_input").performTextInput("shell")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("command_row_shell").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("command_row_extrude").assertDoesNotExist()
        assertTrue(ranShell)
    }

    @Test
    fun frostContextStrip_showsMultiSolidBooleansAndExitIsolate() {
        val b1 = CadObjectDescriptor(objId = "b1", name = "A", kind = CadKind.BOX)
        val b2 = CadObjectDescriptor(objId = "b2", name = "B", kind = CadKind.BOX)
        var uiState by mutableStateOf(
            CadEditorUiState(
                objects = listOf(b1, b2),
                meshes = mapOf("b1" to MeshBuilder.buildMesh(b1), "b2" to MeshBuilder.buildMesh(b2)),
                selectedIds = listOf("b1", "b2"),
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
                    onToggleIsolate = { uiState = uiState.copy(isIsolated = !uiState.isIsolated) },
                    onDropToFloor = {},
                    onLoft = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ctx_union").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ctx_sub").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ctx_int").assertIsDisplayed()

        uiState = uiState.copy(selectedIds = listOf("b1"), isIsolated = true)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("context_isolate_chip")
            .assertIsDisplayed()
            .assertTextContains("Exit Isolate")
            .performClick()
        composeTestRule.waitForIdle()

        assertFalse(uiState.isIsolated)
    }

    @Test
    fun frostOverflowPopover_triggersThemeIsolateAndDropFloor() {
        var darkToggled = false
        var isolateToggled = false
        var dropFloorClicked = false

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(320.dp)) {
                    FrostOverflowPopover(
                        isDarkStudio = true,
                        canUndo = true,
                        canRedo = false,
                        isIsolated = false,
                        hasSelection = true,
                        onToggleTheme = { darkToggled = true },
                        onUndo = {},
                        onRedo = {},
                        onSaveNow = {},
                        onToggleIsolate = { isolateToggled = true },
                        onDuplicate = {},
                        onDropToFloor = { dropFloorClicked = true },
                        onImportMesh = {},
                        onOpenScenes = {},
                        onOpenCloud = {},
                        onOpenGuide = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("studio_theme_toggle").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("menu_isolate_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("menu_drop_floor_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertTrue(darkToggled)
        assertTrue(isolateToggled)
        assertTrue(dropFloorClicked)
    }

    @Test
    fun darkOpticalPalette_usesSmokedBlackGlassAndLightInkWhileLightFrostStaysLight() {
        assertTrue("Dark glassShell must be dark smoked glass", DarkOpticalPalette.glassShell.luminance() < 0.1f)
        assertTrue("Dark glassCard must be dark smoked glass", DarkOpticalPalette.glassCard.luminance() < 0.15f)
        assertTrue("Dark inkPrimary must be bright ice-white", DarkOpticalPalette.inkPrimary.luminance() > 0.8f)

        assertTrue("Light glassShell must stay milky light frost", LightFrostPalette.glassShell.luminance() > 0.7f)
        assertTrue("Light inkPrimary must stay dark charcoal", LightFrostPalette.inkPrimary.luminance() < 0.1f)
    }

    @Test
    fun frostBottomPillPanel_hybridCategoriesSwitchAndDispatchRealActions() {
        var expanded by mutableStateOf(true)
        var spawnedKind: CadKind? = null
        var focusedMod: ModifierFocus? = null
        var sectionToggled = false
        val state = CadEditorUiState(
            objects = listOf(CadObjectDescriptor(objId = "b1", name = "Block", kind = CadKind.BOX)),
            selectedIds = listOf("b1"),
            activeTool = CadTool.SELECT,
        )

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp)) {
                    FrostBottomPillPanel(
                        uiState = state,
                        isWideScreen = false,
                        isPhoneExpanded = expanded,
                        activePopover = ActiveFrostPopover.NONE,
                        onSetPhoneExpanded = { expanded = it },
                        onSelectTool = {},
                        onOpenPopover = {},
                        onToggleSection = { sectionToggled = true },
                        onSpawnPrimitive = { spawnedKind = it },
                        onOpenModifier = { focusedMod = it },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pill_cat_form").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cat_add_box").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(CadKind.BOX, spawnedKind)

        expanded = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pill_cat_mod").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cat_mod_mirror").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(ModifierFocus.MIRROR, focusedMod)

        expanded = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pill_cat_view").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cat_view_section").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(sectionToggled)
    }

    @Test
    fun modifiersDeck_initialModifierFocusOpensMirrorDirectly() {
        val box = CadObjectDescriptor(objId = "b1", name = "Housing", kind = CadKind.BOX)
        var mirrorCalled = false

        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp).height(260.dp)) {
                    ModifiersDeckContent(
                        selected = box,
                        selectedSolidCount = 1,
                        onMirror = { _, _, _ -> mirrorCalled = true },
                        onLinearPattern = { _, _, _ -> },
                        onCircularPattern = { _, _, _ -> },
                        onHollowShell = {},
                        onPlanarSplit = { _, _ -> },
                        onSmoothRefine = { _, _ -> },
                        onConvexHull = {},
                        onRecomputeParametric = { _, _ -> },
                        onToggleSuppressed = {},
                        onUnpackOperands = {},
                        initialTab = 0,
                        initialModifier = ModifierFocus.MIRROR,
                        focusNonce = 1,
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("apply_mirror_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(mirrorCalled)
    }

    @Test
    fun frostCommandPalette_quickMirrorDispatchesMirrorFocus() {
        var modTarget: ModifierFocus? = null
        composeTestRule.setContent {
            FormiaTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp)) {
                    FrostCommandPalette(
                        commands = emptyList(),
                        onQuickBoolean = {},
                        onQuickOpenModifier = { modTarget = it },
                        onDismiss = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("cmd_quick_mirror").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(ModifierFocus.MIRROR, modTarget)
    }
}
