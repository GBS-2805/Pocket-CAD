package com.example.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.isGoogleSignInConfigured
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOut
import com.example.cad.ExportFormat
import com.example.cad.KernelMeshDiagnostics
import com.example.data.CadProject
import com.example.data.LocalSceneTransfer
import com.example.data.MatcapCategory
import com.example.data.StarterScenes
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import com.example.viewmodel.CadTool
import com.example.viewmodel.CloudSyncStatus
import com.example.viewmodel.ProjectsViewModel
import com.example.viewmodel.UiState
import kotlin.math.ceil

enum class StudioSubTab(val label: String) {
    SCENES("SCENES"),
    EXPORT("EXPORT"),
    CLOUD("CLOUD"),
    GUIDE("GUIDE"),
}

/**
 * Zero-scroll docked Studio Hub, Export, Cloud Sign-In & Guide deck inside the single screen.
 */
@Composable
fun StudioDeckContent(
    subTab: StudioSubTab,
    onSelectSubTab: (StudioSubTab) -> Unit,
    projectsViewModel: ProjectsViewModel,
    activeProjectId: String,
    activeProjectName: String,
    triangleCount: Int,
    diagnostics: KernelMeshDiagnostics,
    isCloudMode: Boolean,
    userLabel: String,
    onSelectProject: (String) -> Unit,
    onSaveToDevice: (ExportFormat) -> Unit,
    onShareFile: (ExportFormat) -> Unit,
    onJumpToTool: (CadTool) -> Unit,
    onImportMesh: () -> Unit = {},
    brepStatus: String = "",
    syncStatus: CloudSyncStatus = CloudSyncStatus.LOCAL_SAVED,
    onSaveNow: () -> Unit = {},
    localSceneTransfer: LocalSceneTransfer? = null,
    onPendingCloudTransferChanged: (LocalSceneTransfer?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        // Sub-Tab Switcher: SCENES | EXPORT | CLOUD | GUIDE
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            StudioSubTab.entries.forEach { tab ->
                HardwareSegmentChip(
                    label = tab.label,
                    selected = subTab == tab,
                    activeFill = if (tab == StudioSubTab.CLOUD && isCloudMode) palette.accentPeriwinkle else SignalLime,
                    tag = "studio_subtab_${tab.name.lowercase()}",
                    onClick = { onSelectSubTab(tab) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (subTab) {
                StudioSubTab.SCENES -> ScenesManagerSection(
                    viewModel = projectsViewModel,
                    activeProjectId = activeProjectId,
                    onSelectProject = onSelectProject,
                )
                StudioSubTab.EXPORT -> ExportDeckSection(
                    projectName = activeProjectName,
                    triangleCount = triangleCount,
                    diagnostics = diagnostics,
                    onSaveToDevice = onSaveToDevice,
                    onShareFile = onShareFile,
                    onImportMesh = onImportMesh,
                    brepStatus = brepStatus,
                )
                StudioSubTab.CLOUD -> CloudAccountSection(
                    isCloudMode = isCloudMode,
                    userLabel = userLabel,
                    syncStatus = syncStatus,
                    onSaveNow = onSaveNow,
                    localSceneTransfer = localSceneTransfer,
                    onPendingCloudTransferChanged = onPendingCloudTransferChanged,
                )
                StudioSubTab.GUIDE -> GuideAndCreditsSection(
                    onJumpToTool = onJumpToTool,
                )
            }
        }
    }
}

@Composable
internal fun ScenesManagerSection(
    viewModel: ProjectsViewModel,
    activeProjectId: String,
    onSelectProject: (String) -> Unit,
) {
    val palette = LocalFormiaPalette.current
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val isCreating by viewModel.isCreating.collectAsStateWithLifecycle()
    var showSamples by remember { mutableStateOf(false) }
    var scenePage by remember { mutableIntStateOf(0) }
    var samplePage by remember { mutableIntStateOf(0) }
    var renameTarget by remember { mutableStateOf<CadProject?>(null) }
    var deleteTarget by remember { mutableStateOf<CadProject?>(null) }
    var menuProjectId by remember { mutableStateOf<String?>(null) }

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Action Bar: +STARTER | +BLANK | SAMPLES
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HardwareSegmentChip(
                label = "+STARTER",
                selected = false,
                enabled = !isCreating,
                tag = "starter_bracket_button",
                onClick = { viewModel.createStarterProject(onSelectProject) },
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = "+BLANK",
                selected = false,
                enabled = !isCreating,
                tag = "blank_canvas_button",
                onClick = { viewModel.createBlankProject("Concept Solid", onSelectProject) },
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = if (showSamples) "MY SCENES" else "SAMPLES",
                selected = showSamples,
                activeFill = palette.accentPeriwinkle,
                onClick = { showSamples = !showSamples },
                modifier = Modifier.weight(1f),
            )
        }

        if (showSamples) {
            val samples = StarterScenes.curatedSamples
            val perPage = 2
            val pageCount = ceil(samples.size / perPage.toFloat()).toInt().coerceAtLeast(1)
            val safePage = samplePage.coerceIn(0, pageCount - 1)
            val shown = samples.drop(safePage * perPage).take(perPage)

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                shown.forEach { sample ->
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = palette.glassCard,
                        border = BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .clickable(enabled = !isCreating) {
                                viewModel.createFromSampleTemplate(sample) { newId ->
                                    showSamples = false
                                    onSelectProject(newId)
                                }
                            }
                            .testTag("sample_template_${sample.id}"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sample.title.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${sample.subtitle} · ${sample.matcapPreset.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = SignalLime,
                            ) {
                                Text(
                                    text = "LOAD",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.onAccentLime,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            HardwarePagerBar(
                pageIndex = safePage,
                pageCount = pageCount,
                summary = "${samples.size} TEMPLATES",
                onPrev = { if (safePage > 0) samplePage = safePage - 1 },
                onNext = { if (safePage < pageCount - 1) samplePage = safePage + 1 },
            )
        } else {
            when (val state = projectsState) {
                is UiState.Loading -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
                        CircularProgressIndicator(color = palette.inkPrimary, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    }
                }
                is UiState.Error -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Text(state.message, style = MaterialTheme.typography.labelSmall, color = SignalCoral)
                    }
                }
                is UiState.Success -> {
                    val projects = state.data
                    val perPage = 2
                    val pageCount = ceil(projects.size / perPage.toFloat()).toInt().coerceAtLeast(1)
                    LaunchedEffect(projects.size, pageCount) {
                        if (scenePage >= pageCount) scenePage = (pageCount - 1).coerceAtLeast(0)
                    }
                    val safePage = scenePage.coerceIn(0, pageCount - 1)
                    val shown = projects.drop(safePage * perPage).take(perPage)

                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        shown.forEach { project ->
                            val isActive = project.id == activeProjectId
                            val fg = if (isActive) palette.onAccentLime else palette.inkPrimary
                            val subFg = if (isActive) palette.onAccentLime.copy(alpha = 0.80f) else palette.inkSecondary
                            val edited = formatSceneEditedLabel(project.updatedAt?.toDate()?.time)
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = if (isActive) SignalLime else palette.glassCard,
                                border = BorderStroke(1.dp, if (isActive) palette.activeOutline else palette.hairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable {
                                        menuProjectId = null
                                        onSelectProject(project.id)
                                    }
                                    .testTag("project_card_${project.id}"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 7.dp, end = 2.dp, top = 5.dp, bottom = 5.dp),
                                ) {
                                    SceneThumbnail(project = project, isActive = isActive)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = project.name.uppercase(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = fg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${project.objectCount} OBJ · ${project.parsedMatcapPreset().label.uppercase()}" +
                                                if (isActive) " · ACTIVE" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = subFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = edited,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = subFg,
                                            maxLines = 1,
                                            modifier = Modifier.testTag("project_edited_${project.id}"),
                                        )
                                    }
                                    Box {
                                        IconButton(
                                            onClick = {
                                                menuProjectId = if (menuProjectId == project.id) null else project.id
                                            },
                                            modifier = Modifier.testTag("project_more_${project.id}"),
                                        ) {
                                            Icon(
                                                Icons.Rounded.MoreVert,
                                                contentDescription = "Scene actions for ${project.name}",
                                                tint = fg,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuProjectId == project.id,
                                            onDismissRequest = { menuProjectId = null },
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Rename") },
                                                leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                                                modifier = Modifier.testTag("project_rename_${project.id}"),
                                                onClick = {
                                                    menuProjectId = null
                                                    renameTarget = project
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Duplicate") },
                                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                                modifier = Modifier.testTag("project_duplicate_${project.id}"),
                                                onClick = {
                                                    menuProjectId = null
                                                    viewModel.duplicateProject(project)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete", color = SignalCoral) },
                                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = SignalCoral) },
                                                modifier = Modifier.testTag("project_delete_${project.id}"),
                                                onClick = {
                                                    menuProjectId = null
                                                    deleteTarget = project
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HardwarePagerBar(
                        pageIndex = safePage,
                        pageCount = pageCount,
                        summary = "${projects.size} SCENE${if (projects.size == 1) "" else "S"}",
                        onPrev = { if (safePage > 0) scenePage = safePage - 1 },
                        onNext = { if (safePage < pageCount - 1) scenePage = safePage + 1 },
                    )
                }
            }
        }
    }

    renameTarget?.let { target ->
        var editedName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = palette.glassCard,
            title = { Text("Rename Scene", color = palette.inkPrimary) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { if (it.length <= 80) editedName = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameProject(target.id, editedName)
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = palette.glassCard,
            title = { Text("Delete scene?", color = palette.inkPrimary) },
            text = {
                Text(
                    text = "Delete \"${target.name}\" from this workspace? This cannot be undone.",
                    color = palette.inkSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTarget = null
                        viewModel.deleteProject(target)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCoral, contentColor = palette.inkPrimary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("confirm_delete_project_button"),
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SceneThumbnail(project: CadProject, isActive: Boolean) {
    val palette = LocalFormiaPalette.current
    val preset = project.parsedMatcapPreset()
    val tint = when (preset.category) {
        MatcapCategory.METALLIC -> palette.accentPeriwinkle
        MatcapCategory.CLAY -> SignalCoral
        MatcapCategory.RUBBER -> palette.inkSecondary
        MatcapCategory.CERAMIC -> AxisGreen
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = tint.copy(alpha = if (isActive) 0.22f else 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.55f)),
        modifier = Modifier
            .size(44.dp)
            .testTag("project_thumbnail_${project.id}"),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.ViewInAr,
                contentDescription = "Material finish icon: ${preset.label}",
                tint = if (isActive) palette.onAccentLime else tint,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

fun formatSceneEditedLabel(
    updatedAtMs: Long?,
    nowMs: Long = System.currentTimeMillis(),
): String {
    if (updatedAtMs == null) return "EDITED NEW"
    val minutes = ((nowMs - updatedAtMs).coerceAtLeast(0L)) / 60_000L
    return when {
        minutes < 1L -> "EDITED JUST NOW"
        minutes < 60L -> "EDITED ${minutes}M AGO"
        minutes < 1440L -> "EDITED ${minutes / 60L}H AGO"
        else -> "EDITED ${minutes / 1440L}D AGO"
    }
}

@Composable
private fun CloudAccountSection(
    isCloudMode: Boolean,
    userLabel: String,
    syncStatus: CloudSyncStatus,
    onSaveNow: () -> Unit,
    localSceneTransfer: LocalSceneTransfer?,
    onPendingCloudTransferChanged: (LocalSceneTransfer?) -> Unit,
) {
    val palette = LocalFormiaPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val signInConfigured = remember(context) { isGoogleSignInConfigured(context) }
    var isSigningIn by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showSignInChoice by remember { mutableStateOf(false) }
    var showSignOutGuard by remember { mutableStateOf(false) }
    var signOutAfterSave by remember { mutableStateOf(false) }
    var signOutError by remember { mutableStateOf<String?>(null) }

    val startSignIn: () -> Unit = {
        errorMessage = null
        isSigningIn = true
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { isSigningIn = false },
            onAuthError = { msg ->
                isSigningIn = false
                errorMessage = msg
                onPendingCloudTransferChanged(null)
            },
            scope = scope,
            onAuthCancelled = {
                isSigningIn = false
                onPendingCloudTransferChanged(null)
            },
        )
    }

    LaunchedEffect(syncStatus, signOutAfterSave) {
        if (!signOutAfterSave) return@LaunchedEffect
        when (syncStatus) {
            CloudSyncStatus.SYNCED, CloudSyncStatus.LOCAL_SAVED -> {
                signOutAfterSave = false
                showSignOutGuard = false
                signOut(credentialManager, scope)
            }
            CloudSyncStatus.ERROR -> {
                signOutAfterSave = false
                signOutError = "Save failed. Your cloud scene was not saved."
            }
            else -> Unit
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.glassCard,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = if (isCloudMode) AxisGreen else palette.inkSecondary,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = userLabel.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            isCloudMode -> "Firestore multi-device sync active"
                            signInConfigured -> "Local on-device storage · Optional Google Sign-In ready"
                            else -> "Local on-device storage (no google-services.json)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.labelSmall,
                    color = SignalCoral,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isCloudMode) {
                OutlinedButton(
                    onClick = {
                        signOutError = null
                        if (syncStatus == CloudSyncStatus.DIRTY ||
                            syncStatus == CloudSyncStatus.SAVING ||
                            syncStatus == CloudSyncStatus.ERROR
                        ) {
                            showSignOutGuard = true
                        } else {
                            signOut(credentialManager, scope)
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .testTag("sign_out_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, null, tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("SIGN OUT TO LOCAL", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                }
            } else {
                Button(
                    onClick = {
                        errorMessage = null
                        if (localSceneTransfer != null && localSceneTransfer.objects.isNotEmpty()) {
                            showSignInChoice = true
                        } else {
                            onPendingCloudTransferChanged(null)
                            startSignIn()
                        }
                    },
                    enabled = signInConfigured && !isSigningIn,
                    colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .testTag("google_sign_in_button"),
                ) {
                    if (isSigningIn) {
                        CircularProgressIndicator(color = palette.onAccentLime, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("SIGNING IN…", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    } else {
                        Text(
                            text = if (signInConfigured) "SIGN IN WITH GOOGLE" else "CLOUD SYNC UNCONFIGURED",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    if (showSignInChoice && localSceneTransfer != null) {
        SignInChoiceDialog(
            sceneName = localSceneTransfer.name,
            onUploadAndSignIn = {
                showSignInChoice = false
                onPendingCloudTransferChanged(localSceneTransfer)
                startSignIn()
            },
            onStartInCloud = {
                showSignInChoice = false
                onPendingCloudTransferChanged(null)
                startSignIn()
            },
            onKeepLocal = { showSignInChoice = false },
        )
    }

    if (showSignOutGuard) {
        SignOutGuardDialog(
            isSaving = signOutAfterSave || syncStatus == CloudSyncStatus.SAVING,
            errorMessage = signOutError,
            onSaveAndSignOut = {
                signOutError = null
                signOutAfterSave = true
                onSaveNow()
            },
            onSignOutAnyway = {
                signOutAfterSave = false
                showSignOutGuard = false
                signOut(credentialManager, scope)
            },
            onStay = {
                signOutAfterSave = false
                showSignOutGuard = false
                signOutError = null
            },
        )
    }
}

@Composable
private fun GuideAndCreditsSection(
    onJumpToTool: (CadTool) -> Unit,
) {
    val palette = LocalFormiaPalette.current
    var showCredits by remember { mutableStateOf(false) }
    var creditsPage by remember { mutableIntStateOf(0) }

    val credits = remember {
        listOf(
            Triple("Manifold 3.5.5", "Apache-2.0", "Offline WASM 3D CSG kernel"),
            Triple("Mapbox Earcut", "ISC", "2D polygon triangulation"),
            Triple("PolyBool", "MIT", "2D planar boolean regions"),
            Triple("JSCAD & Three.js", "MIT", "Lathe/extrude & STL schema"),
            Triple("JCSG", "BSD-2", "BSP triangle tree clipping"),
            Triple("Rubik / JetBrains Mono", "OFL 1.1", "Rounded studio & tabular typography"),
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            HardwareSegmentChip(
                label = "GESTURES & KEYS",
                selected = !showCredits,
                onClick = { showCredits = false },
                modifier = Modifier.weight(1f),
            )
            HardwareSegmentChip(
                label = "OPEN SOURCE",
                selected = showCredits,
                tag = "oss_licenses_button",
                onClick = { showCredits = true },
                modifier = Modifier.weight(1f),
            )
        }

        if (!showCredits) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                    GuideMiniCard("1F ORBIT & TAP", "Drag to orbit · Tap to select", CadTool.SELECT, onJumpToTool, Modifier.weight(1f))
                    GuideMiniCard("2× TAP FACE", "Snap 2D grid flush to face", CadTool.SKETCH_POLYLINE, onJumpToTool, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                    GuideMiniCard("PINCH & 2F PAN", "Zoom & pan camera smoothly", CadTool.EXTRUDE, onJumpToTool, Modifier.weight(1f))
                    GuideMiniCard("LOFT · SWEEP · SEC", "1/3/7/0 views · X/M/V/U/Y keys", CadTool.REVOLVE, onJumpToTool, Modifier.weight(1f))
                }
            }
        } else {
            val perPage = 2
            val pageCount = ceil(credits.size / perPage.toFloat()).toInt().coerceAtLeast(1)
            val safePage = creditsPage.coerceIn(0, pageCount - 1)
            val shown = credits.drop(safePage * perPage).take(perPage)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                shown.forEach { (name, license, desc) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.glassCard,
                        border = BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                                Text(desc, style = MaterialTheme.typography.labelSmall, color = palette.inkSecondary, maxLines = 1)
                            }
                            Text(license, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = palette.accentPeriwinkle)
                        }
                    }
                }
            }
            HardwarePagerBar(
                pageIndex = safePage,
                pageCount = pageCount,
                summary = "${credits.size} PACKAGES",
                onPrev = { if (safePage > 0) creditsPage = safePage - 1 },
                onNext = { if (safePage < pageCount - 1) creditsPage = safePage + 1 },
            )
        }
    }
}

@Composable
private fun GuideMiniCard(
    title: String,
    desc: String,
    tool: CadTool,
    onJump: (CadTool) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.glassCard,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onJump(tool) },
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = palette.inkPrimary, maxLines = 1)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = palette.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
