package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CadObjectDescriptor
import com.example.data.FeatureOpKind
import com.example.data.ParametricFeatureSpec
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import java.util.Locale

enum class ModifierFocus(val code: String, val title: String) {
    SHELL("SHL", "HOLLOW SHELL"),
    MIRROR("MIR", "MIRROR SYMMETRY"),
    LINEAR("LIN", "LINEAR ARRAY"),
    CIRCULAR("CIR", "CIRCULAR RADIAL"),
    SPLIT("SPL", "PLANAR SPLIT"),
    SMOOTH("SMT", "SURFACE REFINE"),
    HULL("HUL", "CONVEX HULL"),
}

@Composable
fun ModifiersDeckContent(
    selected: CadObjectDescriptor?,
    selectedSolidCount: Int,
    onMirror: (axis: String, offsetMm: Float, keepOriginal: Boolean) -> Unit,
    onLinearPattern: (axis: String, count: Int, spacingMm: Float) -> Unit,
    onCircularPattern: (axis: String, count: Int, totalAngleDeg: Float) -> Unit,
    onHollowShell: (wallThicknessMm: Float) -> Unit,
    onPlanarSplit: (axis: String, offsetMm: Float) -> Unit,
    onSmoothRefine: (subdivisions: Int, creaseDeg: Float) -> Unit,
    onConvexHull: () -> Unit,
    onRecomputeParametric: (objId: String, spec: ParametricFeatureSpec) -> Unit,
    onToggleSuppressed: (objId: String) -> Unit,
    onUnpackOperands: (objId: String) -> Unit,
    onUpdateFeatureStep: (objId: String, featureId: String, updatedStep: ParametricFeatureSpec) -> Unit = { _, _, _ -> },
    onToggleFeatureStepSuppressed: (objId: String, featureId: String) -> Unit = { _, _ -> },
    onRemoveFeatureStep: (objId: String, featureId: String) -> Unit = { _, _ -> },
    onMoveFeatureStep: (objId: String, featureId: String, moveUp: Boolean) -> Unit = { _, _, _ -> },
    initialTab: Int = 0,
    initialModifier: ModifierFocus = ModifierFocus.SHELL,
    focusNonce: Int = 0,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    var activeTab by remember(focusNonce) { mutableIntStateOf(initialTab) }
    var activeMod by remember(focusNonce) { mutableStateOf(initialModifier) }
    val chain = remember(selected) {
        selected?.let { com.example.cad.ParametricFeatureEvaluator.flattenFeatureChain(it) }.orEmpty()
    }
    var selectedStepIndex by remember(selected?.objId, chain.size) {
        mutableIntStateOf((chain.size - 1).coerceAtLeast(0))
    }

    // Parameter states using tactile hardware steppers/presets (zero keyboard/scroll needed)
    var shellWallMm by remember { mutableStateOf(2.0f) }
    var mirrorAxis by remember { mutableStateOf("YZ") }
    var mirrorKeepOriginal by remember { mutableStateOf(true) }
    var linearAxis by remember { mutableStateOf("X") }
    var linearCount by remember { mutableIntStateOf(3) }
    var linearSpacingMm by remember { mutableStateOf(25f) }
    var circularAxis by remember { mutableStateOf("Y") }
    var circularCount by remember { mutableIntStateOf(6) }
    var circularAngleDeg by remember { mutableStateOf(360f) }
    var splitAxis by remember { mutableStateOf("Y") }
    var splitOffsetMm by remember { mutableStateOf(0f) }
    var smoothSubs by remember { mutableIntStateOf(1) }

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        // Sub-Tab Switcher
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HardwareSegmentChip(
                label = "MODIFIERS",
                selected = activeTab == 0,
                activeFill = SignalLime,
                tag = "tab_modifiers",
                onClick = { activeTab = 0 },
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = if (chain.isNotEmpty()) "FEATURE STACK (${chain.size})" else "FEATURE STACK",
                selected = activeTab == 1,
                activeFill = SignalLime,
                tag = "tab_feature_tree",
                onClick = { activeTab = 1 },
                modifier = Modifier.weight(1f),
            )
        }

        if (activeTab == 0) {
            // Segmented 7-modifier selector row
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ModifierFocus.entries.forEach { mod ->
                    HardwareSegmentChip(
                        label = mod.code,
                        selected = activeMod == mod,
                        activeFill = SignalLime,
                        onClick = { activeMod = mod },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (selected == null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Text(
                        text = "Select a 3D solid in viewport or TREE to run ${activeMod.title.lowercase()}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.inkSecondary,
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.glassCard,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(9.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = activeMod.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                            )
                            Text(
                                text = selected.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        when (activeMod) {
                            ModifierFocus.SHELL -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    listOf(1.0f, 2.0f, 3.0f, 5.0f).forEach { w ->
                                        HardwareSegmentChip(
                                            label = "${w}mm",
                                            selected = kotlin.math.abs(shellWallMm - w) < 0.1f,
                                            onClick = { shellWallMm = w },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                Button(
                                    onClick = { onHollowShell(shellWallMm) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("apply_shell_button"),
                                ) {
                                    Text("APPLY HOLLOW SHELL (${shellWallMm}mm)", fontWeight = FontWeight.Bold)
                                }
                            }

                            ModifierFocus.MIRROR -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    listOf("YZ", "XZ", "XY").forEach { ax ->
                                        HardwareSegmentChip(
                                            label = ax,
                                            selected = mirrorAxis == ax,
                                            onClick = { mirrorAxis = ax },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    HardwareSegmentChip(
                                        label = if (mirrorKeepOriginal) "KEEP ORIG" else "FLIP ONLY",
                                        selected = mirrorKeepOriginal,
                                        activeFill = SignalCoral,
                                        onClick = { mirrorKeepOriginal = !mirrorKeepOriginal },
                                        modifier = Modifier.weight(1.4f),
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                Button(
                                    onClick = { onMirror(mirrorAxis, 0f, mirrorKeepOriginal) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("apply_mirror_button"),
                                ) {
                                    Text("MIRROR ACROSS $mirrorAxis", fontWeight = FontWeight.Bold)
                                }
                            }

                            ModifierFocus.LINEAR -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    listOf("X", "Y", "Z").forEach { ax ->
                                        HardwareSegmentChip(
                                            label = ax,
                                            selected = linearAxis == ax,
                                            onClick = { linearAxis = ax },
                                            modifier = Modifier.weight(0.8f),
                                        )
                                    }
                                    HardwareSegmentChip(
                                        label = "−",
                                        selected = false,
                                        onClick = { if (linearCount > 2) linearCount-- },
                                        modifier = Modifier.weight(0.7f),
                                    )
                                    HardwareSegmentChip(
                                        label = "×$linearCount",
                                        selected = true,
                                        onClick = {},
                                        modifier = Modifier.weight(0.9f),
                                    )
                                    HardwareSegmentChip(
                                        label = "+",
                                        selected = false,
                                        onClick = { if (linearCount < 12) linearCount++ },
                                        modifier = Modifier.weight(0.7f),
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    listOf(15f, 25f, 40f, 60f).forEach { p ->
                                        HardwareSegmentChip(
                                            label = "${p.toInt()}mm",
                                            selected = kotlin.math.abs(linearSpacingMm - p) < 0.5f,
                                            onClick = { linearSpacingMm = p },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onLinearPattern(linearAxis, linearCount, linearSpacingMm) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .testTag("apply_linear_pattern_button"),
                                ) {
                                    Text("LINEAR ARRAY ×$linearCount (${linearSpacingMm.toInt()}mm)", fontWeight = FontWeight.Bold)
                                }
                            }

                            ModifierFocus.CIRCULAR -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    listOf("Y", "X", "Z").forEach { ax ->
                                        HardwareSegmentChip(
                                            label = ax,
                                            selected = circularAxis == ax,
                                            onClick = { circularAxis = ax },
                                            modifier = Modifier.weight(0.8f),
                                        )
                                    }
                                    HardwareSegmentChip(
                                        label = "−",
                                        selected = false,
                                        onClick = { if (circularCount > 2) circularCount-- },
                                        modifier = Modifier.weight(0.7f),
                                    )
                                    HardwareSegmentChip(
                                        label = "×$circularCount",
                                        selected = true,
                                        onClick = {},
                                        modifier = Modifier.weight(0.9f),
                                    )
                                    HardwareSegmentChip(
                                        label = "+",
                                        selected = false,
                                        onClick = { if (circularCount < 16) circularCount++ },
                                        modifier = Modifier.weight(0.7f),
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    listOf(90f, 180f, 270f, 360f).forEach { deg ->
                                        HardwareSegmentChip(
                                            label = "${deg.toInt()}°",
                                            selected = kotlin.math.abs(circularAngleDeg - deg) < 1f,
                                            onClick = { circularAngleDeg = deg },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onCircularPattern(circularAxis, circularCount, circularAngleDeg) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .testTag("apply_circular_pattern_button"),
                                ) {
                                    Text("RADIAL ARRAY ×$circularCount (${circularAngleDeg.toInt()}°)", fontWeight = FontWeight.Bold)
                                }
                            }

                            ModifierFocus.SPLIT -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    listOf("Y", "X", "Z").forEach { ax ->
                                        HardwareSegmentChip(
                                            label = "$ax PLANE",
                                            selected = splitAxis == ax,
                                            onClick = { splitAxis = ax },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    listOf(-10f, 0f, 10f, 20f).forEach { off ->
                                        HardwareSegmentChip(
                                            label = "${off.toInt()}mm",
                                            selected = kotlin.math.abs(splitOffsetMm - off) < 0.5f,
                                            onClick = { splitOffsetMm = off },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onPlanarSplit(splitAxis, splitOffsetMm) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .testTag("apply_split_button"),
                                ) {
                                    Text("SPLIT INTO 2 HALVES", fontWeight = FontWeight.Bold)
                                }
                            }

                            ModifierFocus.SMOOTH -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    HardwareSegmentChip(
                                        label = "SUBDIV ×1",
                                        selected = smoothSubs == 1,
                                        onClick = { smoothSubs = 1 },
                                        modifier = Modifier.weight(1f),
                                    )
                                    HardwareSegmentChip(
                                        label = "SUBDIV ×2",
                                        selected = smoothSubs == 2,
                                        onClick = { smoothSubs = 2 },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                Button(
                                    onClick = { onSmoothRefine(smoothSubs, 45f) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("apply_smooth_button"),
                                ) {
                                    Text("REFINE MESH (×$smoothSubs)", fontWeight = FontWeight.Bold)
                                }
                            }

                            ModifierFocus.HULL -> {
                                Text(
                                    text = if (selectedSolidCount >= 2) {
                                        "Enclose $selectedSolidCount selected solids in a watertight 3D convex hull."
                                    } else {
                                        "Compute watertight 3D convex hull from selected solid vertices."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.inkSecondary,
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                Button(
                                    onClick = onConvexHull,
                                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("apply_hull_button"),
                                ) {
                                    Text(
                                        if (selectedSolidCount >= 2) "WRAP $selectedSolidCount SOLIDS IN HULL" else "GENERATE CONVEX HULL",
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Multi-step Feature Stack Tab (zero-scroll paginated editor)
            if (selected == null || chain.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Text(
                        text = "No parametric history on selected item. Apply a Boolean, Shell, Mirror, Pattern, Split, Smooth, or Hull first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.inkSecondary,
                    )
                }
            } else {
                val safeIdx = selectedStepIndex.coerceIn(0, chain.lastIndex)
                val step = chain[safeIdx]
                val spec = step.spec
                val isTopStep = safeIdx == chain.lastIndex
                val canMoveUp = safeIdx < chain.lastIndex && step.isSingleOperand && chain[safeIdx + 1].isSingleOperand
                val canMoveDown = safeIdx > 0 && step.isSingleOperand && chain[safeIdx - 1].isSingleOperand

                var editParamA by remember(spec.featureId, spec.paramA) { mutableStateOf(spec.paramA) }
                var editCount by remember(spec.featureId, spec.count) { mutableIntStateOf(spec.count) }
                var editAxis by remember(spec.featureId, spec.axis) { mutableStateOf(spec.axis) }
                var editOpName by remember(spec.featureId, spec.operationName) { mutableStateOf(spec.operationName) }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.glassCard,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(8.dp),
                    ) {
                        HardwarePagerBar(
                            pageIndex = safeIdx,
                            pageCount = chain.size,
                            summary = "STEP ${safeIdx + 1}: ${spec.opKind.label.uppercase()}${if (spec.suppressed) " [OFF]" else ""}",
                            onPrev = { if (safeIdx > 0) selectedStepIndex = safeIdx - 1 },
                            onNext = { if (safeIdx < chain.lastIndex) selectedStepIndex = safeIdx + 1 },
                            modifier = Modifier.testTag("feature_stack_pager"),
                        )

                        if (spec.opKind == FeatureOpKind.BOOLEAN) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                listOf("UNION" to "UNION", "DIFFERENCE" to "SUB", "INTERSECT" to "INT").forEach { (opId, label) ->
                                    HardwareSegmentChip(
                                        label = label,
                                        selected = editOpName.ifBlank { "DIFFERENCE" } == opId,
                                        onClick = { editOpName = opId },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        } else if (spec.opKind == FeatureOpKind.MIRROR ||
                            spec.opKind == FeatureOpKind.PATTERN_LINEAR ||
                            spec.opKind == FeatureOpKind.PATTERN_CIRCULAR ||
                            spec.opKind == FeatureOpKind.PLANAR_SPLIT
                        ) {
                            val axes = if (spec.opKind == FeatureOpKind.MIRROR) listOf("YZ", "XZ", "XY") else listOf("X", "Y", "Z")
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                axes.forEach { ax ->
                                    HardwareSegmentChip(
                                        label = ax,
                                        selected = editAxis == ax,
                                        onClick = { editAxis = ax },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (spec.opKind == FeatureOpKind.PATTERN_LINEAR || spec.opKind == FeatureOpKind.PATTERN_CIRCULAR) {
                                    HardwareSegmentChip(label = "−", selected = false, onClick = { if (editCount > 2) editCount-- }, modifier = Modifier.weight(0.75f))
                                    HardwareSegmentChip(label = "×$editCount", selected = true, onClick = {}, modifier = Modifier.weight(0.85f))
                                    HardwareSegmentChip(label = "+", selected = false, onClick = { if (editCount < 16) editCount++ }, modifier = Modifier.weight(0.75f))
                                }
                            }
                        } else if (spec.opKind == FeatureOpKind.SMOOTH_REFINE) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                listOf(1, 2).forEach { sub ->
                                    HardwareSegmentChip(
                                        label = "SUBDIV ×$sub",
                                        selected = editCount.coerceIn(1, 2) == sub,
                                        onClick = { editCount = sub },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        if (spec.opKind == FeatureOpKind.SHELL ||
                            spec.opKind == FeatureOpKind.PATTERN_LINEAR ||
                            spec.opKind == FeatureOpKind.PATTERN_CIRCULAR ||
                            spec.opKind == FeatureOpKind.PLANAR_SPLIT
                        ) {
                            val stepDelta = when (spec.opKind) {
                                FeatureOpKind.SHELL -> 0.5f
                                FeatureOpKind.PATTERN_CIRCULAR -> 30f
                                else -> 5f
                            }
                            val minVal = if (spec.opKind == FeatureOpKind.PLANAR_SPLIT) -80f else 0.5f
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                HardwareSegmentChip(
                                    label = "−",
                                    selected = false,
                                    onClick = { editParamA = (editParamA - stepDelta).coerceAtLeast(minVal) },
                                    modifier = Modifier.weight(0.8f),
                                )
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = palette.glassWell,
                                    border = BorderStroke(1.dp, palette.hairline),
                                    modifier = Modifier.weight(1.6f),
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 6.dp)) {
                                        Text(
                                            text = if (spec.opKind == FeatureOpKind.PATTERN_CIRCULAR) {
                                                String.format(Locale.US, "%.0f°", editParamA)
                                            } else {
                                                String.format(Locale.US, "%.1f mm", editParamA)
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.inkPrimary,
                                        )
                                    }
                                }
                                HardwareSegmentChip(
                                    label = "+",
                                    selected = false,
                                    onClick = { editParamA = (editParamA + stepDelta).coerceAtMost(360f) },
                                    modifier = Modifier.weight(0.8f),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        // Reorder + Delete + Suppress + Recompute/Unpack Controls
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            HardwareSegmentChip(
                                label = "▲",
                                selected = false,
                                enabled = canMoveUp,
                                tag = "feature_move_up_button",
                                onClick = {
                                    onMoveFeatureStep(selected.objId, spec.featureId, true)
                                    selectedStepIndex = (safeIdx + 1).coerceAtMost(chain.lastIndex)
                                },
                                modifier = Modifier.weight(0.6f),
                            )
                            HardwareSegmentChip(
                                label = "▼",
                                selected = false,
                                enabled = canMoveDown,
                                tag = "feature_move_down_button",
                                onClick = {
                                    onMoveFeatureStep(selected.objId, spec.featureId, false)
                                    selectedStepIndex = (safeIdx - 1).coerceAtLeast(0)
                                },
                                modifier = Modifier.weight(0.6f),
                            )
                            HardwareSegmentChip(
                                label = if (spec.suppressed) "ENABLE" else "SUPP",
                                selected = spec.suppressed,
                                activeFill = SignalCoral,
                                tag = "feature_suppress_button",
                                onClick = {
                                    if (isTopStep) {
                                        onToggleSuppressed(selected.objId)
                                    } else {
                                        onToggleFeatureStepSuppressed(selected.objId, spec.featureId)
                                    }
                                },
                                modifier = Modifier.weight(0.95f),
                            )
                            HardwareSegmentChip(
                                label = "DEL",
                                selected = false,
                                tag = "feature_delete_step_button",
                                onClick = {
                                    onRemoveFeatureStep(selected.objId, spec.featureId)
                                    selectedStepIndex = (safeIdx - 1).coerceAtLeast(0)
                                },
                                modifier = Modifier.weight(0.75f),
                            )
                            if (isTopStep) {
                                HardwareSegmentChip(
                                    label = "UNPK",
                                    selected = false,
                                    tag = "feature_unpack_button",
                                    onClick = { onUnpackOperands(selected.objId) },
                                    modifier = Modifier.weight(0.85f),
                                )
                            }
                            HardwareSegmentChip(
                                label = "APPLY",
                                selected = true,
                                activeFill = SignalLime,
                                tag = "feature_recompute_button",
                                onClick = {
                                    val updated = spec.copy(
                                        paramA = editParamA,
                                        count = editCount,
                                        axis = editAxis,
                                        operationName = editOpName,
                                    )
                                    if (isTopStep && chain.size == 1) {
                                        onRecomputeParametric(selected.objId, updated)
                                    } else {
                                        onUpdateFeatureStep(selected.objId, spec.featureId, updated)
                                    }
                                },
                                modifier = Modifier.weight(1.05f),
                            )
                        }
                    }
                }
            }
        }
    }
}
