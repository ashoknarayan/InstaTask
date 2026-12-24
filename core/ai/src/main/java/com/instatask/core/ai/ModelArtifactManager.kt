
package com.instatask.core.ai

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

enum class ModelArtifactStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    READY,
    LOADING,
    FAILED
}

data class ModelArtifactState(
    val status: ModelArtifactStatus,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long? = null,
    val error: String? = null
)

@Singleton
class ModelArtifactManager internal constructor(
    val modelFile: File,
    private val client: OkHttpClient,
    private val modelUrl: String
) {
    @Inject
    constructor(
        @ApplicationContext context: Context
    ) : this(
        File(context.filesDir, "models/Qwen3-0.6B.litertlm"),
        OkHttpClient(),
        MODEL_URL
    )

    private val partialFile = File(
        modelFile.parentFile,
        "${modelFile.name}.download"
    )

    private val downloadMutex = Mutex()

    private val mutableState = MutableStateFlow(
        ModelArtifactState(
            if (modelFile.isFile && modelFile.length() > 0L)
                ModelArtifactStatus.READY
            else
                ModelArtifactStatus.NOT_DOWNLOADED
        )
    )

    val state: StateFlow<ModelArtifactState> =
        mutableState.asStateFlow()

    suspend fun download(): File = withContext(Dispatchers.IO) {
        downloadMutex.withLock {
            if (modelFile.isFile && modelFile.length() > 0L) {
                mutableState.value = ModelArtifactState(
                    ModelArtifactStatus.READY,
                    modelFile.length(),
                    modelFile.length()
                )
                return@withLock modelFile
            }

            modelFile.parentFile?.mkdirs()
            partialFile.delete()

            mutableState.value = ModelArtifactState(
                ModelArtifactStatus.DOWNLOADING
            )

            try {
                val request = Request.Builder()
                    .url(modelUrl)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Download failed: HTTP ${response.code}")
                    }

                    val body = response.body
                        ?: throw IOException("Empty response")

                    val total = body.contentLength().takeIf { it > 0L }
                    var downloaded = 0L

                    body.byteStream().use { input ->
                        partialFile.outputStream().buffered().use { output ->
                            val buffer = ByteArray(16 * 1024)

                            while (true) {
                                val count = input.read(buffer)
                                if (count == -1) break

                                output.write(buffer, 0, count)
                                downloaded += count

                                mutableState.value = ModelArtifactState(
                                    ModelArtifactStatus.DOWNLOADING,
                                    downloaded,
                                    total
                                )
                            }
                        }
                    }

                    if (downloaded == 0L ||
                        (total != null && downloaded != total)
                    ) {
                        throw IOException(
                            "Incomplete download: $downloaded of $total bytes"
                        )
                    }
                }

                if (!partialFile.renameTo(modelFile)) {
                    throw IOException("Could not install downloaded model")
                }

                mutableState.value = ModelArtifactState(
                    ModelArtifactStatus.READY,
                    modelFile.length(),
                    modelFile.length()
                )

                modelFile
            } catch (e: CancellationException) {
                partialFile.delete()
                mutableState.value = ModelArtifactState(
                    ModelArtifactStatus.NOT_DOWNLOADED
                )
                throw e
            } catch (e: Exception) {
                partialFile.delete()
                mutableState.value = ModelArtifactState(
                    ModelArtifactStatus.FAILED,
                    error = e.message ?: "Model download failed"
                )
                throw e
            }
        }
    }

    fun markLoading() {
        mutableState.value = ModelArtifactState(
            ModelArtifactStatus.LOADING,
            bytesDownloaded = modelFile.length()
        )
    }

    fun markReady() {
        mutableState.value = ModelArtifactState(
            ModelArtifactStatus.READY,
            modelFile.length(),
            modelFile.length()
        )
    }

    fun markFailed(error: Throwable) {
        mutableState.value = ModelArtifactState(
            ModelArtifactStatus.FAILED,
            error = error.message ?: "Model loading failed"
        )
    }

    companion object {
        const val MODEL_URL =
            "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
    }
}
