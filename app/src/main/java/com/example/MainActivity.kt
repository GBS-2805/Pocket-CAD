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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import com.example.ui.AuthScreen
import com.example.ui.CadViewportScreen
import com.example.ui.StudioHubScreen
import com.example.ui.theme.FormiaTheme
import com.example.viewmodel.CadEditorViewModel
import com.example.viewmodel.ProjectsViewModel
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

    var showOptionalAuthScreen by rememberSaveable { mutableStateOf(false) }

    if (showOptionalAuthScreen && user == null) {
        AuthScreen(
            onAuthSuccess = { showOptionalAuthScreen = false },
            onContinueLocally = { showOptionalAuthScreen = false },
        )
    } else if (user != null) {
        val label = user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Designer"
        key("cloud_${user.uid}") {
            StudioWorkspaceFlow(
                currentUserId = user.uid,
                isCloudMode = true,
                userLabel = label,
                onSignInClick = {},
            )
        }
    } else {
        key("local_${LocalCadProjectStore.LOCAL_USER_ID}") {
            StudioWorkspaceFlow(
                currentUserId = LocalCadProjectStore.LOCAL_USER_ID,
                isCloudMode = false,
                userLabel = "Local Workspace · On-device",
                onSignInClick = { showOptionalAuthScreen = true },
            )
        }
    }
}

@Composable
private fun StudioWorkspaceFlow(
    currentUserId: String,
    isCloudMode: Boolean,
    userLabel: String,
    onSignInClick: () -> Unit,
) {
    var activeProjectId by rememberSaveable(isCloudMode, currentUserId) { mutableStateOf<String?>(null) }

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

    val projectId = activeProjectId
    if (projectId == null) {
        StudioHubScreen(
            viewModel = projectsViewModel,
            isCloudMode = isCloudMode,
            userLabel = userLabel,
            onSignInClick = onSignInClick,
            onOpenProject = { openedId -> activeProjectId = openedId },
        )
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
                onNavigateBack = { activeProjectId = null },
            )
        }
    }
}
