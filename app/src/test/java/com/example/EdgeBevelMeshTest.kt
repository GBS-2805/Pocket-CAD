package com.example

import com.example.cad.MeshBuilder
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeBevelMeshTest {

    @Test
    fun filletAndChamfer_produceHigherDetailValidMeshesAcrossPrimitives() {
        val kinds = listOf(
            CadObjectDescriptor(objId = "b", kind = CadKind.BOX, width = 2f, height = 2f, depth = 2f),
            CadObjectDescriptor(objId = "cy", kind = CadKind.CYLINDER, radius = 1f, height = 2f),
            CadObjectDescriptor(objId = "co", kind = CadKind.CONE, radius = 1f, height = 2f),
            CadObjectDescriptor(objId = "ex", kind = CadKind.SKETCH_RECT, width = 2f, depth = 2f, extrudeHeight = 1.6f),
        )

        for (base in kinds) {
            val plain = MeshBuilder.buildMesh(base)
            val filleted = MeshBuilder.buildMesh(base.copy(filletRadius = 0.25f, chamferAmount = 0f))
            val chamfered = MeshBuilder.buildMesh(base.copy(filletRadius = 0f, chamferAmount = 0.25f))

            assertTrue("${base.kind} filleted should have more triangles than plain", filleted.triangles.size > plain.triangles.size)
            assertTrue("${base.kind} chamfered should have more triangles than plain", chamfered.triangles.size > plain.triangles.size)
            assertTrue("${base.kind} filleted should have more triangles than chamfered", filleted.triangles.size > chamfered.triangles.size)
            assertTrue("${base.kind} filleted should have valid crease edges", filleted.edges.isNotEmpty())
            assertTrue("${base.kind} chamfered should have valid crease edges", chamfered.edges.isNotEmpty())
        }
    }
}
