package com.example

import com.example.cad.CadKernelMath
import com.example.cad.ExportFormat
import com.example.cad.IndustrialModifiers
import com.example.cad.InterchangeExporters
import com.example.cad.KernelLimitException
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.CadProject
import com.example.data.CadProjectStore
import com.example.data.LocalDraftStore
import com.example.data.MatcapPreset
import com.example.data.OnboardingPreferences
import com.example.data.ShadingMode
import com.example.viewmodel.CadEditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

class IndustrialModifiersAndExportersTest {

    private fun makeBoxDescriptor(
        id: String = "box_1",
        w: Float = 2f,
        h: Float = 2f,
        d: Float = 2f,
        posX: Float = 0f,
    ) = CadObjectDescriptor(
        objId = id,
        name = "Box",
        kind = CadKind.BOX,
        width = w,
        height = h,
        depth = d,
        posX = posX,
        posY = h * 0.5f,
    )

    @Test
    fun industrialModifiers_mirrorLinearAndCircularPatternsPreserveWatertightOutwardVolumes() {
        val box = makeBoxDescriptor(w = 2f, h = 2f, d = 2f, posX = 3f)
        val mesh = MeshBuilder.buildMesh(box)
        val baseVol = CadKernelMath.signedVolumeMm3(mesh)

        val mirrored = IndustrialModifiers.mirror(
            mesh = mesh,
            axis = "YZ",
            planeOffsetUnits = 0f,
            keepOriginal = true,
            resultId = "m1",
            resultName = "Mirrored",
            colorHex = 0xFF38BDF8L,
        )
        assertNotNull(mirrored)
        val mirroredMesh = MeshBuilder.buildMesh(mirrored!!)
        assertTrue(CadKernelMath.isWatertight(mirroredMesh))
        assertEquals(baseVol * 2f, CadKernelMath.signedVolumeMm3(mirroredMesh), 100f)

        val mirrorFlipOnly = IndustrialModifiers.mirror(
            mesh = mesh,
            axis = "YZ",
            planeOffsetUnits = 0f,
            keepOriginal = false,
            resultId = "m2",
            resultName = "MirrorFlip",
            colorHex = 0xFF38BDF8L,
        )!!
        val flipMesh = MeshBuilder.buildMesh(mirrorFlipOnly)
        assertTrue(CadKernelMath.isWatertight(flipMesh))
        assertEquals(baseVol, CadKernelMath.signedVolumeMm3(flipMesh), 80f)

        val linear = IndustrialModifiers.linearPattern(
            mesh = mesh,
            axis = "X",
            count = 3,
            spacingUnits = 3f,
            resultId = "lp1",
            resultName = "Linear",
            colorHex = 0xFF38BDF8L,
        )!!
        val linearMesh = MeshBuilder.buildMesh(linear)
        assertTrue(CadKernelMath.isWatertight(linearMesh))
        assertEquals(baseVol * 3f, CadKernelMath.signedVolumeMm3(linearMesh), 120f)

        val circular = IndustrialModifiers.circularPattern(
            mesh = mesh,
            axis = "Y",
            count = 4,
            totalAngleDeg = 360f,
            resultId = "cp1",
            resultName = "Circular",
            colorHex = 0xFF38BDF8L,
        )!!
        val circularMesh = MeshBuilder.buildMesh(circular)
        assertTrue(CadKernelMath.isWatertight(circularMesh))
        assertEquals(baseVol * 4f, CadKernelMath.signedVolumeMm3(circularMesh), 160f)
    }

    @Test
    fun industrialModifiers_hollowShellPlanarSplitSmoothRefineAndConvexHullWorkCleanly() {
        val box = makeBoxDescriptor(w = 4f, h = 4f, d = 4f, posX = 0f)
        val mesh = MeshBuilder.buildMesh(box)
        val solidVol = CadKernelMath.signedVolumeMm3(mesh)

        val shelled = IndustrialModifiers.hollowShell(
            mesh = mesh,
            wallThicknessUnits = 0.5f,
            resultId = "sh1",
            resultName = "Shell",
            colorHex = 0xFF22D3EEL,
        )
        assertNotNull(shelled)
        val shellMesh = MeshBuilder.buildMesh(shelled!!)
        assertTrue(CadKernelMath.isWatertight(shellMesh))
        val shellVol = CadKernelMath.signedVolumeMm3(shellMesh)
        assertTrue("Shell volume ($shellVol) must be positive and smaller than solid ($solidVol)", shellVol in 1000f..(solidVol * 0.9f))

        val halves = IndustrialModifiers.planarSplit(
            mesh = mesh,
            normal = Vec3.UNIT_Y,
            offsetUnits = 2f,
            resultIdPos = "sp_pos",
            resultIdNeg = "sp_neg",
            baseName = "SplitBox",
            colorHex = 0xFF22D3EEL,
        )
        assertNotNull(halves)
        val posMesh = MeshBuilder.buildMesh(halves!!.first)
        val negMesh = MeshBuilder.buildMesh(halves.second)
        assertTrue("Positive half should be watertight", CadKernelMath.isWatertight(posMesh))
        assertTrue("Negative half should be watertight", CadKernelMath.isWatertight(negMesh))
        val posVol = CadKernelMath.signedVolumeMm3(posMesh)
        val negVol = CadKernelMath.signedVolumeMm3(negMesh)
        assertEquals(solidVol * 0.5f, posVol, 400f)
        assertEquals(solidVol * 0.5f, negVol, 400f)

        val refined = IndustrialModifiers.smoothRefine(
            mesh = mesh,
            subdivisions = 1,
            resultId = "sm1",
            resultName = "Smooth",
            colorHex = 0xFF22D3EEL,
        )!!
        val refinedMesh = MeshBuilder.buildMesh(refined)
        assertTrue(CadKernelMath.isWatertight(refinedMesh))
        assertTrue(refinedMesh.triangles.size > mesh.triangles.size * 2)

        val box2 = makeBoxDescriptor(id = "box_2", w = 2f, h = 2f, d = 2f, posX = 4f)
        val hull = IndustrialModifiers.convexHull(
            meshes = listOf(MeshBuilder.buildMesh(makeBoxDescriptor(w = 2f, h = 2f, d = 2f, posX = 0f)), MeshBuilder.buildMesh(box2)),
            resultId = "hull_1",
            resultName = "Hull",
            colorHex = 0xFF22D3EEL,
        )
        assertNotNull(hull)
        val hullMesh = MeshBuilder.buildMesh(hull!!)
        assertTrue(CadKernelMath.isWatertight(hullMesh))
        assertTrue(CadKernelMath.signedVolumeMm3(hullMesh) > 16_000f)
    }

    @Test
    fun industrialModifiers_oversizedOutputsThrowExplicitLimitErrorInsteadOfSilentTruncation() {
        val sphere = CadObjectDescriptor(
            objId = "sp_hi",
            name = "Sphere",
            kind = CadKind.SPHERE,
            radius = 2f,
        )
        val sphereMesh = MeshBuilder.buildMesh(sphere) // > 500 tris, so *16 or *20 or smooth x2 easily exceeds 24,000 tris? Let's verify or use dense mesh.
        // Build a dense 13,000-triangle mesh using mirror/pattern? Better yet, repeat triangles from a small cube!
        val boxMesh = MeshBuilder.buildMesh(makeBoxDescriptor(w = 2f, h = 2f, d = 2f))
        val repeatedTris = ArrayList<com.example.cad.CadTriangle>(13_000)
        while (repeatedTris.size < 13_000) {
            repeatedTris.addAll(boxMesh.triangles)
        }
        val denseMesh = com.example.cad.CadMesh(
            triangles = repeatedTris,
            edges = emptyList(),
            boundsMin = boxMesh.boundsMin,
            boundsMax = boxMesh.boundsMax,
        )

        try {
            IndustrialModifiers.mirror(
                mesh = denseMesh,
                axis = "YZ",
                keepOriginal = true,
                resultId = "m_fail",
                resultName = "Fail",
                colorHex = 0xFF38BDF8L,
            )
            fail("Expected KernelLimitException for oversized Mirror")
        } catch (e: KernelLimitException) {
            assertTrue(e.message!!.contains("24000"))
        }

        try {
            IndustrialModifiers.linearPattern(
                mesh = denseMesh,
                axis = "X",
                count = 3,
                spacingUnits = 2f,
                resultId = "lp_fail",
                resultName = "Fail",
                colorHex = 0xFF38BDF8L,
            )
            fail("Expected KernelLimitException for oversized Linear array")
        } catch (e: KernelLimitException) {
            assertTrue(e.message!!.contains("24000"))
        }

        try {
            IndustrialModifiers.circularPattern(
                mesh = denseMesh,
                axis = "Y",
                count = 3,
                totalAngleDeg = 360f,
                resultId = "cp_fail",
                resultName = "Fail",
                colorHex = 0xFF38BDF8L,
            )
            fail("Expected KernelLimitException for oversized Circular array")
        } catch (e: KernelLimitException) {
            assertTrue(e.message!!.contains("24000"))
        }

        val mediumSphere = MeshBuilder.buildMesh(
            CadObjectDescriptor(objId = "sp_med", name = "Sphere", kind = CadKind.SPHERE, radius = 2f)
        )
        // Smooth x2 scales triangles by 16x -> check if sphere * 16 > 24,000, otherwise smooth x2 twice or use high-res torus.
        val torus = MeshBuilder.buildMesh(
            CadObjectDescriptor(objId = "tor_hi", name = "Torus", kind = CadKind.TORUS, radius = 3f, height = 0.8f)
        )
        val multiTorus = IndustrialModifiers.linearPattern(
            mesh = torus,
            axis = "X",
            count = 2,
            spacingUnits = 4f,
            resultId = "tor_2",
            resultName = "Torus2",
            colorHex = 0xFF38BDF8L,
        )!!
        val multiMesh = MeshBuilder.buildMesh(multiTorus)
        try {
            IndustrialModifiers.smoothRefine(
                mesh = multiMesh,
                subdivisions = 2,
                resultId = "sm_fail",
                resultName = "Fail",
                colorHex = 0xFF38BDF8L,
            )
            fail("Expected KernelLimitException for oversized Smooth/Refine x2")
        } catch (e: KernelLimitException) {
            assertTrue(e.message!!.contains("24000"))
        }
        assertTrue(sphereMesh.triangles.isNotEmpty())
    }

    @Test
    fun interchangeExporters_generateValid3mfZipAndGlbBinary() {
        val box = makeBoxDescriptor()
        val mesh = MeshBuilder.buildMesh(box)
        val objs = listOf(box)
        val meshes = mapOf(box.objId to mesh)

        val bytes3mf = InterchangeExporters.generate3mf("Demo Bracket", objs, meshes)
        assertTrue(bytes3mf.isNotEmpty())
        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes3mf)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
            }
        }
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("3D/3dmodel.model"))
        val modelXml = entries["3D/3dmodel.model"]!!
        assertTrue(modelXml.contains("""unit="millimeter""""))
        assertTrue(modelXml.contains("<vertex "))
        assertTrue(modelXml.contains("<triangle "))

        assertEquals("3mf", ExportFormat.THREE_MF.extension)
        assertEquals("glb", ExportFormat.GLB.extension)

        val glb = InterchangeExporters.generateGlb("Demo Bracket", objs, meshes)
        assertTrue(glb.size > 32)
        val buf = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, buf.int) // "glTF"
        assertEquals(2, buf.int)          // version 2
        assertEquals(glb.size, buf.int)   // totalLength
        val jsonLen = buf.int
        assertEquals(0x4E4F534A, buf.int) // "JSON"
        val jsonBytes = ByteArray(jsonLen)
        buf.get(jsonBytes)
        val jsonStr = jsonBytes.toString(Charsets.UTF_8)
        assertTrue(jsonStr.contains("\"POSITION\""))
        assertTrue(jsonStr.contains("\"NORMAL\""))
        val binLen = buf.int
        assertEquals(0x004E4942, buf.int) // "BIN\0"
        assertTrue(binLen > 0)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun cadEditorViewModel_detectsCloudConflictAndResolvesKeepLocalLoadCloudAndMergeBoth() = runBlocking {
        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        val tempDir = Files.createTempDirectory("formia_conflict_vm_test").toFile()
        try {
            val draftStore = LocalDraftStore(tempDir)
            val initialBox = makeBoxDescriptor(id = "shared_box", posX = 0f)
            val fakeCloudStore = FakeCloudProjectStore(
                initialProject = CadProject(
                    id = "proj_1",
                    userId = "user_1",
                    name = "Cloud Bracket",
                    shadingMode = ShadingMode.MATCAP.name,
                    matcapPreset = MatcapPreset.TITANIUM.name,
                    gridSnap = true,
                    orthographic = false,
                    sceneRevision = "rev_1",
                    chunkCount = 1,
                ),
                initialObjects = listOf(initialBox),
            )
            val noOnboarding = object : OnboardingPreferences {
                override fun hasSeenOnboarding(): Boolean = true
                override fun markOnboardingSeen() = Unit
            }

            val vm = CadEditorViewModel(
                repository = fakeCloudStore,
                currentUserId = "user_1",
                projectId = "proj_1",
                localDraftStore = draftStore,
                onboardingPreferences = noOnboarding,
            )
            withTimeout(5_000L) {
                while (vm.uiState.value.isLoading) delay(15L)
            }

            vm.updateSelectedWithLivePreview(recordUndoNow = true) { it.copy(posX = 2.5f) }
            assertEquals(2.5f, vm.uiState.value.objects.first().posX, 1e-4f)

            val remoteBoxMod = initialBox.copy(name = "Remote Box", posX = -3.0f)
            val remoteCyl = CadObjectDescriptor(objId = "remote_cyl", name = "Remote Cyl", kind = CadKind.CYLINDER)
            fakeCloudStore.pushRemoteRevision(
                revision = "rev_2",
                objects = listOf(remoteBoxMod, remoteCyl),
            )

            withTimeout(5_000L) {
                while (vm.uiState.value.cloudConflict == null) delay(15L)
            }
            val conflict = vm.uiState.value.cloudConflict!!
            assertEquals("rev_2", conflict.remoteRevision)
            assertEquals(1, conflict.addedInCloud.size)
            assertEquals(1, conflict.modifiedInBoth.size)

            // Merge Both keeps local edited object + appends cloud additions & cloud copy of modified object
            vm.resolveConflictMergeBoth()
            assertNull(vm.uiState.value.cloudConflict)
            assertEquals(3, vm.uiState.value.objects.size)
            assertTrue(vm.uiState.value.objects.any { it.objId == "remote_cyl" })
            assertTrue(vm.uiState.value.objects.any { it.name.contains("(Cloud)") })

            // Dirty local state again -> remote update triggers conflict -> Keep Local resolves conflict and saves
            vm.updateSelectedWithLivePreview(recordUndoNow = true) { it.copy(posZ = 1.25f) }
            fakeCloudStore.pushRemoteRevision(
                revision = "rev_3",
                objects = listOf(remoteCyl),
            )
            withTimeout(5_000L) {
                while (vm.uiState.value.cloudConflict == null) delay(15L)
            }
            vm.resolveConflictKeepLocal()
            assertNull(vm.uiState.value.cloudConflict)
            assertEquals(3, vm.uiState.value.objects.size)

            // Dirty again -> remote update -> Load Cloud is undoable
            vm.updateSelectedWithLivePreview(recordUndoNow = true) { it.copy(posZ = 1.5f) }
            fakeCloudStore.pushRemoteRevision(
                revision = "rev_4",
                objects = listOf(remoteCyl),
            )
            withTimeout(5_000L) {
                while (vm.uiState.value.cloudConflict == null) delay(15L)
            }
            vm.resolveConflictLoadCloud()
            assertNull(vm.uiState.value.cloudConflict)
            assertEquals(1, vm.uiState.value.objects.size)
            assertEquals("remote_cyl", vm.uiState.value.objects.first().objId)
            assertTrue("Loading cloud snapshot should be undoable", vm.uiState.value.canUndo)

            vm.undo()
            assertFalse(vm.uiState.value.objects.isEmpty())
            assertEquals(3, vm.uiState.value.objects.size)
        } finally {
            tempDir.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun cadEditorViewModel_olderAsyncModifierCannotOverwriteNewerEdit() = runBlocking {
        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        val computeExecutor = Executors.newSingleThreadExecutor()
        val computeDispatcher = computeExecutor.asCoroutineDispatcher()
        val computeStarted = CountDownLatch(1)
        val releaseCompute = CountDownLatch(1)
        computeExecutor.submit {
            computeStarted.countDown()
            releaseCompute.await(30, TimeUnit.SECONDS)
        }
        try {
            assertTrue("Compute thread did not start", computeStarted.await(5, TimeUnit.SECONDS))
            val initialBox = makeBoxDescriptor(id = "box_1", posX = 0f)
            val repository = FakeCloudProjectStore(
                initialProject = CadProject(
                    id = "proj_stale_edit",
                    userId = "user_1",
                    name = "Stale Edit Test",
                    shadingMode = ShadingMode.MATCAP.name,
                    matcapPreset = MatcapPreset.TITANIUM.name,
                    gridSnap = true,
                    orthographic = false,
                    sceneRevision = "rev_stale_1",
                    chunkCount = 1,
                ),
                initialObjects = listOf(initialBox),
            )
            val vm = CadEditorViewModel(
                repository = repository,
                currentUserId = "user_1",
                projectId = "proj_stale_edit",
                computeDispatcher = computeDispatcher,
            )
            withTimeout(5_000L) {
                while (vm.uiState.value.isLoading) delay(15L)
            }
            assertEquals("box_1", vm.uiState.value.primarySelected?.objId)

            // Start an older async edit and keep it blocked in the compute step.
            vm.applyMirrorModifier(axis = "YZ", planeOffsetMm = 0f, keepOriginal = false)
            assertTrue("Expected mirror modifier to be running", vm.uiState.value.isBooleanRunning)

            // Make a newer edit while the older modifier is still running.
            vm.updateSelectedWithLivePreview(recordUndoNow = true) { it.copy(posX = 7.5f) }
            assertEquals(7.5f, vm.uiState.value.primarySelected?.posX ?: Float.NaN, 1e-4f)

            releaseCompute.countDown()
            withTimeout(5_000L) {
                while (
                    vm.uiState.value.isBooleanRunning ||
                    vm.uiState.value.toastMessage?.contains("kept newer edits", ignoreCase = true) != true
                ) {
                    delay(15L)
                }
            }

            val finalState = vm.uiState.value
            val finalObject = finalState.objects.single()
            assertEquals("Older async edit replaced the newer object", "box_1", finalObject.objId)
            assertEquals("Older async edit overwrote the newer position", 7.5f, finalObject.posX, 1e-4f)
            assertTrue(
                "Expected a stale-result notice, was: ${finalState.toastMessage}",
                finalState.toastMessage?.contains("kept newer edits", ignoreCase = true) == true,
            )
        } finally {
            releaseCompute.countDown()
            computeDispatcher.close()
            computeExecutor.shutdownNow()
            Dispatchers.resetMain()
        }
    }

    private class FakeCloudProjectStore(
        initialProject: CadProject,
        initialObjects: List<CadObjectDescriptor>,
    ) : CadProjectStore {
        private val projectFlow = MutableStateFlow<CadProject?>(initialProject)
        private val revObjects = mutableMapOf(initialProject.sceneRevision to initialObjects)

        fun pushRemoteRevision(revision: String, objects: List<CadObjectDescriptor>) {
            revObjects[revision] = objects
            val cur = projectFlow.value!!
            projectFlow.value = cur.copy(
                sceneRevision = revision,
                objectCount = objects.size.toLong(),
                chunkCount = 1,
            )
        }

        override fun observeProjects(userId: String): Flow<List<CadProject>> =
            MutableStateFlow(listOfNotNull(projectFlow.value))

        override fun observeProject(userId: String, projectId: String): Flow<CadProject?> = projectFlow

        override suspend fun loadProjectObjects(userId: String, project: CadProject): Result<List<CadObjectDescriptor>> =
            Result.success(revObjects[project.sceneRevision] ?: emptyList())

        override suspend fun createProject(
            userId: String,
            name: String,
            shadingMode: ShadingMode,
            matcapPreset: MatcapPreset,
            gridSnap: Boolean,
            orthographic: Boolean,
            objects: List<CadObjectDescriptor>,
        ): Result<String> = Result.success("proj_1")

        override suspend fun renameProject(userId: String, projectId: String, newName: String): Result<Unit> =
            Result.success(Unit)

        override suspend fun saveProjectScene(
            userId: String,
            projectId: String,
            name: String,
            shadingMode: ShadingMode,
            matcapPreset: MatcapPreset,
            gridSnap: Boolean,
            orthographic: Boolean,
            objects: List<CadObjectDescriptor>,
            previousChunkCount: Int,
        ): Result<Pair<String, Int>> {
            val cur = projectFlow.value!!
            val newRev = "local_saved_${System.nanoTime()}"
            revObjects[newRev] = objects
            projectFlow.value = cur.copy(
                name = name,
                shadingMode = shadingMode.name,
                matcapPreset = matcapPreset.name,
                gridSnap = gridSnap,
                orthographic = orthographic,
                sceneRevision = newRev,
                objectCount = objects.size.toLong(),
                chunkCount = 1,
            )
            return Result.success(newRev to 1)
        }

        override suspend fun duplicateProject(userId: String, source: CadProject): Result<String> =
            Result.success("proj_dup")

        override suspend fun deleteProject(userId: String, projectId: String): Result<Unit> =
            Result.success(Unit)
    }
}
