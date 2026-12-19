package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cad.NurbsEngine
import com.example.cad.NurbsPreset
import com.example.cad.NurbsSurfaceSpec
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import java.util.Locale
import kotlin.math.abs

/**
 * Zero-scroll interactive NURBS rational B-spline surface sculptor panel.
 * Supports switching presets (Wave / Dome / Saddle / Wing), polynomial degree (1/2/3),
 * rational interior weight (0.25x..6.0x), crown lift, shell thickness, resolution,
 * and toggling the live control-cage wireframe overlay.
 */
@Composable
fun NurbsInspectorPanel(
    selected: CadObjectDescriptor?,
    onSpawnPreset: (NurbsPreset) -> Unit,
    onConvertSketchToNurbs: () -> Unit,
    onUpdateNurbs: (liveInteractive: Boolean, (NurbsSurfaceSpec) -> NurbsSurfaceSpec) -> Unit,
    onBeginSliderEdit: () -> Unit,
    onCommitSliderEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val isNurbs = selected?.kind == CadKind.NURBS_SURFACE
    val isSketch = selected?.kind?.isSketchKind == true

    if (!isNurbs || selected == null) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = modifier.fillMaxSize(),
        ) {
            Text(
                text = "Rational NURBS Surface (Cox–de Boor · weighted control net)",
                style = MaterialTheme.typography.labelSmall,
                color = palette.inkSecondary,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                NurbsPreset.entries.forEach { preset ->
                    HardwareSegmentChip(
                        label = preset.label.uppercase(),
                        selected = preset == NurbsPreset.WAVE,
                        tag = "nurbs_spawn_${preset.name.lowercase()}",
                        onClick = { onSpawnPreset(preset) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (isSketch) {
                Button(
                    onClick = onConvertSketchToNurbs,
                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .testTag("nurbs_convert_sketch_button"),
                ) {
                    Text("CONVERT SKETCH TO NURBS", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    val spec = remember(selected.objId, selected.surfacingData) {
        NurbsEngine.unpackSpec(selected.surfacingData) ?: NurbsSurfaceSpec()
    }
    var weightUndoCaptured by remember(selected.objId) { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        // Row 1: Preset switcher + Degree + Net toggle
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            NurbsPreset.entries.forEach { preset ->
                HardwareSegmentChip(
                    label = preset.label.uppercase(),
                    selected = spec.preset == preset,
                    tag = "nurbs_preset_${preset.name.lowercase()}",
                    onClick = { onUpdateNurbs(false) { it.copy(preset = preset) } },
                    modifier = Modifier.weight(1f),
                )
            }
            HardwareSegmentChip(
                label = "D${spec.degreeU}",
                selected = spec.degreeU == 3,
                tag = "nurbs_degree_cycle",
                onClick = {
                    val nextDeg = if (spec.degreeU >= 3) 1 else spec.degreeU + 1
                    onUpdateNurbs(false) { it.copy(degreeU = nextDeg, degreeV = nextDeg) }
                },
                modifier = Modifier.weight(0.65f),
            )
            HardwareSegmentChip(
                label = if (spec.showControlNet) "CAGE*" else "CAGE",
                selected = spec.showControlNet,
                activeFill = SignalCoral,
                tag = "nurbs_cage_toggle",
                onClick = { onUpdateNurbs(false) { it.copy(showControlNet = !it.showControlNet) } },
                modifier = Modifier.weight(0.95f),
            )
        }

        // Row 2: Rational interior weight slider (0.25x .. 6.0x)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "WT",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = palette.inkSecondary,
            )
            Slider(
                value = spec.centerWeight.coerceIn(0.25f, 6.0f),
                onValueChange = { w ->
                    if (!weightUndoCaptured) {
                        onBeginSliderEdit()
                        weightUndoCaptured = true
                    }
                    onUpdateNurbs(true) { it.copy(centerWeight = w) }
                },
                onValueChangeFinished = {
                    weightUndoCaptured = false
                    onCommitSliderEdit()
                },
                valueRange = 0.25f..6.0f,
                colors = SliderDefaults.colors(
                    thumbColor = SignalLime,
                    activeTrackColor = SignalLime,
                    inactiveTrackColor = palette.glassWell,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .testTag("nurbs_weight_slider"),
            )
            Text(
                text = String.format(Locale.US, "%.2fx", spec.centerWeight),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = palette.inkPrimary,
            )
        }

        // Row 3: Shell thickness + Crown height presets
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            listOf(0f to "THIN", 2f to "2mm", 4f to "4mm").forEach { (thk, lbl) ->
                HardwareSegmentChip(
                    label = lbl,
                    selected = abs(spec.thicknessMm - thk) < 0.2f,
                    tag = "nurbs_thick_${lbl.lowercase()}",
                    onClick = { onUpdateNurbs(false) { it.copy(thicknessMm = thk) } },
                    modifier = Modifier.weight(1f),
                )
            }
            listOf(12 to "LO", 20 to "MED", 30 to "HI").forEach { (res, lbl) ->
                HardwareSegmentChip(
                    label = lbl,
                    selected = abs(spec.resolution - res) <= 3,
                    tag = "nurbs_res_${lbl.lowercase()}",
                    onClick = { onUpdateNurbs(false) { it.copy(resolution = res) } },
                    modifier = Modifier.weight(0.85f),
                )
            }
        }
    }
}
