package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.example.ui.theme.FormiaTheme
import com.example.viewmodel.CadEditorViewModel
import com.example.viewmodel.ProjectsViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FormiaTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)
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
