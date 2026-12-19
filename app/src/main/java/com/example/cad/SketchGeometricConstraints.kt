package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchConstraint
import com.example.data.SketchConstraintKind
import com.example.data.SketchPlaneFrame
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Reference to a picked 2D sketch entity (either an edge on a profile, or a whole circle/center).
 */
data class ConstraintPickRef(
    val objId: String,
    val edgeIndex: Int = 0,
    val isCenterOrCircle: Boolean = false,
)

data class GeometricConstraintResult(
    val updatedObjects: List<CadObjectDescriptor>,
    val constraint: SketchConstraint,
    val message: String,
)

data class ConstraintGlyph2D(
    val id: String,
    val kind: SketchConstraintKind,
    val symbol: String,
    val anchor3D: Vec3,
    val partnerAnchor3D: Vec3? = null,
)

/**
 * Pure-Kotlin 2D geometric constraint engine supporting both intra-sketch and cross-sketch
 * Parallel (∥), Perpendicular (⊥), Concentric (◎), and Equal (=) constraints directly inside
 * the active [SketchPlaneFrame] grid editor.
 *
 * The first picked entity acts as the anchored reference; the second picked entity is solved
 * to match it precisely while preserving Undo/Redo friendliness and Firestore/Codec parity.
 */
object SketchGeometricConstraints {

    private const val EPS = 1e-4f

    val SUPPORTED_KINDS: List<SketchConstraintKind> = listOf(
        SketchConstraintKind.PARALLEL,
        SketchConstraintKind.PERPENDICULAR,
        SketchConstraintKind.CONCENTRIC,
        SketchConstraintKind.EQUAL_LENGTH,
    )

    fun isSupported(kind: SketchConstraintKind): Boolean = kind in SUPPORTED_KINDS

    fun applyGeometricConstraint(
        kind: SketchConstraintKind,
        first: ConstraintPickRef,
        second: ConstraintPickRef,
        allObjects: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
    ): GeometricConstraintResult? {
        if (!isSupported(kind)) return null
        val refObj = allObjects.firstOrNull { it.objId == first.objId } ?: return null
        val targetObj = allObjects.firstOrNull { it.objId == second.objId } ?: return null
        if (!refObj.kind.isSketchKind || refObj.kind == CadKind.SKETCH_TEXT) return null
        if (!targetObj.kind.isSketchKind || targetObj.kind == CadKind.SKETCH_TEXT) return null

        return when (kind) {
            SketchConstraintKind.PARALLEL -> applyParallelOrPerp(
                kind = kind,
                perpendicular = false,
                refObj = refObj,
                refEdge = first.edgeIndex,
                targetObj = targetObj,
                targetEdge = second.edgeIndex,
                allObjects = allObjects,
                frame = frame,
            )
            SketchConstraintKind.PERPENDICULAR -> applyParallelOrPerp(
                kind = kind,
                perpendicular = true,
                refObj = refObj,
                refEdge = first.edgeIndex,
                targetObj = targetObj,
                targetEdge = second.edgeIndex,
                allObjects = allObjects,
                frame = frame,
            )
            SketchConstraintKind.CONCENTRIC -> applyConcentric(
                refObj = refObj,
                targetObj = targetObj,
                allObjects = allObjects,
                frame = frame,
            )
            SketchConstraintKind.EQUAL_LENGTH -> applyEqual(
                refObj = refObj,
                refEdge = first.edgeIndex,
                targetObj = targetObj,
                targetEdge = second.edgeIndex,
                allObjects = allObjects,
                frame = frame,
            )
            else -> null
        }
    }

    private fun applyParallelOrPerp(
        kind: SketchConstraintKind,
        perpendicular: Boolean,
        refObj: CadObjectDescriptor,
        refEdge: Int,
        targetObj: CadObjectDescriptor,
        targetEdge: Int,
        allObjects: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
    ): GeometricConstraintResult? {
        if (refObj.kind == CadKind.SKETCH_CIRCLE || targetObj.kind == CadKind.SKETCH_CIRCLE) return null
        val isSameObj = refObj.objId == targetObj.objId
        if (isSameObj && refEdge == targetEdge) return null

        val refLoop = SketchGridTools.getSketchLoopInFrame(refObj, frame)
        if (refLoop.size < 3) return null
        val rIdx = wrap(refEdge, refLoop.size)
        val refA = refLoop[rIdx]
        val refB = refLoop[(rIdx + 1) % refLoop.size]
        val refDirRaw = refB - refA
        val refLen = refDirRaw.length()
        if (refLen < EPS) return null
        val uRef = Vec2(refDirRaw.u / refLen, refDirRaw.v / refLen)

        val targetLoop = SketchGridTools.getSketchLoopInFrame(targetObj, frame).toMutableList()
        if (targetLoop.size < 3) return null
        val tIdx = wrap(targetEdge, targetLoop.size)
        val tNext = (tIdx + 1) % targetLoop.size
        val a = targetLoop[tIdx]
        val b = targetLoop[tNext]
        val dirRaw = b - a
        val len = dirRaw.length()
        if (len < EPS) return null
        val uCur = Vec2(dirRaw.u / len, dirRaw.v / len)

        val desiredDir = if (perpendicular) {
            val p1 = Vec2(-uRef.v, uRef.u)
            val p2 = Vec2(uRef.v, -uRef.u)
            if (dot(uCur, p1) >= dot(uCur, p2)) p1 else p2
        } else {
            val sign = if (dot(uCur, uRef) >= 0f) 1f else -1f
            Vec2(uRef.u * sign, uRef.v * sign)
        }

        val mid = (a + b) * 0.5f
        val half = len * 0.5f
        targetLoop[tIdx] = Vec2(mid.u - desiredDir.u * half, mid.v - desiredDir.v * half)
        targetLoop[tNext] = Vec2(mid.u + desiredDir.u * half, mid.v + desiredDir.v * half)

        val constraint = SketchConstraint(
            id = "sc_${kind.id}_${System.nanoTime()}",
            kind = kind,
            edgeA = tIdx,
            edgeB = rIdx,
            partnerObjId = if (isSameObj) null else refObj.objId,
        )

        val baseUpdated = SketchGridTools.replaceLoopFromFrame(targetObj, targetLoop, frame)
        val mergedConstraints = targetObj.sketchConstraints.filterNot {
            it.kind == kind &&
                it.edgeA == tIdx &&
                it.edgeB == rIdx &&
                it.partnerObjId == constraint.partnerObjId
        } + constraint
        val finalObj = baseUpdated.copy(sketchConstraints = mergedConstraints)

        val nextObjects = allObjects.map { if (it.objId == targetObj.objId) finalObj else it }
        val tag = if (perpendicular) "⊥ Perpendicular" else "∥ Parallel"
        val scope = if (isSameObj) "E${tIdx + 1} to E${rIdx + 1}" else "\"${targetObj.name}\" to \"${refObj.name}\""
        return GeometricConstraintResult(
            updatedObjects = nextObjects,
            constraint = constraint,
            message = "Applied $tag ($scope)",
        )
    }

    private fun applyConcentric(
        refObj: CadObjectDescriptor,
        targetObj: CadObjectDescriptor,
        allObjects: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
    ): GeometricConstraintResult? {
        if (refObj.objId == targetObj.objId) return null
        val refCenter2D = SketchGridTools.getSketchCenterInFrame(refObj, frame) ?: return null
        val targetCenter2D = SketchGridTools.getSketchCenterInFrame(targetObj, frame) ?: return null

        val deltaUv = refCenter2D - targetCenter2D
        val curOrigin3 = Vec3(targetObj.posX, targetObj.posY, targetObj.posZ)
        val curOriginUv = frame.toPlane2D(curOrigin3)
        val shiftedOriginUv = curOriginUv + deltaUv
        val deltaWorld = frame.toWorld3D(shiftedOriginUv) - frame.toWorld3D(curOriginUv)
        val nextPos = curOrigin3 + deltaWorld

        val constraint = SketchConstraint(
            id = "sc_concentric_${System.nanoTime()}",
            kind = SketchConstraintKind.CONCENTRIC,
            edgeA = 0,
            edgeB = 0,
            partnerObjId = refObj.objId,
        )
        val mergedConstraints = targetObj.sketchConstraints.filterNot {
            it.kind == SketchConstraintKind.CONCENTRIC
        } + constraint

        val finalObj = targetObj.copy(
            posX = nextPos.x,
            posY = nextPos.y,
            posZ = nextPos.z,
            sketchConstraints = mergedConstraints,
        )
        val nextObjects = allObjects.map { if (it.objId == targetObj.objId) finalObj else it }
        return GeometricConstraintResult(
            updatedObjects = nextObjects,
            constraint = constraint,
            message = "Applied ◎ Concentric (\"${targetObj.name}\" centered on \"${refObj.name}\")",
        )
    }

    private fun applyEqual(
        refObj: CadObjectDescriptor,
        refEdge: Int,
        targetObj: CadObjectDescriptor,
        targetEdge: Int,
        allObjects: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
    ): GeometricConstraintResult? {
        val isSameObj = refObj.objId == targetObj.objId

        // Case 1: Two circles -> match radius / diameter
        if (refObj.kind == CadKind.SKETCH_CIRCLE && targetObj.kind == CadKind.SKETCH_CIRCLE) {
            if (isSameObj) return null
            val refR = refObj.radius.coerceAtLeast(0.15f)
            val refRMm = CadUnits.toMm(refR)
            val constraint = SketchConstraint(
                id = "sc_eq_${System.nanoTime()}",
                kind = SketchConstraintKind.EQUAL_LENGTH,
                edgeA = 0,
                edgeB = 0,
                targetMm = refRMm,
                partnerObjId = refObj.objId,
            )
            val merged = targetObj.sketchConstraints.filterNot {
                it.kind == SketchConstraintKind.EQUAL_LENGTH || it.kind == SketchConstraintKind.FIXED_RADIUS
            } + constraint
            val finalObj = targetObj.copy(
                radius = refR,
                sketchConstraints = merged,
            )
            val nextObjects = allObjects.map { if (it.objId == targetObj.objId) finalObj else it }
            return GeometricConstraintResult(
                updatedObjects = nextObjects,
                constraint = constraint,
                message = "Applied = Equal (Ø${SketchProEngine.formatMmCompact(refRMm * 2f)})",
            )
        }

        // Reject circle-to-edge mismatch
        if (refObj.kind == CadKind.SKETCH_CIRCLE || targetObj.kind == CadKind.SKETCH_CIRCLE) return null
        if (isSameObj && refEdge == targetEdge) return null

        val refLoop = SketchGridTools.getSketchLoopInFrame(refObj, frame)
        if (refLoop.size < 3) return null
        val rIdx = wrap(refEdge, refLoop.size)
        val refLenUnits = refLoop[rIdx].distTo(refLoop[(rIdx + 1) % refLoop.size]).coerceAtLeast(0.1f)
        val refLenMm = CadUnits.toMm(refLenUnits)

        val constraint = SketchConstraint(
            id = "sc_eq_${System.nanoTime()}",
            kind = SketchConstraintKind.EQUAL_LENGTH,
            edgeA = targetEdge,
            edgeB = rIdx,
            targetMm = refLenMm,
            partnerObjId = if (isSameObj) null else refObj.objId,
        )

        // Special clean path for SKETCH_RECT -> preserve rectangular parametric shape!
        if (targetObj.kind == CadKind.SKETCH_RECT) {
            val tIdx = wrap(targetEdge, 4)
            val finalObj = if (isSameObj) {
                val merged = targetObj.sketchConstraints.filterNot {
                    it.kind == SketchConstraintKind.EQUAL_LENGTH
                } + constraint
                targetObj.copy(
                    width = refLenUnits,
                    depth = refLenUnits,
                    sketchConstraints = merged,
                )
            } else {
                val isWidthEdge = (tIdx % 2 == 0)
                val merged = targetObj.sketchConstraints.filterNot {
                    it.kind == SketchConstraintKind.EQUAL_LENGTH && it.edgeA % 2 == tIdx % 2
                } + constraint
                targetObj.copy(
                    width = if (isWidthEdge) refLenUnits else targetObj.width,
                    depth = if (!isWidthEdge) refLenUnits else targetObj.depth,
                    sketchConstraints = merged,
                )
            }
            val nextObjects = allObjects.map { if (it.objId == targetObj.objId) finalObj else it }
            return GeometricConstraintResult(
                updatedObjects = nextObjects,
                constraint = constraint,
                message = "Applied = Equal (${SketchProEngine.formatMmCompact(refLenMm)})",
            )
        }

        // General polygon edge length match around midpoint
        val targetLoop = SketchGridTools.getSketchLoopInFrame(targetObj, frame).toMutableList()
        if (targetLoop.size < 3) return null
        val tIdx = wrap(targetEdge, targetLoop.size)
        val tNext = (tIdx + 1) % targetLoop.size
        val a = targetLoop[tIdx]
        val b = targetLoop[tNext]
        val d = b - a
        val curLen = d.length()
        if (curLen < EPS) return null
        val ux = d.u / curLen
        val uy = d.v / curLen
        val mid = (a + b) * 0.5f
        val half = refLenUnits * 0.5f
        targetLoop[tIdx] = Vec2(mid.u - ux * half, mid.v - uy * half)
        targetLoop[tNext] = Vec2(mid.u + ux * half, mid.v + uy * half)

        val baseUpdated = SketchGridTools.replaceLoopFromFrame(targetObj, targetLoop, frame)
        val merged = targetObj.sketchConstraints.filterNot {
            it.kind == SketchConstraintKind.EQUAL_LENGTH &&
                it.edgeA == tIdx &&
                it.edgeB == rIdx &&
                it.partnerObjId == constraint.partnerObjId
        } + constraint
        val finalObj = baseUpdated.copy(sketchConstraints = merged)
        val nextObjects = allObjects.map { if (it.objId == targetObj.objId) finalObj else it }
        return GeometricConstraintResult(
            updatedObjects = nextObjects,
            constraint = constraint,
            message = "Applied = Equal (${SketchProEngine.formatMmCompact(refLenMm)})",
        )
    }

    /**
     * Builds floating 2D constraint glyphs (∥, ⊥, ◎, =) and optional partner connector lines
     * so users can visually inspect active geometric constraints right in the viewport.
     */
    fun buildConstraintGlyphs(
        objects: List<CadObjectDescriptor>,
        frame: SketchPlaneFrame,
    ): List<ConstraintGlyph2D> {
        val byId = objects.associateBy { it.objId }
        val glyphs = ArrayList<ConstraintGlyph2D>()

        for (obj in objects) {
            if (!obj.visible || !obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT) continue
            if (obj.sketchConstraints.isEmpty()) continue
            val loop = if (obj.kind != CadKind.SKETCH_CIRCLE) {
                SketchGridTools.getSketchLoopInFrame(obj, frame)
            } else emptyList()
            val center = SketchGridTools.getSketchCenterInFrame(obj, frame)

            for (c in obj.sketchConstraints) {
                if (!isSupported(c.kind)) continue
                val partner = c.partnerObjId?.let { byId[it] }

                val anchor2D: Vec2 = when {
                    c.kind == SketchConstraintKind.CONCENTRIC || obj.kind == CadKind.SKETCH_CIRCLE ->
                        center ?: continue
                    loop.size >= 3 -> {
                        val idx = wrap(c.edgeA, loop.size)
                        (loop[idx] + loop[(idx + 1) % loop.size]) * 0.5f
                    }
                    else -> center ?: continue
                }

                val partnerAnchor2D: Vec2? = when {
                    partner != null -> {
                        if (c.kind == SketchConstraintKind.CONCENTRIC || partner.kind == CadKind.SKETCH_CIRCLE) {
                            SketchGridTools.getSketchCenterInFrame(partner, frame)
                        } else {
                            val pLoop = SketchGridTools.getSketchLoopInFrame(partner, frame)
                            if (pLoop.size >= 3 && c.edgeB >= 0) {
                                val pIdx = wrap(c.edgeB, pLoop.size)
                                (pLoop[pIdx] + pLoop[(pIdx + 1) % pLoop.size]) * 0.5f
                            } else {
                                SketchGridTools.getSketchCenterInFrame(partner, frame)
                            }
                        }
                    }
                    c.edgeB >= 0 && loop.size >= 3 && c.kind != SketchConstraintKind.CONCENTRIC -> {
                        val bIdx = wrap(c.edgeB, loop.size)
                        (loop[bIdx] + loop[(bIdx + 1) % loop.size]) * 0.5f
                    }
                    else -> null
                }

                glyphs.add(
                    ConstraintGlyph2D(
                        id = c.id,
                        kind = c.kind,
                        symbol = c.kind.shortBadge,
                        anchor3D = frame.toWorld3D(anchor2D),
                        partnerAnchor3D = partnerAnchor2D?.let { frame.toWorld3D(it) },
                    ),
                )
            }
        }
        return glyphs
    }

    private fun wrap(index: Int, size: Int): Int = ((index % size) + size) % size

    private fun dot(a: Vec2, b: Vec2): Float = a.u * b.u + a.v * b.v
}
