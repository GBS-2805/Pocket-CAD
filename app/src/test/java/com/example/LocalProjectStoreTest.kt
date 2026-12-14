package com.example

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.LocalCadDraft
import com.example.data.LocalCadProjectStore
import com.example.data.LocalDraftStore
import com.example.data.MatcapPreset
import com.example.data.ShadingMode
import com.example.data.StarterScenes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LocalProjectStoreTest {

    @Test
    fun localStore_crudFlowWorksWithoutFirebase() = runBlocking {
        val tempDir = Files.createTempDirectory("formia_local_store_test").toFile()
        try {
            val draftStore = LocalDraftStore(tempDir)
            val store = LocalCadProjectStore(draftStore)
            val userId = LocalCadProjectStore.LOCAL_USER_ID

            assertTrue(store.observeProjects(userId).first().isEmpty())

            val starterObjects = StarterScenes.chamferedBracketObjects()
            val createdId = store.createProject(
                userId = userId,
                name = "Local Bracket",
                shadingMode = ShadingMode.MATCAP,
                matcapPreset = MatcapPreset.BRASS,
                gridSnap = true,
                orthographic = false,
                objects = starterObjects,
            ).getOrThrow()

            val projects = store.observeProjects(userId).first()
            assertEquals(1, projects.size)
            assertEquals(createdId, projects.first().id)
            assertEquals("Local Bracket", projects.first().name)
            assertEquals(starterObjects.size.toLong(), projects.first().objectCount)

            val loadedObjects = store.loadProjectObjects(userId, projects.first()).getOrThrow()
            assertEquals(starterObjects.size, loadedObjects.size)

            val updatedBox = CadObjectDescriptor(
                objId = "added_box",
                name = "Added Block",
                kind = CadKind.BOX,
                width = 4.2f,
            )
            store.saveProjectScene(
                userId = userId,
                projectId = createdId,
                name = "Local Bracket v2",
                shadingMode = ShadingMode.SHADED,
                matcapPreset = MatcapPreset.TITANIUM,
                gridSnap = false,
                orthographic = true,
                objects = loadedObjects + updatedBox,
            ).getOrThrow()

            val updatedProject = store.observeProject(userId, createdId).first()
            assertNotNull(updatedProject)
            assertEquals("Local Bracket v2", updatedProject!!.name)
            assertEquals(ShadingMode.SHADED, updatedProject.parsedShadingMode())
            assertTrue(updatedProject.orthographic)
            assertEquals((starterObjects.size + 1).toLong(), updatedProject.objectCount)

            store.renameProject(userId, createdId, "Renamed Local Scene").getOrThrow()
            val renamed = store.observeProject(userId, createdId).first()
            assertEquals("Renamed Local Scene", renamed?.name)

            val copyId = store.duplicateProject(userId, renamed!!).getOrThrow()
            val afterDup = store.observeProjects(userId).first()
            assertEquals(2, afterDup.size)
            val dupProj = afterDup.first { it.id == copyId }
            assertEquals("Renamed Local Scene Copy", dupProj.name)
            assertEquals(updatedProject.objectCount, dupProj.objectCount)

            store.deleteProject(userId, createdId).getOrThrow()
            assertNull(store.observeProject(userId, createdId).first())
            assertEquals(1, store.observeProjects(userId).first().size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun localDraftStore_overlappingSavesFromTwoStoresKeepOneCompleteDraft() {
        val tempDir = Files.createTempDirectory("formia_draft_race_test").toFile()
        val firstStore = LocalDraftStore(tempDir)
        val secondStore = LocalDraftStore(tempDir)
        val executor = Executors.newFixedThreadPool(2)
        try {
            repeat(50) { round ->
                val start = CountDownLatch(1)
                val futures = listOf(
                    executor.submit {
                        start.await()
                        firstStore.saveDraft(raceDraft(round, writer = 0))
                    },
                    executor.submit {
                        start.await()
                        secondStore.saveDraft(raceDraft(round, writer = 1))
                    },
                )
                start.countDown()
                futures.forEach { it.get(10, TimeUnit.SECONDS) }

                val loaded = firstStore.loadDraft(RACE_USER, RACE_PROJECT)
                assertNotNull("Round $round left an unreadable draft", loaded)
                assertEquals("Round $round changed the object list", 1, loaded!!.objects.size)
                val expectedVertexCount = when (loaded.name) {
                    "writer_a" -> 20_000
                    "writer_b" -> 40_000
                    else -> throw AssertionError("Round $round loaded unexpected draft ${loaded.name}")
                }
                val object0 = loaded.objects.single()
                assertEquals(
                    "Round $round mixed bytes from both writers",
                    expectedVertexCount * 3,
                    object0.bakedVertices.size,
                )
                assertEquals(object0.bakedVertices.last(), ((expectedVertexCount * 3 - 1) % 113) * 0.25f, 1e-6f)
                assertTrue(
                    "Round $round left a temp file behind",
                    tempDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") },
                )
            }
        } finally {
            executor.shutdownNow()
            tempDir.deleteRecursively()
        }
    }

    private fun raceDraft(round: Int, writer: Int): LocalCadDraft {
        val name = if (writer == 0) "writer_a" else "writer_b"
        val vertexCount = if (writer == 0) 20_000 else 40_000
        val vertices = List(vertexCount * 3) { idx -> (idx % 113) * 0.25f }
        return LocalCadDraft(
            userId = RACE_USER,
            projectId = RACE_PROJECT,
            name = name,
            shadingMode = ShadingMode.MATCAP,
            matcapPreset = MatcapPreset.TITANIUM,
            gridSnap = true,
            orthographic = false,
            baseCloudRevision = "rev_$name",
            hasUnsyncedChanges = writer == 0,
            savedAtMs = round.toLong() * 2 + writer,
            objects = listOf(
                CadObjectDescriptor(
                    objId = "race_box",
                    name = "Race Box $name",
                    kind = CadKind.BOX,
                    width = if (writer == 0) 2f else 4f,
                    bakedVertices = vertices,
                ),
            ),
        )
    }

    private companion object {
        const val RACE_USER = "race_user"
        const val RACE_PROJECT = "race_project"
    }
}
