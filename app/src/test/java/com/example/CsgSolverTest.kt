package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadMesh
import com.example.cad.CadTriangle
import com.example.cad.CsgSolver
import com.example.cad.KernelOpOutcome
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CsgSolverTest {

    private val boxA = CadObjectDescriptor(
        objId = "a",
        name = "Box A",
        kind = CadKind.BOX,
        posX = 0f,
        posY = 1f,
        posZ = 0f,
        width = 2f,
        height = 2f,
        depth = 2f,
    )

    private val boxB = CadObjectDescriptor(
        objId = "b",
        name = "Box B",
        kind = CadKind.BOX,
        posX = 1f,
        posY = 1f,
        posZ = 0f,
        width = 2f,
        height = 2f,
        depth = 2f,
    )

    private val disjointBox = CadObjectDescriptor(
        objId = "c",
        name = "Far Box",
        kind = CadKind.BOX,
        posX = 8f,
        posY = 1f,
        posZ = 0f,
        width = 2f,
        height = 2f,
        depth = 2f,
    )

    @Test
    fun unionDifferenceIntersect_overlappingSolidsProduceValidMeshes() {
        val meshA = MeshBuilder.buildMesh(boxA)
        val meshB = MeshBuilder.buildMesh(boxB)

        val union = CsgSolver.execute(meshA, meshB, BooleanOperation.UNION, "u1", "Union", 0xFF94A3B8L)
        assertNotNull(union)
        val unionMesh = MeshBuilder.buildMesh(union!!)
        assertTrue(unionMesh.triangles.isNotEmpty())
        assertTrue("Union width ${union.width} should span ~3.0", union.width in 2.9f..3.1f)

        val diff = CsgSolver.execute(meshA, meshB, BooleanOperation.DIFFERENCE, "d1", "Cut", 0xFF94A3B8L)
        assertNotNull(diff)
        val diffMesh = MeshBuilder.buildMesh(diff!!)
        assertTrue(diffMesh.triangles.isNotEmpty())
        assertTrue("Difference width ${diff.width} should be ~1.0", diff.width in 0.9f..1.1f)

        val inter = CsgSolver.execute(meshA, meshB, BooleanOperation.INTERSECT, "i1", "Int", 0xFF94A3B8L)
        assertNotNull(inter)
        val interMesh = MeshBuilder.buildMesh(inter!!)
        assertTrue(interMesh.triangles.isNotEmpty())
        assertTrue("Intersect width ${inter.width} should be ~1.0", inter.width in 0.9f..1.1f)
    }

    @Test
    fun booleanWithCurvedCylinderAndDisjointGuard_worksCleanly() {
        val cyl = CadObjectDescriptor(
            objId = "cyl",
            name = "Cyl",
            kind = CadKind.CYLINDER,
            posX = 0f,
            posY = 1f,
            posZ = 0f,
            radius = 0.7f,
            height = 2.6f,
        )
        val meshA = MeshBuilder.buildMesh(boxA)
        val meshCyl = MeshBuilder.buildMesh(cyl)
        val meshFar = MeshBuilder.buildMesh(disjointBox)

        val cut = CsgSolver.execute(meshA, meshCyl, BooleanOperation.DIFFERENCE, "c1", "BoxCut", 0xFF94A3B8L)
        assertNotNull(cut)
        assertTrue(MeshBuilder.buildMesh(cut!!).triangles.size > 12)

        assertNull(CsgSolver.execute(meshA, meshFar, BooleanOperation.INTERSECT, "i2", "Empty", 0xFF94A3B8L))
        assertNull(CsgSolver.execute(meshA, meshFar, BooleanOperation.DIFFERENCE, "d2", "Empty", 0xFF94A3B8L))
    }

    @Test
    fun oversizedFallbackBoolean_failsWithExplicitDiagnosticInsteadOfSilentTruncation() {
        val unitBox = MeshBuilder.buildMesh(makeBox(w = 0.2f, h = 0.2f, d = 0.2f))
        fun makeBoxRow(count: Int, yOffset: Float): CadMesh {
            val tris = ArrayList<CadTriangle>(count * unitBox.triangles.size)
            var minV = Vec3(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
            var maxV = Vec3(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
            for (i in 0 until count) {
                val delta = Vec3(i * 0.5f, yOffset, 0f)
                for (tri in unitBox.triangles) {
                    val v0 = tri.v0 + delta
                    val v1 = tri.v1 + delta
                    val v2 = tri.v2 + delta
                    tris.add(CadTriangle(v0, v1, v2, tri.normal))
                    minV = Vec3.min(minV, Vec3.min(v0, Vec3.min(v1, v2)))
                    maxV = Vec3.max(maxV, Vec3.max(v0, Vec3.max(v1, v2)))
                }
            }
            return CadMesh(tris, emptyList(), minV, maxV)
        }

        // 1,100 distinct cubes * 12 tris = 13,200 tris each -> 26,400 tris union > 24,000 limit
        val meshA = makeBoxRow(count = 1_100, yOffset = 0f)
        val meshB = makeBoxRow(count = 1_100, yOffset = 5f)

        val outcome = CsgSolver.executeWithOutcome(meshA, meshB, BooleanOperation.UNION, "u_big", "Big", 0xFF94A3B8L)
        assertTrue("Expected Failure for >24,000 triangles, got $outcome", outcome is KernelOpOutcome.Failure)
        val reason = (outcome as KernelOpOutcome.Failure).reason
        assertTrue("Diagnostic should mention limit, was: $reason", reason.contains("limit", ignoreCase = true))
    }

    private fun makeBox(w: Float, h: Float, d: Float) = CadObjectDescriptor(
        objId = "unit",
        name = "Unit",
        kind = CadKind.BOX,
        width = w,
        height = h,
        depth = d,
    )
}

