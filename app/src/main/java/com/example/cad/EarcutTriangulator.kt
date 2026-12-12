package com.example.cad

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Kotlin port of Mapbox Earcut polygon triangulation (ISC License).
 * Supports arbitrary simple concave polygons and polygons with one or more interior holes
 * (used for 2D extruded sketches, SKETCH_TEXT glyph contours, and planar section caps).
 */
object EarcutTriangulator {

    private class Node(
        val i: Int,
        val x: Double,
        val y: Double,
    ) {
        var prev: Node? = null
        var next: Node? = null
        var z: Int = 0
        var prevZ: Node? = null
        var nextZ: Node? = null
        var steiner: Boolean = false
    }

    /**
     * Triangulates an outer contour [outer] and optional interior [holes].
     * Returns flattened vertex coordinates `(x, y)` in [flatCoordsOut] and triangle index triples.
     */
    fun triangulateWithHoles(
        outer: List<Vec2>,
        holes: List<List<Vec2>> = emptyList(),
    ): Pair<List<Vec2>, List<Int>> {
        if (outer.size < 3) return emptyList<Vec2>() to emptyList()
        val combined = ArrayList<Vec2>(outer.size + holes.sumOf { it.size })
        val data = DoubleArray((outer.size + holes.sumOf { it.size }) * 2)
        var ptr = 0
        for (p in outer) {
            combined.add(p)
            data[ptr++] = p.u.toDouble()
            data[ptr++] = p.v.toDouble()
        }
        val holeIndices = IntArray(holes.size)
        for ((hIdx, hole) in holes.withIndex()) {
            holeIndices[hIdx] = combined.size
            for (p in hole) {
                combined.add(p)
                data[ptr++] = p.u.toDouble()
                data[ptr++] = p.v.toDouble()
            }
        }
        val indices = earcut(data, if (holeIndices.isEmpty()) null else holeIndices, dim = 2)
        return combined to indices
    }

    /**
     * Convenience wrapper for single simple polygon without holes.
     */
    fun triangulateSimple(points: List<Vec2>): List<Int> {
        if (points.size < 3) return emptyList()
        if (points.size == 3) return listOf(0, 1, 2)
        val data = DoubleArray(points.size * 2)
        for (i in points.indices) {
            data[i * 2] = points[i].u.toDouble()
            data[i * 2 + 1] = points[i].v.toDouble()
        }
        return earcut(data, null, 2)
    }

    fun signedArea(points: List<Vec2>): Float {
        if (points.size < 3) return 0f
        var area = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            area += a.u.toDouble() * b.v.toDouble() - b.u.toDouble() * a.v.toDouble()
        }
        return (area * 0.5).toFloat()
    }

    fun earcut(data: DoubleArray, holeIndices: IntArray?, dim: Int = 2): List<Int> {
        val hasHoles = holeIndices != null && holeIndices.isNotEmpty()
        val outerLen = if (hasHoles) holeIndices!![0] * dim else data.size
        var outerNode = linkedList(data, 0, outerLen, dim, clockwise = true)
        val triangles = ArrayList<Int>(max(3, data.size / dim))

        if (outerNode == null || outerNode.next == outerNode.prev) return triangles

        var minX = 0.0
        var minY = 0.0
        var invSize = 0.0

        if (hasHoles) {
            outerNode = eliminateHoles(data, holeIndices!!, outerNode, dim)
        }

        if (data.size > 80 * dim) {
            minX = data[0]
            minY = data[1]
            var maxX = minX
            var maxY = minY
            var i = dim
            while (i < outerLen) {
                val x = data[i]
                val y = data[i + 1]
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                i += dim
            }
            val size = max(maxX - minX, maxY - minY)
            invSize = if (size != 0.0) 32767.0 / size else 0.0
        }

        earcutLinked(outerNode, triangles, dim, minX, minY, invSize, pass = 0)
        return triangles
    }

    private fun linkedList(
        data: DoubleArray,
        start: Int,
        end: Int,
        dim: Int,
        clockwise: Boolean,
    ): Node? {
        var last: Node? = null
        if (clockwise == (signedArea(data, start, end, dim) > 0.0)) {
            var i = start
            while (i < end) {
                last = insertNode(i / dim, data[i], data[i + 1], last)
                i += dim
            }
        } else {
            var i = end - dim
            while (i >= start) {
                last = insertNode(i / dim, data[i], data[i + 1], last)
                i -= dim
            }
        }
        if (last != null && equals(last, last.next!!)) {
            removeNode(last)
            last = last.next
        }
        return last
    }

    private fun filterPoints(start: Node?, endInput: Node? = null): Node? {
        if (start == null) return null
        var end = endInput ?: start
        var p: Node = start
        var again: Boolean
        do {
            again = false
            if (!p.steiner && (equals(p, p.next!!) || area(p.prev!!, p, p.next!!) == 0.0)) {
                removeNode(p)
                end = p.prev!!
                p = end
                if (p === p.next) break
                again = true
            } else {
                p = p.next!!
            }
        } while (again || p !== end)
        return end
    }

    private fun earcutLinked(
        earInput: Node?,
        triangles: MutableList<Int>,
        dim: Int,
        minX: Double,
        minY: Double,
        invSize: Double,
        pass: Int,
    ) {
        var ear = earInput ?: return
        if (pass == 0 && invSize != 0.0) indexCurve(ear, minX, minY, invSize)

        var stop: Node = ear
        var guard = 0
        val maxGuard = 100000
        while (ear.prev !== ear.next && guard++ < maxGuard) {
            val prev = ear.prev!!
            val next = ear.next!!
            val isEar = if (invSize != 0.0) isEarHashed(ear, minX, minY, invSize) else isEar(ear)
            if (isEar) {
                triangles.add(prev.i)
                triangles.add(ear.i)
                triangles.add(next.i)
                removeNode(ear)
                ear = next.next!!
                stop = next.next!!
                continue
            }
            ear = next
            if (ear === stop) {
                if (pass == 0) {
                    earcutLinked(filterPoints(ear), triangles, dim, minX, minY, invSize, 1)
                } else if (pass == 1) {
                    ear = cureLocalIntersections(filterPoints(ear)!!, triangles)
                    earcutLinked(ear, triangles, dim, minX, minY, invSize, 2)
                } else if (pass == 2) {
                    splitEarcut(ear, triangles, dim, minX, minY, invSize)
                }
                break
            }
        }
    }

    private fun isEar(ear: Node): Boolean {
        val a = ear.prev!!
        val c = ear.next!!
        if (area(a, ear, c) >= 0.0) return false

        val ax = a.x; val ay = a.y
        val bx = ear.x; val by = ear.y
        val cx = c.x; val cy = c.y

        val x0 = min(ax, min(bx, cx))
        val y0 = min(ay, min(by, cy))
        val x1 = max(ax, max(bx, cx))
        val y1 = max(ay, max(by, cy))

        var p = c.next!!
        while (p !== a) {
            if (p.x >= x0 && p.x <= x1 && p.y >= y0 && p.y <= y1 &&
                pointInTriangle(ax, ay, bx, by, cx, cy, p.x, p.y) &&
                area(p.prev!!, p, p.next!!) >= 0.0
            ) {
                return false
            }
            p = p.next!!
        }
        return true
    }

    private fun isEarHashed(ear: Node, minX: Double, minY: Double, invSize: Double): Boolean {
        val a = ear.prev!!
        val c = ear.next!!
        if (area(a, ear, c) >= 0.0) return false

        val ax = a.x; val ay = a.y
        val bx = ear.x; val by = ear.y
        val cx = c.x; val cy = c.y

        val x0 = min(ax, min(bx, cx))
        val y0 = min(ay, min(by, cy))
        val x1 = max(ax, max(bx, cx))
        val y1 = max(ay, max(by, cy))

        val minZ = zOrder(x0, y0, minX, minY, invSize)
        val maxZ = zOrder(x1, y1, minX, minY, invSize)

        var p = ear.prevZ
        var n = ear.nextZ

        while (p != null && p.z >= minZ && n != null && n.z <= maxZ) {
            if (p.x >= x0 && p.x <= x1 && p.y >= y0 && p.y <= y1 && p !== a && p !== c &&
                pointInTriangle(ax, ay, bx, by, cx, cy, p.x, p.y) && area(p.prev!!, p, p.next!!) >= 0.0
            ) return false
            p = p.prevZ

            if (n.x >= x0 && n.x <= x1 && n.y >= y0 && n.y <= y1 && n !== a && n !== c &&
                pointInTriangle(ax, ay, bx, by, cx, cy, n.x, n.y) && area(n.prev!!, n, n.next!!) >= 0.0
            ) return false
            n = n.nextZ
        }

        while (p != null && p.z >= minZ) {
            if (p.x >= x0 && p.x <= x1 && p.y >= y0 && p.y <= y1 && p !== a && p !== c &&
                pointInTriangle(ax, ay, bx, by, cx, cy, p.x, p.y) && area(p.prev!!, p, p.next!!) >= 0.0
            ) return false
            p = p.prevZ
        }

        while (n != null && n.z <= maxZ) {
            if (n.x >= x0 && n.x <= x1 && n.y >= y0 && n.y <= y1 && n !== a && n !== c &&
                pointInTriangle(ax, ay, bx, by, cx, cy, n.x, n.y) && area(n.prev!!, n, n.next!!) >= 0.0
            ) return false
            n = n.nextZ
        }

        return true
    }

    private fun cureLocalIntersections(startInput: Node, triangles: MutableList<Int>): Node {
        var start = startInput
        var p = start
        do {
            val a = p.prev!!
            val b = p.next!!.next!!
            if (!equals(a, b) && intersects(a, p, p.next!!, b) && locallyInside(a, b) && locallyInside(b, a)) {
                triangles.add(a.i)
                triangles.add(p.i)
                triangles.add(b.i)
                removeNode(p)
                removeNode(p.next!!)
                start = b
                p = b
            }
            p = p.next!!
        } while (p !== start)
        return filterPoints(p) ?: p
    }

    private fun splitEarcut(
        start: Node,
        triangles: MutableList<Int>,
        dim: Int,
        minX: Double,
        minY: Double,
        invSize: Double,
    ) {
        var a = start
        do {
            var b = a.next!!.next!!
            while (b !== a.prev) {
                if (a.i != b.i && isValidDiagonal(a, b)) {
                    var c = splitPolygon(a, b)
                    a = filterPoints(a, a.next) ?: return
                    c = filterPoints(c, c.next) ?: return
                    earcutLinked(a, triangles, dim, minX, minY, invSize, 0)
                    earcutLinked(c, triangles, dim, minX, minY, invSize, 0)
                    return
                }
                b = b.next!!
            }
            a = a.next!!
        } while (a !== start)
    }

    private fun eliminateHoles(
        data: DoubleArray,
        holeIndices: IntArray,
        outerInput: Node,
        dim: Int,
    ): Node {
        val queue = ArrayList<Node>(holeIndices.size)
        var outerNode = outerInput
        for (i in holeIndices.indices) {
            val start = holeIndices[i] * dim
            val end = if (i < holeIndices.size - 1) holeIndices[i + 1] * dim else data.size
            val list = linkedList(data, start, end, dim, clockwise = false)
            if (list != null) {
                if (list === list.next) list.steiner = true
                queue.add(getLeftmost(list))
            }
        }
        queue.sortBy { it.x }
        for (hole in queue) {
            outerNode = eliminateHole(hole, outerNode)
        }
        return outerNode
    }

    private fun eliminateHole(hole: Node, outerInput: Node): Node {
        val bridge = findHoleBridge(hole, outerInput) ?: return outerInput
        val bridgeReverse = splitPolygon(bridge, hole)
        filterPoints(bridgeReverse, bridgeReverse.next)
        return filterPoints(bridge, bridge.next) ?: outerInput
    }

    private fun findHoleBridge(hole: Node, outerNode: Node): Node? {
        var p = outerNode
        val hx = hole.x
        val hy = hole.y
        var qx = Double.NEGATIVE_INFINITY
        var m: Node? = null

        do {
            if (hy <= p.y && hy >= p.next!!.y && p.next!!.y != p.y) {
                val x = p.x + (hy - p.y) * (p.next!!.x - p.x) / (p.next!!.y - p.y)
                if (x <= hx && x > qx) {
                    qx = x
                    m = if (p.x < p.next!!.x) p else p.next
                    if (x == hx) return m
                }
            }
            p = p.next!!
        } while (p !== outerNode)

        if (m == null) return null

        val stop = m
        val mx = m.x
        val my = m.y
        var tanMin = Double.POSITIVE_INFINITY
        p = m

        do {
            if (hx >= p.x && p.x >= mx && hx != p.x &&
                pointInTriangle(if (hy < my) hx else qx, hy, mx, my, if (hy < my) qx else hx, hy, p.x, p.y)
            ) {
                val tan = abs(hy - p.y) / (hx - p.x)
                if (locallyInside(p, hole) &&
                    (tan < tanMin || (tan == tanMin && (p.x > m!!.x || (p.x == m.x && sectorContainsSector(m, p)))))
                ) {
                    m = p
                    tanMin = tan
                }
            }
            p = p.next!!
        } while (p !== stop)

        return m
    }

    private fun sectorContainsSector(m: Node, p: Node): Boolean =
        area(m.prev!!, m, p.prev!!) < 0.0 && area(p.next!!, m, m.next!!) < 0.0

    private fun indexCurve(start: Node, minX: Double, minY: Double, invSize: Double) {
        var p = start
        do {
            if (p.z == 0) p.z = zOrder(p.x, p.y, minX, minY, invSize)
            p.prevZ = p.prev
            p.nextZ = p.next
            p = p.next!!
        } while (p !== start)
        p.prevZ!!.nextZ = null
        p.prevZ = null
        sortLinked(p)
    }

    private fun sortLinked(listInput: Node?): Node? {
        var list = listInput
        var inSize = 1
        while (true) {
            var p = list
            list = null
            var tail: Node? = null
            var numMerges = 0
            while (p != null) {
                numMerges++
                var q: Node? = p
                var pSize = 0
                for (i in 0 until inSize) {
                    pSize++
                    q = q!!.nextZ
                    if (q == null) break
                }
                var qSize = inSize
                while (pSize > 0 || (qSize > 0 && q != null)) {
                    val e: Node
                    if (pSize != 0 && (qSize == 0 || q == null || p!!.z <= q.z)) {
                        e = p!!
                        p = p.nextZ
                        pSize--
                    } else {
                        e = q!!
                        q = q.nextZ
                        qSize--
                    }
                    if (tail != null) tail.nextZ = e else list = e
                    e.prevZ = tail
                    tail = e
                }
                p = q
            }
            tail?.nextZ = null
            if (numMerges <= 1) return list
            inSize *= 2
        }
    }

    private fun zOrder(x0: Double, y0: Double, minX: Double, minY: Double, invSize: Double): Int {
        var x = ((x0 - minX) * invSize).toInt()
        var y = ((y0 - minY) * invSize).toInt()
        x = (x or (x shl 8)) and 0x00FF00FF
        x = (x or (x shl 4)) and 0x0F0F0F0F
        x = (x or (x shl 2)) and 0x33333333
        x = (x or (x shl 1)) and 0x55555555

        y = (y or (y shl 8)) and 0x00FF00FF
        y = (y or (y shl 4)) and 0x0F0F0F0F
        y = (y or (y shl 2)) and 0x33333333
        y = (y or (y shl 1)) and 0x55555555

        return x or (y shl 1)
    }

    private fun getLeftmost(start: Node): Node {
        var p = start
        var leftmost = start
        do {
            if (p.x < leftmost.x || (p.x == leftmost.x && p.y < leftmost.y)) leftmost = p
            p = p.next!!
        } while (p !== start)
        return leftmost
    }

    private fun pointInTriangle(
        ax: Double, ay: Double,
        bx: Double, by: Double,
        cx: Double, cy: Double,
        px: Double, py: Double,
    ): Boolean =
        (cx - px) * (ay - py) >= (ax - px) * (cy - py) &&
            (ax - px) * (by - py) >= (bx - px) * (ay - py) &&
            (bx - px) * (cy - py) >= (cx - px) * (by - py)

    private fun isValidDiagonal(a: Node, b: Node): Boolean =
        a.next!!.i != b.i && a.prev!!.i != b.i && !intersectsPolygon(a, b) &&
            (locallyInside(a, b) && locallyInside(b, a) && middleInside(a, b) &&
                (area(a.prev!!, a, b.prev!!) != 0.0 || area(a, b.prev!!, b) != 0.0) ||
                equals(a, b) && area(a.prev!!, a, a.next!!) > 0.0 && area(b.prev!!, b, b.next!!) > 0.0)

    private fun area(p: Node, q: Node, r: Node): Double =
        (q.y - p.y) * (r.x - q.x) - (q.x - p.x) * (r.y - q.y)

    private fun equals(p1: Node, p2: Node): Boolean = p1.x == p2.x && p1.y == p2.y

    private fun intersects(p1: Node, q1: Node, p2: Node, q2: Node): Boolean {
        val o1 = sign(area(p1, q1, p2))
        val o2 = sign(area(p1, q1, q2))
        val o3 = sign(area(p2, q2, p1))
        val o4 = sign(area(p2, q2, q1))
        if (o1 != o2 && o3 != o4) return true
        if (o1 == 0 && onSegment(p1, p2, q1)) return true
        if (o2 == 0 && onSegment(p1, q2, q1)) return true
        if (o3 == 0 && onSegment(p2, p1, q2)) return true
        if (o4 == 0 && onSegment(p2, q1, q2)) return true
        return false
    }

    private fun onSegment(p: Node, q: Node, r: Node): Boolean =
        q.x <= max(p.x, r.x) && q.x >= min(p.x, r.x) && q.y <= max(p.y, r.y) && q.y >= min(p.y, r.y)

    private fun sign(num: Double): Int = when {
        num > 0.0 -> 1
        num < 0.0 -> -1
        else -> 0
    }

    private fun intersectsPolygon(a: Node, b: Node): Boolean {
        var p = a
        do {
            if (p.i != a.i && p.next!!.i != a.i && p.i != b.i && p.next!!.i != b.i &&
                intersects(p, p.next!!, a, b)
            ) {
                return true
            }
            p = p.next!!
        } while (p !== a)
        return false
    }

    private fun locallyInside(a: Node, b: Node): Boolean =
        if (area(a.prev!!, a, a.next!!) < 0.0) {
            area(a, b, a.next!!) >= 0.0 && area(a, a.prev!!, b) >= 0.0
        } else {
            area(a, b, a.prev!!) < 0.0 || area(a, a.next!!, b) < 0.0
        }

    private fun middleInside(a: Node, b: Node): Boolean {
        var p = a
        var inside = false
        val px = (a.x + b.x) * 0.5
        val py = (a.y + b.y) * 0.5
        do {
            if ((p.y > py) != (p.next!!.y > py) && p.next!!.y != p.y &&
                px < (p.next!!.x - p.x) * (py - p.y) / (p.next!!.y - p.y) + p.x
            ) {
                inside = !inside
            }
            p = p.next!!
        } while (p !== a)
        return inside
    }

    private fun splitPolygon(a: Node, b: Node): Node {
        val a2 = Node(a.i, a.x, a.y)
        val b2 = Node(b.i, b.x, b.y)
        val an = a.next!!
        val bp = b.prev!!

        a.next = b
        b.prev = a

        a2.next = an
        an.prev = a2

        b2.next = a2
        a2.prev = b2

        bp.next = b2
        b2.prev = bp

        return b2
    }

    private fun insertNode(i: Int, x: Double, y: Double, last: Node?): Node {
        val p = Node(i, x, y)
        if (last == null) {
            p.prev = p
            p.next = p
        } else {
            p.next = last.next
            p.prev = last
            last.next!!.prev = p
            last.next = p
        }
        return p
    }

    private fun removeNode(p: Node) {
        p.next!!.prev = p.prev
        p.prev!!.next = p.next
        p.prevZ?.let { it.nextZ = p.nextZ }
        p.nextZ?.let { it.prevZ = p.prevZ }
    }

    private fun signedArea(data: DoubleArray, start: Int, end: Int, dim: Int): Double {
        var sum = 0.0
        var j = end - dim
        var i = start
        while (i < end) {
            sum += (data[j] - data[i]) * (data[i + 1] + data[j + 1])
            j = i
            i += dim
        }
        return sum
    }
}
