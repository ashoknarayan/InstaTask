package com.instatask.core.ai

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.instatask.core.model.ReelType
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

/** LiteRT-LM adapter. The model downloader must place the selected artifact at [modelFile]. */
@Singleton
class LiteRtTaskIntelligenceEngine @Inject constructor(
    private val artifactManager: ModelArtifactManager,
) : TaskIntelligenceEngine, AutoCloseable {
    private val modelFile get() = artifactManager.modelFile
    private val cacheDir by lazy { File(modelFile.parentFile?.parentFile, "cache/litertlm").apply { mkdirs() } }
    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "litert-lm-engine")
    }
    private val dispatcher: ExecutorCoroutineDispatcher = executor.asCoroutineDispatcher()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // Accessed only on dispatcher so engine/conversation lifecycle and inference are serialized.
    private var engine: Engine? = null
    private var conversation: Conversation? = null

    override suspend fun isModelReady(): Boolean = withContext(dispatcher) {
        modelFile.isFile && modelFile.length() > 0L
    }

    override suspend fun extractUserDelta(
        rawNotesAndComments: List<String>,
        activeTasks: List<Pair<String, String>>,
    ): ExtractedDelta = withContext(dispatcher) {
        val prompt = """
            Extract task changes from the user notes. Return only one JSON object matching this schema:
            {"newTasks":[{"title":"...","timeBucket":"ANY|MORNING|AFTERNOON|EVENING|NIGHT","isUrgentTimeCrunch":false,"isRecurringDaily":false}],"newGoals":[{"goalTitle":"...","orderedSteps":[],"requiresExternalFacts":false,"suggestedSearchQuery":null}],"completedTaskIds":[],"coreMotivations":[],"needsWebLookupQuery":null}
            Existing tasks as id and title: ${json.encodeToString(activeTasks)}
            User notes: ${json.encodeToString(rawNotesAndComments)}
        """.trimIndent()
        val response = infer(prompt)
        json.decodeFromString<ExtractedDelta>(response.substringAfter("</think>").trim())
    }

    override suspend fun generateReelMarkdown(
        reelType: ReelType,
        subjectTitle: String,
        ragContextSnippets: List<String>,
        likedStyleExamples: List<String>,
    ): String = withContext(dispatcher) {
        infer("""
            Write concise Markdown for a ${reelType.name} reel about "$subjectTitle".
            Relevant context: ${ragContextSnippets.joinToString("\n")}
            Style examples: ${likedStyleExamples.joinToString("\n")}
        """.trimIndent())
    }

    private suspend fun infer(prompt: String): String {
        check(modelFile.isFile) { "Qwen model is not downloaded: ${modelFile.absolutePath}" }
        val activeConversation = conversation ?: run {
            val candidate = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = cacheDir.absolutePath,
                ),
            )
            try {
                artifactManager.markLoading()
                candidate.initialize()
                artifactManager.markReady()
            } catch (failure: Throwable) {
                artifactManager.markFailed(failure)
                // LiteRT-LM requires failed-to-initialize Engines not to be closed.
                throw failure
            }
            engine = candidate
            candidate.createConversation().also { conversation = it }
        }
        return buildString {
            activeConversation.sendMessageAsync(prompt).collect { chunk -> append(chunk.toString()) }
        }
    }

    override fun close() {
        executor.execute {
            conversation?.close()
            conversation = null
            engine?.close()
            engine = null
            dispatcher.close()
        }
    }
}
