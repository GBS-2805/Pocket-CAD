package com.example.cad

import com.example.data.CadObjectDescriptor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class MeasureTargetMode(val label: String) {
    AUTO("Auto"),
    VERTEX("Vertex"),
    FACE("Face"),
    ANGLE_3PT("3-Pt ∠"),
}

enum class MeasurePickKind(val label: String) {
    VERTEX("Vertex"),
    FACE("Face"),
}

data class MeasurePick(
    val objId: String,
    val objName: String,
    val kind: MeasurePickKind,
    val point: Vec3,
    val normal: Vec3? = null,
    val wallExitPoint: Vec3? = null,
    val wallThicknessMm: Float? = null,
)

data class MeasureReadout(
    val distanceMm: Float? = null,
    val deltaXMm: Float? = null,
    val deltaYMm: Float? = null,
    val deltaZMm: Float? = null,
    val angleDeg: Float? = null,
    val angleLabel: String? = null,
    val planeClearanceMm: Float? = null,
    val wallThicknessAMm: Float? = null,
    val wallThicknessBMm: Float? = null,
    val legABMm: Float? = null,
    val legBCMm: Float? = null,
)

object CadMeasurement {

    private const val UNITS_TO_MM = 10f

    fun pickTarget(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        camera: CadCamera,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
        mode: MeasureTargetMode,
        density: Float,
    ): MeasurePick? {
        if (width <= 1f || height <= 1f) return null
        val surfaceHit = camera.pickSurfaceHit(screenX, screenY, width, height, objects, meshes)

        if (mode != MeasureTargetMode.FACE) {
            val maxRadiusPx = (if (mode == MeasureTargetMode.VERTEX) 28f else 22f) * density.coerceAtLeast(1f)
            val vertexPick = pickNearestVertex(
                screenX = screenX,
                screenY = screenY,
                width = width,
                height = height,
                camera = camera,
                objects = objects,
                meshes = meshes,
                surfaceHit = surfaceHit,
                maxRadiusPx = maxRadiusPx,
            )
            if (vertexPick != null) return vertexPick
            if (mode == MeasureTargetMode.VERTEX) return null
        }

        if (surfaceHit != null) {
            val obj = objects.firstOrNull { it.objId == surfaceHit.objId } ?: return null
            val mesh = meshes[obj.objId] ?: return null
            val thickness = computeWallThickness(mesh, surfaceHit.point, surfaceHit.normal)
            return MeasurePick(
                objId = obj.objId,
                objName = obj.name,
                kind = MeasurePickKind.FACE,
                point = surfaceHit.point,
                normal = surfaceHit.normal.normalized(),
                wallExitPoint = thickness?.first,
                wallThicknessMm = thickness?.second,
            )
        }

        return null
    }

    private fun pickNearestVertex(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        camera: CadCamera,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
        surfaceHit: CadCamera.SurfaceRayHit?,
        maxRadiusPx: Float,
    ): MeasurePick? {
        var bestPick: MeasurePick? = null
        var bestScore = Float.POSITIVE_INFINITY
        val byId = objects.associateBy { it.objId }

        for (obj in objects) {
            if (!obj.kind.isGeometryKind || !SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = meshes[obj.objId] ?: continue
            val candidates = collectDistinctVertices(mesh)
            for (v in candidates) {
                val sp = camera.project(v, width, height)
                if (!sp.visible) continue
                // Skip vertices clearly occluded behind the hit solid surface
                if (surfaceHit != null && sp.depth > surfaceHit.distance + 0.25f) continue

                val dx = sp.x - screenX
                val dy = sp.y - screenY
                val distPx = sqrt(dx * dx + dy * dy)
                if (distPx <= maxRadiusPx) {
                    val score = distPx + sp.depth * 0.25f
                    if (score < bestScore) {
                        bestScore = score
                        bestPick = MeasurePick(
                            objId = obj.objId,
                            objName = obj.name,
                            kind = MeasurePickKind.VERTEX,
                            point = v,
                        )
                    }
                }
            }
        }
        return bestPick
    }

    fun collectDistinctVertices(mesh: CadMesh): List<Vec3> {
        val seen = HashSet<Long>(mesh.triangles.size * 2)
        val out = ArrayList<Vec3>(mesh.triangles.size)

        fun tryAdd(v: Vec3) {
            val qx = (v.x * 1000f).roundToInt().toLong() and 0x1FFFFFL
            val qy = (v.y * 1000f).roundToInt().toLong() and 0x1FFFFFL
            val qz = (v.z * 1000f).roundToInt().toLong() and 0x1FFFFFL
            val key = (qx shl 42) or (qy shl 21) or qz
            if (seen.add(key)) {
                out.add(v)
            }
        }

        for (tri in mesh.triangles) {
            tryAdd(tri.v0)
            tryAdd(tri.v1)
            tryAdd(tri.v2)
        }
        for (edge in mesh.edges) {
            tryAdd(edge.a)
            tryAdd(edge.b)
        }
        for (loop in mesh.sketchLoops) {
            for (pt in loop) {
                tryAdd(pt)
            }
        }
        return out
    }

    /**
     * Casts an inward ray opposite the picked face normal through the same solid mesh
     * to find the opposite exiting surface and compute wall thickness in millimeters.
     */
    fun computeWallThickness(
        mesh: CadMesh,
        hitPoint: Vec3,
        faceNormal: Vec3,
    ): Pair<Vec3, Float>? {
        if (mesh.triangles.isEmpty()) return null
        val n = faceNormal.normalized()
        val inward = -n
        val offset = 0.004f
        val origin = hitPoint + inward * offset
        var bestT = Float.POSITIVE_INFINITY

        for (tri in mesh.triangles) {
            // Only exit walls whose outward normal opposes the entry face normal
            if (tri.normal.dot(inward) <= 0.05f) continue
            val t = rayTriangleDistance(origin, inward, tri.v0, tri.v1, tri.v2)
            if (t != null && t > 0.002f && t < bestT) {
                bestT = t
            }
        }

        if (!bestT.isFinite()) return null
        val depthUnits = bestT + offset
        val exitPoint = hitPoint + inward * depthUnits
        return exitPoint to (depthUnits * UNITS_TO_MM)
    }

    private fun rayTriangleDistance(
        origin: Vec3,
        dir: Vec3,
        v0: Vec3,
        v1: Vec3,
        v2: Vec3,
    ): Float? {
        val e1 = v1 - v0
        val e2 = v2 - v0
        val h = dir.cross(e2)
        val a = e1.dot(h)
        if (abs(a) < 1e-6f) return null
        val f = 1f / a
        val s = origin - v0
        val u = f * s.dot(h)
        if (u < -0.002f || u > 1.002f) return null
        val q = s.cross(e1)
        val v = f * dir.dot(q)
        if (v < -0.002f || u + v > 1.002f) return null
        val t = f * e2.dot(q)
        return if (t > 0.002f) t else null
    }

    fun evaluate(picks: List<MeasurePick>): MeasureReadout? {
        if (picks.isEmpty()) return null
        val a = picks[0]
        if (picks.size == 1) {
            return MeasureReadout(
                wallThicknessAMm = a.wallThicknessMm,
            )
        }

        val b = picks[1]
        if (picks.size >= 3) {
            val c = picks[2]
            val legAB = (b.point - a.point).length() * UNITS_TO_MM
            val legBC = (c.point - b.point).length() * UNITS_TO_MM
            val uVec = a.point - b.point
            val vVec = c.point - b.point
            val angleDeg = if (uVec.length() > 1e-5f && vVec.length() > 1e-5f) {
                val dot = uVec.normalized().dot(vVec.normalized()).coerceIn(-1f, 1f)
                acos(dot) * (180f / PI.toFloat())
            } else {
                null
            }
            return MeasureReadout(
                distanceMm = (c.point - a.point).length() * UNITS_TO_MM,
                angleDeg = angleDeg,
                angleLabel = "Corner ∠P1-P2-P3",
                wallThicknessAMm = a.wallThicknessMm,
                wallThicknessBMm = b.wallThicknessMm,
                legABMm = legAB,
                legBCMm = legBC,
            )
        }

        val delta = b.point - a.point
        val distanceMm = delta.length() * UNITS_TO_MM
        val dxMm = abs(delta.x) * UNITS_TO_MM
        val dyMm = abs(delta.y) * UNITS_TO_MM
        val dzMm = abs(delta.z) * UNITS_TO_MM

        var angleDeg: Float? = null
        var angleLabel: String? = null
        var planeClearanceMm: Float? = null

        val nA = a.normal
        val nB = b.normal
        when {
            nA != null && nB != null -> {
                val dot = nA.dot(nB).coerceIn(-1f, 1f)
                angleDeg = acos(dot) * (180f / PI.toFloat())
                angleLabel = "Face Angle"
                if (abs(dot) > 0.99f) {
                    planeClearanceMm = abs(delta.dot(nA)) * UNITS_TO_MM
                }
            }
            nA != null -> {
                planeClearanceMm = abs(delta.dot(nA)) * UNITS_TO_MM
                if (delta.length() > 1e-4f) {
                    val dirDot = abs(delta.normalized().dot(nA)).coerceIn(0f, 1f)
                    angleDeg = 90f - acos(dirDot) * (180f / PI.toFloat())
                    angleLabel = "Pt-Face Slope"
                }
            }
            nB != null -> {
                planeClearanceMm = abs(delta.dot(nB)) * UNITS_TO_MM
                if (delta.length() > 1e-4f) {
                    val dirDot = abs(delta.normalized().dot(nB)).coerceIn(0f, 1f)
                    angleDeg = 90f - acos(dirDot) * (180f / PI.toFloat())
                    angleLabel = "Pt-Face Slope"
                }
            }
        }

        return MeasureReadout(
            distanceMm = distanceMm,
            deltaXMm = dxMm,
            deltaYMm = dyMm,
            deltaZMm = dzMm,
            angleDeg = angleDeg,
            angleLabel = angleLabel,
            planeClearanceMm = planeClearanceMm,
            wallThicknessAMm = a.wallThicknessMm,
            wallThicknessBMm = b.wallThicknessMm,
        )
    }
}
