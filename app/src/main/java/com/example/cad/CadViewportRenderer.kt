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
import com.example.data.SketchConstraintKind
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
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.ObsidianInkPrimary
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.SelectionYellow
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
        showInfiniteGrid: Boolean = true,
        orthoViewLocked: Boolean = false,
        moveSnapMm: Float = 2.5f,
        rotateSnapDeg: Float = 15f,
        snapIndicator: SnapIndicator? = null,
        sectionEnabled: Boolean = false,
        sectionResult: SectionCutResult? = null,
        overlayOnly: Boolean = false,
        isDarkStudio: Boolean = false,
        textMeasurer: TextMeasurer? = null,
        isDraggingEdgeBevel: Boolean = false,
        bevelSnapStepMm: Float = 0.5f,
        showStaticSketchDimBadges: Boolean = true,
        activeConstraintKind: SketchConstraintKind = SketchConstraintKind.PARALLEL,
        pendingConstraintPick: ConstraintPickRef? = null,
        showOverhangHeatmap: Boolean = false,
        mfgProcessMode: MfgProcessMode = MfgProcessMode.FDM,
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return

        // 1. Studio backdrop (skipped when layered over OpenGL ES 3.0 viewport)
        if (!overlayOnly) {
            val bgCenter = if (isDarkStudio) Color(0xFF192028) else Color(0xFFE2E6E4)
            val bgEdge = if (isDarkStudio) ObsidianCanvas else HardwareField
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(bgCenter, bgEdge),
                    center = Offset(w * 0.5f, h * 0.44f),
                    radius = max(w, h) * 0.82f,
                )
            )
        }

        // 1b. Airy Tokyo optical '+' reticle matrix + crisp luminous yellow center crosshair
        if (overlayOnly) {
            drawViewfinderReticleGrid(w = w, h = h, isDarkStudio = isDarkStudio)
        }

        // 2. Toggleable infinite floor grid, origin axes & 2D sketch plane infinite drafting grid
        drawGridAndAxes(
            camera = camera,
            w = w,
            h = h,
            activeTool = activeTool,
            sketchPlane = sketchPlane,
            customFrame = customSketchPlaneFrame,
            gridSnap = gridSnap,
            showInfiniteGrid = showInfiniteGrid,
            orthoViewLocked = orthoViewLocked,
            moveSnapMm = moveSnapMm,
            isDarkStudio = isDarkStudio,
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
                if (activeTool.isSketchEditTool && obj.visible && obj.kind != CadKind.SKETCH_TEXT) {
                    val d = density.coerceAtLeast(1f)
                    val activeFrame = customSketchPlaneFrame ?: SketchPlaneFrame.fromSketchPlane(sketchPlane)
                    val loop2D = SketchGridTools.getSketchLoopInFrame(obj, activeFrame)
                    if (loop2D.size >= 3) {
                        when (activeTool) {
                            CadTool.SKETCH_FILLET -> if (obj.kind != CadKind.SKETCH_CIRCLE) {
                                for (pt2 in loop2D) {
                                    val sp = camera.project(activeFrame.toWorld3D(pt2), w, h)
                                    if (!sp.visible) continue
                                    val c = Offset(sp.x, sp.y)
                                    drawCircle(SignalLime.copy(alpha = 0.24f), radius = 11f * d, center = c)
                                    drawCircle(SignalLime, radius = 4.6f * d, center = c)
                                }
                            }
                            CadTool.SKETCH_TRIM -> if (obj.kind != CadKind.SKETCH_CIRCLE) {
                                for (i in loop2D.indices) {
                                    val mid = (loop2D[i] + loop2D[(i + 1) % loop2D.size]) * 0.5f
                                    val sp = camera.project(activeFrame.toWorld3D(mid), w, h)
                                    if (!sp.visible) continue
                                    val c = Offset(sp.x, sp.y)
                                    drawCircle(SignalCoral.copy(alpha = 0.24f), radius = 9.5f * d, center = c)
                                    drawCircle(SignalCoral, radius = 3.8f * d, center = c)
                                }
                            }
                            CadTool.SKETCH_EXTEND -> if (obj.kind != CadKind.SKETCH_CIRCLE) {
                                for (i in loop2D.indices) {
                                    val a = loop2D[i]
                                    val b = loop2D[(i + 1) % loop2D.size]
                                    val q1 = a + (b - a) * 0.2f
                                    val q2 = a + (b - a) * 0.8f
                                    for (q in listOf(q1, q2)) {
                                        val sp = camera.project(activeFrame.toWorld3D(q), w, h)
                                        if (!sp.visible) continue
                                        val c = Offset(sp.x, sp.y)
                                        drawCircle(SignalLime.copy(alpha = 0.22f), radius = 8f * d, center = c)
                                        drawCircle(SignalLime, radius = 3.2f * d, center = c)
                                    }
                                }
                            }
                            CadTool.SKETCH_DIM -> {
                                for (i in loop2D.indices) {
                                    val mid = (loop2D[i] + loop2D[(i + 1) % loop2D.size]) * 0.5f
                                    val sp = camera.project(activeFrame.toWorld3D(mid), w, h)
                                    if (!sp.visible) continue
                                    val c = Offset(sp.x, sp.y)
                                    drawCircle(ElectricCyan.copy(alpha = 0.24f), radius = 8.5f * d, center = c)
                                    drawCircle(ElectricCyan, radius = 3.4f * d, center = c)
                                }
                            }
                            CadTool.SKETCH_CONSTRAINT -> {
                                val showCenters = activeConstraintKind == SketchConstraintKind.CONCENTRIC ||
                                    (activeConstraintKind == SketchConstraintKind.EQUAL_LENGTH && obj.kind == CadKind.SKETCH_CIRCLE)
                                val showEdges = activeConstraintKind != SketchConstraintKind.CONCENTRIC &&
                                    obj.kind != CadKind.SKETCH_CIRCLE

                                if (showCenters) {
                                    val ctr2D = SketchGridTools.getSketchCenterInFrame(obj, activeFrame)
                                    if (ctr2D != null) {
                                        val sp = camera.project(activeFrame.toWorld3D(ctr2D), w, h)
                                        if (sp.visible) {
                                            val c = Offset(sp.x, sp.y)
                                            val isPending = pendingConstraintPick?.objId == obj.objId &&
                                                pendingConstraintPick.isCenterOrCircle
                                            val ringColor = if (isPending) PrecisionAmber else ElectricCyan
                                            drawCircle(ringColor.copy(alpha = if (isPending) 0.34f else 0.22f), radius = (if (isPending) 14f else 10.5f) * d, center = c)
                                            drawCircle(ringColor, radius = (if (isPending) 7.5f else 5.5f) * d, center = c, style = Stroke(width = 2.1f * d))
                                            drawCircle(ringColor, radius = 2.4f * d, center = c)
                                        }
                                    }
                                }
                                if (showEdges) {
                                    for (i in loop2D.indices) {
                                        val mid = (loop2D[i] + loop2D[(i + 1) % loop2D.size]) * 0.5f
                                        val sp = camera.project(activeFrame.toWorld3D(mid), w, h)
                                        if (!sp.visible) continue
                                        val c = Offset(sp.x, sp.y)
                                        val isPending = pendingConstraintPick?.objId == obj.objId &&
                                            !pendingConstraintPick.isCenterOrCircle &&
                                            pendingConstraintPick.edgeIndex == i
                                        val dotColor = if (isPending) PrecisionAmber else SignalLime
                                        drawCircle(dotColor.copy(alpha = if (isPending) 0.34f else 0.22f), radius = (if (isPending) 12.5f else 9f) * d, center = c)
                                        drawCircle(dotColor, radius = (if (isPending) 5.2f else 3.6f) * d, center = c)
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                }
                if (isSelected && textMeasurer != null && showStaticSketchDimBadges) {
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
                            isDarkStudio = isDarkStudio,
                        )
                    }
                }
                continue
            }

            if (overlayOnly) continue // Solid crease edges rendered cleanly by GL ES 3.0

            val isCutter = obj.objId in cutterSet
            val isEdgeToolSelected = isSelected && (activeTool == CadTool.FILLET || activeTool == CadTool.CHAMFER)
            val edgeInk = if (isDarkStudio) ObsidianInkPrimary else InkPrimary
            val edgeColor = when {
                isEdgeToolSelected && activeTool == CadTool.CHAMFER -> SignalCoral
                isEdgeToolSelected && activeTool == CadTool.FILLET -> ElectricCyan
                isCutter -> SignalCoral.copy(alpha = 0.96f)
                isSelected -> (if (isDarkStudio) SelectionYellow else InkPrimary).copy(alpha = 0.94f)
                shadingMode == ShadingMode.WIREFRAME -> edgeInk.copy(alpha = 0.88f)
                shadingMode == ShadingMode.XRAY -> ElectricCyan.copy(alpha = 0.62f)
                shadingMode == ShadingMode.SHADED -> edgeInk.copy(alpha = 0.84f)
                else -> edgeInk.copy(alpha = 0.48f)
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
                isDarkStudio = isDarkStudio,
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

        // 4b. Persistent geometric constraint glyph badges (∥, ⊥, ◎, =) & dashed partner link lines
        val hasAnySketchConstraint = objects.any {
            it.visible && it.kind.isSketchKind && it.sketchConstraints.isNotEmpty()
        }
        if (hasAnySketchConstraint) {
            val d = density.coerceAtLeast(1f)
            val activeFrame = customSketchPlaneFrame ?: SketchPlaneFrame.fromSketchPlane(sketchPlane)
            val glyphs = SketchGeometricConstraints.buildConstraintGlyphs(objects, activeFrame)
            val linkDash = PathEffect.dashPathEffect(floatArrayOf(4f * d, 4f * d), 0f)
            for (g in glyphs) {
                val spA = camera.project(g.anchor3D, w, h)
                if (!spA.visible) continue
                val cA = Offset(spA.x, spA.y)
                val accent = when (g.kind) {
                    SketchConstraintKind.PARALLEL -> ElectricCyan
                    SketchConstraintKind.PERPENDICULAR -> PrecisionAmber
                    SketchConstraintKind.CONCENTRIC -> SignalCoral
                    SketchConstraintKind.EQUAL_LENGTH -> SignalLime
                    else -> ElectricCyan
                }
                val partner3D = g.partnerAnchor3D
                if (partner3D != null && (partner3D - g.anchor3D).length() > 0.05f) {
                    val spB = camera.project(partner3D, w, h)
                    if (spB.visible) {
                        drawLine(
                            color = accent.copy(alpha = 0.52f),
                            start = cA,
                            end = Offset(spB.x, spB.y),
                            strokeWidth = 1.4f * d,
                            pathEffect = linkDash,
                        )
                    }
                }
                if (textMeasurer != null) {
                    drawMeasureBadge(
                        textMeasurer = textMeasurer,
                        text = g.symbol,
                        center = Offset(cA.x, cA.y + 13f * d),
                        accent = accent,
                        w = w,
                        h = h,
                        d = d,
                        isDarkStudio = isDarkStudio,
                    )
                }
            }
        }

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
            isDarkStudio = isDarkStudio,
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
                        val isFillet = activeTool == CadTool.FILLET
                        val amount = if (isFillet) primaryObj.filletRadius else primaryObj.chamferAmount
                        val handleGeom = EdgeBevelHandle.computeHandle(
                            obj = primaryObj,
                            mesh = primaryMesh,
                            camera = camera,
                            isFillet = isFillet,
                            amountUnits = amount,
                        )
                        drawEdgeBevelHandle(
                            camera = camera,
                            w = w,
                            h = h,
                            geom = handleGeom,
                            isDragging = isDraggingEdgeBevel,
                            snapStepMm = bevelSnapStepMm,
                            gridSnap = gridSnap,
                            isDarkStudio = isDarkStudio,
                            textMeasurer = textMeasurer,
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
                isDarkStudio = isDarkStudio,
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
                isDarkStudio = isDarkStudio,
                textMeasurer = textMeasurer,
            )
        }

        // 9. Real-time FDM Overhang / CNC Undercut Heatmap Overlay
        if (showOverhangHeatmap) {
            drawOverhangHeatmapOverlay(
                camera = camera,
                w = w,
                h = h,
                objects = objects,
                meshes = meshes,
                byId = byId,
                processMode = mfgProcessMode,
                textMeasurer = textMeasurer,
                isDarkStudio = isDarkStudio,
            )
        }
    }

    private fun DrawScope.drawOverhangHeatmapOverlay(
        camera: CadCamera,
        w: Float,
        h: Float,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
        byId: Map<String, CadObjectDescriptor>,
        processMode: MfgProcessMode,
        textMeasurer: TextMeasurer?,
        isDarkStudio: Boolean,
    ) {
        val eye = camera.eyePosition()
        val (_, _, forward) = camera.basis()
        val triPath = Path()
        val minAngleDeg = processMode.overhangThresholdDeg
        val severeAngleDeg = processMode.severeOverhangDeg
        var shadedCount = 0
        var severeCount = 0

        for (obj in objects) {
            if (!obj.kind.isGeometryKind || obj.kind.isSketchKind) continue
            if (!SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = meshes[obj.objId] ?: continue
            if (mesh.triangles.isEmpty()) continue
            val basePlaneY = mesh.boundsMin.y + 0.03f

            for (tri in mesh.triangles) {
                if (tri.normal.y >= -0.05f) continue
                val centerY = (tri.v0.y + tri.v1.y + tri.v2.y) * (1f / 3f)
                if (centerY <= basePlaneY) continue // resting on print bed / fixture base

                // Angle measured from vertical axis (0° = straight down, 90° = vertical wall)
                val nLen = tri.normal.length()
                if (nLen <= 1e-5f) continue
                val downDot = (-tri.normal.y / nLen).coerceIn(-1f, 1f)
                // Convert to overhang angle from vertical wall (0° = vertical, 90° = flat underside)
                val overhangFromVerticalDeg = (kotlin.math.asin(downDot) * (180.0 / kotlin.math.PI)).toFloat()
                if (overhangFromVerticalDeg < minAngleDeg) continue

                val center = (tri.v0 + tri.v1 + tri.v2) * (1f / 3f)
                val toEye = if (camera.orthographic) -forward else (eye - center)
                if (tri.normal.dot(toEye) <= -0.05f) continue

                val p0 = camera.project(tri.v0, w, h)
                val p1 = camera.project(tri.v1, w, h)
                val p2 = camera.project(tri.v2, w, h)
                if (!p0.visible || !p1.visible || !p2.visible) continue

                val isSevere = overhangFromVerticalDeg >= severeAngleDeg
                val fill = if (isSevere) {
                    severeCount++
                    SignalCoral.copy(alpha = 0.56f)
                } else {
                    PrecisionAmber.copy(alpha = 0.44f)
                }
                val strokeColor = if (isSevere) SignalCoral.copy(alpha = 0.72f) else PrecisionAmber.copy(alpha = 0.58f)

                triPath.reset()
                triPath.moveTo(p0.x, p0.y)
                triPath.lineTo(p1.x, p1.y)
                triPath.lineTo(p2.x, p2.y)
                triPath.close()
                drawPath(triPath, color = fill)
                drawPath(triPath, color = strokeColor, style = Stroke(width = 0.9f))
                shadedCount++
            }
        }

        if (textMeasurer != null) {
            val d = density.coerceAtLeast(1f)
            val label = if (shadedCount == 0) {
                "${processMode.label} HEATMAP: NO OVERHANGS >${minAngleDeg.toInt()}°"
            } else {
                "${processMode.label} HEATMAP: AMBER >${minAngleDeg.toInt()}° · RED >${severeAngleDeg.toInt()}° ($severeCount crit)"
            }
            val layout = textMeasurer.measure(
                text = label,
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDarkStudio) Color(0xFFF3F4F6) else Color(0xFF111827),
                ),
            )
            val padX = 10f * d
            val padY = 4f * d
            val pillW = layout.size.width + padX * 2f
            val pillH = layout.size.height + padY * 2f
            val pillX = (w - pillW) * 0.5f
            val pillY = 108f * d
            val bg = if (isDarkStudio) Color(0xCC111827) else Color(0xE6FFFFFF)
            val border = when {
                severeCount > 0 -> SignalCoral
                shadedCount > 0 -> PrecisionAmber
                else -> SignalLime
            }
            drawRoundRect(
                color = bg,
                topLeft = Offset(pillX, pillY),
                size = androidx.compose.ui.geometry.Size(pillW, pillH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(999f, 999f),
            )
            drawRoundRect(
                color = border.copy(alpha = 0.8f),
                topLeft = Offset(pillX, pillY),
                size = androidx.compose.ui.geometry.Size(pillW, pillH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(999f, 999f),
                style = Stroke(width = 1.4f * d),
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(pillX + padX, pillY + padY),
            )
        }
    }

    private fun DrawScope.drawEdgeBevelHandle(
        camera: CadCamera,
        w: Float,
        h: Float,
        geom: EdgeBevelHandleGeometry,
        isDragging: Boolean,
        snapStepMm: Float,
        gridSnap: Boolean,
        isDarkStudio: Boolean,
        textMeasurer: TextMeasurer?,
    ) {
        val d = density.coerceAtLeast(1f)
        val accent = if (geom.isFillet) ElectricCyan else PrecisionAmber
        val secondaryStroke = if (isDarkStudio) Color(0xCCFFFFFF) else Color(0xCC111820)

        // 1. Highlight target edge (or full circular rim for cylinder/cone)
        if (geom.isCircularRim && geom.rimCirclePoints.size >= 2) {
            val rimPath = Path()
            var started = false
            for (pt in geom.rimCirclePoints) {
                val sp = camera.project(pt, w, h)
                if (!sp.visible) continue
                if (!started) {
                    rimPath.moveTo(sp.x, sp.y)
                    started = true
                } else {
                    rimPath.lineTo(sp.x, sp.y)
                }
            }
            if (started) {
                drawPath(
                    path = rimPath,
                    color = accent.copy(alpha = if (isDragging) 0.35f else 0.22f),
                    style = Stroke(width = 7f * d, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawPath(
                    path = rimPath,
                    color = accent.copy(alpha = 0.92f),
                    style = Stroke(width = 2.6f * d, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        } else {
            val ea = camera.project(geom.edgeStart, w, h)
            val eb = camera.project(geom.edgeEnd, w, h)
            if (ea.visible && eb.visible) {
                val aOff = Offset(ea.x, ea.y)
                val bOff = Offset(eb.x, eb.y)
                drawLine(
                    color = accent.copy(alpha = if (isDragging) 0.38f else 0.24f),
                    start = aOff,
                    end = bOff,
                    strokeWidth = 8.5f * d,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = accent,
                    start = aOff,
                    end = bOff,
                    strokeWidth = 3f * d,
                    cap = StrokeCap.Round,
                )
            }
        }

        // 2. Live 3D cross-section preview (tangent quarter-circle arc for fillet, 45° miter line for chamfer)
        val previewPts = EdgeBevelHandle.buildCrossSectionPreview(geom, segments = 14)
        val previewPath = Path()
        var pStarted = false
        for (pt in previewPts) {
            val sp = camera.project(pt, w, h)
            if (!sp.visible) continue
            if (!pStarted) {
                previewPath.moveTo(sp.x, sp.y)
                pStarted = true
            } else {
                previewPath.lineTo(sp.x, sp.y)
            }
        }
        if (pStarted) {
            drawPath(
                path = previewPath,
                color = accent,
                style = Stroke(width = (if (isDragging) 3.4f else 2.6f) * d, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            // Subtle dashed setback guides from preview ends back to corner edgeMid
            val midSp = camera.project(geom.edgeMid, w, h)
            val firstSp = camera.project(previewPts.first(), w, h)
            val lastSp = camera.project(previewPts.last(), w, h)
            val dash = PathEffect.dashPathEffect(floatArrayOf(4f * d, 3f * d), 0f)
            if (midSp.visible && firstSp.visible) {
                drawLine(
                    color = accent.copy(alpha = 0.55f),
                    start = Offset(firstSp.x, firstSp.y),
                    end = Offset(midSp.x, midSp.y),
                    strokeWidth = 1.4f * d,
                    pathEffect = dash,
                )
            }
            if (midSp.visible && lastSp.visible) {
                drawLine(
                    color = accent.copy(alpha = 0.55f),
                    start = Offset(lastSp.x, lastSp.y),
                    end = Offset(midSp.x, midSp.y),
                    strokeWidth = 1.4f * d,
                    pathEffect = dash,
                )
            }
        }

        // 3. Outward 45° interactive arrow handle + precision drag track ruler
        val p0 = camera.project(geom.edgeMid, w, h)
        val p1 = camera.project(geom.handleTip, w, h)
        if (!p0.visible || !p1.visible) return

        val startOff = Offset(p0.x, p0.y)
        val tipOff = Offset(p1.x, p1.y)
        val maxLen = EdgeBevelHandle.MIN_HANDLE_LENGTH_UNITS + geom.maxRadiusUnits * EdgeBevelHandle.HANDLE_RADIUS_GAIN
        val pMax = camera.project(geom.edgeMid + geom.handleDir * maxLen, w, h)
        if (pMax.visible) {
            val maxOff = Offset(pMax.x, pMax.y)
            val rulerDash = PathEffect.dashPathEffect(floatArrayOf(3f * d, 4f * d), 0f)
            drawLine(
                color = secondaryStroke.copy(alpha = if (isDragging) 0.52f else 0.25f),
                start = startOff,
                end = maxOff,
                strokeWidth = 1.4f * d,
                pathEffect = rulerDash,
            )
            // Millimeter tick marks along the arrow track while dragging
            if (isDragging && geom.maxRadiusUnits > 0.05f) {
                val trackVec = maxOff - startOff
                val trackLen = trackVec.getDistance()
                if (trackLen > 12f * d) {
                    val perp = Offset(-trackVec.y / trackLen, trackVec.x / trackLen)
                    val tickStepUnits = (if (gridSnap) snapStepMm else 1.0f).coerceAtLeast(0.5f) / CadKernelMath.UNITS_TO_MM
                    val tickCount = (geom.maxRadiusUnits / tickStepUnits).toInt().coerceIn(2, 16)
                    for (i in 1..tickCount) {
                        val u = (i * tickStepUnits).coerceAtMost(geom.maxRadiusUnits)
                        val tLen = EdgeBevelHandle.MIN_HANDLE_LENGTH_UNITS + u * EdgeBevelHandle.HANDLE_RADIUS_GAIN
                        val frac = (tLen / maxLen).coerceIn(0f, 1f)
                        val tickCenter = Offset(startOff.x + trackVec.x * frac, startOff.y + trackVec.y * frac)
                        val halfTick = (if (i == tickCount) 5.5f else 3.2f) * d
                        drawLine(
                            color = accent.copy(alpha = if (i == tickCount) 0.9f else 0.5f),
                            start = tickCenter - perp * halfTick,
                            end = tickCenter + perp * halfTick,
                            strokeWidth = 1.4f * d,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }

        // Solid handle shaft
        drawLine(
            color = accent.copy(alpha = 0.95f),
            start = startOff,
            end = tipOff,
            strokeWidth = (if (isDragging) 3.4f else 2.8f) * d,
            cap = StrokeCap.Round,
        )

        // Precision triangular arrowhead pointing outward along handleDir
        val deltaScreen = tipOff - startOff
        val dLen = deltaScreen.getDistance()
        if (dLen > 8f * d) {
            val ux = deltaScreen.x / dLen
            val uy = deltaScreen.y / dLen
            val px = -uy
            val py = ux
            val headLen = 10f * d
            val headHalfW = 5f * d
            val arrowBase = Offset(tipOff.x - ux * (headLen + 6f * d), tipOff.y - uy * (headLen + 6f * d))
            val arrowTip = Offset(tipOff.x - ux * (5f * d), tipOff.y - uy * (5f * d))
            val headPath = Path().apply {
                moveTo(arrowTip.x, arrowTip.y)
                lineTo(arrowBase.x + px * headHalfW, arrowBase.y + py * headHalfW)
                lineTo(arrowBase.x - px * headHalfW, arrowBase.y - py * headHalfW)
                close()
            }
            drawPath(headPath, color = accent)
        }

        // Anchor dot on edge midpoint
        drawCircle(
            color = if (isDarkStudio) StudioObsidian else Color.White,
            radius = 5.2f * d,
            center = startOff,
        )
        drawCircle(
            color = accent,
            radius = 3.5f * d,
            center = startOff,
        )

        // Interactive circular grab ring at handle tip
        drawCircle(
            color = accent.copy(alpha = if (isDragging) 0.34f else 0.22f),
            radius = (if (isDragging) 20f else 15f) * d,
            center = tipOff,
        )
        drawCircle(
            color = if (isDarkStudio) Color(0xE0161A20) else Color(0xEEFFFFFF),
            radius = (if (isDragging) 10.5f else 9f) * d,
            center = tipOff,
        )
        drawCircle(
            color = accent,
            radius = (if (isDragging) 10.5f else 9f) * d,
            center = tipOff,
            style = Stroke(width = 2.6f * d),
        )
        drawCircle(
            color = accent,
            radius = (if (isDragging) 4.2f else 3.4f) * d,
            center = tipOff,
        )

        // 4. Crisp frosted numeric pill badge right beside the grab ring
        if (textMeasurer != null) {
            val atMax = geom.radiusUnits >= geom.maxRadiusUnits - 0.005f && geom.radiusUnits > 0.01f
            val baseLabel = EdgeBevelHandle.formatLabel(geom.isFillet, geom.radiusUnits)
            val badgeText = if (atMax) "$baseLabel MAX" else baseLabel
            val layout = textMeasurer.measure(
                text = badgeText,
                style = TextStyle(
                    color = if (isDarkStudio) ObsidianInkPrimary else InkPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            val padH = 8f * d
            val padV = 4f * d
            val pillW = layout.size.width + padH * 2f
            val pillH = layout.size.height + padV * 2f
            val bx = (tipOff.x + 16f * d).coerceIn(8f * d, (w - pillW - 8f * d).coerceAtLeast(8f * d))
            val by = (tipOff.y - pillH * 0.5f).coerceIn(8f * d, (h - pillH - 8f * d).coerceAtLeast(8f * d))
            drawRoundRect(
                color = if (isDarkStudio) Color(0xE0161A20) else Color(0xE8F6F8FA),
                topLeft = Offset(bx, by),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f),
            )
            drawRoundRect(
                color = accent.copy(alpha = if (isDragging) 0.95f else 0.72f),
                topLeft = Offset(bx, by),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f),
                style = Stroke(width = 1.4f * d),
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(bx + padH, by + padV),
            )
        }
    }

    private fun DrawScope.drawSnapIndicatorOverlay(
        camera: CadCamera,
        w: Float,
        h: Float,
        indicator: SnapIndicator,
        isDarkStudio: Boolean,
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
                    isDarkStudio = isDarkStudio,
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
        isDarkStudio: Boolean,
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
                        isDarkStudio = isDarkStudio,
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
                        isDarkStudio = isDarkStudio,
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
                        isDarkStudio = isDarkStudio,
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
            drawCircle(color = if (isDarkStudio) ObsidianCanvas else StudioObsidian, radius = 2.0f * d, center = off)
            drawMeasureBadge(
                textMeasurer = textMeasurer,
                text = "P${idx + 1}",
                center = Offset(off.x + 15f * d, off.y - 12f * d),
                accent = col,
                w = w,
                h = h,
                d = d,
                isDarkStudio = isDarkStudio,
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
        isDarkStudio: Boolean = false,
    ) {
        if (textMeasurer == null) return
        val resolvedAccent = if (isDarkStudio && accent == ElectricCyan) SelectionYellow else accent
        val layout = textMeasurer.measure(
            text = text,
            style = TextStyle(
                color = resolvedAccent,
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

        val badgeFill = if (isDarkStudio) {
            Color(0xFF1A2128).copy(alpha = 0.90f)
        } else {
            HardwareCard.copy(alpha = 0.96f)
        }
        val badgeStroke = if (isDarkStudio) {
            ObsidianInkPrimary.copy(alpha = 0.28f)
        } else {
            InkPrimary.copy(alpha = 0.72f)
        }

        drawRoundRect(
            color = badgeFill,
            topLeft = Offset(left, top),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(6f * d, 6f * d),
        )
        drawRoundRect(
            color = badgeStroke,
            topLeft = Offset(left, top),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(6f * d, 6f * d),
            style = Stroke(width = 1.0f * d),
        )
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(left + padH, top + padV),
        )
    }

    private fun DrawScope.drawViewfinderReticleGrid(
        w: Float,
        h: Float,
        isDarkStudio: Boolean = false,
    ) {
        val d = density.coerceAtLeast(1f)
        val cols = 5
        val rows = 4
        val stepX = w / (cols + 1)
        val stepY = h / (rows + 1)
        val tickArm = 5.5f * d
        val reticleInk = if (isDarkStudio) {
            ObsidianInkPrimary.copy(alpha = 0.22f)
        } else {
            InkPrimary.copy(alpha = 0.16f)
        }
        for (c in 1..cols) {
            val cx = c * stepX
            for (r in 1..rows) {
                val cy = r * stepY
                drawLine(reticleInk, Offset(cx - tickArm, cy), Offset(cx + tickArm, cy), strokeWidth = 1f * d)
                drawLine(reticleInk, Offset(cx, cy - tickArm), Offset(cx, cy + tickArm), strokeWidth = 1f * d)
            }
        }
        // Center luminous yellow optical crosshair reticle (VWFNDR reference)
        val midX = w * 0.5f
        val midY = h * 0.5f
        val centerArm = 12f * d
        val haloInk = if (isDarkStudio) SelectionYellow.copy(alpha = 0.22f) else InkPrimary.copy(alpha = 0.22f)
        drawLine(haloInk, Offset(midX - centerArm, midY), Offset(midX + centerArm, midY), strokeWidth = 2.8f * d)
        drawLine(haloInk, Offset(midX, midY - centerArm), Offset(midX, midY + centerArm), strokeWidth = 2.8f * d)
        drawLine(SelectionYellow, Offset(midX - centerArm, midY), Offset(midX + centerArm, midY), strokeWidth = 1.5f * d)
        drawLine(SelectionYellow, Offset(midX, midY - centerArm), Offset(midX, midY + centerArm), strokeWidth = 1.5f * d)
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
        isDarkStudio: Boolean,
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
                isDarkStudio = isDarkStudio,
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
        gridSnap: Boolean,
        showInfiniteGrid: Boolean,
        orthoViewLocked: Boolean,
        moveSnapMm: Float,
        isDarkStudio: Boolean = false,
        textMeasurer: TextMeasurer?,
    ) {
        val d = density.coerceAtLeast(1f)
        val show2DSketchGrid = activeTool.isSketchTool || customFrame != null || orthoViewLocked
        val floorFrame = SketchPlaneFrame.fromSketchPlane(SketchPlane.XZ)
        val floorSpec = InfiniteGridMath.computeBounds(
            camera = camera,
            viewW = w,
            viewH = h,
            frame = floorFrame,
            explicitSnapMm = null,
        )

        val baseMinorAlpha = if (isDarkStudio) 0.11f else 0.48f
        val baseMajorAlpha = if (isDarkStudio) 0.22f else 0.22f
        val minorBase = if (isDarkStudio) Color(0xFFFFFFFF) else HardwareHairline
        val majorBase = if (isDarkStudio) Color(0xFFFFFFFF) else InkPrimary

        // Draw segmented faded line along world space so infinite grid edges dissolve smoothly
        fun drawFadedWorldLine(
            start: Vec3,
            end: Vec3,
            color: Color,
            baseAlpha: Float,
            strokeWidth: Float,
            isFloor: Boolean,
            spec: InfiniteGridSpec,
            frame: SketchPlaneFrame,
        ) {
            val segments = if (isFloor && !camera.orthographic) 4 else 3
            for (seg in 0 until segments) {
                val t0 = seg.toFloat() / segments.toFloat()
                val t1 = (seg + 1).toFloat() / segments.toFloat()
                val w0 = start + (end - start) * t0
                val w1 = start + (end - start) * t1
                val midUv = frame.toPlane2D(w0 + (w1 - w0) * 0.5f)
                val fade = spec.fadeAlpha(midUv.u, midUv.v)
                if (fade <= 0.02f) continue
                val p0 = camera.project(w0, w, h)
                val p1 = camera.project(w1, w, h)
                if (p0.visible && p1.visible) {
                    drawLine(
                        color = color.copy(alpha = baseAlpha * fade),
                        start = Offset(p0.x, p0.y),
                        end = Offset(p1.x, p1.y),
                        strokeWidth = strokeWidth,
                    )
                }
            }
        }

        // 2a. Global infinite XZ floor grid (camera-centered, world-anchored)
        val verticalSketchActive = show2DSketchGrid && (customFrame != null || sketchPlane != SketchPlane.XZ) &&
            camera.orthographic
        if (showInfiniteGrid && !verticalSketchActive) {
            val minV = floorSpec.minVIdx * floorSpec.minorStepUnits
            val maxV = floorSpec.maxVIdx * floorSpec.minorStepUnits
            val minU = floorSpec.minUIdx * floorSpec.minorStepUnits
            val maxU = floorSpec.maxUIdx * floorSpec.minorStepUnits
            val gridAlphaScale = if (show2DSketchGrid && sketchPlane == SketchPlane.XZ && customFrame == null) 0.45f else 1f

            for (i in floorSpec.minUIdx..floorSpec.maxUIdx) {
                if (i == 0) continue
                val coordU = i * floorSpec.minorStepUnits
                val isMajor = kotlin.math.abs(i) % floorSpec.majorSubdivisions == 0
                val col = if (isMajor) majorBase else minorBase
                val alpha = (if (isMajor) baseMajorAlpha else baseMinorAlpha) * gridAlphaScale
                val stroke = if (isMajor) 1.2f * d else 0.85f * d
                drawFadedWorldLine(
                    start = Vec3(coordU, 0f, minV),
                    end = Vec3(coordU, 0f, maxV),
                    color = col,
                    baseAlpha = alpha,
                    strokeWidth = stroke,
                    isFloor = true,
                    spec = floorSpec,
                    frame = floorFrame,
                )
            }

            for (j in floorSpec.minVIdx..floorSpec.maxVIdx) {
                if (j == 0) continue
                val coordV = j * floorSpec.minorStepUnits
                val isMajor = kotlin.math.abs(j) % floorSpec.majorSubdivisions == 0
                val col = if (isMajor) majorBase else minorBase
                val alpha = (if (isMajor) baseMajorAlpha else baseMinorAlpha) * gridAlphaScale
                val stroke = if (isMajor) 1.2f * d else 0.85f * d
                drawFadedWorldLine(
                    start = Vec3(minU, 0f, coordV),
                    end = Vec3(maxU, 0f, coordV),
                    color = col,
                    baseAlpha = alpha,
                    strokeWidth = stroke,
                    isFloor = true,
                    spec = floorSpec,
                    frame = floorFrame,
                )
            }

            // Subtle concentric drafting ring around origin (only when near view frustum)
            val ringRadius = 4.2f
            val distFromOrigin = kotlin.math.hypot(camera.target.x, camera.target.z)
            if (distFromOrigin < floorSpec.halfExtentUnits * 0.9f && camera.distance < 38f) {
                val ringSegments = 48
                val ringColor = if (isDarkStudio) Color(0xFFFFFFFF).copy(alpha = 0.14f) else InkPrimary.copy(alpha = 0.13f)
                var prevRingPt = camera.project(Vec3(ringRadius, 0f, 0f), w, h)
                for (seg in 1..ringSegments) {
                    val angle = (seg.toFloat() / ringSegments.toFloat()) * (2f * kotlin.math.PI.toFloat())
                    val nextPt = camera.project(
                        Vec3(kotlin.math.cos(angle) * ringRadius, 0f, kotlin.math.sin(angle) * ringRadius),
                        w,
                        h,
                    )
                    if (prevRingPt.visible && nextPt.visible) {
                        drawLine(ringColor, Offset(prevRingPt.x, prevRingPt.y), Offset(nextPt.x, nextPt.y), strokeWidth = 1.05f * d)
                    }
                    prevRingPt = nextPt
                }
            }
        }

        // Origin X (Red) and Z (Blue) axes extending across visible infinite span + Y (Green) stem
        val axisMinU = floorSpec.minUIdx * floorSpec.minorStepUnits
        val axisMaxU = floorSpec.maxUIdx * floorSpec.minorStepUnits
        val axisMinV = floorSpec.minVIdx * floorSpec.minorStepUnits
        val axisMaxV = floorSpec.maxVIdx * floorSpec.minorStepUnits
        val axisAlphaBoost = if (showInfiniteGrid) 1f else 0.52f

        if (!verticalSketchActive) {
            drawFadedWorldLine(
                start = Vec3(axisMinU, 0f, 0f),
                end = Vec3(axisMaxU, 0f, 0f),
                color = AxisRed,
                baseAlpha = (if (isDarkStudio) 0.72f else 0.58f) * axisAlphaBoost,
                strokeWidth = 1.85f * d,
                isFloor = true,
                spec = floorSpec,
                frame = floorFrame,
            )
            drawFadedWorldLine(
                start = Vec3(0f, 0f, axisMinV),
                end = Vec3(0f, 0f, axisMaxV),
                color = AxisBlue,
                baseAlpha = (if (isDarkStudio) 0.76f else 0.58f) * axisAlphaBoost,
                strokeWidth = 1.85f * d,
                isFloor = true,
                spec = floorSpec,
                frame = floorFrame,
            )
        }
        val oy0 = camera.project(Vec3.ZERO, w, h)
        val oy1 = camera.project(Vec3(0f, 1.8f, 0f), w, h)
        if (oy0.visible && oy1.visible && !camera.orthographic) {
            drawLine(AxisGreen.copy(alpha = (if (isDarkStudio) 0.78f else 0.65f) * axisAlphaBoost), Offset(oy0.x, oy0.y), Offset(oy1.x, oy1.y), 1.9f * d)
        }

        // 2b. Infinite 2D Sketch Plane Drafting Grid (world-anchored, follows pan & respects snap spacing)
        if (show2DSketchGrid) {
            val activeFrame = customFrame ?: SketchPlaneFrame.fromSketchPlane(sketchPlane)
            val gridAccent = when {
                orthoViewLocked -> SignalLime
                customFrame != null -> PrecisionAmber
                else -> ElectricCyan
            }
            val sketchSpec = InfiniteGridMath.computeBounds(
                camera = camera,
                viewW = w,
                viewH = h,
                frame = activeFrame,
                explicitSnapMm = if (gridSnap) moveSnapMm else null,
            )

            if (showInfiniteGrid) {
                val minU = sketchSpec.minUIdx * sketchSpec.minorStepUnits
                val maxU = sketchSpec.maxUIdx * sketchSpec.minorStepUnits
                val minV = sketchSpec.minVIdx * sketchSpec.minorStepUnits
                val maxV = sketchSpec.maxVIdx * sketchSpec.minorStepUnits

                // Subtle drafting wash behind active face plane
                if (customFrame != null) {
                    val washHalf = kotlin.math.min(sketchSpec.halfExtentUnits * 0.6f, 6f)
                    val corners = listOf(
                        activeFrame.toWorld3D(Vec2(-washHalf, -washHalf)),
                        activeFrame.toWorld3D(Vec2(washHalf, -washHalf)),
                        activeFrame.toWorld3D(Vec2(washHalf, washHalf)),
                        activeFrame.toWorld3D(Vec2(-washHalf, washHalf)),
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
                    }
                }

                // Infinite local U lines
                for (i in sketchSpec.minUIdx..sketchSpec.maxUIdx) {
                    val coordU = i * sketchSpec.minorStepUnits
                    val isOriginLine = i == 0
                    val isMajor = !isOriginLine && kotlin.math.abs(i) % sketchSpec.majorSubdivisions == 0
                    val col = when {
                        isOriginLine -> AxisGreen
                        else -> gridAccent
                    }
                    val alpha = when {
                        isOriginLine -> 0.80f
                        isMajor -> if (isDarkStudio) 0.34f else 0.32f
                        else -> if (isDarkStudio) 0.14f else 0.13f
                    }
                    val stroke = when {
                        isOriginLine -> 1.85f * d
                        isMajor -> 1.2f * d
                        else -> 0.85f * d
                    }
                    drawFadedWorldLine(
                        start = activeFrame.toWorld3D(Vec2(coordU, minV)),
                        end = activeFrame.toWorld3D(Vec2(coordU, maxV)),
                        color = col,
                        baseAlpha = alpha,
                        strokeWidth = stroke,
                        isFloor = false,
                        spec = sketchSpec,
                        frame = activeFrame,
                    )
                }

                // Infinite local V lines
                for (j in sketchSpec.minVIdx..sketchSpec.maxVIdx) {
                    val coordV = j * sketchSpec.minorStepUnits
                    val isOriginLine = j == 0
                    val isMajor = !isOriginLine && kotlin.math.abs(j) % sketchSpec.majorSubdivisions == 0
                    val col = when {
                        isOriginLine -> if (customFrame == null && sketchPlane == SketchPlane.YZ) AxisBlue else AxisRed
                        else -> gridAccent
                    }
                    val alpha = when {
                        isOriginLine -> 0.80f
                        isMajor -> if (isDarkStudio) 0.34f else 0.32f
                        else -> if (isDarkStudio) 0.14f else 0.13f
                    }
                    val stroke = when {
                        isOriginLine -> 1.85f * d
                        isMajor -> 1.2f * d
                        else -> 0.85f * d
                    }
                    drawFadedWorldLine(
                        start = activeFrame.toWorld3D(Vec2(minU, coordV)),
                        end = activeFrame.toWorld3D(Vec2(maxU, coordV)),
                        color = col,
                        baseAlpha = alpha,
                        strokeWidth = stroke,
                        isFloor = false,
                        spec = sketchSpec,
                        frame = activeFrame,
                    )
                }
            }

            // Crisp floating status badge inside the viewport when sketching or 2D ortho locked
            val snapTag = InfiniteGridMath.formatSnapLabel(gridSnap, moveSnapMm).uppercase()
            val badgeText = when {
                orthoViewLocked && customFrame != null -> "2D ORTHO LOCK · ${customFrame.label.uppercase()} · $snapTag"
                orthoViewLocked -> "2D ORTHO LOCK · ${sketchPlane.label.uppercase()} · $snapTag"
                customFrame != null -> "FACE PLANE · ${customFrame.label.uppercase()} · $snapTag"
                else -> "2D GRID · ${sketchPlane.label.uppercase()} · $snapTag"
            }
            val badgeCenter = Offset(w * 0.5f, h * 0.16f + 22f * d)
            drawMeasureBadge(
                textMeasurer = textMeasurer,
                text = badgeText,
                center = badgeCenter,
                accent = gridAccent,
                w = w,
                h = h,
                d = d,
                isDarkStudio = isDarkStudio,
            )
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
        isDarkStudio: Boolean,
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
            // Live drafting dimension callouts (mm lengths & corner turn °) while sketching on 2D grid
            if (draftPoints.size >= 2 && textMeasurer != null) {
                val activeFrame = customFrame ?: SketchPlaneFrame.fromSketchPlane(sketchPlane)
                val callouts = SketchGridTools.buildDraftSegmentCallouts(draftPoints, activeFrame)
                for (co in callouts) {
                    val midSp = camera.project(co.midpoint3D, w, h)
                    if (midSp.visible) {
                        drawMeasureBadge(
                            textMeasurer = textMeasurer,
                            text = co.label,
                            center = Offset(midSp.x, midSp.y - 12f * d),
                            accent = ElectricCyan,
                            w = w,
                            h = h,
                            d = d,
                            isDarkStudio = isDarkStudio,
                        )
                    }
                    val ang = co.angleDeg
                    val angPt = co.angleAnchor3D
                    if (ang != null && angPt != null) {
                        val angSp = camera.project(angPt, w, h)
                        if (angSp.visible) {
                            drawMeasureBadge(
                                textMeasurer = textMeasurer,
                                text = String.format(Locale.US, "%.0f°", ang),
                                center = Offset(angSp.x, angSp.y),
                                accent = PrecisionAmber,
                                w = w,
                                h = h,
                                d = d,
                                isDarkStudio = isDarkStudio,
                            )
                        }
                    }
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
                    isDarkStudio = isDarkStudio,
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
                        isDarkStudio = isDarkStudio,
                    )
                }
            }
        }
    }
}
