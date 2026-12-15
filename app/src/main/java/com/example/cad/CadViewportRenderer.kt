package com.example.cad

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.cad.CadGizmo.drawTransformGizmo
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.MatcapPreset
import com.example.data.ShadingMode
import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HardwareCard
import com.example.ui.theme.HardwareField
import com.example.ui.theme.HardwareHairline
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import com.example.ui.theme.StudioCarbon
import com.example.ui.theme.StudioObsidian
import com.example.viewmodel.CadTool
import com.example.viewmodel.TransformAxis
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

object CadViewportRenderer {

    private data class RenderTri(
        val x0: Float,
        val y0: Float,
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val depth: Float,
        val fillColor: Color,
    )

    fun DrawScope.renderScene(
        camera: CadCamera,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
        selectedIds: List<String>,
        shadingMode: ShadingMode,
        matcapPreset: MatcapPreset,
        activeTool: CadTool,
        activeAxis: TransformAxis,
        activeGizmoHandle: GizmoHandle = GizmoHandle.NONE,
        sketchPlane: SketchPlane,
        customSketchPlaneFrame: SketchPlaneFrame? = null,
        draftSketchPoints: List<Vec3>,
        draftCurveControlPoints: List<Vec3> = emptyList(),
        dragSketchStart: Vec3?,
        dragSketchEnd: Vec3?,
        measureTargetMode: MeasureTargetMode = MeasureTargetMode.AUTO,
        measurePicks: List<MeasurePick> = emptyList(),
        measureReadout: MeasureReadout? = null,
        gridSnap: Boolean = true,
        moveSnapMm: Float = 2.5f,
        rotateSnapDeg: Float = 15f,
        snapIndicator: SnapIndicator? = null,
        sectionEnabled: Boolean = false,
        sectionResult: SectionCutResult? = null,
        overlayOnly: Boolean = false,
        textMeasurer: TextMeasurer? = null,
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return

        // 1. Warm mineral drafting backdrop (skipped when layered over OpenGL ES 3.0 viewport)
        if (!overlayOnly) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFDFDDD6), HardwareField),
                    center = Offset(w * 0.5f, h * 0.44f),
                    radius = max(w, h) * 0.82f,
                )
            )
        }

        // 1b. Subtle Viewfinder optical '+' reticle grid + centered acid-lime crosshair
        if (overlayOnly) {
            drawViewfinderReticleGrid(w = w, h = h)
        }

        // 2. Infinite floor grid & 2D sketch plane (or face-snapped) drafting grid
        drawGridAndAxes(
            camera = camera,
            w = w,
            h = h,
            activeTool = activeTool,
            sketchPlane = sketchPlane,
            customFrame = customSketchPlaneFrame,
            moveSnapMm = moveSnapMm,
            textMeasurer = textMeasurer,
        )

        // 3. Collect and depth-sort solid triangles (CPU fallback / hub thumbnails)
        val byId = objects.associateBy { it.objId }
        val hasAnyLightInScene = objects.any { it.kind == CadKind.LIGHT }
        val activeLights = objects.filter {
            it.kind == CadKind.LIGHT && SceneHierarchy.isEffectivelyVisible(it, byId)
        }
        val (right, up, forward) = camera.basis()
        val eye = camera.eyePosition()
        val selectedSet = selectedIds.toSet()
        val cutterSet = if (selectedIds.size >= 2) selectedIds.drop(1).toSet() else emptySet()

        if (!overlayOnly && shadingMode != ShadingMode.WIREFRAME) {
            val renderTris = ArrayList<RenderTri>(1024)
            for (obj in objects) {
                if (!obj.kind.isGeometryKind || !SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
                val mesh = meshes[obj.objId] ?: continue
                if (mesh.triangles.isEmpty()) continue
                val isSelected = obj.objId in selectedSet
                val isCutter = obj.objId in cutterSet
                val baseColor = Color(obj.colorHex)

                for (tri in mesh.triangles) {
                    val center = (tri.v0 + tri.v1 + tri.v2) * (1f / 3f)
                    if (shadingMode != ShadingMode.XRAY) {
                        val toEye = if (camera.orthographic) -forward else (eye - center)
                        if (tri.normal.dot(toEye) <= -0.02f) continue
                    }

                    val p0 = camera.project(tri.v0, w, h)
                    val p1 = camera.project(tri.v1, w, h)
                    val p2 = camera.project(tri.v2, w, h)
                    if (!p0.visible || !p1.visible || !p2.visible) continue

                    // Screen-space area cull
                    val area = (p1.x - p0.x) * (p2.y - p0.y) - (p2.x - p0.x) * (p1.y - p0.y)
                    if (abs(area) < 0.2f) continue

                    val avgDepth = (p0.depth + p1.depth + p2.depth) * (1f / 3f)
                    val color = shadeTriangle(
                        normal = tri.normal,
                        triCenter = center,
                        right = right,
                        up = up,
                        forward = forward,
                        baseColor = baseColor,
                        shadingMode = shadingMode,
                        matcapPreset = matcapPreset,
                        sceneLights = activeLights,
                        hasAnyLightInScene = hasAnyLightInScene,
                        isSelected = isSelected,
                        isCutter = isCutter,
                    )

                    renderTris.add(
                        RenderTri(p0.x, p0.y, p1.x, p1.y, p2.x, p2.y, avgDepth, color)
                    )
                }
            }

            renderTris.sortByDescending { it.depth }
            val triPath = Path()
            for (rt in renderTris) {
                triPath.reset()
                triPath.moveTo(rt.x0, rt.y0)
                triPath.lineTo(rt.x1, rt.y1)
                triPath.lineTo(rt.x2, rt.y2)
                triPath.close()
                drawPath(triPath, color = rt.fillColor)
            }
        }

        // 4. Crisp CAD crease edges, wireframe lines & 2D sketches
        for (obj in objects) {
            if (!obj.kind.isGeometryKind || !SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = meshes[obj.objId] ?: continue
            val isSelected = obj.objId in selectedSet
            val isSketch = mesh.triangles.isEmpty()

            if (isSketch && mesh.sketchLoops.isNotEmpty()) {
                for (loop in mesh.sketchLoops) {
                    val projected = loop.map { camera.project(it, w, h) }
                    if (projected.any { !it.visible }) continue
                    val loopPath = Path().apply {
                        moveTo(projected.first().x, projected.first().y)
                        for (i in 1 until projected.size) {
                            lineTo(projected[i].x, projected[i].y)
                        }
                        close()
                    }
                    drawPath(
                        path = loopPath,
                        color = (if (isSelected) ElectricCyan else Color(obj.colorHex)).copy(alpha = 0.14f),
                    )
                    drawPath(
                        path = loopPath,
                        color = if (isSelected) ElectricCyan else Color(obj.colorHex),
                        style = Stroke(
                            width = if (isSelected) 3.4f else 2.2f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                    for (pt in projected) {
                        drawCircle(
                            color = if (isSelected) PrecisionAmber else ElectricCyan,
                            radius = if (isSelected) 5.5f else 3.8f,
                            center = Offset(pt.x, pt.y),
                        )
                    }
                }
                if (isSelected && textMeasurer != null) {
                    val d = density.coerceAtLeast(1f)
                    val segDims = SketchConstraintSolver.extractSegmentDimensions(obj, mesh).take(8)
                    for (seg in segDims) {
                        val midSp = camera.project(seg.midpoint3D, w, h)
                        if (!midSp.visible) continue
                        val badgePrefix = if (seg.constraintBadges.isNotEmpty()) {
                            "[${seg.constraintBadges.joinToString("")}] "
                        } else {
                            ""
                        }
                        val label = badgePrefix + String.format(Locale.US, "%.1f mm", seg.lengthMm)
                        drawMeasureBadge(
                            textMeasurer = textMeasurer,
                            text = label,
                            center = Offset(midSp.x, midSp.y - 12f * d),
                            accent = if (seg.constraintBadges.isNotEmpty()) PrecisionAmber else ElectricCyan,
                            w = w,
                            h = h,
                            d = d,
                        )
                    }
                }
                continue
            }

            if (overlayOnly) continue // Solid crease edges rendered cleanly by GL ES 3.0

            val isCutter = obj.objId in cutterSet
            val isEdgeToolSelected = isSelected && (activeTool == CadTool.FILLET || activeTool == CadTool.CHAMFER)
            val edgeColor = when {
                isEdgeToolSelected && activeTool == CadTool.CHAMFER -> SignalCoral
                isEdgeToolSelected && activeTool == CadTool.FILLET -> ElectricCyan
                isCutter -> SignalCoral.copy(alpha = 0.96f)
                isSelected -> InkPrimary.copy(alpha = 0.94f)
                shadingMode == ShadingMode.WIREFRAME -> InkPrimary.copy(alpha = 0.88f)
                shadingMode == ShadingMode.XRAY -> ElectricCyan.copy(alpha = 0.62f)
                shadingMode == ShadingMode.SHADED -> InkPrimary.copy(alpha = 0.84f)
                else -> InkPrimary.copy(alpha = 0.48f)
            }
            val strokeWidth = when {
                isEdgeToolSelected -> 3.4f
                isCutter || isSelected -> 2.5f
                shadingMode == ShadingMode.WIREFRAME -> 1.8f
                else -> 1.3f
            }

            for (edge in mesh.edges) {
                val pa = camera.project(edge.a, w, h)
                val pb = camera.project(edge.b, w, h)
                if (!pa.visible || !pb.visible) continue
                drawLine(
                    color = edgeColor,
                    start = Offset(pa.x, pa.y),
                    end = Offset(pb.x, pb.y),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
            }
        }

        // 4a. Planar Section Cut contours + 45° technical hatching
        if (sectionEnabled && sectionResult != null) {
            drawSectionCutOverlay(
                camera = camera,
                w = w,
                h = h,
                section = sectionResult,
                textMeasurer = textMeasurer,
            )
        }

        // 4b. Visible Scene Lights (3D bulb + plumb-line gizmos)
        drawSceneLightGizmos(
            camera = camera,
            w = w,
            h = h,
            lights = activeLights,
            selectedSet = selectedSet,
        )

        // 5. Draft sketch preview (Line chain, 3-Point Arc, Catmull-Rom Spline, Rect/Circle)
        drawDraftSketch(
            camera = camera,
            w = w,
            h = h,
            activeTool = activeTool,
            sketchPlane = sketchPlane,
            customFrame = customSketchPlaneFrame,
            draftPoints = draftSketchPoints,
            curveControlPoints = draftCurveControlPoints,
            dragStart = dragSketchStart,
            dragEnd = dragSketchEnd,
            textMeasurer = textMeasurer,
        )

        // 6. Interactive 3D Transform Gizmo or Edge Bevel Handle for selected object
        val primaryId = selectedIds.lastOrNull()
        val primaryObj = primaryId?.let { id ->
            objects.firstOrNull { it.objId == id && SceneHierarchy.isEffectivelyVisible(it, byId) }
        }
        val primaryMesh = primaryId?.let { meshes[it] }
        if (primaryObj != null && (primaryMesh != null || primaryObj.kind == CadKind.GROUP)) {
            val gizmoCenter = if (primaryObj.kind == CadKind.GROUP) {
                SceneHierarchy.groupCentroid(primaryObj.objId, objects, meshes)
            } else {
                primaryMesh!!.center
            }
            when (activeTool) {
                CadTool.MOVE, CadTool.ROTATE, CadTool.SCALE -> {
                    drawTransformGizmo(
                        camera = camera,
                        w = w,
                        h = h,
                        center = gizmoCenter,
                        activeTool = activeTool,
                        activeAxis = activeAxis,
                        activeHandle = activeGizmoHandle,
                        gridSnap = gridSnap,
                        moveSnapMm = moveSnapMm,
                        rotateSnapDeg = rotateSnapDeg,
                        snapIndicator = snapIndicator,
                    )
                }
                CadTool.FILLET, CadTool.CHAMFER -> {
                    if (primaryMesh != null && primaryMesh.triangles.isNotEmpty()) {
                        drawEdgeBevelHandle(
                            camera = camera,
                            w = w,
                            h = h,
                            mesh = primaryMesh,
                            isFillet = activeTool == CadTool.FILLET,
                            amount = if (activeTool == CadTool.FILLET) primaryObj.filletRadius else primaryObj.chamferAmount,
                        )
                    }
                }
                else -> Unit
            }
        }

        // 7. Precision Measurement Overlay (vertex guides, probes, dimensions, angles)
        if (activeTool == CadTool.MEASURE || measurePicks.isNotEmpty()) {
            drawMeasurementOverlay(
                camera = camera,
                w = w,
                h = h,
                activeTool = activeTool,
                primaryMesh = primaryMesh,
                targetMode = measureTargetMode,
                picks = measurePicks,
                readout = measureReadout,
                textMeasurer = textMeasurer,
            )
        }

        // 8. Active Vertex / Grid / Snap-to-Axis Reticle & Alignment Bridge
        if (snapIndicator != null) {
            drawSnapIndicatorOverlay(
                camera = camera,
                w = w,
                h = h,
                indicator = snapIndicator,
                textMeasurer = textMeasurer,
            )
        }
    }

    private fun DrawScope.drawEdgeBevelHandle(
        camera: CadCamera,
        w: Float,
        h: Float,
        mesh: CadMesh,
        isFillet: Boolean,
        amount: Float,
    ) {
        val d = density.coerceAtLeast(1f)
        val anchor = Vec3(mesh.center.x, mesh.boundsMax.y, mesh.center.z)
        val handleTip = anchor + Vec3(0f, 0.55f + amount * 0.8f, 0f)
        val p0 = camera.project(anchor, w, h)
        val p1 = camera.project(handleTip, w, h)
        if (!p0.visible || !p1.visible) return

        val accent = if (isFillet) ElectricCyan else PrecisionAmber
        val startOff = Offset(p0.x, p0.y)
        val tipOff = Offset(p1.x, p1.y)

        drawLine(
            color = accent.copy(alpha = 0.9f),
            start = startOff,
            end = tipOff,
            strokeWidth = 2.6f * d,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = accent.copy(alpha = 0.25f),
            radius = 12f * d,
            center = tipOff,
        )
        drawCircle(
            color = accent,
            radius = 5.5f * d,
            center = tipOff,
        )
    }

    private fun DrawScope.drawSnapIndicatorOverlay(
        camera: CadCamera,
        w: Float,
        h: Float,
        indicator: SnapIndicator,
        textMeasurer: TextMeasurer?,
    ) {
        val d = density.coerceAtLeast(1f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(5f * d, 4f * d), 0f)
        val accent = when {
            indicator.kind == SnapKind.VERTEX -> PrecisionAmber
            indicator.axis == TransformAxis.X -> AxisRed
            indicator.axis == TransformAxis.Y -> AxisGreen
            indicator.axis == TransformAxis.Z -> AxisBlue
            else -> ElectricCyan
        }

        val targetSp = camera.project(indicator.targetPoint, w, h)
        val anchorSp = camera.project(indicator.anchorPoint, w, h)

        // Draw alignment bridge line between moving anchor and snapped target vertex/reference
        if (targetSp.visible && anchorSp.visible &&
            (indicator.targetPoint - indicator.anchorPoint).length() > 0.03f
        ) {
            drawLine(
                color = accent.copy(alpha = 0.85f),
                start = Offset(anchorSp.x, anchorSp.y),
                end = Offset(targetSp.x, targetSp.y),
                strokeWidth = 2.0f * d,
                cap = StrokeCap.Round,
                pathEffect = dash,
            )
            drawCircle(
                color = accent,
                radius = 3.5f * d,
                center = Offset(anchorSp.x, anchorSp.y),
            )
        }

        if (targetSp.visible) {
            val tOff = Offset(targetSp.x, targetSp.y)
            val r = 7.5f * d
            when (indicator.kind) {
                SnapKind.VERTEX -> {
                    val diamond = Path().apply {
                        moveTo(tOff.x, tOff.y - r)
                        lineTo(tOff.x + r, tOff.y)
                        lineTo(tOff.x, tOff.y + r)
                        lineTo(tOff.x - r, tOff.y)
                        close()
                    }
                    drawPath(diamond, accent.copy(alpha = 0.25f))
                    drawPath(diamond, accent, style = Stroke(width = 2.0f * d))
                    drawCircle(accent, radius = 2.5f * d, center = tOff)
                }
                SnapKind.AXIS_ALIGN -> {
                    drawCircle(accent.copy(alpha = 0.22f), radius = 9f * d, center = tOff)
                    drawCircle(accent, radius = 4f * d, center = tOff)
                }
                SnapKind.GRID -> {
                    drawLine(accent, Offset(tOff.x - r, tOff.y), Offset(tOff.x + r, tOff.y), 1.6f * d)
                    drawLine(accent, Offset(tOff.x, tOff.y - r), Offset(tOff.x, tOff.y + r), 1.6f * d)
                }
            }
            if (indicator.kind != SnapKind.GRID) {
                drawMeasureBadge(
                    textMeasurer = textMeasurer,
                    text = indicator.label,
                    center = Offset(tOff.x, tOff.y - 18f * d),
                    accent = accent,
                    w = w,
                    h = h,
                    d = d,
                )
            }
        }
    }

    private fun DrawScope.drawMeasurementOverlay(
        camera: CadCamera,
        w: Float,
        h: Float,
        activeTool: CadTool,
        primaryMesh: CadMesh?,
        targetMode: MeasureTargetMode,
        picks: List<MeasurePick>,
        readout: MeasureReadout?,
        textMeasurer: TextMeasurer?,
    ) {
        val d = density.coerceAtLeast(1f)

        // Subtle snappable vertex indicators on primary selected object when measuring vertices
        if (activeTool == CadTool.MEASURE && targetMode != MeasureTargetMode.FACE && primaryMesh != null) {
            val snapPts = if (primaryMesh.edges.isNotEmpty()) {
                primaryMesh.edges.flatMap { listOf(it.a, it.b) }.distinct().take(120)
            } else {
                CadMeasurement.collectDistinctVertices(primaryMesh).take(96)
            }
            for (pt in snapPts) {
                val sp = camera.project(pt, w, h)
                if (!sp.visible) continue
                drawCircle(
                    color = ElectricCyan.copy(alpha = 0.38f),
                    radius = 2.6f * d,
                    center = Offset(sp.x, sp.y),
                )
            }
        }

        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f * d, 5f * d), 0f)

        // Draw Wall-Thickness Probes and Face Normals for any FACE picks
        picks.forEachIndexed { idx, pick ->
            val pSp = camera.project(pick.point, w, h)
            if (!pSp.visible) return@forEachIndexed
            val pOff = Offset(pSp.x, pSp.y)

            val normal = pick.normal
            if (normal != null) {
                val tipSp = camera.project(pick.point + normal * 0.35f, w, h)
                if (tipSp.visible) {
                    drawLine(
                        color = PrecisionAmber.copy(alpha = 0.85f),
                        start = pOff,
                        end = Offset(tipSp.x, tipSp.y),
                        strokeWidth = 2f * d,
                        cap = StrokeCap.Round,
                    )
                }
            }

            val exitPt = pick.wallExitPoint
            val wtMm = pick.wallThicknessMm
            if (exitPt != null && wtMm != null) {
                val eSp = camera.project(exitPt, w, h)
                if (eSp.visible) {
                    val eOff = Offset(eSp.x, eSp.y)
                    drawLine(
                        color = AxisGreen,
                        start = pOff,
                        end = eOff,
                        strokeWidth = 2.4f * d,
                        cap = StrokeCap.Round,
                        pathEffect = dashEffect,
                    )
                    drawCircle(
                        color = AxisGreen,
                        radius = 3.5f * d,
                        center = eOff,
                    )
                    val labelPos = Offset((pOff.x + eOff.x) * 0.5f, (pOff.y + eOff.y) * 0.5f + 16f * d)
                    drawMeasureBadge(
                        textMeasurer = textMeasurer,
                        text = String.format(Locale.US, "WT%d %.1f mm", idx + 1, wtMm),
                        center = labelPos,
                        accent = AxisGreen,
                        w = w,
                        h = h,
                        d = d,
                    )
                }
            }
        }

        // Draw 2-Point Distance Dimension Line or 3-Point Angle Arc
        if (picks.size == 2) {
            val spA = camera.project(picks[0].point, w, h)
            val spB = camera.project(picks[1].point, w, h)
            if (spA.visible && spB.visible) {
                val oA = Offset(spA.x, spA.y)
                val oB = Offset(spB.x, spB.y)
                drawLine(
                    color = ElectricCyan,
                    start = oA,
                    end = oB,
                    strokeWidth = 2.8f * d,
                    cap = StrokeCap.Round,
                )
                val distMm = readout?.distanceMm
                if (distMm != null) {
                    val badgeText = if (readout.angleDeg != null && picks[0].kind == MeasurePickKind.FACE && picks[1].kind == MeasurePickKind.FACE) {
                        String.format(Locale.US, "%.2f mm · %.1f°", distMm, readout.angleDeg)
                    } else {
                        String.format(Locale.US, "%.2f mm", distMm)
                    }
                    drawMeasureBadge(
                        textMeasurer = textMeasurer,
                        text = badgeText,
                        center = Offset((oA.x + oB.x) * 0.5f, (oA.y + oB.y) * 0.5f - 16f * d),
                        accent = ElectricCyan,
                        w = w,
                        h = h,
                        d = d,
                    )
                }
            }
        } else if (picks.size >= 3) {
            val spA = camera.project(picks[0].point, w, h)
            val spB = camera.project(picks[1].point, w, h)
            val spC = camera.project(picks[2].point, w, h)
            if (spA.visible && spB.visible && spC.visible) {
                val oA = Offset(spA.x, spA.y)
                val oB = Offset(spB.x, spB.y)
                val oC = Offset(spC.x, spC.y)
                drawLine(ElectricCyan, oB, oA, strokeWidth = 2.6f * d, cap = StrokeCap.Round)
                drawLine(AxisGreen, oB, oC, strokeWidth = 2.6f * d, cap = StrokeCap.Round)

                // Draw 3D angle arc near P2 (B)
                val dirBA = (picks[0].point - picks[1].point)
                val dirBC = (picks[2].point - picks[1].point)
                if (dirBA.length() > 1e-4f && dirBC.length() > 1e-4f) {
                    val u = dirBA.normalized()
                    val v = dirBC.normalized()
                    val arcRadius = kotlin.math.min(dirBA.length(), dirBC.length()).coerceIn(0.18f, 0.55f)
                    val arcPts = (0..12).mapNotNull { step ->
                        val t = step / 12f
                        val dir = u.lerp(v, t).normalized()
                        val sp = camera.project(picks[1].point + dir * arcRadius, w, h)
                        if (sp.visible) Offset(sp.x, sp.y) else null
                    }
                    if (arcPts.size >= 2) {
                        val arcPath = Path().apply {
                            moveTo(arcPts.first().x, arcPts.first().y)
                            for (i in 1 until arcPts.size) lineTo(arcPts[i].x, arcPts[i].y)
                        }
                        drawPath(arcPath, color = PrecisionAmber, style = Stroke(width = 2.4f * d, cap = StrokeCap.Round))
                    }
                }

                readout?.angleDeg?.let { deg ->
                    drawMeasureBadge(
                        textMeasurer = textMeasurer,
                        text = String.format(Locale.US, "∠ %.1f°", deg),
                        center = Offset(oB.x, oB.y - 22f * d),
                        accent = PrecisionAmber,
                        w = w,
                        h = h,
                        d = d,
                    )
                }
            }
        }

        // Draw Anchor Points P1, P2, P3 on top
        val pointColors = listOf(ElectricCyan, PrecisionAmber, AxisGreen)
        picks.forEachIndexed { idx, pick ->
            val sp = camera.project(pick.point, w, h)
            if (!sp.visible) return@forEachIndexed
            val off = Offset(sp.x, sp.y)
            val col = pointColors.getOrElse(idx) { ElectricCyan }
            drawCircle(color = col.copy(alpha = 0.25f), radius = 11f * d, center = off)
            drawCircle(color = col, radius = 4.8f * d, center = off)
            drawCircle(color = StudioObsidian, radius = 2.0f * d, center = off)
            drawMeasureBadge(
                textMeasurer = textMeasurer,
                text = "P${idx + 1}",
                center = Offset(off.x + 15f * d, off.y - 12f * d),
                accent = col,
                w = w,
                h = h,
                d = d,
            )
        }
    }

    private fun DrawScope.drawMeasureBadge(
        textMeasurer: TextMeasurer?,
        text: String,
        center: Offset,
        accent: Color,
        w: Float,
        h: Float,
        d: Float,
    ) {
        if (textMeasurer == null) return
        val layout = textMeasurer.measure(
            text = text,
            style = TextStyle(
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        val padH = 6f * d
        val padV = 3f * d
        val boxW = layout.size.width + padH * 2f
        val boxH = layout.size.height + padV * 2f
        val left = (center.x - boxW * 0.5f).coerceIn(6f * d, (w - boxW - 6f * d).coerceAtLeast(6f * d))
        val top = (center.y - boxH * 0.5f).coerceIn(6f * d, (h - boxH - 6f * d).coerceAtLeast(6f * d))

        drawRoundRect(
            color = HardwareCard.copy(alpha = 0.96f),
            topLeft = Offset(left, top),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(4f * d, 4f * d),
        )
        drawRoundRect(
            color = InkPrimary.copy(alpha = 0.72f),
            topLeft = Offset(left, top),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(4f * d, 4f * d),
            style = Stroke(width = 1.0f * d),
        )
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(left + padH, top + padV),
        )
    }

    private fun DrawScope.drawViewfinderReticleGrid(w: Float, h: Float) {
        val d = density.coerceAtLeast(1f)
        val cols = 5
        val rows = 4
        val stepX = w / (cols + 1)
        val stepY = h / (rows + 1)
        val tickArm = 5.5f * d
        val reticleInk = InkPrimary.copy(alpha = 0.16f)
        for (c in 1..cols) {
            val cx = c * stepX
            for (r in 1..rows) {
                val cy = r * stepY
                drawLine(reticleInk, Offset(cx - tickArm, cy), Offset(cx + tickArm, cy), strokeWidth = 1f * d)
                drawLine(reticleInk, Offset(cx, cy - tickArm), Offset(cx, cy + tickArm), strokeWidth = 1f * d)
            }
        }
        // Center bright chartreuse/lime optical crosshair reticle
        val midX = w * 0.5f
        val midY = h * 0.5f
        val centerArm = 11f * d
        drawLine(InkPrimary.copy(alpha = 0.25f), Offset(midX - centerArm, midY), Offset(midX + centerArm, midY), strokeWidth = 2.6f * d)
        drawLine(InkPrimary.copy(alpha = 0.25f), Offset(midX, midY - centerArm), Offset(midX, midY + centerArm), strokeWidth = 2.6f * d)
        drawLine(SignalLime, Offset(midX - centerArm, midY), Offset(midX + centerArm, midY), strokeWidth = 1.5f * d)
        drawLine(SignalLime, Offset(midX, midY - centerArm), Offset(midX, midY + centerArm), strokeWidth = 1.5f * d)
    }

    private fun DrawScope.drawSceneLightGizmos(
        camera: CadCamera,
        w: Float,
        h: Float,
        lights: List<CadObjectDescriptor>,
        selectedSet: Set<String>,
    ) {
        if (lights.isEmpty()) return
        val d = density.coerceAtLeast(1f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(5f * d, 5f * d), 0f)
        for (light in lights) {
            val pos = Vec3(light.posX, light.posY, light.posZ)
            val sp = camera.project(pos, w, h)
            if (!sp.visible) continue
            val isSelected = light.objId in selectedSet
            val lightColor = Color(light.colorHex)
            val floorPt = camera.project(Vec3(pos.x, 0f, pos.z), w, h)
            if (floorPt.visible) {
                drawLine(
                    color = lightColor.copy(alpha = if (isSelected) 0.55f else 0.25f),
                    start = Offset(sp.x, sp.y),
                    end = Offset(floorPt.x, floorPt.y),
                    strokeWidth = 1.4f * d,
                    pathEffect = dash,
                )
                drawCircle(
                    color = lightColor.copy(alpha = 0.45f),
                    radius = 4f * d,
                    center = Offset(floorPt.x, floorPt.y),
                    style = Stroke(width = 1.4f * d),
                )
            }

            val center = Offset(sp.x, sp.y)
            drawCircle(
                color = lightColor.copy(alpha = (0.22f * light.lightIntensity).coerceIn(0.12f, 0.42f)),
                radius = 18f * d,
                center = center,
            )
            // Short radial sun rays
            val rayInner = 9f * d
            val rayOuter = 14f * d
            for (step in 0 until 8) {
                val angle = (step / 8f) * (2f * kotlin.math.PI.toFloat())
                val cosA = kotlin.math.cos(angle)
                val sinA = kotlin.math.sin(angle)
                drawLine(
                    color = lightColor.copy(alpha = 0.85f),
                    start = Offset(center.x + cosA * rayInner, center.y + sinA * rayInner),
                    end = Offset(center.x + cosA * rayOuter, center.y + sinA * rayOuter),
                    strokeWidth = 1.6f * d,
                    cap = StrokeCap.Round,
                )
            }
            drawCircle(
                color = lightColor,
                radius = 6.5f * d,
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = 3.0f * d,
                center = center,
            )
            if (isSelected) {
                drawCircle(
                    color = ElectricCyan,
                    radius = 13f * d,
                    center = center,
                    style = Stroke(width = 2.2f * d),
                )
            }
        }
    }

    private fun shadeTriangle(
        normal: Vec3,
        triCenter: Vec3,
        right: Vec3,
        up: Vec3,
        forward: Vec3,
        baseColor: Color,
        shadingMode: ShadingMode,
        matcapPreset: MatcapPreset,
        sceneLights: List<CadObjectDescriptor>,
        hasAnyLightInScene: Boolean,
        isSelected: Boolean,
        isCutter: Boolean,
    ): Color {
        val selectAccent = if (isCutter) PrecisionAmber else ElectricCyan
        if (shadingMode == ShadingMode.XRAY) {
            val rim = 1f - abs(normal.dot(forward)).coerceIn(0f, 1f)
            val tint = if (isSelected) selectAccent else baseColor
            return tint.copy(alpha = 0.16f + rim * 0.24f)
        }

        if (shadingMode == ShadingMode.SHADED) {
            var accumR = 0.22f * baseColor.red
            var accumG = 0.22f * baseColor.green
            var accumB = 0.22f * baseColor.blue

            if (sceneLights.isNotEmpty()) {
                for (light in sceneLights) {
                    val lPos = Vec3(light.posX, light.posY, light.posZ)
                    val toLight = lPos - triCenter
                    val dist = toLight.length().coerceAtLeast(0.4f)
                    val lDir = toLight / dist
                    val atten = (1f / (1f + 0.018f * dist * dist)) * light.lightIntensity.coerceIn(0.1f, 3f)
                    val diff = max(0f, normal.dot(lDir)) * 0.72f * atten
                    val halfVec = (lDir - forward).normalized()
                    val spec = max(0f, normal.dot(halfVec)).pow(24f) * 0.38f * atten
                    val lCol = Color(light.colorHex)
                    accumR += (baseColor.red * diff * lCol.red) + spec * lCol.red
                    accumG += (baseColor.green * diff * lCol.green) + spec * lCol.green
                    accumB += (baseColor.blue * diff * lCol.blue) + spec * lCol.blue
                }
            } else if (!hasAnyLightInScene) {
                // Default studio key + fill light when scene has no explicit light objects
                val keyLight = Vec3(0.45f, 0.78f, 0.43f).normalized()
                val fillLight = Vec3(-0.6f, 0.25f, -0.5f).normalized()
                val key = max(0f, normal.dot(keyLight))
                val fill = max(0f, normal.dot(fillLight)) * 0.32f
                val halfVec = (keyLight - forward).normalized()
                val spec = max(0f, normal.dot(halfVec)).pow(22f) * 0.35f
                val brightness = (0.24f + key * 0.62f + fill).coerceIn(0.16f, 1.05f)
                accumR = baseColor.red * brightness + spec
                accumG = baseColor.green * brightness + spec
                accumB = baseColor.blue * brightness + spec
            }

            val lit = Color(
                red = accumR.coerceIn(0f, 1f),
                green = accumG.coerceIn(0f, 1f),
                blue = accumB.coerceIn(0f, 1f),
                alpha = 1f,
            )
            return if (isSelected) lerp(lit, selectAccent, if (isCutter) 0.22f else 0.16f) else lit
        }

        // Procedural Matcap lookup in view space (nx, ny, nz) shared with gallery sphere swatches
        val nx = normal.dot(right).coerceIn(-1f, 1f)
        val ny = normal.dot(up).coerceIn(-1f, 1f)
        val nz = abs(normal.dot(forward)).coerceIn(0f, 1f)
        var matcapColor = CadMatcapShader.evaluate(
            nx = nx,
            ny = ny,
            nz = nz,
            baseColor = baseColor,
            preset = matcapPreset,
            blendBaseColor = true,
        )
        if (sceneLights.isNotEmpty()) {
            var bounceR = 0f
            var bounceG = 0f
            var bounceB = 0f
            for (light in sceneLights) {
                val lDir = (Vec3(light.posX, light.posY, light.posZ) - triCenter).normalized()
                val diff = max(0f, normal.dot(lDir)) * 0.14f * light.lightIntensity.coerceIn(0.1f, 2.5f)
                val lCol = Color(light.colorHex)
                bounceR += diff * lCol.red
                bounceG += diff * lCol.green
                bounceB += diff * lCol.blue
            }
            matcapColor = Color(
                red = (matcapColor.red + bounceR).coerceIn(0f, 1f),
                green = (matcapColor.green + bounceG).coerceIn(0f, 1f),
                blue = (matcapColor.blue + bounceB).coerceIn(0f, 1f),
                alpha = 1f,
            )
        }
        return if (isSelected) lerp(matcapColor, selectAccent, if (isCutter) 0.2f else 0.14f) else matcapColor
    }

    private fun DrawScope.drawSectionCutOverlay(
        camera: CadCamera,
        w: Float,
        h: Float,
        section: SectionCutResult,
        textMeasurer: TextMeasurer?,
    ) {
        val d = density.coerceAtLeast(1f)
        val extent = 3.6f
        val off = section.offsetUnits
        val planeCorners = when (section.axis) {
            SectionAxis.X -> listOf(
                Vec3(off, -extent, -extent),
                Vec3(off, extent, -extent),
                Vec3(off, extent, extent),
                Vec3(off, -extent, extent),
            )
            SectionAxis.Y -> listOf(
                Vec3(-extent, off, -extent),
                Vec3(extent, off, -extent),
                Vec3(extent, off, extent),
                Vec3(-extent, off, extent),
            )
            SectionAxis.Z -> listOf(
                Vec3(-extent, -extent, off),
                Vec3(extent, -extent, off),
                Vec3(extent, extent, off),
                Vec3(-extent, extent, off),
            )
        }.map { camera.project(it, w, h) }

        if (planeCorners.all { it.visible }) {
            val framePath = Path().apply {
                moveTo(planeCorners[0].x, planeCorners[0].y)
                lineTo(planeCorners[1].x, planeCorners[1].y)
                lineTo(planeCorners[2].x, planeCorners[2].y)
                lineTo(planeCorners[3].x, planeCorners[3].y)
                close()
            }
            drawPath(framePath, color = PrecisionAmber.copy(alpha = 0.055f))
            drawPath(
                framePath,
                color = PrecisionAmber.copy(alpha = 0.65f),
                style = Stroke(width = 1.4f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * d, 4f * d), 0f)),
            )
        }

        // 45-degree technical diagonal hatching inside cut section
        for ((a, b) in section.hatchSegments) {
            val pa = camera.project(a, w, h)
            val pb = camera.project(b, w, h)
            if (pa.visible && pb.visible) {
                drawLine(
                    color = ElectricCyan.copy(alpha = 0.55f),
                    start = Offset(pa.x, pa.y),
                    end = Offset(pb.x, pb.y),
                    strokeWidth = 1.35f * d,
                    cap = StrokeCap.Round,
                )
            }
        }

        // Crisp section boundary contours
        for (loop in section.contours) {
            val proj = loop.map { camera.project(it, w, h) }
            if (proj.size >= 3 && proj.all { it.visible }) {
                val loopPath = Path().apply {
                    moveTo(proj[0].x, proj[0].y)
                    for (i in 1 until proj.size) lineTo(proj[i].x, proj[i].y)
                    close()
                }
                drawPath(loopPath, color = ElectricCyan, style = Stroke(width = 2.8f * d, join = StrokeJoin.Round))
            }
        }

        if (section.areaMm2 > 0.01f && planeCorners[2].visible) {
            drawMeasureBadge(
                textMeasurer = textMeasurer,
                text = String.format(Locale.US, "SEC ${section.axis.label} · %.1f mm²", section.areaMm2),
                center = Offset(planeCorners[2].x - 54f * d, planeCorners[2].y + 18f * d),
                accent = PrecisionAmber,
                w = w,
                h = h,
                d = d,
            )
        }
    }

    private fun DrawScope.drawGridAndAxes(
        camera: CadCamera,
        w: Float,
        h: Float,
        activeTool: CadTool,
        sketchPlane: SketchPlane,
        customFrame: SketchPlaneFrame?,
        moveSnapMm: Float,
        textMeasurer: TextMeasurer?,
    ) {
        val gridHalf = 6
        for (i in -gridHalf..gridHalf) {
            val isOrigin = i == 0
            val minorColor = HardwareHairline.copy(alpha = 0.55f)
            val majorColor = InkPrimary.copy(alpha = 0.22f)
            val lineCol = if (i % 2 == 0) majorColor else minorColor

            if (!isOrigin) {
                val p1 = camera.project(Vec3(i.toFloat(), 0f, -gridHalf.toFloat()), w, h)
                val p2 = camera.project(Vec3(i.toFloat(), 0f, gridHalf.toFloat()), w, h)
                if (p1.visible && p2.visible) {
                    drawLine(lineCol, Offset(p1.x, p1.y), Offset(p2.x, p2.y), strokeWidth = 1f)
                }
                val q1 = camera.project(Vec3(-gridHalf.toFloat(), 0f, i.toFloat()), w, h)
                val q2 = camera.project(Vec3(gridHalf.toFloat(), 0f, i.toFloat()), w, h)
                if (q1.visible && q2.visible) {
                    drawLine(lineCol, Offset(q1.x, q1.y), Offset(q2.x, q2.y), strokeWidth = 1f)
                }
            }
        }

        // Origin X (Red) and Z (Blue) axes on floor, plus short Y (Green) stem
        val oxNeg = camera.project(Vec3(-gridHalf.toFloat(), 0f, 0f), w, h)
        val oxPos = camera.project(Vec3(gridHalf.toFloat(), 0f, 0f), w, h)
        if (oxNeg.visible && oxPos.visible) {
            drawLine(AxisRed.copy(alpha = 0.55f), Offset(oxNeg.x, oxNeg.y), Offset(oxPos.x, oxPos.y), 2f)
        }
        val ozNeg = camera.project(Vec3(0f, 0f, -gridHalf.toFloat()), w, h)
        val ozPos = camera.project(Vec3(0f, 0f, gridHalf.toFloat()), w, h)
        if (ozNeg.visible && ozPos.visible) {
            drawLine(AxisBlue.copy(alpha = 0.55f), Offset(ozNeg.x, ozNeg.y), Offset(ozPos.x, ozPos.y), 2f)
        }
        val oy0 = camera.project(Vec3.ZERO, w, h)
        val oy1 = camera.project(Vec3(0f, 1.8f, 0f), w, h)
        if (oy0.visible && oy1.visible) {
            drawLine(AxisGreen.copy(alpha = 0.65f), Offset(oy0.x, oy0.y), Offset(oy1.x, oy1.y), 2f)
        }

        // Full 2D Sketch Plane Drafting Grid (supports face-snapped customFrame OR global SketchPlane)
        if (activeTool.isSketchTool || customFrame != null) {
            val d = density.coerceAtLeast(1f)
            val s = if (customFrame != null) 3.5f else 5.0f
            val step = SketchCurveEngine.adaptivePlaneGridStepUnits(moveSnapMm)
            val stepsCount = (s / step).toInt().coerceIn(4, 20)
            val clampedExtent = stepsCount * step
            val gridAccent = if (customFrame != null) PrecisionAmber else ElectricCyan
            val activeFrame = customFrame ?: SketchPlaneFrame.fromSketchPlane(sketchPlane)

            val corners = listOf(
                activeFrame.toWorld3D(Vec2(-clampedExtent, -clampedExtent)),
                activeFrame.toWorld3D(Vec2(clampedExtent, -clampedExtent)),
                activeFrame.toWorld3D(Vec2(clampedExtent, clampedExtent)),
                activeFrame.toWorld3D(Vec2(-clampedExtent, clampedExtent)),
            ).map { camera.project(it, w, h) }

            if (corners.all { it.visible }) {
                val planePath = Path().apply {
                    moveTo(corners[0].x, corners[0].y)
                    lineTo(corners[1].x, corners[1].y)
                    lineTo(corners[2].x, corners[2].y)
                    lineTo(corners[3].x, corners[3].y)
                    close()
                }
                drawPath(planePath, color = gridAccent.copy(alpha = 0.06f))
                drawPath(planePath, color = gridAccent.copy(alpha = 0.58f), style = Stroke(width = 1.6f * d))
            }

            // Internal minor & major 2D sketch grid lines along local U & V
            for (idx in -stepsCount..stepsCount) {
                val coord = idx * step
                val isOriginLine = idx == 0
                val isMajor = idx % 4 == 0
                val uLineColor = when {
                    isOriginLine -> AxisGreen.copy(alpha = 0.72f)
                    isMajor -> gridAccent.copy(alpha = 0.30f)
                    else -> gridAccent.copy(alpha = 0.12f)
                }
                val vLineColor = when {
                    isOriginLine -> if (customFrame == null && sketchPlane == SketchPlane.YZ) AxisBlue.copy(alpha = 0.75f) else AxisRed.copy(alpha = 0.75f)
                    isMajor -> gridAccent.copy(alpha = 0.30f)
                    else -> gridAccent.copy(alpha = 0.12f)
                }
                val stroke = when {
                    isOriginLine -> 1.8f * d
                    isMajor -> 1.25f * d
                    else -> 0.85f * d
                }

                val u0 = camera.project(activeFrame.toWorld3D(Vec2(coord, -clampedExtent)), w, h)
                val u1 = camera.project(activeFrame.toWorld3D(Vec2(coord, clampedExtent)), w, h)
                if (u0.visible && u1.visible) {
                    drawLine(uLineColor, Offset(u0.x, u0.y), Offset(u1.x, u1.y), strokeWidth = stroke)
                }

                val v0 = camera.project(activeFrame.toWorld3D(Vec2(-clampedExtent, coord)), w, h)
                val v1 = camera.project(activeFrame.toWorld3D(Vec2(clampedExtent, coord)), w, h)
                if (v0.visible && v1.visible) {
                    drawLine(vLineColor, Offset(v0.x, v0.y), Offset(v1.x, v1.y), strokeWidth = stroke)
                }
            }

            // Sketch plane grid corner label badge
            if (corners[3].visible) {
                val badgeText = if (customFrame != null) {
                    "FACE PLANE · ${customFrame.label.uppercase()}"
                } else {
                    "2D GRID · ${sketchPlane.label.uppercase()}"
                }
                drawMeasureBadge(
                    textMeasurer = textMeasurer,
                    text = badgeText,
                    center = Offset(corners[3].x + 68f * d, corners[3].y - 16f * d),
                    accent = gridAccent,
                    w = w,
                    h = h,
                    d = d,
                )
            }
        }
    }

    private fun DrawScope.drawDraftSketch(
        camera: CadCamera,
        w: Float,
        h: Float,
        activeTool: CadTool,
        sketchPlane: SketchPlane,
        customFrame: SketchPlaneFrame?,
        draftPoints: List<Vec3>,
        curveControlPoints: List<Vec3>,
        dragStart: Vec3?,
        dragEnd: Vec3?,
        textMeasurer: TextMeasurer?,
    ) {
        val d = density.coerceAtLeast(1f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f * d, 5f * d), 0f)

        // 1. Committed draft profile chain so far (from Line taps, completed Arcs, or Splines)
        if (draftPoints.isNotEmpty()) {
            val projected = draftPoints.map { camera.project(it, w, h) }.filter { it.visible }
            if (projected.size >= 2) {
                val p = Path().apply {
                    moveTo(projected.first().x, projected.first().y)
                    for (i in 1 until projected.size) {
                        lineTo(projected[i].x, projected[i].y)
                    }
                }
                drawPath(p, color = ElectricCyan, style = Stroke(width = 3f * d, cap = StrokeCap.Round))
            }
            // Dashed closure preview line back to start point when profile can close
            if (projected.size >= 3 && curveControlPoints.isEmpty()) {
                drawLine(
                    color = ElectricCyan.copy(alpha = 0.55f),
                    start = Offset(projected.last().x, projected.last().y),
                    end = Offset(projected.first().x, projected.first().y),
                    strokeWidth = 1.8f * d,
                    pathEffect = dash,
                )
            }
            for ((idx, sp) in projected.withIndex()) {
                val isFirst = idx == 0
                val isLast = idx == projected.lastIndex
                if (isFirst || isLast || projected.size <= 16) {
                    drawCircle(
                        color = if (isFirst) PrecisionAmber else ElectricCyan,
                        radius = if (isFirst) 6.5f * d else 4.2f * d,
                        center = Offset(sp.x, sp.y),
                    )
                }
            }
        }

        // 2. Active 3-Point Arc control guides
        if (activeTool == CadTool.SKETCH_ARC && curveControlPoints.isNotEmpty()) {
            val ctrlProj = curveControlPoints.map { camera.project(it, w, h) }.filter { it.visible }
            if (ctrlProj.size >= 2) {
                drawLine(
                    color = PrecisionAmber.copy(alpha = 0.78f),
                    start = Offset(ctrlProj[0].x, ctrlProj[0].y),
                    end = Offset(ctrlProj[1].x, ctrlProj[1].y),
                    strokeWidth = 2f * d,
                    pathEffect = dash,
                )
            }
            for ((idx, sp) in ctrlProj.withIndex()) {
                drawCircle(
                    color = PrecisionAmber.copy(alpha = 0.25f),
                    radius = 10f * d,
                    center = Offset(sp.x, sp.y),
                )
                drawCircle(
                    color = PrecisionAmber,
                    radius = 5.2f * d,
                    center = Offset(sp.x, sp.y),
                )
                drawMeasureBadge(
                    textMeasurer = textMeasurer,
                    text = if (idx == 0) "START" else "MID",
                    center = Offset(sp.x, sp.y - 16f * d),
                    accent = PrecisionAmber,
                    w = w,
                    h = h,
                    d = d,
                )
            }
        }

        // 3. Active Catmull-Rom Spline control hull + smooth interpolated curve preview
        if (activeTool == CadTool.SKETCH_SPLINE && curveControlPoints.isNotEmpty()) {
            val ctrlProj = curveControlPoints.map { camera.project(it, w, h) }.filter { it.visible }
            if (ctrlProj.size >= 2) {
                val hullPath = Path().apply {
                    moveTo(ctrlProj.first().x, ctrlProj.first().y)
                    for (i in 1 until ctrlProj.size) lineTo(ctrlProj[i].x, ctrlProj[i].y)
                }
                drawPath(
                    path = hullPath,
                    color = PrecisionAmber.copy(alpha = 0.45f),
                    style = Stroke(width = 1.5f * d, pathEffect = dash),
                )

                val activeFrame = customFrame ?: SketchPlaneFrame.fromSketchPlane(sketchPlane)
                val sampled2D = SketchCurveEngine.sampleCatmullRomSpline(
                    controlPoints = curveControlPoints.map { activeFrame.toPlane2D(it) },
                    closed = draftPoints.isEmpty() && curveControlPoints.size >= 3,
                    subdivisionsPerSegment = 10,
                )
                val sampled = sampled2D.map { activeFrame.toWorld3D(it) }
                val splineProj = sampled.map { camera.project(it, w, h) }.filter { it.visible }
                if (splineProj.size >= 2) {
                    val splinePath = Path().apply {
                        moveTo(splineProj.first().x, splineProj.first().y)
                        for (i in 1 until splineProj.size) lineTo(splineProj[i].x, splineProj[i].y)
                        if (draftPoints.isEmpty() && curveControlPoints.size >= 3) close()
                    }
                    if (draftPoints.isEmpty() && curveControlPoints.size >= 3) {
                        drawPath(splinePath, color = ElectricCyan.copy(alpha = 0.14f))
                    }
                    drawPath(
                        path = splinePath,
                        color = ElectricCyan,
                        style = Stroke(width = 3.0f * d, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }

            for ((idx, sp) in ctrlProj.withIndex()) {
                val r = 6.5f * d
                val off = Offset(sp.x, sp.y)
                val col = if (idx == 0) PrecisionAmber else AxisGreen
                drawCircle(color = col.copy(alpha = 0.24f), radius = r * 1.6f, center = off)
                drawCircle(color = col, radius = r * 0.78f, center = off)
            }
        }

        // 4. Live dragged Rect or Circle preview with mm dimension badge
        if (dragStart != null && dragEnd != null &&
            (activeTool == CadTool.SKETCH_RECT || activeTool == CadTool.SKETCH_CIRCLE)
        ) {
            val activeFrame = customFrame ?: SketchPlaneFrame.fromSketchPlane(sketchPlane)
            val s2 = activeFrame.toPlane2D(dragStart)
            val e2 = activeFrame.toPlane2D(dragEnd)
            val previewPts = if (activeTool == CadTool.SKETCH_RECT) {
                listOf(
                    activeFrame.toWorld3D(Vec2(s2.u, s2.v)),
                    activeFrame.toWorld3D(Vec2(e2.u, s2.v)),
                    activeFrame.toWorld3D(Vec2(e2.u, e2.v)),
                    activeFrame.toWorld3D(Vec2(s2.u, e2.v)),
                )
            } else {
                val c2 = s2
                val radius = (e2 - s2).length().coerceAtLeast(0.15f)
                (0 until 28).map { i ->
                    val a = (i / 28f) * (2f * Math.PI.toFloat())
                    activeFrame.toWorld3D(Vec2(c2.u + kotlin.math.cos(a) * radius, c2.v + kotlin.math.sin(a) * radius))
                }
            }
            val projected = previewPts.map { camera.project(it, w, h) }
            if (projected.all { it.visible }) {
                val path = Path().apply {
                    moveTo(projected.first().x, projected.first().y)
                    for (i in 1 until projected.size) lineTo(projected[i].x, projected[i].y)
                    close()
                }
                drawPath(path, color = ElectricCyan.copy(alpha = 0.2f))
                drawPath(path, color = ElectricCyan, style = Stroke(width = 3f * d))

                val endSp = camera.project(dragEnd, w, h)
                if (endSp.visible) {
                    val label = if (activeTool == CadTool.SKETCH_CIRCLE) {
                        val rMm = (e2 - s2).length() * 10f
                        String.format(Locale.US, "R %.1f mm", rMm)
                    } else {
                        String.format(Locale.US, "%.1f × %.1f mm", abs(e2.u - s2.u) * 10f, abs(e2.v - s2.v) * 10f)
                    }
                    drawMeasureBadge(
                        textMeasurer = textMeasurer,
                        text = label,
                        center = Offset(endSp.x, endSp.y - 20f * d),
                        accent = ElectricCyan,
                        w = w,
                        h = h,
                        d = d,
                    )
                }
            }
        }
    }
}
