
package com.instatask.core.ai

import com.instatask.core.model.ReelType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LiteRtIntelligenceEngine @Inject constructor(
    private val runtime: LiteRtRuntime
) : TaskIntelligenceEngine {

    private val mutex = Mutex()

    suspend fun initialize(modelPath: String) =
        mutex.withLock {
            runtime.initialize(modelPath)
        }

    override suspend fun isModelReady(): Boolean =
        runtime.isReady()

    suspend fun generateText(
        prompt: String,
        freshConversation: Boolean = false
    ): String = mutex.withLock {

        if (freshConversation) {
            runtime.resetConversation()
        }

        runtime.generateText(prompt).trim()
    }

    override suspend fun extractUserDelta(
        rawNotesAndComments: List<String>,
        activeTasks: List<Pair<String, String>>
    ): ExtractedDelta {

        val notes = Json.encodeToString(rawNotesAndComments)

        val prompt = """
            Extract explicitly stated tasks from the input.

            Return only valid JSON in this format:
            {
                "newTasks": [{"title": "Task title"}],
                "clarificationQuestions": [],
                "understandingSummary": "Short summary"
            }

            Do not invent tasks or deadlines.
            Do not mark existing tasks as completed.

            Input:
            $notes
        """.trimIndent()

        val response = generateText(
            prompt,
            freshConversation = true
        )

        val delta = Json.decodeFromString<ExtractedDelta>(response)

        require(delta.completedTaskIds.isEmpty())
        require(delta.taskUpdates.isEmpty())
        require(delta.newGoals.isEmpty())
        require(delta.needsWebLookupQuery == null)
        require(delta.newTasks.all { it.title.isNotBlank() })

        return delta
    }

    override suspend fun generateReelMarkdown(
        reelType: ReelType,
        subjectTitle: String,
        ragContextSnippets: List<String>,
        likedStyleExamples: List<String>
    ): String {

        val prompt = """
            Generate a short productivity card in Markdown.

            Card type: $reelType
            Subject: $subjectTitle

            Include a heading and practical action points.
            Keep the response concise.
        """.trimIndent()

        return generateText(
            prompt,
            freshConversation = true
        )
    }

    suspend fun release() =
        mutex.withLock {
            runtime.release()
        }
}
