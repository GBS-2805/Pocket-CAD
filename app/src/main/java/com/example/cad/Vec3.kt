package com.example.cad

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun div(s: Float) = Vec3(x / s, y / s, z / s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)

    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z

    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x,
    )

    fun lengthSquared(): Float = x * x + y * y + z * z

    fun length(): Float = sqrt(lengthSquared())

    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }

    fun lerp(o: Vec3, t: Float): Vec3 = Vec3(
        x + (o.x - x) * t,
        y + (o.y - y) * t,
        z + (o.z - z) * t,
    )

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val UNIT_X = Vec3(1f, 0f, 0f)
        val UNIT_Y = Vec3(0f, 1f, 0f)
        val UNIT_Z = Vec3(0f, 0f, 1f)

        fun min(a: Vec3, b: Vec3) = Vec3(
            kotlin.math.min(a.x, b.x),
            kotlin.math.min(a.y, b.y),
            kotlin.math.min(a.z, b.z),
        )

        fun max(a: Vec3, b: Vec3) = Vec3(
            kotlin.math.max(a.x, b.x),
            kotlin.math.max(a.y, b.y),
            kotlin.math.max(a.z, b.z),
        )
    }
}

object CadTransform {
    private const val DEG_TO_RAD = (Math.PI / 180.0).toFloat()

    fun rotateEuler(v: Vec3, rotDegX: Float, rotDegY: Float, rotDegZ: Float): Vec3 {
        val rx = rotDegX * DEG_TO_RAD
        val ry = rotDegY * DEG_TO_RAD
        val rz = rotDegZ * DEG_TO_RAD

        // Rotate X
        val cx = cos(rx)
        val sx = sin(rx)
        val y1 = v.y * cx - v.z * sx
        val z1 = v.y * sx + v.z * cx
        val x1 = v.x

        // Rotate Y
        val cy = cos(ry)
        val sy = sin(ry)
        val x2 = x1 * cy + z1 * sy
        val z2 = -x1 * sy + z1 * cy
        val y2 = y1

        // Rotate Z
        val cz = cos(rz)
        val sz = sin(rz)
        val x3 = x2 * cz - y2 * sz
        val y3 = x2 * sz + y2 * cz
        return Vec3(x3, y3, z2)
    }

    fun transformPoint(
        local: Vec3,
        pos: Vec3,
        rotDeg: Vec3,
        scale: Vec3,
    ): Vec3 {
        val scaled = Vec3(local.x * scale.x, local.y * scale.y, local.z * scale.z)
        val rotated = rotateEuler(scaled, rotDeg.x, rotDeg.y, rotDeg.z)
        return rotated + pos
    }

    fun transformNormal(
        localNormal: Vec3,
        rotDeg: Vec3,
        scale: Vec3,
    ): Vec3 {
        val invScale = Vec3(
            if (kotlin.math.abs(scale.x) > 1e-4f) localNormal.x / scale.x else localNormal.x,
            if (kotlin.math.abs(scale.y) > 1e-4f) localNormal.y / scale.y else localNormal.y,
            if (kotlin.math.abs(scale.z) > 1e-4f) localNormal.z / scale.z else localNormal.z,
        )
        return rotateEuler(invScale, rotDeg.x, rotDeg.y, rotDeg.z).normalized()
    }
}
