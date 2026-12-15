package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadKernelMath
import com.example.cad.CadUnits
import com.example.cad.GeometryKernel
import com.example.cad.KotlinDeterministicKernel
import com.example.cad.MeshBuilder
import com.example.cad.ParametricFeatureEvaluator
import com.example.cad.SketchConstraintSolver
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.CadSceneCodec
import com.example.data.FeatureOpKind
import com.example.data.ParametricFeatureSpec
import com.example.data.SketchConstraint
import com.example.data.SketchConstraintKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import kotlin.math.abs
import kotlin.math.sqrt

class SketchConstraintAndParametricTest {

    @Test
    fun cadUnits_convertsFormatsAndParsesMillimeters() {
        assertEquals(10f, CadUnits.UNITS_TO_MM, 1e-5f)
        assertEquals(25f, CadUnits.toMm(2.5f), 1e-4f)
        assertEquals(2.5f, CadUnits.fromMm(25f), 1e-4f)
        assertEquals("25.0 mm", CadUnits.formatMm(2.5f, decimals = 1))
        assertEquals(42.5f, CadUnits.parseMmInput("42.5 mm")!!, 1e-4f)
        assertEquals(30f, CadUnits.parseMmInput("3 cm")!!, 1e-4f)
        assertEquals(1500f, CadUnits.parseMmInput("1.5 m")!!, 1e-4f)
        assertEquals(12f, CadUnits.parseMmInput("12")!!, 1e-4f)
    }

    @Test
    fun sketchConstraintSolver_enforcesHorizontalVerticalEqualPerpendicularAndFixedLength() {
        val poly = CadObjectDescriptor(
            objId = "sk_poly",
            name = "Profile",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPoints = listOf(
                0.0f, 0.0f,
                2.0f, 0.45f,
                2.3f, 1.8f,
                0.1f, 1.5f,
            ),
            sketchConstraints = listOf(
                SketchConstraint(id = "c1", kind = SketchConstraintKind.HORIZONTAL, edgeA = 0),
                SketchConstraint(id = "c2", kind = SketchConstraintKind.PERPENDICULAR, edgeA = 0, edgeB = 1),
                SketchConstraint(id = "c3", kind = SketchConstraintKind.FIXED_LENGTH, edgeA = 0, targetMm = 30f),
                SketchConstraint(id = "c4", kind = SketchConstraintKind.EQUAL_LENGTH, edgeA = 0, edgeB = 1),
            ),
        )

        val solved = SketchConstraintSolver.solve(poly, iterations = 48)
        val pts = solved.sketchPoints
        assertEquals(8, pts.size)

        val dx0 = pts[2] - pts[0]
        val dy0 = pts[3] - pts[1]
        val len0 = sqrt(dx0 * dx0 + dy0 * dy0)
        assertTrue("Edge 0 should be horizontal, dy=$dy0", abs(dy0) < 0.08f)
        assertEquals(3.0f, len0, 0.15f)

        val dx1 = pts[4] - pts[2]
        val dy1 = pts[5] - pts[3]
        val len1 = sqrt(dx1 * dx1 + dy1 * dy1)
        val dot = (dx0 * dx1 + dy0 * dy1) / (len0 * len1)
        assertTrue("Edges 0 and 1 should be nearly perpendicular, dot=$dot", abs(dot) < 0.12f)
        assertEquals(len0, len1, 0.25f)

        val vPoly = CadObjectDescriptor(
            objId = "sk_vert",
            name = "VertProfile",
            kind = CadKind.SKETCH_POLYLINE,
            sketchPoints = listOf(0f, 0f, 1f, 0f, 1.4f, 1.2f, 0f, 1.2f),
            sketchConstraints = listOf(
                SketchConstraint(id = "cv", kind = SketchConstraintKind.VERTICAL, edgeA = 1),
            ),
        )
        val vSolved = SketchConstraintSolver.solve(vPoly, iterations = 16)
        assertEquals(vSolved.sketchPoints[2], vSolved.sketchPoints[4], 1e-4f)

        val circle = CadObjectDescriptor(
            objId = "sk_circle",
            name = "Circle",
            kind = CadKind.SKETCH_CIRCLE,
            radius = 1.0f,
            sketchConstraints = listOf(
                SketchConstraint(id = "cr", kind = SketchConstraintKind.FIXED_RADIUS, targetMm = 25f),
            ),
        )
        val solvedCircle = SketchConstraintSolver.solve(circle)
        assertEquals(2.5f, solvedCircle.radius, 1e-4f)
    }

    @Test
    fun cadSceneCodec_v2RoundTripsConstraintsAndNestedParametricTreeAndReadsV1() {
        val childOpA = CadObjectDescriptor(
            objId = "src_a",
            name = "Base Box",
            kind = CadKind.BOX,
            width = 3f,
            height = 2f,
            depth = 2f,
        )
        val childOpB = CadObjectDescriptor(
            objId = "src_b",
            name = "Cut Cylinder",
            kind = CadKind.CYLINDER,
            radius = 0.6f,
            height = 3f,
        )
        val boolNode = CadObjectDescriptor(
            objId = "bool_1",
            name = "Drilled Block",
            kind = CadKind.CSG_RESULT,
            parametricSpec = ParametricFeatureSpec(
                featureId = "feat_bool_1",
                opKind = FeatureOpKind.BOOLEAN,
                operationName = "DIFFERENCE",
                paramA = 0f,
                paramB = 0f,
                axis = "Y",
                count = 1,
                suppressed = false,
                sourceOperands = listOf(childOpA, childOpB),
            ),
        )
        val sketch = CadObjectDescriptor(
            objId = "sk_1",
            name = "Sketch",
            kind = CadKind.SKETCH_RECT,
            width = 4f,
            depth = 2f,
            sketchConstraints = listOf(
                SketchConstraint(id = "c_len", kind = SketchConstraintKind.FIXED_LENGTH, edgeA = 0, targetMm = 40f),
                SketchConstraint(id = "c_eq", kind = SketchConstraintKind.EQUAL_LENGTH, edgeA = 0, edgeB = 1),
            ),
        )

        val chunks = CadSceneCodec.encodeToChunks(listOf(boolNode, sketch))
        assertTrue(chunks.isNotEmpty())
        val decoded = CadSceneCodec.decodeFromChunks(chunks)
        assertEquals(2, decoded.size)

        val dBool = decoded[0]
        assertNotNull(dBool.parametricSpec)
        assertEquals("feat_bool_1", dBool.parametricSpec!!.featureId)
        assertEquals(FeatureOpKind.BOOLEAN, dBool.parametricSpec!!.opKind)
        assertEquals("DIFFERENCE", dBool.parametricSpec!!.operationName)
        assertEquals(2, dBool.parametricSpec!!.sourceOperands.size)
        assertEquals("src_a", dBool.parametricSpec!!.sourceOperands[0].objId)

        val dSketch = decoded[1]
        assertEquals(2, dSketch.sketchConstraints.size)
        assertEquals(SketchConstraintKind.FIXED_LENGTH, dSketch.sketchConstraints[0].kind)
        assertEquals(40f, dSketch.sketchConstraints[0].targetMm, 1e-4f)

        val v1Real = buildV1BoxBinary("v1_box", "Legacy Box")
        val decodedV1 = CadSceneCodec.deserializeObjectsBinary(v1Real)
        assertEquals(1, decodedV1.size)
        assertEquals("v1_box", decodedV1[0].objId)
        assertEquals("Legacy Box", decodedV1[0].name)
        assertTrue(decodedV1[0].sketchConstraints.isEmpty())
        assertNull(decodedV1[0].parametricSpec)
    }

    @Test
    fun parametricFeatureEvaluator_recomputesEditsSuppressesAndUnpacksOperands() = runBlocking {
        val kernel: GeometryKernel = KotlinDeterministicKernel
        val boxA = CadObjectDescriptor(objId = "a", name = "Block", kind = CadKind.BOX, width = 3f, height = 3f, depth = 3f)
        val boxB = CadObjectDescriptor(objId = "b", name = "Cutter", kind = CadKind.BOX, width = 1.4f, height = 4f, depth = 1.4f)

        val initialSpec = ParametricFeatureSpec(
            featureId = "feat_cut_1",
            opKind = FeatureOpKind.BOOLEAN,
            operationName = "DIFFERENCE",
            sourceOperands = listOf(boxA, boxB),
        )
        val initialMesh = kernel.booleanOperation(
            MeshBuilder.buildMesh(boxA),
            MeshBuilder.buildMesh(boxB),
            BooleanOperation.DIFFERENCE,
            "res_1",
            "Cutout",
            0xFF38BDF8L,
        )!!.copy(parametricSpec = initialSpec)

        val initialVol = CadKernelMath.signedVolumeMm3(MeshBuilder.buildMesh(initialMesh))
        assertTrue("Cutout should have less volume than 27000 mm3, was $initialVol", initialVol < 23_000f)

        val suppressedObj = ParametricFeatureEvaluator.recompute(
            target = initialMesh,
            updatedSpec = initialSpec.copy(suppressed = true),
            kernel = kernel,
        )
        assertNotNull(suppressedObj)
        assertTrue(suppressedObj!!.parametricSpec!!.suppressed)
        val suppressedVol = CadKernelMath.signedVolumeMm3(MeshBuilder.buildMesh(suppressedObj))
        assertEquals(27_000f, suppressedVol, 120f)

        val unionObj = ParametricFeatureEvaluator.recompute(
            target = suppressedObj,
            updatedSpec = initialSpec.copy(operationName = "UNION", suppressed = false),
            kernel = kernel,
        )
        assertNotNull(unionObj)
        assertFalse(unionObj!!.parametricSpec!!.suppressed)
        val unionVol = CadKernelMath.signedVolumeMm3(MeshBuilder.buildMesh(unionObj))
        assertTrue("Union should exceed base block volume 27000 mm3, was $unionVol", unionVol > 28_000f)

        val unpacked = ParametricFeatureEvaluator.unpackSourceOperands(unionObj)
        assertEquals(2, unpacked.size)
        assertEquals("a", unpacked[0].objId)
        assertEquals("b", unpacked[1].objId)
        assertTrue(unpacked.all { it.visible })
        assertEquals(CadKind.BOX, suppressedObj.kind)
    }

    @Test
    fun parametricFeatureEvaluator_recomputesNestedTreeRecursivelyFromRootParameters() = runBlocking {
        val kernel: GeometryKernel = KotlinDeterministicKernel
        val rootBoxV1 = CadObjectDescriptor(
            objId = "root_box",
            name = "Base",
            kind = CadKind.BOX,
            width = 4f,
            height = 4f,
            depth = 4f,
        )
        val rootBoxV2 = rootBoxV1.copy(width = 6f, height = 4f, depth = 4f)

        val staleShell = kernel.hollowShellOperation(
            mesh = MeshBuilder.buildMesh(rootBoxV1),
            wallThicknessUnits = 0.4f,
            resultId = "nested_shell",
            resultName = "Shell",
            colorHex = 0xFF38BDF8L,
        )!!.copy(
            parametricSpec = ParametricFeatureSpec(
                featureId = "feat_shell",
                opKind = FeatureOpKind.SHELL,
                paramA = 4f,
                sourceOperands = listOf(rootBoxV2),
            )
        )

        val arraySpec = ParametricFeatureSpec(
            featureId = "feat_array",
            opKind = FeatureOpKind.PATTERN_LINEAR,
            axis = "X",
            count = 2,
            paramA = 80f,
            sourceOperands = listOf(staleShell),
        )
        val topTarget = CadObjectDescriptor(
            objId = "top_array",
            name = "Array",
            kind = CadKind.CSG_RESULT,
            parametricSpec = arraySpec,
        )

        val recomputed = ParametricFeatureEvaluator.recompute(topTarget, arraySpec, kernel)
        assertNotNull(recomputed)
        val mesh = MeshBuilder.buildMesh(recomputed!!)
        // Recomputing nested shell with updated root width=60mm must exceed stale 40mm shell bounds along X.
        val updatedShellInSpec = recomputed.parametricSpec!!.sourceOperands.first()
        val updatedShellMesh = MeshBuilder.buildMesh(updatedShellInSpec)
        val spanX = updatedShellMesh.boundsMax.x - updatedShellMesh.boundsMin.x
        assertTrue("Expected nested shell width ~6.0 units from rootBoxV2, got $spanX", spanX in 5.8f..6.2f)
        assertTrue("Expected 2-instance array volume > single shell", CadKernelMath.signedVolumeMm3(mesh) > CadKernelMath.signedVolumeMm3(updatedShellMesh) * 1.8f)
    }

    private fun buildV1BoxBinary(objId: String, name: String): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeInt(0x464D4331)
            out.writeInt(1)
            out.writeInt(1)
            out.writeUTF(objId)
            out.writeUTF(name)
            out.writeUTF(CadKind.BOX.id)
            out.writeBoolean(false) // parentId
            out.writeBoolean(false) // collapsed
            out.writeFloat(0f); out.writeFloat(1f); out.writeFloat(0f) // pos
            out.writeFloat(0f); out.writeFloat(0f); out.writeFloat(0f) // rot
            out.writeFloat(1f); out.writeFloat(1f); out.writeFloat(1f) // scale
            out.writeFloat(2f); out.writeFloat(2f); out.writeFloat(2f) // w h d
            out.writeFloat(0.5f) // radius
            out.writeFloat(1f) // extrudeHeight
            out.writeFloat(0f) // filletRadius
            out.writeFloat(0f) // chamferAmount
            out.writeFloat(360f) // revolveAngleDeg
            out.writeUTF("Y") // revolveAxis
            out.writeUTF("") // sketchText
            out.writeFloat(12f) // textSizeMm
            out.writeFloat(1f) // lightIntensity
            out.writeBoolean(true) // visible
            out.writeBoolean(false) // locked
            out.writeLong(0xFF38BDF8L) // colorHex
            out.writeUTF("XZ") // sketchPlane
            out.writeBoolean(false) // customPlaneFrame
            out.writeInt(0) // sketchPoints
            out.writeInt(0) // surfacingData
            out.writeInt(0) // holeLoops
            out.writeInt(0) // bakedVertices
            out.writeInt(0) // bakedIndices
        }
        return baos.toByteArray()
    }
}
