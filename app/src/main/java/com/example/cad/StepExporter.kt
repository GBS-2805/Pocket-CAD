package com.example.cad

import com.example.data.CadObjectDescriptor
import java.util.Locale

/**
 * ISO 10303-21 STEP AP214 writer emitting authentic analytic B-Rep entities directly from
 * [BrepSolid] topology graphs (MANIFOLD_SOLID_BREP, CLOSED_SHELL, ADVANCED_FACE, EDGE_LOOP,
 * ORIENTED_EDGE, EDGE_CURVE, VERTEX_POINT, PLANE, CYLINDRICAL_SURFACE, CONICAL_SURFACE,
 * SPHERICAL_SURFACE, TOROIDAL_SURFACE, B_SPLINE_SURFACE_WITH_KNOTS, LINE, CIRCLE).
 *
 * Units are millimeters (1 scene unit = 10 mm).
 */
object StepExporter {
    private const val MM = CadKernelMath.UNITS_TO_MM

    /**
     * Converts a clamped/non-decreasing knot vector into strictly increasing unique knots paired
     * with integer multiplicities, as required by ISO 10303-21 AP214 B-spline entities.
     */
    internal fun compressKnots(knots: List<Float>, eps: Float = 1e-5f): Pair<List<Int>, List<Float>> {
        if (knots.isEmpty()) return emptyList<Int>() to emptyList()
        val mults = ArrayList<Int>(knots.size)
        val unique = ArrayList<Float>(knots.size)
        var current = knots[0]
        var count = 1
        for (i in 1 until knots.size) {
            val k = knots[i]
            if (kotlin.math.abs(k - current) <= eps) {
                count++
            } else {
                mults.add(count)
                unique.add(current)
                current = k
                count = 1
            }
        }
        mults.add(count)
        unique.add(current)
        return mults to unique
    }

    fun generateStepBytes(
        projectName: String,
        objects: List<CadObjectDescriptor>,
    ): ByteArray = generateStep(projectName, objects).toByteArray(Charsets.UTF_8)

    fun generateStep(
        projectName: String,
        objects: List<CadObjectDescriptor>,
    ): String {
        val byId = objects.associateBy { it.objId }
        val solids = objects
            .filter { SceneHierarchy.isEffectivelyVisible(it, byId) }
            .mapNotNull { BrepKernel.buildSolid(it) }

        val sb = StringBuilder(4096)
        val safeName = projectName.replace("'", " ").take(48).ifBlank { "Formia_Model" }

        sb.appendLine("ISO-10303-21;")
        sb.appendLine("HEADER;")
        sb.appendLine("FILE_DESCRIPTION(('Formia Analytic B-Rep Export'),'2;1');")
        sb.appendLine("FILE_NAME('$safeName.stp','2026-12-18T00:00:00',('Formia'),('Formia CAD'),'','','');")
        sb.appendLine("FILE_SCHEMA(('AUTOMOTIVE_DESIGN'));")
        sb.appendLine("ENDSEC;")
        sb.appendLine("DATA;")

        var nextId = 1
        fun add(entity: String): Int {
            val id = nextId++
            sb.append('#').append(id).append('=').append(entity).append(";\n")
            return id
        }

        fun pt(v: Vec3): Int = add(
            String.format(Locale.US, "CARTESIAN_POINT('',(%.5f,%.5f,%.5f))", v.x * MM, v.y * MM, v.z * MM),
        )

        fun dir(v: Vec3): Int {
            val n = v.normalized()
            return add(String.format(Locale.US, "DIRECTION('',(%.6f,%.6f,%.6f))", n.x, n.y, n.z))
        }

        fun axis2(origin: Vec3, zAxis: Vec3, xAxis: Vec3): Int {
            val pId = pt(origin)
            val zId = dir(zAxis)
            val xId = dir(xAxis)
            return add("AXIS2_PLACEMENT_3D('',#$pId,#$zId,#$xId)")
        }

        val appContext = add("APPLICATION_CONTEXT('core data for automotive mechanical design processes')")
        val prodCtx = add("PRODUCT_CONTEXT('',#$appContext,'mechanical')")
        val prod = add("PRODUCT('$safeName','$safeName','',(#$prodCtx))")
        val pdf = add("PRODUCT_DEFINITION_FORMATION('','',#$prod)")
        val pdc = add("PRODUCT_DEFINITION_CONTEXT('part definition',#$appContext,'design')")
        val pd = add("PRODUCT_DEFINITION('design','',#$pdf,#$pdc)")
        val pds = add("PRODUCT_DEFINITION_SHAPE('','',#$pd)")
        val geomCtx = add("(LENGTH_UNIT()NAMED_UNIT(*)SI_UNIT(.MILLI.,.METRE.))")
        val angCtx = add("(NAMED_UNIT(*)PLANE_ANGLE_UNIT()SI_UNIT($,.RADIAN.))")
        val solidAngCtx = add("(NAMED_UNIT(*)SOLID_ANGLE_UNIT()SI_UNIT($,.STERADIAN.))")
        val uncert = add("UNCERTAINTY_MEASURE_WITH_UNIT(LENGTH_MEASURE(1.E-04),#$geomCtx,'distance_accuracy_value','')")
        val repCtx = add("(GEOMETRIC_REPRESENTATION_CONTEXT(3)GLOBAL_UNCERTAINTY_ASSIGNED_CONTEXT((#$uncert))GLOBAL_UNIT_ASSIGNED_CONTEXT((#$geomCtx,#$angCtx,#$solidAngCtx))REPRESENTATION_CONTEXT('Context #1','3D Context'))")

        val solidIds = ArrayList<Int>(solids.size)
        for (solid in solids) {
            val vertIds = HashMap<Int, Int>(solid.vertices.size)
            for (v in solid.vertices) {
                val pId = pt(v.point)
                vertIds[v.id] = add("VERTEX_POINT('',#$pId)")
            }

            val edgeIds = HashMap<Int, Int>(solid.edges.size)
            for (e in solid.edges) {
                val sId = vertIds[e.startVertexId] ?: continue
                val eId = vertIds[e.endVertexId] ?: continue
                val curveId = when (val c = e.curve) {
                    is BrepCurve.LineCurve -> {
                        val pId = pt(c.start)
                        val dId = dir(c.direction)
                        val vecId = add(String.format(Locale.US, "VECTOR('',#$dId,%.5f)", (c.length * MM).coerceAtLeast(1e-4f)))
                        add("LINE('',#$pId,#$vecId)")
                    }
                    is BrepCurve.CircleCurve -> {
                        val aId = axis2(c.center, c.normal, c.refDir)
                        add(String.format(Locale.US, "CIRCLE('',#$aId,%.5f)", c.radius * MM))
                    }
                    is BrepCurve.NurbsCurveGeom -> {
                        val cpIds = c.curve.controlPoints.map { cp -> pt(cp.point) }
                        val (multList, uniqueKnots) = compressKnots(c.curve.knots)
                        val mults = multList.joinToString(",")
                        val knotStr = uniqueKnots.joinToString(",") { String.format(Locale.US, "%.5f", it) }
                        val hasRational = c.curve.controlPoints.any { kotlin.math.abs(it.weight - 1f) > 1e-4f }
                        if (hasRational) {
                            val wStr = c.curve.controlPoints.joinToString(",") { String.format(Locale.US, "%.5f", it.weight) }
                            add("(BOUNDED_CURVE()B_SPLINE_CURVE(${c.curve.degree},(${cpIds.joinToString(",") { "#$it" }}),.UNSPECIFIED.,.F.,.F.)B_SPLINE_CURVE_WITH_KNOTS(($mults),($knotStr),.UNSPECIFIED.)CURVE()GEOMETRIC_REPRESENTATION_ITEM()RATIONAL_B_SPLINE_CURVE(($wStr))REPRESENTATION_ITEM(''))")
                        } else {
                            add("B_SPLINE_CURVE_WITH_KNOTS('',${c.curve.degree},(${cpIds.joinToString(",") { "#$it" }}),.UNSPECIFIED.,.F.,.F.,($mults),($knotStr),.UNSPECIFIED.)")
                        }
                    }
                }
                edgeIds[e.id] = add("EDGE_CURVE('',#$sId,#$eId,#$curveId,.T.)")
            }

            val faceIds = ArrayList<Int>(solid.shell.faces.size)
            for (face in solid.shell.faces) {
                val surfId = when (val s = face.surface) {
                    is BrepSurface.PlaneSurface -> {
                        val aId = axis2(s.origin, s.normal, s.refDir)
                        add("PLANE('',#$aId)")
                    }
                    is BrepSurface.CylinderSurface -> {
                        val aId = axis2(s.origin, s.axis, s.refDir)
                        add(String.format(Locale.US, "CYLINDRICAL_SURFACE('',#$aId,%.5f)", s.radius * MM))
                    }
                    is BrepSurface.ConeSurface -> {
                        val aId = axis2(s.apex, s.axis, s.refDir)
                        add(String.format(Locale.US, "CONICAL_SURFACE('',#$aId,%.5f,%.6f)", s.baseRadius * MM, s.halfAngleRad))
                    }
                    is BrepSurface.SphereSurface -> {
                        val aId = axis2(s.center, Vec3.UNIT_Y, Vec3.UNIT_X)
                        add(String.format(Locale.US, "SPHERICAL_SURFACE('',#$aId,%.5f)", s.radius * MM))
                    }
                    is BrepSurface.TorusSurface -> {
                        val aId = axis2(s.center, s.axis, s.refDir)
                        add(String.format(Locale.US, "TOROIDAL_SURFACE('',#$aId,%.5f,%.5f)", s.majorRadius * MM, s.minorRadius * MM))
                    }
                    is BrepSurface.NurbsPatchSurface -> {
                        val ns = s.surface
                        val rows = (0 until ns.rows).joinToString(",") { r ->
                            val cols = (0 until ns.cols).joinToString(",") { c -> "#${pt(ns.at(r, c).point)}" }
                            "($cols)"
                        }
                        val (uMultList, uUniqueKnots) = compressKnots(ns.knotsU)
                        val (vMultList, vUniqueKnots) = compressKnots(ns.knotsV)
                        val uMults = uMultList.joinToString(",")
                        val vMults = vMultList.joinToString(",")
                        val uKnots = uUniqueKnots.joinToString(",") { String.format(Locale.US, "%.5f", it) }
                        val vKnots = vUniqueKnots.joinToString(",") { String.format(Locale.US, "%.5f", it) }
                        val hasRational = ns.controlNet.any { kotlin.math.abs(it.weight - 1f) > 1e-4f }
                        if (hasRational) {
                            val wRows = (0 until ns.rows).joinToString(",") { r ->
                                val wCols = (0 until ns.cols).joinToString(",") { c ->
                                    String.format(Locale.US, "%.5f", ns.at(r, c).weight)
                                }
                                "($wCols)"
                            }
                            add("(BOUNDED_SURFACE()B_SPLINE_SURFACE(${ns.degreeU},${ns.degreeV},($rows),.UNSPECIFIED.,.F.,.F.,.F.)B_SPLINE_SURFACE_WITH_KNOTS(($uMults),($vMults),($uKnots),($vKnots),.UNSPECIFIED.)GEOMETRIC_REPRESENTATION_ITEM()RATIONAL_B_SPLINE_SURFACE(($wRows))REPRESENTATION_ITEM('')SURFACE())")
                        } else {
                            add("B_SPLINE_SURFACE_WITH_KNOTS('',${ns.degreeU},${ns.degreeV},($rows),.UNSPECIFIED.,.F.,.F.,.F.,($uMults),($vMults),($uKnots),($vKnots),.UNSPECIFIED.)")
                        }
                    }
                }

                val orientedIds = face.outerLoop.coedges.mapNotNull { co ->
                    val eId = edgeIds[co.edgeId] ?: return@mapNotNull null
                    val sense = if (co.sameSense) ".T." else ".F."
                    add("ORIENTED_EDGE('',*,*,#$eId,$sense)")
                }
                val loopId = add("EDGE_LOOP('',(${orientedIds.joinToString(",") { "#$it" }}))")
                val boundId = add("FACE_OUTER_BOUND('',#$loopId,.T.)")
                val fSense = if (face.sameSense) ".T." else ".F."
                faceIds.add(add("ADVANCED_FACE('',(#$boundId),#$surfId,$fSense)"))
            }

            val shellId = add("CLOSED_SHELL('',(${faceIds.joinToString(",") { "#$it" }}))")
            val solidName = solid.name.replace("'", " ").take(40).ifBlank { "Solid" }
            solidIds.add(add("MANIFOLD_SOLID_BREP('$solidName',#$shellId)"))
        }

        val itemsStr = solidIds.joinToString(",") { "#$it" }
        val repId = add("ADVANCED_BREP_SHAPE_REPRESENTATION('$safeName',($itemsStr),#$repCtx)")
        add("SHAPE_DEFINITION_REPRESENTATION(#$pds,#$repId)")

        sb.appendLine("ENDSEC;")
        sb.appendLine("END-ISO-10303-21;")
        return sb.toString()
    }
}
