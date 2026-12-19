package com.example.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AlignVerticalBottom
import androidx.compose.material.icons.rounded.BorderStyle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Grid4x4
import androidx.compose.material.icons.rounded.JoinFull
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cad.BooleanOperation
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalCoral
import kotlin.math.ceil

data class FrostCommandEntry(
    val id: String,
    val title: String,
    val badge: String,
    val icon: ImageVector,
    val keywords: String = "",
    val onRun: () -> Unit,
)

/**
 * Plasticity-inspired Command Search popover (zero internal scroll — paginated top 4 matches)
 * floating lightly above the frosted bottom pill panel.
 */
@Composable
fun FrostCommandPalette(
    commands: List<FrostCommandEntry>,
    onQuickBoolean: (BooleanOperation) -> Unit,
    onQuickOpenModifier: (ModifierFocus) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    var query by remember { mutableStateOf("") }
    var page by remember(query) { mutableIntStateOf(0) }

    val filtered = remember(commands, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) commands
        else commands.filter {
            it.title.lowercase().contains(q) ||
                it.badge.lowercase().contains(q) ||
                it.keywords.lowercase().contains(q)
        }
    }

    val perPage = 4
    val pageCount = ceil(filtered.size / perPage.toFloat()).toInt().coerceAtLeast(1)
    val safePage = page.coerceIn(0, pageCount - 1)
    val visible = filtered.drop(safePage * perPage).take(perPage)

    FrostedIslandSurface(
        cornerRadius = 26.dp,
        elevated = true,
        modifier = modifier
            .widthIn(max = 392.dp)
            .fillMaxWidth()
            .testTag("frost_command_palette"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            // Pill search input
            Surface(
                shape = CircleShape,
                color = palette.glassWell.copy(alpha = 0.85f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search commands…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.inkSecondary,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { if (it.length <= 40) query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.inkPrimary),
                            cursorBrush = SolidColor(palette.inkPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("command_search_input"),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.inkSecondary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { query = "" }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // Quick 6 circular action buttons (Union, Cut, Int, Shell, Mirror, Pattern)
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FrostCircleButton(Icons.Rounded.JoinFull, "Union", showLabel = false, buttonSize = 40.dp, selected = true, tag = "cmd_quick_union", onClick = { onQuickBoolean(BooleanOperation.UNION); onDismiss() }, modifier = Modifier.weight(1f))
                FrostCircleButton(Icons.Rounded.ContentCut, "Cut", showLabel = false, buttonSize = 40.dp, ledColor = SignalCoral, tag = "cmd_quick_cut", onClick = { onQuickBoolean(BooleanOperation.DIFFERENCE); onDismiss() }, modifier = Modifier.weight(1f))
                FrostCircleButton(Icons.Rounded.ViewInAr, "Int", showLabel = false, buttonSize = 40.dp, tag = "cmd_quick_int", onClick = { onQuickBoolean(BooleanOperation.INTERSECT); onDismiss() }, modifier = Modifier.weight(1f))
                FrostCircleButton(Icons.Rounded.BorderStyle, "Shell", showLabel = false, buttonSize = 40.dp, tag = "cmd_quick_shell", onClick = { onQuickOpenModifier(ModifierFocus.SHELL) }, modifier = Modifier.weight(1f))
                FrostCircleButton(Icons.Rounded.Flip, "Mirror", showLabel = false, buttonSize = 40.dp, tag = "cmd_quick_mirror", onClick = { onQuickOpenModifier(ModifierFocus.MIRROR) }, modifier = Modifier.weight(1f))
                FrostCircleButton(Icons.Rounded.Grid4x4, "Pattern", showLabel = false, buttonSize = 40.dp, tag = "cmd_quick_pattern", onClick = { onQuickOpenModifier(ModifierFocus.LINEAR) }, modifier = Modifier.weight(1f))
            }

            // Paginated top 4 commands (zero internal scroll)
            if (visible.isEmpty()) {
                Text(
                    text = "No matching commands",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    visible.forEach { cmd ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    cmd.onRun()
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp)
                                .testTag("command_row_${cmd.id}"),
                        ) {
                            Icon(cmd.icon, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(18.dp))
                            Text(
                                text = cmd.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = CircleShape,
                                color = palette.glassWell.copy(alpha = 0.72f),
                            ) {
                                Text(
                                    text = cmd.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkSecondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (pageCount > 1) {
                HardwarePagerBar(
                    pageIndex = safePage,
                    pageCount = pageCount,
                    summary = "${filtered.size} commands",
                    onPrev = { if (safePage > 0) page = safePage - 1 },
                    onNext = { if (safePage < pageCount - 1) page = safePage + 1 },
                )
            }
        }
    }
}

/**
 * Slim floating Boolean quick strip summoned when tapping `Bool` on the bottom pill.
 */
@Composable
fun FrostBooleanPopover(
    selectedSolidCount: Int,
    multiSelectMode: Boolean,
    onToggleMultiSelect: () -> Unit,
    onSwapOrder: () -> Unit,
    onTriggerBoolean: (BooleanOperation) -> Unit,
    modifier: Modifier = Modifier,
) {
    FrostedIslandSurface(
        cornerRadius = 999.dp,
        elevated = true,
        modifier = modifier.testTag("frost_bool_popover"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            HardwareSegmentChip(
                label = if (multiSelectMode) "MULTI*" else "+MULTI",
                selected = multiSelectMode,
                tag = "viewport_multi_select_chip",
                onClick = onToggleMultiSelect,
            )
            HardwareSegmentChip(
                label = "UNION",
                selected = false,
                tag = "boolean_union_button",
                onClick = { onTriggerBoolean(BooleanOperation.UNION) },
            )
            HardwareSegmentChip(
                label = "CUT",
                selected = false,
                tag = "boolean_difference_button",
                onClick = { onTriggerBoolean(BooleanOperation.DIFFERENCE) },
            )
            HardwareSegmentChip(
                label = "INT",
                selected = false,
                tag = "boolean_intersect_button",
                onClick = { onTriggerBoolean(BooleanOperation.INTERSECT) },
            )
            if (selectedSolidCount >= 2) {
                HardwareSegmentChip(
                    label = "A↔B",
                    selected = true,
                    activeFill = SignalCoral,
                    tag = "boolean_swap_button",
                    onClick = onSwapOrder,
                )
            }
        }
    }
}

/**
 * Clean floating `⋯` studio menu popover (Light/Dark theme, Undo/Redo, Save, Isolate,
 * Duplicate, Drop to Floor, Scenes, Import STL/OBJ/3MF, Cloud, Guide).
 */
@Composable
fun FrostOverflowPopover(
    isDarkStudio: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    isIsolated: Boolean,
    hasSelection: Boolean,
    onToggleTheme: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSaveNow: () -> Unit,
    onToggleIsolate: () -> Unit,
    onDuplicate: () -> Unit,
    onDropToFloor: () -> Unit,
    onImportMesh: () -> Unit,
    onOpenScenes: () -> Unit,
    onOpenCloud: () -> Unit,
    onOpenGuide: () -> Unit,
    leftHandedPhone: Boolean = false,
    onToggleHandedness: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    FrostedIslandSurface(
        cornerRadius = 24.dp,
        elevated = true,
        modifier = modifier
            .widthIn(max = 310.dp)
            .fillMaxWidth()
            .testTag("frost_overflow_popover"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            // Row 1: Theme, Undo, Redo, Save
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FrostCircleButton(
                    icon = if (isDarkStudio) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    label = if (isDarkStudio) "Light" else "Dark",
                    buttonSize = 42.dp,
                    selected = isDarkStudio,
                    tag = "studio_theme_toggle",
                    onClick = onToggleTheme,
                    modifier = Modifier.weight(1f),
                )
                FrostCircleButton(
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    label = "Undo",
                    buttonSize = 42.dp,
                    enabled = canUndo,
                    tag = "undo_button",
                    onClick = onUndo,
                    modifier = Modifier.weight(1f),
                )
                FrostCircleButton(
                    icon = Icons.AutoMirrored.Rounded.Redo,
                    label = "Redo",
                    buttonSize = 42.dp,
                    enabled = canRedo,
                    tag = "redo_button",
                    onClick = onRedo,
                    modifier = Modifier.weight(1f),
                )
                FrostCircleButton(
                    icon = Icons.Rounded.Save,
                    label = "Save",
                    buttonSize = 42.dp,
                    tag = "save_now_button",
                    onClick = onSaveNow,
                    modifier = Modifier.weight(1f),
                )
            }

            // Row 2: Isolate, Duplicate, Drop Y=0, Import
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FrostCircleButton(
                    icon = if (isIsolated) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    label = if (isIsolated) "Show All" else "Isolate",
                    buttonSize = 42.dp,
                    selected = isIsolated,
                    activeFill = SignalCoral,
                    enabled = isIsolated || hasSelection,
                    tag = "menu_isolate_button",
                    onClick = onToggleIsolate,
                    modifier = Modifier.weight(1f),
                )
                FrostCircleButton(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Duplicate",
                    buttonSize = 42.dp,
                    enabled = hasSelection,
                    tag = "menu_duplicate_button",
                    onClick = onDuplicate,
                    modifier = Modifier.weight(1f),
                )
                FrostCircleButton(
                    icon = Icons.Rounded.AlignVerticalBottom,
                    label = "Floor",
                    buttonSize = 42.dp,
                    enabled = hasSelection,
                    tag = "menu_drop_floor_button",
                    onClick = onDropToFloor,
                    modifier = Modifier.weight(1f),
                )
                FrostCircleButton(
                    icon = Icons.Rounded.Upload,
                    label = "Import",
                    buttonSize = 42.dp,
                    tag = "menu_import_button",
                    onClick = onImportMesh,
                    modifier = Modifier.weight(1f),
                )
            }

            // Row 3: Scenes, Cloud, Guide, Thumb Handedness
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                HardwareSegmentChip("SCENES", selected = false, tag = "menu_scenes_chip", onClick = onOpenScenes, modifier = Modifier.weight(1f))
                HardwareSegmentChip("CLOUD", selected = false, tag = "menu_cloud_chip", onClick = onOpenCloud, modifier = Modifier.weight(1f))
                HardwareSegmentChip("GUIDE", selected = false, tag = "onboarding_help_button", onClick = onOpenGuide, modifier = Modifier.weight(1f))
                HardwareSegmentChip(
                    label = if (leftHandedPhone) "L-HAND" else "R-HAND",
                    selected = leftHandedPhone,
                    tag = "menu_handedness_chip",
                    onClick = onToggleHandedness,
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = "Tap canvas to close · STL / OBJ / 3MF import",
                style = MaterialTheme.typography.labelSmall,
                color = palette.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}
