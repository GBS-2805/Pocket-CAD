package com.example.cad

import com.example.data.SketchPlane
import com.example.data.SketchPlaneFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * World-anchored infinite drafting grid bounds for a camera and plane frame.
 *
 * All indices are global integer multiples of [minorStepUnits] in the plane's local
 * `(u, v)` coordinate system so grid lines remain locked to world space while panning
 * arbitrarily far across the canvas.
 */
data class InfiniteGridSpec(
    val minorStepUnits: Float,
    val majorStepUnits: Float,
    val majorSubdivisions: Int,
    val centerU: Float,
    val centerV: Float,
    val halfExtentUnits: Float,
    val minUIdx: Int,
    val maxUIdx: Int,
    val minVIdx: Int,
    val maxVIdx: Int,
    val originInBounds: Boolean,
    val fadeStartUnits: Float,
) {
    /**
     * Smooth radial falloff in `[0f, 1f]` so infinite grid edges dissolve cleanly
     * into the viewport horizon instead of popping at a hard rectangle border.
     */
    fun fadeAlpha(coordU: Float, coordV: Float): Float {
        val dist = hypot(coordU - centerU, coordV - centerV)
        if (dist <= fadeStartUnits) return 1f
        if (dist >= halfExtentUnits) return 0f
        val span = max(1e-4f, halfExtentUnits - fadeStartUnits)
        val t = ((dist - fadeStartUnits) / span).coerceIn(0f, 1f)
        // Smoothstep-inspired falloff for a subtle studio horizon fade
        return (1f - t * t * (3f - 2f * t)).coerceIn(0f, 1f)
    }

    /**
     * Per-axis line alpha fade based on perpendicular distance from the grid center.
     */
    fun lineFadeAlpha(coord: Float, isUAxis: Boolean): Float {
        val center = if (isUAxis) centerU else centerV
        val dist = abs(coord - center)
        if (dist <= fadeStartUnits) return 1f
        if (dist >= halfExtentUnits) return 0f
        val span = max(1e-4f, halfExtentUnits - fadeStartUnits)
        val t = ((dist - fadeStartUnits) / span).coerceIn(0f, 1f)
        return (1f - t * t).coerceIn(0f, 1f)
    }
}

object InfiniteGridMath {
    /** Standard snap-to-grid increments (mm) exposed in phone-first sketch controls. */
    val SNAP_PRESETS_MM: List<Float> = listOf(1f, 2.5f, 5f, 10f)

    private const val MAX_HALF_LINES_PER_AXIS = 28

    /**
     * Computes world-anchored infinite grid lines covering the visible viewport around
     * [camera.target] projected onto [frame].
     *
     * @param explicitSnapMm When non-null (e.g., 2D sketch plane with grid snap enabled),
     * the base minor cell size starts at `explicitSnapMm / 10f` scene units and scales by
     * decade/2-5-10 steps only when zoomed far out so lines never collapse into moiré.
     */
    fun computeBounds(
        camera: CadCamera,
        viewW: Float,
        viewH: Float,
        frame: SketchPlaneFrame = SketchPlaneFrame.fromSketchPlane(SketchPlane.XZ),
        explicitSnapMm: Float? = null,
    ): InfiniteGridSpec {
        val aspect = if (viewH > 1f) (viewW / viewH).coerceIn(0.45f, 3.2f) else 1f
        val visibleHalfH = if (camera.orthographic) {
            max(0.8f, camera.distance * 0.42f)
        } else {
            val halfTan = tan((camera.fovDeg * 0.5f) * (PI.toFloat() / 180f))
            max(1.2f, camera.distance * halfTan * 2.15f)
        }
        val rawHalfExtent = visibleHalfH * max(1f, aspect) * if (camera.orthographic) 1.35f else 1.55f
        val clampedTargetExtent = rawHalfExtent.coerceIn(2.5f, 320f)

        val majorSubdivisions = if (explicitSnapMm != null && abs(explicitSnapMm - 2.5f) < 0.05f) 4 else 5
        val minorStep = if (explicitSnapMm != null && explicitSnapMm > 0f) {
            adaptiveSnapStepUnits(baseMm = explicitSnapMm, halfExtentUnits = clampedTargetExtent)
        } else {
            adaptiveFloorStepUnits(cameraDistance = camera.distance, halfExtentUnits = clampedTargetExtent)
        }
        val majorStep = minorStep * majorSubdivisions

        // Project camera target onto the plane so panning keeps the infinite grid centered under the camera
        val targetUv = frame.toPlane2D(camera.target)
        val snappedCenterU = floor((targetUv.u / majorStep) + 0.5f) * majorStep
        val snappedCenterV = floor((targetUv.v / majorStep) + 0.5f) * majorStep

        val halfLines = (clampedTargetExtent / minorStep)
            .toInt()
            .coerceIn(6, MAX_HALF_LINES_PER_AXIS)
        val finalHalfExtent = halfLines * minorStep

        val centerUIdx = (snappedCenterU / minorStep).roundToInt()
        val centerVIdx = (snappedCenterV / minorStep).roundToInt()

        val minUIdx = centerUIdx - halfLines
        val maxUIdx = centerUIdx + halfLines
        val minVIdx = centerVIdx - halfLines
        val maxVIdx = centerVIdx + halfLines

        val originVisible = 0 in minUIdx..maxUIdx && 0 in minVIdx..maxVIdx
        val fadeStart = finalHalfExtent * if (camera.orthographic) 0.62f else 0.36f

        return InfiniteGridSpec(
            minorStepUnits = minorStep,
            majorStepUnits = majorStep,
            majorSubdivisions = majorSubdivisions,
            centerU = snappedCenterU,
            centerV = snappedCenterV,
            halfExtentUnits = finalHalfExtent,
            minUIdx = minUIdx,
            maxUIdx = maxUIdx,
            minVIdx = minVIdx,
            maxVIdx = maxVIdx,
            originInBounds = originVisible,
            fadeStartUnits = fadeStart,
        )
    }

    private fun adaptiveFloorStepUnits(cameraDistance: Float, halfExtentUnits: Float): Float {
        // Choose a clean 1-2-5 decade spacing relative to camera distance so cell density stays airy
        val desired = max(0.2f, cameraDistance * 0.11f)
        val step = niceNumber125(desired)
        val minAllowed = halfExtentUnits / MAX_HALF_LINES_PER_AXIS.toFloat()
        return if (step < minAllowed) niceNumber125(minAllowed * 1.05f) else step
    }

    private fun adaptiveSnapStepUnits(baseMm: Float, halfExtentUnits: Float): Float {
        var step = (baseMm / 10f).coerceAtLeast(0.05f)
        val minStepForBudget = halfExtentUnits / MAX_HALF_LINES_PER_AXIS.toFloat()
        var factorIdx = 0
        val multipliers = floatArrayOf(2f, 2.5f, 2f) // 1 -> 2 -> 5 -> 10 ...
        var guard = 0
        while (step < minStepForBudget && guard < 12) {
            step *= multipliers[factorIdx % multipliers.size]
            factorIdx++
            guard++
        }
        return step
    }

    private fun niceNumber125(value: Float): Float {
        if (value <= 0f) return 0.5f
        val exp = floor(kotlin.math.log10(value.toDouble())).toInt()
        val base = 10.0.pow(exp.toDouble()).toFloat()
        val frac = value / base
        val niceFrac = when {
            frac <= 1.25f -> 1f
            frac <= 2.6f -> 2f
            frac <= 6.2f -> 5f
            else -> 10f
        }
        return (niceFrac * base).coerceAtLeast(0.1f)
    }

    /** Formats a millimeter snap increment concisely (e.g. `2.5mm`, `10mm`, or `Free`). */
    fun formatSnapLabel(gridSnap: Boolean, moveSnapMm: Float): String {
        if (!gridSnap) return "Free"
        return if (abs(moveSnapMm - moveSnapMm.roundToInt().toFloat()) < 0.01f) {
            "${moveSnapMm.roundToInt()}mm"
        } else {
            "${moveSnapMm}mm"
        }
    }

    /**
     * Cycles through snap-to-grid states with a single thumb tap:
     * `1mm -> 2.5mm -> 5mm -> 10mm -> Free -> 1mm`.
     */
    fun nextSnapPreset(gridSnap: Boolean, currentMm: Float): Pair<Boolean, Float> {
        if (!gridSnap) return true to SNAP_PRESETS_MM.first()
        val idx = SNAP_PRESETS_MM.indexOfFirst { abs(it - currentMm) < 0.05f }
        return when {
            idx < 0 -> true to SNAP_PRESETS_MM.first()
            idx < SNAP_PRESETS_MM.lastIndex -> true to SNAP_PRESETS_MM[idx + 1]
            else -> false to currentMm
        }
    }

    /** True when the camera is facing perpendicular to [frame.normal] in orthographic mode. */
    fun isCameraAlignedOrthoToFrame(camera: CadCamera, frame: SketchPlaneFrame): Boolean {
        if (!camera.orthographic) return false
        val (_, _, forward) = camera.basis()
        return abs(forward.dot(frame.normal)) > 0.96f
    }

    /** Nearest canonical [CameraPreset] aligned with the active [SketchPlane]. */
    fun orthoPresetForPlane(plane: SketchPlane): CameraPreset = when (plane) {
        SketchPlane.XZ -> CameraPreset.TOP
        SketchPlane.XY -> CameraPreset.FRONT
        SketchPlane.YZ -> CameraPreset.RIGHT
    }

    /** Clamps a finite float cleanly for badge display. */
    fun clampFade(alpha: Float): Float = min(1f, max(0f, alpha))
}
