package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.cad.CadMatcapShader
import com.example.data.MatcapCategory
import com.example.data.MatcapPreset
import com.example.data.ShadingMode
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.BlueprintAmber
import com.example.ui.theme.HardwareCard
import com.example.ui.theme.HardwareField
import com.example.ui.theme.HardwareHairline
import com.example.ui.theme.HardwareOutline
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SignalLime
import kotlin.math.ceil

@Composable
fun StyleDeckContent(
    selectedPreset: MatcapPreset,
    shadingMode: ShadingMode,
    onSelectShadingMode: (ShadingMode) -> Unit,
    onSelectPreset: (MatcapPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedCategory by remember { mutableStateOf<MatcapCategory?>(null) }
    var pageIndex by remember { mutableIntStateOf(0) }

    val filteredPresets = remember(selectedCategory) {
        if (selectedCategory == null) {
            MatcapPreset.entries
        } else {
            MatcapPreset.entries.filter { it.category == selectedCategory }
        }
    }

    val perPage = 6
    val pageCount = ceil(filteredPresets.size / perPage.toFloat()).toInt().coerceAtLeast(1)
    LaunchedEffect(filteredPresets.size, pageCount) {
        if (pageIndex >= pageCount) pageIndex = (pageCount - 1).coerceAtLeast(0)
    }
    val safePage = pageIndex.coerceIn(0, pageCount - 1)
    val pagePresets = filteredPresets.drop(safePage * perPage).take(perPage)

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("matcap_gallery_dialog"),
    ) {
        // Row 1: Viewport Shading Mode equal-weight segments
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            ShadingMode.entries.forEach { mode ->
                val shortLabel = when (mode) {
                    ShadingMode.MATCAP -> "MATCAP"
                    ShadingMode.SHADED -> "SHADED"
                    ShadingMode.WIREFRAME -> "WIRE"
                    ShadingMode.XRAY -> "X-RAY"
                }
                HardwareSegmentChip(
                    label = shortLabel,
                    selected = shadingMode == mode,
                    activeFill = SignalLime,
                    tag = "shading_mode_${mode.name.lowercase()}",
                    onClick = { onSelectShadingMode(mode) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Row 2: Matcap Category Filters (non-scrolling)
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HardwareSegmentChip(
                label = "ALL(${MatcapPreset.entries.size})",
                selected = selectedCategory == null,
                activeFill = SignalLime,
                tag = "matcap_cat_all",
                onClick = {
                    selectedCategory = null
                    pageIndex = 0
                },
                modifier = Modifier.weight(1f),
            )
            MatcapCategory.entries.forEach { cat ->
                val short = when (cat) {
                    MatcapCategory.METALLIC -> "MET"
                    MatcapCategory.CLAY -> "CLY"
                    MatcapCategory.RUBBER -> "RBR"
                    MatcapCategory.CERAMIC -> "CRM"
                }
                HardwareSegmentChip(
                    label = short,
                    selected = selectedCategory == cat,
                    activeFill = SignalLime,
                    tag = "matcap_cat_${cat.name.lowercase()}",
                    onClick = {
                        selectedCategory = cat
                        pageIndex = 0
                    },
                    modifier = Modifier.weight(0.85f),
                )
            }
        }

        // 2x3 Paginated Matcap Grid (6 cards max -> zero scroll)
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            for (rowIdx in 0 until 2) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    for (colIdx in 0 until 3) {
                        val itemIdx = rowIdx * 3 + colIdx
                        val preset = pagePresets.getOrNull(itemIdx)
                        if (preset != null) {
                            val isActive = shadingMode == ShadingMode.MATCAP && preset == selectedPreset
                            MatcapCompactCard(
                                preset = preset,
                                isActive = isActive,
                                onClick = { onSelectPreset(preset) },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        HardwarePagerBar(
            pageIndex = safePage,
            pageCount = pageCount,
            summary = if (shadingMode == ShadingMode.MATCAP) {
                "ACTIVE: ${selectedPreset.label.uppercase()}"
            } else {
                "MODE: ${shadingMode.label.uppercase()}"
            },
            onPrev = { if (safePage > 0) pageIndex = safePage - 1 },
            onNext = { if (safePage < pageCount - 1) pageIndex = safePage + 1 },
        )
    }
}

@Composable
private fun MatcapCompactCard(
    preset: MatcapPreset,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = categoryAccent(preset.category)
    val sphereBitmap = remember(preset) { CadMatcapShader.sphereBitmap(preset, sizePx = 88) }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isActive) SignalLime else HardwareCard,
        border = BorderStroke(1.dp, if (isActive) HardwareOutline else HardwareHairline),
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag("matcap_card_${preset.id}"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(HardwareField),
            ) {
                Image(
                    bitmap = sphereBitmap,
                    contentDescription = stringResource(R.string.cd_matcap_sphere_preview, preset.label),
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape),
                )
                if (isActive) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = InkPrimary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(13.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text = preset.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun categoryAccent(category: MatcapCategory): Color = when (category) {
    MatcapCategory.METALLIC -> AxisBlue
    MatcapCategory.CLAY -> BlueprintAmber
    MatcapCategory.RUBBER -> InkSecondary
    MatcapCategory.CERAMIC -> AxisGreen
}
