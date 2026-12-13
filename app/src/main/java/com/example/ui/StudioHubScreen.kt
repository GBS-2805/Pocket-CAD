package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.auth.signOut
import com.example.cad.CadCamera
import com.example.cad.CadViewportRenderer.renderScene
import com.example.cad.MeshBuilder
import com.example.cad.Vec3
import com.example.data.CadProject
import com.example.data.StarterScenes
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.StudioCarbon
import com.example.ui.theme.StudioElevated
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextSecondary
import com.example.viewmodel.CadTool
import com.example.viewmodel.ProjectsViewModel
import com.example.viewmodel.TransformAxis
import com.example.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun StudioHubScreen(
    viewModel: ProjectsViewModel,
    isCloudMode: Boolean = false,
    userLabel: String = stringResource(R.string.hub_local_workspace),
    onSignInClick: () -> Unit = {},
    onOpenProject: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val isCreating by viewModel.isCreating.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showOssLicenses by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<CadProject?>(null) }
    var deleteTarget by remember { mutableStateOf<CadProject?>(null) }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = ElectricCyan,
                contentColor = Color(0xFF041318),
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.hub_new_project), fontWeight = FontWeight.Bold) },
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("new_scene_fab"),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            // Top Studio Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0D111A),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                    modifier = Modifier.size(42.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_formia_foreground_1797051933865),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.hub_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = userLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioCarbon,
                    border = BorderStroke(1.dp, StudioOutline),
                ) {
                    IconButton(
                        onClick = { showOssLicenses = true },
                        modifier = Modifier.testTag("oss_licenses_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = stringResource(R.string.cd_oss_licenses),
                            tint = ElectricCyan,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (isCloudMode) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StudioCarbon,
                        border = BorderStroke(1.dp, StudioOutline),
                    ) {
                        IconButton(
                            onClick = { signOut(credentialManager, scope) },
                            modifier = Modifier.testTag("sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = stringResource(R.string.cd_sign_out),
                                tint = StudioTextSecondary,
                            )
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = onSignInClick,
                        border = BorderStroke(1.dp, StudioOutline),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("optional_sign_in_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = stringResource(R.string.cd_optional_sign_in),
                            tint = StudioTextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_optional_sign_in),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Search Input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                placeholder = {
                    Text("Search CAD scenes...", color = StudioTextMuted)
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = StudioTextSecondary)
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = StudioCarbon,
                    unfocusedContainerColor = StudioCarbon,
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = StudioOutline,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_projects_input"),
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Quick launch templates bar
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = { viewModel.createStarterProject(onOpenProject) },
                    enabled = !isCreating,
                    border = BorderStroke(1.dp, PrecisionAmber.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("starter_bracket_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = PrecisionAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Starter Assembly",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                OutlinedButton(
                    onClick = { showCreateDialog = true },
                    enabled = !isCreating,
                    border = BorderStroke(1.dp, StudioOutline),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("blank_canvas_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ViewInAr,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Blank Studio",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "CURATED SAMPLE SCENES",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(StarterScenes.curatedSamples, key = { it.id }) { sample ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = StudioCarbon,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier
                            .width(210.dp)
                            .clickable(enabled = !isCreating) {
                                viewModel.createFromSampleTemplate(sample, onOpenProject)
                            }
                            .testTag("sample_template_${sample.id}"),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = sample.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = ElectricCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = sample.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Matcap · ${sample.matcapPreset.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = PrecisionAmber,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            when (val state = projectsState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ElectricCyan)
                    }
                }
                is UiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.padding(16.dp),
                        ) {
                            Text(
                                text = state.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(20.dp),
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    val filtered = remember(state.data, searchQuery) {
                        if (searchQuery.isBlank()) state.data
                        else state.data.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
                    }

                    if (filtered.isEmpty()) {
                        EmptyHubState(
                            hasSearch = searchQuery.isNotBlank(),
                            isCreating = isCreating,
                            onCreateStarter = { viewModel.createStarterProject(onOpenProject) },
                            onCreateBlank = { showCreateDialog = true },
                        )
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val columns = when {
                                maxWidth >= 960.dp -> 3
                                maxWidth >= 600.dp -> 2
                                else -> 1
                            }
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 96.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(filtered, key = { it.id }) { project ->
                                    ProjectCard(
                                        project = project,
                                        onOpen = { onOpenProject(project.id) },
                                        onRename = { renameTarget = project },
                                        onDuplicate = { viewModel.duplicateProject(project) },
                                        onDelete = { deleteTarget = project },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var newName by remember { mutableStateOf("Concept Solid") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = StudioElevated,
            title = { Text("New CAD Scene") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { if (it.length <= 80) newName = it },
                    label = { Text("Scene Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDialog = false
                        viewModel.createBlankProject(newName, onOpenProject)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = Color(0xFF041318),
                    ),
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    renameTarget?.let { target ->
        var editedName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioElevated,
            title = { Text("Rename Scene") },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { if (it.length <= 80) editedName = it },
                    label = { Text("Scene Name") },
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = Color(0xFF041318),
                    ),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = StudioElevated,
            title = { Text("Delete CAD Scene?") },
            text = {
                Text(
                    text = "Permanently delete \"${target.name}\" (${target.objectCount} objects)? This action cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioTextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteProject(target)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("confirm_delete_project_button"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showOssLicenses) {
        OssLicensesDialog(onDismiss = { showOssLicenses = false })
    }
}

@Composable
private fun OssLicensesDialog(onDismiss: () -> Unit) {
    val credits = remember {
        listOf(
            Triple("Formia Geometry Kernel", "Kotlin", "Deterministic BSP/CSG boolean solver, sweeps, lofts & lathes"),
            Triple("Mapbox Earcut", "ISC License", "2D polygon-with-holes ear-clipping triangulation"),
            Triple("PolyBool", "MIT License", "2D planar boolean regions (Union, Diff, Intersect)"),
            Triple("JSCAD Modeling", "MIT License", "Parametric revolve lathe & extrusion kernel math"),
            Triple("Three.js", "MIT License", "Bishop parallel-transport frames & binary STL schema"),
            Triple("JCSG", "BSD-2-Clause", "BSP triangle tree clipping & CSG solver"),
            Triple("Space Grotesk & JetBrains Mono", "SIL OFL 1.1", "Bundled CAD studio & tabular numeric typography"),
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioElevated,
        title = { Text("Open Source Credits & Licenses") },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(300.dp),
            ) {
                items(credits) { (name, license, desc) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StudioCarbon,
                        border = BorderStroke(1.dp, StudioOutline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(name, style = MaterialTheme.typography.labelLarge, color = ElectricCyan)
                                Text(license, style = MaterialTheme.typography.labelSmall, color = PrecisionAmber)
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(desc, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun ProjectCard(
    project: CadProject,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val hasInlineObjects = project.objects.isNotEmpty()
    val parsedObjects = remember(project.objects) {
        if (hasInlineObjects) project.parsedObjects() else emptyList()
    }
    val previewMeshes = remember(parsedObjects) {
        if (parsedObjects.isNotEmpty()) parsedObjects.associate { it.objId to MeshBuilder.buildMesh(it) }
        else emptyMap()
    }
    val previewCamera = remember {
        CadCamera(
            yawDeg = 38f,
            pitchDeg = 26f,
            distance = 8.4f,
            target = Vec3(0f, 0.55f, 0f),
            orthographic = false,
        )
    }
    val dateText = remember(project.updatedAt, project.createdAt) {
        val ts = project.updatedAt ?: project.createdAt
        if (ts == null) "Just now"
        else SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(ts.toDate())
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioCarbon,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("project_card_${project.id}"),
    ) {
        Column {
            // CAD studio thumbnail (inline legacy preview OR fast GPU-free studio grid for chunked cloud scenes)
            val matcapPreset = remember(project.matcapPreset) { project.parsedMatcapPreset() }
            val shadingMode = remember(project.shadingMode) { project.parsedShadingMode() }
            val matcapSphere = remember(matcapPreset) {
                com.example.cad.CadMatcapShader.sphereBitmap(matcapPreset, sizePx = 88)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
            ) {
                if (hasInlineObjects) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        renderScene(
                            camera = previewCamera,
                            objects = parsedObjects,
                            meshes = previewMeshes,
                            selectedIds = emptyList(),
                            shadingMode = shadingMode,
                            matcapPreset = matcapPreset,
                            activeTool = CadTool.SELECT,
                            activeAxis = TransformAxis.Y,
                            sketchPlane = com.example.data.SketchPlane.XZ,
                            draftSketchPoints = emptyList(),
                            dragSketchStart = null,
                            dragSketchEnd = null,
                        )
                    }
                } else {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(StudioObsidian),
                    ) {
                        val cols = 8
                        val rows = 5
                        val stepX = size.width / cols
                        val stepY = size.height / rows
                        val lineCol = StudioOutline.copy(alpha = 0.45f)
                        for (c in 1 until cols) {
                            val x = c * stepX
                            drawLine(
                                color = lineCol,
                                start = androidx.compose.ui.geometry.Offset(x, 0f),
                                end = androidx.compose.ui.geometry.Offset(x, size.height),
                                strokeWidth = 1f,
                            )
                        }
                        for (r in 1 until rows) {
                            val y = r * stepY
                            drawLine(
                                color = lineCol,
                                start = androidx.compose.ui.geometry.Offset(0f, y),
                                end = androidx.compose.ui.geometry.Offset(size.width, y),
                                strokeWidth = 1f,
                            )
                        }
                        drawCircle(
                            color = ElectricCyan.copy(alpha = 0.14f),
                            radius = size.minDimension * 0.34f,
                            center = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.52f),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.align(Alignment.Center),
                    ) {
                        Image(
                            bitmap = matcapSphere,
                            contentDescription = null,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape),
                        )
                        Column {
                            Text(
                                text = matcapPreset.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = when {
                                    project.chunkCount > 0 ->
                                        "Cloud Geometry · ${project.chunkCount} chunk${if (project.chunkCount == 1) "" else "s"}"
                                    project.objectCount > 0L ->
                                        "On-Device Scene · ${project.objectCount} obj"
                                    else -> "Empty Studio"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = PrecisionAmber,
                            )
                        }
                    }
                }

                // Shading mode badge
                Surface(
                    shape = CircleShape,
                    color = StudioObsidian.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, StudioOutline),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                ) {
                    Text(
                        text = shadingMode.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = StudioTextSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${project.objectCount} objects  ·  $dateText",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary,
                        )
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Project options",
                            tint = StudioTextSecondary,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = StudioElevated,
                    ) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                            onClick = {
                                menuExpanded = false
                                onDuplicate()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    null,
                                    tint = MaterialTheme.colorScheme.error,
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
}

@Composable
private fun EmptyHubState(
    hasSearch: Boolean,
    isCreating: Boolean,
    onCreateStarter: () -> Unit,
    onCreateBlank: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = StudioCarbon,
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ViewInAr,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = if (hasSearch) "No matching CAD scenes" else stringResource(R.string.hub_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (hasSearch) "Try a different scene name or clear your search filter." else stringResource(R.string.hub_empty_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioTextSecondary,
                )
                if (!hasSearch) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = onCreateStarter,
                        enabled = !isCreating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = Color(0xFF041318),
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Text(stringResource(R.string.hub_starter_bracket), fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onCreateBlank,
                        enabled = !isCreating,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Text(stringResource(R.string.hub_blank_canvas))
                    }
                }
            }
        }
    }
}
