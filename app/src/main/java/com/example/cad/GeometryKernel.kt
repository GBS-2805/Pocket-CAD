package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Axis selection for planar CAD section cuts and cross-sectional area inspection.
 */
enum class SectionAxis(val label: String, val normal: Vec3) {
    X("X", Vec3.UNIT_X),
    Y("Y", Vec3.UNIT_Y),
    Z("Z", Vec3.UNIT_Z),
}

data class SectionCutResult(
    val axis: SectionAxis,
    val offsetUnits: Float,
    val contours: List<List<Vec3>>,
    val hatchSegments: List<Pair<Vec3, Vec3>>,
    val areaMm2: Float,
)

data class KernelMeshDiagnostics(
    val triangleCount: Int,
    val volumeMm3: Float,
    val surfaceAreaMm2: Float,
    val isWatertight: Boolean,
    val boundsMinMm: Vec3,
    val boundsMaxMm: Vec3,
)

class KernelLimitException(message: String) : IllegalStateException(message)

sealed interface KernelOpOutcome<out T> {
    data class Success<T>(val value: T) : KernelOpOutcome<T>
    data class Failure(val reason: String) : KernelOpOutcome<Nothing>
}

/**
 * Triangle-mesh CAD Geometry Kernel abstraction backed by Manifold 3.5.5 WASM (WebView)
 * and Formia's deterministic Kotlin BSP-CSG mesh kernel fallback so mobile modeling and
 * JVM unit tests run natively. Solids are triangle meshes (no analytic B-Rep/NURBS/STEP).
 */
interface GeometryKernel {
    val engineName: String

    suspend fun booleanOperation(
        meshA: CadMesh,
        meshB: CadMesh,
        operation: BooleanOperation,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor?

    suspend fun hollowShellOperation(
        mesh: CadMesh,
        wallThicknessUnits: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = KotlinDeterministicKernel.hollowShellOperation(
        mesh = mesh,
        wallThicknessUnits = wallThicknessUnits,
        resultId = resultId,
        resultName = resultName,
        colorHex = colorHex,
    )

    suspend fun planarSplitOperation(
        mesh: CadMesh,
        normal: Vec3,
        offsetUnits: Float,
        resultIdPos: String,
        resultIdNeg: String,
        baseName: String,
        colorHex: Long,
    ): Pair<CadObjectDescriptor, CadObjectDescriptor>? = KotlinDeterministicKernel.planarSplitOperation(
        mesh = mesh,
        normal = normal,
        offsetUnits = offsetUnits,
        resultIdPos = resultIdPos,
        resultIdNeg = resultIdNeg,
        baseName = baseName,
        colorHex = colorHex,
    )

    suspend fun smoothRefineOperation(
        mesh: CadMesh,
        subdivisions: Int,
        creaseAngleDeg: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = KotlinDeterministicKernel.smoothRefineOperation(
        mesh = mesh,
        subdivisions = subdivisions,
        creaseAngleDeg = creaseAngleDeg,
        resultId = resultId,
        resultName = resultName,
        colorHex = colorHex,
    )

    suspend fun convexHullOperation(
        meshes: List<CadMesh>,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = KotlinDeterministicKernel.convexHullOperation(
        meshes = meshes,
        resultId = resultId,
        resultName = resultName,
        colorHex = colorHex,
    )
}

object CadKernelMath {
    const val UNITS_TO_MM = 10f
    const val MM_TO_UNITS = 0.1f

    /**
     * Exact dihedral crease threshold: 30 degrees -> cos(30°) ≈ 0.8660254f.
     */
    const val CREASE_ANGLE_COS_30_DEG = 0.8660254f

    /**
     * Sagitta chordal tolerance tessellation count:
     * n = clamp(round(pi / acos(1 - t / r)), 8, 256)
     * Default t = 0.01 mm matches Formia acceptance benchmark (for r = 12 mm, n = 77).
     */
    fun sagittaSegments(radiusMm: Float, toleranceMm: Float = 0.01f): Int {
        val safeR = max(radiusMm, 0.25f).toDouble()
        val safeT = toleranceMm.toDouble().coerceIn(0.001, safeR * 0.45)
        val ratio = (1.0 - safeT / safeR).coerceIn(-0.999999, 0.9999999)
        val angle = acos(ratio).coerceAtLeast(1e-4)
        return (PI / angle).roundToInt().coerceIn(8, 256)
    }

    /**
     * Computes exact signed volume in mm³ via divergence theorem sum of signed tetrahedra.
     * Input [mesh] vertices are in Formia scene units (1 unit = 10 mm).
     */
    fun signedVolumeMm3(mesh: CadMesh): Float {
        var volUnits3 = 0.0
        for (tri in mesh.triangles) {
            val v0 = tri.v0
            val v1 = tri.v1
            val v2 = tri.v2
            val cx = v1.y.toDouble() * v2.z.toDouble() - v1.z.toDouble() * v2.y.toDouble()
            val cy = v1.z.toDouble() * v2.x.toDouble() - v1.x.toDouble() * v2.z.toDouble()
            val cz = v1.x.toDouble() * v2.y.toDouble() - v1.y.toDouble() * v2.x.toDouble()
            volUnits3 += (v0.x * cx + v0.y * cy + v0.z * cz) / 6.0
        }
        return abs(volUnits3 * 1000.0).toFloat()
    }

    fun surfaceAreaMm2(mesh: CadMesh): Float {
        var areaUnits2 = 0.0
        for (tri in mesh.triangles) {
            val e1 = tri.v1 - tri.v0
            val e2 = tri.v2 - tri.v0
            val cross = e1.cross(e2)
            areaUnits2 += 0.5 * sqrt(
                cross.x.toDouble() * cross.x +
                    cross.y.toDouble() * cross.y +
                    cross.z.toDouble() * cross.z
            )
        }
        return (areaUnits2 * 100.0).toFloat()
    }

    /**
     * Validates 2-manifold closedness: every directed edge (a -> b) must have a matching reverse (b -> a),
     * and zero unmatched boundary half-edges may remain.
     */
    fun isWatertight(mesh: CadMesh): Boolean {
        if (mesh.triangles.isEmpty()) return false
        data class DirEdge(val a: Long, val b: Long)

        fun q(v: Vec3): Long {
            val qx = (v.x * 10000f).roundToInt().toLong() and 0x1FFFFFL
            val qy = (v.y * 10000f).roundToInt().toLong() and 0x1FFFFFL
            val qz = (v.z * 10000f).roundToInt().toLong() and 0x1FFFFFL
            return (qx shl 42) or (qy shl 21) or qz
        }

        val halfEdges = HashMap<DirEdge, Int>(mesh.triangles.size * 3)
        for (tri in mesh.triangles) {
            val a = q(tri.v0)
            val b = q(tri.v1)
            val c = q(tri.v2)
            if (a == b || b == c || c == a) continue
            val pairs = arrayOf(DirEdge(a, b), DirEdge(b, c), DirEdge(c, a))
            for (e in pairs) {
                halfEdges[e] = (halfEdges[e] ?: 0) + 1
            }
        }
        if (halfEdges.isEmpty()) return false
        for ((edge, count) in halfEdges) {
            val rev = DirEdge(edge.b, edge.a)
            if (halfEdges[rev] != count) return false
        }
        return true
    }

    fun inspectMesh(mesh: CadMesh): KernelMeshDiagnostics {
        return KernelMeshDiagnostics(
            triangleCount = mesh.triangles.size,
            volumeMm3 = signedVolumeMm3(mesh),
            surfaceAreaMm2 = surfaceAreaMm2(mesh),
            isWatertight = isWatertight(mesh),
            boundsMinMm = mesh.boundsMin * UNITS_TO_MM,
            boundsMaxMm = mesh.boundsMax * UNITS_TO_MM,
        )
    }

    fun inspectScene(
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): KernelMeshDiagnostics {
        val byId = objects.associateBy { it.objId }
        val visibleMeshes = objects
            .filter { it.kind.isGeometryKind && SceneHierarchy.isEffectivelyVisible(it, byId) }
            .mapNotNull { meshes[it.objId]?.takeIf { m -> m.triangles.isNotEmpty() } }

        if (visibleMeshes.isEmpty()) {
            return KernelMeshDiagnostics(0, 0f, 0f, false, Vec3.ZERO, Vec3.ZERO)
        }

        var tris = 0
        var vol = 0f
        var area = 0f
        var watertight = true
        var bMin = Vec3(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        var bMax = Vec3(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)

        for (m in visibleMeshes) {
            tris += m.triangles.size
            vol += signedVolumeMm3(m)
            area += surfaceAreaMm2(m)
            if (!isWatertight(m)) watertight = false
            bMin = Vec3.min(bMin, m.boundsMin * UNITS_TO_MM)
            bMax = Vec3.max(bMax, m.boundsMax * UNITS_TO_MM)
        }
        return KernelMeshDiagnostics(tris, vol, area, watertight, bMin, bMax)
    }

    /**
     * Builds the exact canonical cylinder geometry using n-gon polygonal caps (4n - 4 triangles)
     * so radial sagitta tessellation n=77 yields exact 304 triangles (15,284 bytes binary STL).
     */
    fun buildPrecisionCylinderTriangles(
        radiusUnits: Float,
        heightUnits: Float,
        radialSegments: Int,
    ): List<CadTriangle> {
        val n = radialSegments.coerceIn(8, 256)
        val hy = heightUnits * 0.5f
        val tris = ArrayList<CadTriangle>(4 * n - 4)
        val bottom = ArrayList<Vec3>(n)
        val top = ArrayList<Vec3>(n)
        for (i in 0 until n) {
            val theta = (i.toFloat() / n) * (2f * PI.toFloat())
            val x = cos(theta) * radiusUnits
            val z = sin(theta) * radiusUnits
            bottom.add(Vec3(x, -hy, z))
            top.add(Vec3(x, hy, z))
        }
        // Side band (2n triangles)
        for (i in 0 until n) {
            val next = (i + 1) % n
            addValidTri(tris, bottom[next], bottom[i], top[i])
            addValidTri(tris, bottom[next], top[i], top[next])
        }
        // Planar polygon caps without redundant hub vertex -> (n - 2) triangles per cap
        for (i in 1 until n - 1) {
            addValidTri(tris, bottom[0], bottom[i], bottom[i + 1])
            addValidTri(tris, top[0], top[i + 1], top[i])
        }
        return tris
    }

    private fun addValidTri(out: MutableList<CadTriangle>, v0: Vec3, v1: Vec3, v2: Vec3) {
        val cross = (v1 - v0).cross(v2 - v0)
        val len = cross.length()
        if (len > 1e-7f) {
            out.add(CadTriangle(v0, v1, v2, cross / len))
        }
    }
}

object KotlinDeterministicKernel : GeometryKernel {
    override val engineName: String = "Formia Deterministic Kernel (MIT/ISC/BSD-2)"

    override suspend fun booleanOperation(
        meshA: CadMesh,
        meshB: CadMesh,
        operation: BooleanOperation,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = CsgSolver.execute(
        meshA = meshA,
        meshB = meshB,
        operation = operation,
        resultId = resultId,
        resultName = resultName,
        colorHex = colorHex,
    )

    override suspend fun hollowShellOperation(
        mesh: CadMesh,
        wallThicknessUnits: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = IndustrialModifiers.hollowShell(
        mesh = mesh,
        wallThicknessUnits = wallThicknessUnits,
        resultId = resultId,
        resultName = resultName,
        colorHex = colorHex,
    )

    override suspend fun planarSplitOperation(
        mesh: CadMesh,
        normal: Vec3,
        offsetUnits: Float,
        resultIdPos: String,
        resultIdNeg: String,
        baseName: String,
        colorHex: Long,
    ): Pair<CadObjectDescriptor, CadObjectDescriptor>? = IndustrialModifiers.planarSplit(
        mesh = mesh,
        normal = normal,
        offsetUnits = offsetUnits,
        resultIdPos = resultIdPos,
        resultIdNeg = resultIdNeg,
        baseName = baseName,
        colorHex = colorHex,
    )

    override suspend fun smoothRefineOperation(
        mesh: CadMesh,
        subdivisions: Int,
        creaseAngleDeg: Float,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = IndustrialModifiers.smoothRefine(
        mesh = mesh,
        subdivisions = subdivisions,
        resultId = resultId,
        resultName = resultName,
        colorHex = colorHex,
    )

    override suspend fun convexHullOperation(
        meshes: List<CadMesh>,
        resultId: String,
        resultName: String,
        colorHex: Long,
    ): CadObjectDescriptor? = IndustrialModifiers.convexHull(
        meshes = meshes,
        resultId = resultId,
        resultName = resultName,
        colorHex = colorHex,
    )
}

/**
 * Slices visible CAD solids with an analytical plane, extracts closed 2D contours,
 * calculates cross-section area in mm², and generates 45° diagonal technical CAD hatching.
 */
object SectionCutter {

    fun slice(
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
        axis: SectionAxis,
        offsetUnits: Float,
        hatchSpacingUnits: Float = 0.28f,
    ): SectionCutResult {
        val byId = objects.associateBy { it.objId }
        val normal = axis.normal
        val rawSegs = ArrayList<Pair<Vec3, Vec3>>(128)

        for (obj in objects) {
            if (!obj.kind.isGeometryKind || !SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = meshes[obj.objId] ?: continue
            if (mesh.triangles.isEmpty()) continue

            for (tri in mesh.triangles) {
                val d0 = tri.v0.dot(normal) - offsetUnits
                val d1 = tri.v1.dot(normal) - offsetUnits
                val d2 = tri.v2.dot(normal) - offsetUnits
                val pts = ArrayList<Vec3>(2)
                intersectEdge(tri.v0, tri.v1, d0, d1)?.let { pts.add(it) }
                intersectEdge(tri.v1, tri.v2, d1, d2)?.let { pts.add(it) }
                intersectEdge(tri.v2, tri.v0, d2, d0)?.let { pts.add(it) }
                if (pts.size >= 2 && (pts[0] - pts[1]).length() > 1e-4f) {
                    rawSegs.add(pts[0] to pts[1])
                }
            }
        }

        if (rawSegs.isEmpty()) {
            return SectionCutResult(axis, offsetUnits, emptyList(), emptyList(), 0f)
        }

        val loops2D = chainUnorderedSegments(rawSegs.map { (a, b) -> to2D(a, axis) to to2D(b, axis) })
        var totalAreaUnits2 = 0f
        val hatchSegs3D = ArrayList<Pair<Vec3, Vec3>>()

        if (loops2D.isNotEmpty()) {
            var minU = Float.POSITIVE_INFINITY
            var maxU = Float.NEGATIVE_INFINITY
            var minV = Float.POSITIVE_INFINITY
            var maxV = Float.NEGATIVE_INFINITY

            val signedAreas = loops2D.map { abs(EarcutTriangulator.signedArea(it)) }
            for (i in loops2D.indices) {
                val loop = loops2D[i]
                val testPt = if (loop.size >= 2) {
                    Vec2((loop[0].u + loop[1].u) * 0.5f, (loop[0].v + loop[1].v) * 0.5f)
                } else {
                    loop[0]
                }
                var depth = 0
                for (j in loops2D.indices) {
                    if (i == j) continue
                    if (signedAreas[j] > signedAreas[i] && PolyBool2D.pointInPolygon(testPt, loops2D[j])) {
                        depth++
                    }
                }
                totalAreaUnits2 += if (depth % 2 == 0) signedAreas[i] else -signedAreas[i]
                for (p in loop) {
                    minU = min(minU, p.u)
                    maxU = max(maxU, p.u)
                    minV = min(minV, p.v)
                    maxV = max(maxV, p.v)
                }
            }
            totalAreaUnits2 = max(0f, totalAreaUnits2)

            // Generate 45-degree technical hatching along diagonal c = u - v
            val step = (hatchSpacingUnits * sqrt(2f)).coerceAtLeast(0.12f)
            val cMin = (minU - maxV) - step
            val cMax = (maxU - minV) + step
            var c = cMin
            var hatchGuard = 0
            while (c <= cMax && hatchGuard++ < 220) {
                // Line v = u - c => intersections with all contour edges
                val hitsT = ArrayList<Float>()
                for (loop in loops2D) {
                    for (i in loop.indices) {
                        val a = loop[i]
                        val b = loop[(i + 1) % loop.size]
                        val fa = a.u - a.v - c
                        val fb = b.u - b.v - c
                        if ((fa <= 0f && fb > 0f) || (fb <= 0f && fa > 0f)) {
                            val t = fa / (fa - fb)
                            val uHit = a.u + t * (b.u - a.u)
                            hitsT.add(uHit)
                        }
                    }
                }
                hitsT.sort()
                var k = 0
                while (k + 1 < hitsT.size) {
                    val u0 = hitsT[k]
                    val u1 = hitsT[k + 1]
                    if (abs(u1 - u0) > 1e-3f) {
                        val p0 = to3D(Vec2(u0, u0 - c), axis, offsetUnits)
                        val p1 = to3D(Vec2(u1, u1 - c), axis, offsetUnits)
                        hatchSegs3D.add(p0 to p1)
                    }
                    k += 2
                }
                c += step
            }
        }

        val contours3D = loops2D.map { loop -> loop.map { uv -> to3D(uv, axis, offsetUnits) } }
        return SectionCutResult(
            axis = axis,
            offsetUnits = offsetUnits,
            contours = contours3D,
            hatchSegments = hatchSegs3D,
            areaMm2 = totalAreaUnits2 * 100f,
        )
    }

    private fun intersectEdge(a: Vec3, b: Vec3, da: Float, db: Float): Vec3? {
        if ((da <= 0f && db > 0f) || (db <= 0f && da > 0f)) {
            val t = (da / (da - db)).coerceIn(0f, 1f)
            return a.lerp(b, t)
        }
        return null
    }

    private fun to2D(p: Vec3, axis: SectionAxis): Vec2 = when (axis) {
        SectionAxis.X -> Vec2(p.z, p.y)
        SectionAxis.Y -> Vec2(p.x, p.z)
        SectionAxis.Z -> Vec2(p.x, p.y)
    }

    private fun to3D(uv: Vec2, axis: SectionAxis, offset: Float): Vec3 = when (axis) {
        SectionAxis.X -> Vec3(offset, uv.v, uv.u)
        SectionAxis.Y -> Vec3(uv.u, offset, uv.v)
        SectionAxis.Z -> Vec3(uv.u, uv.v, offset)
    }

    private fun chainUnorderedSegments(segs: List<Pair<Vec2, Vec2>>): List<List<Vec2>> {
        val remaining = segs.toMutableList()
        val loops = mutableListOf<List<Vec2>>()
        val eps = 8e-3f
        while (remaining.isNotEmpty()) {
            val first = remaining.removeAt(0)
            val loop = mutableListOf(first.first, first.second)
            var guard = 0
            while (guard++ < segs.size + 4) {
                val tail = loop.last()
                if (loop.size >= 3 && tail.distTo(loop.first()) <= eps) {
                    loop.removeAt(loop.lastIndex)
                    break
                }
                var bestIdx = -1
                var bestRev = false
                var bestD = eps
                for (i in remaining.indices) {
                    val s = remaining[i]
                    val d0 = s.first.distTo(tail)
                    if (d0 < bestD) {
                        bestD = d0
                        bestIdx = i
                        bestRev = false
                    }
                    val d1 = s.second.distTo(tail)
                    if (d1 < bestD) {
                        bestD = d1
                        bestIdx = i
                        bestRev = true
                    }
                }
                if (bestIdx >= 0) {
                    val seg = remaining.removeAt(bestIdx)
                    loop.add(if (bestRev) seg.first else seg.second)
                } else {
                    break
                }
            }
            if (loop.size >= 3) {
                loops.add(SketchCurveEngine.deduplicateSequential(loop, 1e-4f))
            }
        }
        return loops
    }
}
