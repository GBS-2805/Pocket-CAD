package com.example

import com.example.cad.MeshBuilder
import com.example.cad.MeshExporter
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.LocalCadProjectStore
import com.example.data.LocalDraftStore
import com.example.data.LocalSceneTransfer
import com.example.data.MatcapPreset
import com.example.data.OnboardingPreferences
import com.example.data.ShadingMode
import com.example.viewmodel.CadEditorUiState
import com.example.viewmodel.CadEditorViewModel
import com.example.viewmodel.CloudSyncStatus
import com.example.viewmodel.ProjectsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class MobileFlowViewModelTest {

    private val seenOnboarding = object : OnboardingPreferences {
        override fun hasSeenOnboarding(): Boolean = true
        override fun markOnboardingSeen() = Unit
    }

    @Test
    fun importPreview_keepsSceneUnchangedUntilConfirmed() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val tempDir = Files.createTempDirectory("formia_import_preview_test").toFile()
        try {
            val draftStore = LocalDraftStore(File(tempDir, "drafts"))
            val store = LocalCadProjectStore(draftStore)
            val userId = LocalCadProjectStore.LOCAL_USER_ID
            val box = CadObjectDescriptor(objId = "box_1", name = "Box", kind = CadKind.BOX)
            val projectId = store.createProject(
                userId = userId,
                name = "Import Preview Test",
                objects = listOf(box),
            ).getOrThrow()
            val vm = CadEditorViewModel(
                repository = store,
                currentUserId = userId,
                projectId = projectId,
                localDraftStore = draftStore,
                onboardingPreferences = seenOnboarding,
            )
            withTimeout(5_000L) {
                while (vm.uiState.value.isLoading) delay(15L)
            }
            val stlBytes = MeshExporter.generateBinaryStl(
                "Import Preview Test",
                listOf(box),
                mapOf(box.objId to MeshBuilder.buildMesh(box)),
            )

            vm.previewImportFromBytes("bracket.stl", stlBytes)
            withTimeout(5_000L) {
                while (vm.uiState.value.importPreview == null) delay(15L)
            }
            val preview = vm.uiState.value.importPreview
            assertNotNull(preview)
            assertEquals("bracket.stl", preview!!.fileName)
            assertEquals(stlBytes.size, preview.sizeBytes)
            assertTrue(preview.triangleCount > 0)
            assertEquals("Scene must not change while the preview is open", 1, vm.uiState.value.objects.size)

            vm.dismissImportPreview()
            assertNull(vm.uiState.value.importPreview)
            assertEquals("Cancel must leave the scene unchanged", 1, vm.uiState.value.objects.size)

            vm.previewImportFromBytes("bracket.stl", stlBytes)
            withTimeout(5_000L) {
                while (vm.uiState.value.importPreview == null) delay(15L)
            }
            vm.confirmImportPreview()
            withTimeout(5_000L) {
                while (vm.uiState.value.objects.size < 2) delay(15L)
            }
            assertNull(vm.uiState.value.importPreview)
            assertEquals(2, vm.uiState.value.objects.size)
            assertTrue(vm.uiState.value.objects.any { it.objId.startsWith("imp_") })
        } finally {
            tempDir.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun importPreview_badFileShowsErrorAndLeavesSceneAlone() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val tempDir = Files.createTempDirectory("formia_import_preview_bad_test").toFile()
        try {
            val draftStore = LocalDraftStore(File(tempDir, "drafts"))
            val store = LocalCadProjectStore(draftStore)
            val userId = LocalCadProjectStore.LOCAL_USER_ID
            val box = CadObjectDescriptor(objId = "box_1", name = "Box", kind = CadKind.BOX)
            val projectId = store.createProject(
                userId = userId,
                name = "Bad Import Test",
                objects = listOf(box),
            ).getOrThrow()
            val vm = CadEditorViewModel(
                repository = store,
                currentUserId = userId,
                projectId = projectId,
                localDraftStore = draftStore,
                onboardingPreferences = seenOnboarding,
            )
            withTimeout(5_000L) {
                while (vm.uiState.value.isLoading) delay(15L)
            }

            vm.previewImportFromBytes("bad.xyz", "not a mesh".toByteArray())
            withTimeout(5_000L) {
                while (vm.uiState.value.toastMessage == null) delay(15L)
            }
            assertNull(vm.uiState.value.importPreview)
            assertTrue(vm.uiState.value.toastMessage.orEmpty().contains("Import failed"))
            assertEquals(1, vm.uiState.value.objects.size)
        } finally {
            tempDir.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun projectsViewModel_importsLocalSceneToCloudAndKeepsLocalDraft() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val tempDir = Files.createTempDirectory("formia_cloud_transfer_test").toFile()
        try {
            val draftStore = LocalDraftStore(File(tempDir, "drafts"))
            val localStore = LocalCadProjectStore(draftStore)
            val localUserId = LocalCadProjectStore.LOCAL_USER_ID
            val cloudUserId = "cloud_user_1"
            val box = CadObjectDescriptor(objId = "local_box", name = "Local Box", kind = CadKind.BOX)
            val localProjectId = localStore.createProject(
                userId = localUserId,
                name = "Local Bracket",
                shadingMode = ShadingMode.MATCAP,
                matcapPreset = MatcapPreset.BRASS,
                gridSnap = false,
                orthographic = true,
                objects = listOf(box),
            ).getOrThrow()

            val cloudStore = LocalCadProjectStore(draftStore)
            val projectsViewModel = ProjectsViewModel(
                repository = cloudStore,
                currentUserId = cloudUserId,
                localDraftStore = draftStore,
            )
            val transfer = LocalSceneTransfer(
                name = "Local Bracket",
                shadingMode = ShadingMode.MATCAP,
                matcapPreset = MatcapPreset.BRASS,
                gridSnap = false,
                orthographic = true,
                objects = listOf(box),
            )
            var result: Result<String>? = null
            projectsViewModel.importLocalScene(transfer) { result = it }
            withTimeout(5_000L) {
                while (result == null) delay(15L)
            }
            val createdId = result!!.getOrThrow()
            val cloudProject = cloudStore.observeProject(cloudUserId, createdId).first()
            assertNotNull(cloudProject)
            assertEquals("Local Bracket", cloudProject!!.name)
            assertEquals(MatcapPreset.BRASS, cloudProject.parsedMatcapPreset())
            assertTrue(cloudProject.orthographic)
            assertFalse(cloudProject.gridSnap)
            assertEquals(1L, cloudProject.objectCount)
            assertNotNull(
                "Local copy must remain after cloud upload",
                draftStore.loadDraft(localUserId, localProjectId),
            )
        } finally {
            tempDir.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun projectsViewModel_createImportedProjectUsesFileName() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val tempDir = Files.createTempDirectory("formia_imported_project_test").toFile()
        try {
            val draftStore = LocalDraftStore(File(tempDir, "drafts"))
            val store = LocalCadProjectStore(draftStore)
            val userId = LocalCadProjectStore.LOCAL_USER_ID
            val vm = ProjectsViewModel(store, userId, draftStore)
            val box = CadObjectDescriptor(objId = "box_1", name = "Box", kind = CadKind.BOX)
            var createdId: String? = null
            vm.createImportedProject("bracket_scan.stl", listOf(box)) { createdId = it }
            withTimeout(5_000L) {
                while (createdId == null) delay(15L)
            }
            val project = store.observeProject(userId, createdId!!).first()
            assertEquals("bracket_scan", project?.name)
            assertEquals(1L, project?.objectCount)
        } finally {
            tempDir.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cadEditor_saveNowLocalReportsSavedForSignOutGuard() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val tempDir = Files.createTempDirectory("formia_signout_guard_save_test").toFile()
        try {
            val draftStore = LocalDraftStore(File(tempDir, "drafts"))
            val store = LocalCadProjectStore(draftStore)
            val userId = LocalCadProjectStore.LOCAL_USER_ID
            val box = CadObjectDescriptor(objId = "box_1", name = "Box", kind = CadKind.BOX)
            val projectId = store.createProject(
                userId = userId,
                name = "Sign-out Guard Test",
                objects = listOf(box),
            ).getOrThrow()
            val vm = CadEditorViewModel(
                repository = store,
                currentUserId = userId,
                projectId = projectId,
                localDraftStore = draftStore,
                onboardingPreferences = seenOnboarding,
            )
            withTimeout(5_000L) {
                while (vm.uiState.value.isLoading) delay(15L)
            }
            assertEquals(CloudSyncStatus.LOCAL_SAVED, vm.uiState.value.syncStatus)

            vm.saveNow(showToast = true)
            withTimeout(5_000L) {
                while (vm.uiState.value.syncStatus == CloudSyncStatus.SAVING) delay(15L)
            }
            assertEquals(
                "Sign-out guard waits for a saved result before proceeding",
                CloudSyncStatus.LOCAL_SAVED,
                vm.uiState.value.syncStatus,
            )
        } finally {
            tempDir.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun projectsViewModel_signInUploadChoiceKeepsLocalDraft() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val tempDir = Files.createTempDirectory("formia_signin_choice_test").toFile()
        try {
            val draftStore = LocalDraftStore(File(tempDir, "drafts"))
            val localStore = LocalCadProjectStore(draftStore)
            val localUserId = LocalCadProjectStore.LOCAL_USER_ID
            val cloudUserId = "cloud_user_1"
            val box = CadObjectDescriptor(objId = "local_box", name = "Local Box", kind = CadKind.BOX)
            val localProjectId = localStore.createProject(
                userId = localUserId,
                name = "Choice Scene",
                objects = listOf(box),
            ).getOrThrow()

            val cloudStore = LocalCadProjectStore(draftStore)
            val projectsViewModel = ProjectsViewModel(
                repository = cloudStore,
                currentUserId = cloudUserId,
                localDraftStore = draftStore,
            )
            // "Upload this scene" choice: transfer the local scene to cloud.
            val transfer = LocalSceneTransfer(
                name = "Choice Scene",
                shadingMode = com.example.data.ShadingMode.MATCAP,
                matcapPreset = com.example.data.MatcapPreset.BRASS,
                gridSnap = true,
                orthographic = false,
                objects = listOf(box),
            )
            var result: Result<String>? = null
            projectsViewModel.importLocalScene(transfer) { result = it }
            withTimeout(5_000L) { while (result == null) delay(15L) }
            assertTrue(result!!.isSuccess)
            // "Start in cloud" choice: no transfer, local draft untouched.
            assertNotNull(draftStore.loadDraft(localUserId, localProjectId))
        } finally {
            tempDir.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cadEditorUiState_marksDirtySavingAndErrorAsUnsaved() {
        assertFalse(CadEditorUiState(syncStatus = CloudSyncStatus.SYNCED).hasUnsavedChanges)
        assertFalse(CadEditorUiState(syncStatus = CloudSyncStatus.LOCAL_SAVED).hasUnsavedChanges)
        assertTrue(CadEditorUiState(syncStatus = CloudSyncStatus.DIRTY).hasUnsavedChanges)
        assertTrue(CadEditorUiState(syncStatus = CloudSyncStatus.SAVING).hasUnsavedChanges)
        assertTrue(CadEditorUiState(syncStatus = CloudSyncStatus.ERROR).hasUnsavedChanges)
    }
}
