package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.HardwareCard
import com.example.ui.theme.HardwareHairline
import com.example.ui.theme.HardwareOutline
import com.example.ui.theme.HardwareShell
import com.example.ui.theme.HardwareWell
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime

enum class WorkbenchDeckTab(val shortLabel: String) {
    TOOLS("TOOLS"),
    ADD("ADD"),
    TREE("TREE"),
    MODS("MODS"),
    STYLE("STYLE"),
    STUDIO("STUDIO"),
}

/**
 * Tactile recessed hardware button inspired by physical matte synth/instrument controls.
 * Uses crisp 1dp border, optional active LED indicator, and high-contrast ink typography.
 */
@Composable
fun HardwarePadButton(
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    activeFill: Color = SignalLime,
    ledColor: Color? = null,
    tag: String? = null,
    minHeight: Dp = 44.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = when {
        !enabled -> HardwareWell.copy(alpha = 0.55f)
        selected -> activeFill
        else -> HardwareCard
    }
    val border = when {
        !enabled -> HardwareHairline
        selected -> HardwareOutline
        else -> HardwareHairline
    }
    val fg = when {
        !enabled -> InkMuted
        selected -> InkPrimary
        else -> InkPrimary
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .let { if (tag != null) it.testTag(tag) else it },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            if (ledColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(1.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (selected) InkPrimary else ledColor),
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = fg,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Compact segmented hardware chip for equal-weight non-scrolling selector strips.
 */
@Composable
fun HardwareSegmentChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    activeFill: Color = SignalLime,
    tag: String? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (!enabled) HardwareWell.copy(alpha = 0.55f) else if (selected) activeFill else HardwareWell,
        border = BorderStroke(1.dp, if (selected && enabled) HardwareOutline else HardwareHairline),
        modifier = modifier
            .defaultMinSize(minHeight = 32.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .let { if (tag != null) it.testTag(tag) else it },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(contentPadding),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (!enabled) InkMuted else if (selected) InkPrimary else InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Hardware LED metric readout pill.
 */
@Composable
fun HardwareReadoutPill(
    label: String,
    value: String,
    accent: Color = InkPrimary,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = HardwareCard,
        border = BorderStroke(1.dp, HardwareHairline),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Zero-scroll hardware pagination bar ("◀ PAGE 1/N ▶") with large touch targets.
 */
@Composable
fun HardwarePagerBar(
    pageIndex: Int,
    pageCount: Int,
    summary: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeCount = pageCount.coerceAtLeast(1)
    val safePage = pageIndex.coerceIn(0, safeCount - 1)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = summary,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = if (safePage > 0) HardwareCard else HardwareWell,
            border = BorderStroke(1.dp, if (safePage > 0) HardwareOutline else HardwareHairline),
            modifier = Modifier
                .defaultMinSize(minWidth = 38.dp, minHeight = 32.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = safePage > 0, onClick = onPrev),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "Previous page",
                    tint = if (safePage > 0) InkPrimary else InkMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Text(
            text = "${safePage + 1}/$safeCount",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = InkPrimary,
        )
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = if (safePage < safeCount - 1) HardwareCard else HardwareWell,
            border = BorderStroke(1.dp, if (safePage < safeCount - 1) HardwareOutline else HardwareHairline),
            modifier = Modifier
                .defaultMinSize(minWidth = 38.dp, minHeight = 32.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = safePage < safeCount - 1, onClick = onNext),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Next page",
                    tint = if (safePage < safeCount - 1) InkPrimary else InkMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun HardwarePanelContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        color = HardwareShell,
        modifier = modifier,
    ) {
        content()
    }
}

fun ledStatusColor(isWarning: Boolean, isActive: Boolean): Color = when {
    isWarning -> SignalCoral
    isActive -> SignalLime
    else -> HardwareHairline
}
