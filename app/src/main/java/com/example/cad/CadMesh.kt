package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class CadTriangle(
    val v0: Vec3,
    val v1: Vec3,
    val v2: Vec3,
    val normal: Vec3,
)

data class CadEdge(
    val a: Vec3,
    val b: Vec3,
    val isCrease: Boolean = true,
)

data class CadMesh(
    val triangles: List<CadTriangle>,
    val edges: List<CadEdge>,
    val boundsMin: Vec3,
    val boundsMax: Vec3,
    val sketchLoops: List<List<Vec3>> = emptyList(),
) {
    val center: Vec3
        get() = (boundsMin + boundsMax) * 0.5f
}

object MeshBuilder {

    fun buildMesh(obj: CadObjectDescriptor): CadMesh {
        val pos = Vec3(obj.posX, obj.posY, obj.posZ)
        val rot = Vec3(obj.rotX, obj.rotY, obj.rotZ)
        val scale = Vec3(obj.scaleX, obj.scaleY, obj.scaleZ)

        val localResult = when (obj.kind) {
            CadKind.BOX -> buildBox(
                w = max(0.1f, obj.width),
                h = max(0.1f, obj.height),
                d = max(0.1f, obj.depth),
                chamfer = obj.chamferAmount,
                fillet = obj.filletRadius,
            )
            CadKind.CYLINDER -> buildCylinder(
                radius = max(0.08f, obj.radius),
                height = max(0.1f, obj.height),
                chamfer = obj.chamferAmount,
                fillet = obj.filletRadius,
            )
            CadKind.SPHERE -> buildSphere(radius = max(0.1f, obj.radius))
            CadKind.CONE -> buildCone(
                radius = max(0.1f, obj.radius),
                height = max(0.1f, obj.height),
                chamfer = obj.chamferAmount,
                fillet = obj.filletRadius,
            )
            CadKind.TORUS -> buildTorus(
                majorRadius = max(0.2f, obj.radius),
                tubeRadius = obj.height.coerceIn(0.06f, max(0.12f, obj.radius * 0.45f)),
            )
            CadKind.SKETCH_RECT,
            CadKind.SKETCH_CIRCLE,
            CadKind.SKETCH_POLYLINE,
            CadKind.SKETCH_ARC,
            CadKind.SKETCH_SPLINE ->
                buildSketchOrExtrude(obj)
            CadKind.SKETCH_TEXT -> SurfacingBuilders.buildSketchTextMesh(obj)
            CadKind.REVOLVE -> SurfacingBuilders.buildRevolveMesh(obj)
            CadKind.LOFT -> SurfacingBuilders.buildLoftMesh(obj)
            CadKind.SWEEP -> SurfacingBuilders.buildSweepMesh(obj)
            CadKind.CSG_RESULT -> buildFromBaked(obj)
            CadKind.LIGHT -> {
                val r = 0.28f
                CadMesh(
                    triangles = emptyList(),
                    edges = listOf(
                        CadEdge(Vec3(-r, 0f, 0f), Vec3(r, 0f, 0f), isCrease = true),
                        CadEdge(Vec3(0f, -r, 0f), Vec3(0f, r, 0f), isCrease = true),
                        CadEdge(Vec3(0f, 0f, -r), Vec3(0f, 0f, r), isCrease = true),
                    ),
                    boundsMin = Vec3(-r, -r, -r),
                    boundsMax = Vec3(r, r, r),
                )
            }
            CadKind.GROUP -> return CadMesh(
                triangles = emptyList(),
                edges = emptyList(),
                boundsMin = pos,
                boundsMax = pos,
            )
        }

        val worldTriangles = localResult.triangles.map { tri ->
            val tv0 = CadTransform.transformPoint(tri.v0, pos, rot, scale)
            val tv1 = CadTransform.transformPoint(tri.v1, pos, rot, scale)
            val tv2 = CadTransform.transformPoint(tri.v2, pos, rot, scale)
            val tn = (tv1 - tv0).cross(tv2 - tv0).normalized()
            CadTriangle(tv0, tv1, tv2, tn)
        }

        val worldLoops = localResult.sketchLoops.map { loop ->
            loop.map { p -> CadTransform.transformPoint(p, pos, rot, scale) }
        }

        val worldEdges = if (localResult.edges.isNotEmpty()) {
            localResult.edges.map { edge ->
                CadEdge(
                    a = CadTransform.transformPoint(edge.a, pos, rot, scale),
                    b = CadTransform.transformPoint(edge.b, pos, rot, scale),
                    isCrease = edge.isCrease,
                )
            }
        } else if (worldTriangles.isNotEmpty()) {
            extractCreaseEdges(worldTriangles, creaseAngleCos = CadKernelMath.CREASE_ANGLE_COS_30_DEG)
        } else {
            emptyList()
        }

        var bMin = Vec3(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        var bMax = Vec3(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)

        for (tri in worldTriangles) {
            bMin = Vec3.min(bMin, Vec3.min(tri.v0, Vec3.min(tri.v1, tri.v2)))
            bMax = Vec3.max(bMax, Vec3.max(tri.v0, Vec3.max(tri.v1, tri.v2)))
        }
        for (edge in worldEdges) {
            bMin = Vec3.min(bMin, Vec3.min(edge.a, edge.b))
            bMax = Vec3.max(bMax, Vec3.max(edge.a, edge.b))
        }
        if (!bMin.x.isFinite()) {
            bMin = pos - Vec3(0.5f, 0.5f, 0.5f)
            bMax = pos + Vec3(0.5f, 0.5f, 0.5f)
        }

        return CadMesh(
            triangles = worldTriangles,
            edges = worldEdges,
            boundsMin = bMin,
            boundsMax = bMax,
            sketchLoops = worldLoops,
        )
    }

    private fun buildFromBaked(obj: CadObjectDescriptor): CadMesh {
        val verts = obj.bakedVertices
        val idxs = obj.bakedIndices
        val tris = ArrayList<CadTriangle>(idxs.size / 3)
        var i = 0
        while (i + 2 < idxs.size) {
            val i0 = idxs[i] * 3
            val i1 = idxs[i + 1] * 3
            val i2 = idxs[i + 2] * 3
            if (i0 + 2 < verts.size && i1 + 2 < verts.size && i2 + 2 < verts.size) {
                val v0 = Vec3(verts[i0], verts[i0 + 1], verts[i0 + 2])
                val v1 = Vec3(verts[i1], verts[i1 + 1], verts[i1 + 2])
                val v2 = Vec3(verts[i2], verts[i2 + 1], verts[i2 + 2])
                val n = (v1 - v0).cross(v2 - v0).normalized()
                tris.add(CadTriangle(v0, v1, v2, n))
            }
            i += 3
        }
        return CadMesh(tris, emptyList(), Vec3.ZERO, Vec3.ZERO)
    }

    private fun buildBox(
        w: Float,
        h: Float,
        d: Float,
        chamfer: Float,
        fillet: Float,
    ): CadMesh {
        val hx = w * 0.5f
        val hy = h * 0.5f
        val hz = d * 0.5f
        val maxBevel = min(hx, min(hy, hz)) * 0.45f
        val bevel = max(chamfer, fillet).coerceIn(0f, maxBevel)

        if (bevel <= 0.01f) {
            return buildPlainBox(hx, hy, hz)
        }

        // Subdivide each axis into 4 segments when filleted, or 2 segments when chamfered
        val segsPerCorner = if (fillet > chamfer) 3 else 1
        val innerX = hx - bevel
        val innerY = hy - bevel
        val innerZ = hz - bevel

        val tris = mutableListOf<CadTriangle>()
        val uSteps = segsPerCorner * 2 + 1
        // Build a unit-cube sphere-inflated / chamfer-inflated grid on all 6 faces
        val faceNormals = listOf(
            Triple(Vec3(0f, 0f, 1f), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f)),   // +Z
            Triple(Vec3(0f, 0f, -1f), Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f)), // -Z
            Triple(Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f), Vec3(0f, 1f, 0f)),  // +X
            Triple(Vec3(-1f, 0f, 0f), Vec3(0f, 0f, 1f), Vec3(0f, 1f, 0f)),  // -X
            Triple(Vec3(0f, 1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f)),  // +Y
            Triple(Vec3(0f, -1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, 1f)),  // -Y
        )

        fun axisStops(inner: Float, outer: Float): List<Float> {
            val res = mutableListOf<Float>()
            // Left bevel: from -outer to -inner
            for (i in 0..segsPerCorner) {
                val t = i.toFloat() / segsPerCorner
                res.add(-outer + t * (outer - inner))
            }
            // Right bevel: from +inner to +outer
            for (i in 0..segsPerCorner) {
                val t = i.toFloat() / segsPerCorner
                res.add(inner + t * (outer - inner))
            }
            return res
        }

        // Build via 3D grid projection onto rounded-box / chamfered-box surface
        val xs = axisStops(innerX, hx)
        val ys = axisStops(innerY, hy)
        val zs = axisStops(innerZ, hz)

        fun projectSurface(raw: Vec3): Vec3 {
            val clamped = Vec3(
                raw.x.coerceIn(-innerX, innerX),
                raw.y.coerceIn(-innerY, innerY),
                raw.z.coerceIn(-innerZ, innerZ),
            )
            val delta = raw - clamped
            return if (fillet > chamfer) {
                // Smooth spherical fillet offset
                val len = delta.length()
                if (len > 1e-5f) clamped + delta * (bevel / len) else raw
            } else {
                // Crisp planar chamfer (L1/octahedral norm projection on corner delta)
                val norm = abs(delta.x) + abs(delta.y) + abs(delta.z)
                if (norm > 1e-5f) {
                    val maxComp = max(abs(delta.x), max(abs(delta.y), abs(delta.z)))
                    val blend = (maxComp + norm) * 0.5f
                    clamped + delta * (bevel / max(1e-5f, blend))
                } else {
                    raw
                }
            }
        }

        // Sample 6 outer faces of the parameter box [-hx..hx, -hy..hy, -hz..hz]
        val nx = xs.size
        val ny = ys.size
        val nz = zs.size

        fun addQuad(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3) {
            val a = projectSurface(p0)
            val b = projectSurface(p1)
            val c = projectSurface(p2)
            val dPt = projectSurface(p3)
            addTriIfValid(tris, a, b, c)
            addTriIfValid(tris, a, c, dPt)
        }

        // +Z and -Z faces
        for (iy in 0 until ny - 1) {
            for (ix in 0 until nx - 1) {
                addQuad(
                    Vec3(xs[ix], ys[iy], hz),
                    Vec3(xs[ix + 1], ys[iy], hz),
                    Vec3(xs[ix + 1], ys[iy + 1], hz),
                    Vec3(xs[ix], ys[iy + 1], hz),
                )
                addQuad(
                    Vec3(xs[ix + 1], ys[iy], -hz),
                    Vec3(xs[ix], ys[iy], -hz),
                    Vec3(xs[ix], ys[iy + 1], -hz),
                    Vec3(xs[ix + 1], ys[iy + 1], -hz),
                )
            }
        }
        // +X and -X faces
        for (iy in 0 until ny - 1) {
            for (iz in 0 until nz - 1) {
                addQuad(
                    Vec3(hx, ys[iy], zs[iz + 1]),
                    Vec3(hx, ys[iy], zs[iz]),
                    Vec3(hx, ys[iy + 1], zs[iz]),
                    Vec3(hx, ys[iy + 1], zs[iz + 1]),
                )
                addQuad(
                    Vec3(-hx, ys[iy], zs[iz]),
                    Vec3(-hx, ys[iy], zs[iz + 1]),
                    Vec3(-hx, ys[iy + 1], zs[iz + 1]),
                    Vec3(-hx, ys[iy + 1], zs[iz]),
                )
            }
        }
        // +Y and -Y faces
        for (iz in 0 until nz - 1) {
            for (ix in 0 until nx - 1) {
                addQuad(
                    Vec3(xs[ix], hy, zs[iz + 1]),
                    Vec3(xs[ix + 1], hy, zs[iz + 1]),
                    Vec3(xs[ix + 1], hy, zs[iz]),
                    Vec3(xs[ix], hy, zs[iz]),
                )
                addQuad(
                    Vec3(xs[ix], -hy, zs[iz]),
                    Vec3(xs[ix + 1], -hy, zs[iz]),
                    Vec3(xs[ix + 1], -hy, zs[iz + 1]),
                    Vec3(xs[ix], -hy, zs[iz + 1]),
                )
            }
        }

        // Suppress unused variable warning cleanly
        @Suppress("UNUSED_VARIABLE")
        val unused = uSteps + faceNormals.size

        val edges = if (fillet > chamfer) {
            val tangentEdges = mutableListOf<CadEdge>()
            fun addLoop(pts: List<Vec3>) {
                for (i in pts.indices) {
                    tangentEdges.add(CadEdge(pts[i], pts[(i + 1) % pts.size], isCrease = false))
                }
            }
            addLoop(listOf(Vec3(-innerX, -innerY, hz), Vec3(innerX, -innerY, hz), Vec3(innerX, innerY, hz), Vec3(-innerX, innerY, hz)))
            addLoop(listOf(Vec3(-innerX, -innerY, -hz), Vec3(innerX, -innerY, -hz), Vec3(innerX, innerY, -hz), Vec3(-innerX, innerY, -hz)))
            addLoop(listOf(Vec3(hx, -innerY, -innerZ), Vec3(hx, -innerY, innerZ), Vec3(hx, innerY, innerZ), Vec3(hx, innerY, -innerZ)))
            addLoop(listOf(Vec3(-hx, -innerY, -innerZ), Vec3(-hx, -innerY, innerZ), Vec3(-hx, innerY, innerZ), Vec3(-hx, innerY, -innerZ)))
            addLoop(listOf(Vec3(-innerX, hy, -innerZ), Vec3(innerX, hy, -innerZ), Vec3(innerX, hy, innerZ), Vec3(-innerX, hy, innerZ)))
            addLoop(listOf(Vec3(-innerX, -hy, -innerZ), Vec3(innerX, -hy, -innerZ), Vec3(innerX, -hy, innerZ), Vec3(-innerX, -hy, innerZ)))
            tangentEdges
        } else {
            emptyList()
        }

        return CadMesh(tris, edges, Vec3.ZERO, Vec3.ZERO)
    }

    private fun buildPlainBox(hx: Float, hy: Float, hz: Float): CadMesh {
        val p000 = Vec3(-hx, -hy, -hz)
        val p100 = Vec3(hx, -hy, -hz)
        val p110 = Vec3(hx, hy, -hz)
        val p010 = Vec3(-hx, hy, -hz)
        val p001 = Vec3(-hx, -hy, hz)
        val p101 = Vec3(hx, -hy, hz)
        val p111 = Vec3(hx, hy, hz)
        val p011 = Vec3(-hx, hy, hz)

        val tris = mutableListOf<CadTriangle>()
        fun quad(a: Vec3, b: Vec3, c: Vec3, d: Vec3) {
            addTriIfValid(tris, a, b, c)
            addTriIfValid(tris, a, c, d)
        }
        quad(p001, p101, p111, p011) // +Z
        quad(p100, p000, p010, p110) // -Z
        quad(p101, p100, p110, p111) // +X
        quad(p000, p001, p011, p010) // -X
        quad(p011, p111, p110, p010) // +Y
        quad(p000, p100, p101, p001) // -Y
        return CadMesh(tris, emptyList(), Vec3.ZERO, Vec3.ZERO)
    }

    private fun buildCylinder(
        radius: Float,
        height: Float,
        chamfer: Float,
        fillet: Float,
    ): CadMesh {
        val hy = height * 0.5f
        val maxBevel = min(radius * 0.4f, hy * 0.4f)
        val bevel = max(chamfer, fillet).coerceIn(0f, maxBevel)

        if (bevel <= 0.01f) {
            val sagittaSegs = CadKernelMath.sagittaSegments(radius * CadKernelMath.UNITS_TO_MM, 0.01f)
            val tris = CadKernelMath.buildPrecisionCylinderTriangles(radius, height, sagittaSegs)
            // Extract top and bottom circular rim crease edges cleanly without computing per-facet side edges
            val rimEdges = ArrayList<CadEdge>(sagittaSegs * 2)
            val bRing = (0 until sagittaSegs).map { i ->
                val theta = (i.toFloat() / sagittaSegs) * (2f * PI.toFloat())
                Vec3(cos(theta) * radius, -hy, sin(theta) * radius)
            }
            val tRing = bRing.map { Vec3(it.x, hy, it.z) }
            for (i in 0 until sagittaSegs) {
                val next = (i + 1) % sagittaSegs
                rimEdges.add(CadEdge(bRing[i], bRing[next], isCrease = true))
                rimEdges.add(CadEdge(tRing[i], tRing[next], isCrease = true))
            }
            return CadMesh(tris, rimEdges, Vec3.ZERO, Vec3.ZERO)
        }

        val segs = max(
            32,
            CadKernelMath.sagittaSegments(radius * CadKernelMath.UNITS_TO_MM, 0.01f),
        )
        val tris = mutableListOf<CadTriangle>()

        val rings = mutableListOf<Pair<Float, Float>>()
        if (fillet > chamfer) {
            val arcSteps = 4
            for (i in 0..arcSteps) {
                val a = (i.toFloat() / arcSteps) * (PI.toFloat() * 0.5f)
                val r = (radius - bevel) + sin(a) * bevel
                val y = -(hy - bevel) - cos(a) * bevel
                rings.add(y to r)
            }
            for (i in 0..arcSteps) {
                val a = (i.toFloat() / arcSteps) * (PI.toFloat() * 0.5f)
                val r = (radius - bevel) + cos(a) * bevel
                val y = (hy - bevel) + sin(a) * bevel
                rings.add(y to r)
            }
        } else {
            rings.add(-hy to (radius - bevel))
            rings.add(-(hy - bevel) to radius)
            rings.add((hy - bevel) to radius)
            rings.add(hy to (radius - bevel))
        }

        val ringVerts = rings.map { (y, r) ->
            (0 until segs).map { i ->
                val theta = (i.toFloat() / segs) * (2f * PI.toFloat())
                Vec3(cos(theta) * r, y, sin(theta) * r)
            }
        }

        for (rIdx in 0 until ringVerts.size - 1) {
            val lower = ringVerts[rIdx]
            val upper = ringVerts[rIdx + 1]
            for (i in 0 until segs) {
                val next = (i + 1) % segs
                addTriIfValid(tris, lower[next], lower[i], upper[i])
                addTriIfValid(tris, lower[next], upper[i], upper[next])
            }
        }

        val bottomCenter = Vec3(0f, -hy, 0f)
        val bottomRing = ringVerts.first()
        for (i in 0 until segs) {
            val next = (i + 1) % segs
            addTriIfValid(tris, bottomCenter, bottomRing[i], bottomRing[next])
        }

        val topCenter = Vec3(0f, hy, 0f)
        val topRing = ringVerts.last()
        for (i in 0 until segs) {
            val next = (i + 1) % segs
            addTriIfValid(tris, topCenter, topRing[next], topRing[i])
        }

        val edges = if (fillet > chamfer && ringVerts.size >= 4) {
            val tangentEdges = mutableListOf<CadEdge>()
            val seamIndices = listOf(0, 4, 5, ringVerts.lastIndex).distinct().filter { it in ringVerts.indices }
            for (idx in seamIndices) {
                val ring = ringVerts[idx]
                for (i in 0 until segs) {
                    tangentEdges.add(CadEdge(ring[i], ring[(i + 1) % segs], isCrease = false))
                }
            }
            tangentEdges
        } else {
            emptyList()
        }

        return CadMesh(tris, edges, Vec3.ZERO, Vec3.ZERO)
    }

    private fun buildSphere(radius: Float): CadMesh {
        val stacks = 14
        val slices = 24
        val tris = mutableListOf<CadTriangle>()

        fun spherePt(stack: Int, slice: Int): Vec3 {
            val phi = (stack.toFloat() / stacks) * PI.toFloat()
            val theta = (slice.toFloat() / slices) * 2f * PI.toFloat()
            val sinPhi = sin(phi)
            return Vec3(
                radius * sinPhi * cos(theta),
                radius * cos(phi),
                radius * sinPhi * sin(theta),
            )
        }

        for (s in 0 until stacks) {
            for (i in 0 until slices) {
                val next = (i + 1) % slices
                val p00 = spherePt(s, i)
                val p01 = spherePt(s, next)
                val p10 = spherePt(s + 1, i)
                val p11 = spherePt(s + 1, next)
                if (s > 0) addTriIfValid(tris, p00, p01, p11)
                if (s < stacks - 1) addTriIfValid(tris, p00, p11, p10)
            }
        }
        return CadMesh(tris, emptyList(), Vec3.ZERO, Vec3.ZERO)
    }

    private fun buildCone(
        radius: Float,
        height: Float,
        chamfer: Float,
        fillet: Float,
    ): CadMesh {
        val segs = 28
        val hy = height * 0.5f
        val maxBevel = min(radius * 0.35f, height * 0.25f)
        val bevel = max(chamfer, fillet).coerceIn(0f, maxBevel)
        val tris = mutableListOf<CadTriangle>()

        if (bevel <= 0.01f) {
            val apex = Vec3(0f, hy, 0f)
            val baseCenter = Vec3(0f, -hy, 0f)
            val ring = (0 until segs).map { i ->
                val theta = (i.toFloat() / segs) * 2f * PI.toFloat()
                Vec3(cos(theta) * radius, -hy, sin(theta) * radius)
            }
            for (i in 0 until segs) {
                val next = (i + 1) % segs
                addTriIfValid(tris, ring[next], ring[i], apex)
                addTriIfValid(tris, baseCenter, ring[i], ring[next])
            }
            return CadMesh(tris, emptyList(), Vec3.ZERO, Vec3.ZERO)
        }

        // Build profile rings (y, r) from bottom rim to beveled/rounded top
        val rings = mutableListOf<Pair<Float, Float>>()
        val slopeLen = sqrt(radius * radius + height * height).coerceAtLeast(1e-4f)
        val slopeR = -radius / slopeLen
        val slopeY = height / slopeLen

        if (fillet > chamfer) {
            val arcSteps = 4
            val baseStartR = (radius - bevel).coerceAtLeast(0.05f)
            val endR = (radius + slopeR * bevel).coerceAtLeast(0.05f)
            val endY = -hy + slopeY * bevel
            for (i in 0..arcSteps) {
                val t = i.toFloat() / arcSteps
                val a = t * (PI.toFloat() * 0.5f)
                // Smooth convex corner blend from flat bottom onto slanted cone face
                val r = baseStartR + sin(a) * (endR - baseStartR) + sin(a) * (radius - endR) * (1f - t) * 0.6f
                val y = -hy + (1f - cos(a)) * (endY + hy)
                rings.add(y to r)
            }
            // Rounded apex dome
            val tipStartY = hy - bevel * 0.85f
            val tipStartR = (radius * (hy - tipStartY) / height).coerceAtLeast(0.04f)
            for (i in 0..3) {
                val t = i.toFloat() / 3f
                val a = t * (PI.toFloat() * 0.5f)
                val r = tipStartR * cos(a)
                val y = tipStartY + sin(a) * (bevel * 0.65f)
                if (r > 1e-3f) rings.add(y to r)
            }
        } else {
            // Crisp chamfered bottom rim and truncated chamfered top cap
            val baseStartR = (radius - bevel).coerceAtLeast(0.05f)
            val endR = (radius + slopeR * bevel).coerceAtLeast(0.05f)
            val endY = -hy + slopeY * bevel
            rings.add(-hy to baseStartR)
            rings.add(endY to endR)
            val topChamferY = hy - bevel * 0.7f
            val topChamferR = (radius * (hy - topChamferY) / height).coerceAtLeast(0.05f)
            rings.add(topChamferY to topChamferR)
            rings.add((hy - bevel * 0.35f) to (topChamferR * 0.55f))
        }

        val ringVerts = rings.map { (y, r) ->
            (0 until segs).map { i ->
                val theta = (i.toFloat() / segs) * (2f * PI.toFloat())
                Vec3(cos(theta) * r, y, sin(theta) * r)
            }
        }

        for (rIdx in 0 until ringVerts.size - 1) {
            val lower = ringVerts[rIdx]
            val upper = ringVerts[rIdx + 1]
            for (i in 0 until segs) {
                val next = (i + 1) % segs
                addTriIfValid(tris, lower[next], lower[i], upper[i])
                addTriIfValid(tris, lower[next], upper[i], upper[next])
            }
        }

        val bottomCenter = Vec3(0f, -hy, 0f)
        val bottomRing = ringVerts.first()
        for (i in 0 until segs) {
            val next = (i + 1) % segs
            addTriIfValid(tris, bottomCenter, bottomRing[i], bottomRing[next])
        }

        val topY = rings.last().first
        val topCenter = Vec3(0f, topY, 0f)
        val topRing = ringVerts.last()
        for (i in 0 until segs) {
            val next = (i + 1) % segs
            addTriIfValid(tris, topCenter, topRing[next], topRing[i])
        }

        val edges = if (fillet > chamfer && ringVerts.size >= 2) {
            val tangentEdges = mutableListOf<CadEdge>()
            val seamIndices = listOf(0, 4, 5, ringVerts.lastIndex).distinct().filter { it in ringVerts.indices }
            for (idx in seamIndices) {
                val ring = ringVerts[idx]
                for (i in 0 until segs) {
                    tangentEdges.add(CadEdge(ring[i], ring[(i + 1) % segs], isCrease = false))
                }
            }
            tangentEdges
        } else {
            emptyList()
        }

        return CadMesh(tris, edges, Vec3.ZERO, Vec3.ZERO)
    }

    private fun buildTorus(majorRadius: Float, tubeRadius: Float): CadMesh {
        val majorSegs = 28
        val minorSegs = 14
        val tris = mutableListOf<CadTriangle>()

        fun torusPt(i: Int, j: Int): Vec3 {
            val u = (i.toFloat() / majorSegs) * 2f * PI.toFloat()
            val v = (j.toFloat() / minorSegs) * 2f * PI.toFloat()
            val ringR = majorRadius + tubeRadius * cos(v)
            return Vec3(
                ringR * cos(u),
                tubeRadius * sin(v),
                ringR * sin(u),
            )
        }

        for (i in 0 until majorSegs) {
            val nextI = (i + 1) % majorSegs
            for (j in 0 until minorSegs) {
                val nextJ = (j + 1) % minorSegs
                val p00 = torusPt(i, j)
                val p10 = torusPt(nextI, j)
                val p11 = torusPt(nextI, nextJ)
                val p01 = torusPt(i, nextJ)
                addTriIfValid(tris, p00, p01, p11)
                addTriIfValid(tris, p00, p11, p10)
            }
        }
        return CadMesh(tris, emptyList(), Vec3.ZERO, Vec3.ZERO)
    }

    private fun buildSketchOrExtrude(obj: CadObjectDescriptor): CadMesh {
        val points2D: List<Pair<Float, Float>> = when (obj.kind) {
            CadKind.SKETCH_RECT -> {
                val hw = max(0.2f, obj.width * 0.5f)
                val hd = max(0.2f, obj.depth * 0.5f)
                listOf(-hw to -hd, hw to -hd, hw to hd, -hw to hd)
            }
            CadKind.SKETCH_CIRCLE -> {
                val r = max(0.15f, obj.radius)
                val segs = CadKernelMath.sagittaSegments(r * CadKernelMath.UNITS_TO_MM, 0.02f).coerceIn(20, 64)
                (0 until segs).map { i ->
                    val a = (i.toFloat() / segs) * 2f * PI.toFloat()
                    cos(a) * r to sin(a) * r
                }
            }
            else -> {
                val raw = obj.sketchPoints
                val pts = mutableListOf<Pair<Float, Float>>()
                var i = 0
                while (i + 1 < raw.size) {
                    pts.add(raw[i] to raw[i + 1])
                    i += 2
                }
                if (pts.size < 3) {
                    listOf(-0.8f to -0.6f, 0.9f to -0.4f, 0.5f to 0.9f, -0.7f to 0.6f)
                } else {
                    pts
                }
            }
        }

        val parsedHoles: List<List<Vec2>> = obj.holeLoops.mapNotNull { flat ->
            val ring = mutableListOf<Vec2>()
            var k = 0
            while (k + 1 < flat.size) {
                ring.add(Vec2(flat[k], flat[k + 1]))
                k += 2
            }
            if (ring.size >= 3) PolyBool2D.ensureCw(ring) else null
        }

        val frame = obj.customPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f)
        fun toPlanePoint(u: Float, v: Float, offset: Float): Vec3 =
            frame?.toWorld3D(Vec2(u, v), offset) ?: when (obj.sketchPlane) {
                SketchPlane.XZ -> Vec3(u, offset, v)
                SketchPlane.XY -> Vec3(u, v, offset)
                SketchPlane.YZ -> Vec3(offset, v, u)
            }

        val extrude = obj.extrudeHeight
        if (extrude <= 0.02f) {
            val outerLoop = points2D.map { (u, v) -> toPlanePoint(u, v, 0f) }
            val hole3DLoops = parsedHoles.map { ring -> ring.map { uv -> toPlanePoint(uv.u, uv.v, 0f) } }
            val allLoops = listOf(outerLoop) + hole3DLoops
            val edges = ArrayList<CadEdge>()
            for (loop in allLoops) {
                for (idx in loop.indices) {
                    edges.add(CadEdge(loop[idx], loop[(idx + 1) % loop.size], isCrease = true))
                }
            }
            return CadMesh(emptyList(), edges, Vec3.ZERO, Vec3.ZERO, sketchLoops = allLoops)
        }

        // Extrude closed 2D profile (with optional holes via Earcut)
        val ordered = ensureCcw2D(points2D)
        val orderedVec2 = ordered.map { Vec2(it.first, it.second) }
        val bevel = max(obj.chamferAmount, obj.filletRadius).coerceIn(0f, extrude * 0.35f)
        val tris = mutableListOf<CadTriangle>()

        if (parsedHoles.isNotEmpty() || bevel <= 0.01f) {
            val useFrame = frame ?: SketchPlaneFrame.fromSketchPlane(obj.sketchPlane)
            SurfacingBuilders.appendExtrudedContourWithHoles(
                tris = tris,
                outer = orderedVec2,
                holes = parsedHoles,
                frame = useFrame,
                extrudeHeight = extrude,
            )
            return CadMesh(tris, emptyList(), Vec3.ZERO, Vec3.ZERO)
        }

        val bottomLoop = ordered.map { (u, v) -> toPlanePoint(u, v, 0f) }
        val centroidU = ordered.map { it.first }.average().toFloat()
        val centroidV = ordered.map { it.second }.average().toFloat()
        val isFillet = obj.filletRadius > obj.chamferAmount
        val steps = if (isFillet) 3 else 1

        fun insetRing(insetDist: Float): List<Pair<Float, Float>> = ordered.map { (u, v) ->
            val du = u - centroidU
            val dv = v - centroidV
            val len = sqrt(du * du + dv * dv).coerceAtLeast(1e-4f)
            val factor = ((len - insetDist) / len).coerceIn(0.25f, 1f)
            (centroidU + du * factor) to (centroidV + dv * factor)
        }

        val profileLoops = mutableListOf<List<Vec3>>()
        profileLoops.add(bottomLoop)
        val shoulderLoop = ordered.map { (u, v) -> toPlanePoint(u, v, extrude - bevel) }
        profileLoops.add(shoulderLoop)

        var topInset2D = ordered
        for (s in 1..steps) {
            val a = (s.toFloat() / steps) * (PI.toFloat() * 0.5f)
            val insetFrac = if (isFillet) 1f - cos(a) else (s.toFloat() / steps)
            val heightFrac = if (isFillet) sin(a) else (s.toFloat() / steps)
            val ring2D = insetRing(bevel * insetFrac)
            val ring3D = ring2D.map { (u, v) -> toPlanePoint(u, v, extrude - bevel + bevel * heightFrac) }
            profileLoops.add(ring3D)
            topInset2D = ring2D
        }

        for (lIdx in 0 until profileLoops.size - 1) {
            val lower = profileLoops[lIdx]
            val upper = profileLoops[lIdx + 1]
            for (i in ordered.indices) {
                val next = (i + 1) % ordered.size
                addTriIfValid(tris, lower[next], lower[i], upper[i])
                addTriIfValid(tris, lower[next], upper[i], upper[next])
            }
        }

        val topInsetLoop = profileLoops.last()
        val topIndices = EarcutTriangulator.triangulateSimple(topInset2D.map { Vec2(it.first, it.second) })
        val botIndices = EarcutTriangulator.triangulateSimple(orderedVec2)
        var t = 0
        while (t + 2 < topIndices.size) {
            addTriIfValid(tris, topInsetLoop[topIndices[t + 2]], topInsetLoop[topIndices[t + 1]], topInsetLoop[topIndices[t]])
            t += 3
        }
        t = 0
        while (t + 2 < botIndices.size) {
            addTriIfValid(tris, bottomLoop[botIndices[t]], bottomLoop[botIndices[t + 1]], bottomLoop[botIndices[t + 2]])
            t += 3
        }

        val edges = if (isFillet) {
            val tangentEdges = mutableListOf<CadEdge>()
            fun addLoopEdges(loop: List<Vec3>, isCrease: Boolean) {
                for (i in loop.indices) {
                    tangentEdges.add(CadEdge(loop[i], loop[(i + 1) % loop.size], isCrease = isCrease))
                }
            }
            addLoopEdges(bottomLoop, isCrease = true)
            addLoopEdges(shoulderLoop, isCrease = false)
            addLoopEdges(topInsetLoop, isCrease = false)
            for (i in ordered.indices) {
                val prev = ordered[(i - 1 + ordered.size) % ordered.size]
                val curr = ordered[i]
                val next = ordered[(i + 1) % ordered.size]
                val d1x = curr.first - prev.first
                val d1y = curr.second - prev.second
                val d2x = next.first - curr.first
                val d2y = next.second - curr.second
                val len1 = sqrt(d1x * d1x + d1y * d1y).coerceAtLeast(1e-5f)
                val len2 = sqrt(d2x * d2x + d2y * d2y).coerceAtLeast(1e-5f)
                val cornerCos = (d1x * d2x + d1y * d2y) / (len1 * len2)
                if (cornerCos < CadKernelMath.CREASE_ANGLE_COS_30_DEG) {
                    tangentEdges.add(CadEdge(bottomLoop[i], shoulderLoop[i], isCrease = true))
                }
            }
            tangentEdges
        } else {
            emptyList()
        }

        return CadMesh(tris, edges, Vec3.ZERO, Vec3.ZERO)
    }

    private fun ensureCcw2D(pts: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        var area = 0f
        for (i in pts.indices) {
            val (x1, y1) = pts[i]
            val (x2, y2) = pts[(i + 1) % pts.size]
            area += (x1 * y2 - x2 * y1)
        }
        return if (area < 0f) pts.reversed() else pts
    }

    private fun triangulatePolygon2D(pts: List<Pair<Float, Float>>): List<Int> {
        if (pts.size < 3) return emptyList()
        if (pts.size == 3) return listOf(0, 1, 2)
        val remaining = pts.indices.toMutableList()
        val result = mutableListOf<Int>()
        var guard = 0
        while (remaining.size > 3 && guard < pts.size * pts.size) {
            guard++
            var earFound = false
            for (i in remaining.indices) {
                val prevIdx = remaining[(i - 1 + remaining.size) % remaining.size]
                val currIdx = remaining[i]
                val nextIdx = remaining[(i + 1) % remaining.size]
                val a = pts[prevIdx]
                val b = pts[currIdx]
                val c = pts[nextIdx]
                val cross = (b.first - a.first) * (c.second - a.second) -
                    (b.second - a.second) * (c.first - a.first)
                if (cross <= 1e-6f) continue
                var containsAny = false
                for (otherIdx in remaining) {
                    if (otherIdx == prevIdx || otherIdx == currIdx || otherIdx == nextIdx) continue
                    if (pointInTriangle2D(pts[otherIdx], a, b, c)) {
                        containsAny = true
                        break
                    }
                }
                if (!containsAny) {
                    result.add(prevIdx)
                    result.add(currIdx)
                    result.add(nextIdx)
                    remaining.removeAt(i)
                    earFound = true
                    break
                }
            }
            if (!earFound) break
        }
        if (remaining.size == 3) {
            result.addAll(remaining)
        }
        return result
    }

    private fun pointInTriangle2D(
        p: Pair<Float, Float>,
        a: Pair<Float, Float>,
        b: Pair<Float, Float>,
        c: Pair<Float, Float>,
    ): Boolean {
        fun sign(p1: Pair<Float, Float>, p2: Pair<Float, Float>, p3: Pair<Float, Float>): Float =
            (p1.first - p3.first) * (p2.second - p3.second) -
                (p2.first - p3.first) * (p1.second - p3.second)

        val d1 = sign(p, a, b)
        val d2 = sign(p, b, c)
        val d3 = sign(p, c, a)
        val hasNeg = (d1 < 0f) || (d2 < 0f) || (d3 < 0f)
        val hasPos = (d1 > 0f) || (d2 > 0f) || (d3 > 0f)
        return !(hasNeg && hasPos)
    }

    private fun addTriIfValid(list: MutableList<CadTriangle>, v0: Vec3, v1: Vec3, v2: Vec3) {
        val cross = (v1 - v0).cross(v2 - v0)
        val len = cross.length()
        if (len > 1e-6f) {
            list.add(CadTriangle(v0, v1, v2, cross / len))
        }
    }

    fun extractCreaseEdges(
        triangles: List<CadTriangle>,
        creaseAngleCos: Float = CadKernelMath.CREASE_ANGLE_COS_30_DEG,
    ): List<CadEdge> {
        data class EdgeKey(val a: Long, val b: Long)

        fun quantize(v: Vec3): Long {
            val qx = (v.x * 1000f).roundToInt().toLong() and 0x1FFFFFL
            val qy = (v.y * 1000f).roundToInt().toLong() and 0x1FFFFFL
            val qz = (v.z * 1000f).roundToInt().toLong() and 0x1FFFFFL
            return (qx shl 42) or (qy shl 21) or qz
        }

        val edgeMap = HashMap<EdgeKey, MutableList<Pair<CadEdge, Vec3>>>(triangles.size * 2)
        for (tri in triangles) {
            val pairs = arrayOf(
                tri.v0 to tri.v1,
                tri.v1 to tri.v2,
                tri.v2 to tri.v0,
            )
            for ((p, q) in pairs) {
                val kp = quantize(p)
                val kq = quantize(q)
                val key = if (kp <= kq) EdgeKey(kp, kq) else EdgeKey(kq, kp)
                edgeMap.getOrPut(key) { ArrayList(2) }.add(CadEdge(p, q, true) to tri.normal)
            }
        }

        val result = ArrayList<CadEdge>(edgeMap.size / 2)
        for (entries in edgeMap.values) {
            if (entries.size == 1) {
                result.add(entries[0].first)
            } else {
                val n0 = entries[0].second
                val n1 = entries[1].second
                if (n0.dot(n1) < creaseAngleCos) {
                    result.add(entries[0].first)
                }
            }
        }
        return result
    }
}
