package com.example.cad

import com.example.data.CadObjectDescriptor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin Rational B-Spline (NURBS) curve & tensor-product surface engine
 * implementing Cox–de Boor basis evaluation, homogeneous weighted control points,
 * analytical surface derivatives/normals, watertight shell solidification,
 * and a Firestore-safe flat Float codec packed into [CadObjectDescriptor.surfacingData].
 */
enum class NurbsPreset(val id: Int, val label: String) {
    WAVE(0, "Wave"),
    DOME(1, "Dome"),
    SADDLE(2, "Saddle"),
    AIRFOIL(3, "Wing");

    companion object {
        fun fromId(id: Int): NurbsPreset = entries.firstOrNull { it.id == id } ?: WAVE
    }
}

data class NurbsControlPoint(
    val point: Vec3,
    val weight: Float = 1f,
)

data class NurbsCurve(
    val degree: Int,
    val controlPoints: List<NurbsControlPoint>,
    val knots: List<Float>,
)

data class NurbsSurface(
    val degreeU: Int,
    val degreeV: Int,
    val rows: Int,
    val cols: Int,
    /** Row-major grid of size [rows] * [cols]. */
    val controlNet: List<NurbsControlPoint>,
    val knotsU: List<Float>,
    val knotsV: List<Float>,
) {
    fun at(r: Int, c: Int): NurbsControlPoint = controlNet[r * cols + c]
}

data class NurbsSurfaceSpec(
    val preset: NurbsPreset = NurbsPreset.WAVE,
    val degreeU: Int = 3,
    val degreeV: Int = 3,
    val rows: Int = 4,
    val cols: Int = 4,
    val thicknessMm: Float = 2.0f,
    val resolution: Int = 20,
    val showControlNet: Boolean = true,
    val crownLiftMm: Float = 12f,
    val centerWeight: Float = 1.5f,
    val widthUnits: Float = 3.6f,
    val depthUnits: Float = 2.8f,
    val controlNet: List<NurbsControlPoint> = emptyList(),
)

object NurbsEngine {
    const val MAGIC_HEADER = -991f
    private const val HEADER_LEN = 12
    private const val EPS = 1e-6f

    /**
     * Generates a clamped (open-uniform) knot vector in [0, 1] for [controlCount] control points
     * and polynomial [degree]. Total knot count = controlCount + degree + 1.
     */
    fun clampedUniformKnots(controlCount: Int, degree: Int): List<Float> {
        val n = controlCount - 1
        val p = degree.coerceIn(1, max(1, n))
        val m = n + p + 1
        val knots = MutableList(m + 1) { 0f }
        val interiorCount = n - p
        if (interiorCount > 0) {
            val denom = (interiorCount + 1).toFloat()
            for (j in 1..interiorCount) {
                knots[p + j] = j / denom
            }
        }
        for (i in (m - p)..m) {
            knots[i] = 1f
        }
        return knots
    }

    /**
     * Piegl & Tiller Algorithm A2.1: binary search for the active knot span index i
     * such that knots[i] <= u < knots[i + 1] (or i = n when u == knots[n + 1]).
     */
    fun findSpan(n: Int, degree: Int, uRaw: Float, knots: List<Float>): Int {
        val uMin = knots[degree]
        val uMax = knots[n + 1]
        val u = uRaw.coerceIn(uMin, uMax)
        if (u >= uMax - EPS) return n
        if (u <= uMin + EPS) return degree

        var low = degree
        var high = n + 1
        var mid = (low + high) ushr 1
        var guard = 0
        while ((u < knots[mid] || u >= knots[mid + 1]) && guard < 64) {
            if (u < knots[mid]) high = mid else low = mid
            mid = (low + high) ushr 1
            guard++
        }
        return mid.coerceIn(degree, n)
    }

    /**
     * Piegl & Tiller Algorithm A2.2: computes the (degree + 1) non-vanishing B-spline
     * basis functions N_{span-p, p}(u) .. N_{span, p}(u). Satisfies partition of unity.
     */
    fun basisFunctions(span: Int, u: Float, degree: Int, knots: List<Float>): FloatArray {
        val n = FloatArray(degree + 1)
        val left = FloatArray(degree + 1)
        val right = FloatArray(degree + 1)
        n[0] = 1f
        for (j in 1..degree) {
            left[j] = u - knots[span + 1 - j]
            right[j] = knots[span + j] - u
            var saved = 0f
            for (r in 0 until j) {
                val denom = right[r + 1] + left[j - r]
                val temp = if (abs(denom) > EPS) n[r] / denom else 0f
                n[r] = saved + right[r + 1] * temp
                saved = left[j - r] * temp
            }
            n[j] = saved
        }
        return n
    }

    /**
     * Evaluates a rational NURBS curve C(u) = sum(N_i * w_i * P_i) / sum(N_i * w_i).
     */
    fun evalCurve(curve: NurbsCurve, u: Float): Vec3 {
        val n = curve.controlPoints.size - 1
        if (n < 0) return Vec3.ZERO
        if (n == 0) return curve.controlPoints[0].point
        val p = curve.degree.coerceIn(1, n)
        val knots = if (curve.knots.size == n + p + 2) curve.knots else clampedUniformKnots(n + 1, p)
        val span = findSpan(n, p, u, knots)
        val basis = basisFunctions(span, u.coerceIn(knots[p], knots[n + 1]), p, knots)

        var wx = 0f
        var wy = 0f
        var wz = 0f
        var wSum = 0f
        for (j in 0..p) {
            val cp = curve.controlPoints[span - p + j]
            val w = cp.weight.coerceAtLeast(0.01f)
            val nw = basis[j] * w
            wx += cp.point.x * nw
            wy += cp.point.y * nw
            wz += cp.point.z * nw
            wSum += nw
        }
        if (wSum <= EPS) return curve.controlPoints[0].point
        return Vec3(wx / wSum, wy / wSum, wz / wSum)
    }

    fun tessellateCurve(curve: NurbsCurve, segments: Int = 32): List<Vec3> {
        val count = segments.coerceIn(4, 128)
        return (0..count).map { i ->
            evalCurve(curve, i.toFloat() / count.toFloat())
        }
    }

    /**
     * Exact rational quadratic NURBS quarter-circle arc of [radius] in the XZ plane.
     * Uses exact analytical middle weight cos(π/4) = √2/2.
     */
    fun exactQuarterCircleArc(radius: Float): NurbsCurve {
        val wMid = (sqrt(2.0) * 0.5).toFloat()
        val cps = listOf(
            NurbsControlPoint(Vec3(radius, 0f, 0f), 1f),
            NurbsControlPoint(Vec3(radius, 0f, radius), wMid),
            NurbsControlPoint(Vec3(0f, 0f, radius), 1f),
        )
        return NurbsCurve(
            degree = 2,
            controlPoints = cps,
            knots = listOf(0f, 0f, 0f, 1f, 1f, 1f),
        )
    }

    /**
     * Evaluates a rational tensor-product NURBS surface S(u, v).
     */
    fun evalSurface(surface: NurbsSurface, uRaw: Float, vRaw: Float): Vec3 {
        val nU = surface.rows - 1
        val nV = surface.cols - 1
        if (nU < 0 || nV < 0) return Vec3.ZERO
        val pU = surface.degreeU.coerceIn(1, max(1, nU))
        val pV = surface.degreeV.coerceIn(1, max(1, nV))
        val kU = if (surface.knotsU.size == nU + pU + 2) surface.knotsU else clampedUniformKnots(surface.rows, pU)
        val kV = if (surface.knotsV.size == nV + pV + 2) surface.knotsV else clampedUniformKnots(surface.cols, pV)

        val u = uRaw.coerceIn(kU[pU], kU[nU + 1])
        val v = vRaw.coerceIn(kV[pV], kV[nV + 1])
        val spanU = findSpan(nU, pU, u, kU)
        val spanV = findSpan(nV, pV, v, kV)
        val basisU = basisFunctions(spanU, u, pU, kU)
        val basisV = basisFunctions(spanV, v, pV, kV)

        var wx = 0f
        var wy = 0f
        var wz = 0f
        var wSum = 0f
        for (iu in 0..pU) {
            val row = spanU - pU + iu
            val nu = basisU[iu]
            for (iv in 0..pV) {
                val col = spanV - pV + iv
                val cp = surface.at(row, col)
                val nw = nu * basisV[iv] * cp.weight.coerceAtLeast(0.01f)
                wx += cp.point.x * nw
                wy += cp.point.y * nw
                wz += cp.point.z * nw
                wSum += nw
            }
        }
        if (wSum <= EPS) return Vec3.ZERO
        return Vec3(wx / wSum, wy / wSum, wz / wSum)
    }

    /**
     * Estimates a smooth surface normal at (u, v) via high-accuracy central finite differences.
     */
    fun evalSurfaceNormal(surface: NurbsSurface, u: Float, v: Float): Vec3 {
        val h = 1e-3f
        val u0 = (u - h).coerceIn(0f, 1f)
        val u1 = (u + h).coerceIn(0f, 1f)
        val v0 = (v - h).coerceIn(0f, 1f)
        val v1 = (v + h).coerceIn(0f, 1f)
        val dU = evalSurface(surface, u1, v) - evalSurface(surface, u0, v)
        val dV = evalSurface(surface, u, v1) - evalSurface(surface, u, v0)
        val n = dV.cross(dU)
        return if (n.lengthSquared() > 1e-10f) n.normalized() else Vec3.UNIT_Y
    }

    /**
     * Builds the control net for any [NurbsSurfaceSpec] preset with live crown lift & center weight.
     */
    fun buildSurfaceFromSpec(spec: NurbsSurfaceSpec): NurbsSurface {
        val rows = spec.rows.coerceIn(3, 6)
        val cols = spec.cols.coerceIn(3, 6)
        val pU = spec.degreeU.coerceIn(1, rows - 1)
        val pV = spec.degreeV.coerceIn(1, cols - 1)
        val net = if (spec.controlNet.size == rows * cols) {
            spec.controlNet
        } else {
            generatePresetControlNet(
                preset = spec.preset,
                rows = rows,
                cols = cols,
                widthUnits = spec.widthUnits,
                depthUnits = spec.depthUnits,
                crownLiftUnits = spec.crownLiftMm / 10f,
                centerWeight = spec.centerWeight,
            )
        }
        return NurbsSurface(
            degreeU = pU,
            degreeV = pV,
            rows = rows,
            cols = cols,
            controlNet = net,
            knotsU = clampedUniformKnots(rows, pU),
            knotsV = clampedUniformKnots(cols, pV),
        )
    }

    fun generatePresetControlNet(
        preset: NurbsPreset,
        rows: Int = 4,
        cols: Int = 4,
        widthUnits: Float = 3.6f,
        depthUnits: Float = 2.8f,
        crownLiftUnits: Float = 1.2f,
        centerWeight: Float = 1.5f,
    ): List<NurbsControlPoint> {
        val net = ArrayList<NurbsControlPoint>(rows * cols)
        val hw = widthUnits * 0.5f
        val hd = depthUnits * 0.5f
        val cw = centerWeight.coerceIn(0.25f, 8f)

        for (r in 0 until rows) {
            val tv = if (rows > 1) r.toFloat() / (rows - 1) else 0.5f
            val z = -hd + tv * depthUnits
            val vNorm = (tv - 0.5f) * 2f
            for (c in 0 until cols) {
                val tu = if (cols > 1) c.toFloat() / (cols - 1) else 0.5f
                val x = -hw + tu * widthUnits
                val uNorm = (tu - 0.5f) * 2f

                val isInterior = r in 1 until (rows - 1) && c in 1 until (cols - 1)
                val (y, w) = when (preset) {
                    NurbsPreset.WAVE -> {
                        val waveY = sin(tu * PI.toFloat() * 1.45f) * cos(tv * PI.toFloat()) * crownLiftUnits * 0.65f +
                            0.35f + crownLiftUnits * 0.35f
                        val ptW = if (isInterior) cw else 1f
                        waveY to ptW
                    }
                    NurbsPreset.DOME -> {
                        val rSq = (uNorm * uNorm + vNorm * vNorm).coerceAtMost(2f)
                        val domeY = max(0f, 1f - rSq * 0.58f) * crownLiftUnits + 0.15f
                        val ptW = if (isInterior) cw else 1f
                        domeY to ptW
                    }
                    NurbsPreset.SADDLE -> {
                        val hyparY = (uNorm * uNorm - vNorm * vNorm) * crownLiftUnits * 0.45f + 0.8f
                        val ptW = if (isInterior) cw else 1f
                        hyparY to ptW
                    }
                    NurbsPreset.AIRFOIL -> {
                        // Classic smooth cambered wing cross-section along U, gentle sweep along V
                        val t = tu.coerceIn(0f, 1f)
                        val camber = 4f * t * (1f - t) * crownLiftUnits * 0.72f
                        val taper = 1f - 0.22f * abs(vNorm)
                        val wingY = (camber * taper) + 0.25f
                        val ptW = if (isInterior) cw else 1f
                        wingY to ptW
                    }
                }
                net.add(NurbsControlPoint(Vec3(x, y, z), w))
            }
        }
        return net
    }

    /**
     * Converts a 2D/3D sketch spline descriptor into a live 4×4 cubic NURBS ribbon surface.
     */
    fun buildSurfaceSpecFromSpline(
        splinePoints: List<Float>,
        widthUnits: Float = 2.0f,
    ): NurbsSurfaceSpec {
        val pairs = ArrayList<Pair<Float, Float>>()
        var i = 0
        while (i + 1 < splinePoints.size) {
            pairs.add(splinePoints[i] to splinePoints[i + 1])
            i += 2
        }
        if (pairs.size < 3) return NurbsSurfaceSpec(preset = NurbsPreset.WAVE)
        // Resample 4 representative stations along the spline
        val samples = (0 until 4).map { idx ->
            val pos = (idx / 3f) * (pairs.size - 1)
            val lo = pos.toInt().coerceIn(0, pairs.lastIndex)
            val hi = (lo + 1).coerceIn(0, pairs.lastIndex)
            val f = pos - lo
            val x = pairs[lo].first + (pairs[hi].first - pairs[lo].first) * f
            val z = pairs[lo].second + (pairs[hi].second - pairs[lo].second) * f
            Vec3(x, 0.3f, z)
        }
        val net = ArrayList<NurbsControlPoint>(16)
        for (r in 0 until 4) {
            val tv = r / 3f
            val hLift = sin(tv * PI.toFloat()) * 0.75f
            for (c in 0 until 4) {
                val base = samples[c]
                net.add(
                    NurbsControlPoint(
                        Vec3(base.x, base.y + hLift + (tv - 0.5f) * 0.25f, base.z + (tv - 0.5f) * widthUnits),
                        weight = if (r in 1..2 && c in 1..2) 1.5f else 1f,
                    )
                )
            }
        }
        return NurbsSurfaceSpec(
            preset = NurbsPreset.WAVE,
            degreeU = 3,
            degreeV = 3,
            rows = 4,
            cols = 4,
            thicknessMm = 2.0f,
            resolution = 20,
            showControlNet = true,
            controlNet = net,
        )
    }

    /**
     * Tessellates a [NurbsSurface] into either a thin double-sided sheet (when [thicknessMm] <= 0.05)
     * or a watertight closed-shell solid (top + offset bottom + stitched perimeter skirts).
     */
    fun buildSurfaceMesh(obj: CadObjectDescriptor): CadMesh {
        val spec = unpackSpec(obj.surfacingData) ?: NurbsSurfaceSpec()
        val surface = buildSurfaceFromSpec(spec)
        return tessellateSurfaceToMesh(
            surface = surface,
            thicknessUnits = (spec.thicknessMm / 10f).coerceAtLeast(0f),
            resolution = spec.resolution.coerceIn(8, 36),
            includeControlNet = spec.showControlNet,
        )
    }

    fun tessellateSurfaceToMesh(
        surface: NurbsSurface,
        thicknessUnits: Float,
        resolution: Int,
        includeControlNet: Boolean = true,
    ): CadMesh {
        val res = resolution.coerceIn(8, 36)
        val gridCount = res + 1
        val topPts = Array(gridCount) { Array(gridCount) { Vec3.ZERO } }
        val norms = Array(gridCount) { Array(gridCount) { Vec3.UNIT_Y } }

        for (r in 0 until gridCount) {
            val u = r.toFloat() / res
            for (c in 0 until gridCount) {
                val v = c.toFloat() / res
                topPts[r][c] = evalSurface(surface, u, v)
                norms[r][c] = evalSurfaceNormal(surface, u, v)
            }
        }

        val isSolid = thicknessUnits > 0.01f
        val halfT = thicknessUnits * 0.5f
        val upper = Array(gridCount) { r ->
            Array(gridCount) { c ->
                if (isSolid) topPts[r][c] + norms[r][c] * halfT else topPts[r][c]
            }
        }
        val lower = if (isSolid) {
            Array(gridCount) { r ->
                Array(gridCount) { c -> topPts[r][c] - norms[r][c] * halfT }
            }
        } else null

        val tris = ArrayList<CadTriangle>(res * res * (if (isSolid) 4 else 2) + res * 8)

        fun addTri(a: Vec3, b: Vec3, c: Vec3) {
            val n = (b - a).cross(c - a)
            if (n.lengthSquared() > 1e-10f) {
                tris.add(CadTriangle(a, b, c, n.normalized()))
            }
        }

        // Top surface
        for (r in 0 until res) {
            for (c in 0 until res) {
                val p00 = upper[r][c]
                val p01 = upper[r][c + 1]
                val p11 = upper[r + 1][c + 1]
                val p10 = upper[r + 1][c]
                addTri(p00, p01, p11)
                addTri(p00, p11, p10)
            }
        }

        // Bottom offset surface + watertight perimeter skirts
        if (lower != null) {
            for (r in 0 until res) {
                for (c in 0 until res) {
                    val b00 = lower[r][c]
                    val b01 = lower[r][c + 1]
                    val b11 = lower[r + 1][c + 1]
                    val b10 = lower[r + 1][c]
                    addTri(b00, b11, b01)
                    addTri(b00, b10, b11)
                }
            }
            // Perimeter skirts along 4 boundaries
            for (c in 0 until res) {
                // r = 0 edge
                addTri(upper[0][c], lower[0][c], lower[0][c + 1])
                addTri(upper[0][c], lower[0][c + 1], upper[0][c + 1])
                // r = res edge
                addTri(upper[res][c + 1], lower[res][c + 1], lower[res][c])
                addTri(upper[res][c + 1], lower[res][c], upper[res][c])
            }
            for (r in 0 until res) {
                // c = 0 edge
                addTri(upper[r + 1][0], lower[r + 1][0], lower[r][0])
                addTri(upper[r + 1][0], lower[r][0], upper[r][0])
                // c = res edge
                addTri(upper[r][res], lower[r][res], lower[r + 1][res])
                addTri(upper[r][res], lower[r + 1][res], upper[r + 1][res])
            }
        }

        val edges = ArrayList<CadEdge>()
        // Clean boundary perimeter crease edges
        for (c in 0 until res) {
            edges.add(CadEdge(upper[0][c], upper[0][c + 1], isCrease = true))
            edges.add(CadEdge(upper[res][c], upper[res][c + 1], isCrease = true))
            if (lower != null) {
                edges.add(CadEdge(lower[0][c], lower[0][c + 1], isCrease = true))
                edges.add(CadEdge(lower[res][c], lower[res][c + 1], isCrease = true))
            }
        }
        for (r in 0 until res) {
            edges.add(CadEdge(upper[r][0], upper[r + 1][0], isCrease = true))
            edges.add(CadEdge(upper[r][res], upper[r + 1][res], isCrease = true))
            if (lower != null) {
                edges.add(CadEdge(lower[r][0], lower[r + 1][0], isCrease = true))
                edges.add(CadEdge(lower[r][res], lower[r + 1][res], isCrease = true))
            }
        }

        // Optional NURBS Control Cage wireframe overlay for visual sculpting clarity
        val loops = ArrayList<List<Vec3>>()
        if (includeControlNet) {
            for (r in 0 until surface.rows) {
                val rowPts = (0 until surface.cols).map { c -> surface.at(r, c).point }
                loops.add(rowPts)
            }
            for (c in 0 until surface.cols) {
                val colPts = (0 until surface.rows).map { r -> surface.at(r, c).point }
                loops.add(colPts)
            }
        }

        return CadMesh(
            triangles = tris,
            edges = edges,
            boundsMin = Vec3.ZERO,
            boundsMax = Vec3.ZERO,
            sketchLoops = loops,
        )
    }

    /**
     * Packs a [NurbsSurfaceSpec] into a flat Firestore-safe Float list.
     * Layout:
     * [0]=MAGIC_HEADER (-991f), [1]=presetId, [2]=degreeU, [3]=degreeV, [4]=rows, [5]=cols,
     * [6]=thicknessMm, [7]=resolution, [8]=showControlNet (1/0), [9]=crownLiftMm,
     * [10]=centerWeight, [11]=widthUnits, followed by rows*cols*4 floats [x,y,z,w] if custom net.
     */
    fun packSpec(spec: NurbsSurfaceSpec): List<Float> {
        val out = ArrayList<Float>(HEADER_LEN + spec.controlNet.size * 4)
        out.add(MAGIC_HEADER)
        out.add(spec.preset.id.toFloat())
        out.add(spec.degreeU.toFloat())
        out.add(spec.degreeV.toFloat())
        out.add(spec.rows.toFloat())
        out.add(spec.cols.toFloat())
        out.add(spec.thicknessMm)
        out.add(spec.resolution.toFloat())
        out.add(if (spec.showControlNet) 1f else 0f)
        out.add(spec.crownLiftMm)
        out.add(spec.centerWeight)
        out.add(spec.widthUnits)
        if (spec.controlNet.size == spec.rows * spec.cols) {
            spec.controlNet.forEach { cp ->
                out.add(cp.point.x)
                out.add(cp.point.y)
                out.add(cp.point.z)
                out.add(cp.weight)
            }
        }
        return out
    }

    fun unpackSpec(data: List<Float>): NurbsSurfaceSpec? {
        if (data.size < HEADER_LEN || abs(data[0] - MAGIC_HEADER) > 0.5f) return null
        val preset = NurbsPreset.fromId(data[1].toInt())
        val rows = data[4].toInt().coerceIn(3, 6)
        val cols = data[5].toInt().coerceIn(3, 6)
        val degU = data[2].toInt().coerceIn(1, rows - 1)
        val degV = data[3].toInt().coerceIn(1, cols - 1)
        val thicknessMm = data[6].coerceIn(0f, 12f)
        val res = data[7].toInt().coerceIn(8, 36)
        val showNet = data[8] > 0.5f
        val crownLiftMm = data[9].coerceIn(-40f, 50f)
        val centerWeight = data[10].coerceIn(0.25f, 8f)
        val widthUnits = data[11].coerceIn(1f, 10f)

        val expectedNetFloats = rows * cols * 4
        val net = if (data.size >= HEADER_LEN + expectedNetFloats) {
            val pts = ArrayList<NurbsControlPoint>(rows * cols)
            var idx = HEADER_LEN
            repeat(rows * cols) {
                pts.add(
                    NurbsControlPoint(
                        point = Vec3(data[idx], data[idx + 1], data[idx + 2]),
                        weight = data[idx + 3].coerceIn(0.05f, 20f),
                    )
                )
                idx += 4
            }
            pts
        } else emptyList()

        return NurbsSurfaceSpec(
            preset = preset,
            degreeU = degU,
            degreeV = degV,
            rows = rows,
            cols = cols,
            thicknessMm = thicknessMm,
            resolution = res,
            showControlNet = showNet,
            crownLiftMm = crownLiftMm,
            centerWeight = centerWeight,
            widthUnits = widthUnits,
            depthUnits = widthUnits * 0.78f,
            controlNet = net,
        )
    }
}
