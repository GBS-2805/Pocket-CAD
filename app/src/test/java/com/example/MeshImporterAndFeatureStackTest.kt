package com.example

import com.example.cad.InterchangeExporters
import com.example.cad.KernelOpOutcome
import com.example.cad.KotlinDeterministicKernel
import com.example.cad.MeshBuilder
import com.example.cad.MeshExporter
import com.example.cad.MeshImporter
import com.example.cad.ParametricFeatureEvaluator
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.FeatureOpKind
import com.example.data.ParametricFeatureSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MeshImporterAndFeatureStackTest {

    private fun sampleBoxScene(): Pair<List<CadObjectDescriptor>, Map<String, com.example.cad.CadMesh>> {
        val box = CadObjectDescriptor(
            objId = "box_1",
            name = "Test Box",
            kind = CadKind.BOX,
            width = 2f,
            height = 3f,
            depth = 4f,
        )
        val mesh = MeshBuilder.buildMesh(box)
        return listOf(box) to mapOf(box.objId to mesh)
    }

    @Test
    fun importBinaryStl_roundTripsExportedSolidAndPreservesBounds() {
        val (objects, meshes) = sampleBoxScene()
        val stlBytes = MeshExporter.generateBinaryStl("Test Box", objects, meshes)

        val outcome = MeshImporter.importFromBytes("bracket_part.stl", stlBytes, objId = "imp_bin")
        assertTrue("Expected success, got $outcome", outcome is KernelOpOutcome.Success)
        val imported = (outcome as KernelOpOutcome.Success).value

        assertEquals("Binary STL", imported.formatLabel)
        assertEquals(12, imported.triangleCount)
        assertTrue("Expected watertight box", imported.isWatertight)
        assertEquals(2f, imported.descriptor.width, 0.01f)
        assertEquals(3f, imported.descriptor.height, 0.01f)
        assertEquals(4f, imported.descriptor.depth, 0.01f)
        assertEquals("bracket part", imported.descriptor.name)
    }

    @Test
    fun importAsciiStl_roundTripsExportedSolid() {
        val (objects, meshes) = sampleBoxScene()
        val asciiStl = MeshExporter.generateStl("Ascii Box", objects, meshes).toByteArray(Charsets.UTF_8)

        val outcome = MeshImporter.importFromBytes("ascii_box.stl", asciiStl, objId = "imp_ascii")
        assertTrue("Expected success, got $outcome", outcome is KernelOpOutcome.Success)
        val imported = (outcome as KernelOpOutcome.Success).value

        assertEquals("ASCII STL", imported.formatLabel)
        assertEquals(12, imported.triangleCount)
        assertTrue(imported.isWatertight)
        assertEquals(2f, imported.descriptor.width, 0.01f)
        assertEquals(3f, imported.descriptor.height, 0.01f)
        assertEquals(4f, imported.descriptor.depth, 0.01f)
    }

    @Test
    fun importObj_roundTripsExportedObjAndSupportsQuadsAndNegativeIndices() {
        val (objects, meshes) = sampleBoxScene()
        val objBytes = MeshExporter.generateObj("Obj Box", objects, meshes).toByteArray(Charsets.UTF_8)

        val roundTrip = MeshImporter.importFromBytes("exported.obj", objBytes, objId = "imp_obj")
        assertTrue("Expected success, got $roundTrip", roundTrip is KernelOpOutcome.Success)
        val imported = (roundTrip as KernelOpOutcome.Success).value
        assertEquals("Wavefront OBJ", imported.formatLabel)
        assertEquals(12, imported.triangleCount)
        assertTrue(imported.isWatertight)

        // Quad face with relative negative indices & texture/normal slashes
        val quadObj = """
            v 0 0 0
            v 20 0 0
            v 20 10 0
            v 0 10 0
            f -4/1/1 -3/2/1 -2/3/1 -1/4/1
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val quadOutcome = MeshImporter.importFromBytes("quad_panel.obj", quadObj, objId = "imp_quad")
        assertTrue("Expected quad success, got $quadOutcome", quadOutcome is KernelOpOutcome.Success)
        val quadResult = (quadOutcome as KernelOpOutcome.Success).value
        assertEquals(2, quadResult.triangleCount)
        assertEquals(2f, quadResult.descriptor.width, 0.01f)
        assertEquals(1f, quadResult.descriptor.height, 0.01f)
    }

    @Test
    fun import3mf_roundTripsExportedArchive() {
        val (objects, meshes) = sampleBoxScene()
        val archiveBytes = InterchangeExporters.generate3mf("ThreeMF Box", objects, meshes)

        val outcome = MeshImporter.importFromBytes("housing.3mf", archiveBytes, objId = "imp_3mf")
        assertTrue("Expected success, got $outcome", outcome is KernelOpOutcome.Success)
        val imported = (outcome as KernelOpOutcome.Success).value

        assertEquals("3MF", imported.formatLabel)
        assertEquals(12, imported.triangleCount)
        assertTrue(imported.isWatertight)
        assertEquals(2f, imported.descriptor.width, 0.01f)
        assertEquals(3f, imported.descriptor.height, 0.01f)
        assertEquals(4f, imported.descriptor.depth, 0.01f)
    }

    @Test
    fun import_rejectsEmptyMalformedAndOverLimitInputsExplicitly() {
        assertTrue(MeshImporter.importFromBytes("empty.stl", ByteArray(0)) is KernelOpOutcome.Failure)
        assertTrue(MeshImporter.importFromBytes("bad.xyz", "hello".toByteArray()) is KernelOpOutcome.Failure)
        assertTrue(MeshImporter.importFromBytes("corrupt.3mf", "PK\u0003\u0004bad".toByteArray()) is KernelOpOutcome.Failure)

        // Binary STL header claiming more than MAX_IMPORT_TRIANGLES
        val overHeader = ByteBuffer.allocate(84).order(ByteOrder.LITTLE_ENDIAN)
        overHeader.position(80)
        overHeader.putInt(MeshImporter.MAX_IMPORT_TRIANGLES + 10)
        val overOutcome = MeshImporter.importFromBytes("huge.stl", overHeader.array())
        assertTrue("Expected failure on over-limit STL", overOutcome is KernelOpOutcome.Failure)
        val reason = (overOutcome as KernelOpOutcome.Failure).reason
        assertTrue("Expected explicit limit diagnostic, got: $reason", reason.contains("limit"))
    }

    @Test
    fun featureStack_flattensUpdatesReordersAndRemovesSteps() = runBlocking {
        val baseBox = CadObjectDescriptor(
            objId = "base",
            name = "Base Block",
            kind = CadKind.BOX,
            width = 2f,
            height = 2f,
            depth = 2f,
        )
        val step1Spec = ParametricFeatureSpec(
            featureId = "f_shell",
            opKind = FeatureOpKind.SHELL,
            paramA = 2.0f,
            sourceOperands = listOf(baseBox),
        )
        val step1Obj = baseBox.copy(objId = "s1", parametricSpec = step1Spec)

        val step2Spec = ParametricFeatureSpec(
            featureId = "f_mirror",
            opKind = FeatureOpKind.MIRROR,
            axis = "YZ",
            paramA = 0f,
            paramB = 1f,
            sourceOperands = listOf(step1Obj),
        )
        val step2Obj = step1Obj.copy(objId = "s2", parametricSpec = step2Spec)

        val step3Spec = ParametricFeatureSpec(
            featureId = "f_pat",
            opKind = FeatureOpKind.PATTERN_LINEAR,
            axis = "X",
            count = 2,
            paramA = 30f,
            sourceOperands = listOf(step2Obj),
        )
        val rootObj = step2Obj.copy(objId = "s3", name = "Multi Stack", parametricSpec = step3Spec)

        // Flatten bottom-up (earliest -> latest)
        val chain = ParametricFeatureEvaluator.flattenFeatureChain(rootObj)
        assertEquals(3, chain.size)
        assertEquals("f_shell", chain[0].spec.featureId)
        assertEquals("f_mirror", chain[1].spec.featureId)
        assertEquals("f_pat", chain[2].spec.featureId)
        assertTrue(chain.all { it.isSingleOperand })

        // Update deep step parameter (shell wall 2mm -> 3mm)
        val updatedSpec = ParametricFeatureEvaluator.updateFeatureInChain(step3Spec, "f_shell") { s ->
            s.copy(paramA = 3.0f)
        }
        val updatedChain = ParametricFeatureEvaluator.flattenFeatureChain(rootObj.copy(parametricSpec = updatedSpec))
        assertEquals(3.0f, updatedChain[0].spec.paramA, 1e-4f)

        // Reorder: move f_mirror UP (swap with f_pat)
        val reordered = ParametricFeatureEvaluator.moveFeatureInChain(updatedSpec, "f_mirror", moveUp = true)
        assertNotNull(reordered)
        val reorderedChain = ParametricFeatureEvaluator.flattenFeatureChain(rootObj.copy(parametricSpec = reordered))
        assertEquals(listOf("f_shell", "f_pat", "f_mirror"), reorderedChain.map { it.spec.featureId })

        // Remove middle step (f_pat) and recompute cleanly
        val afterDelete = ParametricFeatureEvaluator.removeFeatureFromChain(
            rootObj.copy(parametricSpec = reordered),
            "f_pat",
        )
        val deletedTarget = requireNotNull(afterDelete)
        val postDeleteChain = ParametricFeatureEvaluator.flattenFeatureChain(deletedTarget)
        assertEquals(listOf("f_shell", "f_mirror"), postDeleteChain.map { it.spec.featureId })

        val rebuilt = ParametricFeatureEvaluator.recomputeWithOutcome(
            target = deletedTarget,
            updatedSpec = requireNotNull(deletedTarget.parametricSpec),
            kernel = KotlinDeterministicKernel,
        )
        assertTrue("Expected recompute success, got $rebuilt", rebuilt is KernelOpOutcome.Success)
        val rebuiltObj = (rebuilt as KernelOpOutcome.Success).value
        assertTrue(MeshBuilder.buildMesh(rebuiltObj).triangles.isNotEmpty())
    }
}
