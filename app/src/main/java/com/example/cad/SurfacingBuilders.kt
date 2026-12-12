package com.example.cad

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import com.example.data.CadObjectDescriptor
import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Open-source derived 3D surfacing builders for Formia CAD:
 * - Revolve: adapted from JSCAD `@jscad/modeling` `extrudeRotate` (MIT License)
 * - Sweep: Bishop Parallel-Transport Frame adapted from `three.js` `computeFrenetFrames` (MIT License)
 * - Loft: minimum-twist seam-aligned multi-section skinning + Earcut caps (ISC License)
 * - Sketch Text: Android `Path` + `PathMeasure` flattening + hole classification -> Earcut
 */
object SurfacingBuilders {

    data class TextContours2D(
        val outers: List<List<Vec2>>,
        val holes: List<List<Vec2>>,
    )

    fun buildRevolveMesh(obj: CadObjectDescriptor): CadMesh {
        val pts2D = unpackPairs(obj.sketchPoints)
        if (pts2D.size < 3) return CadMesh(emptyList(), emptyList(), Vec3.ZERO, Vec3.ZERO)

        val cleaned = ensureCcw2D(pts2D).map { (rRaw, yRaw) ->
            // Clamp cross-section to r >= 0.02 so center seams don't fold inverted
            max(0.02f, abs(rRaw)) to yRaw
        }
        val maxR = cleaned.maxOfOrNull { it.first } ?: 1f
        val sweepDeg = obj.revolveAngleDeg.coerceIn(10f, 360f)
        val fullCircle = sweepDeg >= 359.5f
        val baseSegs = CadKernelMath.sagittaSegments(maxR * CadKernelMath.UNITS_TO_MM, 0.02f).coerceIn(16, 72)
        val steps = max(4, ((sweepDeg / 360f) * baseSegs).toInt())
        val sweepRad = sweepDeg * (PI.toFloat() / 180f)
        val useXAxis = obj.revolveAxis.equals("X", ignoreCase = true)

        fun revolvePoint(r: Float, h: Float, angle: Float): Vec3 {
            val effAngle = if (useXAxis) -angle else angle
            val c = cos(effAngle)
            val s = sin(effAngle)
            return if (useXAxis) {
                Vec3(h, r * c, r * s)
            } else {
                Vec3(r * c, h, r * s)
            }
        }

        val rings = ArrayList<List<Vec3>>(steps + 1)
        val ringCount = if (fullCircle) steps else steps + 1
        for (sIdx in 0 until ringCount) {
            val theta = (sIdx.toFloat() / steps) * sweepRad
            rings.add(cleaned.map { (r, h) -> revolvePoint(r, h, theta) })
        }

        val tris = ArrayList<CadTriangle>(rings.size * cleaned.size * 2)
        val profCount = cleaned.size
        val segPairs = if (fullCircle) rings.size else rings.size - 1

        for (sIdx in 0 until segPairs) {
            val r0 = rings[sIdx]
            val r1 = rings[(sIdx + 1) % rings.size]
            for (pIdx in 0 until profCount) {
                val pNext = (pIdx + 1) % profCount
                addTriIfValid(tris, r0[pIdx], r0[pNext], r1[pNext])
                addTriIfValid(tris, r0[pIdx], r1[pNext], r1[pIdx])
            }
        }

        if (!fullCircle && rings.size >= 2) {
            val cap2D = cleaned.map { Vec2(it.first, it.second) }
            val startRing = rings.first()
            val endRing = rings.last()
            appendCapWithZeroTJunctions(
                tris = tris,
                ring3D = startRing,
                ring2D = cap2D,
                reverseWinding = true,
            )
            appendCapWithZeroTJunctions(
                tris = tris,
                ring3D = endRing,
                ring2D = cap2D,
                reverseWinding = false,
            )
        }

        val edges = buildRevolveFeatureEdges(cleaned, rings, fullCircle)
        return CadMesh(tris, edges, Vec3.ZERO, Vec3.ZERO)
    }

    private fun buildRevolveFeatureEdges(
        profile: List<Pair<Float, Float>>,
        rings: List<List<Vec3>>,
        fullCircle: Boolean,
    ): List<CadEdge> {
        if (rings.isEmpty()) return emptyList()
        val edges = ArrayList<CadEdge>()
        val n = profile.size
        val rCount = rings.size
        val segPairs = if (fullCircle) rCount else rCount - 1
        for (pIdx in 0 until n) {
            val prev = profile[(pIdx - 1 + n) % n]
            val curr = profile[pIdx]
            val next = profile[(pIdx + 1) % n]
            val dx1 = curr.first - prev.first
            val dy1 = curr.second - prev.second
            val dx2 = next.first - curr.first
            val dy2 = next.second - curr.second
            val l1 = sqrt(dx1 * dx1 + dy1 * dy1).coerceAtLeast(1e-5f)
            val l2 = sqrt(dx2 * dx2 + dy2 * dy2).coerceAtLeast(1e-5f)
            val cosCorner = (dx1 * dx2 + dy1 * dy2) / (l1 * l2)
            if (cosCorner < CadKernelMath.CREASE_ANGLE_COS_30_DEG) {
                for (sIdx in 0 until segPairs) {
                    val a = rings[sIdx][pIdx]
                    val b = rings[(sIdx + 1) % rCount][pIdx]
                    edges.add(CadEdge(a, b, isCrease = true))
                }
            }
        }
        if (!fullCircle && rings.size >= 2) {
            for (ring in listOf(rings.first(), rings.last())) {
                for (i in ring.indices) {
                    edges.add(CadEdge(ring[i], ring[(i + 1) % ring.size], isCrease = true))
                }
            }
        }
        return edges
    }

    /**
     * Multi-section Loft builder: unpacks flat [sectionCount, k0, u0,v0,z0, ...] from [obj.surfacingData],
     * resamples each closed section to uniform point count K, aligns seam rotation to minimize twist,
     * skins quad bands, and caps start/end faces without T-junctions.
     */
    fun buildLoftMesh(obj: CadObjectDescriptor): CadMesh {
        val rawSections = unpackLoftSections(obj.surfacingData)
        if (rawSections.size < 2) {
            // Sensible default 2-section tapered loft if descriptor has empty surfacingData
            val base = listOf(
                Vec3(-1f, 0f, -0.7f),
                Vec3(1f, 0f, -0.7f),
                Vec3(1f, 0f, 0.7f),
                Vec3(-1f, 0f, 0.7f),
            )
            val top = listOf(
                Vec3(-0.6f, 1.8f, -0.45f),
                Vec3(0.6f, 1.8f, -0.45f),
                Vec3(0.6f, 1.8f, 0.45f),
                Vec3(-0.6f, 1.8f, 0.45f),
            )
            return loftRingsToMesh(listOf(base, top))
        }

        val targetCount = rawSections.maxOf { it.size }.coerceIn(8, 36)
        val resampled = rawSections.map { sec -> resampleClosedRing3D(sec, targetCount) }
        val aligned = ArrayList<List<Vec3>>(resampled.size)
        aligned.add(ensureCcwTopDown3D(resampled.first()))

        for (i in 1 until resampled.size) {
            val prev = aligned.last()
            val cur = resampled[i]
            aligned.add(alignSeamMinimumTwist(prev, cur))
        }
        return loftRingsToMesh(aligned)
    }

    private fun loftRingsToMesh(rings: List<List<Vec3>>): CadMesh {
        if (rings.size < 2) return CadMesh(emptyList(), emptyList(), Vec3.ZERO, Vec3.ZERO)
        val tris = ArrayList<CadTriangle>(rings.size * rings.first().size * 2)
        val n = rings.first().size

        for (rIdx in 0 until rings.lastIndex) {
            val lower = rings[rIdx]
            val upper = rings[rIdx + 1]
            for (i in 0 until n) {
                val next = (i + 1) % n
                addTriIfValid(tris, lower[next], lower[i], upper[i])
                addTriIfValid(tris, lower[next], upper[i], upper[next])
            }
        }

        val bottom = rings.first()
        val bottom2D = bottom.map { Vec2(it.x, it.z) }
        appendCapWithZeroTJunctions(
            tris = tris,
            ring3D = bottom,
            ring2D = bottom2D,
            reverseWinding = false,
        )

        val top = rings.last()
        val top2D = top.map { Vec2(it.x, it.z) }
        appendCapWithZeroTJunctions(
            tris = tris,
            ring3D = top,
            ring2D = top2D,
            reverseWinding = true,
        )

        val edges = ArrayList<CadEdge>(n * 2)
        for (i in 0 until n) {
            edges.add(CadEdge(bottom[i], bottom[(i + 1) % n], isCrease = true))
            edges.add(CadEdge(top[i], top[(i + 1) % n], isCrease = true))
        }
        return CadMesh(tris, edges, Vec3.ZERO, Vec3.ZERO)
    }

    /**
     * Sweeps a 2D closed section (`obj.sketchPoints`) along a 3D spine path (`obj.surfacingData` XYZ triples)
     * using parallel-transport Bishop framing (zero gimbal flip).
     */
    fun buildSweepMesh(obj: CadObjectDescriptor): CadMesh {
        val profileRaw = unpackPairs(obj.sketchPoints).map { Vec2(it.first, it.second) }
        val profile = if (profileRaw.size >= 3) {
            PolyBool2D.ensureCcw(profileRaw)
        } else {
            val r = 0.25f
            (0 until 14).map { i ->
                val a = (i.toFloat() / 14f) * (2f * PI.toFloat())
                Vec2(cos(a) * r, sin(a) * r)
            }
        }

        val spine = unpackTriples(obj.surfacingData).let { raw ->
            if (raw.size >= 2) raw else listOf(Vec3(0f, 0f, 0f), Vec3(0f, 1.5f, 0.5f), Vec3(0.8f, 2.2f, 0f))
        }

        val frames = computeBishopFrames(spine)
        val rings = ArrayList<List<Vec3>>(spine.size)
        for (i in spine.indices) {
            val p = spine[i]
            val (_, nrm, binorm) = frames[i]
            rings.add(profile.map { uv -> p + nrm * uv.u + binorm * uv.v })
        }

        val n = profile.size
        val tris = ArrayList<CadTriangle>(rings.size * n * 2)
        for (rIdx in 0 until rings.lastIndex) {
            val aRing = rings[rIdx]
            val bRing = rings[rIdx + 1]
            for (i in 0 until n) {
                val next = (i + 1) % n
                addTriIfValid(tris, aRing[i], aRing[next], bRing[next])
                addTriIfValid(tris, aRing[i], bRing[next], bRing[i])
            }
        }

        val startRing = rings.first()
        val endRing = rings.last()
        appendCapWithZeroTJunctions(
            tris = tris,
            ring3D = startRing,
            ring2D = profile,
            reverseWinding = true,
        )
        appendCapWithZeroTJunctions(
            tris = tris,
            ring3D = endRing,
            ring2D = profile,
            reverseWinding = false,
        )

        val edges = ArrayList<CadEdge>(n * 2)
        for (i in 0 until n) {
            edges.add(CadEdge(startRing[i], startRing[(i + 1) % n], isCrease = true))
            edges.add(CadEdge(endRing[i], endRing[(i + 1) % n], isCrease = true))
        }
        return CadMesh(tris, edges, Vec3.ZERO, Vec3.ZERO)
    }

    /**
     * Emits closed planar cap triangles for [ring3D].
     * Prefers a centroid fan whenever [ring2D] is strictly star-shaped wrt its centroid so that
     * resampled collinear boundary vertices never cause T-junctions. Falls back to Earcut for concave sections.
     */
    private fun appendCapWithZeroTJunctions(
        tris: MutableList<CadTriangle>,
        ring3D: List<Vec3>,
        ring2D: List<Vec2>,
        reverseWinding: Boolean,
    ) {
        val n = ring3D.size
        if (n < 3) return
        val totalArea = EarcutTriangulator.signedArea(ring2D)
        val isCcw = totalArea >= 0f
        var c2d = Vec2(0f, 0f)
        var c3d = Vec3.ZERO
        for (i in 0 until n) {
            c2d += ring2D[i]
            c3d += ring3D[i]
        }
        c2d = c2d * (1f / n.toFloat())
        c3d = c3d * (1f / n.toFloat())

        var starValid = abs(totalArea) > 1e-6f
        if (starValid) {
            val expectedSign = if (isCcw) 1f else -1f
            for (i in 0 until n) {
                val p1 = ring2D[i]
                val p2 = ring2D[(i + 1) % n]
                val fanArea2 = (p1.u - c2d.u) * (p2.v - c2d.v) - (p1.v - c2d.v) * (p2.u - c2d.u)
                if (fanArea2 * expectedSign <= 1e-6f) {
                    starValid = false
                    break
                }
            }
        }

        if (starValid) {
            val flipForOrientation = reverseWinding xor !isCcw
            for (i in 0 until n) {
                val next = (i + 1) % n
                if (flipForOrientation) {
                    addTriIfValid(tris, c3d, ring3D[next], ring3D[i])
                } else {
                    addTriIfValid(tris, c3d, ring3D[i], ring3D[next])
                }
            }
            return
        }

        val capIdx = EarcutTriangulator.triangulateSimple(ring2D)
        val flipForOrientation = reverseWinding xor !isCcw
        var k = 0
        while (k + 2 < capIdx.size) {
            val a = capIdx[k]
            val b = capIdx[k + 1]
            val c = capIdx[k + 2]
            if (flipForOrientation) {
                addTriIfValid(tris, ring3D[a], ring3D[c], ring3D[b])
            } else {
                addTriIfValid(tris, ring3D[a], ring3D[b], ring3D[c])
            }
            k += 3
        }
    }

    /**
     * Parallel-transport Bishop frames along 3D polyline [spine], adapted from three.js `computeFrenetFrames` (MIT).
     * Returns (tangent, normal, binormal) triples at every spine vertex.
     */
    fun computeBishopFrames(spine: List<Vec3>): List<Triple<Vec3, Vec3, Vec3>> {
        if (spine.size < 2) return listOf(Triple(Vec3.UNIT_Y, Vec3.UNIT_X, Vec3.UNIT_Z))
        val tangents = ArrayList<Vec3>(spine.size)
        for (i in spine.indices) {
            val t = when (i) {
                0 -> (spine[1] - spine[0]).normalized()
                spine.lastIndex -> (spine[i] - spine[i - 1]).normalized()
                else -> (spine[i + 1] - spine[i - 1]).normalized()
            }
            tangents.add(t)
        }

        val t0 = tangents[0]
        val ref = if (abs(t0.y) < 0.9f) Vec3.UNIT_Y else Vec3.UNIT_X
        var n = t0.cross(ref).normalized()
        var b = t0.cross(n).normalized()

        val result = ArrayList<Triple<Vec3, Vec3, Vec3>>(spine.size)
        result.add(Triple(t0, n, b))

        for (i in 1 until spine.size) {
            val prevT = tangents[i - 1]
            val currT = tangents[i]
            val rotAxis = prevT.cross(currT)
            val sinA = rotAxis.length()
            if (sinA > 1e-5f) {
                val axis = rotAxis / sinA
                val cosA = prevT.dot(currT).coerceIn(-1f, 1f)
                n = rotateAroundAxis(n, axis, cosA, sinA).normalized()
            }
            // Re-orthogonalize against currT to avoid drift
            n = (n - currT * n.dot(currT)).normalized()
            b = currT.cross(n).normalized()
            result.add(Triple(currT, n, b))
        }
        return result
    }

    /**
     * Converts text string [text] at physical height [textSizeMm] into 2D outer + hole polygon contours
     * using Android `Paint.getTextPath` + `PathMeasure` contour flattening.
     * Falls back cleanly to a rectangular frame if run on a headless JVM mock environment.
     */
    fun extractTextContours2D(text: String, textSizeMm: Float = 16f): TextContours2D {
        val cleanText = text.trim().ifEmpty { "CAD" }
        val targetHeightUnits = (textSizeMm / CadKernelMath.UNITS_TO_MM).coerceIn(0.4f, 6f)

        val contours = runCatching {
            val paint = Paint().apply {
                isAntiAlias = false
                textSize = 100f
            }
            val path = Path()
            paint.getTextPath(cleanText, 0, cleanText.length, 0f, 0f, path)
            val bounds = android.graphics.RectF()
            path.computeBounds(bounds, true)
            val glyphH = bounds.height().coerceAtLeast(10f)
            val cx = bounds.centerX()
            val cy = bounds.centerY()
            val scale = targetHeightUnits / glyphH

            val pm = PathMeasure(path, false)
            val rawLoops = mutableListOf<List<Vec2>>()
            val pos = FloatArray(2)
            do {
                val len = pm.length
                if (len > 2f) {
                    val steps = (len / 4.5f).toInt().coerceIn(8, 72)
                    val pts = ArrayList<Vec2>(steps)
                    for (i in 0 until steps) {
                        val dist = (i.toFloat() / steps) * len
                        pm.getPosTan(dist, pos, null)
                        val u = (pos[0] - cx) * scale
                        val v = (pos[1] - cy) * scale
                        pts.add(Vec2(u, v))
                    }
                    val dedup = SketchCurveEngine.deduplicateSequential(pts, 0.008f)
                    if (dedup.size >= 3 && abs(EarcutTriangulator.signedArea(dedup)) > 1e-4f) {
                        rawLoops.add(dedup)
                    }
                }
            } while (pm.nextContour())
            rawLoops
        }.getOrElse { emptyList() }

        if (contours.isEmpty()) {
            val hw = (cleanText.length * targetHeightUnits * 0.35f).coerceIn(0.4f, 4f)
            val hd = targetHeightUnits * 0.5f
            return TextContours2D(
                outers = listOf(listOf(Vec2(-hw, -hd), Vec2(hw, -hd), Vec2(hw, hd), Vec2(-hw, hd))),
                holes = emptyList(),
            )
        }

        // Classify each contour by nesting depth inside other contours (even = outer, odd = hole)
        val outers = mutableListOf<List<Vec2>>()
        val holes = mutableListOf<List<Vec2>>()
        for (i in contours.indices) {
            val samplePt = contours[i].first()
            var depth = 0
            for (j in contours.indices) {
                if (i == j) continue
                if (PolyBool2D.pointInPolygon(samplePt, contours[j])) {
                    depth++
                }
            }
            if (depth % 2 == 0) {
                outers.add(PolyBool2D.ensureCcw(contours[i]))
            } else {
                holes.add(PolyBool2D.ensureCw(contours[i]))
            }
        }
        return TextContours2D(outers = outers, holes = holes)
    }

    fun buildSketchTextMesh(obj: CadObjectDescriptor): CadMesh {
        val textContours = extractTextContours2D(obj.sketchText.ifBlank { obj.name }, obj.textSizeMm)
        val frame = obj.customPlaneFrame ?: SketchPlaneFrame.fromSketchPlane(obj.sketchPlane)
        val extrude = obj.extrudeHeight

        if (extrude <= 0.02f) {
            val loops3D = (textContours.outers + textContours.holes).map { loop ->
                loop.map { uv -> frame.toWorld3D(uv, 0f) }
            }
            val edges = ArrayList<CadEdge>()
            for (loop in loops3D) {
                for (i in loop.indices) {
                    edges.add(CadEdge(loop[i], loop[(i + 1) % loop.size], isCrease = true))
                }
            }
            return CadMesh(emptyList(), edges, Vec3.ZERO, Vec3.ZERO, sketchLoops = loops3D)
        }

        // Pair each hole contour with the enclosing outer contour, then extrude + Earcut cap
        val tris = ArrayList<CadTriangle>()
        val usedHoles = HashSet<Int>()

        for (outer in textContours.outers) {
            val enclosedHoles = mutableListOf<List<Vec2>>()
            for ((hIdx, hole) in textContours.holes.withIndex()) {
                if (hIdx !in usedHoles && PolyBool2D.pointInPolygon(hole.first(), outer)) {
                    enclosedHoles.add(hole)
                    usedHoles.add(hIdx)
                }
            }
            appendExtrudedContourWithHoles(tris, outer, enclosedHoles, frame, extrude)
        }

        return CadMesh(tris, emptyList(), Vec3.ZERO, Vec3.ZERO)
    }

    fun appendExtrudedContourWithHoles(
        tris: MutableList<CadTriangle>,
        outer: List<Vec2>,
        holes: List<List<Vec2>>,
        frame: SketchPlaneFrame,
        extrudeHeight: Float,
    ) {
        val ccwOuter = PolyBool2D.ensureCcw(outer)
        val cwHoles = holes.map { PolyBool2D.ensureCw(it) }
        val allRings = listOf(ccwOuter) + cwHoles

        // Side walls for outer ring (outward) and inner holes (inward toward hole void)
        for (ring in allRings) {
            val bot = ring.map { frame.toWorld3D(it, 0f) }
            val top = ring.map { frame.toWorld3D(it, extrudeHeight) }
            for (i in ring.indices) {
                val next = (i + 1) % ring.size
                addTriIfValid(tris, bot[next], bot[i], top[i])
                addTriIfValid(tris, bot[next], top[i], top[next])
            }
        }

        // Caps via Earcut with hole bridging
        val (verts2D, capIndices) = EarcutTriangulator.triangulateWithHoles(ccwOuter, cwHoles)
        val botVerts = verts2D.map { frame.toWorld3D(it, 0f) }
        val topVerts = verts2D.map { frame.toWorld3D(it, extrudeHeight) }
        var t = 0
        while (t + 2 < capIndices.size) {
            val a = capIndices[t]; val b = capIndices[t + 1]; val c = capIndices[t + 2]
            addTriIfValid(tris, topVerts[c], topVerts[b], topVerts[a])
            addTriIfValid(tris, botVerts[a], botVerts[b], botVerts[c])
            t += 3
        }
    }

    fun packLoftSections(sections: List<List<Vec3>>): List<Float> {
        val out = ArrayList<Float>()
        out.add(sections.size.toFloat())
        for (sec in sections) {
            out.add(sec.size.toFloat())
            for (p in sec) {
                out.add(p.x); out.add(p.y); out.add(p.z)
            }
        }
        return out
    }

    private fun unpackLoftSections(data: List<Float>): List<List<Vec3>> {
        if (data.size < 5) return emptyList()
        val count = data[0].toInt().coerceIn(0, 24)
        var cursor = 1
        val out = ArrayList<List<Vec3>>(count)
        repeat(count) {
            if (cursor >= data.size) return out
            val ringLen = data[cursor++].toInt().coerceIn(0, 128)
            val ring = ArrayList<Vec3>(ringLen)
            repeat(ringLen) {
                if (cursor + 2 < data.size) {
                    ring.add(Vec3(data[cursor], data[cursor + 1], data[cursor + 2]))
                    cursor += 3
                }
            }
            if (ring.size >= 3) out.add(ring)
        }
        return out
    }

    private fun unpackPairs(flat: List<Float>): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>(flat.size / 2)
        var i = 0
        while (i + 1 < flat.size) {
            out.add(flat[i] to flat[i + 1])
            i += 2
        }
        return out
    }

    private fun unpackTriples(flat: List<Float>): List<Vec3> {
        val out = ArrayList<Vec3>(flat.size / 3)
        var i = 0
        while (i + 2 < flat.size) {
            out.add(Vec3(flat[i], flat[i + 1], flat[i + 2]))
            i += 3
        }
        return out
    }

    private fun resampleClosedRing3D(ring: List<Vec3>, count: Int): List<Vec3> {
        if (ring.size == count) return ring
        val n = ring.size
        val cumLen = FloatArray(n + 1)
        for (i in 0 until n) {
            cumLen[i + 1] = cumLen[i] + (ring[(i + 1) % n] - ring[i]).length()
        }
        val total = cumLen[n].coerceAtLeast(1e-5f)
        val out = ArrayList<Vec3>(count)
        for (k in 0 until count) {
            val targetD = (k.toFloat() / count) * total
            var seg = 0
            while (seg < n - 1 && cumLen[seg + 1] < targetD) seg++
            val segLen = (cumLen[seg + 1] - cumLen[seg]).coerceAtLeast(1e-5f)
            val t = ((targetD - cumLen[seg]) / segLen).coerceIn(0f, 1f)
            out.add(ring[seg].lerp(ring[(seg + 1) % n], t))
        }
        return out
    }

    private fun ensureCcwTopDown3D(ring: List<Vec3>): List<Vec3> {
        val poly2d = ring.map { Vec2(it.x, it.z) }
        return if (EarcutTriangulator.signedArea(poly2d) < 0f) ring.reversed() else ring
    }

    private fun alignSeamMinimumTwist(prev: List<Vec3>, cur: List<Vec3>): List<Vec3> {
        val n = cur.size
        var bestCandidate = cur
        var bestDist = Float.POSITIVE_INFINITY
        for (dir in listOf(cur, cur.reversed())) {
            for (shift in 0 until n) {
                var sum = 0f
                for (i in 0 until n) {
                    val d = prev[i] - dir[(i + shift) % n]
                    sum += d.lengthSquared()
                }
                if (sum < bestDist) {
                    bestDist = sum
                    bestCandidate = (0 until n).map { dir[(it + shift) % n] }
                }
            }
        }
        return bestCandidate
    }

    private fun rotateAroundAxis(v: Vec3, axis: Vec3, cosA: Float, sinA: Float): Vec3 =
        v * cosA + axis.cross(v) * sinA + axis * (axis.dot(v) * (1f - cosA))

    private fun ensureCcw2D(pts: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        var area = 0f
        for (i in pts.indices) {
            val (x1, y1) = pts[i]
            val (x2, y2) = pts[(i + 1) % pts.size]
            area += (x1 * y2 - x2 * y1)
        }
        return if (area < 0f) pts.reversed() else pts
    }

    private fun addTriIfValid(list: MutableList<CadTriangle>, v0: Vec3, v1: Vec3, v2: Vec3) {
        val cross = (v1 - v0).cross(v2 - v0)
        val len = cross.length()
        if (len > 1e-6f) {
            list.add(CadTriangle(v0, v1, v2, cross / len))
        }
    }
}
