package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.example.cad.ParametricTimelineEntry
import com.example.cad.TimelineRegenStatus
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime

/**
 * Expandable zero-scroll parametric timeline panel tracking dimension edits, solid regenerations,
 * and manufacturability states with tap-to-jump and Undo/Redo controls.
 */
@Composable
fun ParametricTimelinePanel(
    entries: List<ParametricTimelineEntry>,
    cursor: Int,
    expanded: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onToggleExpanded: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onJumpToIndex: (Int) -> Unit,
    onRebuildAllLinks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    val activeEntry = entries.getOrNull(cursor)
    val latestStatusColor = statusDotColor(activeEntry?.regenStatus, palette.inkMuted)

    if (!expanded) {
        FrostCapsulePill(
            cornerRadius = 999.dp,
            elevated = false,
            modifier = modifier.testTag("timeline_collapsed_bar"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(onClick = onToggleExpanded)
                        .testTag("timeline_toggle_pill"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(latestStatusColor, CircleShape),
                        )
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Open parametric timeline",
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Timeline (${entries.size})",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary,
                            maxLines = 1,
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canUndo, onClick = onUndo)
                        .testTag("timeline_inline_undo"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Undo step",
                        tint = if (canUndo) palette.inkPrimary else palette.inkMuted,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canRedo, onClick = onRedo)
                        .testTag("timeline_inline_redo"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = "Redo step",
                        tint = if (canRedo) palette.inkPrimary else palette.inkMuted,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        return
    }

    // Expanded zero-scroll paginated card (max 4 entries per page, newest first)
    val reversed = remember(entries) {
        entries.mapIndexed { idx, e -> idx to e }.asReversed()
    }
    val pageSize = 4
    val totalPages = ((reversed.size + pageSize - 1) / pageSize).coerceAtLeast(1)
    var page by remember(totalPages) { mutableIntStateOf(0) }
    val clampedPage = page.coerceIn(0, totalPages - 1)
    val pageSlice = reversed.drop(clampedPage * pageSize).take(pageSize)

    FrostedIslandSurface(
        cornerRadius = 20.dp,
        elevated = true,
        modifier = modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .testTag("timeline_expanded_panel"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(10.dp),
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "PARAMETRIC TIMELINE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = "${(cursor + 1).coerceAtLeast(0)}/${entries.size}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = palette.inkSecondary,
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleExpanded)
                        .testTag("timeline_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Collapse timeline",
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // Action strip: Undo / Redo / Sync Links
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TimelineActionChip(
                    label = "Undo",
                    enabled = canUndo,
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    tag = "timeline_undo_button",
                    onClick = onUndo,
                    modifier = Modifier.weight(1f),
                )
                TimelineActionChip(
                    label = "Redo",
                    enabled = canRedo,
                    icon = Icons.AutoMirrored.Rounded.Redo,
                    tag = "timeline_redo_button",
                    onClick = onRedo,
                    modifier = Modifier.weight(1f),
                )
                TimelineActionChip(
                    label = "Sync",
                    enabled = true,
                    icon = Icons.Rounded.Sync,
                    tag = "timeline_sync_button",
                    onClick = onRebuildAllLinks,
                    modifier = Modifier.weight(1f),
                )
            }

            if (pageSlice.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.glassWell,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No parametric edits yet. Adjust a dimension or constraint to record history.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((originalIndex, entry) in pageSlice) {
                        val isCurrent = originalIndex == cursor
                        val isFuture = originalIndex > cursor
                        val dotColor = statusDotColor(entry.regenStatus, palette.inkMuted)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = when {
                                isCurrent -> palette.accentLime.copy(alpha = 0.22f)
                                isFuture -> palette.glassWell.copy(alpha = 0.5f)
                                else -> palette.glassWell
                            },
                            border = BorderStroke(
                                width = if (isCurrent) 1.5.dp else 1.dp,
                                color = if (isCurrent) palette.accentLime else palette.hairline,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onJumpToIndex(originalIndex) }
                                .testTag("timeline_entry_${entry.stepNumber}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = "#${entry.stepNumber}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = if (isFuture) palette.inkMuted else palette.inkSecondary,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isFuture) palette.inkMuted else palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (entry.detail.isNotBlank()) {
                                        Text(
                                            text = entry.detail,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = palette.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = dotColor.copy(alpha = 0.22f),
                                    border = BorderStroke(1.dp, dotColor.copy(alpha = 0.6f)),
                                ) {
                                    Text(
                                        text = entry.regenStatus.badge,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = palette.inkPrimary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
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
                            .testTag("timeline_page_prev"),
                    ) {
                        Text(
                            text = "Newer",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (clampedPage > 0) palette.inkPrimary else palette.inkMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    Text(
                        text = "${clampedPage + 1} / $totalPages",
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
                            .testTag("timeline_page_next"),
                    ) {
                        Text(
                            text = "Older",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (clampedPage < totalPages - 1) palette.inkPrimary else palette.inkMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineActionChip(
    label: String,
    enabled: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (enabled) palette.glassWell else palette.glassWell.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, palette.hairline),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) palette.inkPrimary else palette.inkMuted,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = " $label",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.Bold,
                color = if (enabled) palette.inkPrimary else palette.inkMuted,
            )
        }
    }
}

private fun statusDotColor(status: TimelineRegenStatus?, fallback: Color): Color = when (status) {
    TimelineRegenStatus.REGENERATED -> Color(0xFF38BDF8)
    TimelineRegenStatus.CLEAN -> SignalLime
    TimelineRegenStatus.WARNING -> PrecisionAmber
    TimelineRegenStatus.FAILED -> SignalCoral
    null -> fallback
}
