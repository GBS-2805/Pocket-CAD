package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchConstraint
import com.example.data.SketchConstraintKind
import com.example.data.SketchPlane
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class LiveDimensionKind {
    LENGTH_MM,
    DIAMETER_MM,
    RADIUS_MM,
    ANGLE_DEG,
}

/**
 * Interactive on-canvas dimension pill anchored to a 3D point on the active 2D sketch.
 */
data class LiveDimensionPill(
    val id: String,
    val objectId: String,
    val edgeIndex: Int,
    val kind: LiveDimensionKind,
    val anchor3D: Vec3,
    val value: Float,
    val label: String,
    val isConstrained: Boolean,
    val constraintBadges: List<String> = emptyList(),
)

/**
 * Standard ISO 273 medium-fit metric fastener clearance holes for 3D printing & CNC.
 */
enum class IsoHolePreset(
    val code: String,
    val clearanceDiameterMm: Float,
    val description: String,
) {
    M2("M2", 2.2f, "ISO 273 M2 clearance"),
    M3("M3", 3.2f, "ISO 273 M3 clearance"),
    M4("M4", 4.3f, "ISO 273 M4 clearance"),
    M5("M5", 5.3f, "ISO 273 M5 clearance"),
    M6("M6", 6.4f, "ISO 273 M6 clearance"),
    M8("M8", 8.4f, "ISO 273 M8 clearance"),
}

/**
 * Common 3D printing & CNC 2D offset presets (positive = outward clearance, negative = inward wall).
 */
data class OffsetTolerancePreset(
    val label: String,
    val offsetMm: Float,
    val purpose: String,
)

data class SketchConstraintStatus(
    val totalConstraints: Int,
    val lockedEdges: Int,
    val totalEdges: Int,
    val isClosedManifoldReady: Boolean,
    val summaryLabel: String,
)

object SketchProEngine {
    val TOLERANCE_PRESETS: List<OffsetTolerancePreset> = listOf(
        OffsetTolerancePreset("+0.1 Press", 0.1f, "Tight press-fit tolerance"),
        OffsetTolerancePreset("+0.2 Slip", 0.2f, "FDM 3D print slip clearance"),
        OffsetTolerancePreset("+0.4 Loose", 0.4f, "Easy slide / CNC burr margin"),
        OffsetTolerancePreset("-1.6 Wall", -1.6f, "4-perimeter 0.4mm nozzle wall"),
        OffsetTolerancePreset("-2.4 Wall", -2.4f, "Rigid enclosure wall inset"),
    )

    private const val MAX_MITER_RATIO = 3.5f
    private const val MIN_PRINTABLE_SPAN_MM = 0.6f

    /**
     * Extracts interactive, tap-to-edit mm / Ø / ° dimension pills for a selected 2D sketch.
     */
    fun buildLiveDimensionPills(
        obj: CadObjectDescriptor,
        mesh: CadMesh?,
        maxPills: Int = 6,
    ): List<LiveDimensionPill> {
        if (!obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT) return emptyList()

        val pills = ArrayList<LiveDimensionPill>()
        val pos = Vec3(obj.posX, obj.posY, obj.posZ)
        val rot = Vec3(obj.rotX, obj.rotY, obj.rotZ)
        val scale = Vec3(obj.scaleX, obj.scaleY, obj.scaleZ)

        fun localToWorld(u: Float, v: Float): Vec3 {
            val frame = obj.customPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f)
            val local = frame?.toWorld3D(Vec2(u, v)) ?: when (obj.sketchPlane) {
                SketchPlane.XZ -> Vec3(u, 0f, v)
                SketchPlane.XY -> Vec3(u, v, 0f)
                SketchPlane.YZ -> Vec3(0f, v, u)
            }
            return CadTransform.transformPoint(local, pos, rot, scale)
        }

        when (obj.kind) {
            CadKind.SKETCH_RECT -> {
                val hw = max(0.1f, obj.width * 0.5f)
                val hd = max(0.1f, obj.depth * 0.5f)
                val wMm = CadUnits.toMm(obj.width * abs(obj.scaleX))
                val dMm = CadUnits.toMm(obj.depth * abs(obj.scaleZ))
                val wBadges = obj.sketchConstraints.filter { it.edgeA % 2 == 0 || it.kind == SketchConstraintKind.EQUAL_LENGTH }.map { it.kind.shortBadge }.distinct()
                val dBadges = obj.sketchConstraints.filter { it.edgeA % 2 == 1 || it.kind == SketchConstraintKind.EQUAL_LENGTH }.map { it.kind.shortBadge }.distinct()

                val wPrefix = if (wBadges.isNotEmpty()) "${wBadges.joinToString("")}·" else ""
                val dPrefix = if (dBadges.isNotEmpty()) "${dBadges.joinToString("")}·" else ""

                pills.add(
                    LiveDimensionPill(
                        id = "${obj.objId}_edge_0",
                        objectId = obj.objId,
                        edgeIndex = 0,
                        kind = LiveDimensionKind.LENGTH_MM,
                        anchor3D = localToWorld(0f, -hd),
                        value = wMm,
                        label = "$wPrefix${formatMmCompact(wMm)}",
                        isConstrained = wBadges.isNotEmpty(),
                        constraintBadges = wBadges,
                    ),
                )
                pills.add(
                    LiveDimensionPill(
                        id = "${obj.objId}_edge_1",
                        objectId = obj.objId,
                        edgeIndex = 1,
                        kind = LiveDimensionKind.LENGTH_MM,
                        anchor3D = localToWorld(hw, 0f),
                        value = dMm,
                        label = "$dPrefix${formatMmCompact(dMm)}",
                        isConstrained = dBadges.isNotEmpty(),
                        constraintBadges = dBadges,
                    ),
                )
                return pills
            }

            CadKind.SKETCH_CIRCLE -> {
                val rUnits = max(0.05f, obj.radius * max(abs(obj.scaleX), abs(obj.scaleZ)))
                val diaMm = CadUnits.toMm(rUnits * 2f)
                val badges = obj.sketchConstraints.map { it.kind.shortBadge }.distinct()
                val prefix = if (badges.isNotEmpty()) "${badges.joinToString("")}·" else ""
                pills.add(
                    LiveDimensionPill(
                        id = "${obj.objId}_dia",
                        objectId = obj.objId,
                        edgeIndex = 0,
                        kind = LiveDimensionKind.DIAMETER_MM,
                        anchor3D = localToWorld(rUnits * 0.65f, -rUnits * 0.65f),
                        value = diaMm,
                        label = "${prefix}Ø${formatMmCompact(diaMm)}",
                        isConstrained = badges.isNotEmpty(),
                        constraintBadges = badges,
                    ),
                )
                return pills
            }

            else -> {
                val loop2D = extractLocalPoints2D(obj)
                if (loop2D.size < 3) return emptyList()
                val loop3D = mesh?.sketchLoops?.firstOrNull()?.takeIf { it.size == loop2D.size }
                    ?: loop2D.map { localToWorld(it.u, it.v) }

                val n = loop2D.size
                val segBudget = if (n <= 4) n else max(2, maxPills - 2)
                val step = max(1, (n + segBudget - 1) / segBudget)
                var i = 0
                while (i < n && pills.size < segBudget) {
                    val a = loop3D[i]
                    val b = loop3D[(i + 1) % n]
                    val lenMm = CadUnits.toMm((b - a).length())
                    if (lenMm >= 0.4f) {
                        val badges = obj.sketchConstraints
                            .filter { it.edgeA == i || it.edgeB == i }
                            .map { it.kind.shortBadge }
                            .distinct()
                        val prefix = if (badges.isNotEmpty()) "${badges.joinToString("")}·" else ""
                        pills.add(
                            LiveDimensionPill(
                                id = "${obj.objId}_edge_$i",
                                objectId = obj.objId,
                                edgeIndex = i,
                                kind = LiveDimensionKind.LENGTH_MM,
                                anchor3D = (a + b) * 0.5f,
                                value = lenMm,
                                label = "$prefix${formatMmCompact(lenMm)}",
                                isConstrained = badges.isNotEmpty(),
                                constraintBadges = badges,
                            ),
                        )
                    }
                    i += step
                }

                // Add interior corner angle pills (in degrees) for sharpest/most meaningful corners
                if (n in 3..12 && pills.size < maxPills) {
                    val angleCandidates = ArrayList<Pair<Int, Float>>()
                    for (idx in 0 until n) {
                        val prev = loop2D[(idx - 1 + n) % n]
                        val curr = loop2D[idx]
                        val next = loop2D[(idx + 1) % n]
                        val deg = interiorAngleDeg(prev, curr, next) ?: continue
                        if (deg in 10f..170f) {
                            angleCandidates.add(idx to deg)
                        }
                    }
                    val remaining = (maxPills - pills.size).coerceAtMost(2)
                    for ((idx, deg) in angleCandidates.sortedBy { abs(it.second - 90f) }.take(remaining)) {
                        val curr = loop2D[idx]
                        val prev = loop2D[(idx - 1 + n) % n]
                        val next = loop2D[(idx + 1) % n]
                        val d1 = normalize2(prev - curr)
                        val d2 = normalize2(next - curr)
                        val bisector = normalize2(d1 + d2)
                        val offset = Vec2(curr.u + bisector.u * 0.36f, curr.v + bisector.v * 0.36f)
                        pills.add(
                            LiveDimensionPill(
                                id = "${obj.objId}_ang_$idx",
                                objectId = obj.objId,
                                edgeIndex = idx,
                                kind = LiveDimensionKind.ANGLE_DEG,
                                anchor3D = localToWorld(offset.u, offset.v),
                                value = deg,
                                label = String.format(Locale.US, "%.0f°", deg),
                                isConstrained = obj.sketchConstraints.any {
                                    it.kind == SketchConstraintKind.PERPENDICULAR && (it.edgeA == idx || it.edgeB == idx)
                                },
                            ),
                        )
                    }
                }
                return pills
            }
        }
    }

    /**
     * Extracts a clean local 2D contour from any sketch object (in decimeter CAD scene units).
     */
    fun extractLocalPoints2D(obj: CadObjectDescriptor): List<Vec2> {
        return when (obj.kind) {
            CadKind.SKETCH_RECT -> {
                val hw = max(0.1f, obj.width * 0.5f)
                val hd = max(0.1f, obj.depth * 0.5f)
                listOf(Vec2(-hw, -hd), Vec2(hw, -hd), Vec2(hw, hd), Vec2(-hw, hd))
            }
            CadKind.SKETCH_CIRCLE -> {
                val r = max(0.05f, obj.radius)
                (0 until 32).map { i ->
                    val a = (i / 32f) * (2f * PI.toFloat())
                    Vec2(cos(a) * r, sin(a) * r)
                }
            }
            else -> {
                val raw = obj.sketchPoints
                val pts = ArrayList<Vec2>(raw.size / 2)
                var i = 0
                while (i + 1 < raw.size) {
                    pts.add(Vec2(raw[i], raw[i + 1]))
                    i += 2
                }
                SketchCurveEngine.deduplicateSequential(pts, 1e-4f)
            }
        }
    }

    /**
     * Offsets a closed 2D polygon outward (`offsetUnits > 0`) or inward (`offsetUnits < 0`)
     * using miter-limited parallel edge displacement for clean 3D printing walls & CNC clearances.
     *
     * Returns `null` if the resulting offset collapses below [MIN_PRINTABLE_SPAN_MM].
     */
    fun offsetContour2D(
        pointsInput: List<Vec2>,
        offsetUnits: Float,
    ): List<Vec2>? {
        val cleaned = PolyBool2D.ensureCcw(SketchCurveEngine.deduplicateSequential(pointsInput, 1e-4f))
        if (cleaned.size < 3) return null
        if (abs(offsetUnits) < 1e-4f) return cleaned

        val n = cleaned.size
        val result = ArrayList<Vec2>(n + 4)
        for (i in 0 until n) {
            val prev = cleaned[(i - 1 + n) % n]
            val curr = cleaned[i]
            val next = cleaned[(i + 1) % n]

            val e1 = normalize2(curr - prev)
            val e2 = normalize2(next - curr)
            // For CCW winding, outward unit normal of edge (dx, dy) is (dy, -dx)
            val n1 = Vec2(e1.v, -e1.u)
            val n2 = Vec2(e2.v, -e2.u)

            val bis = Vec2(n1.u + n2.u, n1.v + n2.v)
            val bisLen = bis.length()
            if (bisLen < 1e-4f) {
                result.add(curr + n2 * offsetUnits)
                continue
            }
            val unitBis = Vec2(bis.u / bisLen, bis.v / bisLen)
            val denom = (unitBis.u * n1.u + unitBis.v * n1.v).coerceAtLeast(1e-4f)
            val rawMiterLen = offsetUnits / denom
            val maxMiter = abs(offsetUnits) * MAX_MITER_RATIO

            if (abs(rawMiterLen) > maxMiter) {
                // Bevel extreme acute corners so CNC toolpaths & 3D print walls never spike
                result.add(curr + n1 * offsetUnits)
                result.add(curr + n2 * offsetUnits)
            } else {
                result.add(curr + unitBis * rawMiterLen)
            }
        }

        val finalPoly = SketchCurveEngine.deduplicateSequential(result, 1e-4f)
        if (finalPoly.size < 3) return null

        val minSpanUnits = CadUnits.fromMm(MIN_PRINTABLE_SPAN_MM)
        val minU = finalPoly.minOf { it.u }
        val maxU = finalPoly.maxOf { it.u }
        val minV = finalPoly.minOf { it.v }
        val maxV = finalPoly.maxOf { it.v }
        if ((maxU - minU) < minSpanUnits || (maxV - minV) < minSpanUnits) return null
        // Guard against complete inversion on overly aggressive inward offsets
        if (offsetUnits < 0f && EarcutTriangulator.signedArea(finalPoly) <= 1e-4f) return null

        return finalPoly
    }

    /**
     * Produces a new offset sketch descriptor ready to commit (supports Rect, Circle, and Polygons).
     */
    fun createOffsetSketch(
        source: CadObjectDescriptor,
        offsetMm: Float,
        newId: String,
    ): CadObjectDescriptor? {
        val offsetUnits = CadUnits.fromMm(offsetMm)
        val suffix = if (offsetMm >= 0f) "+${formatNumCompact(offsetMm)}mm" else "${formatNumCompact(offsetMm)}mm"

        return when (source.kind) {
            CadKind.SKETCH_RECT -> {
                val nextW = source.width + offsetUnits * 2f
                val nextD = source.depth + offsetUnits * 2f
                val minU = CadUnits.fromMm(MIN_PRINTABLE_SPAN_MM)
                if (nextW < minU || nextD < minU) return null
                source.copy(
                    objId = newId,
                    name = "${source.name} Off $suffix".take(64),
                    width = nextW,
                    depth = nextD,
                    sketchConstraints = emptyList(),
                )
            }
            CadKind.SKETCH_CIRCLE -> {
                val nextR = source.radius + offsetUnits
                val minR = CadUnits.fromMm(MIN_PRINTABLE_SPAN_MM * 0.5f)
                if (nextR < minR) return null
                source.copy(
                    objId = newId,
                    name = "${source.name} Off $suffix".take(64),
                    radius = nextR,
                    sketchConstraints = listOf(
                        SketchConstraint(
                            id = "sc_off_${System.currentTimeMillis()}",
                            kind = SketchConstraintKind.FIXED_RADIUS,
                            edgeA = 0,
                            targetMm = CadUnits.toMm(nextR),
                        ),
                    ),
                )
            }
            CadKind.SKETCH_TEXT -> null
            else -> {
                val pts = extractLocalPoints2D(source)
                val offsetPts = offsetContour2D(pts, offsetUnits) ?: return null
                source.copy(
                    objId = newId,
                    name = "${source.name} Off $suffix".take(64),
                    kind = CadKind.SKETCH_POLYLINE,
                    sketchPoints = offsetPts.flatMap { listOf(it.u, it.v) },
                    sketchConstraints = emptyList(),
                )
            }
        }
    }

    /**
     * Rounds every eligible corner of a closed 2D polygon with a tangent circular fillet arc.
     * Automatically clamps each corner radius to `0.44 * min(adjEdgeA, adjEdgeB)` to avoid self-intersection.
     */
    fun filletPolygon2D(
        pointsInput: List<Vec2>,
        radiusUnits: Float,
        arcSegments: Int = 5,
    ): List<Vec2>? {
        val poly = PolyBool2D.ensureCcw(SketchCurveEngine.deduplicateSequential(pointsInput, 1e-4f))
        if (poly.size < 3 || radiusUnits <= 1e-4f) return null
        val n = poly.size
        val segs = arcSegments.coerceIn(3, 12)
        val out = ArrayList<Vec2>(n * (segs + 1))

        for (i in 0 until n) {
            val prev = poly[(i - 1 + n) % n]
            val curr = poly[i]
            val next = poly[(i + 1) % n]
            val vIn = prev - curr
            val vOut = next - curr
            val lenIn = vIn.length()
            val lenOut = vOut.length()
            if (lenIn < 1e-4f || lenOut < 1e-4f) {
                out.add(curr)
                continue
            }
            val uIn = Vec2(vIn.u / lenIn, vIn.v / lenIn)
            val uOut = Vec2(vOut.u / lenOut, vOut.v / lenOut)
            val cosTheta = (uIn.u * uOut.u + uIn.v * uOut.v).coerceIn(-0.9995f, 0.9995f)
            val theta = acos(cosTheta)
            if (theta < 0.12f || theta > PI.toFloat() - 0.12f) {
                out.add(curr)
                continue
            }
            val halfAngle = theta * 0.5f
            val tanHalf = kotlin.math.tan(halfAngle).coerceAtLeast(1e-3f)
            val maxTangent = min(lenIn, lenOut) * 0.44f
            val tangentDist = min(radiusUnits / tanHalf, maxTangent)
            val effectiveR = tangentDist * tanHalf
            if (effectiveR < 0.01f) {
                out.add(curr)
                continue
            }

            val pStart = curr + uIn * tangentDist
            val pEnd = curr + uOut * tangentDist
            val bisector = normalize2(uIn + uOut)
            val centerDist = effectiveR / sin(halfAngle).coerceAtLeast(1e-3f)
            val center = curr + bisector * centerDist

            val aStart = atan2(pStart.v - center.v, pStart.u - center.u)
            val aEnd = atan2(pEnd.v - center.v, pEnd.u - center.u)
            var delta = aEnd - aStart
            while (delta > PI.toFloat()) delta -= (2f * PI.toFloat())
            while (delta < -PI.toFloat()) delta += (2f * PI.toFloat())

            for (s in 0..segs) {
                val t = s.toFloat() / segs.toFloat()
                val ang = aStart + delta * t
                out.add(Vec2(center.u + cos(ang) * effectiveR, center.v + sin(ang) * effectiveR))
            }
        }
        return SketchCurveEngine.deduplicateSequential(out, 1e-4f).takeIf { it.size >= 3 }
    }

    /**
     * Applies a direct live dimension edit (`mm`, `Ø`, `R`, or `°`) from a floating viewport pill.
     */
    fun applyLiveDimensionEdit(
        obj: CadObjectDescriptor,
        edgeIndex: Int,
        kind: LiveDimensionKind,
        value: Float,
        lockConstraint: Boolean = true,
    ): CadObjectDescriptor {
        if (!obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT) return obj

        return when (obj.kind) {
            CadKind.SKETCH_RECT -> {
                if (kind == LiveDimensionKind.ANGLE_DEG) return obj
                val clampedMm = value.coerceIn(MIN_PRINTABLE_SPAN_MM, 400f)
                val units = CadUnits.fromMm(clampedMm)
                val scale = if (edgeIndex % 2 == 0) abs(obj.scaleX).coerceAtLeast(0.05f) else abs(obj.scaleZ).coerceAtLeast(0.05f)
                val localUnits = (units / scale).coerceIn(0.06f, 40f)
                val updated = if (edgeIndex % 2 == 0) obj.copy(width = localUnits) else obj.copy(depth = localUnits)
                if (!lockConstraint) return updated
                val filtered = updated.sketchConstraints.filterNot {
                    it.kind == SketchConstraintKind.FIXED_LENGTH && it.edgeA % 2 == edgeIndex % 2
                }
                val c = SketchConstraint(
                    id = "sc_dim_${System.currentTimeMillis()}",
                    kind = SketchConstraintKind.FIXED_LENGTH,
                    edgeA = edgeIndex % 2,
                    targetMm = clampedMm,
                )
                updated.copy(sketchConstraints = filtered + c)
            }

            CadKind.SKETCH_CIRCLE -> {
                val diaMm = when (kind) {
                    LiveDimensionKind.DIAMETER_MM -> value
                    else -> value * 2f
                }.coerceIn(MIN_PRINTABLE_SPAN_MM, 500f)
                val rMm = diaMm * 0.5f
                val scale = max(abs(obj.scaleX), abs(obj.scaleZ)).coerceAtLeast(0.05f)
                val localR = (CadUnits.fromMm(rMm) / scale).coerceIn(0.03f, 30f)
                val updated = obj.copy(radius = localR)
                if (!lockConstraint) return updated
                val filtered = updated.sketchConstraints.filterNot { it.kind == SketchConstraintKind.FIXED_RADIUS }
                val c = SketchConstraint(
                    id = "sc_rad_${System.currentTimeMillis()}",
                    kind = SketchConstraintKind.FIXED_RADIUS,
                    edgeA = 0,
                    targetMm = rMm,
                )
                updated.copy(sketchConstraints = filtered + c)
            }

            else -> {
                when (kind) {
                    LiveDimensionKind.ANGLE_DEG -> applyCornerAngleEdit(obj, edgeIndex, value)
                    else -> {
                        val clampedMm = value.coerceIn(MIN_PRINTABLE_SPAN_MM, 400f)
                        val pts = extractLocalPoints2D(obj).toMutableList()
                        val n = pts.size
                        if (n < 3) return obj
                        val eA = ((edgeIndex % n) + n) % n
                        val eB = (eA + 1) % n
                        val targetU = CadUnits.fromMm(clampedMm)
                        val dir = normalize2(pts[eB] - pts[eA])
                        val mid = Vec2((pts[eA].u + pts[eB].u) * 0.5f, (pts[eA].v + pts[eB].v) * 0.5f)
                        pts[eA] = Vec2(mid.u - dir.u * targetU * 0.5f, mid.v - dir.v * targetU * 0.5f)
                        pts[eB] = Vec2(mid.u + dir.u * targetU * 0.5f, mid.v + dir.v * targetU * 0.5f)
                        val base = obj.copy(sketchPoints = pts.flatMap { listOf(it.u, it.v) })
                        if (!lockConstraint) return base
                        val filtered = base.sketchConstraints.filterNot {
                            it.kind == SketchConstraintKind.FIXED_LENGTH && it.edgeA == eA
                        }
                        val c = SketchConstraint(
                            id = "sc_len_${System.currentTimeMillis()}",
                            kind = SketchConstraintKind.FIXED_LENGTH,
                            edgeA = eA,
                            targetMm = clampedMm,
                        )
                        SketchConstraintSolver.solve(base.copy(sketchConstraints = filtered + c))
                    }
                }
            }
        }
    }

    /**
     * Rotates the outgoing segment of corner [cornerIndex] so the interior angle equals [targetDeg].
     */
    fun applyCornerAngleEdit(
        obj: CadObjectDescriptor,
        cornerIndex: Int,
        targetDeg: Float,
    ): CadObjectDescriptor {
        val pts = extractLocalPoints2D(obj).toMutableList()
        val n = pts.size
        if (n < 3) return obj
        val clampedDeg = targetDeg.coerceIn(5f, 175f)
        val idx = ((cornerIndex % n) + n) % n
        val prev = pts[(idx - 1 + n) % n]
        val curr = pts[idx]
        val next = pts[(idx + 1) % n]

        val vIn = prev - curr
        val vOut = next - curr
        val outLen = vOut.length()
        if (vIn.length() < 1e-4f || outLen < 1e-4f) return obj

        val inAng = atan2(vIn.v, vIn.u)
        val curOutAng = atan2(vOut.v, vOut.u)
        var signedDelta = curOutAng - inAng
        while (signedDelta > PI.toFloat()) signedDelta -= (2f * PI.toFloat())
        while (signedDelta < -PI.toFloat()) signedDelta += (2f * PI.toFloat())
        val sign = if (signedDelta >= 0f) 1f else -1f
        val newOutAng = inAng + sign * (clampedDeg * (PI.toFloat() / 180f))
        pts[(idx + 1) % n] = Vec2(curr.u + cos(newOutAng) * outLen, curr.v + sin(newOutAng) * outLen)

        return obj.copy(sketchPoints = pts.flatMap { listOf(it.u, it.v) })
    }

    /**
     * Automatically detects nearly horizontal or vertical segments (within [toleranceDeg])
     * and applies locked H/V constraints for crisp CNC/mechanical profiles.
     */
    fun autoConstrainHV(
        obj: CadObjectDescriptor,
        toleranceDeg: Float = 8f,
    ): Pair<CadObjectDescriptor, Int> {
        if (!obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT || obj.kind == CadKind.SKETCH_CIRCLE) {
            return obj to 0
        }
        if (obj.kind == CadKind.SKETCH_RECT) {
            val hasH = obj.sketchConstraints.any { it.kind == SketchConstraintKind.HORIZONTAL }
            val hasV = obj.sketchConstraints.any { it.kind == SketchConstraintKind.VERTICAL }
            val additions = mutableListOf<SketchConstraint>()
            if (!hasH) additions.add(SketchConstraint("sc_ah_${System.currentTimeMillis()}", SketchConstraintKind.HORIZONTAL, edgeA = 0))
            if (!hasV) additions.add(SketchConstraint("sc_av_${System.currentTimeMillis()}", SketchConstraintKind.VERTICAL, edgeA = 1))
            if (additions.isEmpty()) return obj to 0
            return obj.copy(sketchConstraints = obj.sketchConstraints + additions) to additions.size
        }

        val pts = extractLocalPoints2D(obj)
        val n = pts.size
        if (n < 3) return obj to 0
        val existingKeys = obj.sketchConstraints.map { it.kind to it.edgeA }.toMutableSet()
        val added = mutableListOf<SketchConstraint>()

        for (i in 0 until n) {
            val a = pts[i]
            val b = pts[(i + 1) % n]
            val du = abs(b.u - a.u)
            val dv = abs(b.v - a.v)
            if (du + dv < 1e-4f) continue
            val angleDeg = atan2(dv, du) * (180f / PI.toFloat())
            when {
                angleDeg <= toleranceDeg && (SketchConstraintKind.HORIZONTAL to i) !in existingKeys -> {
                    added.add(SketchConstraint("sc_h_${i}_${System.currentTimeMillis()}", SketchConstraintKind.HORIZONTAL, edgeA = i))
                    existingKeys.add(SketchConstraintKind.HORIZONTAL to i)
                }
                (90f - angleDeg) <= toleranceDeg && (SketchConstraintKind.VERTICAL to i) !in existingKeys -> {
                    added.add(SketchConstraint("sc_v_${i}_${System.currentTimeMillis()}", SketchConstraintKind.VERTICAL, edgeA = i))
                    existingKeys.add(SketchConstraintKind.VERTICAL to i)
                }
            }
        }
        if (added.isEmpty()) return obj to 0
        val solved = SketchConstraintSolver.solve(obj.copy(sketchConstraints = obj.sketchConstraints + added))
        return solved to added.size
    }

    /**
     * Cleans and closes a 2D sketch contour to ensure watertight CCW manifold readiness for extrusion/CNC.
     */
    fun cleanupClosedContour(obj: CadObjectDescriptor): CadObjectDescriptor {
        if (!obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_RECT || obj.kind == CadKind.SKETCH_CIRCLE || obj.kind == CadKind.SKETCH_TEXT) {
            return obj
        }
        val pts = extractLocalPoints2D(obj)
        if (pts.size < 3) return obj
        val ccw = PolyBool2D.ensureCcw(SketchCurveEngine.deduplicateSequential(pts, 0.005f))
        if (ccw.size < 3) return obj
        return obj.copy(
            sketchPoints = ccw.flatMap { listOf(it.u, it.v) },
        )
    }

    fun inspectConstraintStatus(obj: CadObjectDescriptor): SketchConstraintStatus {
        val totalEdges = when (obj.kind) {
            CadKind.SKETCH_RECT -> 2
            CadKind.SKETCH_CIRCLE -> 1
            CadKind.SKETCH_TEXT -> 0
            else -> extractLocalPoints2D(obj).size
        }
        val lockedEdges = obj.sketchConstraints
            .flatMap { listOfNotNull(it.edgeA.takeIf { e -> e >= 0 }, it.edgeB.takeIf { e -> e >= 0 }) }
            .distinct()
            .size
        val isReady = obj.kind == CadKind.SKETCH_RECT ||
            obj.kind == CadKind.SKETCH_CIRCLE ||
            (obj.kind.isSketchKind && extractLocalPoints2D(obj).size >= 3)
        val summary = when {
            totalEdges == 0 -> "INFO"
            lockedEdges >= totalEdges -> "DEFINED"
            obj.sketchConstraints.isEmpty() -> "FREE"
            else -> "$lockedEdges/$totalEdges"
        }
        return SketchConstraintStatus(
            totalConstraints = obj.sketchConstraints.size,
            lockedEdges = lockedEdges.coerceAtMost(totalEdges),
            totalEdges = totalEdges,
            isClosedManifoldReady = isReady,
            summaryLabel = summary,
        )
    }

    /**
     * Light screen-space vertical repulsion so floating viewport dimension pills never overlap
     * on compact 360dp phone screens.
     */
    fun resolvePillOverlap(
        anchors: List<Pair<String, Pair<Float, Float>>>,
        minSepY: Float = 96f,
        minSepX: Float = 156f,
    ): Map<String, Pair<Float, Float>> {
        if (anchors.isEmpty()) return emptyMap()
        val placed = anchors.map { it.first to (it.second.first to it.second.second) }.toMutableList()
        repeat(4) {
            for (i in 0 until placed.size) {
                for (j in i + 1 until placed.size) {
                    val (idA, posA) = placed[i]
                    val (idB, posB) = placed[j]
                    val dx = abs(posA.first - posB.first)
                    val dy = posB.second - posA.second
                    if (dx < minSepX && abs(dy) < minSepY) {
                        val push = (minSepY - abs(dy)) * 0.52f
                        val sign = if (dy >= 0f) 1f else -1f
                        placed[i] = idA to (posA.first to posA.second - sign * push)
                        placed[j] = idB to (posB.first to posB.second + sign * push)
                    }
                }
            }
        }
        return placed.toMap()
    }

    fun interiorAngleDeg(prev: Vec2, curr: Vec2, next: Vec2): Float? {
        val v1 = prev - curr
        val v2 = next - curr
        val l1 = v1.length()
        val l2 = v2.length()
        if (l1 < 1e-4f || l2 < 1e-4f) return null
        val dot = ((v1.u * v2.u + v1.v * v2.v) / (l1 * l2)).coerceIn(-1f, 1f)
        return acos(dot) * (180f / PI.toFloat())
    }

    private fun normalize2(v: Vec2): Vec2 {
        val l = hypot(v.u, v.v)
        return if (l > 1e-5f) Vec2(v.u / l, v.v / l) else Vec2(1f, 0f)
    }

    fun formatMmCompact(mm: Float): String =
        if (abs(mm - kotlin.math.round(mm)) < 0.05f) {
            String.format(Locale.US, "%.0f mm", mm)
        } else {
            String.format(Locale.US, "%.1f mm", mm)
        }

    private fun formatNumCompact(v: Float): String =
        if (abs(v - kotlin.math.round(v)) < 0.05f) {
            String.format(Locale.US, "%.0f", v)
        } else {
            String.format(Locale.US, "%.1f", v)
        }
}
