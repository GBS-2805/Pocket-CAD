package com.example.cad

import androidx.compose.ui.geometry.Offset
import com.example.data.CadObjectDescriptor
import com.example.viewmodel.CadTool
import com.example.viewmodel.TransformAxis
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.round

enum class SnapKind {
    GRID,
    VERTEX,
    AXIS_ALIGN,
}

data class SnapIndicator(
    val kind: SnapKind,
    val axis: TransformAxis,
    val anchorPoint: Vec3,
    val targetPoint: Vec3,
    val label: String,
)

data class GizmoTransformResult(
    val descriptor: CadObjectDescriptor,
    val deltaLabel: String,
    val snapIndicator: SnapIndicator? = null,
)

object CadGizmoMath {

    fun collectMoveAnchors(mesh: CadMesh?, fallbackCenter: Vec3): List<Vec3> {
        if (mesh == null) return listOf(fallbackCenter)
        val bMin = mesh.boundsMin
        val bMax = mesh.boundsMax
        val c = mesh.center
        return listOf(
            c,
            Vec3(bMin.x, bMin.y, bMin.z),
            Vec3(bMax.x, bMin.y, bMin.z),
            Vec3(bMin.x, bMax.y, bMin.z),
            Vec3(bMax.x, bMax.y, bMin.z),
            Vec3(bMin.x, bMin.y, bMax.z),
            Vec3(bMax.x, bMin.y, bMax.z),
            Vec3(bMin.x, bMax.y, bMax.z),
            Vec3(bMax.x, bMax.y, bMax.z),
        )
    }

    fun applyDrag(
        startObj: CadObjectDescriptor,
        center: Vec3,
        handle: GizmoHandle,
        tool: CadTool,
        camera: CadCamera,
        downPos: Offset,
        currentPos: Offset,
        viewportW: Float,
        viewportH: Float,
        gridSnap: Boolean,
        moveSnapMm: Float,
        rotateSnapDeg: Float,
        scaleSnapStep: Float,
        vertexSnap: Boolean = false,
        axisSnapEnabled: Boolean = true,
        snapTargetVertices: List<Vec3> = emptyList(),
        sourceAnchors: List<Vec3> = listOf(center),
    ): GizmoTransformResult {
        fun snap(value: Float, step: Float): Float =
            if (gridSnap && step > 0f) round(value / step) * step else value

        val screenDelta = currentPos - downPos
        val gizmoSize = CadGizmo.gizmoWorldSize(camera)
        val (right, up, forward) = camera.basis()
        val fallbackWorldScale = camera.distance * 0.0022f
        val anchors = if (sourceAnchors.isNotEmpty()) sourceAnchors else listOf(center)
        val vtxTol = (camera.distance * 0.028f).coerceIn(0.14f, 0.36f)

        return when (tool) {
            CadTool.MOVE -> {
                val stepUnits = moveSnapMm / 10f
                when (handle) {
                    GizmoHandle.AXIS_X, GizmoHandle.AXIS_Y, GizmoHandle.AXIS_Z -> {
                        val axisVec = axisVector(handle)
                        val axisEnum = axisTransform(handle)
                        val axisChar = axisLabel(handle)
                        val p0 = camera.project(center, viewportW, viewportH)
                        val p1 = camera.project(center + axisVec * gizmoSize, viewportW, viewportH)
                        val rawUnits = if (p0.visible && p1.visible) {
                            val sVec = Offset(p1.x - p0.x, p1.y - p0.y)
                            val sLen = sVec.getDistance()
                            if (sLen > 6f) {
                                val projPx = (screenDelta.x * sVec.x + screenDelta.y * sVec.y) / sLen
                                projPx * (gizmoSize / sLen)
                            } else {
                                val wDelta = right * (screenDelta.x * fallbackWorldScale) -
                                    up * (screenDelta.y * fallbackWorldScale)
                                wDelta.dot(axisVec)
                            }
                        } else {
                            0f
                        }

                        var snappedIndicator: SnapIndicator? = null
                        val dUnits = if (vertexSnap && snapTargetVertices.isNotEmpty()) {
                            val vtxMatch = findAxisVertexSnap(
                                axisVec = axisVec,
                                rawDelta = rawUnits,
                                anchors = anchors,
                                targets = snapTargetVertices,
                                tolerance = vtxTol,
                            )
                            if (vtxMatch != null) {
                                val (matchedDelta, anchorPt, targetPt) = vtxMatch
                                val movedAnchor = anchorPt + axisVec * matchedDelta
                                val isDirectVertex = (targetPt - movedAnchor).length() < 0.06f
                                snappedIndicator = SnapIndicator(
                                    kind = if (isDirectVertex) SnapKind.VERTEX else SnapKind.AXIS_ALIGN,
                                    axis = axisEnum,
                                    anchorPoint = movedAnchor,
                                    targetPoint = targetPt,
                                    label = if (isDirectVertex) "VTX $axisChar" else "ALIGN $axisChar",
                                )
                                matchedDelta
                            } else {
                                snap(rawUnits, stepUnits)
                            }
                        } else {
                            snap(rawUnits, stepUnits)
                        }

                        if (snappedIndicator == null) {
                            snappedIndicator = SnapIndicator(
                                kind = if (gridSnap) SnapKind.GRID else SnapKind.AXIS_ALIGN,
                                axis = axisEnum,
                                anchorPoint = center + axisVec * dUnits,
                                targetPoint = center + axisVec * dUnits,
                                label = if (gridSnap) {
                                    "GRID ${formatStepMm(moveSnapMm)} · $axisChar"
                                } else {
                                    "AXIS $axisChar"
                                },
                            )
                        }

                        val updated = when (handle) {
                            GizmoHandle.AXIS_X -> startObj.copy(posX = startObj.posX + dUnits)
                            GizmoHandle.AXIS_Y -> startObj.copy(posY = startObj.posY + dUnits)
                            else -> startObj.copy(posZ = startObj.posZ + dUnits)
                        }
                        val label = String.format(Locale.US, "Δ%s %+.1f mm", axisChar, dUnits * 10f)
                        GizmoTransformResult(updated, label, snappedIndicator)
                    }

                    GizmoHandle.PLANE_XZ, GizmoHandle.PLANE_XY, GizmoHandle.PLANE_YZ -> {
                        val normal = when (handle) {
                            GizmoHandle.PLANE_XZ -> Vec3.UNIT_Y
                            GizmoHandle.PLANE_XY -> Vec3.UNIT_Z
                            else -> Vec3.UNIT_X
                        }
                        val hitStart = intersectArbitraryPlane(camera, downPos.x, downPos.y, viewportW, viewportH, center, normal)
                        val hitCurr = intersectArbitraryPlane(camera, currentPos.x, currentPos.y, viewportW, viewportH, center, normal)
                        val rawWorld = if (hitStart != null && hitCurr != null &&
                            (hitCurr - hitStart).length() < camera.distance * 8f
                        ) {
                            hitCurr - hitStart
                        } else {
                            right * (screenDelta.x * fallbackWorldScale) - up * (screenDelta.y * fallbackWorldScale)
                        }

                        val planeMaskX = handle != GizmoHandle.PLANE_YZ
                        val planeMaskY = handle != GizmoHandle.PLANE_XZ
                        val planeMaskZ = handle != GizmoHandle.PLANE_XY

                        var dx = if (planeMaskX) snap(rawWorld.x, stepUnits) else 0f
                        var dy = if (planeMaskY) snap(rawWorld.y, stepUnits) else 0f
                        var dz = if (planeMaskZ) snap(rawWorld.z, stepUnits) else 0f
                        var indicator: SnapIndicator? = null

                        if (vertexSnap && snapTargetVertices.isNotEmpty()) {
                            val match = findPlaneVertexSnap(
                                rawWorld = rawWorld,
                                maskX = planeMaskX,
                                maskY = planeMaskY,
                                maskZ = planeMaskZ,
                                anchors = anchors,
                                targets = snapTargetVertices,
                                tolerance = vtxTol,
                            )
                            if (match != null) {
                                dx = if (planeMaskX) match.delta.x else 0f
                                dy = if (planeMaskY) match.delta.y else 0f
                                dz = if (planeMaskZ) match.delta.z else 0f
                                val movedAnchor = match.anchor + Vec3(dx, dy, dz)
                                indicator = SnapIndicator(
                                    kind = SnapKind.VERTEX,
                                    axis = TransformAxis.ALL,
                                    anchorPoint = movedAnchor,
                                    targetPoint = match.target,
                                    label = "VTX SNAP",
                                )
                            } else if (axisSnapEnabled) {
                                // Check single-axis alignment along each enabled plane axis
                                if (planeMaskX) {
                                    findAxisVertexSnap(Vec3.UNIT_X, rawWorld.x, anchors, snapTargetVertices, vtxTol * 0.85f)
                                        ?.let { (dX, anc, tgt) ->
                                            dx = dX
                                            indicator = SnapIndicator(
                                                kind = SnapKind.AXIS_ALIGN,
                                                axis = TransformAxis.X,
                                                anchorPoint = anc + Vec3(dx, dy, dz),
                                                targetPoint = tgt,
                                                label = "ALIGN X",
                                            )
                                        }
                                }
                                if (indicator == null && planeMaskY) {
                                    findAxisVertexSnap(Vec3.UNIT_Y, rawWorld.y, anchors, snapTargetVertices, vtxTol * 0.85f)
                                        ?.let { (dY, anc, tgt) ->
                                            dy = dY
                                            indicator = SnapIndicator(
                                                kind = SnapKind.AXIS_ALIGN,
                                                axis = TransformAxis.Y,
                                                anchorPoint = anc + Vec3(dx, dy, dz),
                                                targetPoint = tgt,
                                                label = "ALIGN Y",
                                            )
                                        }
                                }
                                if (indicator == null && planeMaskZ) {
                                    findAxisVertexSnap(Vec3.UNIT_Z, rawWorld.z, anchors, snapTargetVertices, vtxTol * 0.85f)
                                        ?.let { (dZ, anc, tgt) ->
                                            dz = dZ
                                            indicator = SnapIndicator(
                                                kind = SnapKind.AXIS_ALIGN,
                                                axis = TransformAxis.Z,
                                                anchorPoint = anc + Vec3(dx, dy, dz),
                                                targetPoint = tgt,
                                                label = "ALIGN Z",
                                            )
                                        }
                                }
                            }
                        }

                        if (indicator == null && gridSnap) {
                            val movedCenter = center + Vec3(dx, dy, dz)
                            indicator = SnapIndicator(
                                kind = SnapKind.GRID,
                                axis = TransformAxis.ALL,
                                anchorPoint = movedCenter,
                                targetPoint = movedCenter,
                                label = "GRID ${formatStepMm(moveSnapMm)}",
                            )
                        }

                        val updated = startObj.copy(
                            posX = startObj.posX + dx,
                            posY = startObj.posY + dy,
                            posZ = startObj.posZ + dz,
                        )
                        val label = when (handle) {
                            GizmoHandle.PLANE_XZ -> String.format(Locale.US, "ΔXZ (%+.1f, %+.1f) mm", dx * 10f, dz * 10f)
                            GizmoHandle.PLANE_XY -> String.format(Locale.US, "ΔXY (%+.1f, %+.1f) mm", dx * 10f, dy * 10f)
                            else -> String.format(Locale.US, "ΔYZ (%+.1f, %+.1f) mm", dy * 10f, dz * 10f)
                        }
                        GizmoTransformResult(updated, label, indicator)
                    }

                    else -> {
                        val rawWorld = right * (screenDelta.x * fallbackWorldScale) -
                            up * (screenDelta.y * fallbackWorldScale)

                        var dx = snap(rawWorld.x, stepUnits)
                        var dy = snap(rawWorld.y, stepUnits)
                        var dz = snap(rawWorld.z, stepUnits)
                        var indicator: SnapIndicator? = null

                        // 1. Direct 3D vertex snap
                        if (vertexSnap && snapTargetVertices.isNotEmpty()) {
                            val match3D = find3DVertexSnap(rawWorld, anchors, snapTargetVertices, vtxTol)
                            if (match3D != null) {
                                dx = match3D.delta.x
                                dy = match3D.delta.y
                                dz = match3D.delta.z
                                indicator = SnapIndicator(
                                    kind = SnapKind.VERTEX,
                                    axis = TransformAxis.ALL,
                                    anchorPoint = match3D.anchor + match3D.delta,
                                    targetPoint = match3D.target,
                                    label = "VTX SNAP",
                                )
                            }
                        }

                        // 2. Auto Snap-to-Axis lock in free-move when drag direction aligns with projected X, Y, or Z world axis
                        if (indicator == null && axisSnapEnabled && screenDelta.getDistance() > 14f) {
                            val pOrigin = camera.project(center, viewportW, viewportH)
                            if (pOrigin.visible) {
                                val dragLen = screenDelta.getDistance()
                                val dragDir = Offset(screenDelta.x / dragLen, screenDelta.y / dragLen)
                                val candidates = listOf(
                                    Triple(TransformAxis.X, Vec3.UNIT_X, "AXIS X"),
                                    Triple(TransformAxis.Y, Vec3.UNIT_Y, "AXIS Y"),
                                    Triple(TransformAxis.Z, Vec3.UNIT_Z, "AXIS Z"),
                                )
                                var bestAxis: Triple<TransformAxis, Vec3, String>? = null
                                var bestAbsDot = 0.935f // ~20.7 deg cone around projected world axis
                                var bestSignedDot = 0f
                                var bestScreenLen = 1f
                                for (cand in candidates) {
                                    val pTip = camera.project(center + cand.second * gizmoSize, viewportW, viewportH)
                                    if (!pTip.visible) continue
                                    val axisScr = Offset(pTip.x - pOrigin.x, pTip.y - pOrigin.y)
                                    val axisScrLen = axisScr.getDistance()
                                    if (axisScrLen < 6f) continue
                                    val axisScrDir = Offset(axisScr.x / axisScrLen, axisScr.y / axisScrLen)
                                    val dot = dragDir.x * axisScrDir.x + dragDir.y * axisScrDir.y
                                    val absDot = abs(dot)
                                    if (absDot > bestAbsDot) {
                                        bestAbsDot = absDot
                                        bestAxis = cand
                                        bestSignedDot = dot
                                        bestScreenLen = axisScrLen
                                    }
                                }
                                if (bestAxis != null) {
                                    val rawAxisUnits = (dragLen * bestSignedDot) * (gizmoSize / bestScreenLen)
                                    val snappedAxisUnits = snap(rawAxisUnits, stepUnits)
                                    when (bestAxis.first) {
                                        TransformAxis.X -> {
                                            dx = snappedAxisUnits
                                            dy = 0f
                                            dz = 0f
                                        }
                                        TransformAxis.Y -> {
                                            dx = 0f
                                            dy = snappedAxisUnits
                                            dz = 0f
                                        }
                                        TransformAxis.Z -> {
                                            dx = 0f
                                            dy = 0f
                                            dz = snappedAxisUnits
                                        }
                                        TransformAxis.ALL -> Unit
                                    }
                                    val moved = center + Vec3(dx, dy, dz)
                                    indicator = SnapIndicator(
                                        kind = SnapKind.AXIS_ALIGN,
                                        axis = bestAxis.first,
                                        anchorPoint = moved,
                                        targetPoint = moved,
                                        label = bestAxis.third,
                                    )
                                }
                            }
                        }

                        if (indicator == null && gridSnap) {
                            val moved = center + Vec3(dx, dy, dz)
                            indicator = SnapIndicator(
                                kind = SnapKind.GRID,
                                axis = TransformAxis.ALL,
                                anchorPoint = moved,
                                targetPoint = moved,
                                label = "GRID ${formatStepMm(moveSnapMm)}",
                            )
                        }

                        val updated = startObj.copy(
                            posX = startObj.posX + dx,
                            posY = startObj.posY + dy,
                            posZ = startObj.posZ + dz,
                        )
                        val label = String.format(
                            Locale.US,
                            "Δ (%+.1f, %+.1f, %+.1f) mm",
                            dx * 10f,
                            dy * 10f,
                            dz * 10f,
                        )
                        GizmoTransformResult(updated, label, indicator)
                    }
                }
            }

            CadTool.ROTATE -> {
                val targetHandle = if (handle == GizmoHandle.CENTER || handle == GizmoHandle.NONE) {
                    GizmoHandle.AXIS_Y
                } else {
                    handle
                }
                val axisVec = axisVector(targetHandle)
                val axisEnum = axisTransform(targetHandle)
                val origin = camera.project(center, viewportW, viewportH)
                val originOff = Offset(origin.x, origin.y)
                val axisFacing = axisVec.dot(forward)

                val rawDeg = if (
                    origin.visible &&
                    handle != GizmoHandle.CENTER &&
                    abs(axisFacing) >= 0.22f &&
                    (downPos - originOff).getDistance() >= 14f &&
                    (currentPos - originOff).getDistance() >= 14f
                ) {
                    val a0 = atan2(downPos.y - origin.y, downPos.x - origin.x)
                    val a1 = atan2(currentPos.y - origin.y, currentPos.x - origin.x)
                    var dRad = a1 - a0
                    while (dRad > PI.toFloat()) dRad -= 2f * PI.toFloat()
                    while (dRad < -PI.toFloat()) dRad += 2f * PI.toFloat()
                    val sign = if (axisFacing >= 0f) 1f else -1f
                    (dRad * 180f / PI.toFloat()) * sign
                } else {
                    (screenDelta.x - screenDelta.y * 0.5f) * 0.45f
                }

                val dDeg = snap(rawDeg, rotateSnapDeg)
                val updated = when (targetHandle) {
                    GizmoHandle.AXIS_X -> startObj.copy(rotX = (startObj.rotX + dDeg) % 360f)
                    GizmoHandle.AXIS_Z -> startObj.copy(rotZ = (startObj.rotZ + dDeg) % 360f)
                    else -> startObj.copy(rotY = (startObj.rotY + dDeg) % 360f)
                }
                val label = String.format(Locale.US, "Δ%s %+.0f°", axisLabel(targetHandle), dDeg)
                val indicator = SnapIndicator(
                    kind = if (gridSnap) SnapKind.GRID else SnapKind.AXIS_ALIGN,
                    axis = axisEnum,
                    anchorPoint = center,
                    targetPoint = center,
                    label = if (gridSnap) "STEP ${rotateSnapDeg.toInt()}° · ${axisLabel(targetHandle)}" else "AXIS ${axisLabel(targetHandle)}",
                )
                GizmoTransformResult(updated, label, indicator)
            }

            CadTool.SCALE -> {
                when (handle) {
                    GizmoHandle.AXIS_X, GizmoHandle.AXIS_Y, GizmoHandle.AXIS_Z -> {
                        val axisVec = axisVector(handle)
                        val axisEnum = axisTransform(handle)
                        val p0 = camera.project(center, viewportW, viewportH)
                        val p1 = camera.project(center + axisVec * gizmoSize, viewportW, viewportH)
                        val projPx = if (p0.visible && p1.visible) {
                            val sVec = Offset(p1.x - p0.x, p1.y - p0.y)
                            val sLen = sVec.getDistance()
                            if (sLen > 6f) {
                                (screenDelta.x * sVec.x + screenDelta.y * sVec.y) / sLen
                            } else {
                                screenDelta.x - screenDelta.y
                            }
                        } else {
                            screenDelta.x - screenDelta.y
                        }
                        val rawDelta = projPx / 120f
                        val startVal = when (handle) {
                            GizmoHandle.AXIS_X -> startObj.scaleX
                            GizmoHandle.AXIS_Y -> startObj.scaleY
                            else -> startObj.scaleZ
                        }
                        val newVal = snap(startVal + rawDelta, scaleSnapStep).coerceIn(0.15f, 6f)
                        val updated = when (handle) {
                            GizmoHandle.AXIS_X -> startObj.copy(scaleX = newVal)
                            GizmoHandle.AXIS_Y -> startObj.copy(scaleY = newVal)
                            else -> startObj.copy(scaleZ = newVal)
                        }
                        val label = String.format(Locale.US, "%s ×%.2f", axisLabel(handle), newVal)
                        val indicator = SnapIndicator(
                            kind = if (gridSnap) SnapKind.GRID else SnapKind.AXIS_ALIGN,
                            axis = axisEnum,
                            anchorPoint = center,
                            targetPoint = center,
                            label = if (gridSnap) "STEP ${scaleSnapStep}x · ${axisLabel(handle)}" else "AXIS ${axisLabel(handle)}",
                        )
                        GizmoTransformResult(updated, label, indicator)
                    }

                    else -> {
                        val rawDelta = (screenDelta.x - screenDelta.y) / 120f
                        val factor = snap(1f + rawDelta, scaleSnapStep).coerceIn(0.15f, 6f)
                        val updated = startObj.copy(
                            scaleX = (startObj.scaleX * factor).coerceIn(0.15f, 6f),
                            scaleY = (startObj.scaleY * factor).coerceIn(0.15f, 6f),
                            scaleZ = (startObj.scaleZ * factor).coerceIn(0.15f, 6f),
                        )
                        val label = String.format(Locale.US, "Scale ×%.2f", factor)
                        GizmoTransformResult(updated, label)
                    }
                }
            }

            else -> GizmoTransformResult(startObj, "")
        }
    }

    private data class VertexDeltaMatch(
        val delta: Vec3,
        val anchor: Vec3,
        val target: Vec3,
    )

    private fun findAxisVertexSnap(
        axisVec: Vec3,
        rawDelta: Float,
        anchors: List<Vec3>,
        targets: List<Vec3>,
        tolerance: Float,
    ): Triple<Float, Vec3, Vec3>? {
        var bestScore = Float.POSITIVE_INFINITY
        var bestResult: Triple<Float, Vec3, Vec3>? = null
        for (anchor in anchors) {
            val movedApprox = anchor + axisVec * rawDelta
            for (target in targets) {
                val deltaAlong = (target - anchor).dot(axisVec)
                val diff = abs(deltaAlong - rawDelta)
                if (diff <= tolerance) {
                    val perpDist = (target - movedApprox).length()
                    val score = diff + perpDist * 0.04f
                    if (score < bestScore) {
                        bestScore = score
                        bestResult = Triple(deltaAlong, anchor, target)
                    }
                }
            }
        }
        return bestResult
    }

    private fun findPlaneVertexSnap(
        rawWorld: Vec3,
        maskX: Boolean,
        maskY: Boolean,
        maskZ: Boolean,
        anchors: List<Vec3>,
        targets: List<Vec3>,
        tolerance: Float,
    ): VertexDeltaMatch? {
        var bestScore = Float.POSITIVE_INFINITY
        var best: VertexDeltaMatch? = null
        val tolSq = tolerance * tolerance
        for (anchor in anchors) {
            for (target in targets) {
                val dx = if (maskX) target.x - anchor.x else 0f
                val dy = if (maskY) target.y - anchor.y else 0f
                val dz = if (maskZ) target.z - anchor.z else 0f
                val ex = if (maskX) dx - rawWorld.x else 0f
                val ey = if (maskY) dy - rawWorld.y else 0f
                val ez = if (maskZ) dz - rawWorld.z else 0f
                val errSq = ex * ex + ey * ey + ez * ez
                if (errSq <= tolSq) {
                    val outOfPlane = if (!maskX) abs(target.x - anchor.x) else if (!maskY) abs(target.y - anchor.y) else abs(target.z - anchor.z)
                    val score = errSq + outOfPlane * 0.02f
                    if (score < bestScore) {
                        bestScore = score
                        best = VertexDeltaMatch(Vec3(dx, dy, dz), anchor, target)
                    }
                }
            }
        }
        return best
    }

    private fun find3DVertexSnap(
        rawWorld: Vec3,
        anchors: List<Vec3>,
        targets: List<Vec3>,
        tolerance: Float,
    ): VertexDeltaMatch? {
        var bestDist = tolerance
        var best: VertexDeltaMatch? = null
        for (anchor in anchors) {
            val moved = anchor + rawWorld
            for (target in targets) {
                val d = (target - moved).length()
                if (d < bestDist) {
                    bestDist = d
                    best = VertexDeltaMatch(target - anchor, anchor, target)
                }
            }
        }
        return best
    }

    private fun formatStepMm(mm: Float): String =
        if (mm % 1f == 0f) "${mm.toInt()}mm" else "${mm}mm"

    private fun axisVector(handle: GizmoHandle): Vec3 = when (handle) {
        GizmoHandle.AXIS_X -> Vec3.UNIT_X
        GizmoHandle.AXIS_Y -> Vec3.UNIT_Y
        GizmoHandle.AXIS_Z -> Vec3.UNIT_Z
        else -> Vec3.UNIT_Y
    }

    private fun axisTransform(handle: GizmoHandle): TransformAxis = when (handle) {
        GizmoHandle.AXIS_X -> TransformAxis.X
        GizmoHandle.AXIS_Y -> TransformAxis.Y
        GizmoHandle.AXIS_Z -> TransformAxis.Z
        else -> TransformAxis.ALL
    }

    private fun axisLabel(handle: GizmoHandle): String = when (handle) {
        GizmoHandle.AXIS_X -> "X"
        GizmoHandle.AXIS_Y -> "Y"
        GizmoHandle.AXIS_Z -> "Z"
        else -> "Y"
    }

    private fun intersectArbitraryPlane(
        camera: CadCamera,
        sx: Float,
        sy: Float,
        w: Float,
        h: Float,
        planeOrigin: Vec3,
        planeNormal: Vec3,
    ): Vec3? {
        val (rayOrigin, rayDir) = camera.screenRay(sx, sy, w, h)
        val denom = rayDir.dot(planeNormal)
        if (abs(denom) < 0.04f) return null
        val t = (planeOrigin - rayOrigin).dot(planeNormal) / denom
        if (t < 0.05f || t > 300f) return null
        return rayOrigin + rayDir * t
    }
}
