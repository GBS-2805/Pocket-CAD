package com.example.cad

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 2D Polygon Boolean engine inspired by PolyBoolJS (MIT License).
 * Supports Union, Difference, and Intersection on simple closed 2D CAD sketch contours,
 * returning outer contours and interior hole rings cleanly for extrusion and [EarcutTriangulator].
 */
object PolyBool2D {

    data class Polygon2DResult(
        val outers: List<List<Vec2>>,
        val holes: List<List<Vec2>> = emptyList(),
    )

    private data class IntersectSeg(
        val t: Double,
        val pt: Vec2,
    )

    fun ensureCcw(poly: List<Vec2>): List<Vec2> =
        if (EarcutTriangulator.signedArea(poly) < 0f) poly.reversed() else poly

    fun ensureCw(poly: List<Vec2>): List<Vec2> =
        if (EarcutTriangulator.signedArea(poly) > 0f) poly.reversed() else poly

    fun pointInPolygon(pt: Vec2, poly: List<Vec2>): Boolean {
        var inside = false
        val n = poly.size
        if (n < 3) return false
        var j = n - 1
        for (i in 0 until n) {
            val pi = poly[i]
            val pj = poly[j]
            val intersect = ((pi.v > pt.v) != (pj.v > pt.v)) &&
                (pt.u < (pj.u - pi.u) * (pt.v - pi.v) / ((pj.v - pi.v).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + pi.u)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    fun execute(
        polyAInput: List<Vec2>,
        polyBInput: List<Vec2>,
        op: BooleanOperation,
    ): Polygon2DResult {
        val polyA = ensureCcw(SketchCurveEngine.deduplicateSequential(polyAInput, 1e-4f))
        val polyB = ensureCcw(SketchCurveEngine.deduplicateSequential(polyBInput, 1e-4f))
        if (polyA.size < 3 || polyB.size < 3) {
            return when (op) {
                BooleanOperation.UNION -> Polygon2DResult(listOfNotNull(polyA.takeIf { it.size >= 3 } ?: polyB.takeIf { it.size >= 3 }))
                BooleanOperation.DIFFERENCE -> Polygon2DResult(listOfNotNull(polyA.takeIf { it.size >= 3 }))
                BooleanOperation.INTERSECT -> Polygon2DResult(emptyList())
            }
        }

        // Check if A contains B completely or B contains A completely
        val hasBoundaryCross = anyEdgeIntersects(polyA, polyB)
        val bCentroid = polyB.fold(Vec2(0f, 0f)) { acc, p -> acc + p } * (1f / polyB.size)
        val aCentroid = polyA.fold(Vec2(0f, 0f)) { acc, p -> acc + p } * (1f / polyA.size)
        val bInsideA = !hasBoundaryCross && pointInPolygon(bCentroid, polyA)
        val aInsideB = !hasBoundaryCross && pointInPolygon(aCentroid, polyB)

        if (!hasBoundaryCross) {
            if (bInsideA) {
                return when (op) {
                    BooleanOperation.UNION -> Polygon2DResult(listOf(polyA))
                    BooleanOperation.INTERSECT -> Polygon2DResult(listOf(polyB))
                    BooleanOperation.DIFFERENCE -> Polygon2DResult(listOf(polyA), holes = listOf(ensureCw(polyB)))
                }
            }
            if (aInsideB) {
                return when (op) {
                    BooleanOperation.UNION -> Polygon2DResult(listOf(polyB))
                    BooleanOperation.INTERSECT -> Polygon2DResult(listOf(polyA))
                    BooleanOperation.DIFFERENCE -> Polygon2DResult(emptyList())
                }
            }
            // Disjoint polygons
            return when (op) {
                BooleanOperation.UNION -> Polygon2DResult(listOf(polyA, polyB))
                BooleanOperation.DIFFERENCE -> Polygon2DResult(listOf(polyA))
                BooleanOperation.INTERSECT -> Polygon2DResult(emptyList())
            }
        }

        // Subdivide both polygons at intersection and collinear touch points, then classify cleanly
        val edgesA = splitPolygonEdges(polyA, polyB)
        val edgesB = splitPolygonEdges(polyB, polyA)

        val selectedEdges = ArrayList<Pair<Vec2, Vec2>>(edgesA.size + edgesB.size)
        for ((p, q) in edgesA) {
            when (classifyEdge(p, q, polyB)) {
                EdgeRel.STRICT_OUTSIDE -> if (op == BooleanOperation.UNION || op == BooleanOperation.DIFFERENCE) selectedEdges.add(p to q)
                EdgeRel.STRICT_INSIDE -> if (op == BooleanOperation.INTERSECT) selectedEdges.add(p to q)
                EdgeRel.SHARED_SAME_DIR -> if (op == BooleanOperation.UNION || op == BooleanOperation.INTERSECT) selectedEdges.add(p to q)
                EdgeRel.SHARED_OPPOSITE_DIR -> if (op == BooleanOperation.DIFFERENCE) selectedEdges.add(p to q)
            }
        }

        for ((p, q) in edgesB) {
            when (classifyEdge(p, q, polyA)) {
                EdgeRel.STRICT_OUTSIDE -> if (op == BooleanOperation.UNION) selectedEdges.add(p to q)
                EdgeRel.STRICT_INSIDE -> when (op) {
                    BooleanOperation.INTERSECT -> selectedEdges.add(p to q)
                    BooleanOperation.DIFFERENCE -> selectedEdges.add(q to p) // reversed winding for cut boundary
                    BooleanOperation.UNION -> Unit
                }
                EdgeRel.SHARED_SAME_DIR,
                EdgeRel.SHARED_OPPOSITE_DIR -> Unit // Shared boundary edges are resolved exclusively from A
            }
        }

        val loops = chainDirectedSegments(selectedEdges)
        if (loops.isEmpty()) {
            return Polygon2DResult(emptyList())
        }

        val outers = mutableListOf<List<Vec2>>()
        val holes = mutableListOf<List<Vec2>>()
        for (loop in loops) {
            val cleaned = SketchCurveEngine.deduplicateSequential(loop, 1e-4f)
            if (cleaned.size < 3) continue
            val area = EarcutTriangulator.signedArea(cleaned)
            if (abs(area) < 1e-5f) continue
            if (area > 0f) outers.add(cleaned) else holes.add(cleaned)
        }
        return Polygon2DResult(outers = outers, holes = holes)
    }

    private enum class EdgeRel {
        STRICT_OUTSIDE,
        STRICT_INSIDE,
        SHARED_SAME_DIR,
        SHARED_OPPOSITE_DIR,
    }

    private fun classifyEdge(p: Vec2, q: Vec2, otherPoly: List<Vec2>): EdgeRel {
        val mid = Vec2((p.u + q.u) * 0.5f, (p.v + q.v) * 0.5f)
        val dx = q.u - p.u
        val dy = q.v - p.v
        for (i in otherPoly.indices) {
            val c = otherPoly[i]
            val d = otherPoly[(i + 1) % otherPoly.size]
            if (distPointToSegment(p, c, d) <= 1e-3f && distPointToSegment(q, c, d) <= 1e-3f) {
                val dot = dx * (d.u - c.u) + dy * (d.v - c.v)
                return if (dot >= 0f) EdgeRel.SHARED_SAME_DIR else EdgeRel.SHARED_OPPOSITE_DIR
            }
        }
        return if (pointInPolygon(mid, otherPoly)) EdgeRel.STRICT_INSIDE else EdgeRel.STRICT_OUTSIDE
    }

    private fun distPointToSegment(pt: Vec2, a: Vec2, b: Vec2): Float {
        val abU = b.u - a.u
        val abV = b.v - a.v
        val lenSq = abU * abU + abV * abV
        if (lenSq <= 1e-10f) return pt.distTo(a)
        val t = (((pt.u - a.u) * abU + (pt.v - a.v) * abV) / lenSq).coerceIn(0f, 1f)
        val proj = Vec2(a.u + abU * t, a.v + abV * t)
        return pt.distTo(proj)
    }

    private fun anyEdgeIntersects(polyA: List<Vec2>, polyB: List<Vec2>): Boolean {
        for (i in polyA.indices) {
            val a1 = polyA[i]
            val a2 = polyA[(i + 1) % polyA.size]
            for (j in polyB.indices) {
                val b1 = polyB[j]
                val b2 = polyB[(j + 1) % polyB.size]
                if (segmentIntersect(a1, a2, b1, b2) != null) return true
                if (distPointToSegment(a1, b1, b2) <= 1e-3f ||
                    distPointToSegment(a2, b1, b2) <= 1e-3f ||
                    distPointToSegment(b1, a1, a2) <= 1e-3f ||
                    distPointToSegment(b2, a1, a2) <= 1e-3f
                ) {
                    return true
                }
            }
        }
        return false
    }

    private fun splitPolygonEdges(poly: List<Vec2>, other: List<Vec2>): List<Pair<Vec2, Vec2>> {
        val out = ArrayList<Pair<Vec2, Vec2>>(poly.size * 2)
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val abU = (b.u - a.u).toDouble()
            val abV = (b.v - a.v).toDouble()
            val abLenSq = abU * abU + abV * abV
            val splits = ArrayList<IntersectSeg>()
            splits.add(IntersectSeg(0.0, a))
            for (j in other.indices) {
                val c = other[j]
                val d = other[(j + 1) % other.size]
                val hit = segmentIntersect(a, b, c, d)
                if (hit != null && hit.first > 1e-5 && hit.first < 1.0 - 1e-5) {
                    splits.add(IntersectSeg(hit.first, hit.second))
                }
                if (abLenSq > 1e-10 && distPointToSegment(c, a, b) <= 1e-3f) {
                    val tC = ((c.u - a.u) * abU + (c.v - a.v) * abV) / abLenSq
                    if (tC > 1e-5 && tC < 1.0 - 1e-5) {
                        splits.add(IntersectSeg(tC, Vec2((a.u + tC * abU).toFloat(), (a.v + tC * abV).toFloat())))
                    }
                }
            }
            splits.add(IntersectSeg(1.0, b))
            splits.sortBy { it.t }
            val unique = ArrayList<IntersectSeg>(splits.size)
            for (s in splits) {
                if (unique.isEmpty() || kotlin.math.abs(s.t - unique.last().t) > 1e-5) {
                    unique.add(s)
                }
            }
            for (k in 0 until unique.lastIndex) {
                val p0 = unique[k].pt
                val p1 = unique[k + 1].pt
                if (p0.distTo(p1) > 1e-4f) {
                    out.add(p0 to p1)
                }
            }
        }
        return out
    }

    private fun segmentIntersect(
        p: Vec2,
        p2: Vec2,
        q: Vec2,
        q2: Vec2,
    ): Pair<Double, Vec2>? {
        val rX = (p2.u - p.u).toDouble()
        val rY = (p2.v - p.v).toDouble()
        val sX = (q2.u - q.u).toDouble()
        val sY = (q2.v - q.v).toDouble()

        val denom = rX * sY - rY * sX
        if (abs(denom) < 1e-9) return null

        val uNum = (q.u - p.u) * rY - (q.v - p.v) * rX
        val tNum = (q.u - p.u) * sY - (q.v - p.v) * sX

        val t = tNum / denom
        val u = uNum / denom
        if (t >= 0.0 && t <= 1.0 && u >= 0.0 && u <= 1.0) {
            val ix = (p.u + t * rX).toFloat()
            val iy = (p.v + t * rY).toFloat()
            return t to Vec2(ix, iy)
        }
        return null
    }

    private fun chainDirectedSegments(segments: List<Pair<Vec2, Vec2>>): List<List<Vec2>> {
        if (segments.isEmpty()) return emptyList()
        val remaining = segments.toMutableList()
        val loops = mutableListOf<List<Vec2>>()
        val eps = 2e-3f

        while (remaining.isNotEmpty()) {
            val first = remaining.removeAt(0)
            val loop = mutableListOf(first.first, first.second)
            var guard = 0
            while (guard++ < segments.size + 4) {
                val tail = loop.last()
                if (loop.size >= 3 && tail.distTo(loop.first()) <= eps) {
                    loop.removeAt(loop.lastIndex)
                    break
                }
                var nextIdx = -1
                var bestD = eps
                for (i in remaining.indices) {
                    val d = remaining[i].first.distTo(tail)
                    if (d < bestD) {
                        bestD = d
                        nextIdx = i
                    }
                }
                if (nextIdx >= 0) {
                    val seg = remaining.removeAt(nextIdx)
                    loop.add(seg.second)
                } else {
                    break
                }
            }
            if (loop.size >= 3) {
                loops.add(loop)
            }
        }
        return loops
    }
}
