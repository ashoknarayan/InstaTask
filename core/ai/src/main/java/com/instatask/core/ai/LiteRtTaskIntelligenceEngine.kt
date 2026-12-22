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

    // The expensive Engine is retained. A short-lived Conversation per request prevents one
    // user's brain dump or a previous prompt from leaking into unrelated reel generation.
    private var engine: Engine? = null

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
            Classify a single, concrete action as a task. Classify a broad outcome that needs several actions as a goal.
            For each new goal, provide 3 to 5 short, specific, achievable steps in a sensible order. Each step must say what the user can do, not repeat the goal in different words. Keep steps grounded in the user's notes; do not invent dates, medical facts, or personal constraints. If details are missing, use safe general actions that the user can adapt.
            Preserve every distinct priority or activity the user explicitly mentions. Do not omit a priority just because other priorities appear in the same message. Keep unrelated areas separate (for example, academics, trading, exercise, sports, and games must not be merged into one goal).
            Only create tasks and goals the user actually asked for. Do not invent extra ambitions, long-term goals, motivations, or generic self-improvement statements. Populate coreMotivations only when the user explicitly states a reason or motivation.
            Example: for "I have to fix my sleep schedule", use the goal title "Fix my sleep schedule" and steps such as "Choose a consistent wake-up time that fits my obligations", "Move bedtime toward the target gradually", and "Track bedtime and wake-up time for a week".
            Do not turn a broad goal into a one-step plan.
            Existing tasks as id and title: ${json.encodeToString(activeTasks)}
            User notes: ${json.encodeToString(rawNotesAndComments)}
        """.trimIndent()
        val response = infer(prompt)
        val output = response.substringAfter("</think>", response).trim()
        val jsonStart = output.indexOf('{')
        val jsonEnd = output.lastIndexOf('}')
        require(jsonStart >= 0 && jsonEnd > jsonStart) { "Model did not return a JSON extraction" }
        json.decodeFromString<ExtractedDelta>(output.substring(jsonStart, jsonEnd + 1))
    }

    override suspend fun generateReelMarkdown(
        reelType: ReelType,
        subjectTitle: String,
        ragContextSnippets: List<String>,
        likedStyleExamples: List<String>,
    ): String = withContext(dispatcher) {
        infer("""
            Write one concise, useful Markdown ${reelType.name} reel about this subject: $subjectTitle
            Do not repeat this instruction or invent unrelated onboarding prompts.
            Use only relevant context below; omit it when unrelated.
            Context: ${ragContextSnippets.joinToString("\n")}
            Style references: ${likedStyleExamples.joinToString("\n")}
        """.trimIndent())
    }

    private suspend fun infer(prompt: String): String {
        check(modelFile.isFile) { "Qwen model is not downloaded: ${modelFile.absolutePath}" }
        val activeEngine = engine ?: run {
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
            candidate.also { engine = it }
        }
        val maxOutputTokens = if (prompt.startsWith("Extract task changes")) 256 else 128
        val requestConversation = activeEngine.createConversation()
        try {
            return buildString {
                requestConversation.sendMessageAsync(
                    prompt,
                    extraContext = mapOf("enable_thinking" to false),
                    maxOutputToken = maxOutputTokens,
                ).collect { chunk -> append(chunk.toString()) }
            }
        } finally {
            requestConversation.close()
        }
    }

    override fun close() {
        executor.execute {
            engine?.close()
            engine = null
            dispatcher.close()
        }
    }
}
