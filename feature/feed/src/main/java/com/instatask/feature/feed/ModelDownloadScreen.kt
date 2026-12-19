package com.instatask.feature.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.instatask.core.ai.ModelArtifactStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelDownloadScreen(
    onBack: () -> Unit,
    viewModel: ModelDownloadViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("On-device model") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).padding(24.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            Text("Qwen3-0.6B", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text("Downloads to private app storage. The model is about 586 MB.")
            Spacer(Modifier.height(24.dp))
            Text(
                when (state.status) {
                    ModelArtifactStatus.NOT_DOWNLOADED -> "Not downloaded"
                    ModelArtifactStatus.DOWNLOADING -> "Downloading ${formatBytes(state.bytesDownloaded)}${state.totalBytes?.let { " of ${formatBytes(it)}" }.orEmpty()}"
                    ModelArtifactStatus.READY -> "Downloaded and ready"
                    ModelArtifactStatus.LOADING -> "Loading model…"
                    ModelArtifactStatus.FAILED -> "Download or model load failed"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.status == ModelArtifactStatus.DOWNLOADING) {
                Spacer(Modifier.height(12.dp))
                val total = state.totalBytes
                if (total != null && total > 0) {
                    LinearProgressIndicator(
                        progress = { (state.bytesDownloaded.toFloat() / total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            state.error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = viewModel::download,
                enabled = state.status != ModelArtifactStatus.DOWNLOADING && state.status != ModelArtifactStatus.LOADING && state.status != ModelArtifactStatus.READY,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.status == ModelArtifactStatus.DOWNLOADING) {
                    CircularProgressIndicator()
                } else {
                    Text(if (state.status == ModelArtifactStatus.FAILED) "Retry download" else "Download model")
                }
            }
        }
    }
}

private fun formatBytes(value: Long): String = "%.1f MB".format(value / (1024f * 1024f))
