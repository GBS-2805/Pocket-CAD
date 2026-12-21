package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cad.CadKernelMath
import com.example.cad.ExportFormat
import com.example.cad.MeshBuilder
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.LocalCadProjectStore
import com.example.data.LocalDraftStore
import com.example.data.OnboardingPreferences
import com.example.ui.CadViewportScreen
import com.example.ui.theme.FormiaTheme
import com.example.viewmodel.CadEditorViewModel
import com.example.viewmodel.CloudSyncStatus
import com.example.viewmodel.ProjectsViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Full on-device app flow: opens the real editor screen, runs a Boolean kernel operation
 * from the visible editor UI, saves through the overflow menu, reloads through a fresh
 * ViewModel/store instance, and verifies the export bytes used by the Export deck.
 */
@RunWith(AndroidJUnit4::class)
class AppFlowManifoldInstrumentedTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val seenOnboarding = object : OnboardingPreferences {
        override fun hasSeenOnboarding(): Boolean = true
        override fun markOnboardingSeen() = Unit
    }

    private fun markOnboardingSeen(context: Context) {
        context.getSharedPreferences("formia_studio_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("has_seen_viewport_onboarding", true)
            .commit()
    }

    private fun enterEditorFromStarterIfNeeded() {
        composeRule.waitUntil(60_000) {
            composeRule.onAllNodesWithTag("frost_top_capsule").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("starter_choice_screen").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithTag("starter_choice_screen").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("starter_choice_blank").performClick()
        }
        composeRule.waitUntil(60_000) {
            composeRule.onAllNodesWithTag("frost_top_capsule").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun createEditor(
        repository: LocalCadProjectStore,
        draftStore: LocalDraftStore,
        projectId: String,
    ): Pair<ViewModelStore, CadEditorViewModel> {
        val viewModelStore = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                CadEditorViewModel(
                    repository = repository,
                    currentUserId = LocalCadProjectStore.LOCAL_USER_ID,
                    projectId = projectId,
                    localDraftStore = draftStore,
                    onboardingPreferences = seenOnboarding,
                ) as T
        }
        val viewModel = ViewModelProvider(viewModelStore, factory)[CadEditorViewModel::class.java]
        return viewModelStore to viewModel
    }

    @Test(timeout = 180_000)
    fun editor_boolean_save_reload_export_flow() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val draftsDir = File(context.cacheDir, "flow-test-${UUID.randomUUID()}").apply { mkdirs() }
        val userId = LocalCadProjectStore.LOCAL_USER_ID
        val draftStore = LocalDraftStore(draftsDir)
        val repository = LocalCadProjectStore(draftStore)
        val boxA = CadObjectDescriptor(
            objId = "flow_a",
            name = "Flow Box A",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
        )
        val boxB = CadObjectDescriptor(
            objId = "flow_b",
            name = "Flow Box B",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
            posX = 1f,
            posY = 1f,
            posZ = 1f,
        )
        val projectId = runBlocking {
            repository.createProject(
                userId = userId,
                name = "Flow Test",
                objects = listOf(boxA, boxB),
            ).getOrThrow()
        }

        var editorStore: ViewModelStore? = null
        var scenario: ActivityScenario<AppFlowTestHostActivity>? = null
        try {
            val (viewModelStore, viewModel) = createEditor(repository, draftStore, projectId)
            editorStore = viewModelStore
            viewModel.attachContextForKernel(context)
            ManifoldAndroidTestSupport.waitForCondition(30_000, "editor load") {
                val state = viewModel.uiState.value
                !state.isLoading && state.objects.size == 2
            }

            val projectsViewModel = ProjectsViewModel(repository, userId, draftStore)
            AppFlowTestHostActivity.hostContent = {
                FormiaTheme {
                    CadViewportScreen(
                        viewModel = viewModel,
                        projectsViewModel = projectsViewModel,
                        activeProjectId = projectId,
                        isCloudMode = false,
                        userLabel = "Test",
                        onSelectProject = {},
                    )
                }
            }
            scenario = ActivityScenario.launch(AppFlowTestHostActivity::class.java)
            composeRule.waitUntil(30_000) {
                composeRule.onAllNodesWithTag("scene_title_pill").fetchSemanticsNodes().isNotEmpty()
            }

            // Select both solids, then run Union through the visible Bool popover.
            viewModel.selectFromOutliner("flow_a")
            viewModel.selectFromOutliner("flow_b", additive = true)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("pill_bool_button").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("boolean_union_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("boolean_union_button").performClick()
            ManifoldAndroidTestSupport.waitForCondition(60_000, "editor Boolean Union") {
                val state = viewModel.uiState.value
                !state.isBooleanRunning &&
                    state.objects.size == 1 &&
                    state.objects.single().kind == CadKind.CSG_RESULT
            }

            val resultObj = viewModel.uiState.value.objects.single()
            val resultMesh = MeshBuilder.buildMesh(resultObj)
            assertTrue("Editor union result must be watertight", CadKernelMath.isWatertight(resultMesh))
            assertEquals(15_000f, CadKernelMath.signedVolumeMm3(resultMesh), 15f)
            assertEquals(4_200f, CadKernelMath.surfaceAreaMm2(resultMesh), 25f)

            // Save through the visible overflow menu.
            composeRule.onNodeWithTag("top_menu_button").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("save_now_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("save_now_button").performClick()
            ManifoldAndroidTestSupport.waitForCondition(20_000, "local save after UI Save") {
                val draft = draftStore.loadDraft(userId, projectId)
                viewModel.uiState.value.syncStatus == CloudSyncStatus.LOCAL_SAVED &&
                    draft != null &&
                    draft.objects.any { it.kind == CadKind.CSG_RESULT }
            }

            // The Export deck renders for the saved scene.
            composeRule.onNodeWithTag("top_export_button").performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("export_save_stl_binary").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("export_save_stl_binary").assertIsDisplayed()

            scenario.close()
            scenario = null
            AppFlowTestHostActivity.hostContent = null
            viewModelStore.clear()
            editorStore = null

            // Reload from disk with fresh store/ViewModel instances.
            val reloadedDraftStore = LocalDraftStore(draftsDir)
            val reloadedRepository = LocalCadProjectStore(reloadedDraftStore)
            val (reloadedStore, reloadedViewModel) = createEditor(
                reloadedRepository,
                reloadedDraftStore,
                projectId,
            )
            try {
                ManifoldAndroidTestSupport.waitForCondition(30_000, "reload from local draft") {
                    val state = reloadedViewModel.uiState.value
                    !state.isLoading && state.objects.size == 1
                }
                val reloadedObj = reloadedViewModel.uiState.value.objects.single()
                assertEquals(CadKind.CSG_RESULT, reloadedObj.kind)
                val reloadedMesh = MeshBuilder.buildMesh(reloadedObj)
                assertTrue("Reloaded result must be watertight", CadKernelMath.isWatertight(reloadedMesh))
                assertEquals(15_000f, CadKernelMath.signedVolumeMm3(reloadedMesh), 15f)

                // These are the bytes written by the Export deck's Save/Share buttons.
                val stl = reloadedViewModel.generateExportBytes(ExportFormat.STL_BINARY)
                assertEquals(84 + 50 * reloadedMesh.triangles.size, stl.size)
                assertEquals(
                    reloadedMesh.triangles.size,
                    ByteBuffer.wrap(stl, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int,
                )
                assertTrue(String(stl, 0, 20, Charsets.US_ASCII).startsWith("Formia Binary STL"))
                val obj = reloadedViewModel.generateExportBytes(ExportFormat.OBJ).toString(Charsets.UTF_8)
                assertTrue("OBJ export names the project", obj.contains("Flow Test"))
                assertTrue("OBJ export contains faces", obj.lineSequence().any { it.startsWith("f ") })
            } finally {
                reloadedStore.clear()
            }
        } finally {
            scenario?.close()
            AppFlowTestHostActivity.hostContent = null
            editorStore?.clear()
            draftsDir.deleteRecursively()
        }
    }

    @Test(timeout = 180_000)
    fun mainActivity_firstLaunchShowsPhoneGuideFromStarterChoice() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("formia_studio_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("has_seen_viewport_onboarding", false)
            .commit()
        File(context.filesDir, "cad_drafts").deleteRecursively()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("starter_choice_screen").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("starter_choice_blank").performClick()
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("onboarding_coach").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Orbit the model").assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_skip_button").performClick()
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("onboarding_coach").fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNodeWithTag("scene_title_pill").assertIsDisplayed()
        } finally {
            scenario.close()
        }
    }

    @Test(timeout = 120_000)
    fun mainActivity_opensLocalEditorScreen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        markOnboardingSeen(context)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            enterEditorFromStarterIfNeeded()
            composeRule.onNodeWithTag("scene_title_pill").assertIsDisplayed()
            composeRule.onNodeWithTag("top_export_button").assertIsDisplayed()
            composeRule.onNodeWithTag("hud_active_engine").assertIsDisplayed()
        } finally {
            scenario.close()
        }
    }

    @Test(timeout = 120_000)
    fun mainActivity_survivesBackgroundForegroundRoundTrip() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        markOnboardingSeen(context)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            enterEditorFromStarterIfNeeded()
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("hud_active_engine").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("hud_active_engine").assertIsDisplayed()

            scenario.moveToState(Lifecycle.State.CREATED)
            Thread.sleep(500)
            scenario.moveToState(Lifecycle.State.RESUMED)

            composeRule.waitUntil(30_000) {
                composeRule.onAllNodesWithTag("scene_title_pill").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("scene_title_pill").assertIsDisplayed()
            composeRule.onNodeWithTag("hud_active_engine").assertIsDisplayed()
            composeRule.onNodeWithTag("top_export_button").assertIsDisplayed()
        } finally {
            scenario.close()
        }
    }
}
