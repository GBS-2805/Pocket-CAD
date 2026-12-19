package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cad.CadMesh
import com.example.cad.LiveDimensionKind
import com.example.cad.LiveDimensionPill
import com.example.cad.NurbsEngine
import com.example.cad.NurbsSurfaceSpec
import com.example.cad.ParametricSketchLinkEngine
import com.example.cad.SketchProEngine
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.data.SketchConstraintKind
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.SignalLime
import java.util.Locale

/**
 * Dedicated zero-scroll frosted bottom-sheet style Constraint Inspector for:
 * - Live sketch-to-solid parametric dimensions (Length mm, Radius/Diameter mm, Angle °)
 * - Quick geometric constraint triggers (H, V, ∥, ⊥, ◎, =)
 * - Real-time NURBS surface update hooks (Crown Lift, Center Weight, Thickness, Degree U/V)
 */
@Composable
fun ParametricConstraintInspectorSheet(
    primaryObject: CadObjectDescriptor?,
    allObjects: List<CadObjectDescriptor>,
    meshes: Map<String, CadMesh>,
    onDismiss: () -> Unit,
    onApplyDimension: (sketchId: String, edgeIndex: Int, value: Float, kind: LiveDimensionKind, lockConstraint: Boolean) -> Unit,
    onTapEditDimension: (LiveDimensionPill) -> Unit,
    onApplyConstraintKind: (SketchConstraintKind) -> Unit,
    onAutoConstrainHV: () -> Unit,
    onUpdateNurbs: (nurbsId: String, liveInteractive: Boolean, transform: (NurbsSurfaceSpec) -> NurbsSurfaceSpec) -> Unit,
    onConvertToNurbs: () -> Unit,
    onRebuildAllLinks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current

    // Resolve driving sketch & linked NURBS target regardless of which one is selected
    val drivingSketch: CadObjectDescriptor? = remember(primaryObject, allObjects) {
        when {
            primaryObject == null -> null
            primaryObject.kind.isSketchKind && primaryObject.kind != CadKind.SKETCH_TEXT -> primaryObject
            else -> ParametricSketchLinkEngine.sourceSketchIdsOf(primaryObject)
                .firstNotNullOfOrNull { srcId -> allObjects.firstOrNull { it.objId == srcId } }
        }
    }
    val linkedSolids = remember(drivingSketch, allObjects) {
        drivingSketch?.let { ParametricSketchLinkEngine.linkedSolidsForSketch(it.objId, allObjects) }.orEmpty()
    }
    val targetNurbs: CadObjectDescriptor? = remember(primaryObject, linkedSolids) {
        when {
            primaryObject?.kind == CadKind.NURBS_SURFACE -> primaryObject
            else -> linkedSolids.firstOrNull { it.kind == CadKind.NURBS_SURFACE }
        }
    }
    val nurbsSpec = remember(targetNurbs) {
        targetNurbs?.let { NurbsEngine.unpackSpec(it.surfacingData) }
    }

    val allPills = remember(drivingSketch, meshes) {
        drivingSketch?.let { sk ->
            SketchProEngine.buildLiveDimensionPills(
                obj = sk,
                mesh = meshes[sk.objId],
                maxPills = 12,
            )
        }.orEmpty()
    }
    val appliedConstraintCount = drivingSketch?.sketchConstraints?.size ?: 0
    val isFullyDefined = drivingSketch != null && allPills.isNotEmpty() && appliedConstraintCount >= allPills.size
    val constraintStatusLabel = when {
        isFullyDefined -> "DEFINED"
        appliedConstraintCount > 0 -> "UNDER"
        else -> "FREE"
    }

    var page by remember(drivingSketch?.objId, allPills.size) { mutableIntStateOf(0) }
    val pageSize = 2
    val totalPages = ((allPills.size + pageSize - 1) / pageSize).coerceAtLeast(1)
    val clampedPage = page.coerceIn(0, totalPages - 1)
    val pagePills = allPills.drop(clampedPage * pageSize).take(pageSize)

    FrostedIslandSurface(
        cornerRadius = 24.dp,
        elevated = true,
        modifier = modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .testTag("constraint_inspector_sheet"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            // Drag handle bar
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
            ) {
                Surface(color = palette.inkMuted.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth().size(4.dp)) {}
            }

            // Header row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = "CONSTRAINT INSPECTOR",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary,
                        )
                        val subtitle = when {
                            drivingSketch != null -> drivingSketch.name
                            primaryObject != null -> primaryObject.name
                            else -> "No sketch or linked solid selected"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Linked status badge
                if (drivingSketch != null && linkedSolids.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF38BDF8).copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.6f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(12.dp))
                            Text(
                                text = "${linkedSolids.size} Solid${if (linkedSolids.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                            )
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("constraint_sheet_close"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close constraint inspector",
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Status summary + quick sync
            if (drivingSketch != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val badgeColor = when {
                        isFullyDefined -> SignalLime
                        appliedConstraintCount > 0 -> PrecisionAmber
                        else -> palette.inkMuted
                    }
                    Surface(
                        shape = CircleShape,
                        color = badgeColor.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f)),
                    ) {
                        Text(
                            text = "$constraintStatusLabel · $appliedConstraintCount locked",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = palette.glassWell,
                        border = BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onRebuildAllLinks)
                            .testTag("constraint_sheet_sync_links"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = "Sync linked solids", tint = palette.inkPrimary, modifier = Modifier.size(12.dp))
                            Text(
                                text = "Sync",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                            )
                        }
                    }
                }
            }

            // Live Parametric Dimensions (Length, Radius/Diameter, Angle)
            if (drivingSketch != null && pagePills.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (pill in pagePills) {
                        ConstraintDimensionRow(
                            pill = pill,
                            onStep = { delta ->
                                val nextVal = (pill.value + delta).coerceAtLeast(
                                    if (pill.kind == LiveDimensionKind.ANGLE_DEG) 5f else 0.5f,
                                )
                                onApplyDimension(drivingSketch.objId, pill.edgeIndex, nextVal, pill.kind, true)
                            },
                            onTapValue = { onTapEditDimension(pill) },
                        )
                    }
                    if (totalPages > 1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = palette.glassWell,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable(enabled = clampedPage > 0) { page = (clampedPage - 1).coerceAtLeast(0) }
                                    .testTag("constraint_dim_prev"),
                            ) {
                                Text(
                                    text = "Prev",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = if (clampedPage > 0) palette.inkPrimary else palette.inkMuted,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = "Dims ${clampedPage + 1}/$totalPages",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = palette.inkSecondary,
                            )
                            Surface(
                                shape = CircleShape,
                                color = palette.glassWell,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable(enabled = clampedPage < totalPages - 1) { page = (clampedPage + 1).coerceAtMost(totalPages - 1) }
                                    .testTag("constraint_dim_next"),
                            ) {
                                Text(
                                    text = "Next",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = if (clampedPage < totalPages - 1) palette.inkPrimary else palette.inkMuted,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            } else if (drivingSketch == null && targetNurbs == null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.glassWell,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Select a 2D sketch, linked solid, or NURBS surface to edit live parametric dimensions.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    )
                }
            }

            // Quick Geometric Constraint Triggers
            if (drivingSketch != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    QuickConstraintChip("H/V", "Auto H/V", "constraint_auto_hv_chip", onAutoConstrainHV, Modifier.weight(1f))
                    QuickConstraintChip("∥", "Parallel", "constraint_parallel_chip", { onApplyConstraintKind(SketchConstraintKind.PARALLEL) }, Modifier.weight(1f))
                    QuickConstraintChip("⊥", "Perpendicular", "constraint_perp_chip", { onApplyConstraintKind(SketchConstraintKind.PERPENDICULAR) }, Modifier.weight(1f))
                    QuickConstraintChip("◎", "Concentric", "constraint_concentric_chip", { onApplyConstraintKind(SketchConstraintKind.CONCENTRIC) }, Modifier.weight(1f))
                    QuickConstraintChip("=", "Equal", "constraint_equal_chip", { onApplyConstraintKind(SketchConstraintKind.EQUAL_LENGTH) }, Modifier.weight(1f))
                }
            }

            // Real-Time NURBS Update Hooks
            if (targetNurbs != null && nurbsSpec != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.glassWell,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("constraint_nurbs_hooks"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "NURBS LIVE HOOK · ${targetNurbs.name}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "U${nurbsSpec.degreeU}/V${nurbsSpec.degreeV}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = palette.accentPeriwinkle,
                            )
                        }
                        // Side-by-side Crown Lift & Center Weight sliders for compact phone fit
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            NurbsHookSlider(
                                label = "Crown",
                                valueText = String.format(Locale.US, "%.1fmm", nurbsSpec.crownLiftMm),
                                value = nurbsSpec.crownLiftMm,
                                range = 0f..40f,
                                tag = "nurbs_crown_slider",
                                onChange = { v ->
                                    onUpdateNurbs(targetNurbs.objId, true) { it.copy(crownLiftMm = v) }
                                },
                                onFinish = {
                                    onUpdateNurbs(targetNurbs.objId, false) { it }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            NurbsHookSlider(
                                label = "Weight",
                                valueText = String.format(Locale.US, "%.2f", nurbsSpec.centerWeight),
                                value = nurbsSpec.centerWeight,
                                range = 0.25f..3.5f,
                                tag = "nurbs_weight_slider",
                                onChange = { v ->
                                    onUpdateNurbs(targetNurbs.objId, true) { it.copy(centerWeight = v) }
                                },
                                onFinish = {
                                    onUpdateNurbs(targetNurbs.objId, false) { it }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // Thickness stepper row
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Wall ${String.format(Locale.US, "%.1f", nurbsSpec.thicknessMm)} mm",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = palette.inkPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                SmallStepButton(
                                    label = "−",
                                    contentDesc = "Decrease NURBS thickness",
                                    tag = "nurbs_thick_dec",
                                    onClick = {
                                        onUpdateNurbs(targetNurbs.objId, false) {
                                            it.copy(thicknessMm = (it.thicknessMm - 0.5f).coerceAtLeast(0.5f))
                                        }
                                    },
                                )
                                SmallStepButton(
                                    label = "+",
                                    contentDesc = "Increase NURBS thickness",
                                    tag = "nurbs_thick_inc",
                                    onClick = {
                                        onUpdateNurbs(targetNurbs.objId, false) {
                                            it.copy(thicknessMm = (it.thicknessMm + 0.5f).coerceAtMost(20f))
                                        }
                                    },
                                )
                                SmallStepButton(
                                    label = "Deg",
                                    contentDesc = "Cycle NURBS degree",
                                    tag = "nurbs_degree_cycle",
                                    onClick = {
                                        onUpdateNurbs(targetNurbs.objId, false) {
                                            val nextDeg = if (it.degreeU >= 3) 2 else 3
                                            it.copy(degreeU = nextDeg, degreeV = nextDeg)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            } else if (drivingSketch != null && drivingSketch.sketchPoints.size >= 6) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.accentPeriwinkle.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, palette.accentPeriwinkle.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onConvertToNurbs)
                        .testTag("constraint_link_nurbs_button"),
                ) {
                    Text(
                        text = "+ Link Live NURBS Surface from Sketch",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ConstraintDimensionRow(
    pill: LiveDimensionPill,
    onStep: (Float) -> Unit,
    onTapValue: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    val kindBadge = when (pill.kind) {
        LiveDimensionKind.LENGTH_MM -> "L"
        LiveDimensionKind.RADIUS_MM -> "R"
        LiveDimensionKind.DIAMETER_MM -> "Ø"
        LiveDimensionKind.ANGLE_DEG -> "∠"
    }
    val stepDelta = when (pill.kind) {
        LiveDimensionKind.ANGLE_DEG -> 5f
        LiveDimensionKind.RADIUS_MM, LiveDimensionKind.DIAMETER_MM -> 1f
        LiveDimensionKind.LENGTH_MM -> 2.5f
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.glassWell,
        border = BorderStroke(
            width = 1.dp,
            color = if (pill.isConstrained) SignalLime.copy(alpha = 0.55f) else palette.hairline,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("constraint_dim_row_${pill.edgeIndex}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (pill.isConstrained) SignalLime.copy(alpha = 0.28f) else palette.glassCard,
                modifier = Modifier.size(26.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = kindBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (pill.kind) {
                        LiveDimensionKind.LENGTH_MM -> "Edge ${pill.edgeIndex + 1} Length"
                        LiveDimensionKind.RADIUS_MM -> "Radius"
                        LiveDimensionKind.DIAMETER_MM -> "Diameter"
                        LiveDimensionKind.ANGLE_DEG -> "Corner ${pill.edgeIndex + 1} Angle"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = palette.inkSecondary,
                    maxLines = 1,
                )
                if (pill.constraintBadges.isNotEmpty()) {
                    Text(
                        text = pill.constraintBadges.joinToString(" "),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = palette.accentPeriwinkle,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            // Tap-to-edit pill
            Surface(
                shape = CircleShape,
                color = palette.glassCard,
                border = BorderStroke(1.dp, palette.hairline),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onTapValue)
                    .testTag("constraint_dim_val_${pill.edgeIndex}"),
            ) {
                Text(
                    text = pill.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable { onStep(-stepDelta) }
                    .testTag("constraint_dim_dec_${pill.edgeIndex}"),
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease dimension", tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable { onStep(stepDelta) }
                    .testTag("constraint_dim_inc_${pill.edgeIndex}"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase dimension", tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun QuickConstraintChip(
    label: String,
    desc: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.glassWell,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = palette.inkPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun NurbsHookSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tag: String,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    Column(modifier = modifier) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = palette.inkSecondary,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.Bold,
                color = palette.inkPrimary,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onFinish,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.accentLime,
                activeTrackColor = palette.accentLime,
                inactiveTrackColor = palette.hairline,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag),
        )
    }
}

@Composable
private fun SmallStepButton(
    label: String,
    contentDesc: String,
    tag: String,
    onClick: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = palette.glassCard,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(tag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.Bold,
                color = palette.inkPrimary,
            )
        }
    }
}
