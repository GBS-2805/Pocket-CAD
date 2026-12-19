package com.example.data

import androidx.annotation.Keep
import com.example.cad.Vec2
import com.example.cad.Vec3
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class ShadingMode(val id: String, val label: String) {
    MATCAP("matcap", "Matcap"),
    SHADED("shaded", "Shaded"),
    WIREFRAME("wireframe", "Wire"),
    XRAY("xray", "X-Ray");

    companion object {
        fun fromId(raw: String?): ShadingMode =
            entries.firstOrNull { it.id == raw } ?: MATCAP
    }
}

enum class MatcapCategory(val label: String) {
    METALLIC("Metallic"),
    CLAY("Clay"),
    RUBBER("Rubber"),
    CERAMIC("Ceramic"),
}

enum class MatcapPreset(
    val id: String,
    val label: String,
    val category: MatcapCategory,
    val finishSummary: String,
) {
    TITANIUM("titanium", "Brushed Titanium", MatcapCategory.METALLIC, "Machined aerospace alloy"),
    CHROME("chrome", "Mirror Chrome", MatcapCategory.METALLIC, "High-contrast studio reflection"),
    BRASS("brass", "Machined Brass", MatcapCategory.METALLIC, "Warm brushed gold-bronze"),
    COPPER("copper", "Burnished Copper", MatcapCategory.METALLIC, "Anisotropic rose metal"),

    CLAY("clay", "Terracotta Clay", MatcapCategory.CLAY, "Matte sculpting surface"),
    STUDIO_CLAY("studio_clay", "Industrial Gray", MatcapCategory.CLAY, "Neutral form-check matte"),
    PUTTY("putty", "Cream Putty", MatcapCategory.CLAY, "Soft styling clay finish"),

    OBSIDIAN("obsidian", "Carbon Rubber", MatcapCategory.RUBBER, "Damped matte elastomer"),
    SILICONE("silicone", "Matte Silicone", MatcapCategory.RUBBER, "Velvet soft-touch polymer"),
    NEOPRENE("neoprene", "Industrial Olive", MatcapCategory.RUBBER, "Low-glare grip finish"),

    PORCELAIN("porcelain", "Glazed Porcelain", MatcapCategory.CERAMIC, "Crisp clearcoat white"),
    COBALT("cobalt", "Cobalt Ceramic", MatcapCategory.CERAMIC, "Deep glossy studio glaze"),
    EMERALD("emerald", "Jade Celadon", MatcapCategory.CERAMIC, "Translucent glaze sheen");

    companion object {
        fun fromId(raw: String?): MatcapPreset =
            entries.firstOrNull { it.id == raw } ?: TITANIUM
    }
}

enum class CadKind(val id: String, val label: String, val isSketchKind: Boolean) {
    BOX("BOX", "Box", false),
    CYLINDER("CYLINDER", "Cylinder", false),
    SPHERE("SPHERE", "Sphere", false),
    CONE("CONE", "Cone", false),
    TORUS("TORUS", "Torus", false),
    SKETCH_RECT("SKETCH_RECT", "Rect Sketch", true),
    SKETCH_CIRCLE("SKETCH_CIRCLE", "Circle Sketch", true),
    SKETCH_POLYLINE("SKETCH_POLYLINE", "Line Profile", true),
    SKETCH_ARC("SKETCH_ARC", "Arc Sketch", true),
    SKETCH_SPLINE("SKETCH_SPLINE", "Spline Sketch", true),
    SKETCH_TEXT("SKETCH_TEXT", "Text Sketch", true),
    REVOLVE("REVOLVE", "Revolved Solid", false),
    LOFT("LOFT", "Lofted Solid", false),
    SWEEP("SWEEP", "Swept Solid", false),
    NURBS_SURFACE("NURBS_SURFACE", "NURBS Surface", false),
    CSG_RESULT("CSG_RESULT", "Boolean Solid", false),
    LIGHT("LIGHT", "Point Light", false),
    GROUP("GROUP", "Group", false);

    val isGeometryKind: Boolean
        get() = this != LIGHT && this != GROUP

    companion object {
        fun fromId(raw: String?): CadKind =
            entries.firstOrNull { it.id == raw } ?: BOX
    }
}

enum class SketchPlane(val id: String, val label: String) {
    XZ("XZ", "Top (XZ)"),
    XY("XY", "Front (XY)"),
    YZ("YZ", "Right (YZ)");

    companion object {
        fun fromId(raw: String?): SketchPlane =
            entries.firstOrNull { it.id == raw } ?: XZ
    }
}

enum class ContinuityGrade(val badge: String, val detail: String) {
    G0_CHAMFER("G0 Chamfer", "Crisp planar miter bevel"),
    G1_APPROX("G1 Approx. Fillet", "Tangent-continuous circular arc blend"),
}

/**
 * Arbitrary 3D plane basis used when a user double-taps any face of a 3D solid
 * to snap the 2D sketching plane flush onto that face.
 */
data class SketchPlaneFrame(
    val originX: Float = 0f,
    val originY: Float = 0f,
    val originZ: Float = 0f,
    val normalX: Float = 0f,
    val normalY: Float = 1f,
    val normalZ: Float = 0f,
    val uX: Float = 1f,
    val uY: Float = 0f,
    val uZ: Float = 0f,
    val vX: Float = 0f,
    val vY: Float = 0f,
    val vZ: Float = 1f,
    val label: String = "Top (XZ)",
) {
    val origin: Vec3 get() = Vec3(originX, originY, originZ)
    val normal: Vec3 get() = Vec3(normalX, normalY, normalZ).normalized()
    val uAxis: Vec3 get() = Vec3(uX, uY, uZ).normalized()
    val vAxis: Vec3 get() = Vec3(vX, vY, vZ).normalized()

    fun toWorld3D(uv: Vec2, offset: Float = 0f): Vec3 =
        origin + uAxis * uv.u + vAxis * uv.v + normal * offset

    fun toPlane2D(world: Vec3): Vec2 {
        val rel = world - origin
        return Vec2(rel.dot(uAxis), rel.dot(vAxis))
    }

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "ox" to originX.toDouble(),
        "oy" to originY.toDouble(),
        "oz" to originZ.toDouble(),
        "nx" to normalX.toDouble(),
        "ny" to normalY.toDouble(),
        "nz" to normalZ.toDouble(),
        "ux" to uX.toDouble(),
        "uy" to uY.toDouble(),
        "uz" to uZ.toDouble(),
        "vx" to vX.toDouble(),
        "vy" to vY.toDouble(),
        "vz" to vZ.toDouble(),
        "lbl" to label.take(32),
    )

    companion object {
        fun fromSketchPlane(plane: SketchPlane): SketchPlaneFrame = when (plane) {
            SketchPlane.XZ -> SketchPlaneFrame(
                0f, 0f, 0f,
                0f, 1f, 0f,
                1f, 0f, 0f,
                0f, 0f, 1f,
                plane.label,
            )
            SketchPlane.XY -> SketchPlaneFrame(
                0f, 0f, 0f,
                0f, 0f, 1f,
                1f, 0f, 0f,
                0f, 1f, 0f,
                plane.label,
            )
            SketchPlane.YZ -> SketchPlaneFrame(
                0f, 0f, 0f,
                1f, 0f, 0f,
                0f, 0f, 1f,
                0f, 1f, 0f,
                plane.label,
            )
        }

        fun fromSurfaceHit(point: Vec3, surfaceNormal: Vec3, faceName: String = "Face"): SketchPlaneFrame {
            val n = surfaceNormal.normalized()
            val refUp = if (abs(n.y) < 0.9f) Vec3.UNIT_Y else Vec3.UNIT_Z
            val u = refUp.cross(n).normalized()
            val v = n.cross(u).normalized()
            return SketchPlaneFrame(
                originX = point.x,
                originY = point.y,
                originZ = point.z,
                normalX = n.x,
                normalY = n.y,
                normalZ = n.z,
                uX = u.x,
                uY = u.y,
                uZ = u.z,
                vX = v.x,
                vY = v.y,
                vZ = v.z,
                label = faceName.take(24),
            )
        }

        fun fromFirestoreMap(raw: Map<*, *>?): SketchPlaneFrame? {
            if (raw == null) return null
            fun num(k: String, d: Float): Float = (raw[k] as? Number)?.toFloat() ?: d
            return SketchPlaneFrame(
                originX = num("ox", 0f),
                originY = num("oy", 0f),
                originZ = num("oz", 0f),
                normalX = num("nx", 0f),
                normalY = num("ny", 1f),
                normalZ = num("nz", 0f),
                uX = num("ux", 1f),
                uY = num("uy", 0f),
                uZ = num("uz", 0f),
                vX = num("vx", 0f),
                vY = num("vy", 0f),
                vZ = num("vz", 1f),
                label = (raw["lbl"] as? String).orEmpty().ifBlank { "Face Plane" },
            )
        }
    }
}

enum class SketchConstraintKind(
    val id: String,
    val label: String,
    val shortBadge: String,
) {
    HORIZONTAL("horizontal", "Horizontal", "H"),
    VERTICAL("vertical", "Vertical", "V"),
    PARALLEL("parallel", "Parallel", "∥"),
    EQUAL_LENGTH("equal_length", "Equal Length", "="),
    PERPENDICULAR("perpendicular", "Perpendicular", "⊥"),
    CONCENTRIC("concentric", "Concentric", "◎"),
    TANGENT("tangent", "Tangent", "⌒"),
    FIXED_LENGTH("fixed_length", "Fixed Length", "L"),
    FIXED_RADIUS("fixed_radius", "Fixed Radius", "R");

    companion object {
        fun fromId(raw: String?): SketchConstraintKind? =
            entries.firstOrNull { it.id == raw }
    }
}

data class SketchConstraint(
    val id: String,
    val kind: SketchConstraintKind,
    val edgeA: Int = 0,
    val edgeB: Int = -1,
    val targetMm: Float = 0f,
    val partnerObjId: String? = null,
) {
    fun toFirestoreMap(): Map<String, Any> {
        val m = mutableMapOf<String, Any>(
            "id" to id,
            "kind" to kind.id,
            "edgeA" to edgeA,
            "edgeB" to edgeB,
            "targetMm" to targetMm.toDouble(),
        )
        if (!partnerObjId.isNullOrBlank()) m["partnerObjId"] = partnerObjId
        return m
    }

    companion object {
        fun fromFirestoreMap(raw: Map<*, *>?): SketchConstraint? {
            if (raw == null) return null
            val kind = SketchConstraintKind.fromId(raw["kind"] as? String) ?: return null
            return SketchConstraint(
                id = (raw["id"] as? String).orEmpty().ifBlank { "c_${System.nanoTime()}" },
                kind = kind,
                edgeA = (raw["edgeA"] as? Number)?.toInt() ?: 0,
                edgeB = (raw["edgeB"] as? Number)?.toInt() ?: -1,
                targetMm = (raw["targetMm"] as? Number)?.toFloat() ?: 0f,
                partnerObjId = (raw["partnerObjId"] as? String)?.takeIf { it.isNotBlank() },
            )
        }
    }
}

enum class FeatureOpKind(val id: String, val label: String) {
    BOOLEAN("boolean", "Boolean"),
    SHELL("shell", "Hollow Shell"),
    MIRROR("mirror", "Mirror"),
    PATTERN_LINEAR("pattern_linear", "Linear Pattern"),
    PATTERN_CIRCULAR("pattern_circular", "Circular Pattern"),
    PLANAR_SPLIT("planar_split", "Planar Split"),
    SMOOTH_REFINE("smooth_refine", "Smooth / Refine"),
    CONVEX_HULL("convex_hull", "Convex Hull"),
    SKETCH_REVOLVE("sketch_revolve", "Sketch Revolve"),
    SKETCH_LOFT("sketch_loft", "Sketch Loft"),
    SKETCH_SWEEP("sketch_sweep", "Sketch Sweep"),
    SKETCH_EXTRUDE("sketch_extrude", "Sketch Extrude"),
    SKETCH_NURBS("sketch_nurbs", "Sketch NURBS");

    companion object {
        fun fromId(raw: String?): FeatureOpKind? =
            entries.firstOrNull { it.id == raw }
    }
}

data class ParametricFeatureSpec(
    val featureId: String,
    val opKind: FeatureOpKind,
    val operationName: String = "",
    val paramA: Float = 0f,
    val paramB: Float = 0f,
    val paramC: Float = 0f,
    val count: Int = 1,
    val axis: String = "X",
    val suppressed: Boolean = false,
    val sourceOperands: List<CadObjectDescriptor> = emptyList(),
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "featureId" to featureId,
        "opKind" to opKind.id,
        "operationName" to operationName,
        "paramA" to paramA.toDouble(),
        "paramB" to paramB.toDouble(),
        "paramC" to paramC.toDouble(),
        "count" to count,
        "axis" to axis,
        "suppressed" to suppressed,
        "sourceOperands" to sourceOperands.map { it.toFirestoreMap() },
    )

    companion object {
        fun fromFirestoreMap(raw: Map<*, *>?): ParametricFeatureSpec? {
            if (raw == null) return null
            val opKind = FeatureOpKind.fromId(raw["opKind"] as? String) ?: return null
            val rawOps = (raw["sourceOperands"] as? List<*>)
                ?.mapNotNull { entry -> (entry as? Map<*, *>)?.let { CadObjectDescriptor.fromFirestoreMap(it) } }
                ?: emptyList()
            return ParametricFeatureSpec(
                featureId = (raw["featureId"] as? String).orEmpty().ifBlank { "feat_${System.nanoTime()}" },
                opKind = opKind,
                operationName = (raw["operationName"] as? String).orEmpty(),
                paramA = (raw["paramA"] as? Number)?.toFloat() ?: 0f,
                paramB = (raw["paramB"] as? Number)?.toFloat() ?: 0f,
                paramC = (raw["paramC"] as? Number)?.toFloat() ?: 0f,
                count = (raw["count"] as? Number)?.toInt() ?: 1,
                axis = (raw["axis"] as? String).orEmpty().ifBlank { "X" },
                suppressed = raw["suppressed"] as? Boolean ?: false,
                sourceOperands = rawOps,
            )
        }
    }
}

data class CloudSyncConflict(
    val remoteRevision: String,
    val remoteProject: CadProject,
    val remoteObjects: List<CadObjectDescriptor>,
    val addedInCloud: List<CadObjectDescriptor>,
    val modifiedInBoth: List<CadObjectDescriptor>,
    val removedInCloud: List<CadObjectDescriptor>,
) {
    val totalChanges: Int
        get() = addedInCloud.size + modifiedInBoth.size + removedInCloud.size
}

data class CadObjectDescriptor(
    val objId: String = "",
    val name: String = "Solid",
    val kind: CadKind = CadKind.BOX,
    val parentId: String? = null,
    val collapsed: Boolean = false,
    val posX: Float = 0f,
    val posY: Float = 0f,
    val posZ: Float = 0f,
    val rotX: Float = 0f,
    val rotY: Float = 0f,
    val rotZ: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val scaleZ: Float = 1f,
    val width: Float = 2f,
    val height: Float = 2f,
    val depth: Float = 2f,
    val radius: Float = 1f,
    val extrudeHeight: Float = 0f,
    val filletRadius: Float = 0f,
    val chamferAmount: Float = 0f,
    val revolveAngleDeg: Float = 360f,
    val revolveAxis: String = "Y",
    val sketchText: String = "",
    val textSizeMm: Float = 16f,
    val lightIntensity: Float = 1.0f,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val colorHex: Long = 0xFF94A3B8L,
    val sketchPlane: SketchPlane = SketchPlane.XZ,
    val customPlaneFrame: SketchPlaneFrame? = null,
    val sketchPoints: List<Float> = emptyList(),
    // Flat packed loft sections or sweep guide path (Firestore-friendly flat list of floats):
    // For LOFT: [sectionCount, k0, u00,v00,z0, ..., k1, u10,v10,z1, ...]
    // For SWEEP: guide spine XYZ triples [x0,y0,z0, x1,y1,z1, ...]
    val surfacingData: List<Float> = emptyList(),
    // Optional hole loops encoded as Firestore list of maps: [{"pts": [u0,v0,...]}]
    val holeLoops: List<List<Float>> = emptyList(),
    val bakedVertices: List<Float> = emptyList(),
    val bakedIndices: List<Int> = emptyList(),
    val sketchConstraints: List<SketchConstraint> = emptyList(),
    val parametricSpec: ParametricFeatureSpec? = null,
) {
    val continuityGrade: ContinuityGrade?
        get() = when {
            filletRadius > chamferAmount && filletRadius > 0.01f -> ContinuityGrade.G1_APPROX
            chamferAmount > 0.01f -> ContinuityGrade.G0_CHAMFER
            else -> null
        }

    fun toFirestoreMap(): Map<String, Any> {
        val map = mutableMapOf<String, Any>(
            "objId" to objId,
            "name" to name.take(64).ifBlank { "Solid" },
            "kind" to kind.id,
            "collapsed" to collapsed,
            "posX" to posX.toDouble(),
            "posY" to posY.toDouble(),
            "posZ" to posZ.toDouble(),
            "rotX" to rotX.toDouble(),
            "rotY" to rotY.toDouble(),
            "rotZ" to rotZ.toDouble(),
            "scaleX" to scaleX.toDouble(),
            "scaleY" to scaleY.toDouble(),
            "scaleZ" to scaleZ.toDouble(),
            "width" to width.toDouble(),
            "height" to height.toDouble(),
            "depth" to depth.toDouble(),
            "radius" to radius.toDouble(),
            "extrudeHeight" to extrudeHeight.toDouble(),
            "filletRadius" to filletRadius.toDouble(),
            "chamferAmount" to chamferAmount.toDouble(),
            "lightIntensity" to lightIntensity.toDouble(),
            "visible" to visible,
            "locked" to locked,
            "colorHex" to colorHex,
            "sketchPlane" to sketchPlane.id,
        )
        if (!parentId.isNullOrBlank()) {
            map["parentId"] = parentId
        }
        if (revolveAngleDeg != 360f) {
            map["revolveAngleDeg"] = revolveAngleDeg.toDouble()
        }
        if (revolveAxis != "Y") {
            map["revolveAxis"] = revolveAxis
        }
        if (sketchText.isNotBlank()) {
            map["sketchText"] = sketchText.take(40)
            map["textSizeMm"] = textSizeMm.toDouble()
        }
        if (customPlaneFrame != null) {
            map["customPlaneFrame"] = customPlaneFrame.toFirestoreMap()
        }
        if (sketchPoints.isNotEmpty()) {
            map["sketchPoints"] = sketchPoints.map { it.toDouble() }
        }
        if (surfacingData.isNotEmpty()) {
            map["surfacingData"] = surfacingData.map { it.toDouble() }
        }
        if (holeLoops.isNotEmpty()) {
            map["holeLoops"] = holeLoops.map { ring ->
                mapOf("pts" to ring.map { it.toDouble() })
            }
        }
        if (bakedVertices.isNotEmpty() && bakedIndices.isNotEmpty()) {
            map["bakedVertices"] = bakedVertices.map { it.toDouble() }
            map["bakedIndices"] = bakedIndices.map { it.toLong() }
        }
        if (sketchConstraints.isNotEmpty()) {
            map["sketchConstraints"] = sketchConstraints.map { it.toFirestoreMap() }
        }
        if (parametricSpec != null) {
            map["parametricSpec"] = parametricSpec.toFirestoreMap()
        }
        return map
    }

    companion object {
        fun fromFirestoreMap(raw: Map<*, *>): CadObjectDescriptor {
            fun num(key: String, default: Float): Float =
                (raw[key] as? Number)?.toFloat() ?: default

            val rawSketchPts = (raw["sketchPoints"] as? List<*>)
                ?.mapNotNull { (it as? Number)?.toFloat() }
                ?: emptyList()
            val rawSurfacing = (raw["surfacingData"] as? List<*>)
                ?.mapNotNull { (it as? Number)?.toFloat() }
                ?: emptyList()
            val rawHoles = (raw["holeLoops"] as? List<*>)
                ?.mapNotNull { entry ->
                    val pts = (entry as? Map<*, *>)?.get("pts") as? List<*>
                    pts?.mapNotNull { (it as? Number)?.toFloat() }
                }
                ?: emptyList()
            val rawBakedVerts = (raw["bakedVertices"] as? List<*>)
                ?.mapNotNull { (it as? Number)?.toFloat() }
                ?: emptyList()
            val rawBakedIdx = (raw["bakedIndices"] as? List<*>)
                ?.mapNotNull { (it as? Number)?.toInt() }
                ?: emptyList()
            val rawConstraints = (raw["sketchConstraints"] as? List<*>)
                ?.mapNotNull { SketchConstraint.fromFirestoreMap(it as? Map<*, *>) }
                ?: emptyList()
            val parsedParametricSpec = ParametricFeatureSpec.fromFirestoreMap(raw["parametricSpec"] as? Map<*, *>)

            return CadObjectDescriptor(
                objId = (raw["objId"] as? String).orEmpty().ifBlank { "obj_${System.nanoTime()}" },
                name = (raw["name"] as? String).orEmpty().ifBlank { "Solid" },
                kind = CadKind.fromId(raw["kind"] as? String),
                parentId = (raw["parentId"] as? String)?.takeIf { it.isNotBlank() },
                collapsed = raw["collapsed"] as? Boolean ?: false,
                posX = num("posX", 0f),
                posY = num("posY", 0f),
                posZ = num("posZ", 0f),
                rotX = num("rotX", 0f),
                rotY = num("rotY", 0f),
                rotZ = num("rotZ", 0f),
                scaleX = num("scaleX", 1f),
                scaleY = num("scaleY", 1f),
                scaleZ = num("scaleZ", 1f),
                width = num("width", 2f),
                height = num("height", 2f),
                depth = num("depth", 2f),
                radius = num("radius", 1f),
                extrudeHeight = num("extrudeHeight", 0f),
                filletRadius = num("filletRadius", 0f),
                chamferAmount = num("chamferAmount", 0f),
                revolveAngleDeg = num("revolveAngleDeg", 360f),
                revolveAxis = (raw["revolveAxis"] as? String)?.takeIf { it == "X" || it == "Y" } ?: "Y",
                sketchText = (raw["sketchText"] as? String).orEmpty(),
                textSizeMm = num("textSizeMm", 16f),
                lightIntensity = num("lightIntensity", 1.0f),
                visible = raw["visible"] as? Boolean ?: true,
                locked = raw["locked"] as? Boolean ?: false,
                colorHex = (raw["colorHex"] as? Number)?.toLong() ?: 0xFF94A3B8L,
                sketchPlane = SketchPlane.fromId(raw["sketchPlane"] as? String),
                customPlaneFrame = SketchPlaneFrame.fromFirestoreMap(raw["customPlaneFrame"] as? Map<*, *>),
                sketchPoints = rawSketchPts,
                surfacingData = rawSurfacing,
                holeLoops = rawHoles,
                bakedVertices = rawBakedVerts,
                bakedIndices = rawBakedIdx,
                sketchConstraints = rawConstraints,
                parametricSpec = parsedParametricSpec,
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CadProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "Untitled Scene",
    val shadingMode: String = ShadingMode.MATCAP.id,
    val matcapPreset: String = MatcapPreset.TITANIUM.id,
    val gridSnap: Boolean = true,
    val orthographic: Boolean = false,
    val objectCount: Long = 0L,
    val chunkCount: Int = 0,
    val sceneRevision: String = "",
    val objects: List<Map<String, Any>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedObjects(): List<CadObjectDescriptor> =
        objects.map { CadObjectDescriptor.fromFirestoreMap(it) }

    fun parsedShadingMode(): ShadingMode = ShadingMode.fromId(shadingMode)

    fun parsedMatcapPreset(): MatcapPreset = MatcapPreset.fromId(matcapPreset)
}

data class CuratedSampleTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val matcapPreset: MatcapPreset,
    val objectsBuilder: () -> List<CadObjectDescriptor>,
)

object StarterScenes {

    val curatedSamples: List<CuratedSampleTemplate> = listOf(
        CuratedSampleTemplate(
            id = "chamfered_bracket",
            title = "Chamfered Bracket",
            subtitle = "G0 chamfer base, G1 fillet boss & collar",
            matcapPreset = MatcapPreset.TITANIUM,
            objectsBuilder = ::chamferedBracketObjects,
        ),
        CuratedSampleTemplate(
            id = "ergonomic_loft",
            title = "Lofted Ergonomic Shell",
            subtitle = "Multi-section organic industrial shell",
            matcapPreset = MatcapPreset.STUDIO_CLAY,
            objectsBuilder = ::loftedErgonomicShellObjects,
        ),
        CuratedSampleTemplate(
            id = "precision_pulley",
            title = "Revolved V-Belt Pulley",
            subtitle = "360° lathe profile + bore assembly",
            matcapPreset = MatcapPreset.BRASS,
            objectsBuilder = ::revolvedPrecisionPulleyObjects,
        ),
        CuratedSampleTemplate(
            id = "swept_handle",
            title = "Swept Tubular Handle",
            subtitle = "Bishop-framed S-curve rail sweep",
            matcapPreset = MatcapPreset.PORCELAIN,
            objectsBuilder = ::sweptTubularHandleObjects,
        ),
        CuratedSampleTemplate(
            id = "acceptance_benchmark",
            title = "CAD Kernel Benchmark",
            subtitle = "48×22×32mm Block + Ø24×28mm Cylinder",
            matcapPreset = MatcapPreset.COBALT,
            objectsBuilder = ::acceptanceBenchmarkObjects,
        ),
    )

    fun acceptanceBenchmarkObjects(): List<CadObjectDescriptor> = listOf(
        CadObjectDescriptor(
            objId = "bench_box",
            name = "Block 48x22x32",
            kind = CadKind.BOX,
            posX = 0f,
            posY = 1.1f,
            posZ = 0f,
            width = 4.8f,
            height = 2.2f,
            depth = 3.2f,
            colorHex = 0xFF94A3B8L,
        ),
        CadObjectDescriptor(
            objId = "bench_cyl",
            name = "Bore Cyl 24x28",
            kind = CadKind.CYLINDER,
            posX = 0f,
            posY = 1.4f,
            posZ = 0f,
            radius = 1.2f,
            height = 2.8f,
            colorHex = 0xFF38BDF8L,
        ),
        CadObjectDescriptor(
            objId = "bench_light",
            name = "Studio Key Light",
            kind = CadKind.LIGHT,
            posX = 4.2f,
            posY = 5.4f,
            posZ = 3.6f,
            lightIntensity = 1.1f,
            colorHex = 0xFFFFE4B5L,
        ),
    )

    fun loftedErgonomicShellObjects(): List<CadObjectDescriptor> {
        // Pack 4 smooth cross-sections: bottom flange -> waist -> crown -> tip
        fun ellipseRing(rx: Float, rz: Float, y: Float, segs: Int = 20): List<Float> {
            val list = ArrayList<Float>(1 + segs * 3)
            list.add(segs.toFloat())
            for (i in 0 until segs) {
                val a = (i.toFloat() / segs) * (2f * PI.toFloat())
                list.add(cos(a) * rx)
                list.add(sin(a) * rz)
                list.add(y)
            }
            return list
        }

        val sections = buildList {
            add(4f) // 4 sections
            addAll(ellipseRing(1.75f, 1.05f, 0f))
            addAll(ellipseRing(1.35f, 0.85f, 0.9f))
            addAll(ellipseRing(1.58f, 0.96f, 1.85f))
            addAll(ellipseRing(0.85f, 0.54f, 2.55f))
        }

        return listOf(
            CadObjectDescriptor(
                objId = "loft_shell_body",
                name = "Ergonomic Shell",
                kind = CadKind.LOFT,
                posX = 0f,
                posY = 0f,
                posZ = 0f,
                surfacingData = sections,
                colorHex = 0xFFCBD5E1L,
            ),
            CadObjectDescriptor(
                objId = "loft_bezel_ring",
                name = "Switch Bezel",
                kind = CadKind.TORUS,
                posX = 0.55f,
                posY = 2.58f,
                posZ = 0f,
                radius = 0.34f,
                height = 0.08f,
                colorHex = 0xFF38BDF8L,
            ),
            CadObjectDescriptor(
                objId = "loft_light",
                name = "Studio Key Light",
                kind = CadKind.LIGHT,
                posX = 3.2f,
                posY = 4.8f,
                posZ = 2.8f,
                lightIntensity = 1.15f,
                colorHex = 0xFFFFE4B5L,
            ),
        )
    }

    fun revolvedPrecisionPulleyObjects(): List<CadObjectDescriptor> {
        // Profile in (radius, height) space for 360-degree lathe revolve around Y
        val pulleyProfile = listOf(
            0.35f, -0.65f,
            1.45f, -0.65f,
            1.45f, -0.38f,
            1.02f, -0.15f,
            1.02f, 0.15f,
            1.45f, 0.38f,
            1.45f, 0.65f,
            0.35f, 0.65f,
        )
        return listOf(
            CadObjectDescriptor(
                objId = "pulley_body",
                name = "V-Belt Pulley",
                kind = CadKind.REVOLVE,
                posX = 0f,
                posY = 0.7f,
                posZ = 0f,
                revolveAngleDeg = 360f,
                revolveAxis = "Y",
                sketchPoints = pulleyProfile,
                colorHex = 0xFFF59E0BL,
            ),
            CadObjectDescriptor(
                objId = "pulley_shaft",
                name = "Drive Keyway Boss",
                kind = CadKind.CYLINDER,
                posX = 0f,
                posY = 0.7f,
                posZ = 0f,
                radius = 0.42f,
                height = 1.9f,
                chamferAmount = 0.08f,
                colorHex = 0xFF94A3B8L,
            ),
            CadObjectDescriptor(
                objId = "pulley_light",
                name = "Key Light",
                kind = CadKind.LIGHT,
                posX = 3.0f,
                posY = 4.4f,
                posZ = 3.2f,
                lightIntensity = 1.1f,
                colorHex = 0xFFFFE4B5L,
            ),
        )
    }

    fun sweptTubularHandleObjects(): List<CadObjectDescriptor> {
        // Circular cross-section in UV + smooth 3D arch spine path
        val segs = 18
        val section = ArrayList<Float>(segs * 2)
        for (i in 0 until segs) {
            val a = (i.toFloat() / segs) * (2f * PI.toFloat())
            section.add(cos(a) * 0.24f)
            section.add(sin(a) * 0.24f)
        }
        val spine = mutableListOf<Float>()
        val spineSteps = 18
        for (i in 0..spineSteps) {
            val t = i.toFloat() / spineSteps
            val x = -1.8f + t * 3.6f
            val y = sin(t * PI.toFloat()) * 1.45f + 0.12f
            val z = sin(t * PI.toFloat() * 2f) * 0.35f
            spine.add(x); spine.add(y); spine.add(z)
        }
        return listOf(
            CadObjectDescriptor(
                objId = "sweep_handle",
                name = "Swept Grip Rail",
                kind = CadKind.SWEEP,
                posX = 0f,
                posY = 0f,
                posZ = 0f,
                sketchPoints = section,
                surfacingData = spine,
                colorHex = 0xFFE2E8F0L,
            ),
            CadObjectDescriptor(
                objId = "sweep_mount_left",
                name = "Left Escutcheon",
                kind = CadKind.CYLINDER,
                posX = -1.8f,
                posY = 0.14f,
                posZ = 0f,
                radius = 0.44f,
                height = 0.28f,
                filletRadius = 0.08f,
                colorHex = 0xFF38BDF8L,
            ),
            CadObjectDescriptor(
                objId = "sweep_mount_right",
                name = "Right Escutcheon",
                kind = CadKind.CYLINDER,
                posX = 1.8f,
                posY = 0.14f,
                posZ = 0f,
                radius = 0.44f,
                height = 0.28f,
                filletRadius = 0.08f,
                colorHex = 0xFF38BDF8L,
            ),
        )
    }

    fun chamferedBracketObjects(): List<CadObjectDescriptor> = listOf(
        CadObjectDescriptor(
            objId = "starter_group_assembly",
            name = "Bracket Assembly",
            kind = CadKind.GROUP,
            colorHex = 0xFF22D3EEL,
        ),
        CadObjectDescriptor(
            objId = "starter_base",
            name = "Chamfered Base",
            kind = CadKind.BOX,
            parentId = "starter_group_assembly",
            posX = 0f,
            posY = 0.45f,
            posZ = 0f,
            width = 3.2f,
            height = 0.9f,
            depth = 2.2f,
            chamferAmount = 0.16f,
            colorHex = 0xFF94A3B8L,
        ),
        CadObjectDescriptor(
            objId = "starter_boss",
            name = "Filleted Boss",
            kind = CadKind.CYLINDER,
            parentId = "starter_group_assembly",
            posX = -0.7f,
            posY = 1.35f,
            posZ = 0f,
            height = 1.1f,
            radius = 0.65f,
            filletRadius = 0.14f,
            colorHex = 0xFF38BDF8L,
        ),
        CadObjectDescriptor(
            objId = "starter_collar",
            name = "Precision Ring",
            kind = CadKind.TORUS,
            parentId = "starter_group_assembly",
            posX = 0.85f,
            posY = 1.05f,
            posZ = 0f,
            radius = 0.55f,
            height = 0.18f,
            colorHex = 0xFFF59E0BL,
        ),
        CadObjectDescriptor(
            objId = "starter_sketch",
            name = "Flange Guide Sketch",
            kind = CadKind.SKETCH_RECT,
            posX = 0f,
            posY = 0.02f,
            posZ = 0f,
            width = 4.2f,
            depth = 3.2f,
            extrudeHeight = 0f,
            sketchPlane = SketchPlane.XZ,
            colorHex = 0xFF22D3EEL,
        ),
        CadObjectDescriptor(
            objId = "starter_light_key",
            name = "Studio Key Light",
            kind = CadKind.LIGHT,
            posX = 3.4f,
            posY = 4.6f,
            posZ = 3.0f,
            lightIntensity = 1.15f,
            colorHex = 0xFFFFE4B5L,
        ),
    )
}
