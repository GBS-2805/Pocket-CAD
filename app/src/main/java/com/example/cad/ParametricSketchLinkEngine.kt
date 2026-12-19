package com.example.cad

import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.FeatureOpKind
import com.example.data.ParametricFeatureSpec
import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class SketchLinkPropagationResult(
    val updatedObjects: List<CadObjectDescriptor>,
    val rebuiltSolidIds: List<String>,
)

/**
 * Live parametric sketch-to-solid link engine.
 *
 * Links derived 3D solids (`REVOLVE`, `LOFT`, `SWEEP`, `EXTRUDE`) back to their driving 2D
 * sketch objects via [ParametricFeatureSpec.sourceOperands] (preserving full Firestore &
 * binary `CadSceneCodec` v2 compatibility without schema migrations). Whenever a driving
 * sketch is edited—via live mm/° dimension pills, Trim, Extend, 2D Fillet, geometric
 * constraints (∥, ⊥, ◎, =), Offset, or transform—all linked solids rebuild automatically
 * inside the same atomic Undo/Redo step.
 */
object ParametricSketchLinkEngine {

    private val LINK_OPS = setOf(
        FeatureOpKind.SKETCH_REVOLVE,
        FeatureOpKind.SKETCH_LOFT,
        FeatureOpKind.SKETCH_SWEEP,
        FeatureOpKind.SKETCH_EXTRUDE,
        FeatureOpKind.SKETCH_NURBS,
    )

    fun isSketchLinkOp(opKind: FeatureOpKind): Boolean = opKind in LINK_OPS

    fun isLinkedSolid(obj: CadObjectDescriptor): Boolean =
        obj.parametricSpec?.let { isSketchLinkOp(it.opKind) && !it.suppressed && it.sourceOperands.isNotEmpty() } == true

    fun sourceSketchIdsOf(obj: CadObjectDescriptor): List<String> {
        val spec = obj.parametricSpec ?: return emptyList()
        if (!isSketchLinkOp(spec.opKind)) return emptyList()
        return spec.sourceOperands.map { it.objId }.filter { it.isNotBlank() }
    }

    fun sourceSketchNamesOf(obj: CadObjectDescriptor, objects: List<CadObjectDescriptor>): List<String> {
        val byId = objects.associateBy { it.objId }
        return sourceSketchIdsOf(obj).mapNotNull { byId[it]?.name }
    }

    fun linkedSolidsForSketch(sketchId: String, objects: List<CadObjectDescriptor>): List<CadObjectDescriptor> =
        objects.filter { obj ->
            val spec = obj.parametricSpec
            spec != null && isSketchLinkOp(spec.opKind) && !spec.suppressed &&
                spec.sourceOperands.any { it.objId == sketchId }
        }

    fun linkedSolidCountForSketch(sketchId: String, objects: List<CadObjectDescriptor>): Int =
        linkedSolidsForSketch(sketchId, objects).size

    fun unlinkSolid(solid: CadObjectDescriptor): CadObjectDescriptor =
        if (solid.parametricSpec?.let { isSketchLinkOp(it.opKind) } == true) {
            solid.copy(parametricSpec = null)
        } else {
            solid
        }

    fun createRevolveLinkSpec(sourceSketch: CadObjectDescriptor, angleDeg: Float, axis: String): ParametricFeatureSpec =
        ParametricFeatureSpec(
            featureId = "link_rev_${System.nanoTime()}",
            opKind = FeatureOpKind.SKETCH_REVOLVE,
            operationName = sourceSketch.name.take(48),
            paramA = angleDeg.coerceIn(10f, 360f),
            axis = if (axis == "X") "X" else "Y",
            sourceOperands = listOf(sourceSketch.copy(parametricSpec = null)),
        )

    fun createLoftLinkSpec(sourceSketches: List<CadObjectDescriptor>): ParametricFeatureSpec =
        ParametricFeatureSpec(
            featureId = "link_loft_${System.nanoTime()}",
            opKind = FeatureOpKind.SKETCH_LOFT,
            operationName = "${sourceSketches.size} sections",
            count = sourceSketches.size,
            sourceOperands = sourceSketches.map { it.copy(parametricSpec = null) },
        )

    fun createSweepLinkSpec(sourceSketch: CadObjectDescriptor): ParametricFeatureSpec =
        ParametricFeatureSpec(
            featureId = "link_sweep_${System.nanoTime()}",
            opKind = FeatureOpKind.SKETCH_SWEEP,
            operationName = sourceSketch.name.take(48),
            sourceOperands = listOf(sourceSketch.copy(parametricSpec = null)),
        )

    fun createNurbsLinkSpec(sourceSketch: CadObjectDescriptor): ParametricFeatureSpec =
        ParametricFeatureSpec(
            featureId = "link_nurbs_${System.nanoTime()}",
            opKind = FeatureOpKind.SKETCH_NURBS,
            operationName = sourceSketch.name.take(48),
            sourceOperands = listOf(sourceSketch.copy(parametricSpec = null)),
        )

    /**
     * Propagates any edits made to 2D sketches in [nextObjects] (compared against [prevObjects])
     * into all linked 3D solids (`REVOLVE`, `LOFT`, `SWEEP`, `EXTRUDE`), rebuilding their geometry
     * descriptors immediately while keeping solid-level overrides (color, visibility, angle, bevels).
     */
    fun propagateSketchLinks(
        prevObjects: List<CadObjectDescriptor>,
        nextObjects: List<CadObjectDescriptor>,
        forceAll: Boolean = false,
    ): SketchLinkPropagationResult {
        val prevById = prevObjects.associateBy { it.objId }
        val nextById = nextObjects.associateBy { it.objId }

        val changedSketchIds = HashSet<String>()
        for (obj in nextObjects) {
            if (!obj.kind.isSketchKind || obj.kind == CadKind.SKETCH_TEXT) continue
            val prev = prevById[obj.objId]
            if (forceAll || prev == null || hasSketchGeometryChanged(prev, obj)) {
                changedSketchIds.add(obj.objId)
            }
        }

        if (changedSketchIds.isEmpty()) {
            return SketchLinkPropagationResult(nextObjects, emptyList())
        }

        val rebuiltIds = ArrayList<String>()
        val resultList = nextObjects.map { obj ->
            val spec = obj.parametricSpec ?: return@map obj
            if (!isSketchLinkOp(spec.opKind) || spec.suppressed) return@map obj
            val sourceIds = spec.sourceOperands.map { it.objId }
            if (sourceIds.none { it in changedSketchIds }) return@map obj

            val liveSources = spec.sourceOperands.map { fallback ->
                nextById[fallback.objId]?.takeIf { it.kind.isSketchKind && it.kind != CadKind.SKETCH_TEXT }
                    ?: fallback
            }
            val rebuilt = rebuildLinkedSolid(obj, spec, liveSources) ?: return@map obj
            rebuiltIds.add(rebuilt.objId)
            rebuilt
        }

        return SketchLinkPropagationResult(resultList, rebuiltIds)
    }

    /**
     * Extracts clean 2D profile points for revolving a 2D sketch around the active axis.
     */
    fun extractRevolveProfile2D(sketch: CadObjectDescriptor): List<Float> = when (sketch.kind) {
        CadKind.SKETCH_RECT -> {
            val hw = max(0.25f, sketch.width * 0.5f)
            val hd = max(0.25f, sketch.depth * 0.5f)
            val offsetR = max(0.35f, abs(sketch.posX) + hw + 0.25f)
            listOf(
                offsetR - hw, -hd,
                offsetR + hw, -hd,
                offsetR + hw, hd,
                offsetR - hw, hd,
            )
        }
        CadKind.SKETCH_CIRCLE -> {
            val r = max(0.2f, sketch.radius)
            val offsetR = max(0.35f + r, abs(sketch.posX) + r)
            (0 until 18).flatMap { i ->
                val a = (i / 18f) * (2f * PI.toFloat())
                listOf(offsetR + cos(a) * r, sin(a) * r)
            }
        }
        else -> {
            val raw = sketch.sketchPoints
            val out = ArrayList<Float>(raw.size)
            var i = 0
            while (i + 1 < raw.size) {
                out.add(abs(raw[i]) + 0.55f)
                out.add(raw[i + 1])
                i += 2
            }
            out
        }
    }

    /**
     * Extracts clean 2D cross-section points for sweeping a 2D sketch along a 3D rail.
     */
    fun extractSweepSection2D(sketch: CadObjectDescriptor): List<Float> = when (sketch.kind) {
        CadKind.SKETCH_RECT -> {
            val hw = (sketch.width * 0.25f).coerceIn(0.1f, 0.8f)
            val hd = (sketch.depth * 0.25f).coerceIn(0.1f, 0.8f)
            listOf(-hw, -hd, hw, -hd, hw, hd, -hw, hd)
        }
        CadKind.SKETCH_CIRCLE -> {
            val r = sketch.radius.coerceIn(0.12f, 0.75f)
            (0 until 14).flatMap { i ->
                val a = (i / 14f) * (2f * PI.toFloat())
                listOf(cos(a) * r, sin(a) * r)
            }
        }
        else -> sketch.sketchPoints.take(80)
    }

    /**
     * Extracts a sketch's closed world-space 3D vertex ring directly from its descriptor
     * so pure-Kotlin tests and live link propagation work without requiring a cached mesh.
     */
    fun extractWorldLoop3D(sketch: CadObjectDescriptor): List<Vec3> {
        val pos = Vec3(sketch.posX, sketch.posY, sketch.posZ)
        val rot = Vec3(sketch.rotX, sketch.rotY, sketch.rotZ)
        val scale = Vec3(sketch.scaleX, sketch.scaleY, sketch.scaleZ)
        val ownFrame = sketch.customPlaneFrame?.copy(originX = 0f, originY = 0f, originZ = 0f)
            ?: SketchPlaneFrame.fromSketchPlane(sketch.sketchPlane)
        val pts2D = SketchProEngine.extractLocalPoints2D(sketch)
        return pts2D.map { uv ->
            val local3 = ownFrame.toWorld3D(uv)
            CadTransform.transformPoint(local3, pos, rot, scale)
        }
    }

    private fun rebuildLinkedSolid(
        solid: CadObjectDescriptor,
        spec: ParametricFeatureSpec,
        liveSources: List<CadObjectDescriptor>,
    ): CadObjectDescriptor? {
        if (liveSources.isEmpty()) return null
        val updatedSpec = spec.copy(
            sourceOperands = liveSources.map { it.copy(parametricSpec = null) },
        )

        return when (spec.opKind) {
            FeatureOpKind.SKETCH_REVOLVE -> {
                val src = liveSources.first()
                val profile = extractRevolveProfile2D(src)
                if (profile.size < 6) return null
                solid.copy(
                    sketchPoints = profile,
                    posY = max(0.6f, src.posY),
                    parametricSpec = updatedSpec,
                )
            }

            FeatureOpKind.SKETCH_LOFT -> {
                if (liveSources.size >= 2) {
                    val loops = liveSources.mapNotNull { sk ->
                        extractWorldLoop3D(sk).takeIf { it.size >= 3 }
                    }.sortedBy { ring -> ring.map { it.y }.average() }
                    if (loops.size < 2) return null
                    solid.copy(
                        surfacingData = SurfacingBuilders.packLoftSections(loops),
                        parametricSpec = updatedSpec,
                    )
                } else {
                    val baseLoop = extractWorldLoop3D(liveSources.first()).takeIf { it.size >= 3 }
                        ?: return null
                    val cx = baseLoop.map { it.x }.average().toFloat()
                    val cy = baseLoop.map { it.y }.average().toFloat()
                    val cz = baseLoop.map { it.z }.average().toFloat()
                    val topHeight = max(1.0f, liveSources.first().extrudeHeight.takeIf { it > 0.2f } ?: 1.8f)
                    val topLoop = baseLoop.map { p ->
                        Vec3(cx + (p.x - cx) * 0.65f, cy + topHeight, cz + (p.z - cz) * 0.65f)
                    }
                    solid.copy(
                        surfacingData = SurfacingBuilders.packLoftSections(listOf(baseLoop, topLoop)),
                        parametricSpec = updatedSpec,
                    )
                }
            }

            FeatureOpKind.SKETCH_SWEEP -> {
                val src = liveSources.first()
                val sec = extractSweepSection2D(src)
                if (sec.size < 6) return null
                solid.copy(
                    sketchPoints = sec,
                    parametricSpec = updatedSpec,
                )
            }

            FeatureOpKind.SKETCH_EXTRUDE -> {
                val src = liveSources.first()
                val h = max(0.2f, spec.paramA.takeIf { it > 0.05f } ?: src.extrudeHeight.coerceAtLeast(0.4f))
                solid.copy(
                    kind = src.kind,
                    posX = src.posX,
                    posY = src.posY,
                    posZ = src.posZ,
                    rotX = src.rotX,
                    rotY = src.rotY,
                    rotZ = src.rotZ,
                    scaleX = src.scaleX,
                    scaleY = src.scaleY,
                    scaleZ = src.scaleZ,
                    width = src.width,
                    depth = src.depth,
                    radius = src.radius,
                    extrudeHeight = h,
                    sketchPlane = src.sketchPlane,
                    customPlaneFrame = src.customPlaneFrame,
                    sketchPoints = src.sketchPoints,
                    holeLoops = src.holeLoops,
                    sketchConstraints = src.sketchConstraints,
                    parametricSpec = updatedSpec,
                )
            }

            FeatureOpKind.SKETCH_NURBS -> {
                val src = liveSources.first()
                val pts2D = if (src.sketchPoints.size >= 6) {
                    src.sketchPoints
                } else {
                    SketchProEngine.extractLocalPoints2D(src).flatMap { listOf(it.u, it.v) }
                }
                if (pts2D.size < 6) return null
                var minU = Float.POSITIVE_INFINITY
                var maxU = Float.NEGATIVE_INFINITY
                var minV = Float.POSITIVE_INFINITY
                var maxV = Float.NEGATIVE_INFINITY
                var pi = 0
                while (pi + 1 < pts2D.size) {
                    val u = pts2D[pi]
                    val v = pts2D[pi + 1]
                    if (u < minU) minU = u
                    if (u > maxU) maxU = u
                    if (v < minV) minV = v
                    if (v > maxV) maxV = v
                    pi += 2
                }
                val spanU = (maxU - minU).takeIf { it.isFinite() && it > 0.1f } ?: 2.0f
                val spanV = (maxV - minV).takeIf { it.isFinite() && it > 0.1f } ?: 2.0f
                val existingSpec = NurbsEngine.unpackSpec(solid.surfacingData)
                val baseSpec = NurbsEngine.buildSurfaceSpecFromSpline(pts2D, widthUnits = spanV)
                val mergedSpec = if (existingSpec != null) {
                    baseSpec.copy(
                        widthUnits = spanU,
                        depthUnits = spanV,
                        crownLiftMm = existingSpec.crownLiftMm,
                        centerWeight = existingSpec.centerWeight,
                        thicknessMm = existingSpec.thicknessMm,
                        degreeU = existingSpec.degreeU,
                        degreeV = existingSpec.degreeV,
                        resolution = existingSpec.resolution,
                        showControlNet = existingSpec.showControlNet,
                    )
                } else {
                    baseSpec.copy(widthUnits = spanU, depthUnits = spanV)
                }
                solid.copy(
                    posX = src.posX,
                    posY = src.posY,
                    posZ = src.posZ,
                    width = mergedSpec.widthUnits,
                    depth = mergedSpec.depthUnits,
                    height = (mergedSpec.crownLiftMm / 10f).coerceAtLeast(0.2f),
                    surfacingData = NurbsEngine.packSpec(mergedSpec),
                    parametricSpec = updatedSpec,
                )
            }

            else -> null
        }
    }

    private fun hasSketchGeometryChanged(a: CadObjectDescriptor, b: CadObjectDescriptor): Boolean =
        a.kind != b.kind ||
            a.width != b.width ||
            a.depth != b.depth ||
            a.radius != b.radius ||
            a.extrudeHeight != b.extrudeHeight ||
            a.posX != b.posX ||
            a.posY != b.posY ||
            a.posZ != b.posZ ||
            a.rotX != b.rotX ||
            a.rotY != b.rotY ||
            a.rotZ != b.rotZ ||
            a.scaleX != b.scaleX ||
            a.scaleY != b.scaleY ||
            a.scaleZ != b.scaleZ ||
            a.sketchPlane != b.sketchPlane ||
            a.customPlaneFrame != b.customPlaneFrame ||
            a.sketchPoints != b.sketchPoints ||
            a.holeLoops != b.holeLoops ||
            a.sketchConstraints != b.sketchConstraints
}
