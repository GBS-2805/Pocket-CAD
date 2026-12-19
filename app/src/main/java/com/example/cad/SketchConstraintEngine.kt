package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchConstraint
import com.example.data.SketchConstraintKind
import com.example.data.SketchPlane
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Canonical millimeter-first conversion and formatting helpers.
 * Internal scene coordinates remain in decimeters-scaled CAD units (1 scene unit = 10 mm)
 * so all existing kernel math, tolerances, and STL/OBJ benchmarks preserve exact parity.
 */
object CadUnits {
    const val UNITS_TO_MM = CadKernelMath.UNITS_TO_MM
    const val MM_TO_UNITS = CadKernelMath.MM_TO_UNITS

    fun toMm(sceneUnits: Float): Float = sceneUnits * UNITS_TO_MM

    fun fromMm(mm: Float): Float = mm * MM_TO_UNITS

    fun formatMm(sceneUnits: Float, decimals: Int = 1): String =
        String.format(Locale.US, "%.${decimals.coerceIn(0, 3)}f mm", toMm(sceneUnits))

    fun parseMmInput(raw: String): Float? {
        val trimmed = raw.trim().lowercase(Locale.US)
        if (trimmed.isEmpty()) return null
        return when {
            trimmed.endsWith("cm") -> trimmed.removeSuffix("cm").trim().toFloatOrNull()?.times(10f)
            trimmed.endsWith("mm") -> trimmed.removeSuffix("mm").trim().toFloatOrNull()
            trimmed.endsWith("m") -> trimmed.removeSuffix("m").trim().toFloatOrNull()?.times(1000f)
            else -> trimmed.toFloatOrNull()
        }?.takeIf { it.isFinite() }
    }
}

data class SketchSegmentDimension(
    val edgeIndex: Int,
    val midpoint3D: Vec3,
    val lengthMm: Float,
    val constraintBadges: List<String>,
)

/**
 * Iterative 2D geometric constraint solver supporting Horizontal, Vertical, Equal Length,
 * Perpendicular, Concentric, Tangent, Fixed Length, and Fixed Radius constraints on
 * Formia 2D sketch profiles.
 */
object SketchConstraintSolver {

    fun solve(
        obj: CadObjectDescriptor,
        iterations: Int = 24,
    ): CadObjectDescriptor {
        if (!obj.kind.isSketchKind || obj.sketchConstraints.isEmpty()) return obj

        when (obj.kind) {
            CadKind.SKETCH_RECT -> {
                var w = obj.width.coerceAtLeast(0.2f)
                var d = obj.depth.coerceAtLeast(0.2f)
                for (c in obj.sketchConstraints) {
                    when (c.kind) {
                        SketchConstraintKind.FIXED_LENGTH -> {
                            val targetU = CadUnits.fromMm(c.targetMm).coerceIn(0.2f, 40f)
                            if (targetU > 0.05f) {
                                if (c.edgeA % 2 == 0) w = targetU else d = targetU
                            }
                        }
                        SketchConstraintKind.EQUAL_LENGTH -> {
                            val avg = (w + d) * 0.5f
                            w = avg
                            d = avg
                        }
                        else -> Unit
                    }
                }
                return obj.copy(width = w, depth = d)
            }

            CadKind.SKETCH_CIRCLE -> {
                var r = obj.radius.coerceAtLeast(0.15f)
                for (c in obj.sketchConstraints) {
                    if (c.kind == SketchConstraintKind.FIXED_RADIUS && c.targetMm > 0.1f) {
                        r = CadUnits.fromMm(c.targetMm).coerceIn(0.15f, 30f)
                    }
                }
                return obj.copy(radius = r)
            }

            CadKind.SKETCH_TEXT -> return obj
            else -> Unit
        }

        val raw = obj.sketchPoints
        if (raw.size < 6) return obj
        val pts = ArrayList<Vec2>(raw.size / 2)
        var idx = 0
        while (idx + 1 < raw.size) {
            pts.add(Vec2(raw[idx], raw[idx + 1]))
            idx += 2
        }
        val n = pts.size
        if (n < 3) return obj

        val working = pts.toMutableList()
        val steps = iterations.coerceIn(4, 64)

        repeat(steps) {
            for (c in obj.sketchConstraints) {
                // Cross-sketch constraints referencing another object are solved in SketchGeometricConstraints
                if (!c.partnerObjId.isNullOrBlank()) continue
                val eA = ((c.edgeA % n) + n) % n
                val eA2 = (eA + 1) % n
                val a0 = working[eA]
                val a1 = working[eA2]

                when (c.kind) {
                    SketchConstraintKind.HORIZONTAL -> {
                        val vMid = (a0.v + a1.v) * 0.5f
                        working[eA] = Vec2(a0.u, vMid)
                        working[eA2] = Vec2(a1.u, vMid)
                    }

                    SketchConstraintKind.VERTICAL -> {
                        val uMid = (a0.u + a1.u) * 0.5f
                        working[eA] = Vec2(uMid, a0.v)
                        working[eA2] = Vec2(uMid, a1.v)
                    }

                    SketchConstraintKind.PARALLEL -> {
                        val rawB = if (c.edgeB >= 0) c.edgeB else (eA + 2) % n
                        val eB = ((rawB % n) + n) % n
                        val eB2 = (eB + 1) % n
                        if (eB != eA) {
                            val dirB = working[eB2] - working[eB]
                            val lenB = dirB.length()
                            val dirA = working[eA2] - working[eA]
                            val lenA = dirA.length()
                            if (lenA > 1e-4f && lenB > 1e-4f) {
                                val ub = Vec2(dirB.u / lenB, dirB.v / lenB)
                                val dot = (dirA.u * ub.u + dirA.v * ub.v)
                                val sign = if (dot >= 0f) 1f else -1f
                                val targetDir = Vec2(ub.u * sign, ub.v * sign)
                                val half = lenA * 0.5f
                                val midA = Vec2((working[eA].u + working[eA2].u) * 0.5f, (working[eA].v + working[eA2].v) * 0.5f)
                                working[eA] = lerpVec2(working[eA], Vec2(midA.u - targetDir.u * half, midA.v - targetDir.v * half), 0.55f)
                                working[eA2] = lerpVec2(working[eA2], Vec2(midA.u + targetDir.u * half, midA.v + targetDir.v * half), 0.55f)
                            }
                        }
                    }

                    SketchConstraintKind.FIXED_LENGTH -> {
                        val targetU = CadUnits.fromMm(c.targetMm).coerceIn(0.1f, 40f)
                        if (targetU > 0.05f) {
                            projectEdgeLength(working, eA, eA2, targetU)
                        }
                    }

                    SketchConstraintKind.EQUAL_LENGTH -> {
                        val rawB = if (c.edgeB >= 0) c.edgeB else (eA + 1) % n
                        val eB = ((rawB % n) + n) % n
                        val eB2 = (eB + 1) % n
                        if (eB != eA) {
                            val lenA = working[eA].distTo(working[eA2])
                            val lenB = working[eB].distTo(working[eB2])
                            val avg = ((lenA + lenB) * 0.5f).coerceAtLeast(0.1f)
                            projectEdgeLength(working, eA, eA2, avg)
                            projectEdgeLength(working, eB, eB2, avg)
                        }
                    }

                    SketchConstraintKind.PERPENDICULAR -> {
                        val rawB = if (c.edgeB >= 0) c.edgeB else (eA + 1) % n
                        val eB = ((rawB % n) + n) % n
                        val eB2 = (eB + 1) % n
                        val dirA = working[eA2] - working[eA]
                        val lenA = dirA.length()
                        val dirB = working[eB2] - working[eB]
                        val lenB = dirB.length()
                        if (lenA > 1e-4f && lenB > 1e-4f) {
                            val ua = Vec2(dirA.u / lenA, dirA.v / lenA)
                            val perp1 = Vec2(-ua.v, ua.u)
                            val perp2 = Vec2(ua.v, -ua.u)
                            val ub = Vec2(dirB.u / lenB, dirB.v / lenB)
                            val chosen = if ((ub.u * perp1.u + ub.v * perp1.v) >= (ub.u * perp2.u + ub.v * perp2.v)) {
                                perp1
                            } else {
                                perp2
                            }
                            val half = lenB * 0.5f
                            val midB = Vec2((working[eB].u + working[eB2].u) * 0.5f, (working[eB].v + working[eB2].v) * 0.5f)
                            val nextStart = Vec2(midB.u - chosen.u * half, midB.v - chosen.v * half)
                            val nextEnd = Vec2(midB.u + chosen.u * half, midB.v + chosen.v * half)
                            // Blend smoothly when a corner vertex is shared so both edges stabilize
                            working[eB] = lerpVec2(working[eB], nextStart, 0.55f)
                            working[eB2] = lerpVec2(working[eB2], nextEnd, 0.55f)
                        }
                    }

                    SketchConstraintKind.CONCENTRIC -> {
                        var sumU = 0f
                        var sumV = 0f
                        for (p in working) {
                            sumU += p.u
                            sumV += p.v
                        }
                        val cu = sumU / n.toFloat()
                        val cv = sumV / n.toFloat()
                        for (k in working.indices) {
                            working[k] = Vec2(working[k].u - cu, working[k].v - cv)
                        }
                    }

                    SketchConstraintKind.TANGENT -> {
                        val rawB = if (c.edgeB >= 0) c.edgeB else (eA + 1) % n
                        val eB = ((rawB % n) + n) % n
                        val eB2 = (eB + 1) % n
                        val dirA = working[eA2] - working[eA]
                        val lenA = dirA.length()
                        val dirB = working[eB2] - working[eB]
                        val lenB = dirB.length()
                        if (lenA > 1e-4f && lenB > 1e-4f) {
                            val ua = Vec2(dirA.u / lenA, dirA.v / lenA)
                            val dot = (dirB.u * ua.u + dirB.v * ua.v)
                            val sign = if (dot >= 0f) 1f else -1f
                            val targetDir = Vec2(ua.u * sign, ua.v * sign)
                            val half = lenB * 0.5f
                            val midB = Vec2((working[eB].u + working[eB2].u) * 0.5f, (working[eB].v + working[eB2].v) * 0.5f)
                            working[eB] = lerpVec2(working[eB], Vec2(midB.u - targetDir.u * half, midB.v - targetDir.v * half), 0.5f)
                            working[eB2] = lerpVec2(working[eB2], Vec2(midB.u + targetDir.u * half, midB.v + targetDir.v * half), 0.5f)
                        }
                    }

                    SketchConstraintKind.FIXED_RADIUS -> {
                        val targetR = CadUnits.fromMm(c.targetMm).coerceIn(0.15f, 30f)
                        if (targetR > 0.05f) {
                            var cu = 0f
                            var cv = 0f
                            for (p in working) {
                                cu += p.u
                                cv += p.v
                            }
                            cu /= n
                            cv /= n
                            for (k in working.indices) {
                                val du = working[k].u - cu
                                val dv = working[k].v - cv
                                val curR = sqrt(du * du + dv * dv).coerceAtLeast(1e-4f)
                                val scale = 1f + (targetR / curR - 1f) * 0.5f
                                working[k] = Vec2(cu + du * scale, cv + dv * scale)
                            }
                        }
                    }
                }
            }
        }

        val flatOut = ArrayList<Float>(working.size * 2)
        for (p in working) {
            flatOut.add(p.u)
            flatOut.add(p.v)
        }
        return obj.copy(sketchPoints = flatOut)
    }

    fun extractSegmentDimensions(
        obj: CadObjectDescriptor,
        mesh: CadMesh?,
    ): List<SketchSegmentDimension> {
        if (!obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT) return emptyList()

        val loop3D: List<Vec3> = mesh?.sketchLoops?.firstOrNull()?.takeIf { it.size >= 3 }
            ?: buildFallbackLoop3D(obj)

        if (loop3D.size < 3) return emptyList()

        if (obj.kind == CadKind.SKETCH_CIRCLE) {
            val top = loop3D.first()
            val center = loop3D.fold(Vec3.ZERO) { acc, p -> acc + p } / loop3D.size.toFloat()
            val badges = obj.sketchConstraints.map { it.kind.shortBadge }.distinct()
            return listOf(
                SketchSegmentDimension(
                    edgeIndex = 0,
                    midpoint3D = (center + top) * 0.5f,
                    lengthMm = CadUnits.toMm((top - center).length()),
                    constraintBadges = badges,
                )
            )
        }

        val result = ArrayList<SketchSegmentDimension>(min(loop3D.size, 12))
        val step = max(1, loop3D.size / 12)
        var edgeIdx = 0
        while (edgeIdx < loop3D.size) {
            val a = loop3D[edgeIdx]
            val b = loop3D[(edgeIdx + 1) % loop3D.size]
            val segLenMm = CadUnits.toMm((b - a).length())
            if (segLenMm > 0.2f) {
                val badges = obj.sketchConstraints
                    .filter { it.edgeA == edgeIdx || it.edgeB == edgeIdx }
                    .map { it.kind.shortBadge }
                    .distinct()
                result.add(
                    SketchSegmentDimension(
                        edgeIndex = edgeIdx,
                        midpoint3D = (a + b) * 0.5f,
                        lengthMm = segLenMm,
                        constraintBadges = badges,
                    )
                )
            }
            edgeIdx += step
        }
        return result
    }

    private fun buildFallbackLoop3D(obj: CadObjectDescriptor): List<Vec3> {
        val pos = Vec3(obj.posX, obj.posY, obj.posZ)
        val rot = Vec3(obj.rotX, obj.rotY, obj.rotZ)
        val scale = Vec3(obj.scaleX, obj.scaleY, obj.scaleZ)
        val frame = obj.customPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f)
        fun toW(u: Float, v: Float): Vec3 {
            val local = frame?.toWorld3D(Vec2(u, v)) ?: when (obj.sketchPlane) {
                SketchPlane.XZ -> Vec3(u, 0f, v)
                SketchPlane.XY -> Vec3(u, v, 0f)
                SketchPlane.YZ -> Vec3(0f, v, u)
            }
            return CadTransform.transformPoint(local, pos, rot, scale)
        }
        return when (obj.kind) {
            CadKind.SKETCH_RECT -> {
                val hw = max(0.2f, obj.width * 0.5f)
                val hd = max(0.2f, obj.depth * 0.5f)
                listOf(toW(-hw, -hd), toW(hw, -hd), toW(hw, hd), toW(-hw, hd))
            }
            CadKind.SKETCH_CIRCLE -> {
                val r = max(0.15f, obj.radius)
                (0 until 16).map { i ->
                    val a = (i / 16f) * (2f * Math.PI.toFloat())
                    toW(cos(a) * r, sin(a) * r)
                }
            }
            else -> {
                val pts = mutableListOf<Vec3>()
                var i = 0
                while (i + 1 < obj.sketchPoints.size) {
                    pts.add(toW(obj.sketchPoints[i], obj.sketchPoints[i + 1]))
                    i += 2
                }
                pts
            }
        }
    }

    private fun projectEdgeLength(
        pts: MutableList<Vec2>,
        i0: Int,
        i1: Int,
        targetLen: Float,
    ) {
        val a = pts[i0]
        val b = pts[i1]
        val dx = b.u - a.u
        val dy = b.v - a.v
        val len = sqrt(dx * dx + dy * dy)
        val ux = if (len > 1e-5f) dx / len else 1f
        val uy = if (len > 1e-5f) dy / len else 0f
        val midU = (a.u + b.u) * 0.5f
        val midV = (a.v + b.v) * 0.5f
        val half = targetLen * 0.5f
        pts[i0] = Vec2(midU - ux * half, midV - uy * half)
        pts[i1] = Vec2(midU + ux * half, midV + uy * half)
    }

    private fun lerpVec2(a: Vec2, b: Vec2, t: Float): Vec2 =
        Vec2(a.u + (b.u - a.u) * t, a.v + (b.v - a.v) * t)
}
