package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import java.util.Locale
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class ManufacturabilitySeverity {
    OK,
    WARN,
    CRITICAL,
}

enum class MfgProcessMode(
    val label: String,
    val minWallMm: Float,
    val overhangThresholdDeg: Float,
    val severeOverhangDeg: Float,
) {
    FDM(label = "FDM", minWallMm = 1.2f, overhangThresholdDeg = 45f, severeOverhangDeg = 60f),
    CNC(label = "CNC", minWallMm = 1.5f, overhangThresholdDeg = 15f, severeOverhangDeg = 45f),
}

data class ManufacturabilityReport(
    val subjectLabel: String,
    val isWatertight: Boolean,
    val openEdgeCount: Int,
    val minWallThicknessMm: Float,
    val hasThinWallWarning: Boolean,
    val overhangPercent: Float,
    val maxOverhangDeg: Float,
    val hasOverhangWarning: Boolean,
    val triangleCount: Int,
    val severity: ManufacturabilitySeverity,
    val shortBadge: String,
    val issues: List<String>,
    val processMode: MfgProcessMode = MfgProcessMode.FDM,
)

/**
 * Pure-Kotlin 3D printing & CNC pre-flight analyzer evaluating:
 * - Watertightness & exact unmatched open-edge count (2-manifold check)
 * - Minimum wall thickness (bounds + opposing-face proximity sampling)
 * - Downward overhang area % and worst overhang angle from +Y build plate normal (> 45° flagged)
 */
object ManufacturabilityEngine {

    const val MIN_WALL_MM = 1.2f
    const val OVERHANG_THRESHOLD_DEG = 45f
    private const val OVERHANG_MIN_PERCENT = 2.5f

    fun analyzeMesh(
        mesh: CadMesh,
        label: String = "Part",
        processMode: MfgProcessMode = MfgProcessMode.FDM,
    ): ManufacturabilityReport {
        val tris = mesh.triangles
        if (tris.isEmpty()) {
            return ManufacturabilityReport(
                subjectLabel = label,
                isWatertight = false,
                openEdgeCount = 0,
                minWallThicknessMm = 0f,
                hasThinWallWarning = false,
                overhangPercent = 0f,
                maxOverhangDeg = 0f,
                hasOverhangWarning = false,
                triangleCount = 0,
                severity = ManufacturabilitySeverity.OK,
                shortBadge = "EMPTY",
                issues = emptyList(),
                processMode = processMode,
            )
        }

        // 1. Watertightness & unmatched open-edge count
        val openEdges = countOpenHalfEdges(tris)
        val watertight = openEdges == 0

        // 2. Overhang / undercut analysis (excluding flat bottom build-plate faces sitting near minY)
        val minY = mesh.boundsMin.y
        val sizeX = (mesh.boundsMax.x - mesh.boundsMin.x).coerceAtLeast(0f)
        val sizeY = (mesh.boundsMax.y - mesh.boundsMin.y).coerceAtLeast(0f)
        val sizeZ = (mesh.boundsMax.z - mesh.boundsMin.z).coerceAtLeast(0f)
        val bedTolerance = maxOf(0.02f, sizeY * 0.02f)

        var totalArea = 0f
        var overhangArea = 0f
        var maxOverhangDeg = 0f
        val threshDeg = processMode.overhangThresholdDeg
        val overhangCosThreshold = -cos(Math.toRadians((90f - threshDeg).toDouble())).toFloat()

        for (tri in tris) {
            val e1 = tri.v1 - tri.v0
            val e2 = tri.v2 - tri.v0
            val cr = e1.cross(e2)
            val area2 = cr.length()
            if (area2 < 1e-6f) continue
            val area = area2 * 0.5f
            totalArea += area

            val ny = cr.y / area2
            if (ny < 0f) {
                val avgY = (tri.v0.y + tri.v1.y + tri.v2.y) / 3f
                val sitsOnBuildPlate = (avgY - minY) <= bedTolerance && ny < -0.92f
                if (!sitsOnBuildPlate && ny < overhangCosThreshold) {
                    overhangArea += area
                    // Angle measured from vertical wall (0° = vertical, 90° = flat downward ceiling)
                    val angleFromDownDeg = Math.toDegrees(acos((-ny).coerceIn(0f, 1f).toDouble())).toFloat()
                    val overhangFromVertDeg = (90f - angleFromDownDeg).coerceIn(0f, 90f)
                    if (overhangFromVertDeg > maxOverhangDeg) maxOverhangDeg = overhangFromVertDeg
                }
            }
        }
        val overhangPct = if (totalArea > 1e-5f) (overhangArea / totalArea) * 100f else 0f
        val hasOverhang = overhangPct >= OVERHANG_MIN_PERCENT && maxOverhangDeg > threshDeg

        // 3. Minimum wall thickness estimate (bounding-box thin span + sampled opposing-face normal distance)
        val bboxMinMm = min(sizeX, min(sizeY, sizeZ)) * CadUnits.UNITS_TO_MM
        val sampledWallMm = estimateMinOpposingWallMm(tris, bboxMinMm)
        val minWallMm = min(bboxMinMm, sampledWallMm).coerceAtLeast(0f)
        val hasThinWall = minWallMm > 0.01f && minWallMm < processMode.minWallMm

        // 4. Build concise issues + severity + badge
        val issues = ArrayList<String>(3)
        if (!watertight) {
            issues.add("$openEdges open edge${if (openEdges == 1) "" else "s"} — mesh is not watertight")
        }
        if (hasThinWall) {
            issues.add(
                String.format(
                    Locale.US,
                    "Thin wall %.1fmm (< %.1fmm %s min)",
                    minWallMm,
                    processMode.minWallMm,
                    processMode.label,
                ),
            )
        }
        if (hasOverhang) {
            val hint = if (processMode == MfgProcessMode.CNC) "undercut requires 5-axis/flip" else "add supports"
            issues.add(
                String.format(
                    Locale.US,
                    "%s %.0f%% (max %.0f° > %.0f° — %s)",
                    if (processMode == MfgProcessMode.CNC) "Undercut" else "Overhang",
                    overhangPct,
                    maxOverhangDeg,
                    threshDeg,
                    hint,
                ),
            )
        }

        val severity = when {
            !watertight -> ManufacturabilitySeverity.CRITICAL
            hasThinWall || hasOverhang -> ManufacturabilitySeverity.WARN
            else -> ManufacturabilitySeverity.OK
        }

        val shortBadge = when {
            !watertight -> "OPEN $openEdges"
            hasThinWall -> String.format(Locale.US, "THIN %.1fmm", minWallMm)
            hasOverhang -> String.format(Locale.US, "%s %.0f%%", if (processMode == MfgProcessMode.CNC) "UND" else "OVH", overhangPct)
            else -> "${processMode.label} OK"
        }

        return ManufacturabilityReport(
            subjectLabel = label,
            isWatertight = watertight,
            openEdgeCount = openEdges,
            minWallThicknessMm = minWallMm,
            hasThinWallWarning = hasThinWall,
            overhangPercent = overhangPct,
            maxOverhangDeg = maxOverhangDeg,
            hasOverhangWarning = hasOverhang,
            triangleCount = tris.size,
            severity = severity,
            shortBadge = shortBadge,
            issues = issues,
            processMode = processMode,
        )
    }

    /**
     * Evaluates the primary selected solid if present, otherwise returns the worst-case report
     * across visible solid objects in the scene.
     */
    fun analyzeSelectionOrScene(
        objects: List<CadObjectDescriptor>,
        meshes: Map<String, CadMesh>,
        selectedIds: List<String>,
        processMode: MfgProcessMode = MfgProcessMode.FDM,
    ): ManufacturabilityReport? {
        val byId = objects.associateBy { it.objId }
        val selectedSolid = selectedIds
            .mapNotNull { byId[it] }
            .firstOrNull {
                it.visible && (it.kind.isGeometryKind || (it.kind.isSketchKind && it.extrudeHeight > 0.02f))
            }
        if (selectedSolid != null) {
            val mesh = meshes[selectedSolid.objId] ?: return null
            if (mesh.triangles.isEmpty()) return null
            return analyzeMesh(mesh, label = selectedSolid.name, processMode = processMode)
        }

        val visibleSolids = objects.filter {
            it.visible && (it.kind.isGeometryKind || (it.kind.isSketchKind && it.extrudeHeight > 0.02f))
        }
        var worst: ManufacturabilityReport? = null
        for (obj in visibleSolids) {
            val mesh = meshes[obj.objId] ?: continue
            if (mesh.triangles.isEmpty()) continue
            val r = analyzeMesh(mesh, label = obj.name, processMode = processMode)
            if (worst == null || r.severity.ordinal > worst.severity.ordinal ||
                (r.severity == worst.severity && r.openEdgeCount > worst.openEdgeCount)
            ) {
                worst = r
            }
        }
        return worst
    }

    private fun countOpenHalfEdges(tris: List<CadTriangle>): Int {
        data class DirEdge(val a: Long, val b: Long)

        fun q(v: Vec3): Long {
            val qx = (v.x * 10000f).roundToInt().toLong() and 0x1FFFFFL
            val qy = (v.y * 10000f).roundToInt().toLong() and 0x1FFFFFL
            val qz = (v.z * 10000f).roundToInt().toLong() and 0x1FFFFFL
            return (qx shl 42) or (qy shl 21) or qz
        }

        val halfEdges = HashMap<DirEdge, Int>(tris.size * 3)
        for (tri in tris) {
            val a = q(tri.v0)
            val b = q(tri.v1)
            val c = q(tri.v2)
            if (a == b || b == c || c == a) continue
            val pairs = arrayOf(DirEdge(a, b), DirEdge(b, c), DirEdge(c, a))
            for (e in pairs) {
                halfEdges[e] = (halfEdges[e] ?: 0) + 1
            }
        }
        var unmatched = 0
        for ((edge, count) in halfEdges) {
            val revCount = halfEdges[DirEdge(edge.b, edge.a)] ?: 0
            if (count > revCount) unmatched += (count - revCount)
        }
        return unmatched
    }

    /**
     * Strided opposing-face ray proximity check along inward triangle normals to detect
     * thin interior walls (such as hollow shells or narrow ribs) quickly on mobile CPUs.
     */
    private fun estimateMinOpposingWallMm(
        tris: List<CadTriangle>,
        fallbackMm: Float,
    ): Float {
        if (tris.size < 4 || tris.size > 4000) return fallbackMm
        val stride = maxOf(1, tris.size / 48)
        var bestMm = fallbackMm
        var i = 0
        while (i < tris.size) {
            val t = tris[i]
            val e1 = t.v1 - t.v0
            val e2 = t.v2 - t.v0
            val nRaw = e1.cross(e2)
            val nLen = nRaw.length()
            if (nLen > 1e-5f) {
                val n = nRaw / nLen
                val origin = (t.v0 + t.v1 + t.v2) / 3f
                val negN = n * -1f
                // Only inspect opposing faces whose normal points roughly opposite (-dot > 0.7)
                var j = 0
                while (j < tris.size) {
                    if (j != i) {
                        val o = tris[j]
                        val oc = (o.v0 + o.v1 + o.v2) / 3f
                        val delta = oc - origin
                        val along = delta.dot(negN)
                        if (along > 0.015f) {
                            val onLen = (o.v1 - o.v0).cross(o.v2 - o.v0).length()
                            if (onLen > 1e-5f) {
                                val oNorm = (o.v1 - o.v0).cross(o.v2 - o.v0) / onLen
                                if (oNorm.dot(negN) > 0.7f) {
                                    val perpSq = (delta - negN * along).lengthSquared()
                                    if (perpSq < 0.04f) {
                                        val distMm = along * CadUnits.UNITS_TO_MM
                                        if (distMm > 0.1f && distMm < bestMm) {
                                            bestMm = distMm
                                        }
                                    }
                                }
                            }
                        }
                    }
                    j += stride
                }
            }
            i += stride
        }
        return bestMm
    }
}
