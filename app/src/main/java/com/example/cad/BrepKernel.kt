package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Pure-Kotlin Analytic Boundary Representation (B-Rep) Kernel.
 *
 * Represents solid CAD geometry via exact topological entities:
 *   BrepSolid -> BrepShell -> BrepFace -> BrepLoop -> BrepCoedge -> BrepEdge -> BrepVertex
 * paired with exact analytic surfaces (Plane, Cylinder, Cone, Sphere, Torus, NURBS patch)
 * and exact analytic curves (Line, Circle, NURBS curve).
 *
 * Validates closed 2-manifold orientation (every edge shared by exactly 2 opposite coedges)
 * and Euler–Poincaré characteristic (χ = V - E + F = 2 - 2g).
 */
sealed class BrepCurve {
    data class LineCurve(val start: Vec3, val end: Vec3) : BrepCurve() {
        val direction: Vec3 get() = (end - start).normalized()
        val length: Float get() = (end - start).length()
    }

    data class CircleCurve(
        val center: Vec3,
        val normal: Vec3,
        val refDir: Vec3,
        val radius: Float,
    ) : BrepCurve()

    data class NurbsCurveGeom(val curve: NurbsCurve) : BrepCurve()
}

sealed class BrepSurface(val kindLabel: String) {
    data class PlaneSurface(
        val origin: Vec3,
        val normal: Vec3,
        val refDir: Vec3,
    ) : BrepSurface("Plane")

    data class CylinderSurface(
        val origin: Vec3,
        val axis: Vec3,
        val refDir: Vec3,
        val radius: Float,
    ) : BrepSurface("Cylinder")

    data class ConeSurface(
        val apex: Vec3,
        val axis: Vec3,
        val refDir: Vec3,
        val baseRadius: Float,
        val halfAngleRad: Float,
    ) : BrepSurface("Cone")

    data class SphereSurface(
        val center: Vec3,
        val radius: Float,
    ) : BrepSurface("Sphere")

    data class TorusSurface(
        val center: Vec3,
        val axis: Vec3,
        val refDir: Vec3,
        val majorRadius: Float,
        val minorRadius: Float,
    ) : BrepSurface("Torus")

    data class NurbsPatchSurface(
        val surface: NurbsSurface,
    ) : BrepSurface("NURBS")
}

data class BrepVertex(
    val id: Int,
    val point: Vec3,
    val tolerance: Float = 1e-4f,
)

data class BrepEdge(
    val id: Int,
    val startVertexId: Int,
    val endVertexId: Int,
    val curve: BrepCurve,
    val tolerance: Float = 1e-4f,
)

data class BrepCoedge(
    val edgeId: Int,
    val sameSense: Boolean,
)

data class BrepLoop(
    val coedges: List<BrepCoedge>,
    val isOuter: Boolean = true,
)

data class BrepFace(
    val id: Int,
    val surface: BrepSurface,
    val outerLoop: BrepLoop,
    val innerLoops: List<BrepLoop> = emptyList(),
    val sameSense: Boolean = true,
)

data class BrepShell(
    val faces: List<BrepFace>,
    val isClosed: Boolean = true,
)

data class BrepSolid(
    val name: String,
    val vertices: List<BrepVertex>,
    val edges: List<BrepEdge>,
    val shell: BrepShell,
    val analyticVolumeUnits3: Float,
    val analyticAreaUnits2: Float,
    val genus: Int = 0,
) {
    val vertexCount: Int get() = vertices.size
    val edgeCount: Int get() = edges.size
    val faceCount: Int get() = shell.faces.size
    val eulerCharacteristic: Int get() = vertexCount - edgeCount + faceCount
    val expectedEuler: Int get() = 2 - 2 * genus

    val volumeMm3: Float
        get() = analyticVolumeUnits3 * (CadKernelMath.UNITS_TO_MM * CadKernelMath.UNITS_TO_MM * CadKernelMath.UNITS_TO_MM)

    val areaMm2: Float
        get() = analyticAreaUnits2 * (CadKernelMath.UNITS_TO_MM * CadKernelMath.UNITS_TO_MM)

    fun isValidClosedManifold(): Boolean {
        if (eulerCharacteristic != expectedEuler) return false
        val useCounts = HashMap<Int, Int>()
        val senseSums = HashMap<Int, Int>()
        for (face in shell.faces) {
            val allLoops = listOf(face.outerLoop) + face.innerLoops
            for (loop in allLoops) {
                for (co in loop.coedges) {
                    useCounts[co.edgeId] = (useCounts[co.edgeId] ?: 0) + 1
                    senseSums[co.edgeId] = (senseSums[co.edgeId] ?: 0) + (if (co.sameSense) 1 else -1)
                }
            }
        }
        return edges.all { e ->
            useCounts[e.id] == 2 && senseSums[e.id] == 0
        }
    }

    fun surfaceTypeCounts(): Map<String, Int> =
        shell.faces.groupingBy { it.surface.kindLabel }.eachCount()

    fun compactBadge(): String = "V$vertexCount E$edgeCount F$faceCount · χ=$eulerCharacteristic"
}

data class BrepTopologyReport(
    val isExactBrep: Boolean,
    val solid: BrepSolid?,
    val summary: String,
)

object BrepKernel {

    fun buildSolid(obj: CadObjectDescriptor): BrepSolid? {
        val pos = Vec3(obj.posX, obj.posY, obj.posZ)
        val rot = Vec3(obj.rotX, obj.rotY, obj.rotZ)
        val scale = Vec3(obj.scaleX, obj.scaleY, obj.scaleZ)
        val raw = when (obj.kind) {
            CadKind.BOX -> buildBox(
                name = obj.name,
                w = max(0.1f, obj.width),
                h = max(0.1f, obj.height),
                d = max(0.1f, obj.depth),
            )
            CadKind.CYLINDER -> buildCylinder(
                name = obj.name,
                radius = max(0.08f, obj.radius),
                height = max(0.1f, obj.height),
            )
            CadKind.SPHERE -> buildSphere(
                name = obj.name,
                radius = max(0.1f, obj.radius),
            )
            CadKind.CONE -> buildCone(
                name = obj.name,
                radius = max(0.08f, obj.radius),
                height = max(0.1f, obj.height),
            )
            CadKind.TORUS -> buildTorus(
                name = obj.name,
                majorRadius = max(0.2f, obj.radius),
                minorRadius = obj.height.coerceIn(0.06f, max(0.12f, obj.radius * 0.45f)),
            )
            CadKind.NURBS_SURFACE -> {
                val spec = NurbsEngine.unpackSpec(obj.surfacingData) ?: NurbsSurfaceSpec()
                buildNurbsShell(obj.name, spec)
            }
            CadKind.SKETCH_RECT -> {
                if (obj.extrudeHeight > 0.02f) {
                    buildBox(obj.name, max(0.1f, obj.width), obj.extrudeHeight, max(0.1f, obj.depth))
                } else null
            }
            CadKind.SKETCH_CIRCLE -> {
                if (obj.extrudeHeight > 0.02f) {
                    buildCylinder(obj.name, max(0.08f, obj.radius), obj.extrudeHeight)
                } else null
            }
            else -> null
        } ?: return null

        return if (pos == Vec3.ZERO && rot == Vec3.ZERO && scale == Vec3(1f, 1f, 1f)) {
            raw
        } else {
            transformSolid(raw, pos, rot, scale)
        }
    }

    fun inspect(obj: CadObjectDescriptor): BrepTopologyReport {
        val solid = buildSolid(obj)
        if (solid != null) {
            val valid = solid.isValidClosedManifold()
            val kinds = solid.surfaceTypeCounts().entries.joinToString(", ") { "${it.value} ${it.key}" }
            return BrepTopologyReport(
                isExactBrep = true,
                solid = solid,
                summary = if (valid) "B-Rep ${solid.compactBadge()} · $kinds" else "B-Rep Open · $kinds",
            )
        }
        return BrepTopologyReport(
            isExactBrep = false,
            solid = null,
            summary = "Mesh fallback (${obj.kind.label})",
        )
    }

    /**
     * Exact analytic box B-Rep: 8 vertices, 12 line edges, 6 plane faces, χ = 2.
     */
    fun buildBox(name: String, w: Float, h: Float, d: Float): BrepSolid {
        val hx = w * 0.5f
        val hy = h * 0.5f
        val hz = d * 0.5f
        val pts = listOf(
            Vec3(-hx, -hy, -hz), // 0
            Vec3(hx, -hy, -hz),  // 1
            Vec3(hx, -hy, hz),   // 2
            Vec3(-hx, -hy, hz),  // 3
            Vec3(-hx, hy, -hz),  // 4
            Vec3(hx, hy, -hz),   // 5
            Vec3(hx, hy, hz),    // 6
            Vec3(-hx, hy, hz),   // 7
        )
        val vertices = pts.mapIndexed { idx, p -> BrepVertex(idx, p) }
        val edgePairs = listOf(
            0 to 1, 1 to 2, 2 to 3, 3 to 0, // 0..3 bottom
            4 to 5, 5 to 6, 6 to 7, 7 to 4, // 4..7 top
            0 to 4, 1 to 5, 2 to 6, 3 to 7, // 8..11 pillars
        )
        val edges = edgePairs.mapIndexed { id, (s, e) ->
            BrepEdge(id, s, e, BrepCurve.LineCurve(pts[s], pts[e]))
        }
        fun co(id: Int, pos: Boolean) = BrepCoedge(id, pos)

        // Every edge appears exactly twice with opposite orientations (closed 2-manifold)
        val faces = listOf(
            BrepFace(0, BrepSurface.PlaneSurface(Vec3(0f, -hy, 0f), Vec3(0f, -1f, 0f), Vec3.UNIT_X), BrepLoop(listOf(co(0, true), co(1, true), co(2, true), co(3, true)))),
            BrepFace(1, BrepSurface.PlaneSurface(Vec3(0f, hy, 0f), Vec3(0f, 1f, 0f), Vec3.UNIT_X), BrepLoop(listOf(co(7, false), co(6, false), co(5, false), co(4, false)))),
            BrepFace(2, BrepSurface.PlaneSurface(Vec3(0f, 0f, -hz), Vec3(0f, 0f, -1f), Vec3.UNIT_X), BrepLoop(listOf(co(0, false), co(8, true), co(4, true), co(9, false)))),
            BrepFace(3, BrepSurface.PlaneSurface(Vec3(hx, 0f, 0f), Vec3(1f, 0f, 0f), Vec3.UNIT_Z), BrepLoop(listOf(co(1, false), co(9, true), co(5, true), co(10, false)))),
            BrepFace(4, BrepSurface.PlaneSurface(Vec3(0f, 0f, hz), Vec3(0f, 0f, 1f), Vec3.UNIT_X), BrepLoop(listOf(co(2, false), co(10, true), co(6, true), co(11, false)))),
            BrepFace(5, BrepSurface.PlaneSurface(Vec3(-hx, 0f, 0f), Vec3(-1f, 0f, 0f), Vec3.UNIT_Z), BrepLoop(listOf(co(3, false), co(11, true), co(7, true), co(8, false)))),
        )
        return BrepSolid(
            name = name,
            vertices = vertices,
            edges = edges,
            shell = BrepShell(faces, isClosed = true),
            analyticVolumeUnits3 = w * h * d,
            analyticAreaUnits2 = 2f * (w * h + w * d + h * d),
            genus = 0,
        )
    }

    /**
     * Exact analytic cylinder B-Rep (seam-split into 2 half-cylinder faces for valid 2-manifold topology):
     * V = 4, E = 6 (4 circular arcs + 2 line seams), F = 4 (2 planes + 2 cylinders), χ = 2.
     */
    fun buildCylinder(name: String, radius: Float, height: Float): BrepSolid {
        val hy = height * 0.5f
        val vPts = listOf(
            Vec3(radius, -hy, 0f),  // 0
            Vec3(-radius, -hy, 0f), // 1
            Vec3(radius, hy, 0f),   // 2
            Vec3(-radius, hy, 0f),  // 3
        )
        val vertices = vPts.mapIndexed { i, p -> BrepVertex(i, p) }
        val botCenter = Vec3(0f, -hy, 0f)
        val topCenter = Vec3(0f, hy, 0f)
        val edges = listOf(
            BrepEdge(0, 0, 1, BrepCurve.CircleCurve(botCenter, Vec3.UNIT_Y, Vec3.UNIT_X, radius)),
            BrepEdge(1, 1, 0, BrepCurve.CircleCurve(botCenter, Vec3.UNIT_Y, -Vec3.UNIT_X, radius)),
            BrepEdge(2, 2, 3, BrepCurve.CircleCurve(topCenter, Vec3.UNIT_Y, Vec3.UNIT_X, radius)),
            BrepEdge(3, 3, 2, BrepCurve.CircleCurve(topCenter, Vec3.UNIT_Y, -Vec3.UNIT_X, radius)),
            BrepEdge(4, 0, 2, BrepCurve.LineCurve(vPts[0], vPts[2])),
            BrepEdge(5, 1, 3, BrepCurve.LineCurve(vPts[1], vPts[3])),
        )
        fun co(id: Int, pos: Boolean) = BrepCoedge(id, pos)
        val faces = listOf(
            BrepFace(0, BrepSurface.PlaneSurface(botCenter, -Vec3.UNIT_Y, Vec3.UNIT_X), BrepLoop(listOf(co(0, true), co(1, true)))),
            BrepFace(1, BrepSurface.PlaneSurface(topCenter, Vec3.UNIT_Y, Vec3.UNIT_X), BrepLoop(listOf(co(2, false), co(3, false)))),
            BrepFace(2, BrepSurface.CylinderSurface(botCenter, Vec3.UNIT_Y, Vec3.UNIT_X, radius), BrepLoop(listOf(co(0, false), co(4, true), co(2, true), co(5, false)))),
            BrepFace(3, BrepSurface.CylinderSurface(botCenter, Vec3.UNIT_Y, -Vec3.UNIT_X, radius), BrepLoop(listOf(co(1, false), co(5, true), co(3, true), co(4, false)))),
        )
        val pi = PI.toFloat()
        return BrepSolid(
            name = name,
            vertices = vertices,
            edges = edges,
            shell = BrepShell(faces, isClosed = true),
            analyticVolumeUnits3 = pi * radius * radius * height,
            analyticAreaUnits2 = 2f * pi * radius * (radius + height),
            genus = 0,
        )
    }

    /**
     * Exact analytic sphere B-Rep (two hemispheres sharing equator):
     * V = 2, E = 2 (equator circular arcs), F = 2 (sphere faces), χ = 2.
     */
    fun buildSphere(name: String, radius: Float): BrepSolid {
        val vertices = listOf(
            BrepVertex(0, Vec3(radius, 0f, 0f)),
            BrepVertex(1, Vec3(-radius, 0f, 0f)),
        )
        val edges = listOf(
            BrepEdge(0, 0, 1, BrepCurve.CircleCurve(Vec3.ZERO, Vec3.UNIT_Y, Vec3.UNIT_X, radius)),
            BrepEdge(1, 1, 0, BrepCurve.CircleCurve(Vec3.ZERO, Vec3.UNIT_Y, -Vec3.UNIT_X, radius)),
        )
        val faces = listOf(
            BrepFace(0, BrepSurface.SphereSurface(Vec3.ZERO, radius), BrepLoop(listOf(BrepCoedge(0, true), BrepCoedge(1, true)))),
            BrepFace(1, BrepSurface.SphereSurface(Vec3.ZERO, radius), BrepLoop(listOf(BrepCoedge(1, false), BrepCoedge(0, false)))),
        )
        val pi = PI.toFloat()
        return BrepSolid(
            name = name,
            vertices = vertices,
            edges = edges,
            shell = BrepShell(faces, isClosed = true),
            analyticVolumeUnits3 = (4f / 3f) * pi * radius * radius * radius,
            analyticAreaUnits2 = 4f * pi * radius * radius,
            genus = 0,
        )
    }

    /**
     * Exact analytic cone B-Rep (base circle split into 2 arcs + apex + 2 seam lines):
     * V = 3, E = 4, F = 3, χ = 2.
     */
    fun buildCone(name: String, radius: Float, height: Float): BrepSolid {
        val hy = height * 0.5f
        val apex = Vec3(0f, hy, 0f)
        val baseCenter = Vec3(0f, -hy, 0f)
        val vPts = listOf(
            Vec3(radius, -hy, 0f),  // 0
            Vec3(-radius, -hy, 0f), // 1
            apex,                   // 2
        )
        val vertices = vPts.mapIndexed { i, p -> BrepVertex(i, p) }
        val halfAngle = atan2(radius, height)
        val edges = listOf(
            BrepEdge(0, 0, 1, BrepCurve.CircleCurve(baseCenter, Vec3.UNIT_Y, Vec3.UNIT_X, radius)),
            BrepEdge(1, 1, 0, BrepCurve.CircleCurve(baseCenter, Vec3.UNIT_Y, -Vec3.UNIT_X, radius)),
            BrepEdge(2, 0, 2, BrepCurve.LineCurve(vPts[0], apex)),
            BrepEdge(3, 1, 2, BrepCurve.LineCurve(vPts[1], apex)),
        )
        fun co(id: Int, pos: Boolean) = BrepCoedge(id, pos)
        val faces = listOf(
            BrepFace(0, BrepSurface.PlaneSurface(baseCenter, -Vec3.UNIT_Y, Vec3.UNIT_X), BrepLoop(listOf(co(0, true), co(1, true)))),
            BrepFace(1, BrepSurface.ConeSurface(apex, -Vec3.UNIT_Y, Vec3.UNIT_X, radius, halfAngle), BrepLoop(listOf(co(0, false), co(2, true), co(3, false)))),
            BrepFace(2, BrepSurface.ConeSurface(apex, -Vec3.UNIT_Y, -Vec3.UNIT_X, radius, halfAngle), BrepLoop(listOf(co(1, false), co(3, true), co(2, false)))),
        )
        val pi = PI.toFloat()
        val slant = kotlin.math.sqrt(radius * radius + height * height)
        return BrepSolid(
            name = name,
            vertices = vertices,
            edges = edges,
            shell = BrepShell(faces, isClosed = true),
            analyticVolumeUnits3 = (1f / 3f) * pi * radius * radius * height,
            analyticAreaUnits2 = pi * radius * (radius + slant),
            genus = 0,
        )
    }

    /**
     * Exact genus-1 torus B-Rep (2×2 patch decomposition along major/minor circles):
     * V = 4, E = 8, F = 4, χ = 0 (2 - 2·1).
     */
    fun buildTorus(name: String, majorRadius: Float, minorRadius: Float): BrepSolid {
        val rOut = majorRadius + minorRadius
        val rIn = max(0.05f, majorRadius - minorRadius)
        val vPts = listOf(
            Vec3(rOut, 0f, 0f),  // 0
            Vec3(-rOut, 0f, 0f), // 1
            Vec3(rIn, 0f, 0f),   // 2
            Vec3(-rIn, 0f, 0f),  // 3
        )
        val vertices = vPts.mapIndexed { i, p -> BrepVertex(i, p) }
        val edges = listOf(
            // Major arcs (4)
            BrepEdge(0, 0, 1, BrepCurve.CircleCurve(Vec3.ZERO, Vec3.UNIT_Y, Vec3.UNIT_X, rOut)),
            BrepEdge(1, 1, 0, BrepCurve.CircleCurve(Vec3.ZERO, Vec3.UNIT_Y, -Vec3.UNIT_X, rOut)),
            BrepEdge(2, 2, 3, BrepCurve.CircleCurve(Vec3.ZERO, Vec3.UNIT_Y, Vec3.UNIT_X, rIn)),
            BrepEdge(3, 3, 2, BrepCurve.CircleCurve(Vec3.ZERO, Vec3.UNIT_Y, -Vec3.UNIT_X, rIn)),
            // Minor arcs (4)
            BrepEdge(4, 0, 2, BrepCurve.CircleCurve(Vec3(majorRadius, 0f, 0f), Vec3.UNIT_Z, Vec3.UNIT_X, minorRadius)),
            BrepEdge(5, 2, 0, BrepCurve.CircleCurve(Vec3(majorRadius, 0f, 0f), Vec3.UNIT_Z, -Vec3.UNIT_X, minorRadius)),
            BrepEdge(6, 1, 3, BrepCurve.CircleCurve(Vec3(-majorRadius, 0f, 0f), Vec3.UNIT_Z, -Vec3.UNIT_X, minorRadius)),
            BrepEdge(7, 3, 1, BrepCurve.CircleCurve(Vec3(-majorRadius, 0f, 0f), Vec3.UNIT_Z, Vec3.UNIT_X, minorRadius)),
        )
        fun co(id: Int, pos: Boolean) = BrepCoedge(id, pos)
        val surf = BrepSurface.TorusSurface(Vec3.ZERO, Vec3.UNIT_Y, Vec3.UNIT_X, majorRadius, minorRadius)
        val faces = listOf(
            BrepFace(0, surf, BrepLoop(listOf(co(0, true), co(6, true), co(2, false), co(4, false)))),
            BrepFace(1, surf, BrepLoop(listOf(co(1, true), co(4, true), co(3, false), co(6, false)))),
            BrepFace(2, surf, BrepLoop(listOf(co(2, true), co(7, true), co(0, false), co(5, false)))),
            BrepFace(3, surf, BrepLoop(listOf(co(3, true), co(5, true), co(1, false), co(7, false)))),
        )
        val pi = PI.toFloat()
        return BrepSolid(
            name = name,
            vertices = vertices,
            edges = edges,
            shell = BrepShell(faces, isClosed = true),
            analyticVolumeUnits3 = 2f * pi * pi * majorRadius * minorRadius * minorRadius,
            analyticAreaUnits2 = 4f * pi * pi * majorRadius * minorRadius,
            genus = 1,
        )
    }

    /**
     * Closed 6-face B-Rep solid wrapping a rational NURBS surface shell:
     * Top + offset bottom NurbsPatchSurfaces + 4 ruled skirt boundary faces, V=8, E=12, F=6, χ=2.
     */
    fun buildNurbsShell(name: String, spec: NurbsSurfaceSpec): BrepSolid {
        val topSurf = NurbsEngine.buildSurfaceFromSpec(spec)
        val halfT = (spec.thicknessMm / 10f).coerceAtLeast(0.05f) * 0.5f
        val botNet = ArrayList<NurbsControlPoint>(topSurf.controlNet.size)
        for (r in 0 until topSurf.rows) {
            val u = if (topSurf.rows > 1) r.toFloat() / (topSurf.rows - 1) else 0.5f
            for (c in 0 until topSurf.cols) {
                val v = if (topSurf.cols > 1) c.toFloat() / (topSurf.cols - 1) else 0.5f
                val cp = topSurf.at(r, c)
                val n = NurbsEngine.evalSurfaceNormal(topSurf, u, v)
                botNet.add(NurbsControlPoint(cp.point - n * (halfT * 2f), cp.weight))
            }
        }
        val botSurf = topSurf.copy(controlNet = botNet)

        // 8 corner vertices of the thickened B-Rep NURBS patch
        val c00 = NurbsEngine.evalSurface(topSurf, 0f, 0f)
        val c10 = NurbsEngine.evalSurface(topSurf, 1f, 0f)
        val c11 = NurbsEngine.evalSurface(topSurf, 1f, 1f)
        val c01 = NurbsEngine.evalSurface(topSurf, 0f, 1f)
        val b00 = NurbsEngine.evalSurface(botSurf, 0f, 0f)
        val b10 = NurbsEngine.evalSurface(botSurf, 1f, 0f)
        val b11 = NurbsEngine.evalSurface(botSurf, 1f, 1f)
        val b01 = NurbsEngine.evalSurface(botSurf, 0f, 1f)

        val vPts = listOf(b00, b10, b11, b01, c00, c10, c11, c01)
        val vertices = vPts.mapIndexed { i, p -> BrepVertex(i, p) }

        fun rowCurve(surf: NurbsSurface, rowIdx: Int): NurbsCurve =
            NurbsCurve(surf.degreeV, (0 until surf.cols).map { surf.at(rowIdx, it) }, surf.knotsV)

        fun colCurve(surf: NurbsSurface, colIdx: Int): NurbsCurve =
            NurbsCurve(surf.degreeU, (0 until surf.rows).map { surf.at(it, colIdx) }, surf.knotsU)

        fun reverseCurve(c: NurbsCurve): NurbsCurve {
            val kMax = c.knots.lastOrNull() ?: 1f
            val kMin = c.knots.firstOrNull() ?: 0f
            return NurbsCurve(
                degree = c.degree,
                controlPoints = c.controlPoints.reversed(),
                knots = c.knots.reversed().map { kMax + kMin - it },
            )
        }

        val edges = listOf(
            // Bottom boundary NURBS curves (0..3) — oriented startVertex -> endVertex
            BrepEdge(0, 0, 1, BrepCurve.NurbsCurveGeom(colCurve(botSurf, 0))),
            BrepEdge(1, 1, 2, BrepCurve.NurbsCurveGeom(rowCurve(botSurf, botSurf.rows - 1))),
            BrepEdge(2, 2, 3, BrepCurve.NurbsCurveGeom(reverseCurve(colCurve(botSurf, botSurf.cols - 1)))),
            BrepEdge(3, 3, 0, BrepCurve.NurbsCurveGeom(reverseCurve(rowCurve(botSurf, 0)))),
            // Top boundary NURBS curves (4..7) — oriented startVertex -> endVertex
            BrepEdge(4, 4, 5, BrepCurve.NurbsCurveGeom(colCurve(topSurf, 0))),
            BrepEdge(5, 5, 6, BrepCurve.NurbsCurveGeom(rowCurve(topSurf, topSurf.rows - 1))),
            BrepEdge(6, 6, 7, BrepCurve.NurbsCurveGeom(reverseCurve(colCurve(topSurf, topSurf.cols - 1)))),
            BrepEdge(7, 7, 4, BrepCurve.NurbsCurveGeom(reverseCurve(rowCurve(topSurf, 0)))),
            // 4 corner thickness edges (8..11)
            BrepEdge(8, 0, 4, BrepCurve.LineCurve(b00, c00)),
            BrepEdge(9, 1, 5, BrepCurve.LineCurve(b10, c10)),
            BrepEdge(10, 2, 6, BrepCurve.LineCurve(b11, c11)),
            BrepEdge(11, 3, 7, BrepCurve.LineCurve(b01, c01)),
        )
        fun co(id: Int, pos: Boolean) = BrepCoedge(id, pos)
        val faces = listOf(
            BrepFace(0, BrepSurface.NurbsPatchSurface(botSurf), BrepLoop(listOf(co(0, true), co(1, true), co(2, true), co(3, true))), sameSense = false),
            BrepFace(1, BrepSurface.NurbsPatchSurface(topSurf), BrepLoop(listOf(co(7, false), co(6, false), co(5, false), co(4, false))), sameSense = true),
            BrepFace(2, BrepSurface.PlaneSurface(b00, (c10 - c00).cross(b00 - c00).normalized(), (c10 - c00).normalized()), BrepLoop(listOf(co(0, false), co(8, true), co(4, true), co(9, false)))),
            BrepFace(3, BrepSurface.PlaneSurface(b10, (c11 - c10).cross(b10 - c10).normalized(), (c11 - c10).normalized()), BrepLoop(listOf(co(1, false), co(9, true), co(5, true), co(10, false)))),
            BrepFace(4, BrepSurface.PlaneSurface(b11, (c01 - c11).cross(b11 - c11).normalized(), (c01 - c11).normalized()), BrepLoop(listOf(co(2, false), co(10, true), co(6, true), co(11, false)))),
            BrepFace(5, BrepSurface.PlaneSurface(b01, (c00 - c01).cross(b01 - c01).normalized(), (c00 - c01).normalized()), BrepLoop(listOf(co(3, false), co(11, true), co(7, true), co(8, false)))),
        )
        val approxArea = 2f * spec.widthUnits * spec.depthUnits
        val approxVol = spec.widthUnits * spec.depthUnits * (halfT * 2f)
        return BrepSolid(
            name = name,
            vertices = vertices,
            edges = edges,
            shell = BrepShell(faces, isClosed = true),
            analyticVolumeUnits3 = approxVol,
            analyticAreaUnits2 = approxArea,
            genus = 0,
        )
    }

    private fun transformSolid(solid: BrepSolid, pos: Vec3, rot: Vec3, scale: Vec3): BrepSolid {
        val avgScale = (abs(scale.x) + abs(scale.y) + abs(scale.z)) / 3f
        val volScale = abs(scale.x * scale.y * scale.z)
        val areaScale = avgScale * avgScale

        fun tp(p: Vec3) = CadTransform.transformPoint(p, pos, rot, scale)
        fun tn(n: Vec3) = CadTransform.transformNormal(n, rot, scale)
        fun td(d: Vec3) = CadTransform.rotateEuler(d, rot.x, rot.y, rot.z).normalized()

        val newVerts = solid.vertices.map { it.copy(point = tp(it.point)) }
        val newEdges = solid.edges.map { e ->
            val newCurve = when (val c = e.curve) {
                is BrepCurve.LineCurve -> BrepCurve.LineCurve(tp(c.start), tp(c.end))
                is BrepCurve.CircleCurve -> BrepCurve.CircleCurve(tp(c.center), tn(c.normal), td(c.refDir), c.radius * avgScale)
                is BrepCurve.NurbsCurveGeom -> BrepCurve.NurbsCurveGeom(
                    c.curve.copy(controlPoints = c.curve.controlPoints.map { cp -> cp.copy(point = tp(cp.point)) }),
                )
            }
            e.copy(curve = newCurve)
        }
        val newFaces = solid.shell.faces.map { f ->
            val newSurf = when (val s = f.surface) {
                is BrepSurface.PlaneSurface -> BrepSurface.PlaneSurface(tp(s.origin), tn(s.normal), td(s.refDir))
                is BrepSurface.CylinderSurface -> BrepSurface.CylinderSurface(tp(s.origin), td(s.axis), td(s.refDir), s.radius * avgScale)
                is BrepSurface.ConeSurface -> BrepSurface.ConeSurface(tp(s.apex), td(s.axis), td(s.refDir), s.baseRadius * avgScale, s.halfAngleRad)
                is BrepSurface.SphereSurface -> BrepSurface.SphereSurface(tp(s.center), s.radius * avgScale)
                is BrepSurface.TorusSurface -> BrepSurface.TorusSurface(tp(s.center), td(s.axis), td(s.refDir), s.majorRadius * avgScale, s.minorRadius * avgScale)
                is BrepSurface.NurbsPatchSurface -> BrepSurface.NurbsPatchSurface(
                    s.surface.copy(controlNet = s.surface.controlNet.map { cp -> cp.copy(point = tp(cp.point)) }),
                )
            }
            f.copy(surface = newSurf)
        }
        return solid.copy(
            vertices = newVerts,
            edges = newEdges,
            shell = solid.shell.copy(faces = newFaces),
            analyticVolumeUnits3 = solid.analyticVolumeUnits3 * volScale,
            analyticAreaUnits2 = solid.analyticAreaUnits2 * areaScale,
        )
    }
}
