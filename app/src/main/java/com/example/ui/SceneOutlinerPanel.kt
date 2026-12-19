package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.cad.OutlinerFilter
import com.example.cad.OutlinerRow
import com.example.cad.SceneHierarchy
import com.example.data.CadKind
import com.example.data.CadObjectDescriptor
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import java.util.Locale
import kotlin.math.ceil

@Composable
fun OutlinerDeckContent(
    objects: List<CadObjectDescriptor>,
    selectedIds: List<String>,
    multiSelectMode: Boolean,
    onToggleMultiSelect: () -> Unit,
    onSelectObject: (String, Boolean) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onRenameObject: (String, String) -> Unit,
    onDuplicateSelected: () -> Unit,
    onDeleteObject: (String) -> Unit,
    onColorChange: (String, Long) -> Unit,
    onCreateGroup: () -> Unit,
    onSpawnLight: () -> Unit,
    onToggleGroupExpanded: (String) -> Unit,
    onMoveToGroup: (String, String?) -> Unit,
    onLightIntensityChange: (String, Float) -> Unit,
    onBeginLightSliderEdit: () -> Unit = {},
    onCommitLightSliderEdit: () -> Unit = {},
    rowsPerPage: Int = 3,
    showInlineRename: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    var activeFilter by remember { mutableStateOf(OutlinerFilter.ALL) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var renameTarget by remember { mutableStateOf<CadObjectDescriptor?>(null) }
    var reparentTarget by remember { mutableStateOf<CadObjectDescriptor?>(null) }

    val paletteColors = remember {
        listOf(
            0xFF94A3B8L,
            0xFF6B66E6L,
            0xFF1282A2L,
            0xFFD8F768L,
            0xFFFF8A70L,
            0xFF28A745L,
        )
    }

    val rows = remember(objects, activeFilter) {
        SceneHierarchy.flattenTree(objects = objects, filter = activeFilter)
    }

    val primarySelected = selectedIds.lastOrNull()?.let { id -> objects.firstOrNull { it.objId == id } }
    val pageSize = rowsPerPage.coerceAtLeast(2)
    val pageCount = ceil(rows.size / pageSize.toFloat()).toInt().coerceAtLeast(1)
    LaunchedEffect(rows.size, activeFilter, pageCount) {
        if (pageIndex >= pageCount) pageIndex = (pageCount - 1).coerceAtLeast(0)
    }
    val safePage = pageIndex.coerceIn(0, pageCount - 1)
    val visibleRows = rows.drop(safePage * pageSize).take(pageSize)

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("scene_outliner_panel"),
    ) {
        // Header Controls: Actions
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HardwareSegmentChip(
                label = "+GRP",
                selected = false,
                tag = "outliner_add_group_button",
                onClick = onCreateGroup,
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = "+LGT",
                selected = false,
                tag = "outliner_add_light_button",
                onClick = onSpawnLight,
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = if (multiSelectMode) "MULTI*" else "MULTI",
                selected = multiSelectMode,
                activeFill = SignalLime,
                tag = "outliner_multi_select_chip",
                onClick = onToggleMultiSelect,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinerFilter.entries.forEach { filter ->
                val shortName = when (filter) {
                    OutlinerFilter.ALL -> "ALL"
                    OutlinerFilter.PRIMITIVES -> "SOLID"
                    OutlinerFilter.LIGHTS -> "LIGHT"
                    OutlinerFilter.GROUPS -> "GRP"
                }
                val count = objects.count { SceneHierarchy.matchesFilter(it, filter) }
                HardwareSegmentChip(
                    label = "$shortName($count)",
                    selected = activeFilter == filter,
                    activeFill = SignalLime,
                    tag = "outliner_filter_${filter.name.lowercase()}",
                    onClick = {
                        activeFilter = filter
                        pageIndex = 0
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Selected item color swatch & light intensity bar
        if (primarySelected != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.glassWell,
                border = BorderStroke(1.dp, palette.hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    paletteColors.forEach { hex ->
                        val isMatch = primarySelected.colorHex == hex
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .clickable { onColorChange(primarySelected.objId, hex) },
                        ) {
                            if (isMatch) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(palette.onAccentLime),
                                )
                            }
                        }
                    }
                    if (primarySelected.kind == CadKind.LIGHT) {
                        var lightSliderUndoCaptured by remember(primarySelected.objId) { mutableStateOf(false) }
                        Slider(
                            value = primarySelected.lightIntensity.coerceIn(0.2f, 2.5f),
                            onValueChange = {
                                if (!lightSliderUndoCaptured) {
                                    onBeginLightSliderEdit()
                                    lightSliderUndoCaptured = true
                                }
                                onLightIntensityChange(primarySelected.objId, it)
                            },
                            onValueChangeFinished = {
                                lightSliderUndoCaptured = false
                                onCommitLightSliderEdit()
                            },
                            valueRange = 0.2f..2.5f,
                            colors = SliderDefaults.colors(
                                thumbColor = SignalCoral,
                                activeTrackColor = SignalCoral,
                                inactiveTrackColor = palette.hairline,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(22.dp),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (primarySelected.kind != CadKind.GROUP) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = palette.glassCard,
                            border = BorderStroke(1.dp, palette.hairline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .clickable(onClick = onDuplicateSelected),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = "Duplicate selected",
                                    tint = palette.inkPrimary,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text("DUP", style = MaterialTheme.typography.labelSmall, color = palette.inkPrimary)
                            }
                        }
                    }
                }
            }
        }

        // Paginated Hierarchy Rows (zero scroll)
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (visibleRows.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text(
                        text = if (objects.isEmpty()) "Scene is empty — open ADD tab" else "No ${activeFilter.label.lowercase()}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.inkSecondary,
                    )
                }
            } else {
                visibleRows.forEach { row ->
                    OutlinerTreeRow(
                        row = row,
                        isSelected = row.obj.objId in selectedIds,
                        showInlineRename = showInlineRename,
                        onSelect = { onSelectObject(row.obj.objId, multiSelectMode) },
                        onToggleExpand = { onToggleGroupExpanded(row.obj.objId) },
                        onToggleVisibility = { onToggleVisibility(row.obj.objId) },
                        onRename = { renameTarget = row.obj },
                        onToggleLock = { onToggleLock(row.obj.objId) },
                        onMoveToGroup = { reparentTarget = row.obj },
                        onDelete = { onDeleteObject(row.obj.objId) },
                    )
                }
            }
        }

        HardwarePagerBar(
            pageIndex = safePage,
            pageCount = pageCount,
            summary = "${rows.size} ITEM${if (rows.size == 1) "" else "S"}",
            onPrev = { if (safePage > 0) pageIndex = safePage - 1 },
            onNext = { if (safePage < pageCount - 1) pageIndex = safePage + 1 },
        )
    }

    renameTarget?.let { target ->
        var text by remember(target.objId) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = palette.glassCard,
            title = { Text("Rename ${target.kind.label}", color = palette.inkPrimary) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 64) text = it },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("outliner_rename_field"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameObject(target.objId, text)
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalLime,
                        contentColor = palette.onAccentLime,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("outliner_rename_confirm"),
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    reparentTarget?.let { target ->
        val byId = remember(objects) { objects.associateBy { it.objId } }
        val eligibleGroups = remember(objects, target.objId) {
            objects.filter { cand ->
                cand.kind == CadKind.GROUP &&
                    !SceneHierarchy.wouldCreateCycle(target.objId, cand.objId, byId)
            }
        }
        var grpPage by remember(target.objId) { mutableIntStateOf(0) }
        val grpPageCount = ceil(eligibleGroups.size / 3f).toInt().coerceAtLeast(1)
        val shownGroups = eligibleGroups.drop(grpPage * 3).take(3)

        AlertDialog(
            onDismissRequest = { reparentTarget = null },
            containerColor = palette.glassCard,
            title = { Text("Move \"${target.name}\"", color = palette.inkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val rootSelected = target.parentId == null
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (rootSelected) SignalLime else palette.glassWell,
                        border = BorderStroke(1.dp, if (rootSelected) SignalLime else palette.hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onMoveToGroup(target.objId, null)
                                reparentTarget = null
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "Scene Root (Top Level)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (rootSelected) palette.onAccentLime else palette.inkPrimary,
                            )
                        }
                    }

                    if (eligibleGroups.isEmpty()) {
                        Text(
                            text = "No groups available. Tap +GRP first.",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.inkSecondary,
                        )
                    } else {
                        shownGroups.forEach { grp ->
                            val isCurrent = target.parentId == grp.objId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isCurrent) SignalLime else palette.glassWell,
                                border = BorderStroke(1.dp, if (isCurrent) SignalLime else palette.hairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onMoveToGroup(target.objId, grp.objId)
                                        reparentTarget = null
                                    },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    val rowFg = if (isCurrent) palette.onAccentLime else palette.inkPrimary
                                    Icon(Icons.Rounded.Folder, null, tint = rowFg, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(grp.name, style = MaterialTheme.typography.bodyMedium, color = rowFg)
                                }
                            }
                        }
                        if (grpPageCount > 1) {
                            HardwarePagerBar(
                                pageIndex = grpPage,
                                pageCount = grpPageCount,
                                summary = "${eligibleGroups.size} GROUPS",
                                onPrev = { if (grpPage > 0) grpPage-- },
                                onNext = { if (grpPage < grpPageCount - 1) grpPage++ },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { reparentTarget = null }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun OutlinerTreeRow(
    row: OutlinerRow,
    isSelected: Boolean,
    showInlineRename: Boolean,
    onSelect: () -> Unit,
    onToggleExpand: () -> Unit,
    onToggleVisibility: () -> Unit,
    onRename: () -> Unit,
    onToggleLock: () -> Unit,
    onMoveToGroup: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    val obj = row.obj
    var menuExpanded by remember { mutableStateOf(false) }

    val badgeTint = when (obj.kind) {
        CadKind.GROUP -> palette.accentPeriwinkle
        CadKind.LIGHT -> SignalCoral
        else -> palette.accentTeal
    }
    val rowInk = if (isSelected) palette.onAccentLime else palette.inkPrimary
    val rowSubInk = if (isSelected) palette.onAccentLime.copy(alpha = 0.78f) else palette.inkSecondary

    Surface(
        shape = RoundedCornerShape(11.dp),
        color = if (isSelected) SignalLime else palette.glassCard,
        border = BorderStroke(1.dp, if (isSelected) palette.activeOutline else palette.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (row.depth * 10).coerceAtMost(24).dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onSelect)
            .testTag("outliner_row_${obj.objId}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        ) {
            if (obj.kind == CadKind.GROUP) {
                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.testTag("outliner_group_toggle_${obj.objId}"),
                ) {
                    Icon(
                        imageVector = if (obj.collapsed) Icons.Rounded.ChevronRight else Icons.Rounded.ExpandMore,
                        contentDescription = stringResource(R.string.cd_toggle_group_expand),
                        tint = rowInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(7.dp),
                color = if (isSelected) palette.onAccentLime else badgeTint.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, if (isSelected) palette.onAccentLime else badgeTint.copy(alpha = 0.45f)),
                modifier = Modifier.size(22.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val icon = when {
                        obj.kind == CadKind.GROUP && !obj.collapsed -> Icons.Rounded.FolderOpen
                        obj.kind == CadKind.GROUP -> Icons.Rounded.Folder
                        obj.kind == CadKind.LIGHT -> Icons.Rounded.LightMode
                        obj.kind.isSketchKind -> Icons.Rounded.Gesture
                        else -> Icons.Rounded.ViewInAr
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isSelected) SignalLime else badgeTint,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(7.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = obj.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (row.effectiveVisible) rowInk else palette.inkMuted,
                    textDecoration = if (row.effectiveVisible) TextDecoration.None else TextDecoration.LineThrough,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = when (obj.kind) {
                    CadKind.GROUP -> "GRP · ${row.childCount}"
                    CadKind.LIGHT -> String.format(Locale.US, "LIGHT · %.1fx", obj.lightIntensity)
                    else -> if (row.effectiveLocked) "${obj.kind.label} · LOCK" else obj.kind.label
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = rowSubInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onToggleVisibility,
                modifier = Modifier.testTag("outliner_visibility_${obj.objId}"),
            ) {
                Icon(
                    imageVector = if (obj.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    contentDescription = stringResource(R.string.cd_toggle_visibility),
                    tint = if (!obj.visible) palette.inkMuted else rowInk,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (showInlineRename) {
                IconButton(
                    onClick = onRename,
                    modifier = Modifier.testTag("outliner_rename_${obj.objId}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DriveFileRenameOutline,
                        contentDescription = stringResource(R.string.cd_rename_object),
                        tint = rowSubInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("outliner_more_${obj.objId}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_object_actions),
                        tint = rowSubInk,
                        modifier = Modifier.size(18.dp),
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = palette.glassCard,
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                        text = { Text("Rename") },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) },
                        text = { Text("Move to Group…") },
                        onClick = {
                            menuExpanded = false
                            onMoveToGroup()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(if (obj.locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, null)
                        },
                        text = { Text(if (obj.locked) "Unlock" else "Lock") },
                        onClick = {
                            menuExpanded = false
                            onToggleLock()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
                        },
                        text = {
                            Text(
                                text = if (obj.kind == CadKind.GROUP) "Ungroup & Remove" else "Delete",
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}
