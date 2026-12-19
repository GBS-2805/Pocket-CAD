package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchPlaneFrame
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

data class SketchSegment2D(
    val objId: String,
    val edgeIndex: Int,
    val a: Vec2,
    val b: Vec2,
)

data class SketchEdgeHit(
    val objId: String,
    val edgeIndex: Int,
    val a: Vec2,
    val b: Vec2,
    val distUnits: Float,
    val tAlong: Float,
)

data class SketchCornerHit(
    val objId: String,
    val cornerIndex: Int,
    val corner: Vec2,
    val prev: Vec2,
    val next: Vec2,
    val distUnits: Float,
)

data class SketchCenterHit(
    val objId: String,
    val center2D: Vec2,
    val distUnits: Float,
    val isCircle: Boolean,
)

data class DraftSegmentCallout(
    val edgeIndex: Int,
    val midpoint3D: Vec3,
    val lengthMm: Float,
    val label: String,
    val angleDeg: Float? = null,
    val angleAnchor3D: Vec3? = null,
)

data class TrimResult(
    val updatedObj: CadObjectDescriptor,
    val cutPoint2D: Vec2?,
    val message: String,
)

data class ExtendResult(
    val updatedObj: CadObjectDescriptor,
    val targetPoint2D: Vec2,
    val hitBoundary: Boolean,
    val deltaMm: Float,
    val message: String,
)

data class FilletCornerResult(
    val updatedObj: CadObjectDescriptor,
    val effectiveRadiusMm: Float,
    val message: String,
)

/**
 * Pure-Kotlin interactive 2D drafting tools operating inside the active [SketchPlaneFrame]
 * grid editor: segment hit-testing, intersection-aware Trim, ray-to-boundary Extend,
 * single-corner tangent circular Fillet, and live drafting dimension callouts.
 */
object SketchGridTools {

    private const val EPS = 1e-4f
    private const val MAX_EXTEND_UNITS = 40f // 400 mm

    /**
     * Converts a sketch object's local 2D loop into the active plane frame's UV coordinates.
     */
    fun getSketchLoopInFrame(
        obj: CadObjectDescriptor,
        frame: SketchPlaneFrame,
    ): List<Vec2> {
        if (!obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT) return emptyList()
        val localPts = SketchProEngine.extractLocalPoints2D(obj)
        if (localPts.size < 3) return emptyList()

        val pos = Vec3(obj.posX, obj.posY, obj.posZ)
        val rot = Vec3(obj.rotX, obj.rotY, obj.rotZ)
        val scale = Vec3(obj.scaleX, obj.scaleY, obj.scaleZ)
        val ownFrame = obj.customPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f)
            ?: SketchPlaneFrame.fromSketchPlane(obj.sketchPlane)

        return localPts.map { uv ->
            val local3 = ownFrame.toWorld3D(uv)
            val world3 = CadTransform.transformPoint(local3, pos, rot, scale)
            frame.toPlane2D(world3)
        }
    }

    /**
     * Writes a UV loop (in active [frame] space) back into a [CadObjectDescriptor] as a clean
     * `SKETCH_POLYLINE` preserving the sketch's plane, color, and extrude height.
     */
    fun replaceLoopFromFrame(
        source: CadObjectDescriptor,
        framePoints: List<Vec2>,
        frame: SketchPlaneFrame,
    ): CadObjectDescriptor {
        val cleaned = SketchCurveEngine.deduplicateSequential(framePoints, 0.002f)
        val c2 = cleaned.fold(Vec2(0f, 0f)) { acc, p -> acc + p } * (1f / cleaned.size.toFloat())
        val center3 = frame.toWorld3D(c2)
        val flat = cleaned.flatMap { listOf(it.u - c2.u, it.v - c2.v) }
        val hasCustomFrame = source.customPlaneFrame != null
        return source.copy(
            kind = CadKind.SKETCH_POLYLINE,
            posX = center3.x,
            posY = center3.y,
            posZ = center3.z,
            rotX = 0f,
            rotY = 0f,
            rotZ = 0f,
            scaleX = 1f,
            scaleY = 1f,
            scaleZ = 1f,
            customPlaneFrame = if (hasCustomFrame) {
                frame.copy(originX = 0f, originY = 0f, originZ = 0f)
            } else {
                null
            },
            sketchPoints = flat,
            sketchConstraints = emptyList(),
        )
    }

    /**
     * Collects all coplanar line segments from visible 2D sketches in [frame] space.
     */
    fun collectSegments(
        sketches: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
    ): List<SketchSegment2D> {
        val segs = ArrayList<SketchSegment2D>(sketches.size * 4)
        for (obj in sketches) {
            if (!obj.visible || !obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT) continue
            val loop = getSketchLoopInFrame(obj, frame)
            if (loop.size < 3) continue
            for (i in loop.indices) {
                segs.add(
                    SketchSegment2D(
                        objId = obj.objId,
                        edgeIndex = i,
                        a = loop[i],
                        b = loop[(i + 1) % loop.size],
                    ),
                )
            }
        }
        return segs
    }

    fun findNearestSketchEdge(
        tapUv: Vec2,
        sketches: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
        maxDistUnits: Float = 0.65f,
    ): SketchEdgeHit? {
        var best: SketchEdgeHit? = null
        for (seg in collectSegments(sketches, frame)) {
            val (dist, t) = pointToSegmentDistAndT(tapUv, seg.a, seg.b)
            if (dist <= maxDistUnits && (best == null || dist < best.distUnits)) {
                best = SketchEdgeHit(
                    objId = seg.objId,
                    edgeIndex = seg.edgeIndex,
                    a = seg.a,
                    b = seg.b,
                    distUnits = dist,
                    tAlong = t,
                )
            }
        }
        return best
    }

    fun findNearestSketchCorner(
        tapUv: Vec2,
        sketches: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
        maxDistUnits: Float = 0.75f,
    ): SketchCornerHit? {
        var best: SketchCornerHit? = null
        for (obj in sketches) {
            if (!obj.visible || !obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT || obj.kind == CadKind.SKETCH_CIRCLE) {
                continue
            }
            val loop = getSketchLoopInFrame(obj, frame)
            val n = loop.size
            if (n < 3) continue
            for (i in 0 until n) {
                val c = loop[i]
                val d = c.distTo(tapUv)
                if (d <= maxDistUnits && (best == null || d < best.distUnits)) {
                    best = SketchCornerHit(
                        objId = obj.objId,
                        cornerIndex = i,
                        corner = c,
                        prev = loop[(i - 1 + n) % n],
                        next = loop[(i + 1) % n],
                        distUnits = d,
                    )
                }
            }
        }
        return best
    }

    fun getSketchCenterInFrame(
        obj: CadObjectDescriptor,
        frame: SketchPlaneFrame,
    ): Vec2? {
        if (!obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT) return null
        val worldCenter = Vec3(obj.posX, obj.posY, obj.posZ)
        if (obj.kind == CadKind.SKETCH_CIRCLE || obj.kind == CadKind.SKETCH_RECT) {
            return frame.toPlane2D(worldCenter)
        }
        val loop = getSketchLoopInFrame(obj, frame)
        if (loop.isEmpty()) return frame.toPlane2D(worldCenter)
        val sum = loop.fold(Vec2(0f, 0f)) { acc, p -> acc + p }
        return sum * (1f / loop.size.toFloat())
    }

    fun findNearestSketchCenter(
        tapUv: Vec2,
        sketches: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
        maxDistUnits: Float = 1.0f,
    ): SketchCenterHit? {
        var best: SketchCenterHit? = null
        for (obj in sketches) {
            if (!obj.visible || !obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT) continue
            val center = getSketchCenterInFrame(obj, frame) ?: continue
            val centerDist = center.distTo(tapUv)
            // For circles, allow tapping anywhere near the center OR perimeter ring
            val hitDist = if (obj.kind == CadKind.SKETCH_CIRCLE) {
                val perimDist = abs(centerDist - obj.radius.coerceAtLeast(0.15f))
                min(centerDist, perimDist)
            } else {
                centerDist
            }
            if (hitDist <= maxDistUnits && (best == null || hitDist < best.distUnits)) {
                best = SketchCenterHit(
                    objId = obj.objId,
                    center2D = center,
                    distUnits = hitDist,
                    isCircle = obj.kind == CadKind.SKETCH_CIRCLE,
                )
            }
        }
        return best
    }

    /**
     * Interactive 2D Trim: clips the tapped segment at its nearest intersection with any other
     * coplanar sketch boundary segment, or removes the overhanging vertex cleanly when non-intersecting.
     */
    fun trimSegmentAtTap(
        target: CadObjectDescriptor,
        edgeIndex: Int,
        tapT: Float,
        allSketches: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
    ): TrimResult? {
        if (!target.kind.isSketchKind || target.kind == CadKind.SKETCH_TEXT || target.kind == CadKind.SKETCH_CIRCLE) {
            return null
        }
        val loop = getSketchLoopInFrame(target, frame).toMutableList()
        val n = loop.size
        if (n < 3) return null
        val eIdx = ((edgeIndex % n) + n) % n
        val nextIdx = (eIdx + 1) % n
        val a = loop[eIdx]
        val b = loop[nextIdx]

        // Collect all intersection t values strictly inside segment (a, b)
        val cutTs = ArrayList<Float>()
        for (other in collectSegments(allSketches, frame)) {
            if (other.objId == target.objId) {
                // Skip self and immediate adjacent edges sharing an endpoint
                val prevIdx = (eIdx - 1 + n) % n
                if (other.edgeIndex == eIdx || other.edgeIndex == nextIdx || other.edgeIndex == prevIdx) continue
            }
            val hit = segmentIntersectParam(a, b, other.a, other.b) ?: continue
            if (hit.first in 0.02f..0.98f && hit.second in -0.005f..1.005f) {
                cutTs.add(hit.first)
            }
        }
        val sortedCuts = cutTs.sorted().distinctBy { (it * 1000f).toInt() }

        if (sortedCuts.isNotEmpty()) {
            val firstCut = sortedCuts.first()
            val lastCut = sortedCuts.last()
            val tClamped = tapT.coerceIn(0f, 1f)

            return when {
                tClamped <= firstCut -> {
                    val pCut = lerp(a, b, firstCut)
                    loop[eIdx] = pCut
                    TrimResult(
                        updatedObj = replaceLoopFromFrame(target, loop, frame),
                        cutPoint2D = pCut,
                        message = "Trimmed start overshoot (${CadUnits.formatMm(a.distTo(pCut))})",
                    )
                }
                tClamped >= lastCut -> {
                    val pCut = lerp(a, b, lastCut)
                    loop[nextIdx] = pCut
                    TrimResult(
                        updatedObj = replaceLoopFromFrame(target, loop, frame),
                        cutPoint2D = pCut,
                        message = "Trimmed end overshoot (${CadUnits.formatMm(b.distTo(pCut))})",
                    )
                }
                else -> {
                    // Tap lies between two intersections -> trim segment down to the closer inner span
                    val prevCut = sortedCuts.last { it < tClamped }
                    val nextCut = sortedCuts.first { it > tClamped }
                    val p1 = lerp(a, b, prevCut)
                    val p2 = lerp(a, b, nextCut)
                    val mid = (p1 + p2) * 0.5f
                    loop[eIdx] = p1
                    loop[nextIdx] = p2
                    TrimResult(
                        updatedObj = replaceLoopFromFrame(target, loop, frame),
                        cutPoint2D = mid,
                        message = "Trimmed interior span (${CadUnits.formatMm(p1.distTo(p2))})",
                    )
                }
            }
        }

        // No intersections: remove the edge cleanly by collapsing its endpoint if >= 4 vertices
        if (n >= 4) {
            val mid = (a + b) * 0.5f
            val removedLen = a.distTo(b)
            loop.removeAt(if (tapT < 0.5f) eIdx else nextIdx)
            return TrimResult(
                updatedObj = replaceLoopFromFrame(target, loop, frame),
                cutPoint2D = mid,
                message = "Removed edge (${CadUnits.formatMm(removedLen)})",
            )
        }

        // Triangle with no intersections -> cannot collapse below 3 vertices
        return TrimResult(
            updatedObj = target,
            cutPoint2D = null,
            message = "Need 4+ edges or an intersecting sketch to trim",
        )
    }

    /**
     * Interactive 2D Extend: extends the tapped end of segment `(a, b)` outward along its
     * direction until it meets the nearest coplanar boundary edge — or extends to the next
     * major grid interval if no boundary intersects its ray.
     */
    fun extendSegmentAtTap(
        target: CadObjectDescriptor,
        edgeIndex: Int,
        tapT: Float,
        allSketches: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
        gridStepUnits: Float = 0.25f,
    ): ExtendResult? {
        if (!target.kind.isSketchKind || target.kind == CadKind.SKETCH_TEXT || target.kind == CadKind.SKETCH_CIRCLE) {
            return null
        }
        val loop = getSketchLoopInFrame(target, frame).toMutableList()
        val n = loop.size
        if (n < 3) return null
        val eIdx = ((edgeIndex % n) + n) % n
        val nextIdx = (eIdx + 1) % n
        val a = loop[eIdx]
        val b = loop[nextIdx]

        val extendEnd = tapT >= 0.5f
        val startPt = if (extendEnd) b else a
        val dirRaw = if (extendEnd) (b - a) else (a - b)
        val len = dirRaw.length()
        if (len < EPS) return null
        val dir = Vec2(dirRaw.u / len, dirRaw.v / len)

        var bestRayT = Float.POSITIVE_INFINITY
        var bestHitPt: Vec2? = null
        val prevIdx = (eIdx - 1 + n) % n
        val nextEdgeIdx = nextIdx

        for (other in collectSegments(allSketches, frame)) {
            if (other.objId == target.objId) {
                if (other.edgeIndex == eIdx) continue
                if (extendEnd && other.edgeIndex == nextEdgeIdx) continue
                if (!extendEnd && other.edgeIndex == prevIdx) continue
            }
            val hit = raySegmentIntersect(startPt, dir, other.a, other.b) ?: continue
            if (hit > 0.02f && hit <= MAX_EXTEND_UNITS && hit < bestRayT) {
                bestRayT = hit
                bestHitPt = startPt + dir * hit
            }
        }

        val hitBoundary = bestHitPt != null
        val finalPt = bestHitPt ?: run {
            val major = max(0.5f, gridStepUnits * 2f)
            val extDist = computeNextGridExtension(startPt, dir, major)
            startPt + dir * extDist
        }

        if (extendEnd) {
            loop[nextIdx] = finalPt
        } else {
            loop[eIdx] = finalPt
        }
        val deltaMm = CadUnits.toMm(startPt.distTo(finalPt))
        return ExtendResult(
            updatedObj = replaceLoopFromFrame(target, loop, frame),
            targetPoint2D = finalPt,
            hitBoundary = hitBoundary,
            deltaMm = deltaMm,
            message = if (hitBoundary) {
                "Extended +${SketchProEngine.formatMmCompact(deltaMm)} to boundary"
            } else {
                "Extended +${SketchProEngine.formatMmCompact(deltaMm)} to grid"
            },
        )
    }

    /**
     * Interactive single-corner 2D Fillet: rounds ONLY the tapped vertex [cornerIndex]
     * with a tangent circular arc of radius [radiusMm], leaving all other corners crisp!
     * Automatically converts a `SKETCH_RECT` into a 4-vertex `SKETCH_POLYLINE` so users
     * can fillet individual rectangle corners independently.
     */
    fun filletSingleCorner(
        target: CadObjectDescriptor,
        cornerIndex: Int,
        radiusMm: Float,
        frame: SketchPlaneFrame,
        arcSegments: Int = 6,
    ): FilletCornerResult? {
        if (!target.kind.isSketchKind || target.kind == CadKind.SKETCH_TEXT || target.kind == CadKind.SKETCH_CIRCLE) {
            return null
        }
        val loop = getSketchLoopInFrame(target, frame).toMutableList()
        val n = loop.size
        if (n < 3) return null
        val idx = ((cornerIndex % n) + n) % n
        val prev = loop[(idx - 1 + n) % n]
        val curr = loop[idx]
        val next = loop[(idx + 1) % n]

        val vIn = prev - curr
        val vOut = next - curr
        val lenIn = vIn.length()
        val lenOut = vOut.length()
        if (lenIn < 0.02f || lenOut < 0.02f) return null

        val uIn = Vec2(vIn.u / lenIn, vIn.v / lenIn)
        val uOut = Vec2(vOut.u / lenOut, vOut.v / lenOut)
        val cosTheta = (uIn.u * uOut.u + uIn.v * uOut.v).coerceIn(-0.9995f, 0.9995f)
        val theta = kotlin.math.acos(cosTheta)
        if (theta < 0.1f || theta > PI.toFloat() - 0.1f) {
            return null
        }

        val halfAngle = theta * 0.5f
        val tanHalf = tan(halfAngle).coerceAtLeast(1e-3f)
        val desiredR = CadUnits.fromMm(radiusMm.coerceIn(0.3f, 80f))
        val maxTangent = min(lenIn, lenOut) * 0.45f
        val tangentDist = min(desiredR / tanHalf, maxTangent)
        val effectiveR = tangentDist * tanHalf
        if (effectiveR < 0.01f) return null

        val pStart = curr + uIn * tangentDist
        val pEnd = curr + uOut * tangentDist
        val bisRaw = uIn + uOut
        val bisLen = hypot(bisRaw.u, bisRaw.v).coerceAtLeast(1e-4f)
        val bisector = Vec2(bisRaw.u / bisLen, bisRaw.v / bisLen)
        val centerDist = effectiveR / sin(halfAngle).coerceAtLeast(1e-3f)
        val center = curr + bisector * centerDist

        val aStart = atan2(pStart.v - center.v, pStart.u - center.u)
        val aEnd = atan2(pEnd.v - center.v, pEnd.u - center.u)
        var delta = aEnd - aStart
        while (delta > PI.toFloat()) delta -= (2f * PI.toFloat())
        while (delta < -PI.toFloat()) delta += (2f * PI.toFloat())

        val segs = arcSegments.coerceIn(4, 14)
        val arcPts = ArrayList<Vec2>(segs + 1)
        for (s in 0..segs) {
            val t = s.toFloat() / segs.toFloat()
            val ang = aStart + delta * t
            arcPts.add(Vec2(center.u + cos(ang) * effectiveR, center.v + sin(ang) * effectiveR))
        }

        val nextLoop = ArrayList<Vec2>(n + arcPts.size)
        for (i in 0 until n) {
            if (i == idx) nextLoop.addAll(arcPts) else nextLoop.add(loop[i])
        }
        val effectiveMm = CadUnits.toMm(effectiveR)
        return FilletCornerResult(
            updatedObj = replaceLoopFromFrame(target, nextLoop, frame),
            effectiveRadiusMm = effectiveMm,
            message = "Corner filleted R${SketchProEngine.formatMmCompact(effectiveMm)}",
        )
    }

    /**
     * Live drafting callouts (`mm` length + `°` corner turn angle) shown in real time
     * while actively tapping polyline/arc/spline segments inside the 2D sketch plane grid editor.
     */
    fun buildDraftSegmentCallouts(
        draftPoints: List<Vec3>,
        frame: SketchPlaneFrame,
        maxSegments: Int = 8,
    ): List<DraftSegmentCallout> {
        if (draftPoints.size < 2) return emptyList()
        val result = ArrayList<DraftSegmentCallout>()
        val startIdx = max(0, draftPoints.size - 1 - maxSegments)
        for (i in startIdx until draftPoints.lastIndex) {
            val a = draftPoints[i]
            val b = draftPoints[i + 1]
            val lenMm = CadUnits.toMm((b - a).length())
            if (lenMm < 0.2f) continue

            var angDeg: Float? = null
            var angAnchor: Vec3? = null
            if (i > 0) {
                val pPrev = frame.toPlane2D(draftPoints[i - 1])
                val pCurr = frame.toPlane2D(a)
                val pNext = frame.toPlane2D(b)
                angDeg = SketchProEngine.interiorAngleDeg(pPrev, pCurr, pNext)
                if (angDeg != null && angDeg in 5f..175f) {
                    val d1 = (pPrev - pCurr).let { v -> val l = max(1e-4f, v.length()); Vec2(v.u / l, v.v / l) }
                    val d2 = (pNext - pCurr).let { v -> val l = max(1e-4f, v.length()); Vec2(v.u / l, v.v / l) }
                    val bis = (d1 + d2).let { v -> val l = max(1e-4f, v.length()); Vec2(v.u / l, v.v / l) }
                    angAnchor = frame.toWorld3D(pCurr + bis * 0.34f)
                }
            }
            result.add(
                DraftSegmentCallout(
                    edgeIndex = i,
                    midpoint3D = (a + b) * 0.5f,
                    lengthMm = lenMm,
                    label = SketchProEngine.formatMmCompact(lenMm),
                    angleDeg = angDeg,
                    angleAnchor3D = angAnchor,
                ),
            )
        }
        return result
    }

    private fun computeNextGridExtension(start: Vec2, dir: Vec2, step: Float): Float {
        // Snap cleanly to the next axis-aligned major grid line along the dominant ray axis
        val candU = if (abs(dir.u) > 0.25f) {
            val targetU = if (dir.u > 0f) {
                (floor(start.u / step) + 1f) * step
            } else {
                (kotlin.math.ceil(start.u / step) - 1f) * step
            }
            val t = (targetU - start.u) / dir.u
            if (t > 0.08f) t else step
        } else Float.POSITIVE_INFINITY

        val candV = if (abs(dir.v) > 0.25f) {
            val targetV = if (dir.v > 0f) {
                (floor(start.v / step) + 1f) * step
            } else {
                (kotlin.math.ceil(start.v / step) - 1f) * step
            }
            val t = (targetV - start.v) / dir.v
            if (t > 0.08f) t else step
        } else Float.POSITIVE_INFINITY

        val chosen = min(candU, candV)
        return if (chosen.isFinite()) chosen.coerceIn(step * 0.5f, step * 4f) else step
    }

    private fun pointToSegmentDistAndT(pt: Vec2, a: Vec2, b: Vec2): Pair<Float, Float> {
        val ab = b - a
        val lenSq = ab.u * ab.u + ab.v * ab.v
        if (lenSq < 1e-6f) return pt.distTo(a) to 0f
        val t = (((pt.u - a.u) * ab.u + (pt.v - a.v) * ab.v) / lenSq).coerceIn(0f, 1f)
        val proj = Vec2(a.u + ab.u * t, a.v + ab.v * t)
        return pt.distTo(proj) to t
    }

    /**
     * Returns `(tOnAB, tOnCD)` if segments `(a, b)` and `(c, d)` cross non-parallel.
     */
    fun segmentIntersectParam(a: Vec2, b: Vec2, c: Vec2, d: Vec2): Pair<Float, Float>? {
        val r = b - a
        val s = d - c
        val denom = r.u * s.v - r.v * s.u
        if (abs(denom) < 1e-5f) return null
        val ca = c - a
        val t = (ca.u * s.v - ca.v * s.u) / denom
        val u = (ca.u * r.v - ca.v * r.u) / denom
        return t to u
    }

    /**
     * Returns forward distance `t > 0` where ray `origin + t * dir` hits segment `(c, d)`.
     */
    fun raySegmentIntersect(origin: Vec2, dir: Vec2, c: Vec2, d: Vec2): Float? {
        val s = d - c
        val denom = dir.u * s.v - dir.v * s.u
        if (abs(denom) < 1e-5f) return null
        val co = c - origin
        val t = (co.u * s.v - co.v * s.u) / denom
        val u = (co.u * dir.v - co.v * dir.u) / denom
        return if (t > 0f && u in -0.005f..1.005f) t else null
    }

    private fun lerp(a: Vec2, b: Vec2, t: Float): Vec2 =
        Vec2(a.u + (b.u - a.u) * t, a.v + (b.v - a.v) * t)
}
