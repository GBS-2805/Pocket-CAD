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
import com.example.data.SharedPrefsStudioThemePreferences
import com.example.ui.CadViewportScreen
import com.example.ui.FrostedIslandSurface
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
) {
    val palette = LocalFormiaPalette.current
    var activeProjectId by rememberSaveable(isCloudMode, currentUserId) { mutableStateOf<String?>(null) }
    var autoCreatedStarter by rememberSaveable(isCloudMode, currentUserId) { mutableStateOf(false) }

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

    // Ensure the single workbench screen always opens directly into an active CAD scene.
    LaunchedEffect(projectsState) {
        when (val state = projectsState) {
            is UiState.Success -> {
                val list = state.data
                val validIds = list.mapTo(HashSet(list.size)) { it.id }
                val currentId = activeProjectId
                if (currentId == null || currentId !in validIds) {
                    if (list.isNotEmpty()) {
                        activeProjectId = list.first().id
                    } else if (!autoCreatedStarter) {
                        autoCreatedStarter = true
                        projectsViewModel.createStarterProject { createdId ->
                            activeProjectId = createdId
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    val projectId = activeProjectId
    if (projectId == null) {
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
                else -> {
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
                                text = "INITIALIZING VIEWFINDER…",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.inkSecondary,
                            )
                        }
                    }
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
            )
        }
    }
}
