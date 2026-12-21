package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CadObjectDescriptor
import com.example.data.CadProject
import com.example.data.CadProjectStore
import com.example.data.CuratedSampleTemplate
import com.example.data.LocalDraftStore
import com.example.data.LocalSceneTransfer
import com.example.data.MatcapPreset
import com.example.data.ShadingMode
import com.example.data.StarterScenes
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

class ProjectsViewModel(
    private val repository: CadProjectStore,
    private val currentUserId: String,
    private val localDraftStore: LocalDraftStore? = null,
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isCreating = MutableStateFlow(false)
    val isCreating: StateFlow<Boolean> = _isCreating.asStateFlow()

    val projectsState: StateFlow<UiState<List<CadProject>>> =
        repository.observeProjects(currentUserId)
            .map<List<CadProject>, UiState<List<CadProject>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing projects", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load CAD projects"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun createBlankProject(name: String, onOpened: (String) -> Unit) {
        createProjectInternal(
            name = name.trim().ifBlank { "Untitled Scene" },
            objects = emptyList(),
            onOpened = onOpened,
        )
    }

    fun createStarterProject(onOpened: (String) -> Unit) {
        createProjectInternal(
            name = "Chamfered Mount",
            objects = StarterScenes.chamferedBracketObjects(),
            onOpened = onOpened,
        )
    }

    fun createFromSampleTemplate(template: CuratedSampleTemplate, onOpened: (String) -> Unit) {
        createProjectInternal(
            name = template.title,
            matcapPreset = template.matcapPreset,
            objects = template.objectsBuilder(),
            onOpened = onOpened,
        )
    }

    fun createImportedProject(
        fileName: String,
        objects: List<CadObjectDescriptor>,
        onOpened: (String) -> Unit,
    ) {
        val baseName = fileName.substringBeforeLast('.').trim().ifBlank { "Imported Mesh" }
        createProjectInternal(
            name = baseName.take(80),
            objects = objects,
            onOpened = onOpened,
        )
    }

    /** Creates a cloud copy of the local scene after sign-in. */
    fun importLocalScene(
        transfer: LocalSceneTransfer,
        onFinished: (Result<String>) -> Unit,
    ) {
        if (_isCreating.value) {
            onFinished(Result.failure(IllegalStateException("Another scene is being created")))
            return
        }
        _isCreating.value = true
        _statusMessage.value = null
        viewModelScope.launch {
            val result = repository.createProject(
                userId = currentUserId,
                name = transfer.name.trim().take(80).ifBlank { "Imported Scene" },
                shadingMode = transfer.shadingMode,
                matcapPreset = transfer.matcapPreset,
                gridSnap = transfer.gridSnap,
                orthographic = transfer.orthographic,
                objects = transfer.objects,
            )
            _isCreating.value = false
            if (result.isFailure) {
                _statusMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Could not upload scene"
            }
            onFinished(result)
        }
    }

    private fun createProjectInternal(
        name: String,
        matcapPreset: MatcapPreset = MatcapPreset.TITANIUM,
        objects: List<CadObjectDescriptor>,
        onOpened: (String) -> Unit,
    ) {
        if (_isCreating.value) return
        _isCreating.value = true
        _statusMessage.value = null
        viewModelScope.launch {
            val result = repository.createProject(
                userId = currentUserId,
                name = name,
                shadingMode = ShadingMode.MATCAP,
                matcapPreset = matcapPreset,
                gridSnap = true,
                orthographic = false,
                objects = objects,
            )
            _isCreating.value = false
            result.onSuccess { newId ->
                onOpened(newId)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Could not create scene"
            }
        }
    }

    fun renameProject(projectId: String, newName: String) {
        val safe = newName.trim()
        if (safe.isEmpty()) {
            _statusMessage.value = "Project name cannot be empty"
            return
        }
        viewModelScope.launch {
            repository.renameProject(currentUserId, projectId, safe)
                .onFailure { err ->
                    _statusMessage.value = err.localizedMessage ?: "Rename failed"
                }
        }
    }

    fun duplicateProject(source: CadProject) {
        viewModelScope.launch {
            repository.duplicateProject(currentUserId, source)
                .onSuccess {
                    _statusMessage.value = "Duplicated \"${source.name}\""
                }
                .onFailure { err ->
                    _statusMessage.value = err.localizedMessage ?: "Duplicate failed"
                }
        }
    }

    fun deleteProject(project: CadProject) {
        viewModelScope.launch {
            repository.deleteProject(currentUserId, project.id)
                .onSuccess {
                    localDraftStore?.deleteDraft(currentUserId, project.id)
                    _statusMessage.value = "Deleted \"${project.name}\""
                }
                .onFailure { err ->
                    _statusMessage.value = err.localizedMessage ?: "Delete failed"
                }
        }
    }

    private companion object {
        const val TAG = "ProjectsVM"
    }
}
