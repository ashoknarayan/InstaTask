
package com.instatask.core.ai

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ConversationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LiteRtLmRuntime @Inject constructor() {

    private val mutex = Mutex()
    private var engine: Engine? = null
    private var loadedModelPath: String? = null

    suspend fun generate(
        modelPath: String,
        prompt: String
    ): String = withContext(Dispatchers.IO) {

        mutex.withLock {
            require(File(modelPath).isFile) {
                "Model file not found"
            }

            if (engine == null || loadedModelPath != modelPath) {

                releaseEngine()

                val newEngine = Engine(
                    EngineConfig(
                        modelPath = modelPath,
                        backend = Backend.CPU()
                    )
                )

                try {
                    newEngine.initialize()
                    engine = newEngine
                    loadedModelPath = modelPath
                } catch (error: Throwable) {
                    runCatching { newEngine.close() }
                    throw error
                }
            }

            requireNotNull(engine)
                .createConversation(
                    ConversationConfig(
                        maxOutputToken = 256
                    )
                )
                .use { conversation ->
                    conversation.sendMessage(
                        prompt,
                        extraContext = mapOf("enable_thinking" to false)
                    ).toString()
                }
        }
    }

    private fun releaseEngine() {
        val previousEngine = engine
        engine = null
        loadedModelPath = null
        previousEngine?.close()
    }

    suspend fun release() = withContext(Dispatchers.IO) {
        mutex.withLock {
            releaseEngine()
        }
    }
}