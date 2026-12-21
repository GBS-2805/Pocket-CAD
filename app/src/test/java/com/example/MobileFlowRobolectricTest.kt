package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.cad.ExportFormat
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.ImportPreview
import com.example.data.LocalCadProjectStore
import com.example.data.LocalDraftStore
import com.example.data.MatcapPreset
import com.example.data.ShadingMode
import com.example.data.SharedPrefsLastProjectPreferences
import com.example.ui.CompletedExport
import com.example.ui.ExportCompletionSheet
import com.example.ui.ImportPreviewDialog
import com.example.ui.OnboardingCoachDialog
import com.example.ui.ScenesManagerSection
import com.example.ui.SignInChoiceDialog
import com.example.ui.SignOutGuardDialog
import com.example.ui.StarterChoiceScreen
import com.example.ui.SyncStatusDialog
import com.example.ui.formatFileSize
import com.example.ui.formatSceneEditedLabel
import com.example.ui.theme.FormiaTheme
import com.example.viewmodel.CloudSyncStatus
import com.example.viewmodel.ProjectsViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MobileFlowRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun onboardingCoach_showsPhoneStepsAndFinishes() {
        var dismissed = 0
        composeRule.setContent {
            FormiaTheme { OnboardingCoachDialog(onDismiss = { dismissed++ }) }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_coach").assertIsDisplayed()
        composeRule.onNodeWithText("Orbit the model").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Add and combine solids").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Save and export").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_done_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, dismissed)
    }

    @Test
    fun onboardingCoach_skipDismisses() {
        var dismissed = 0
        composeRule.setContent {
            FormiaTheme { OnboardingCoachDialog(onDismiss = { dismissed++ }) }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_skip_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, dismissed)
    }

    @Test
    fun starterChoiceScreen_offersBlankSampleAndImport() {
        var blank = 0
        var sample = 0
        var import = 0
        composeRule.setContent {
            FormiaTheme {
                StarterChoiceScreen(
                    isCreating = false,
                    errorMessage = "Could not create scene",
                    onBlank = { blank++ },
                    onSample = { sample++ },
                    onImport = { import++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("starter_choice_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("starter_choice_error").assertIsDisplayed()
        composeRule.onNodeWithTag("starter_choice_blank").performClick()
        composeRule.onNodeWithTag("starter_choice_sample").performClick()
        composeRule.onNodeWithTag("starter_choice_import").performClick()
        composeRule.waitForIdle()
        assertEquals(1, blank)
        assertEquals(1, sample)
        assertEquals(1, import)
    }

    @Test
    fun signInChoiceDialog_offersUploadCloudAndStayLocal() {
        var upload = 0
        var cloud = 0
        var local = 0
        composeRule.setContent {
            FormiaTheme {
                SignInChoiceDialog(
                    sceneName = "Bracket",
                    onUploadAndSignIn = { upload++ },
                    onStartInCloud = { cloud++ },
                    onKeepLocal = { local++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sign_in_choice_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("sign_in_upload_button").performClick()
        composeRule.onNodeWithTag("sign_in_cloud_only_button").performClick()
        composeRule.onNodeWithTag("sign_in_keep_local_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, upload)
        assertEquals(1, cloud)
        assertEquals(1, local)
    }

    @Test
    fun signOutGuardDialog_showsErrorAndAllowsSaveOrLeave() {
        var save = 0
        var leave = 0
        var stay = 0
        composeRule.setContent {
            FormiaTheme {
                SignOutGuardDialog(
                    isSaving = false,
                    errorMessage = "Save failed. Your cloud scene was not saved.",
                    onSaveAndSignOut = { save++ },
                    onSignOutAnyway = { leave++ },
                    onStay = { stay++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sign_out_guard_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("sign_out_guard_error").assertIsDisplayed()
        composeRule.onNodeWithTag("sign_out_save_button").assertTextContains("TRY SAVE AGAIN").performClick()
        composeRule.onNodeWithTag("sign_out_anyway_button").performClick()
        composeRule.onNodeWithTag("sign_out_stay_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, save)
        assertEquals(1, leave)
        assertEquals(1, stay)
    }

    @Test
    fun signOutGuardDialog_disablesActionsWhileSaving() {
        composeRule.setContent {
            FormiaTheme {
                SignOutGuardDialog(
                    isSaving = true,
                    errorMessage = null,
                    onSaveAndSignOut = {},
                    onSignOutAnyway = {},
                    onStay = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sign_out_save_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("sign_out_anyway_button").assertIsNotEnabled()
    }

    @Test
    fun signInChoiceDialog_showsSceneNameAndDismissKeepsLocal() {
        var keptLocal = 0
        composeRule.setContent {
            FormiaTheme {
                SignInChoiceDialog(
                    sceneName = "Bracket",
                    onUploadAndSignIn = {},
                    onStartInCloud = {},
                    onKeepLocal = { keptLocal++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sign_in_choice_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Bracket", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("UPLOAD THIS SCENE").assertIsDisplayed()
        composeRule.onNodeWithText("START IN CLOUD").assertIsDisplayed()
        composeRule.onNodeWithText("KEEP IT LOCAL").assertIsDisplayed()
    }

    @Test
    fun signOutGuardDialog_nonErrorStateOffersSaveAndStay() {
        var save = 0
        var leave = 0
        var stay = 0
        composeRule.setContent {
            FormiaTheme {
                SignOutGuardDialog(
                    isSaving = false,
                    errorMessage = null,
                    onSaveAndSignOut = { save++ },
                    onSignOutAnyway = { leave++ },
                    onStay = { stay++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sign_out_guard_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Save before you sign out?").assertIsDisplayed()
        composeRule.onNodeWithTag("sign_out_save_button").assertTextContains("SAVE & SIGN OUT").performClick()
        composeRule.onNodeWithTag("sign_out_anyway_button").performClick()
        composeRule.onNodeWithTag("sign_out_stay_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, save)
        assertEquals(1, leave)
        assertEquals(1, stay)
    }

    @Test
    fun exportCompletionSheet_exposesOpenShareAnotherAndClose() {
        var opened = 0
        var shared = 0
        var another = 0
        var closed = 0
        val artifact = CompletedExport(
            format = ExportFormat.STL_BINARY,
            uri = Uri.parse("content://example/export.stl"),
            byteCount = 2048,
            fileName = "bracket.stl",
        )
        composeRule.setContent {
            FormiaTheme {
                ExportCompletionSheet(
                    completed = artifact,
                    onOpen = { opened++ },
                    onShare = { shared++ },
                    onExportAnother = { another++ },
                    onDismiss = { closed++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_completion_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("bracket.stl").assertIsDisplayed()
        composeRule.onNodeWithTag("export_completion_open_button").performClick()
        composeRule.onNodeWithTag("export_completion_share_button").performClick()
        composeRule.onNodeWithTag("export_completion_again_button").performClick()
        composeRule.onNodeWithTag("export_completion_close_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, opened)
        assertEquals(1, shared)
        assertEquals(1, another)
        assertEquals(1, closed)
    }

    @Test
    fun syncStatusDialog_explainsErrorAndDispatchesRetryCloudAndClose() {
        var retried = 0
        var cloud = 0
        var closed = 0
        composeRule.setContent {
            FormiaTheme {
                SyncStatusDialog(
                    syncStatus = CloudSyncStatus.ERROR,
                    isCloudMode = true,
                    onRetry = { retried++ },
                    onOpenCloud = { cloud++ },
                    onDismiss = { closed++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sync_status_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Save needs attention").assertIsDisplayed()
        composeRule.onNodeWithTag("sync_retry_button").performClick()
        composeRule.onNodeWithTag("sync_open_cloud_button").performClick()
        composeRule.onNodeWithTag("sync_status_close_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, retried)
        assertEquals(1, cloud)
        assertEquals(1, closed)
    }

    @Test
    fun importPreviewDialog_showsMeshFactsAndConfirms() {
        var confirmed = 0
        var dismissed = 0
        val preview = ImportPreview(
            fileName = "bracket.stl",
            sizeBytes = 2048,
            formatLabel = "Binary STL",
            triangleCount = 12,
            vertexCount = 8,
            isWatertight = true,
            descriptor = CadObjectDescriptor(objId = "imp_1", name = "bracket.stl", kind = CadKind.BOX),
        )
        composeRule.setContent {
            FormiaTheme {
                ImportPreviewDialog(
                    preview = preview,
                    onConfirm = { confirmed++ },
                    onDismiss = { dismissed++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("import_preview_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("bracket.stl").assertIsDisplayed()
        composeRule.onNodeWithText("WATERTIGHT SOLID").assertIsDisplayed()
        composeRule.onNodeWithTag("import_confirm_button").performClick()
        composeRule.onNodeWithTag("import_cancel_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, confirmed)
        assertEquals(1, dismissed)
    }

    @Test
    fun scenesManager_switchesSceneAndShowsThumbnailAndOverflow() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val draftsDir = File(context.cacheDir, "scenes-flow-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val draftStore = LocalDraftStore(draftsDir)
            val store = LocalCadProjectStore(draftStore)
            val userId = LocalCadProjectStore.LOCAL_USER_ID
            val box = CadObjectDescriptor(objId = "box_1", name = "Box", kind = CadKind.BOX)
            val ids = runBlocking {
                listOf(
                    store.createProject(
                        userId = userId,
                        name = "First Scene",
                        shadingMode = ShadingMode.MATCAP,
                        matcapPreset = MatcapPreset.TITANIUM,
                        gridSnap = true,
                        orthographic = false,
                        objects = listOf(box),
                    ).getOrThrow(),
                    store.createProject(
                        userId = userId,
                        name = "Second Scene",
                        shadingMode = ShadingMode.MATCAP,
                        matcapPreset = MatcapPreset.BRASS,
                        gridSnap = true,
                        orthographic = false,
                        objects = listOf(box),
                    ).getOrThrow(),
                )
            }
            val viewModel = ProjectsViewModel(store, userId, draftStore)
            var selected: String? = null
            composeRule.setContent {
                FormiaTheme {
                    Box(modifier = Modifier.width(360.dp).height(360.dp)) {
                        ScenesManagerSection(
                            viewModel = viewModel,
                            activeProjectId = ids[0],
                            onSelectProject = { selected = it },
                        )
                    }
                }
            }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("project_card_${ids[1]}").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("project_thumbnail_${ids[0]}", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithContentDescription(
                "Material finish icon: Brushed Titanium",
                useUnmergedTree = true,
            ).assertIsDisplayed()
            composeRule.onNodeWithTag("project_edited_${ids[0]}", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("project_card_${ids[1]}").performClick()
            composeRule.waitForIdle()
            assertEquals(ids[1], selected)

            composeRule.onNodeWithTag("project_more_${ids[0]}", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("project_rename_${ids[0]}", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("project_delete_${ids[0]}", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("confirm_delete_project_button").assertIsDisplayed()
        } finally {
            draftsDir.deleteRecursively()
        }
    }

    @Test
    fun pureMobileFormattingAndPreferencesBehaveAsExpected() {
        assertEquals("512 B", formatFileSize(512))
        assertEquals("2.0 KB", formatFileSize(2048))
        assertEquals("1.5 MB", formatFileSize(1_572_864))

        val now = 10_000_000L
        assertEquals("EDITED NEW", formatSceneEditedLabel(null, now))
        assertEquals("EDITED JUST NOW", formatSceneEditedLabel(now - 30_000L, now))
        assertEquals("EDITED 5M AGO", formatSceneEditedLabel(now - 5 * 60_000L, now))
        assertEquals("EDITED 2H AGO", formatSceneEditedLabel(now - 2 * 3_600_000L, now))
        assertEquals("EDITED 3D AGO", formatSceneEditedLabel(now - 3 * 86_400_000L, now))

        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("formia_studio_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val prefsA = SharedPrefsLastProjectPreferences(context)
        assertTrue(prefsA.getLastProjectId("local_u1") == null)
        prefsA.setLastProjectId("local_u1", "proj_b")
        assertEquals("proj_b", SharedPrefsLastProjectPreferences(context).getLastProjectId("local_u1"))
        assertTrue(prefsA.getLastProjectId("cloud_u1") == null)

        assertEquals("model/stl", ExportFormat.STL_BINARY.mimeType)
        assertEquals("model/stl", ExportFormat.STL_ASCII.mimeType)
        assertEquals("model/obj", ExportFormat.OBJ.mimeType)
        assertTrue(ExportFormat.THREE_MF.mimeType.contains("3dmanufacturing"))
    }
}
