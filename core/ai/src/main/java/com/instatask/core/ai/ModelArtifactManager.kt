package com.instatask.core.ai

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

enum class ModelArtifactStatus { NOT_DOWNLOADED, DOWNLOADING, READY, LOADING, FAILED }

data class ModelArtifactState(
    val status: ModelArtifactStatus,
    val bytesDownloaded: Long = 0,
    val totalBytes: Long? = null,
    val error: String? = null,
)

/** Downloads Qwen into private app files, verifies the complete HTTP payload, then atomically installs it. */
@Singleton
class ModelArtifactManager @Inject constructor(
    @ApplicationContext context: Context,
) {
    val modelFile: File = File(context.filesDir, "models/Qwen3-0.6B.litertlm")
    private val partialFile = File(modelFile.parentFile, "${modelFile.name}.download")
    private val client = OkHttpClient.Builder().followRedirects(true).build()
    private val mutableState = MutableStateFlow(
        ModelArtifactState(if (modelFile.isFile && modelFile.length() > 0) ModelArtifactStatus.READY else ModelArtifactStatus.NOT_DOWNLOADED),
    )
    val state: StateFlow<ModelArtifactState> = mutableState.asStateFlow()

    suspend fun download(): File = withContext(Dispatchers.IO) {
        if (modelFile.isFile && modelFile.length() > 0L) {
            mutableState.value = ModelArtifactState(ModelArtifactStatus.READY, modelFile.length(), modelFile.length())
            return@withContext modelFile
        }
        modelFile.parentFile?.mkdirs()
        mutableState.value = ModelArtifactState(ModelArtifactStatus.DOWNLOADING)
        try {
            val request = Request.Builder().url(MODEL_URL).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Model download failed: HTTP ${response.code}")
                val body = response.body ?: throw IOException("Model download returned an empty response")
                val total = body.contentLength().takeIf { it > 0L }
                var downloaded = 0L
                body.byteStream().use { input ->
                    partialFile.outputStream().buffered().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            downloaded += count
                            mutableState.value = ModelArtifactState(ModelArtifactStatus.DOWNLOADING, downloaded, total)
                        }
                        output.flush()
                    }
                }
                if (downloaded == 0L || (total != null && downloaded != total)) {
                    throw IOException("Downloaded model is incomplete ($downloaded of ${total ?: "unknown"} bytes)")
                }
            }
            if (!partialFile.renameTo(modelFile)) throw IOException("Could not move the downloaded model into app storage")
            mutableState.value = ModelArtifactState(ModelArtifactStatus.READY, modelFile.length(), modelFile.length())
            modelFile
        } catch (failure: Exception) {
            partialFile.delete()
            mutableState.value = ModelArtifactState(ModelArtifactStatus.FAILED, error = failure.message ?: "Model download failed")
            throw failure
        }
    }

    fun markLoading() { mutableState.value = ModelArtifactState(ModelArtifactStatus.LOADING, modelFile.length()) }
    fun markReady() { mutableState.value = ModelArtifactState(ModelArtifactStatus.READY, modelFile.length(), modelFile.length()) }
    fun markFailed(error: Throwable) { mutableState.value = ModelArtifactState(ModelArtifactStatus.FAILED, error = error.message) }

    private companion object {
        const val MODEL_URL = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
    }
}
