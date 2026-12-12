package com.example.cad

import com.example.data.CadObjectDescriptor
import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

enum class CameraPreset(val label: String, val yaw: Float, val pitch: Float) {
    ISO("ISO", 42f, 28f),
    TOP("TOP", 0f, 89f),
    FRONT("FRONT", 0f, 0f),
    RIGHT("RIGHT", 90f, 0f),
}

data class ScreenPoint(
    val x: Float,
    val y: Float,
    val depth: Float,
    val visible: Boolean,
)

data class CadCamera(
    val yawDeg: Float = 42f,
    val pitchDeg: Float = 28f,
    val distance: Float = 9.5f,
    val target: Vec3 = Vec3(0f, 0.5f, 0f),
    val orthographic: Boolean = false,
    val fovDeg: Float = 44f,
) {
    fun basis(): Triple<Vec3, Vec3, Vec3> {
        val yaw = yawDeg * (PI.toFloat() / 180f)
        val pitch = pitchDeg.coerceIn(-89f, 89f) * (PI.toFloat() / 180f)
        val forward = Vec3(
            -sin(yaw) * cos(pitch),
            -sin(pitch),
            -cos(yaw) * cos(pitch),
        ).normalized()
        val worldUp = Vec3(0f, 1f, 0f)
        val right = forward.cross(worldUp).normalized()
        val up = right.cross(forward).normalized()
        return Triple(right, up, forward)
    }

    fun eyePosition(): Vec3 {
        val (_, _, forward) = basis()
        return target - forward * distance
    }

    fun project(world: Vec3, width: Float, height: Float): ScreenPoint {
        if (width <= 1f || height <= 1f) return ScreenPoint(0f, 0f, 0f, false)
        val (right, up, forward) = basis()
        val eye = eyePosition()
        val rel = world - eye
        val camX = rel.dot(right)
        val camY = rel.dot(up)
        val camZ = rel.dot(forward)

        if (!orthographic && camZ <= 0.1f) {
            return ScreenPoint(0f, 0f, camZ, false)
        }

        val scale = if (orthographic) {
            val orthoHalfHeight = max(0.8f, distance * 0.42f)
            (height * 0.5f) / orthoHalfHeight
        } else {
            val halfTan = tan((fovDeg * 0.5f) * (PI.toFloat() / 180f))
            (height * 0.5f) / (camZ * halfTan)
        }

        val sx = width * 0.5f + camX * scale
        val sy = height * 0.5f - camY * scale
        return ScreenPoint(sx, sy, camZ, true)
    }

    fun screenRay(screenX: Float, screenY: Float, width: Float, height: Float): Pair<Vec3, Vec3> {
        val (right, up, forward) = basis()
        val eye = eyePosition()
        val ndcX = (screenX - width * 0.5f) / (height * 0.5f)
        val ndcY = (height * 0.5f - screenY) / (height * 0.5f)

        return if (orthographic) {
            val orthoHalfHeight = max(0.8f, distance * 0.42f)
            val origin = eye + right * (ndcX * orthoHalfHeight) + up * (ndcY * orthoHalfHeight)
            origin to forward
        } else {
            val halfTan = tan((fovDeg * 0.5f) * (PI.toFloat() / 180f))
            val dir = (forward + right * (ndcX * halfTan) + up * (ndcY * halfTan)).normalized()
            eye to dir
        }
    }

    fun intersectPlane(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        plane: SketchPlane,
    ): Vec3? = intersectPlaneFrame(
        screenX = screenX,
        screenY = screenY,
        width = width,
        height = height,
        frame = SketchPlaneFrame.fromSketchPlane(plane),
    )

    fun intersectPlaneFrame(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        frame: SketchPlaneFrame,
    ): Vec3? {
        val (origin, dir) = screenRay(screenX, screenY, width, height)
        val normal = frame.normal
        val denom = dir.dot(normal)
        if (abs(denom) < 1e-4f) return null
        val t = (frame.origin - origin).dot(normal) / denom
        val maxDist = max(200f, distance * 6f)
        if (!orthographic && (t < 0.05f || t > maxDist)) return null
        if (orthographic && abs(t) > max(500f, distance * 8f)) return null
        return origin + dir * t
    }

    fun pickObject(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): String? = pickAllIntersectingObjects(screenX, screenY, width, height, objects, meshes).firstOrNull()

    /**
     * Returns all visible objects intersecting the tap ray sorted front-to-back by depth,
     * enabling overlapping object selection cycling on repeated taps.
     */
    fun pickAllIntersectingObjects(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): List<String> {
        val (origin, dir) = screenRay(screenX, screenY, width, height)
        val byId = objects.associateBy { it.objId }
        val hits = ArrayList<Pair<String, Float>>()

        for (obj in objects) {
            if (!SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = meshes[obj.objId] ?: continue

            if (mesh.triangles.isNotEmpty()) {
                if (!rayIntersectsAabb(origin, dir, mesh.boundsMin, mesh.boundsMax)) continue
                var objMinT = Float.POSITIVE_INFINITY
                for (tri in mesh.triangles) {
                    val t = rayTriangleIntersect(origin, dir, tri.v0, tri.v1, tri.v2)
                    if (t != null && t < objMinT) {
                        objMinT = t
                    }
                }
                if (objMinT.isFinite()) {
                    hits.add(obj.objId to objMinT)
                }
            } else {
                var objMinDepth = Float.POSITIVE_INFINITY
                for (edge in mesh.edges) {
                    val pa = project(edge.a, width, height)
                    val pb = project(edge.b, width, height)
                    if (!pa.visible || !pb.visible) continue
                    val distPx = pointToSegmentDist2D(screenX, screenY, pa.x, pa.y, pb.x, pb.y)
                    if (distPx < 28f && pa.depth < objMinDepth) {
                        objMinDepth = pa.depth
                    }
                }
                if (objMinDepth.isFinite()) {
                    hits.add(obj.objId to objMinDepth)
                }
            }
        }
        hits.sortBy { it.second }
        return hits.map { it.first }
    }

    data class SurfaceRayHit(
        val objId: String,
        val distance: Float,
        val point: Vec3,
        val normal: Vec3,
    )

    fun pickSurfaceHit(
        screenX: Float,
        screenY: Float,
        width: Float,
        height: Float,
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
    ): SurfaceRayHit? {
        val (origin, dir) = screenRay(screenX, screenY, width, height)
        val byId = objects.associateBy { it.objId }
        var bestHit: SurfaceRayHit? = null
        var bestDist = Float.POSITIVE_INFINITY

        for (obj in objects) {
            if (!SceneHierarchy.isEffectivelyVisible(obj, byId)) continue
            val mesh = meshes[obj.objId] ?: continue
            if (mesh.triangles.isEmpty()) continue
            if (!rayIntersectsAabb(origin, dir, mesh.boundsMin, mesh.boundsMax)) continue
            for (tri in mesh.triangles) {
                val t = rayTriangleIntersect(origin, dir, tri.v0, tri.v1, tri.v2)
                if (t != null && t < bestDist) {
                    bestDist = t
                    bestHit = SurfaceRayHit(
                        objId = obj.objId,
                        distance = t,
                        point = origin + dir * t,
                        normal = tri.normal,
                    )
                }
            }
        }
        return bestHit
    }

    private fun rayIntersectsAabb(origin: Vec3, dir: Vec3, bMin: Vec3, bMax: Vec3): Boolean {
        var tMin = 0.01f
        var tMax = 1000f

        fun slab(o: Float, d: Float, lo: Float, hi: Float): Boolean {
            if (abs(d) < 1e-6f) {
                return o >= lo - 0.1f && o <= hi + 0.1f
            }
            var t1 = (lo - o) / d
            var t2 = (hi - o) / d
            if (t1 > t2) {
                val tmp = t1
                t1 = t2
                t2 = tmp
            }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            return tMin <= tMax
        }

        return slab(origin.x, dir.x, bMin.x, bMax.x) &&
            slab(origin.y, dir.y, bMin.y, bMax.y) &&
            slab(origin.z, dir.z, bMin.z, bMax.z)
    }

    internal fun rayTriangleIntersect(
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
        if (abs(a) < 1e-5f) return null
        val f = 1f / a
        val s = origin - v0
        val u = f * s.dot(h)
        if (u < -0.01f || u > 1.01f) return null
        val q = s.cross(e1)
        val v = f * dir.dot(q)
        if (v < -0.01f || u + v > 1.01f) return null
        val t = f * e2.dot(q)
        return if (t > 0.05f) t else null
    }

    private fun pointToSegmentDist2D(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float,
    ): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-4f) {
            val rx = px - ax
            val ry = py - ay
            return kotlin.math.sqrt(rx * rx + ry * ry)
        }
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        val cx = ax + t * dx
        val cy = ay + t * dy
        val rx = px - cx
        val ry = py - cy
        return kotlin.math.sqrt(rx * rx + ry * ry)
    }

    companion object {
        const val MIN_TURNTABLE_PITCH_DEG = 4.6f   // ~0.08 rad
        const val MAX_TURNTABLE_PITCH_DEG = 83.1f  // ~1.45 rad
    }
}
