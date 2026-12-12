package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.StudioCarbon
import com.example.ui.theme.StudioElevated
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioTextSecondary
import java.util.Locale

@Composable
fun SceneOutlinerPanel(
    objects: List<CadObjectDescriptor>,
    selectedIds: List<String>,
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
    onCollapsePanel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var multiSelectMode by remember { mutableStateOf(false) }
    var activeFilter by remember { mutableStateOf(OutlinerFilter.ALL) }
    var renameTarget by remember { mutableStateOf<CadObjectDescriptor?>(null) }
    var reparentTarget by remember { mutableStateOf<CadObjectDescriptor?>(null) }

    val paletteColors = remember {
        listOf(
            0xFF94A3B8L,
            0xFF38BDF8L,
            0xFF22D3EEL,
            0xFFF59E0BL,
            0xFFA78BFAL,
            0xFF34D399L,
            0xFFFFE4B5L,
        )
    }

    val rows = remember(objects, activeFilter) {
        SceneHierarchy.flattenTree(objects = objects, filter = activeFilter)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioCarbon.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, StudioOutline),
        modifier = modifier
            .fillMaxHeight()
            .testTag("scene_outliner_panel"),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Panel Header + Collapse Trigger
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "SCENE OUTLINER (${objects.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = ElectricCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onCollapsePanel,
                    modifier = Modifier.testTag("outliner_collapse_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_collapse_outliner),
                        tint = StudioTextSecondary,
                    )
                }
            }

            // Hierarchy Action Bar (+ Group, + Light, Multi-Select)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                OutlinerActionChip(
                    label = "+ Group",
                    icon = Icons.Rounded.CreateNewFolder,
                    accent = ElectricCyan,
                    selected = false,
                    tag = "outliner_add_group_button",
                    onClick = onCreateGroup,
                )
                OutlinerActionChip(
                    label = "+ Light",
                    icon = Icons.Rounded.LightMode,
                    accent = PrecisionAmber,
                    selected = false,
                    tag = "outliner_add_light_button",
                    onClick = onSpawnLight,
                )
                OutlinerActionChip(
                    label = if (multiSelectMode) "Multi ON" else "Multi",
                    icon = null,
                    accent = PrecisionAmber,
                    selected = multiSelectMode,
                    tag = "outliner_multi_select_chip",
                    onClick = { multiSelectMode = !multiSelectMode },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Category Filter Tabs (All / Primitives / Lights / Groups)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                OutlinerFilter.entries.forEach { filter ->
                    val count = remember(objects, filter) {
                        objects.count { SceneHierarchy.matchesFilter(it, filter) }
                    }
                    val selected = activeFilter == filter
                    val accent = when (filter) {
                        OutlinerFilter.ALL -> ElectricCyan
                        OutlinerFilter.PRIMITIVES -> Color(0xFF38BDF8)
                        OutlinerFilter.LIGHTS -> PrecisionAmber
                        OutlinerFilter.GROUPS -> AxisGreen
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) accent.copy(alpha = 0.2f) else StudioElevated,
                        border = BorderStroke(1.dp, if (selected) accent else StudioOutline),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { activeFilter = filter }
                            .testTag("outliner_filter_${filter.name.lowercase()}"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "${filter.label} ($count)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) accent else StudioTextSecondary,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick Swatch + Light Intensity Inspector for Selected Item
            val primarySelected = selectedIds.lastOrNull()?.let { id -> objects.firstOrNull { it.objId == id } }
            if (primarySelected != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioObsidian.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            paletteColors.forEach { hex ->
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .clickable { onColorChange(primarySelected.objId, hex) },
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            if (primarySelected.kind != CadKind.GROUP) {
                                IconButton(
                                    onClick = onDuplicateSelected,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.ContentCopy,
                                        contentDescription = "Duplicate selected",
                                        tint = ElectricCyan,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }

                        if (primarySelected.kind == CadKind.LIGHT) {
                            var lightSliderUndoCaptured by remember(primarySelected.objId) { mutableStateOf(false) }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "LUX",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrecisionAmber,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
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
                                        thumbColor = PrecisionAmber,
                                        activeTrackColor = PrecisionAmber,
                                        inactiveTrackColor = StudioOutline,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = String.format(Locale.US, "%.1fx", primarySelected.lightIntensity),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrecisionAmber,
                                )
                            }
                        }
                    }
                }
            }

            // Hierarchy List
            if (rows.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    Text(
                        text = if (objects.isEmpty()) {
                            "Tap + to add primitives, lights, or groups"
                        } else {
                            "No ${activeFilter.label.lowercase()} in this scene"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTextSecondary,
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(rows, key = { it.obj.objId }) { row ->
                        OutlinerTreeRow(
                            row = row,
                            isSelected = row.obj.objId in selectedIds,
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
        }
    }

    renameTarget?.let { target ->
        var text by remember(target.objId) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioElevated,
            title = { Text("Rename ${target.kind.label}") },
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
                        containerColor = ElectricCyan,
                        contentColor = Color(0xFF041318),
                    ),
                    modifier = Modifier.testTag("outliner_rename_confirm"),
                ) {
                    Text("Save")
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
        AlertDialog(
            onDismissRequest = { reparentTarget = null },
            containerColor = StudioElevated,
            title = { Text("Move \"${target.name}\"") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (target.parentId == null) ElectricCyan.copy(alpha = 0.18f) else StudioCarbon,
                        border = BorderStroke(
                            1.dp,
                            if (target.parentId == null) ElectricCyan else StudioOutline,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onMoveToGroup(target.objId, null)
                                reparentTarget = null
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = "Scene Root (Top Level)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (target.parentId == null) ElectricCyan else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    if (eligibleGroups.isEmpty()) {
                        Text(
                            text = "No other groups available. Create a group with + Group first.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary,
                        )
                    } else {
                        eligibleGroups.forEach { grp ->
                            val isCurrent = target.parentId == grp.objId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isCurrent) ElectricCyan.copy(alpha = 0.18f) else StudioCarbon,
                                border = BorderStroke(1.dp, if (isCurrent) ElectricCyan else StudioOutline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onMoveToGroup(target.objId, grp.objId)
                                        reparentTarget = null
                                    },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = ElectricCyan,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = grp.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isCurrent) ElectricCyan else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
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
private fun OutlinerActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    accent: Color,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent.copy(alpha = 0.22f) else StudioElevated,
        border = BorderStroke(1.dp, if (selected) accent else accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
    }
}

@Composable
private fun OutlinerTreeRow(
    row: OutlinerRow,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onToggleExpand: () -> Unit,
    onToggleVisibility: () -> Unit,
    onRename: () -> Unit,
    onToggleLock: () -> Unit,
    onMoveToGroup: () -> Unit,
    onDelete: () -> Unit,
) {
    val obj = row.obj
    var menuExpanded by remember { mutableStateOf(false) }

    val kindColor = when (obj.kind) {
        CadKind.LIGHT -> Color(obj.colorHex)
        CadKind.GROUP -> ElectricCyan
        else -> Color(obj.colorHex)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) ElectricCyan.copy(alpha = 0.15f) else StudioElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) ElectricCyan else StudioOutline,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (row.depth * 14).dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
            .testTag("outliner_row_${obj.objId}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        ) {
            if (obj.kind == CadKind.GROUP) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleExpand)
                        .testTag("outliner_group_toggle_${obj.objId}"),
                ) {
                    Icon(
                        imageVector = if (obj.collapsed) {
                            Icons.Rounded.ChevronRight
                        } else {
                            Icons.Rounded.ExpandMore
                        },
                        contentDescription = stringResource(R.string.cd_toggle_group_expand),
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(4.dp))
            }

            // Kind Icon Badge
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = kindColor.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, kindColor.copy(alpha = 0.5f)),
                modifier = Modifier.size(26.dp),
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
                        tint = kindColor,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = obj.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (obj.kind == CadKind.GROUP || isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (row.effectiveVisible) MaterialTheme.colorScheme.onSurface else StudioTextSecondary,
                    textDecoration = if (row.effectiveVisible) TextDecoration.None else TextDecoration.LineThrough,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = when (obj.kind) {
                    CadKind.GROUP -> "Group · ${row.childCount} item${if (row.childCount == 1) "" else "s"}"
                    CadKind.LIGHT -> String.format(Locale.US, "Point Light · %.1fx", obj.lightIntensity)
                    else -> if (row.effectiveLocked) "${obj.kind.label} · Locked" else obj.kind.label
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Direct Visibility Toggle
            IconButton(
                onClick = onToggleVisibility,
                modifier = Modifier
                    .size(38.dp)
                    .testTag("outliner_visibility_${obj.objId}"),
            ) {
                val visTint = when {
                    !obj.visible -> StudioTextSecondary
                    !row.effectiveVisible -> PrecisionAmber
                    else -> ElectricCyan
                }
                Icon(
                    imageVector = if (obj.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    contentDescription = stringResource(R.string.cd_toggle_visibility),
                    tint = visTint,
                    modifier = Modifier.size(17.dp),
                )
            }

            // Direct Rename Action
            IconButton(
                onClick = onRename,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("outliner_rename_${obj.objId}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DriveFileRenameOutline,
                    contentDescription = stringResource(R.string.cd_rename_object),
                    tint = StudioTextSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }

            // More Hierarchy Actions (Move to Group, Lock, Delete)
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("outliner_more_${obj.objId}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_object_actions),
                        tint = StudioTextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = StudioElevated,
                ) {
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null)
                        },
                        text = { Text("Rename") },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null)
                        },
                        text = { Text("Move to Group…") },
                        onClick = {
                            menuExpanded = false
                            onMoveToGroup()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                if (obj.locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = if (obj.locked) PrecisionAmber else StudioTextSecondary,
                            )
                        },
                        text = { Text(if (obj.locked) "Unlock" else "Lock") },
                        onClick = {
                            menuExpanded = false
                            onToggleLock()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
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
