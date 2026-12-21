package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic Kotlin solid modifiers & fallbacks supporting Mirror, Linear/Circular Pattern,
 * Hollow Shell, Planar Split (2 watertight halves), Smooth/Refine subdivision, and 3D Convex Hull.
 */
object IndustrialModifiers {
    const val MAX_OUTPUT_TRIANGLES = 24_000
    const val MAX_OUTPUT_INDICES = MAX_OUTPUT_TRIANGLES * 3
    private const val PLANE_EPS = 1e-4f

    private fun requireWithinTriangleBudget(projectedTriangles: Long, operationLabel: String) {
        if (projectedTriangles > MAX_OUTPUT_TRIANGLES) {
            throw KernelLimitException(
                "$operationLabel would produce $projectedTriangles triangles (limit $MAX_OUTPUT_TRIANGLES / $MAX_OUTPUT_INDICES indices). Reduce count or simplify the source mesh."
            )
        }
    }

    fun mirror(
        mesh: CadMesh,
        axis: String,
        planeOffsetUnits: Float = 0f,
        keepOriginal: Boolean = true,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (mesh.triangles.isEmpty()) return null
        val normalizedAxis = axis.uppercase()

        fun reflect(p: Vec3): Vec3 = when (normalizedAxis) {
            "YZ", "X" -> Vec3(2f * planeOffsetUnits - p.x, p.y, p.z)
            "XZ", "Y" -> Vec3(p.x, 2f * planeOffsetUnits - p.y, p.z)
            else -> Vec3(p.x, p.y, 2f * planeOffsetUnits - p.z)
        }

        val projectedTris = mesh.triangles.size.toLong() * if (keepOriginal) 2L else 1L
        requireWithinTriangleBudget(projectedTris, "Mirror")

        val combined = ArrayList<CadTriangle>(projectedTris.toInt())
        if (keepOriginal) {
            combined.addAll(mesh.triangles)
        }
        // Reflection flips handedness (det = -1), so swap v1 and v2 to preserve outward normals.
        for (tri in mesh.triangles) {
            val a = reflect(tri.v0)
            val b = reflect(tri.v2)
            val c = reflect(tri.v1)
            val n = (b - a).cross(c - a).normalized()
            combined.add(CadTriangle(a, b, c, n))
        }
        return packTriangles(combined, resultId, resultName, colorHex)
    }

    fun linearPattern(
        mesh: CadMesh,
        axis: String,
        count: Int,
        spacingUnits: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (mesh.triangles.isEmpty()) return null
        val safeCount = count.coerceIn(1, 16)
        val projectedTris = mesh.triangles.size.toLong() * safeCount
        requireWithinTriangleBudget(projectedTris, "Linear array (x$safeCount)")
        val dir = when (axis.uppercase()) {
            "Y" -> Vec3.UNIT_Y
            "Z" -> Vec3.UNIT_Z
            else -> Vec3.UNIT_X
        }
        val combined = ArrayList<CadTriangle>(projectedTris.toInt())
        for (i in 0 until safeCount) {
            val delta = dir * (spacingUnits * i)
            for (tri in mesh.triangles) {
                combined.add(
                    CadTriangle(
                        v0 = tri.v0 + delta,
                        v1 = tri.v1 + delta,
                        v2 = tri.v2 + delta,
                        normal = tri.normal,
                    )
                )
            }
        }
        return packTriangles(combined, resultId, resultName, colorHex, "Linear array")
    }

    fun circularPattern(
        mesh: CadMesh,
        axis: String,
        count: Int,
        totalAngleDeg: Float = 360f,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (mesh.triangles.isEmpty()) return null
        val safeCount = count.coerceIn(1, 20)
        val projectedTris = mesh.triangles.size.toLong() * safeCount
        requireWithinTriangleBudget(projectedTris, "Circular array (x$safeCount)")
        val stepRad = if (safeCount <= 1) {
            0f
        } else if (abs(totalAngleDeg) >= 359.5f) {
            (2.0 * PI / safeCount).toFloat()
        } else {
            ((totalAngleDeg * PI / 180.0) / (safeCount - 1)).toFloat()
        }

        val normAxis = axis.uppercase()
        fun rotate(p: Vec3, rad: Float): Vec3 {
            val c = cos(rad)
            val s = sin(rad)
            return when (normAxis) {
                "X" -> Vec3(p.x, p.y * c - p.z * s, p.y * s + p.z * c)
                "Z" -> Vec3(p.x * c - p.y * s, p.x * s + p.y * c, p.z)
                else -> Vec3(p.x * c + p.z * s, p.y, -p.x * s + p.z * c)
            }
        }

        val combined = ArrayList<CadTriangle>(projectedTris.toInt())
        for (i in 0 until safeCount) {
            val rad = stepRad * i
            for (tri in mesh.triangles) {
                val a = rotate(tri.v0, rad)
                val b = rotate(tri.v1, rad)
                val c = rotate(tri.v2, rad)
                combined.add(CadTriangle(a, b, c, (b - a).cross(c - a).normalized()))
            }
        }
        return packTriangles(combined, resultId, resultName, colorHex, "Circular array")
    }

    fun hollowShell(
        mesh: CadMesh,
        wallThicknessUnits: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (mesh.triangles.isEmpty()) return null
        requireWithinTriangleBudget(mesh.triangles.size.toLong() * 2L, "Hollow shell")
        val ext = mesh.boundsMax - mesh.boundsMin
        val minExtent = min(ext.x, min(ext.y, ext.z)).coerceAtLeast(0.1f)
        val safeWall = wallThicknessUnits.coerceIn(0.03f, minExtent * 0.42f)

        val welded = ManifoldRpcCodec.weldMeshVertices(mesh) ?: return null
        val vertCount = welded.vertices.size / 3
        val sumNx = DoubleArray(vertCount)
        val sumNy = DoubleArray(vertCount)
        val sumNz = DoubleArray(vertCount)
        val idxs = welded.indices
        val verts = welded.vertices

        fun normalKey(n: Vec3): String {
            fun q(v: Float) = kotlin.math.round(v * 10000f).toInt()
            return "${q(n.x)}|${q(n.y)}|${q(n.z)}"
        }
        val seenNormals = Array(vertCount) { HashSet<String>() }
        val uniqueNormals = Array(vertCount) { ArrayList<Vec3>() }

        var t = 0
        while (t + 2 < idxs.size) {
            val i0 = idxs[t]
            val i1 = idxs[t + 1]
            val i2 = idxs[t + 2]
            val a = Vec3(verts[i0 * 3], verts[i0 * 3 + 1], verts[i0 * 3 + 2])
            val b = Vec3(verts[i1 * 3], verts[i1 * 3 + 1], verts[i1 * 3 + 2])
            val c = Vec3(verts[i2 * 3], verts[i2 * 3 + 1], verts[i2 * 3 + 2])
            val n = (b - a).cross(c - a).normalized()
            val key = normalKey(n)
            for (idx in intArrayOf(i0, i1, i2)) {
                if (seenNormals[idx].add(key)) {
                    sumNx[idx] += n.x; sumNy[idx] += n.y; sumNz[idx] += n.z
                    uniqueNormals[idx].add(n)
                }
            }
            t += 3
        }

        val dirs = Array(vertCount) { i ->
            val n = Vec3(sumNx[i].toFloat(), sumNy[i].toFloat(), sumNz[i].toFloat())
            if (n.lengthSquared() > 1e-8f) n.normalized() else Vec3(0f, 0f, 0f)
        }
        // Scale each vertex offset by 1 / min(dot(averageNormal, faceNormal)) so every
        // adjacent face moves inward by safeWall, matching the Node/WebView kernel.
        val minDot = FloatArray(vertCount) { Float.POSITIVE_INFINITY }
        for (i in 0 until vertCount) {
            if (dirs[i].lengthSquared() > 1e-8f) {
                for (n in uniqueNormals[i]) {
                    val dot = dirs[i].dot(n)
                    if (dot < minDot[i]) minDot[i] = dot
                }
            }
        }

        val insetPts = ArrayList<Vec3>(vertCount)
        for (i in 0 until vertCount) {
            val p = Vec3(verts[i * 3], verts[i * 3 + 1], verts[i * 3 + 2])
            val dir = dirs[i]
            val dot = minDot[i]
            val shifted = if (dir.lengthSquared() > 1e-8f && dot > 0.05f) {
                p - dir * (safeWall / dot)
            } else {
                val center = mesh.center
                center + (p - center) * 0.7f
            }
            insetPts.add(shifted)
        }

        val innerTris = ArrayList<CadTriangle>(idxs.size / 3)
        t = 0
        while (t + 2 < idxs.size) {
            val a = insetPts[idxs[t]]
            val b = insetPts[idxs[t + 1]]
            val c = insetPts[idxs[t + 2]]
            val cross = (b - a).cross(c - a)
            val len = cross.length()
            if (len > 1e-6f) {
                innerTris.add(CadTriangle(a, b, c, cross / len))
            }
            t += 3
        }

        val innerMesh = buildTempCadMesh(innerTris)
        val innerVol = CadKernelMath.signedVolumeMm3(innerMesh)
        val outerVol = CadKernelMath.signedVolumeMm3(mesh)
        if (innerTris.isNotEmpty() && innerVol > 1e-3f && innerVol < outerVol * 0.96f) {
            // Check whether inner cavity stays strictly inside outer bounds to avoid BSP overhead
            val strictlyInside = innerMesh.boundsMin.x > mesh.boundsMin.x + 1e-3f &&
                innerMesh.boundsMin.y > mesh.boundsMin.y + 1e-3f &&
                innerMesh.boundsMin.z > mesh.boundsMin.z + 1e-3f &&
                innerMesh.boundsMax.x < mesh.boundsMax.x - 1e-3f &&
                innerMesh.boundsMax.y < mesh.boundsMax.y - 1e-3f &&
                innerMesh.boundsMax.z < mesh.boundsMax.z - 1e-3f

            if (strictlyInside) {
                val combined = ArrayList<CadTriangle>(mesh.triangles.size + innerTris.size)
                combined.addAll(mesh.triangles)
                for (tri in innerTris) {
                    // Reverse winding so inner cavity wall faces inward (reducing enclosed volume)
                    combined.add(CadTriangle(tri.v0, tri.v2, tri.v1, -tri.normal))
                }
                return packTriangles(combined, resultId, resultName, colorHex)
            }

            val csgResult = try {
                CsgSolver.execute(mesh, innerMesh, BooleanOperation.DIFFERENCE, resultId, resultName, colorHex)
            } catch (_: KernelLimitException) {
                null
            }
            if (csgResult != null) return csgResult
        }

        // Scaled cavity fallback centered around mesh.center
        val center = mesh.center
        val sx = ((ext.x - safeWall * 2f) / ext.x).coerceIn(0.25f, 0.95f)
        val sy = ((ext.y - safeWall * 2f) / ext.y).coerceIn(0.25f, 0.95f)
        val sz = ((ext.z - safeWall * 2f) / ext.z).coerceIn(0.25f, 0.95f)
        val scaledInner = mesh.triangles.map { tri ->
            fun sc(p: Vec3) = Vec3(
                center.x + (p.x - center.x) * sx,
                center.y + (p.y - center.y) * sy,
                center.z + (p.z - center.z) * sz,
            )
            val a = sc(tri.v0)
            val b = sc(tri.v2)
            val c = sc(tri.v1)
            CadTriangle(a, b, c, (b - a).cross(c - a).normalized())
        }
        val combined = ArrayList<CadTriangle>(mesh.triangles.size + scaledInner.size)
        combined.addAll(mesh.triangles)
        combined.addAll(scaledInner)
        return packTriangles(combined, resultId, resultName, colorHex)
    }

    fun planarSplit(
        mesh: CadMesh,
        normal: Vec3,
        offsetUnits: Float,
        resultIdPos: String,
        resultIdNeg: String,
        baseName: String,
        colorHex: Long,
    ): Pair<CadObjectDescriptor, CadObjectDescriptor>? {
        if (mesh.triangles.isEmpty()) return null
        val n = normal.normalized()
        val ref = if (abs(n.y) < 0.9f) Vec3.UNIT_Y else Vec3.UNIT_X
        val uAxis = ref.cross(n).normalized()
        val vAxis = n.cross(uAxis).normalized()
        val planeOrigin = n * offsetUnits

        fun to2D(p: Vec3): Vec2 {
            val d = p - planeOrigin
            return Vec2(d.dot(uAxis), d.dot(vAxis))
        }

        fun to3D(uv: Vec2): Vec3 = planeOrigin + uAxis * uv.u + vAxis * uv.v

        val posTris = ArrayList<CadTriangle>(mesh.triangles.size)
        val negTris = ArrayList<CadTriangle>(mesh.triangles.size)
        val capSegs2D = ArrayList<Pair<Vec2, Vec2>>()

        for (tri in mesh.triangles) {
            val verts = arrayOf(tri.v0, tri.v1, tri.v2)
            val d = FloatArray(3) { i -> verts[i].dot(n) - offsetUnits }
            val posCount = d.count { it >= -PLANE_EPS }
            val negCount = d.count { it <= PLANE_EPS }

            when {
                posCount == 3 && negCount < 3 -> posTris.add(tri)
                negCount == 3 && posCount < 3 -> negTris.add(tri)
                posCount == 3 && negCount == 3 -> {
                    // Coplanar with split plane
                    if (tri.normal.dot(n) >= 0f) posTris.add(tri) else negTris.add(tri)
                }
                else -> {
                    val fVerts = ArrayList<Vec3>(4)
                    val bVerts = ArrayList<Vec3>(4)
                    var enterPt: Vec3? = null
                    var exitPt: Vec3? = null

                    for (i in 0 until 3) {
                        val j = (i + 1) % 3
                        val vi = verts[i]
                        val vj = verts[j]
                        val di = d[i]
                        val dj = d[j]
                        if (di >= -PLANE_EPS) appendDistinct3D(fVerts, vi)
                        if (di <= PLANE_EPS) appendDistinct3D(bVerts, vi)

                        if ((di < -PLANE_EPS && dj > PLANE_EPS) || (di > PLANE_EPS && dj < -PLANE_EPS)) {
                            val t = (di / (di - dj)).coerceIn(0f, 1f)
                            val hit = vi.lerp(vj, t)
                            appendDistinct3D(fVerts, hit)
                            appendDistinct3D(bVerts, hit)
                            if (di < 0f && dj > 0f) enterPt = hit else exitPt = hit
                        }
                    }

                    trimClosing3D(fVerts)
                    trimClosing3D(bVerts)

                    if (fVerts.size >= 3) {
                        for (k in 1 until fVerts.size - 1) {
                            addValidTri(posTris, fVerts[0], fVerts[k], fVerts[k + 1])
                        }
                    }
                    if (bVerts.size >= 3) {
                        for (k in 1 until bVerts.size - 1) {
                            addValidTri(negTris, bVerts[0], bVerts[k], bVerts[k + 1])
                        }
                    }

                    if (enterPt != null && exitPt != null && (enterPt - exitPt).lengthSquared() > 1e-10f) {
                        // Front polygon contains edge (exitPt -> enterPt), so posHalf cap needs (enterPt -> exitPt).
                        capSegs2D.add(to2D(enterPt) to to2D(exitPt))
                    } else if (fVerts.size >= 3 && bVerts.size >= 3) {
                        val onPlane = fVerts.filter { abs(it.dot(n) - offsetUnits) <= PLANE_EPS * 2f }
                        if (onPlane.size >= 2 && (onPlane[0] - onPlane[1]).lengthSquared() > 1e-10f) {
                            val a2 = to2D(onPlane[0])
                            val b2 = to2D(onPlane[1])
                            val edgeDir = (onPlane[1] - onPlane[0]).cross(tri.normal)
                            if (edgeDir.dot(n) >= 0f) {
                                capSegs2D.add(a2 to b2)
                            } else {
                                capSegs2D.add(b2 to a2)
                            }
                        }
                    }
                }
            }
        }

        if (posTris.isEmpty() || negTris.isEmpty()) return null

        val loops2D = chainDirectedSegments2D(capSegs2D)
        if (loops2D.isNotEmpty()) {
            // Compute containment depth to handle nested island/hole loops accurately
            val areas = loops2D.map { abs(EarcutTriangulator.signedArea(it)) }
            val outers = mutableListOf<List<Vec2>>()
            val holes = mutableListOf<List<Vec2>>()
            for (i in loops2D.indices) {
                val loop = loops2D[i]
                val testPt = loop[0]
                var depth = 0
                for (j in loops2D.indices) {
                    if (i != j && areas[j] > areas[i] && PolyBool2D.pointInPolygon(testPt, loops2D[j])) {
                        depth++
                    }
                }
                if (depth % 2 == 0) outers.add(PolyBool2D.ensureCcw(loop))
                else holes.add(PolyBool2D.ensureCw(loop))
            }

            for (outer in outers) {
                val enclosedHoles = holes.filter { h ->
                    h.isNotEmpty() && PolyBool2D.pointInPolygon(h.first(), outer)
                }
                val (pts2D, capIdx) = EarcutTriangulator.triangulateWithHoles(outer, enclosedHoles)
                var k = 0
                while (k + 2 < capIdx.size) {
                    val p0 = to3D(pts2D[capIdx[k]])
                    val p1 = to3D(pts2D[capIdx[k + 1]])
                    val p2 = to3D(pts2D[capIdx[k + 2]])
                    val rawNorm = (p1 - p0).cross(p2 - p0)
                    if (rawNorm.lengthSquared() > 1e-10f) {
                        // posHalf cap must point in -n; negHalf cap must point in +n
                        if (rawNorm.dot(n) < 0f) {
                            addValidTri(posTris, p0, p1, p2)
                            addValidTri(negTris, p0, p2, p1)
                        } else {
                            addValidTri(posTris, p0, p2, p1)
                            addValidTri(negTris, p0, p1, p2)
                        }
                    }
                    k += 3
                }
            }
        }

        val descPos = packTriangles(posTris, resultIdPos, "$baseName (+)", colorHex) ?: return null
        val descNeg = packTriangles(negTris, resultIdNeg, "$baseName (-)", colorHex) ?: return null
        return descPos to descNeg
    }

    fun smoothRefine(
        mesh: CadMesh,
        subdivisions: Int = 1,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        if (mesh.triangles.isEmpty()) return null
        val welded = ManifoldRpcCodec.weldMeshVertices(mesh) ?: return null

        var verts = ArrayList<Vec3>(welded.vertices.size / 3).apply {
            var i = 0
            while (i + 2 < welded.vertices.size) {
                add(Vec3(welded.vertices[i], welded.vertices[i + 1], welded.vertices[i + 2]))
                i += 3
            }
        }
        var tris = ArrayList<Triple<Int, Int, Int>>(welded.indices.size / 3).apply {
            var i = 0
            while (i + 2 < welded.indices.size) {
                add(Triple(welded.indices[i], welded.indices[i + 1], welded.indices[i + 2]))
                i += 3
            }
        }

        val steps = subdivisions.coerceIn(1, 2)
        var projectedTris = tris.size.toLong()
        repeat(steps) { projectedTris *= 4L }
        requireWithinTriangleBudget(projectedTris, "Smooth/Refine (x$steps)")

        repeat(steps) {
            val edgeMid = HashMap<Long, Int>(tris.size * 2)
            fun edgeKey(a: Int, b: Int): Long {
                val lo = min(a, b).toLong()
                val hi = max(a, b).toLong()
                return (lo shl 32) or (hi and 0xFFFFFFFFL)
            }

            fun getMid(a: Int, b: Int): Int = edgeMid.getOrPut(edgeKey(a, b)) {
                verts.add((verts[a] + verts[b]) * 0.5f)
                verts.lastIndex
            }

            val nextTris = ArrayList<Triple<Int, Int, Int>>(tris.size * 4)
            for ((a, b, c) in tris) {
                val ab = getMid(a, b)
                val bc = getMid(b, c)
                val ca = getMid(c, a)
                nextTris.add(Triple(a, ab, ca))
                nextTris.add(Triple(ab, b, bc))
                nextTris.add(Triple(ca, bc, c))
                nextTris.add(Triple(ab, bc, ca))
            }

            // Two-pass Taubin smoothing (shrink + slight inflate) preserves manifold volume cleanly
            val neighbors = Array<HashSet<Int>>(verts.size) { HashSet() }
            for ((a, b, c) in nextTris) {
                neighbors[a].add(b); neighbors[a].add(c)
                neighbors[b].add(a); neighbors[b].add(c)
                neighbors[c].add(a); neighbors[c].add(b)
            }
            fun smoothPass(src: List<Vec3>, lambda: Float): ArrayList<Vec3> {
                val out = ArrayList<Vec3>(src.size)
                for (i in src.indices) {
                    val nb = neighbors[i]
                    if (nb.isEmpty()) {
                        out.add(src[i])
                    } else {
                        var sum = Vec3.ZERO
                        for (j in nb) sum += src[j]
                        val avg = sum / nb.size.toFloat()
                        out.add(src[i] + (avg - src[i]) * lambda)
                    }
                }
                return out
            }
            verts = smoothPass(verts, 0.35f)
            verts = smoothPass(verts, -0.32f)
            tris = nextTris
        }

        val outTris = ArrayList<CadTriangle>(tris.size)
        for ((a, b, c) in tris) {
            addValidTri(outTris, verts[a], verts[b], verts[c])
        }
        return packTriangles(outTris, resultId, resultName, colorHex)
    }

    fun convexHull(
        meshes: List<CadMesh>,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? {
        val uniqueMap = LinkedHashMap<Triple<Int, Int, Int>, Vec3>()
        for (mesh in meshes) {
            for (tri in mesh.triangles) {
                for (v in arrayOf(tri.v0, tri.v1, tri.v2)) {
                    val key = Triple(
                        (v.x * 1000f).roundToInt(),
                        (v.y * 1000f).roundToInt(),
                        (v.z * 1000f).roundToInt(),
                    )
                    uniqueMap.putIfAbsent(key, v)
                }
            }
        }
        val pts = uniqueMap.values.toList()
        if (pts.size < 4) return null

        val hullTris = computeIncrementalHull3D(pts) ?: return null
        return packTriangles(hullTris, resultId, resultName, colorHex)
    }

    private fun computeIncrementalHull3D(points: List<Vec3>): List<CadTriangle>? {
        val sample = if (points.size > 320) {
            val step = (points.size / 320).coerceAtLeast(1)
            points.filterIndexed { idx, _ -> idx % step == 0 }
        } else {
            points
        }
        if (sample.size < 4) return null

        // 1. Build initial non-degenerate tetrahedron
        val i0 = sample.indices.minByOrNull { sample[it].x } ?: 0
        val p0 = sample[i0]
        val i1 = sample.indices.maxByOrNull { (sample[it] - p0).lengthSquared() } ?: return null
        val p1 = sample[i1]
        if ((p1 - p0).lengthSquared() < 1e-8f) return null

        val edge01 = p1 - p0
        val i2 = sample.indices.maxByOrNull { (sample[it] - p0).cross(edge01).lengthSquared() } ?: return null
        val p2 = sample[i2]
        val planeNorm = (p1 - p0).cross(p2 - p0)
        if (planeNorm.lengthSquared() < 1e-8f) return null
        val unitPlaneN = planeNorm.normalized()

        val i3 = sample.indices.maxByOrNull { abs((sample[it] - p0).dot(unitPlaneN)) } ?: return null
        val p3 = sample[i3]
        if (abs((p3 - p0).dot(unitPlaneN)) < 1e-4f) return null

        data class Face(val a: Int, val b: Int, val c: Int) {
            fun normal(pts: List<Vec3>): Vec3 = (pts[b] - pts[a]).cross(pts[c] - pts[a]).normalized()
            fun dist(pts: List<Vec3>, p: Vec3): Float = normal(pts).dot(p - pts[a])
        }

        val faces = mutableListOf<Face>()
        if ((p3 - p0).dot(unitPlaneN) > 0f) {
            // p3 is in front of (p0,p1,p2) -> flip base to face away from p3
            faces.add(Face(i0, i2, i1))
            faces.add(Face(i0, i1, i3))
            faces.add(Face(i1, i2, i3))
            faces.add(Face(i2, i0, i3))
        } else {
            faces.add(Face(i0, i1, i2))
            faces.add(Face(i0, i3, i1))
            faces.add(Face(i1, i3, i2))
            faces.add(Face(i2, i3, i0))
        }

        for (pi in sample.indices) {
            if (pi == i0 || pi == i1 || pi == i2 || pi == i3) continue
            val p = sample[pi]
            val visible = faces.filter { it.dist(sample, p) > 1e-5f }
            if (visible.isEmpty()) continue

            val horizonCount = LinkedHashMap<Pair<Int, Int>, Int>()
            for (vf in visible) {
                val edges = arrayOf(vf.a to vf.b, vf.b to vf.c, vf.c to vf.a)
                for ((u, v) in edges) {
                    val rev = v to u
                    if (horizonCount.containsKey(rev)) {
                        horizonCount.remove(rev)
                    } else {
                        horizonCount[u to v] = 1
                    }
                }
            }
            faces.removeAll(visible)
            for ((u, v) in horizonCount.keys) {
                faces.add(Face(u, v, pi))
            }
        }

        val out = ArrayList<CadTriangle>(faces.size)
        for (f in faces) {
            addValidTri(out, sample[f.a], sample[f.b], sample[f.c])
        }
        return out.takeIf { it.isNotEmpty() }
    }

    internal fun packTriangles(
        triangles: List<CadTriangle>,
        resultId: String,
        resultName: String,
        colorHex: Long,
        operationLabel: String = "Solid modifier",
    ): CadObjectDescriptor? {
        if (triangles.isEmpty()) return null
        requireWithinTriangleBudget(triangles.size.toLong(), operationLabel)
        val welded = ManifoldRpcCodec.weldMeshVertices(buildTempCadMesh(triangles)) ?: return null
        return ManifoldRpcCodec.packCsgDescriptor(
            vertices = welded.vertices,
            indices = welded.indices,
            resultId = resultId,
            resultName = resultName,
            colorHex = colorHex,
        )
    }

    private fun buildTempCadMesh(triangles: List<CadTriangle>): CadMesh {
        var bMin = Vec3(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        var bMax = Vec3(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (tri in triangles) {
            bMin = Vec3.min(bMin, Vec3.min(tri.v0, Vec3.min(tri.v1, tri.v2)))
            bMax = Vec3.max(bMax, Vec3.max(tri.v0, Vec3.max(tri.v1, tri.v2)))
        }
        if (!bMin.x.isFinite()) {
            bMin = Vec3.ZERO
            bMax = Vec3.ZERO
        }
        return CadMesh(triangles, emptyList(), bMin, bMax)
    }

    private fun addValidTri(out: MutableList<CadTriangle>, v0: Vec3, v1: Vec3, v2: Vec3) {
        val cross = (v1 - v0).cross(v2 - v0)
        val len = cross.length()
        if (len > 1e-6f) {
            out.add(CadTriangle(v0, v1, v2, cross / len))
        }
    }

    private fun appendDistinct3D(list: MutableList<Vec3>, v: Vec3) {
        val last = list.lastOrNull()
        if (last == null || (v - last).lengthSquared() > 1e-10f) {
            list.add(v)
        }
    }

    private fun trimClosing3D(list: MutableList<Vec3>) {
        if (list.size >= 2 && (list.first() - list.last()).lengthSquared() <= 1e-10f) {
            list.removeAt(list.lastIndex)
        }
    }

    private fun chainDirectedSegments2D(segments: List<Pair<Vec2, Vec2>>): List<List<Vec2>> {
        if (segments.isEmpty()) return emptyList()
        val rem = segments.toMutableList()
        val loops = mutableListOf<List<Vec2>>()
        val eps = 2e-3f
        while (rem.isNotEmpty()) {
            val first = rem.removeAt(0)
            val loop = mutableListOf(first.first, first.second)
            var guard = 0
            while (guard++ < segments.size + 4) {
                val tail = loop.last()
                if (loop.size >= 3 && tail.distTo(loop.first()) <= eps) {
                    loop.removeAt(loop.lastIndex)
                    break
                }
                var bestIdx = -1
                var bestD = eps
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
            if (loop.size >= 3 && abs(EarcutTriangulator.signedArea(loop)) > 1e-5f) {
                loops.add(SketchCurveEngine.deduplicateSequential(loop, 1e-4f))
            }
        }
        return loops
    }
}
