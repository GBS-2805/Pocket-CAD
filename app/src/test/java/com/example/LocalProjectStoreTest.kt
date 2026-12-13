package com.example

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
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
}
