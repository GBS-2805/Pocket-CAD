package com.example

import com.example.cad.MeshBuilder
import com.example.cad.OutlinerFilter
import com.example.cad.SceneHierarchy
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.StarterScenes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneHierarchyTest {

    @Test
    fun starterScene_flattensPrimitivesLightsAndGroupsWithDepth() {
        val objs = StarterScenes.chamferedBracketObjects()
        val rows = SceneHierarchy.flattenTree(objs, OutlinerFilter.ALL)

        assertEquals(objs.size, rows.size)
        val groupRow = rows.first { it.obj.kind == CadKind.GROUP }
        assertEquals(0, groupRow.depth)
        assertTrue(groupRow.hasChildren)
        assertEquals(3, groupRow.childCount)

        val childRows = rows.filter { it.obj.parentId == groupRow.obj.objId }
        assertEquals(3, childRows.size)
        assertTrue(childRows.all { it.depth == 1 })

        val lightRow = rows.first { it.obj.kind == CadKind.LIGHT }
        assertEquals(0, lightRow.depth)
    }

    @Test
    fun collapsedGroup_hidesChildrenInAllView_butFiltersStillDiscoverMatchingNodes() {
        val objs = listOf(
            CadObjectDescriptor(objId = "g1", name = "Assembly", kind = CadKind.GROUP, collapsed = true),
            CadObjectDescriptor(objId = "b1", name = "Plate", kind = CadKind.BOX, parentId = "g1"),
            CadObjectDescriptor(objId = "l1", name = "Rim Light", kind = CadKind.LIGHT, parentId = "g1"),
            CadObjectDescriptor(objId = "c1", name = "Pin", kind = CadKind.CYLINDER),
        )

        val allRows = SceneHierarchy.flattenTree(objs, OutlinerFilter.ALL)
        assertEquals(listOf("g1", "c1"), allRows.map { it.obj.objId })

        val primitiveRows = SceneHierarchy.flattenTree(objs, OutlinerFilter.PRIMITIVES)
        assertEquals(listOf("b1", "c1"), primitiveRows.map { it.obj.objId })

        val lightRows = SceneHierarchy.flattenTree(objs, OutlinerFilter.LIGHTS)
        assertEquals(listOf("l1"), lightRows.map { it.obj.objId })

        val groupRows = SceneHierarchy.flattenTree(objs, OutlinerFilter.GROUPS)
        assertEquals(listOf("g1"), groupRows.map { it.obj.objId })
    }

    @Test
    fun visibilityAndLock_inheritFromParentGroups_andCycleCheckGuardsDescendants() {
        val objs = listOf(
            CadObjectDescriptor(objId = "gRoot", name = "Root", kind = CadKind.GROUP, visible = false, locked = true),
            CadObjectDescriptor(objId = "gSub", name = "Sub", kind = CadKind.GROUP, parentId = "gRoot", visible = true),
            CadObjectDescriptor(objId = "box", name = "Part", kind = CadKind.BOX, parentId = "gSub", visible = true),
        )
        val byId = objs.associateBy { it.objId }

        assertFalse(SceneHierarchy.isEffectivelyVisible(byId.getValue("gSub"), byId))
        assertFalse(SceneHierarchy.isEffectivelyVisible(byId.getValue("box"), byId))
        assertTrue(SceneHierarchy.isEffectivelyLocked(byId.getValue("box"), byId))

        assertTrue(SceneHierarchy.wouldCreateCycle("gRoot", "gRoot", byId))
        assertTrue(SceneHierarchy.wouldCreateCycle("gRoot", "gSub", byId))
        assertFalse(SceneHierarchy.wouldCreateCycle("gSub", null, byId))
        assertEquals(setOf("gSub", "box"), SceneHierarchy.descendantIds("gRoot", objs))
    }

    @Test
    fun lightAndGroupDescriptors_roundTripFirestoreAndBuildSafeMeshes() {
        val light = CadObjectDescriptor(
            objId = "l_key",
            name = "Warm Key",
            kind = CadKind.LIGHT,
            parentId = "g_studio",
            posX = 2.5f,
            posY = 4.0f,
            posZ = 1.5f,
            lightIntensity = 1.45f,
            colorHex = 0xFFFFE4B5L,
        )
        val group = CadObjectDescriptor(
            objId = "g_studio",
            name = "Studio Rig",
            kind = CadKind.GROUP,
            collapsed = true,
        )

        val parsedLight = CadObjectDescriptor.fromFirestoreMap(light.toFirestoreMap())
        val parsedGroup = CadObjectDescriptor.fromFirestoreMap(group.toFirestoreMap())

        assertEquals(CadKind.LIGHT, parsedLight.kind)
        assertEquals("g_studio", parsedLight.parentId)
        assertEquals(1.45f, parsedLight.lightIntensity, 1e-4f)
        assertEquals(CadKind.GROUP, parsedGroup.kind)
        assertTrue(parsedGroup.collapsed)

        val lightMesh = MeshBuilder.buildMesh(parsedLight)
        assertTrue(lightMesh.triangles.isEmpty())
        assertEquals(3, lightMesh.edges.size)
        assertEquals(2.5f, lightMesh.center.x, 1e-4f)

        val groupMesh = MeshBuilder.buildMesh(parsedGroup)
        assertTrue(groupMesh.triangles.isEmpty())
        assertTrue(groupMesh.edges.isEmpty())
    }
}
