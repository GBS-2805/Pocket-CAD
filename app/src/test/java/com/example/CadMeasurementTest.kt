package com.example

import com.example.cad.BooleanOperation
import com.example.cad.CadCamera
import com.example.cad.CadMeasurement
import com.example.cad.CsgSolver
import com.example.cad.MeasurePick
import com.example.cad.MeasurePickKind
import com.example.cad.MeasureTargetMode
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CadMeasurementTest {

    @Test
    fun wallThickness_measuresBoxAndHollowCsgBracketAccurately() {
        val box = CadObjectDescriptor(
            objId = "box1",
            name = "Box",
            kind = CadKind.BOX,
            width = 2.0f,
            height = 1.6f,
            depth = 1.8f,
        )
        val boxMesh = MeshBuilder.buildMesh(box)
        val topThickness = CadMeasurement.computeWallThickness(
            mesh = boxMesh,
            hitPoint = Vec3(0f, 0.8f, 0f),
            faceNormal = Vec3(0f, 1f, 0f),
        )
        assertNotNull(topThickness)
        assertEquals(16.0f, topThickness!!.second, 0.2f)

        // Subtract a centered cylinder of radius 0.5 from the 2.0x2.0x2.0 box -> wall thickness = (1.0 - 0.5) * 10 = 5.0 mm
        val outer = MeshBuilder.buildMesh(
            CadObjectDescriptor(objId = "a", kind = CadKind.BOX, width = 2f, height = 2f, depth = 2f)
        )
        val bore = MeshBuilder.buildMesh(
            CadObjectDescriptor(objId = "b", kind = CadKind.CYLINDER, radius = 0.5f, height = 3f)
        )
        val hollow = CsgSolver.execute(outer, bore, BooleanOperation.DIFFERENCE, "h1", "Hollow", 0xFF94A3B8L)
        assertNotNull(hollow)
        val hollowMesh = MeshBuilder.buildMesh(hollow!!)
        val wall = CadMeasurement.computeWallThickness(
            mesh = hollowMesh,
            hitPoint = Vec3(1.0f, 0f, 0f),
            faceNormal = Vec3(1f, 0f, 0f),
        )
        assertNotNull(wall)
        assertEquals(5.0f, wall!!.second, 0.35f)
    }

    @Test
    fun evaluate_computesDistancesFaceAnglesAndThreePointCornerAngles() {
        val faceA = MeasurePick(
            objId = "b",
            objName = "Box",
            kind = MeasurePickKind.FACE,
            point = Vec3(0f, 1f, 0f),
            normal = Vec3(0f, 1f, 0f),
            wallThicknessMm = 20f,
        )
        val faceB = MeasurePick(
            objId = "b",
            objName = "Box",
            kind = MeasurePickKind.FACE,
            point = Vec3(1f, 0f, 0f),
            normal = Vec3(1f, 0f, 0f),
            wallThicknessMm = 20f,
        )
        val orthoReadout = CadMeasurement.evaluate(listOf(faceA, faceB))!!
        assertEquals(90f, orthoReadout.angleDeg!!, 0.1f)
        assertEquals(14.14f, orthoReadout.distanceMm!!, 0.1f)

        // Opposite parallel faces: 180 deg and 20 mm gap
        val faceBottom = faceA.copy(point = Vec3(0f, -1f, 0f), normal = Vec3(0f, -1f, 0f))
        val parallelReadout = CadMeasurement.evaluate(listOf(faceA, faceBottom))!!
        assertEquals(180f, parallelReadout.angleDeg!!, 0.1f)
        assertEquals(20f, parallelReadout.planeClearanceMm!!, 0.1f)

        // 3-Point corner angle: 90 degrees at origin
        val p1 = MeasurePick("b", "Box", MeasurePickKind.VERTEX, Vec3(1f, 0f, 0f))
        val p2 = MeasurePick("b", "Box", MeasurePickKind.VERTEX, Vec3(0f, 0f, 0f))
        val p3 = MeasurePick("b", "Box", MeasurePickKind.VERTEX, Vec3(0f, 1.5f, 0f))
        val angle3 = CadMeasurement.evaluate(listOf(p1, p2, p3))!!
        assertEquals(90f, angle3.angleDeg!!, 0.1f)
        assertEquals(10f, angle3.legABMm!!, 0.1f)
        assertEquals(15f, angle3.legBCMm!!, 0.1f)
    }

    @Test
    fun pickTarget_snapsProjectedVertexAndHitsFaceOnViewport() {
        val box = CadObjectDescriptor(
            objId = "box1",
            name = "Box",
            kind = CadKind.BOX,
            posY = 1f,
            width = 2f,
            height = 2f,
            depth = 2f,
        )
        val meshes = mapOf(box.objId to MeshBuilder.buildMesh(box))
        val camera = CadCamera()
        val w = 1080f
        val h = 1920f

        val corner = Vec3(1f, 2f, 1f)
        val sp = camera.project(corner, w, h)
        assertTrue(sp.visible)

        val vPick = CadMeasurement.pickTarget(sp.x, sp.y, w, h, camera, listOf(box), meshes, MeasureTargetMode.VERTEX, 2.5f)
        assertNotNull(vPick)
        assertEquals(MeasurePickKind.VERTEX, vPick!!.kind)
        assertEquals(0f, (vPick.point - corner).length(), 0.02f)

        val faceCenter = camera.project(Vec3(0f, 2f, 0f), w, h)
        val fPick = CadMeasurement.pickTarget(faceCenter.x, faceCenter.y, w, h, camera, listOf(box), meshes, MeasureTargetMode.FACE, 2.5f)
        assertNotNull(fPick)
        assertEquals(MeasurePickKind.FACE, fPick!!.kind)
        assertNotNull(fPick.wallThicknessMm)
        assertEquals(20f, fPick.wallThicknessMm!!, 0.3f)
    }
}
