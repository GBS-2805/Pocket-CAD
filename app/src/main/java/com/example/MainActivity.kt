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
import com.example.ui.CadViewportScreen
import com.example.ui.theme.FormiaTheme
import com.example.ui.theme.HardwareCard
import com.example.ui.theme.HardwareField
import com.example.ui.theme.HardwareOutline
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SignalLime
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
        enableEdgeToEdge()
        setContent {
            FormiaTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation(auth: FirebaseAuth? = null) {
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
            )
        }
    } else {
        key("local_${LocalCadProjectStore.LOCAL_USER_ID}") {
            SingleScreenWorkbenchHost(
                currentUserId = LocalCadProjectStore.LOCAL_USER_ID,
                isCloudMode = false,
                userLabel = "Local · On-Device",
            )
        }
    }
}

@Composable
private fun SingleScreenWorkbenchHost(
    currentUserId: String,
    isCloudMode: Boolean,
    userLabel: String,
) {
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
                .background(HardwareField)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            when (val state = projectsState) {
                is UiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, HardwareOutline),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(18.dp),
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
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = HardwareCard,
                        border = BorderStroke(1.dp, HardwareOutline),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SignalLime,
                                border = BorderStroke(1.dp, HardwareOutline),
                            ) {
                                Text(
                                    text = "FORMIA · CAD 01",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = InkPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            CircularProgressIndicator(
                                color = InkPrimary,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "INITIALIZING VIEWFINDER…",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSecondary,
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
                onSelectProject = { nextId -> activeProjectId = nextId },
            )
        }
    }
}
