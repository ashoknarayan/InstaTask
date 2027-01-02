package com.instatask.core.ai

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LiteRtRuntime @Inject constructor() {

    private val dispatcher =
        Executors.newSingleThreadExecutor()
            .asCoroutineDispatcher()

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var loadedModelPath: String? = null

    private fun createConversation(
        activeEngine: Engine
    ): Conversation {

        val config = ConversationConfig(
            thinkingConfig = ThinkingConfig(
                enableThinking = false
            ),
            extraContext = mapOf(
                "enable_thinking" to false
            )
        )

        return activeEngine.createConversation(config)
    }

    suspend fun initialize(modelPath: String) =
        withContext(dispatcher) {

            val modelFile = File(modelPath)

            require(modelFile.isFile && modelFile.length() > 0) {
                "Model file not available: $modelPath"
            }

            val path = modelFile.absolutePath

            if (
                loadedModelPath == path &&
                engine != null &&
                conversation != null
            ) {
                return@withContext
            }

            releaseInternal()

            val config = EngineConfig(
                modelPath = path,
                backend = Backend.CPU(),
                maxNumTokens = 2048
            )

            val newEngine = Engine(config)

            try {

                newEngine.initialize()

                val newConversation =
                    createConversation(newEngine)

                engine = newEngine
                conversation = newConversation
                loadedModelPath = path

            } catch (error: Throwable) {

                runCatching {
                    newEngine.close()
                }.exceptionOrNull()?.let {
                    if (it !== error) {
                        error.addSuppressed(it)
                    }
                }

                throw error
            }
        }

    suspend fun generateText(prompt: String): String =
        withContext(dispatcher) {

            require(prompt.isNotBlank()) {
                "Prompt cannot be empty"
            }

            val activeConversation =
                checkNotNull(conversation) {
                    "LiteRT-LM has not been initialized"
                }

            try {

                val response = activeConversation
                    .sendMessage(prompt)
                    .toString()
                    .trim()

                check(response.isNotBlank()) {
                    "LiteRT-LM returned an empty response"
                }

                response

            } catch (error: Throwable) {

                runCatching {
                    releaseInternal()
                }.exceptionOrNull()?.let {
                    if (it !== error) {
                        error.addSuppressed(it)
                    }
                }

                throw error
            }
        }

    suspend fun isReady(): Boolean =
        withContext(dispatcher) {

            engine != null && conversation != null
        }

    suspend fun resetConversation() =
        withContext(dispatcher) {

            val activeEngine = checkNotNull(engine) {
                "LiteRT-LM has not been initialized"
            }

            val previous = conversation
            conversation = null

            try {

                previous?.close()

                conversation =
                    createConversation(activeEngine)

            } catch (error: Throwable) {

                runCatching {
                    releaseInternal()
                }.exceptionOrNull()?.let {
                    if (it !== error) {
                        error.addSuppressed(it)
                    }
                }

                throw error
            }
        }

    suspend fun release() =
        withContext(NonCancellable + dispatcher) {

            releaseInternal()
        }

    private fun releaseInternal() {

        val previousConversation = conversation
        val previousEngine = engine

        conversation = null
        engine = null
        loadedModelPath = null

        val conversationError = runCatching {
            previousConversation?.close()
        }.exceptionOrNull()

        val engineError = runCatching {
            previousEngine?.close()
        }.exceptionOrNull()

        if (conversationError != null) {

            if (
                engineError != null &&
                engineError !== conversationError
            ) {
                conversationError.addSuppressed(engineError)
            }

            throw conversationError
        }

        if (engineError != null) {
            throw engineError
        }
    }
}