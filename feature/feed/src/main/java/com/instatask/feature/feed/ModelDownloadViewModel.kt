package com.instatask.feature.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.instatask.core.ai.ModelArtifactManager
import com.instatask.core.ai.ModelArtifactState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class ModelDownloadViewModel @Inject constructor(
    private val artifactManager: ModelArtifactManager,
) : ViewModel() {
    val state: StateFlow<ModelArtifactState> = artifactManager.state

    fun download() {
        viewModelScope.launch {
            runCatching { artifactManager.download() }
        }
    }
}
