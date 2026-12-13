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
import com.example.data.LocalDraftStore
import com.example.ui.AuthScreen
import com.example.ui.CadViewportScreen
import com.example.ui.StudioHubScreen
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.FormiaTheme
import com.example.ui.theme.PrecisionAmber
import com.example.ui.theme.StudioCarbon
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioTextSecondary
import com.example.viewmodel.CadEditorViewModel
import com.example.viewmodel.ProjectsViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

internal fun ensureFirebaseInitialized(context: Context): Boolean {
    val appContext = context.applicationContext
    if (FirebaseApp.getApps(appContext).isNotEmpty()) return true
    val initialized = runCatching { FirebaseApp.initializeApp(appContext) }.getOrNull()
    return initialized != null && FirebaseApp.getApps(appContext).isNotEmpty()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val firebaseReady = ensureFirebaseInitialized(this)
        enableEdgeToEdge()
        setContent {
            FormiaTheme {
                if (firebaseReady) {
                    AppNavigation()
                } else {
                    FirebaseNotConfiguredScreen()
                }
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
    if (resolvedAuth == null) {
        FirebaseNotConfiguredScreen()
        return
    }

    val currentUser by resolvedAuth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = resolvedAuth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedStudioFlow(currentUserId = user.uid)
        }
    }
}

@Composable
private fun FirebaseNotConfiguredScreen() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(StudioObsidian)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
            .testTag("firebase_not_configured_screen"),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = StudioCarbon,
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = "Firebase configuration missing",
                    tint = PrecisionAmber,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = "Firebase Is Not Configured",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "This debug build does not include a Firebase configuration. Google Sign-In and cloud Firestore storage require adding app/google-services.json for application ID com.aistudio.formiacad.kqxrmv and rebuilding the app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioTextSecondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Developer setup: download google-services.json from Firebase Console, place it at app/google-services.json, and run ./gradlew :app:assembleDebug.",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan,
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedStudioFlow(currentUserId: String) {
    var activeProjectId by rememberSaveable(currentUserId) { mutableStateOf<String?>(null) }

    val projectsViewModel: ProjectsViewModel = viewModel(
        key = "projects_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                ProjectsViewModel(
                    repository = CadProjectRepository(db),
                    currentUserId = currentUserId,
                    localDraftStore = LocalDraftStore(app.applicationContext),
                )
            }
        },
    )

    val projectId = activeProjectId
    if (projectId == null) {
        StudioHubScreen(
            viewModel = projectsViewModel,
            onOpenProject = { openedId -> activeProjectId = openedId },
        )
    } else {
        key(projectId) {
            val editorViewModel: CadEditorViewModel = viewModel(
                key = "editor_${currentUserId}_$projectId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(dbId)
                        CadEditorViewModel(
                            repository = CadProjectRepository(db),
                            currentUserId = currentUserId,
                            projectId = projectId,
                            localDraftStore = LocalDraftStore(app.applicationContext),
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
