package com.instatask.core.ai

import android.util.Log
import android.content.Context
import com.instatask.core.model.ReelType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LiteRtLmIntelligenceEngine @Inject constructor(
    @ApplicationContext context: Context,
    private val runtime: LiteRtLmRuntime
) : TaskIntelligenceEngine {

    private val modelFile = File(
        context.filesDir,
        "models/qwen3.litertlm"
    )

    private val json = Json {
        ignoreUnknownKeys = false
    }

    override suspend fun isModelReady(): Boolean {
        return modelFile.isFile && modelFile.canRead()
    }

    override suspend fun extractUserDelta(
        rawNotesAndComments: List<String>,
        activeTasks: List<Pair<String, String>>
    ): ExtractedDelta {

        val prompt = """
        /no_think
    
        Extract tasks and goals from user notes.
        Return only valid JSON without Markdown.
    
        Rules:
        - An intended action is a new task.
        - A long-term objective is a goal.
        - Start task titles with an action verb.
        - Never invent tasks.
        - Only mark explicitly completed existing tasks as complete.
        - Use only existing task IDs for completion.
    
        Example input:
        ["I need to finish my maths assignment tonight."]
    
        Example output:
        {
          "newTasks": [
            {"title": "Finish maths assignment tonight"}
          ],
          "newGoals": [],
          "completedTaskIds": [],
          "coreMotivations": [],
          "needsWebLookupQuery": null
        }
    
        Now process the following actual input.
        Do not copy the example.
    
        User notes:
        ${json.encodeToString(rawNotesAndComments)}
    
        Active tasks:
        ${json.encodeToString(activeTasks)}
    
        Return JSON only.
    """.trimIndent()

        val response = runtime.generate(
            modelFile.absolutePath,
            prompt
        )
        Log.d("InstaTaskAI", "Response length: ${response.length}")
        Log.d("InstaTaskAI", "Response blank: ${response.isBlank()}")

        val cleaned = response.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        Log.d("InstaTaskAI", "Cleaned length: ${cleaned.length}")
        Log.d("InstaTaskAI", "Cleaned JSON: $cleaned")

        require(cleaned.isNotBlank()) {
            "AI returned an empty response after cleaning"
        }
        val delta = json.decodeFromString<ExtractedDelta>(cleaned)

        val validIds = activeTasks.map { it.first }.toSet()

        require(delta.completedTaskIds.all { it in validIds }) {
            "Model returned an unknown task ID"
        }

        require(delta.newTasks.all { it.title.isNotBlank() }) {
            "Model returned an empty task title"
        }

        return delta
    }

    override suspend fun generateReelMarkdown(
        reelType: ReelType,
        subjectTitle: String,
        ragContextSnippets: List<String>,
        likedStyleExamples: List<String>
    ): String {

        val prompt = """
            /no_think

            Generate a concise productivity reel in Markdown.

            Reel type: ${reelType.name}
            Subject: $subjectTitle

            Relevant context:
            ${json.encodeToString(ragContextSnippets)}

            Preferred writing examples:
            ${json.encodeToString(likedStyleExamples)}

            Give useful, actionable content.
            Return only the Markdown content.
        """.trimIndent()

        return runtime.generate(
            modelFile.absolutePath,
            prompt
        ).trim()
    }
}