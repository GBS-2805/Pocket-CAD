package com.example.cad

import com.example.data.SketchPlane
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class SketchCurveTool(val label: String) {
    LINE("Line"),
    CIRCLE("Circle"),
    ARC("Arc"),
    SPLINE("Spline"),
    RECT("Rect"),
}

data class Vec2(val u: Float, val v: Float) {
    operator fun plus(o: Vec2): Vec2 = Vec2(u + o.u, v + o.v)
    operator fun minus(o: Vec2): Vec2 = Vec2(u - o.u, v - o.v)
    operator fun times(s: Float): Vec2 = Vec2(u * s, v * s)
    fun length(): Float = sqrt(u * u + v * v)
    fun distTo(o: Vec2): Float = (this - o).length()
}

/**
 * Pure 2D CAD curve geometry engine for converting points between world 3D space
 * and active [SketchPlane] UV coordinates, sampling 3-point circular arcs,
 * evaluating centripetal Catmull-Rom splines, and cleaning profile loops for extrusion.
 */
object SketchCurveEngine {

    fun toPlane2D(pt: Vec3, plane: SketchPlane): Vec2 = when (plane) {
        SketchPlane.XZ -> Vec2(pt.x, pt.z)
        SketchPlane.XY -> Vec2(pt.x, pt.y)
        SketchPlane.YZ -> Vec2(pt.z, pt.y)
    }

    fun toWorld3D(uv: Vec2, plane: SketchPlane, offset: Float = 0f): Vec3 = when (plane) {
        SketchPlane.XZ -> Vec3(uv.u, offset, uv.v)
        SketchPlane.XY -> Vec3(uv.u, uv.v, offset)
        SketchPlane.YZ -> Vec3(offset, uv.v, uv.u)
    }

    /**
     * Samples a circular arc starting at [start], passing through [mid], and ending at [end].
     * Falls back cleanly to linear segments if the three points are collinear.
     */
    fun sampleThreePointArc(
        start: Vec2,
        mid: Vec2,
        end: Vec2,
        segments: Int = 16,
    ): List<Vec2> {
        val segCount = segments.coerceIn(4, 48)
        val x1 = start.u
        val y1 = start.v
        val x2 = mid.u
        val y2 = mid.v
        val x3 = end.u
        val y3 = end.v

        val d = 2f * (x1 * (y2 - y3) + x2 * (y3 - y1) + x3 * (y1 - y2))
        if (abs(d) < 1e-4f) {
            return listOf(start, mid, end)
        }

        val r1Sq = x1 * x1 + y1 * y1
        val r2Sq = x2 * x2 + y2 * y2
        val r3Sq = x3 * x3 + y3 * y3
        val cx = (r1Sq * (y2 - y3) + r2Sq * (y3 - y1) + r3Sq * (y1 - y2)) / d
        val cy = (r1Sq * (x3 - x2) + r2Sq * (x1 - x3) + r3Sq * (x2 - x1)) / d
        val radius = sqrt((x1 - cx) * (x1 - cx) + (y1 - cy) * (y1 - cy))
        if (!radius.isFinite() || radius > 120f || radius < 1e-4f) {
            return listOf(start, mid, end)
        }

        val twoPi = (2.0 * PI).toFloat()
        fun normAngle(a: Float): Float {
            var res = a % twoPi
            if (res < 0f) res += twoPi
            return res
        }

        val aStart = atan2(y1 - cy, x1 - cx)
        val ccwMid = normAngle(atan2(y2 - cy, x2 - cx) - aStart)
        val ccwEnd = normAngle(atan2(y3 - cy, x3 - cx) - aStart)

        val sweep = if (ccwMid <= ccwEnd) {
            ccwEnd
        } else {
            -(twoPi - ccwEnd)
        }

        val result = ArrayList<Vec2>(segCount + 1)
        for (i in 0..segCount) {
            val t = i.toFloat() / segCount.toFloat()
            val angle = aStart + sweep * t
            result.add(Vec2(cx + cos(angle) * radius, cy + sin(angle) * radius))
        }
        return result
    }

    fun sampleThreePointArc3D(
        start: Vec3,
        mid: Vec3,
        end: Vec3,
        plane: SketchPlane,
        segments: Int = 16,
    ): List<Vec3> = sampleThreePointArc(
        start = toPlane2D(start, plane),
        mid = toPlane2D(mid, plane),
        end = toPlane2D(end, plane),
        segments = segments,
    ).map { toWorld3D(it, plane) }

    /**
     * Evaluates a smooth Centripetal Catmull-Rom spline passing through [controlPoints].
     */
    fun sampleCatmullRomSpline(
        controlPoints: List<Vec2>,
        closed: Boolean = false,
        subdivisionsPerSegment: Int = 10,
    ): List<Vec2> {
        val clean = deduplicateSequential(controlPoints, minDist = 1e-3f)
        if (clean.size <= 2) return clean
        val subs = subdivisionsPerSegment.coerceIn(3, 24)
        val out = ArrayList<Vec2>(clean.size * subs + 1)

        if (closed) {
            val n = clean.size
            for (i in 0 until n) {
                val p0 = clean[(i - 1 + n) % n]
                val p1 = clean[i]
                val p2 = clean[(i + 1) % n]
                val p3 = clean[(i + 2) % n]
                appendCatmullSegment(p0, p1, p2, p3, subs, includeStart = (i == 0), out = out)
            }
            if (out.size > 2 && out.first().distTo(out.last()) < 1e-3f) {
                out.removeAt(out.lastIndex)
            }
            return out
        }

        val firstPhantom = clean[0] * 2f - clean[1]
        val lastPhantom = clean[clean.lastIndex] * 2f - clean[clean.lastIndex - 1]
        val extended = listOf(firstPhantom) + clean + listOf(lastPhantom)
        for (i in 1 until extended.size - 2) {
            appendCatmullSegment(
                p0 = extended[i - 1],
                p1 = extended[i],
                p2 = extended[i + 1],
                p3 = extended[i + 2],
                subdivisions = subs,
                includeStart = (i == 1),
                out = out,
            )
        }
        return deduplicateSequential(out, minDist = 1e-3f)
    }

    fun sampleCatmullRomSpline3D(
        controlPoints: List<Vec3>,
        plane: SketchPlane,
        closed: Boolean = false,
        subdivisionsPerSegment: Int = 10,
    ): List<Vec3> = sampleCatmullRomSpline(
        controlPoints = controlPoints.map { toPlane2D(it, plane) },
        closed = closed,
        subdivisionsPerSegment = subdivisionsPerSegment,
    ).map { toWorld3D(it, plane) }

    private fun appendCatmullSegment(
        p0: Vec2,
        p1: Vec2,
        p2: Vec2,
        p3: Vec2,
        subdivisions: Int,
        includeStart: Boolean,
        out: MutableList<Vec2>,
    ) {
        fun knot(tPrev: Float, a: Vec2, b: Vec2): Float {
            val d = a.distTo(b).coerceAtLeast(1e-4f)
            return tPrev + d.pow(0.5f) // Centripetal alpha = 0.5 avoids cusps & loops
        }

        val t0 = 0f
        val t1 = knot(t0, p0, p1)
        val t2 = knot(t1, p1, p2)
        val t3 = knot(t2, p2, p3)

        fun lerpPoint(a: Vec2, b: Vec2, ta: Float, tb: Float, t: Float): Vec2 {
            val denom = (tb - ta).coerceAtLeast(1e-5f)
            val w = ((t - ta) / denom).coerceIn(0f, 1f)
            return Vec2(a.u + (b.u - a.u) * w, a.v + (b.v - a.v) * w)
        }

        val startIdx = if (includeStart) 0 else 1
        for (step in startIdx..subdivisions) {
            val t = t1 + (t2 - t1) * (step.toFloat() / subdivisions.toFloat())
            val a1 = lerpPoint(p0, p1, t0, t1, t)
            val a2 = lerpPoint(p1, p2, t1, t2, t)
            val a3 = lerpPoint(p2, p3, t2, t3, t)
            val b1 = lerpPoint(a1, a2, t0, t2, t)
            val b2 = lerpPoint(a2, a3, t1, t3, t)
            val c = lerpPoint(b1, b2, t1, t2, t)
            out.add(c)
        }
    }

    fun deduplicateSequential(pts: List<Vec2>, minDist: Float = 0.015f): List<Vec2> {
        if (pts.isEmpty()) return emptyList()
        val out = ArrayList<Vec2>(pts.size)
        for (p in pts) {
            if (out.isEmpty() || out.last().distTo(p) >= minDist) {
                out.add(p)
            }
        }
        if (out.size >= 3 && out.first().distTo(out.last()) < minDist) {
            out.removeAt(out.lastIndex)
        }
        return out
    }

    fun deduplicateSequential3D(pts: List<Vec3>, minDist: Float = 0.015f): List<Vec3> {
        if (pts.isEmpty()) return emptyList()
        val out = ArrayList<Vec3>(pts.size)
        for (p in pts) {
            if (out.isEmpty() || (out.last() - p).length() >= minDist) {
                out.add(p)
            }
        }
        if (out.size >= 3 && (out.first() - out.last()).length() < minDist) {
            out.removeAt(out.lastIndex)
        }
        return out
    }

    fun adaptivePlaneGridStepUnits(moveSnapMm: Float): Float {
        val raw = (moveSnapMm / 10f).coerceAtLeast(0.05f)
        // Keep the 2D sketch grid legible on screen: minimum 0.25 scene units (2.5 mm) per minor cell
        return max(0.25f, raw)
    }
}
