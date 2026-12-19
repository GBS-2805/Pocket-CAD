package com.example.cad

import com.example.data.CadObjectDescriptor

enum class TimelineRegenStatus(val badge: String) {
    REGENERATED("REGEN"),
    CLEAN("OK"),
    WARNING("WARN"),
    FAILED("OPEN"),
}

data class ParametricTimelineEntry(
    val id: String,
    val stepNumber: Int,
    val label: String,
    val detail: String,
    val timestampMs: Long,
    val regenStatus: TimelineRegenStatus,
    val rebuiltSolidCount: Int,
    val snapshotObjects: List<CadObjectDescriptor>,
    val snapshotSelectedIds: List<String>,
)

/**
 * Pure-Kotlin bounded parametric timeline tracker synced with Undo/Redo.
 */
object ParametricTimeline {
    const val MAX_ENTRIES = 40

    fun append(
        entries: List<ParametricTimelineEntry>,
        cursor: Int,
        label: String,
        detail: String,
        regenStatus: TimelineRegenStatus,
        rebuiltSolidCount: Int,
        snapshotObjects: List<CadObjectDescriptor>,
        snapshotSelectedIds: List<String>,
        timestampMs: Long = System.currentTimeMillis(),
    ): Pair<List<ParametricTimelineEntry>, Int> {
        val base = if (cursor in entries.indices) entries.subList(0, cursor + 1).toMutableList() else mutableListOf()
        val nextStep = (base.lastOrNull()?.stepNumber ?: 0) + 1
        base.add(
            ParametricTimelineEntry(
                id = "tl_${nextStep}_${timestampMs}",
                stepNumber = nextStep,
                label = label.take(38).ifBlank { "Edit" },
                detail = detail.take(48),
                timestampMs = timestampMs,
                regenStatus = regenStatus,
                rebuiltSolidCount = rebuiltSolidCount,
                snapshotObjects = snapshotObjects,
                snapshotSelectedIds = snapshotSelectedIds,
            ),
        )
        while (base.size > MAX_ENTRIES) {
            base.removeAt(0)
        }
        return base to base.lastIndex
    }

    fun statusFrom(
        rebuiltSolidCount: Int,
        report: ManufacturabilityReport?,
    ): TimelineRegenStatus = when {
        report?.severity == ManufacturabilitySeverity.CRITICAL -> TimelineRegenStatus.FAILED
        report?.severity == ManufacturabilitySeverity.WARN -> TimelineRegenStatus.WARNING
        rebuiltSolidCount > 0 -> TimelineRegenStatus.REGENERATED
        else -> TimelineRegenStatus.CLEAN
    }
}
