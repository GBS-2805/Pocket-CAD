package com.example.cad

import androidx.compose.ui.geometry.Offset
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometric anchor & directional handle data for interactive viewport Fillet / Chamfer manipulation.
 * Anchors right on the camera-facing edge of the selected solid with an outward 45° drag arrow
 * and live 3D cross-section preview points (tangent quarter-circle arc for fillet, 45° miter line
 * for chamfer).
 */
data class EdgeBevelHandleGeometry(
    val edgeStart: Vec3,
    val edgeEnd: Vec3,
    val edgeMid: Vec3,
    val faceNormalA: Vec3,
    val faceNormalB: Vec3,
    val handleDir: Vec3,
    val handleTip: Vec3,
    val handleLengthUnits: Float,
    val radiusUnits: Float,
    val maxRadiusUnits: Float,
    val isFillet: Boolean,
    val isCircularRim: Boolean,
    val rimCirclePoints: List<Vec3> = emptyList(),
)

data class EdgeBevelHitResult(
    val hitKnob: Boolean,
    val hitShaft: Boolean,
    val hitEdge: Boolean,
    val screenStart: Offset,
    val screenTip: Offset,
    val screenDir: Offset,
) {
    val isHit: Boolean get() = hitKnob || hitShaft || hitEdge
}

object EdgeBevelHandle {

    const val MIN_HANDLE_LENGTH_UNITS = 0.72f
    const val HANDLE_RADIUS_GAIN = 1.65f
    const val DRAG_PX_PER_UNIT_DEFAULT = 210f

    fun computeMaxBevelUnits(obj: CadObjectDescriptor): Float = when (obj.kind) {
        CadKind.BOX -> (min(obj.width, min(obj.height, obj.depth)) * 0.5f * 0.45f).coerceIn(0.1f, 0.75f)
        CadKind.CYLINDER -> (min(obj.radius * 0.4f, obj.height * 0.5f * 0.4f)).coerceIn(0.1f, 0.65f)
        CadKind.CONE -> (min(obj.radius * 0.35f, obj.height * 0.25f)).coerceIn(0.1f, 0.55f)
        CadKind.SKETCH_RECT,
        CadKind.SKETCH_CIRCLE,
        CadKind.SKETCH_POLYLINE,
        CadKind.SKETCH_ARC,
        CadKind.SKETCH_SPLINE -> (obj.extrudeHeight * 0.35f).coerceIn(0.1f, 0.6f)
        else -> 0.5f
    }

    fun computeHandle(
        obj: CadObjectDescriptor,
        mesh: CadMesh,
        camera: CadCamera,
        isFillet: Boolean,
        amountUnits: Float,
    ): EdgeBevelHandleGeometry {
        val maxUnits = computeMaxBevelUnits(obj)
        val clamped = amountUnits.coerceIn(0f, maxUnits)
        val handleLen = MIN_HANDLE_LENGTH_UNITS + clamped * HANDLE_RADIUS_GAIN
        val camPos = camera.eyePosition()
        val pos = Vec3(obj.posX, obj.posY, obj.posZ)
        val rot = Vec3(obj.rotX, obj.rotY, obj.rotZ)
        val scale = Vec3(obj.scaleX, obj.scaleY, obj.scaleZ)

        fun tp(p: Vec3) = CadTransform.transformPoint(p, pos, rot, scale)
        fun tn(n: Vec3) = CadTransform.transformNormal(n, rot, scale).normalized()

        return when (obj.kind) {
            CadKind.BOX -> {
                val hx = obj.width * 0.5f
                val hy = obj.height * 0.5f
                val hz = obj.depth * 0.5f
                // 4 top edges (paired with outward side normal + top normal)
                val candidates = listOf(
                    Triple(Vec3(-hx, hy, hz), Vec3(hx, hy, hz), Vec3(0f, 0f, 1f)),
                    Triple(Vec3(hx, hy, hz), Vec3(hx, hy, -hz), Vec3(1f, 0f, 0f)),
                    Triple(Vec3(hx, hy, -hz), Vec3(-hx, hy, -hz), Vec3(0f, 0f, -1f)),
                    Triple(Vec3(-hx, hy, -hz), Vec3(-hx, hy, hz), Vec3(-1f, 0f, 0f)),
                ).map { (a, b, sideN) ->
                    val wa = tp(a)
                    val wb = tp(b)
                    val wMid = (wa + wb) * 0.5f
                    val nTop = tn(Vec3.UNIT_Y)
                    val nSide = tn(sideN)
                    val dir = (nTop + nSide).normalized()
                    val toCam = (camPos - wMid).normalized()
                    // Prefer edges clearly facing the camera with slight bias toward front-right view
                    val score = nSide.dot(toCam) + nTop.dot(toCam) * 0.35f
                    Triple(score, QuadData(wa, wb, wMid, nTop, nSide), dir)
                }
                val best = candidates.maxByOrNull { it.first }!!
                val q = best.second
                val dir = best.third
                EdgeBevelHandleGeometry(
                    edgeStart = q.edgeStart,
                    edgeEnd = q.edgeEnd,
                    edgeMid = q.edgeMid,
                    faceNormalA = q.normalTop,
                    faceNormalB = q.normalSide,
                    handleDir = dir,
                    handleTip = q.edgeMid + dir * handleLen,
                    handleLengthUnits = handleLen,
                    radiusUnits = clamped,
                    maxRadiusUnits = maxUnits,
                    isFillet = isFillet,
                    isCircularRim = false,
                )
            }

            CadKind.CYLINDER, CadKind.CONE -> {
                val r = max(0.08f, if (obj.kind == CadKind.CONE) obj.radius * 0.25f else obj.radius)
                val hy = obj.height * 0.5f
                val rimY = if (obj.kind == CadKind.CONE) -hy else hy
                val rimN = if (obj.kind == CadKind.CONE) Vec3(0f, -1f, 0f) else Vec3.UNIT_Y
                val worldCenter = tp(Vec3(0f, rimY, 0f))
                val nCap = tn(rimN)
                val rimPts = ArrayList<Vec3>(37)
                for (i in 0..36) {
                    val theta = (i.toFloat() / 36f) * (2f * PI.toFloat())
                    rimPts.add(tp(Vec3(cos(theta) * r, rimY, sin(theta) * r)))
                }
                // Pick the rim point facing the camera most directly
                val bestPt = rimPts.dropLast(1).minByOrNull { (it - camPos).length() } ?: worldCenter
                val radial = (bestPt - worldCenter).let { if (it.length() > 1e-4f) it.normalized() else Vec3.UNIT_X }
                val dir = (nCap + radial).normalized()
                // Short tangent edge highlight segment around bestPt
                val tangent = nCap.cross(radial).normalized()
                val segHalf = max(0.18f, r * 0.45f)
                EdgeBevelHandleGeometry(
                    edgeStart = bestPt - tangent * segHalf,
                    edgeEnd = bestPt + tangent * segHalf,
                    edgeMid = bestPt,
                    faceNormalA = nCap,
                    faceNormalB = radial,
                    handleDir = dir,
                    handleTip = bestPt + dir * handleLen,
                    handleLengthUnits = handleLen,
                    radiusUnits = clamped,
                    maxRadiusUnits = maxUnits,
                    isFillet = isFillet,
                    isCircularRim = true,
                    rimCirclePoints = rimPts,
                )
            }

            else -> {
                // Fallback for extruded sketches: anchor on front-facing top bounding edge
                val minB = mesh.boundsMin
                val maxB = mesh.boundsMax
                val topEdges = listOf(
                    Triple(Vec3(minB.x, maxB.y, maxB.z), Vec3(maxB.x, maxB.y, maxB.z), Vec3(0f, 0f, 1f)),
                    Triple(Vec3(maxB.x, maxB.y, maxB.z), Vec3(maxB.x, maxB.y, minB.z), Vec3(1f, 0f, 0f)),
                    Triple(Vec3(maxB.x, maxB.y, minB.z), Vec3(minB.x, maxB.y, minB.z), Vec3(0f, 0f, -1f)),
                    Triple(Vec3(minB.x, maxB.y, minB.z), Vec3(minB.x, maxB.y, maxB.z), Vec3(-1f, 0f, 0f)),
                )
                val best = topEdges.maxByOrNull { (a, b, n) ->
                    val mid = (a + b) * 0.5f
                    n.dot((camPos - mid).normalized())
                }!!
                val mid = (best.first + best.second) * 0.5f
                val dir = (Vec3.UNIT_Y + best.third).normalized()
                EdgeBevelHandleGeometry(
                    edgeStart = best.first,
                    edgeEnd = best.second,
                    edgeMid = mid,
                    faceNormalA = Vec3.UNIT_Y,
                    faceNormalB = best.third,
                    handleDir = dir,
                    handleTip = mid + dir * handleLen,
                    handleLengthUnits = handleLen,
                    radiusUnits = clamped,
                    maxRadiusUnits = maxUnits,
                    isFillet = isFillet,
                    isCircularRim = false,
                )
            }
        }
    }

    private data class QuadData(
        val edgeStart: Vec3,
        val edgeEnd: Vec3,
        val edgeMid: Vec3,
        val normalTop: Vec3,
        val normalSide: Vec3,
    )

    /**
     * Generates 3D cross-section preview points at the edge midpoint:
     * - Fillet: quarter-circle arc tangent to both adjacent faces with radius [previewRadius].
     * - Chamfer: crisp 45° straight miter segment connecting the two setback points.
     */
    fun buildCrossSectionPreview(geom: EdgeBevelHandleGeometry, segments: Int = 12): List<Vec3> {
        val r = max(0.08f, geom.radiusUnits.coerceAtLeast(0.08f))
        val setA = geom.edgeMid - geom.faceNormalB * r // setback along top face
        val setB = geom.edgeMid - geom.faceNormalA * r // setback along side face
        if (!geom.isFillet) {
            return listOf(setA, setB)
        }
        val arcCenter = geom.edgeMid - geom.faceNormalA * r - geom.faceNormalB * r
        val out = ArrayList<Vec3>(segments + 1)
        for (i in 0..segments) {
            val t = i.toFloat() / segments
            val ang = t * (PI.toFloat() * 0.5f)
            val pt = arcCenter + geom.faceNormalA * (cos(ang) * r) + geom.faceNormalB * (sin(ang) * r)
            out.add(pt)
        }
        return out
    }

    fun projectHandleScreenDirection(
        geom: EdgeBevelHandleGeometry,
        camera: CadCamera,
        w: Float,
        h: Float,
    ): Triple<Offset, Offset, Offset>? {
        val p0 = camera.project(geom.edgeMid, w, h)
        val p1 = camera.project(geom.handleTip, w, h)
        if (!p0.visible || !p1.visible) return null
        val s0 = Offset(p0.x, p0.y)
        val s1 = Offset(p1.x, p1.y)
        val dv = s1 - s0
        val len = dv.getDistance()
        val unitDir = if (len > 4f) Offset(dv.x / len, dv.y / len) else Offset(0.7071f, -0.7071f)
        return Triple(s0, s1, unitDir)
    }

    fun hitTestHandle(
        pos: Offset,
        geom: EdgeBevelHandleGeometry,
        camera: CadCamera,
        w: Float,
        h: Float,
        density: Float,
    ): EdgeBevelHitResult? {
        val proj = projectHandleScreenDirection(geom, camera, w, h) ?: return null
        val (s0, s1, dir) = proj
        val knobDist = (pos - s1).getDistance()
        val hitKnob = knobDist <= 30f * density
        val hitShaft = distanceToSegment(pos, s0, s1) <= 18f * density
        val ea = camera.project(geom.edgeStart, w, h)
        val eb = camera.project(geom.edgeEnd, w, h)
        val hitEdge = ea.visible && eb.visible &&
            distanceToSegment(pos, Offset(ea.x, ea.y), Offset(eb.x, eb.y)) <= 16f * density
        return EdgeBevelHitResult(
            hitKnob = hitKnob,
            hitShaft = hitShaft,
            hitEdge = hitEdge,
            screenStart = s0,
            screenTip = s1,
            screenDir = dir,
        )
    }

    /**
     * Projects a 2D pointer drag vector directly onto the handle's screen-space arrow axis so
     * dragging outward always increases the bevel radius and dragging inward decreases it.
     * Falls back to diagonal drag if the arrow is nearly foreshortened head-on.
     */
    fun computeDragDeltaPx(
        downPos: Offset,
        currentPos: Offset,
        screenDir: Offset,
    ): Float {
        val drag = currentPos - downPos
        val dirLen = sqrt(screenDir.x * screenDir.x + screenDir.y * screenDir.y)
        return if (dirLen > 0.25f) {
            (drag.x * screenDir.x + drag.y * screenDir.y) / dirLen
        } else {
            drag.x - drag.y
        }
    }

    fun snapBevelUnits(rawUnits: Float, maxUnits: Float, stepMm: Float, snapEnabled: Boolean): Float {
        val clamped = rawUnits.coerceIn(0f, maxUnits)
        if (!snapEnabled || stepMm <= 0.001f) return clamped
        val stepUnits = (stepMm / CadKernelMath.UNITS_TO_MM).coerceAtLeast(0.005f)
        return (round(clamped / stepUnits) * stepUnits).coerceIn(0f, maxUnits)
    }

    fun formatLabel(isFillet: Boolean, radiusUnits: Float): String {
        val mm = radiusUnits * CadKernelMath.UNITS_TO_MM
        return if (isFillet) {
            String.format(java.util.Locale.US, "R %.1f mm", mm)
        } else {
            String.format(java.util.Locale.US, "C %.1f mm", mm)
        }
    }

    private fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
        val ab = b - a
        val abLenSq = ab.x * ab.x + ab.y * ab.y
        if (abLenSq < 1e-4f) return (p - a).getDistance()
        val t = (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / abLenSq).coerceIn(0f, 1f)
        val proj = Offset(a.x + ab.x * t, a.y + ab.y * t)
        return (p - proj).getDistance()
    }
}
