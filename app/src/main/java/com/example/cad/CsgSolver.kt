package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor

enum class BooleanOperation(val label: String) {
    UNION("Union"),
    DIFFERENCE("Subtract"),
    INTERSECT("Intersect"),
}

/**
 * Deterministic BSP-tree Constructive Solid Geometry (CSG) solver for closed 3D CAD meshes.
 */
object CsgSolver {
    private const val EPSILON = 1e-4f
    private const val MAX_DEPTH = 256
    const val MAX_POLYGONS = 24000
    const val MAX_INDICES = 72000
    const val MAX_TRIANGLES = MAX_INDICES / 3

    private class Plane(val normal: Vec3, val w: Float) {
        fun flip(): Plane = Plane(-normal, -w)

        fun splitPolygon(
            polygon: CsgPolygon,
            coplanarFront: MutableList<CsgPolygon>,
            coplanarBack: MutableList<CsgPolygon>,
            front: MutableList<CsgPolygon>,
            back: MutableList<CsgPolygon>,
        ) {
            var polygonType = 0
            val types = IntArray(polygon.vertices.size)
            for (i in polygon.vertices.indices) {
                val t = normal.dot(polygon.vertices[i]) - w
                val type = when {
                    t < -EPSILON -> BACK
                    t > EPSILON -> FRONT
                    else -> COPLANAR
                }
                polygonType = polygonType or type
                types[i] = type
            }

            when (polygonType) {
                COPLANAR -> {
                    if (normal.dot(polygon.normal) > 0f) {
                        coplanarFront.add(polygon)
                    } else {
                        coplanarBack.add(polygon)
                    }
                }
                FRONT -> front.add(polygon)
                BACK -> back.add(polygon)
                SPANNING -> {
                    val f = mutableListOf<Vec3>()
                    val b = mutableListOf<Vec3>()
                    val count = polygon.vertices.size
                    for (i in 0 until count) {
                        val j = (i + 1) % count
                        val ti = types[i]
                        val tj = types[j]
                        val vi = polygon.vertices[i]
                        val vj = polygon.vertices[j]
                        if (ti != BACK) appendDistinct(f, vi)
                        if (ti != FRONT) appendDistinct(b, vi)
                        if ((ti or tj) == SPANNING) {
                            val denom = normal.dot(vj - vi)
                            if (kotlin.math.abs(denom) > 1e-6f) {
                                val t = ((w - normal.dot(vi)) / denom).coerceIn(0f, 1f)
                                val v = vi.lerp(vj, t)
                                appendDistinct(f, v)
                                appendDistinct(b, v)
                            }
                        }
                    }
                    trimClosingDuplicate(f)
                    trimClosingDuplicate(b)
                    if (f.size >= 3) front.add(CsgPolygon(f, polygon.normal))
                    if (b.size >= 3) back.add(CsgPolygon(b, polygon.normal))
                }
            }
        }

        private fun appendDistinct(list: MutableList<Vec3>, v: Vec3) {
            val last = list.lastOrNull()
            if (last == null || (v - last).lengthSquared() > 1e-10f) {
                list.add(v)
            }
        }

        private fun trimClosingDuplicate(list: MutableList<Vec3>) {
            if (list.size >= 2 && (list.first() - list.last()).lengthSquared() <= 1e-10f) {
                list.removeAt(list.lastIndex)
            }
        }

        companion object {
            const val COPLANAR = 0
            const val FRONT = 1
            const val BACK = 2
            const val SPANNING = 3

            fun fromTriangle(a: Vec3, b: Vec3, c: Vec3): Plane? {
                val cross = (b - a).cross(c - a)
                val len = cross.length()
                if (len <= 1e-6f) return null
                val n = cross / len
                return Plane(n, n.dot(a))
            }
        }
    }

    private class CsgPolygon(
        val vertices: List<Vec3>,
        val normal: Vec3,
    ) {
        val plane: Plane by lazy {
            if (vertices.size >= 3) {
                Plane.fromTriangle(vertices[0], vertices[1], vertices[2])
                    ?: Plane(normal, normal.dot(vertices[0]))
            } else {
                Plane(normal, 0f)
            }
        }

        fun flipped(): CsgPolygon = CsgPolygon(vertices.reversed(), -normal)
    }

    private class BspNode(polygons: List<CsgPolygon> = emptyList(), depth: Int = 0) {
        var plane: Plane? = null
        var front: BspNode? = null
        var back: BspNode? = null
        var isInverted: Boolean = false
        val polygons = mutableListOf<CsgPolygon>()

        init {
            if (polygons.isNotEmpty()) {
                build(polygons, depth)
            }
        }

        fun invert() {
            isInverted = !isInverted
            for (i in polygons.indices) {
                polygons[i] = polygons[i].flipped()
            }
            plane = plane?.flip()
            front?.invert()
            back?.invert()
            val temp = front
            front = back
            back = temp
        }

        fun clipPolygons(input: List<CsgPolygon>, depth: Int = 0): List<CsgPolygon> {
            val p = plane ?: return input
            if (depth >= MAX_DEPTH) return input
            val frontList = mutableListOf<CsgPolygon>()
            val backList = mutableListOf<CsgPolygon>()
            val coplanarBackList = mutableListOf<CsgPolygon>()
            for (poly in input) {
                p.splitPolygon(poly, frontList, coplanarBackList, frontList, backList)
            }
            if (coplanarBackList.isNotEmpty()) {
                if (!isInverted && back == null && polygons.isNotEmpty()) {
                    // Preserve any part of a coplanar-back polygon extending outside finite N.polygons
                    for (cb in coplanarBackList) {
                        subtractFiniteCoplanarFaces(cb, p, polygons, frontList, backList)
                    }
                } else {
                    backList.addAll(coplanarBackList)
                }
            }
            val clippedFront = front?.clipPolygons(frontList, depth + 1) ?: frontList
            val clippedBack = back?.clipPolygons(backList, depth + 1) ?: emptyList()
            val totalPolygons = clippedFront.size + clippedBack.size
            if (totalPolygons > MAX_POLYGONS) {
                throw KernelLimitException(
                    "Fallback BSP Boolean exceeded the $MAX_POLYGONS-polygon limit ($totalPolygons polygons). Simplify the input meshes."
                )
            }
            return clippedFront + clippedBack
        }

        fun clipTo(bsp: BspNode) {
            polygons.apply {
                val clipped = bsp.clipPolygons(this)
                clear()
                addAll(clipped)
            }
            front?.clipTo(bsp)
            back?.clipTo(bsp)
        }

        fun allPolygons(): List<CsgPolygon> {
            val list = polygons.toMutableList()
            front?.let { list.addAll(it.allPolygons()) }
            back?.let { list.addAll(it.allPolygons()) }
            return list
        }

        fun build(list: List<CsgPolygon>, depth: Int) {
            if (list.isEmpty()) return
            if (plane == null) {
                plane = pickBestSplitPlane(list)
            }
            val p = plane!!
            if (depth >= MAX_DEPTH) {
                polygons.addAll(list)
                return
            }
            val frontList = mutableListOf<CsgPolygon>()
            val backList = mutableListOf<CsgPolygon>()
            for (poly in list) {
                p.splitPolygon(poly, polygons, polygons, frontList, backList)
            }
            if (frontList.isNotEmpty()) {
                if (front == null) front = BspNode()
                front!!.build(frontList, depth + 1)
            }
            if (backList.isNotEmpty()) {
                if (back == null) back = BspNode()
                back!!.build(backList, depth + 1)
            }
        }

        private fun pickBestSplitPlane(list: List<CsgPolygon>): Plane {
            if (list.size <= 3) return list[0].plane
            val step = kotlin.math.max(1, list.size / 12)
            var bestPlane = list[0].plane
            var bestScore = Int.MAX_VALUE
            var idx = 0
            while (idx < list.size) {
                val cand = list[idx].plane
                var f = 0
                var b = 0
                var co = 0
                var sp = 0
                for (poly in list) {
                    var type = 0
                    for (v in poly.vertices) {
                        val d = cand.normal.dot(v) - cand.w
                        type = type or when {
                            d < -EPSILON -> Plane.BACK
                            d > EPSILON -> Plane.FRONT
                            else -> Plane.COPLANAR
                        }
                    }
                    when (type) {
                        Plane.COPLANAR -> co++
                        Plane.FRONT -> f++
                        Plane.BACK -> b++
                        Plane.SPANNING -> sp++
                    }
                }
                // Balance front/back splits; push high-coplanar caps deeper when convex (f == 0)
                val balancePenalty = kotlin.math.abs(f - b) + sp * 3 + if (f == 0) co * 2 else 0
                if (balancePenalty < bestScore) {
                    bestScore = balancePenalty
                    bestPlane = cand
                }
                idx += step
            }
            return bestPlane
        }
    }

    private fun subtractFiniteCoplanarFaces(
        poly: CsgPolygon,
        plane: Plane,
        facePolys: List<CsgPolygon>,
        outFront: MutableList<CsgPolygon>,
        outBack: MutableList<CsgPolygon>,
    ) {
        val n = plane.normal.normalized()
        val ref = if (kotlin.math.abs(n.y) < 0.9f) Vec3.UNIT_Y else Vec3.UNIT_X
        val uAxis = n.cross(ref).normalized()
        val vAxis = n.cross(uAxis).normalized()
        val origin = n * plane.w

        fun to2D(v: Vec3): Vec2 {
            val d = v - origin
            return Vec2(d.dot(uAxis), d.dot(vAxis))
        }

        fun to3D(uv: Vec2): Vec3 = origin + uAxis * uv.u + vAxis * uv.v

        // Reconstruct outer 2D boundary loop(s) of facePolys by cancelling shared interior edges
        data class Key2D(val u: Int, val v: Int)
        fun key(p: Vec2): Key2D = Key2D(kotlin.math.round(p.u * 10000f).toInt(), kotlin.math.round(p.v * 10000f).toInt())

        val directed = LinkedHashMap<Pair<Key2D, Key2D>, Pair<Vec2, Vec2>>()
        for (fp in facePolys) {
            val pts = fp.vertices.map { to2D(it) }
            if (pts.size < 3) continue
            for (i in pts.indices) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                val ka = key(a)
                val kb = key(b)
                if (ka == kb) continue
                val rev = kb to ka
                if (directed.containsKey(rev)) {
                    directed.remove(rev)
                } else {
                    directed[ka to kb] = a to b
                }
            }
        }
        val boundaryLoops = chainBoundaryLoops2D(directed.values.toList())
        if (boundaryLoops.isEmpty()) {
            outFront.add(poly)
            return
        }

        var currentOuters = listOf(PolyBool2D.ensureCcw(poly.vertices.map { to2D(it) }))
        val collectedHoles = mutableListOf<List<Vec2>>()
        for (bLoop in boundaryLoops) {
            val nextOuters = mutableListOf<List<Vec2>>()
            for (outer in currentOuters) {
                val res = PolyBool2D.execute(outer, bLoop, BooleanOperation.DIFFERENCE)
                nextOuters.addAll(res.outers)
                collectedHoles.addAll(res.holes)
            }
            currentOuters = nextOuters
            if (currentOuters.isEmpty()) break
        }

        if (currentOuters.isEmpty()) {
            outBack.add(poly)
            return
        }

        val wantPosNormal = poly.normal
        for (outer in currentOuters) {
            val enclosedHoles = collectedHoles.filter { h ->
                h.isNotEmpty() && PolyBool2D.pointInPolygon(h.first(), outer)
            }
            val (verts2D, indices) = EarcutTriangulator.triangulateWithHoles(outer, enclosedHoles)
            var k = 0
            while (k + 2 < indices.size) {
                val a = to3D(verts2D[indices[k]])
                val b = to3D(verts2D[indices[k + 1]])
                val c = to3D(verts2D[indices[k + 2]])
                val triNorm = (b - a).cross(c - a)
                if (triNorm.lengthSquared() > 1e-10f) {
                    val verts = if (triNorm.dot(wantPosNormal) >= 0f) listOf(a, b, c) else listOf(a, c, b)
                    outFront.add(CsgPolygon(verts, wantPosNormal))
                }
                k += 3
            }
        }
    }

    private fun chainBoundaryLoops2D(segments: List<Pair<Vec2, Vec2>>): List<List<Vec2>> {
        if (segments.isEmpty()) return emptyList()
        val rem = segments.toMutableList()
        val loops = mutableListOf<List<Vec2>>()
        while (rem.isNotEmpty()) {
            val first = rem.removeAt(0)
            val loop = mutableListOf(first.first, first.second)
            var guard = 0
            while (guard++ < segments.size + 4) {
                val tail = loop.last()
                if (loop.size >= 3 && tail.distTo(loop.first()) <= 1e-3f) {
                    loop.removeAt(loop.lastIndex)
                    break
                }
                var bestIdx = -1
                var bestD = 2e-3f
                for (i in rem.indices) {
                    val d = rem[i].first.distTo(tail)
                    if (d < bestD) {
                        bestD = d
                        bestIdx = i
                    }
                }
                if (bestIdx >= 0) {
                    loop.add(rem.removeAt(bestIdx).second)
                } else {
                    break
                }
            }
            if (loop.size >= 3 && kotlin.math.abs(EarcutTriangulator.signedArea(loop)) > 1e-5f) {
                loops.add(PolyBool2D.ensureCcw(loop))
            }
        }
        return loops
    }

    private fun aabbOverlaps(meshA: CadMesh, meshB: CadMesh, margin: Float = 1e-3f): Boolean {
        return meshA.boundsMax.x + margin >= meshB.boundsMin.x &&
            meshB.boundsMax.x + margin >= meshA.boundsMin.x &&
            meshA.boundsMax.y + margin >= meshB.boundsMin.y &&
            meshB.boundsMax.y + margin >= meshA.boundsMin.y &&
            meshA.boundsMax.z + margin >= meshB.boundsMin.z &&
            meshB.boundsMax.z + margin >= meshA.boundsMin.z
    }

    fun executeWithOutcome(
        meshA: CadMesh,
        meshB: CadMesh,
        operation: BooleanOperation,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): KernelOpOutcome<CadObjectDescriptor> {
        if (meshA.triangles.isEmpty() || meshB.triangles.isEmpty()) {
            return KernelOpOutcome.Failure("Boolean ${operation.label} requires non-empty closed meshes")
        }
        if ((operation == BooleanOperation.INTERSECT || operation == BooleanOperation.DIFFERENCE) &&
            !aabbOverlaps(meshA, meshB)
        ) {
            return KernelOpOutcome.Failure("Solids do not overlap for Boolean ${operation.label}")
        }
        return try {
            val result = execute(meshA, meshB, operation, resultId, resultName, colorHex)
            if (result != null) {
                KernelOpOutcome.Success(result)
            } else {
                KernelOpOutcome.Failure("Boolean ${operation.label} produced empty geometry — ensure solids overlap")
            }
        } catch (limit: KernelLimitException) {
            KernelOpOutcome.Failure(limit.message ?: "Fallback Boolean exceeded geometry limit")
        }
    }

    fun execute(
        meshA: CadMesh,
        meshB: CadMesh,
        operation: BooleanOperation,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (meshA.triangles.isEmpty() || meshB.triangles.isEmpty()) return null
        if ((operation == BooleanOperation.INTERSECT || operation == BooleanOperation.DIFFERENCE) &&
            !aabbOverlaps(meshA, meshB)
        ) {
            return null
        }

        val polysA = meshA.triangles.mapNotNull { tri ->
            val cross = (tri.v1 - tri.v0).cross(tri.v2 - tri.v0)
            val len = cross.length()
            if (len <= 1e-6f) null else CsgPolygon(listOf(tri.v0, tri.v1, tri.v2), cross / len)
        }
        val polysB = meshB.triangles.mapNotNull { tri ->
            val cross = (tri.v1 - tri.v0).cross(tri.v2 - tri.v0)
            val len = cross.length()
            if (len <= 1e-6f) null else CsgPolygon(listOf(tri.v0, tri.v1, tri.v2), cross / len)
        }
        if (polysA.isEmpty() || polysB.isEmpty()) return null

        val a = BspNode(polysA)
        val b = BspNode(polysB)

        when (operation) {
            BooleanOperation.UNION -> {
                a.clipTo(b)
                b.clipTo(a)
                b.invert()
                b.clipTo(a)
                b.invert()
                a.build(b.allPolygons(), 0)
            }
            BooleanOperation.DIFFERENCE -> {
                a.invert()
                a.clipTo(b)
                b.clipTo(a)
                b.invert()
                b.clipTo(a)
                b.invert()
                a.build(b.allPolygons(), 0)
                a.invert()
            }
            BooleanOperation.INTERSECT -> {
                a.invert()
                b.clipTo(a)
                b.invert()
                a.clipTo(b)
                b.clipTo(a)
                a.build(b.allPolygons(), 0)
                a.invert()
            }
        }

        val outPolys = a.allPolygons()
        if (outPolys.isEmpty()) return null

        val rawVerts = mutableListOf<Vec3>()
        val rawIndices = mutableListOf<Int>()
        val vertCache = HashMap<Triple<Int, Int, Int>, Int>(outPolys.size * 2)

        fun internVertex(v: Vec3): Int {
            val key = Triple(
                kotlin.math.round(v.x * 10000f).toInt(),
                kotlin.math.round(v.y * 10000f).toInt(),
                kotlin.math.round(v.z * 10000f).toInt(),
            )
            return vertCache.getOrPut(key) {
                rawVerts.add(v)
                rawVerts.lastIndex
            }
        }

        for (poly in outPolys) {
            if (poly.vertices.size < 3) continue
            val v0 = poly.vertices[0]
            for (k in 1 until poly.vertices.size - 1) {
                val v1 = poly.vertices[k]
                val v2 = poly.vertices[k + 1]
                if ((v1 - v0).cross(v2 - v0).lengthSquared() <= 1e-10f) continue
                if (rawIndices.size + 3 > MAX_INDICES) {
                    throw KernelLimitException(
                        "Fallback Boolean output exceeded the $MAX_TRIANGLES-triangle ($MAX_INDICES-index) limit. Simplify the input meshes."
                    )
                }
                rawIndices.add(internVertex(v0))
                rawIndices.add(internVertex(v1))
                rawIndices.add(internVertex(v2))
            }
        }

        if (rawIndices.isEmpty()) return null

        var minV = Vec3(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        var maxV = Vec3(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (v in rawVerts) {
            minV = Vec3.min(minV, v)
            maxV = Vec3.max(maxV, v)
        }
        val center = (minV + maxV) * 0.5f
        val size = maxV - minV

        val packedVerts = ArrayList<Float>(rawVerts.size * 3)
        for (v in rawVerts) {
            val local = v - center
            packedVerts.add(local.x)
            packedVerts.add(local.y)
            packedVerts.add(local.z)
        }

        return CadObjectDescriptor(
            objId = resultId,
            name = resultName,
            kind = CadKind.CSG_RESULT,
            posX = center.x,
            posY = center.y,
            posZ = center.z,
            width = size.x.coerceAtLeast(0.2f),
            height = size.y.coerceAtLeast(0.2f),
            depth = size.z.coerceAtLeast(0.2f),
            colorHex = colorHex,
            bakedVertices = packedVerts,
            bakedIndices = rawIndices,
        )
    }
}
