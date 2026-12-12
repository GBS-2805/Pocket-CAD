package com.example.cad

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.PrecisionAmber
import com.example.viewmodel.CadTool
import com.example.viewmodel.TransformAxis
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

enum class GizmoHandle {
    NONE,
    AXIS_X,
    AXIS_Y,
    AXIS_Z,
    PLANE_XY,
    PLANE_XZ,
    PLANE_YZ,
    CENTER,
}

object CadGizmo {

    fun gizmoWorldSize(camera: CadCamera): Float =
        (camera.distance * 0.22f).coerceIn(1.1f, 3.6f)

    fun hitTest(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        camera: CadCamera,
        center: Vec3,
        tool: CadTool,
        density: Float = 2.5f,
    ): GizmoHandle {
        if (tool != CadTool.MOVE && tool != CadTool.ROTATE && tool != CadTool.SCALE) {
            return GizmoHandle.NONE
        }
        val origin = camera.project(center, width, height)
        if (!origin.visible) return GizmoHandle.NONE

        val tap = Offset(screenX, screenY)
        val originOff = Offset(origin.x, origin.y)
        val distCenter = (tap - originOff).getDistance()
        val dScale = density.coerceIn(1.5f, 4f)

        if (tool != CadTool.ROTATE && distCenter <= 16f * dScale) {
            return GizmoHandle.CENTER
        }

        val size = gizmoWorldSize(camera)

        if (tool == CadTool.MOVE) {
            // Check planar squares (positioned around 0.36 * size)
            val pFrac = size * 0.36f
            val planes = listOf(
                GizmoHandle.PLANE_XZ to (center + Vec3(pFrac, 0f, pFrac)),
                GizmoHandle.PLANE_XY to (center + Vec3(pFrac, pFrac, 0f)),
                GizmoHandle.PLANE_YZ to (center + Vec3(0f, pFrac, pFrac)),
            )
            var bestPlane = GizmoHandle.NONE
            var bestPlaneDist = 18f * dScale
            for ((handle, worldPt) in planes) {
                val sp = camera.project(worldPt, width, height)
                if (!sp.visible) continue
                val d = (tap - Offset(sp.x, sp.y)).getDistance()
                if (d < bestPlaneDist) {
                    bestPlaneDist = d
                    bestPlane = handle
                }
            }
            if (bestPlane != GizmoHandle.NONE) return bestPlane
        }

        if (tool == CadTool.ROTATE) {
            val ringRadius = size * 0.92f
            val rings = listOf(
                Triple(GizmoHandle.AXIS_X, Vec3.UNIT_Y, Vec3.UNIT_Z),
                Triple(GizmoHandle.AXIS_Y, Vec3.UNIT_X, Vec3.UNIT_Z),
                Triple(GizmoHandle.AXIS_Z, Vec3.UNIT_X, Vec3.UNIT_Y),
            )
            var bestRing = GizmoHandle.NONE
            var bestRingDist = 19f * dScale
            val segs = 32
            for ((handle, uAxis, vAxis) in rings) {
                var prev: ScreenPoint? = null
                for (i in 0..segs) {
                    val a = (i.toFloat() / segs) * (2f * PI.toFloat())
                    val pt = center + uAxis * (cos(a) * ringRadius) + vAxis * (sin(a) * ringRadius)
                    val sp = camera.project(pt, width, height)
                    val pPrev = prev
                    if (pPrev != null && pPrev.visible && sp.visible) {
                        val d = pointToSegmentDist(tap, Offset(pPrev.x, pPrev.y), Offset(sp.x, sp.y))
                        if (d < bestRingDist) {
                            bestRingDist = d
                            bestRing = handle
                        }
                    }
                    prev = sp
                }
            }
            if (bestRing != GizmoHandle.NONE) return bestRing
            return if (distCenter <= 16f * dScale) GizmoHandle.CENTER else GizmoHandle.NONE
        }

        // MOVE & SCALE axis handles (check segment from 18% out to 108% past tip so endcaps are easy to grab)
        val axes = listOf(
            GizmoHandle.AXIS_X to Vec3.UNIT_X,
            GizmoHandle.AXIS_Y to Vec3.UNIT_Y,
            GizmoHandle.AXIS_Z to Vec3.UNIT_Z,
        )
        var bestAxis = GizmoHandle.NONE
        var bestAxisDist = 20f * dScale
        for ((handle, dir) in axes) {
            val startSp = camera.project(center + dir * (size * 0.16f), width, height)
            val tip = camera.project(center + dir * (size * 1.06f), width, height)
            if (!startSp.visible || !tip.visible) continue
            val d = pointToSegmentDist(tap, Offset(startSp.x, startSp.y), Offset(tip.x, tip.y))
            if (d < bestAxisDist) {
                bestAxisDist = d
                bestAxis = handle
            }
        }
        return bestAxis
    }

    fun DrawScope.drawTransformGizmo(
        camera: CadCamera,
        w: Float,
        h: Float,
        center: Vec3,
        activeTool: CadTool,
        activeAxis: TransformAxis,
        activeHandle: GizmoHandle,
        gridSnap: Boolean = true,
        moveSnapMm: Float = 2.5f,
        rotateSnapDeg: Float = 15f,
        snapIndicator: SnapIndicator? = null,
    ) {
        val origin = camera.project(center, w, h)
        if (!origin.visible) return
        val originOff = Offset(origin.x, origin.y)
        val size = gizmoWorldSize(camera)

        if (activeHandle != GizmoHandle.NONE || snapIndicator != null) {
            drawSnapAxisGuides(
                camera = camera,
                w = w,
                h = h,
                center = center,
                size = size,
                activeTool = activeTool,
                activeHandle = activeHandle,
                gridSnap = gridSnap,
                moveSnapMm = moveSnapMm,
                rotateSnapDeg = rotateSnapDeg,
                snapIndicator = snapIndicator,
            )
        }

        when (activeTool) {
            CadTool.MOVE -> drawMoveGizmo(camera, w, h, center, originOff, size, activeAxis, activeHandle)
            CadTool.ROTATE -> drawRotateGizmo(camera, w, h, center, originOff, size, activeAxis, activeHandle)
            CadTool.SCALE -> drawScaleGizmo(camera, w, h, center, originOff, size, activeAxis, activeHandle)
            else -> Unit
        }
    }

    private fun DrawScope.drawSnapAxisGuides(
        camera: CadCamera,
        w: Float,
        h: Float,
        center: Vec3,
        size: Float,
        activeTool: CadTool,
        activeHandle: GizmoHandle,
        gridSnap: Boolean,
        moveSnapMm: Float,
        rotateSnapDeg: Float,
        snapIndicator: SnapIndicator?,
    ) {
        val d = density.coerceAtLeast(1f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(7f * d, 5f * d), 0f)

        fun drawInfiniteAxisLine(axisVec: Vec3, color: Color, showGridTicks: Boolean) {
            val raySpan = 12f
            val pA = camera.project(center - axisVec * raySpan, w, h)
            val pB = camera.project(center + axisVec * raySpan, w, h)
            if (pA.visible && pB.visible) {
                drawLine(
                    color = color.copy(alpha = 0.72f),
                    start = Offset(pA.x, pA.y),
                    end = Offset(pB.x, pB.y),
                    strokeWidth = 1.8f * d,
                    cap = StrokeCap.Round,
                    pathEffect = dash,
                )
            } else {
                val pMid = camera.project(center, w, h)
                val pPos = camera.project(center + axisVec * (size * 2.4f), w, h)
                val pNeg = camera.project(center - axisVec * (size * 2.4f), w, h)
                if (pMid.visible && pPos.visible) {
                    drawLine(color.copy(alpha = 0.72f), Offset(pMid.x, pMid.y), Offset(pPos.x, pPos.y), 1.8f * d, pathEffect = dash)
                }
                if (pMid.visible && pNeg.visible) {
                    drawLine(color.copy(alpha = 0.72f), Offset(pMid.x, pMid.y), Offset(pNeg.x, pNeg.y), 1.8f * d, pathEffect = dash)
                }
            }

            if (showGridTicks && gridSnap && moveSnapMm > 0f) {
                val stepUnits = (moveSnapMm / 10f).coerceAtLeast(0.1f)
                val perpWorld = if (abs(axisVec.y) < 0.9f) Vec3.UNIT_Y else Vec3.UNIT_X
                val maxSteps = (3.0f / stepUnits).toInt().coerceIn(2, 14)
                for (i in -maxSteps..maxSteps) {
                    if (i == 0) continue
                    val tickCenter = center + axisVec * (i * stepUnits)
                    val t0 = camera.project(tickCenter - perpWorld * 0.08f, w, h)
                    val t1 = camera.project(tickCenter + perpWorld * 0.08f, w, h)
                    if (t0.visible && t1.visible) {
                        drawLine(
                            color = color.copy(alpha = if (i % 2 == 0) 0.8f else 0.45f),
                            start = Offset(t0.x, t0.y),
                            end = Offset(t1.x, t1.y),
                            strokeWidth = (if (i % 2 == 0) 1.6f else 1.1f) * d,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }

        val lockedAxis = snapIndicator?.axis
        when (activeTool) {
            CadTool.MOVE, CadTool.SCALE -> {
                val showX = activeHandle == GizmoHandle.AXIS_X ||
                    activeHandle == GizmoHandle.PLANE_XY ||
                    activeHandle == GizmoHandle.PLANE_XZ ||
                    lockedAxis == TransformAxis.X
                val showY = activeHandle == GizmoHandle.AXIS_Y ||
                    activeHandle == GizmoHandle.PLANE_XY ||
                    activeHandle == GizmoHandle.PLANE_YZ ||
                    lockedAxis == TransformAxis.Y
                val showZ = activeHandle == GizmoHandle.AXIS_Z ||
                    activeHandle == GizmoHandle.PLANE_XZ ||
                    activeHandle == GizmoHandle.PLANE_YZ ||
                    lockedAxis == TransformAxis.Z
                val ticks = activeTool == CadTool.MOVE
                if (showX) drawInfiniteAxisLine(Vec3.UNIT_X, AxisRed, ticks)
                if (showY) drawInfiniteAxisLine(Vec3.UNIT_Y, AxisGreen, ticks)
                if (showZ) drawInfiniteAxisLine(Vec3.UNIT_Z, AxisBlue, ticks)
            }
            CadTool.ROTATE -> {
                val (axisVec, uAxis, vAxis, col) = when (activeHandle) {
                    GizmoHandle.AXIS_X -> Quadruple(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, AxisRed)
                    GizmoHandle.AXIS_Z -> Quadruple(Vec3.UNIT_Z, Vec3.UNIT_X, Vec3.UNIT_Y, AxisBlue)
                    else -> Quadruple(Vec3.UNIT_Y, Vec3.UNIT_X, Vec3.UNIT_Z, AxisGreen)
                }
                drawInfiniteAxisLine(axisVec, col, false)
                if (gridSnap && rotateSnapDeg >= 5f) {
                    val ringR = size * 0.92f
                    val innerR = ringR * 0.89f
                    val outerR = ringR * 1.07f
                    var deg = 0f
                    while (deg < 360f) {
                        val rad = deg * (PI.toFloat() / 180f)
                        val dir = uAxis * cos(rad) + vAxis * sin(rad)
                        val p0 = camera.project(center + dir * innerR, w, h)
                        val p1 = camera.project(center + dir * outerR, w, h)
                        if (p0.visible && p1.visible) {
                            drawLine(
                                color = col.copy(alpha = 0.8f),
                                start = Offset(p0.x, p0.y),
                                end = Offset(p1.x, p1.y),
                                strokeWidth = 1.6f * d,
                                cap = StrokeCap.Round,
                            )
                        }
                        deg += rotateSnapDeg
                    }
                }
            }
            else -> Unit
        }
    }

    private data class Quadruple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun abs(v: Float): Float = kotlin.math.abs(v)

    private fun DrawScope.drawMoveGizmo(
        camera: CadCamera,
        w: Float,
        h: Float,
        center: Vec3,
        originOff: Offset,
        size: Float,
        activeAxis: TransformAxis,
        activeHandle: GizmoHandle,
    ) {
        val d = density.coerceAtLeast(1f)
        // Planar handles
        val pMin = size * 0.22f
        val pMax = size * 0.48f
        val planes = listOf(
            Triple(
                GizmoHandle.PLANE_XZ,
                AxisGreen,
                listOf(
                    center + Vec3(pMin, 0f, pMin),
                    center + Vec3(pMax, 0f, pMin),
                    center + Vec3(pMax, 0f, pMax),
                    center + Vec3(pMin, 0f, pMax),
                ),
            ),
            Triple(
                GizmoHandle.PLANE_XY,
                AxisBlue,
                listOf(
                    center + Vec3(pMin, pMin, 0f),
                    center + Vec3(pMax, pMin, 0f),
                    center + Vec3(pMax, pMax, 0f),
                    center + Vec3(pMin, pMax, 0f),
                ),
            ),
            Triple(
                GizmoHandle.PLANE_YZ,
                AxisRed,
                listOf(
                    center + Vec3(0f, pMin, pMin),
                    center + Vec3(0f, pMax, pMin),
                    center + Vec3(0f, pMax, pMax),
                    center + Vec3(0f, pMin, pMax),
                ),
            ),
        )

        for ((handle, col, pts) in planes) {
            val sp = pts.map { camera.project(it, w, h) }
            if (sp.any { !it.visible }) continue
            val selected = activeHandle == handle
            val path = Path().apply {
                moveTo(sp[0].x, sp[0].y)
                lineTo(sp[1].x, sp[1].y)
                lineTo(sp[2].x, sp[2].y)
                lineTo(sp[3].x, sp[3].y)
                close()
            }
            drawPath(path, col.copy(alpha = if (selected) 0.48f else 0.18f))
            drawPath(
                path,
                col.copy(alpha = if (selected) 1f else 0.68f),
                style = Stroke(width = (if (selected) 2.2f else 1.2f) * d, join = StrokeJoin.Round),
            )
        }

        // Axis arrows
        val axes = listOf(
            Triple(GizmoHandle.AXIS_X, TransformAxis.X, Vec3.UNIT_X to AxisRed),
            Triple(GizmoHandle.AXIS_Y, TransformAxis.Y, Vec3.UNIT_Y to AxisGreen),
            Triple(GizmoHandle.AXIS_Z, TransformAxis.Z, Vec3.UNIT_Z to AxisBlue),
        )
        for ((handle, axisEnum, pair) in axes) {
            val (dir, col) = pair
            val tip = camera.project(center + dir * size, w, h)
            if (!tip.visible) continue
            val tipOff = Offset(tip.x, tip.y)
            val isActive = activeHandle == handle || (activeHandle == GizmoHandle.NONE && (activeAxis == axisEnum || activeAxis == TransformAxis.ALL))
            val alpha = if (isActive) 1f else 0.48f

            drawLine(
                color = col.copy(alpha = alpha),
                start = originOff,
                end = tipOff,
                strokeWidth = (if (activeHandle == handle) 4.2f else if (isActive) 2.8f else 1.8f) * d,
                cap = StrokeCap.Round,
            )

            // Arrowhead triangle
            val delta = tipOff - originOff
            val len = delta.getDistance().coerceAtLeast(1f)
            val ux = delta.x / len
            val uy = delta.y / len
            val px = -uy
            val py = ux
            val headLen = (if (activeHandle == handle) 14f else 11f) * d
            val headHalf = (if (activeHandle == handle) 6.5f else 5f) * d
            val arrowTip = tipOff + Offset(ux * 3.5f * d, uy * 3.5f * d)
            val baseCenter = tipOff - Offset(ux * (headLen - 3.5f * d), uy * (headLen - 3.5f * d))
            val arrowPath = Path().apply {
                moveTo(arrowTip.x, arrowTip.y)
                lineTo(baseCenter.x + px * headHalf, baseCenter.y + py * headHalf)
                lineTo(baseCenter.x - px * headHalf, baseCenter.y - py * headHalf)
                close()
            }
            drawPath(arrowPath, col.copy(alpha = alpha))
        }

        // Center free-move sphere
        val centerActive = activeHandle == GizmoHandle.CENTER || activeAxis == TransformAxis.ALL
        drawCircle(
            color = PrecisionAmber.copy(alpha = if (centerActive) 0.35f else 0.16f),
            radius = (if (activeHandle == GizmoHandle.CENTER) 11f else 8f) * d,
            center = originOff,
        )
        drawCircle(
            color = if (activeHandle == GizmoHandle.CENTER) ElectricCyan else PrecisionAmber,
            radius = 5.2f * d,
            center = originOff,
        )
    }

    private fun DrawScope.drawRotateGizmo(
        camera: CadCamera,
        w: Float,
        h: Float,
        center: Vec3,
        originOff: Offset,
        size: Float,
        activeAxis: TransformAxis,
        activeHandle: GizmoHandle,
    ) {
        val d = density.coerceAtLeast(1f)
        val (_, _, forward) = camera.basis()
        val eye = camera.eyePosition()
        val ringRadius = size * 0.92f
        val rings = listOf(
            Triple(GizmoHandle.AXIS_X, TransformAxis.X, Triple(Vec3.UNIT_Y, Vec3.UNIT_Z, AxisRed)),
            Triple(GizmoHandle.AXIS_Y, TransformAxis.Y, Triple(Vec3.UNIT_X, Vec3.UNIT_Z, AxisGreen)),
            Triple(GizmoHandle.AXIS_Z, TransformAxis.Z, Triple(Vec3.UNIT_X, Vec3.UNIT_Y, AxisBlue)),
        )

        val segs = 36
        for ((handle, axisEnum, info) in rings) {
            val (uAxis, vAxis, col) = info
            val isActive = activeHandle == handle || (activeHandle == GizmoHandle.NONE && (activeAxis == axisEnum || activeAxis == TransformAxis.ALL))
            val baseAlpha = if (activeHandle == handle) 1f else if (isActive) 0.92f else 0.42f
            val strokeW = (if (activeHandle == handle) 3.8f else if (isActive) 2.5f else 1.5f) * d

            var prevPt: Vec3? = null
            var prevSp: ScreenPoint? = null
            for (i in 0..segs) {
                val a = (i.toFloat() / segs) * (2f * PI.toFloat())
                val pt = center + uAxis * (cos(a) * ringRadius) + vAxis * (sin(a) * ringRadius)
                val sp = camera.project(pt, w, h)
                val pPt = prevPt
                val pSp = prevSp
                if (pPt != null && pSp != null && pSp.visible && sp.visible) {
                    val mid = (pPt + pt) * 0.5f
                    val toEye = if (camera.orthographic) -forward else (eye - mid)
                    val facing = (mid - center).dot(toEye) >= 0f
                    val segAlpha = if (facing) baseAlpha else baseAlpha * 0.3f
                    drawLine(
                        color = col.copy(alpha = segAlpha),
                        start = Offset(pSp.x, pSp.y),
                        end = Offset(sp.x, sp.y),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
                prevPt = pt
                prevSp = sp
            }
        }

        drawCircle(
            color = PrecisionAmber.copy(alpha = 0.9f),
            radius = 4.5f * d,
            center = originOff,
        )
    }

    private fun DrawScope.drawScaleGizmo(
        camera: CadCamera,
        w: Float,
        h: Float,
        center: Vec3,
        originOff: Offset,
        size: Float,
        activeAxis: TransformAxis,
        activeHandle: GizmoHandle,
    ) {
        val d = density.coerceAtLeast(1f)
        val axes = listOf(
            Triple(GizmoHandle.AXIS_X, TransformAxis.X, Vec3.UNIT_X to AxisRed),
            Triple(GizmoHandle.AXIS_Y, TransformAxis.Y, Vec3.UNIT_Y to AxisGreen),
            Triple(GizmoHandle.AXIS_Z, TransformAxis.Z, Vec3.UNIT_Z to AxisBlue),
        )
        for ((handle, axisEnum, pair) in axes) {
            val (dir, col) = pair
            val tip = camera.project(center + dir * size, w, h)
            if (!tip.visible) continue
            val tipOff = Offset(tip.x, tip.y)
            val isActive = activeHandle == handle || (activeHandle == GizmoHandle.NONE && (activeAxis == axisEnum || activeAxis == TransformAxis.ALL))
            val alpha = if (isActive) 1f else 0.48f

            drawLine(
                color = col.copy(alpha = alpha),
                start = originOff,
                end = tipOff,
                strokeWidth = (if (activeHandle == handle) 4.0f else if (isActive) 2.7f else 1.7f) * d,
                cap = StrokeCap.Round,
            )

            val boxHalf = (if (activeHandle == handle) 6.5f else 5.0f) * d
            drawRect(
                color = col.copy(alpha = alpha),
                topLeft = Offset(tipOff.x - boxHalf, tipOff.y - boxHalf),
                size = Size(boxHalf * 2f, boxHalf * 2f),
            )
            drawRect(
                color = Color(0xFF0A0D14).copy(alpha = alpha),
                topLeft = Offset(tipOff.x - boxHalf, tipOff.y - boxHalf),
                size = Size(boxHalf * 2f, boxHalf * 2f),
                style = Stroke(width = 1.2f * d),
            )
        }

        val centerActive = activeHandle == GizmoHandle.CENTER || activeAxis == TransformAxis.ALL
        val cHalf = (if (activeHandle == GizmoHandle.CENTER) 6.8f else 5.2f) * d
        drawRect(
            color = if (activeHandle == GizmoHandle.CENTER) ElectricCyan else PrecisionAmber.copy(alpha = if (centerActive) 1f else 0.72f),
            topLeft = Offset(originOff.x - cHalf, originOff.y - cHalf),
            size = Size(cHalf * 2f, cHalf * 2f),
        )
    }

    private fun pointToSegmentDist(p: Offset, a: Offset, b: Offset): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-3f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY)
    }
}
