package com.example

import androidx.compose.ui.geometry.Offset
import com.example.cad.CadCamera
import com.example.cad.CadGizmo
import com.example.cad.CadGizmoMath
import com.example.cad.GizmoHandle
import com.example.cad.SnapKind
import com.example.cad.Vec3
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.viewmodel.CadTool
import com.example.viewmodel.TransformAxis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CadGizmoMathTest {

    private val camera = CadCamera(
        yawDeg = 42f,
        pitchDeg = 28f,
        distance = 9.5f,
        target = Vec3(0f, 0.5f, 0f),
    )

    private val box = CadObjectDescriptor(
        objId = "box_1",
        name = "Box 1",
        kind = CadKind.BOX,
        posX = 0f,
        posY = 0.8f,
        posZ = 0f,
    )

    @Test
    fun hitTest_detectsCenterAxisPlaneAndMiss() {
        val w = 1080f
        val h = 1920f
        val center = Vec3(box.posX, box.posY, box.posZ)
        val size = CadGizmo.gizmoWorldSize(camera)

        val originSp = camera.project(center, w, h)
        assertEquals(
            GizmoHandle.CENTER,
            CadGizmo.hitTest(originSp.x, originSp.y, w, h, camera, center, CadTool.MOVE, density = 2.5f),
        )

        val xTip = camera.project(center + Vec3.UNIT_X * (size * 0.78f), w, h)
        assertEquals(
            GizmoHandle.AXIS_X,
            CadGizmo.hitTest(xTip.x, xTip.y, w, h, camera, center, CadTool.MOVE, density = 2.5f),
        )

        val xzPlane = camera.project(center + Vec3(size * 0.36f, 0f, size * 0.36f), w, h)
        assertEquals(
            GizmoHandle.PLANE_XZ,
            CadGizmo.hitTest(xzPlane.x, xzPlane.y, w, h, camera, center, CadTool.MOVE, density = 2.5f),
        )

        // Far corner should miss gizmo so camera orbit works
        assertEquals(
            GizmoHandle.NONE,
            CadGizmo.hitTest(30f, 30f, w, h, camera, center, CadTool.MOVE, density = 2.5f),
        )
    }

    @Test
    fun moveAxis_snapsToDiscreteMmIncrements() {
        val w = 1080f
        val h = 1920f
        val center = Vec3(box.posX, box.posY, box.posZ)
        val size = CadGizmo.gizmoWorldSize(camera)
        val p0 = camera.project(center, w, h)
        val p1 = camera.project(center + Vec3.UNIT_X * size, w, h)
        val downPos = Offset(p0.x, p0.y)
        val currPos = Offset(p1.x, p1.y)

        val res = CadGizmoMath.applyDrag(
            startObj = box,
            center = center,
            handle = GizmoHandle.AXIS_X,
            tool = CadTool.MOVE,
            camera = camera,
            downPos = downPos,
            currentPos = currPos,
            viewportW = w,
            viewportH = h,
            gridSnap = true,
            moveSnapMm = 5f, // 0.5 scene units
            rotateSnapDeg = 15f,
            scaleSnapStep = 0.25f,
        )

        // Result X delta must be an exact multiple of 0.5f (5 mm)
        val remainder = abs((res.descriptor.posX * 2f) - kotlin.math.round(res.descriptor.posX * 2f))
        assertTrue("Expected posX=${res.descriptor.posX} to snap to 0.5 increments", remainder < 1e-4f)
        assertEquals(box.posY, res.descriptor.posY, 1e-4f)
        assertEquals(box.posZ, res.descriptor.posZ, 1e-4f)
    }

    @Test
    fun rotateAndScale_snapToConfiguredIncrements() {
        val w = 1080f
        val h = 1920f
        val center = Vec3(box.posX, box.posY, box.posZ)
        val origin = camera.project(center, w, h)

        val rotRes = CadGizmoMath.applyDrag(
            startObj = box,
            center = center,
            handle = GizmoHandle.AXIS_Y,
            tool = CadTool.ROTATE,
            camera = camera,
            downPos = Offset(origin.x + 120f, origin.y),
            currentPos = Offset(origin.x + 85f, origin.y + 85f),
            viewportW = w,
            viewportH = h,
            gridSnap = true,
            moveSnapMm = 2.5f,
            rotateSnapDeg = 45f,
            scaleSnapStep = 0.25f,
        )
        val rotRem = abs(rotRes.descriptor.rotY % 45f)
        assertTrue("Expected rotY=${rotRes.descriptor.rotY} to be multiple of 45", rotRem < 1e-3f || abs(rotRem - 45f) < 1e-3f)

        val scaleRes = CadGizmoMath.applyDrag(
            startObj = box,
            center = center,
            handle = GizmoHandle.CENTER,
            tool = CadTool.SCALE,
            camera = camera,
            downPos = Offset(origin.x, origin.y),
            currentPos = Offset(origin.x + 65f, origin.y - 25f),
            viewportW = w,
            viewportH = h,
            gridSnap = true,
            moveSnapMm = 2.5f,
            rotateSnapDeg = 15f,
            scaleSnapStep = 0.25f,
        )
        val scaleSteps = scaleRes.descriptor.scaleX * 4f
        assertTrue(
            "Expected scaleX=${scaleRes.descriptor.scaleX} to snap to 0.25x steps",
            abs(scaleSteps - kotlin.math.round(scaleSteps)) < 1e-4f,
        )
        assertEquals(scaleRes.descriptor.scaleX, scaleRes.descriptor.scaleY, 1e-4f)
        assertEquals(scaleRes.descriptor.scaleX, scaleRes.descriptor.scaleZ, 1e-4f)
    }

    @Test
    fun moveAxisAndFreeDrag_snapToTargetVerticesAndAxes() {
        val w = 1080f
        val h = 1920f
        val center = Vec3(box.posX, box.posY, box.posZ)
        val p0 = camera.project(center, w, h)
        val targetVertex = Vec3(1.13f, 0.8f, 0f)
        val pTarget = camera.project(targetVertex, w, h)

        val axisRes = CadGizmoMath.applyDrag(
            startObj = box,
            center = center,
            handle = GizmoHandle.AXIS_X,
            tool = CadTool.MOVE,
            camera = camera,
            downPos = Offset(p0.x, p0.y),
            currentPos = Offset(pTarget.x - 3f, pTarget.y),
            viewportW = w,
            viewportH = h,
            gridSnap = true,
            moveSnapMm = 5f,
            rotateSnapDeg = 15f,
            scaleSnapStep = 0.25f,
            vertexSnap = true,
            axisSnapEnabled = true,
            snapTargetVertices = listOf(targetVertex),
            sourceAnchors = listOf(center),
        )
        assertEquals(1.13f, axisRes.descriptor.posX, 0.02f)
        val axisSnap = axisRes.snapIndicator
        assertNotNull(axisSnap)
        assertEquals(SnapKind.VERTEX, axisSnap!!.kind)
        assertEquals(TransformAxis.X, axisSnap.axis)

        // Free-move drag predominantly along X should lock perpendicular Y and Z drift to zero
        val pRight = camera.project(center + Vec3(0.95f, 0.02f, 0.02f), w, h)
        val freeRes = CadGizmoMath.applyDrag(
            startObj = box,
            center = center,
            handle = GizmoHandle.CENTER,
            tool = CadTool.MOVE,
            camera = camera,
            downPos = Offset(p0.x, p0.y),
            currentPos = Offset(pRight.x, pRight.y),
            viewportW = w,
            viewportH = h,
            gridSnap = true,
            moveSnapMm = 2.5f,
            rotateSnapDeg = 15f,
            scaleSnapStep = 0.25f,
            vertexSnap = false,
            axisSnapEnabled = true,
        )
        val freeSnap = freeRes.snapIndicator
        assertNotNull(freeSnap)
        assertEquals(TransformAxis.X, freeSnap!!.axis)
        assertEquals(box.posY, freeRes.descriptor.posY, 1e-4f)
        assertEquals(box.posZ, freeRes.descriptor.posZ, 1e-4f)
    }
}
