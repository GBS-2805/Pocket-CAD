package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.data.CadProjectRepository
import com.example.data.CadProjectStore
import com.example.data.LocalCadProjectStore
import com.example.data.LocalDraftStore
import com.example.data.LocalSceneTransfer
import com.example.data.SharedPrefsLastProjectPreferences
import com.example.data.SharedPrefsStudioThemePreferences
import com.example.ui.CadViewportScreen
import com.example.ui.FrostedIslandSurface
import com.example.ui.StarterChoiceScreen
import com.example.ui.theme.FormiaTheme
import com.example.ui.theme.LocalFormiaPalette
import com.example.viewmodel.CadEditorViewModel
import com.example.viewmodel.ProjectsViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.flowOf

internal fun ensureFirebaseInitialized(context: Context): Boolean {
    val appContext = context.applicationContext
    if (FirebaseApp.getApps(appContext).isNotEmpty()) return true
    val initialized = runCatching { FirebaseApp.initializeApp(appContext) }.getOrNull()
    return initialized != null && FirebaseApp.getApps(appContext).isNotEmpty()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureFirebaseInitialized(this)
        val themePrefs = SharedPrefsStudioThemePreferences(this)
        enableEdgeToEdge()
        setContent {
            var isDarkStudio by rememberSaveable { mutableStateOf(themePrefs.isDarkStudio()) }
            FormiaTheme(darkTheme = isDarkStudio) {
                AppNavigation(
                    isDarkStudio = isDarkStudio,
                    onToggleDarkStudio = {
                        val next = !isDarkStudio
                        isDarkStudio = next
                        themePrefs.setDarkStudio(next)
                    },
                )
            }
        }
    }
}

@Composable
fun AppNavigation(
    auth: FirebaseAuth? = null,
    isDarkStudio: Boolean = false,
    onToggleDarkStudio: () -> Unit = {},
) {
    val context = LocalContext.current
    val resolvedAuth = remember(auth, context) {
        auth ?: runCatching {
            if (ensureFirebaseInitialized(context)) Firebase.auth else null
        }.getOrNull()
    }

    val currentUser by (resolvedAuth?.authStateFlow() ?: flowOf(null))
        .collectAsStateWithLifecycle(initialValue = resolvedAuth?.currentUser)
    val user = currentUser

    // Lives above the workspace switch so an upload request survives sign-in.
    var pendingCloudTransfer by remember { mutableStateOf<LocalSceneTransfer?>(null) }

    if (user != null) {
        val label = user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Designer"
        key("cloud_${user.uid}") {
            SingleScreenWorkbenchHost(
                currentUserId = user.uid,
                isCloudMode = true,
                userLabel = label,
                isDarkStudio = isDarkStudio,
                onToggleDarkStudio = onToggleDarkStudio,
                pendingCloudTransfer = pendingCloudTransfer,
                onClearPendingCloudTransfer = { pendingCloudTransfer = null },
            )
        }
    } else {
        key("local_${LocalCadProjectStore.LOCAL_USER_ID}") {
            SingleScreenWorkbenchHost(
                currentUserId = LocalCadProjectStore.LOCAL_USER_ID,
                isCloudMode = false,
                userLabel = "Local · On-Device",
                isDarkStudio = isDarkStudio,
                onToggleDarkStudio = onToggleDarkStudio,
                onPendingCloudTransferChanged = { pendingCloudTransfer = it },
            )
        }
    }
}

@Composable
private fun SingleScreenWorkbenchHost(
    currentUserId: String,
    isCloudMode: Boolean,
    userLabel: String,
    isDarkStudio: Boolean,
    onToggleDarkStudio: () -> Unit,
    pendingCloudTransfer: LocalSceneTransfer? = null,
    onClearPendingCloudTransfer: () -> Unit = {},
    onPendingCloudTransferChanged: (LocalSceneTransfer?) -> Unit = {},
) {
    val palette = LocalFormiaPalette.current
    val context = LocalContext.current
    val lastProjectPrefs = remember(context) { SharedPrefsLastProjectPreferences(context) }
    val workspaceKey = "${if (isCloudMode) "cloud" else "local"}_$currentUserId"
    var activeProjectId by rememberSaveable(isCloudMode, currentUserId) { mutableStateOf<String?>(null) }
    var autoImportOnOpen by rememberSaveable(isCloudMode, currentUserId) { mutableStateOf(false) }
    var transferImportInProgress by remember { mutableStateOf(false) }
    var transferNotice by remember { mutableStateOf<String?>(null) }

    val projectsViewModel: ProjectsViewModel = viewModel(
        key = "projects_${isCloudMode}_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val draftStore = LocalDraftStore(app.applicationContext)
                val store: CadProjectStore = if (isCloudMode) {
                    val dbId = app.getString(R.string.firestore_database_id)
                    CadProjectRepository(FirebaseFirestore.getInstance(dbId))
                } else {
                    LocalCadProjectStore(draftStore)
                }
                ProjectsViewModel(
                    repository = store,
                    currentUserId = currentUserId,
                    localDraftStore = draftStore,
                )
            }
        },
    )

    val projectsState by projectsViewModel.projectsState.collectAsStateWithLifecycle()
    val isCreating by projectsViewModel.isCreating.collectAsStateWithLifecycle()
    val statusMessage by projectsViewModel.statusMessage.collectAsStateWithLifecycle()

    LaunchedEffect(activeProjectId, workspaceKey) {
        val id = activeProjectId
        if (id != null) lastProjectPrefs.setLastProjectId(workspaceKey, id)
    }

    LaunchedEffect(activeProjectId) {
        if (activeProjectId == null) projectsViewModel.clearStatusMessage()
    }

    // Import a local scene into cloud only after sign-in, when the cloud user id exists.
    LaunchedEffect(projectsState, pendingCloudTransfer, isCloudMode) {
        if (!isCloudMode) return@LaunchedEffect
        val transfer = pendingCloudTransfer ?: return@LaunchedEffect
        val state = projectsState
        if (state !is UiState.Success || transferImportInProgress) return@LaunchedEffect
        transferImportInProgress = true
        projectsViewModel.importLocalScene(transfer) { result ->
            transferImportInProgress = false
            onClearPendingCloudTransfer()
            result.onSuccess { createdId ->
                activeProjectId = createdId
                transferNotice = "Uploaded \"${transfer.name}\" to cloud. The local copy stays on this device."
            }.onFailure { err ->
                transferNotice = "Upload failed: ${err.localizedMessage ?: "Could not save to cloud"}. " +
                    "Your scene stays on this device."
            }
        }
    }

    // Open the last used scene, or let the user choose how to start an empty workspace.
    LaunchedEffect(projectsState, pendingCloudTransfer, transferImportInProgress) {
        when (val state = projectsState) {
            is UiState.Success -> {
                val list = state.data
                val validIds = list.mapTo(HashSet(list.size)) { it.id }
                val currentId = activeProjectId
                if (currentId == null || currentId !in validIds) {
                    if (pendingCloudTransfer != null || transferImportInProgress) return@LaunchedEffect
                    if (list.isNotEmpty()) {
                        val storedId = lastProjectPrefs.getLastProjectId(workspaceKey)
                        activeProjectId = if (storedId != null && storedId in validIds) storedId else list.first().id
                    }
                }
            }
            else -> Unit
        }
    }

    val projectId = activeProjectId
    if (projectId == null) {
        val importingTransfer = isCloudMode && (pendingCloudTransfer != null || transferImportInProgress)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(palette.canvas)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            when (val state = projectsState) {
                is UiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(20.dp),
                        ) {
                            Text(
                                text = "WORKSPACE INIT ERROR",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    if (state.data.isEmpty() && !importingTransfer) {
                        StarterChoiceScreen(
                            isCreating = isCreating,
                            errorMessage = transferNotice ?: statusMessage,
                            onBlank = {
                                projectsViewModel.createBlankProject("Untitled Scene") { createdId ->
                                    activeProjectId = createdId
                                }
                            },
                            onSample = {
                                projectsViewModel.createStarterProject { createdId ->
                                    activeProjectId = createdId
                                }
                            },
                            onImport = {
                                projectsViewModel.createBlankProject("Imported Model") { createdId ->
                                    autoImportOnOpen = true
                                    activeProjectId = createdId
                                }
                            },
                        )
                    } else {
                        WorkspaceLoadingCard(
                            palette = palette,
                            label = if (importingTransfer) "UPLOADING SCENE…" else "INITIALIZING VIEWFINDER…",
                        )
                    }
                }
                else -> {
                    WorkspaceLoadingCard(
                        palette = palette,
                        label = if (importingTransfer) "UPLOADING SCENE…" else "INITIALIZING VIEWFINDER…",
                    )
                }
            }
        }
    } else {
        key(isCloudMode, currentUserId, projectId) {
            val editorViewModel: CadEditorViewModel = viewModel(
                key = "editor_${isCloudMode}_${currentUserId}_$projectId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val draftStore = LocalDraftStore(app.applicationContext)
                        val store: CadProjectStore = if (isCloudMode) {
                            val dbId = app.getString(R.string.firestore_database_id)
                            CadProjectRepository(FirebaseFirestore.getInstance(dbId))
                        } else {
                            LocalCadProjectStore(draftStore)
                        }
                        CadEditorViewModel(
                            repository = store,
                            currentUserId = currentUserId,
                            projectId = projectId,
                            localDraftStore = draftStore,
                        )
                    }
                },
            )
            CadViewportScreen(
                viewModel = editorViewModel,
                projectsViewModel = projectsViewModel,
                activeProjectId = projectId,
                isCloudMode = isCloudMode,
                userLabel = userLabel,
                isDarkStudio = isDarkStudio,
                onToggleDarkStudio = onToggleDarkStudio,
                onSelectProject = { nextId -> activeProjectId = nextId },
                autoStartImport = autoImportOnOpen,
                onAutoStartImportConsumed = { autoImportOnOpen = false },
                transferNotice = transferNotice,
                onTransferNoticeShown = { transferNotice = null },
                onPendingCloudTransferChanged = onPendingCloudTransferChanged,
            )
        }
    }
}

@Composable
private fun WorkspaceLoadingCard(
    palette: com.example.ui.theme.FormiaStudioPalette,
    label: String,
) {
    FrostedIslandSurface(cornerRadius = 18.dp, elevated = true) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.accentLime,
            ) {
                Text(
                    text = "01 — FORMIA",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.onAccentLime,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            CircularProgressIndicator(
                color = palette.inkPrimary,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(26.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = palette.inkSecondary,
            )
        }
    }
}
