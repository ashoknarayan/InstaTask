package com.instatask.core.ai

import com.instatask.core.model.ReelType
import com.instatask.core.model.TimeBucket
import kotlinx.serialization.Serializable

@Serializable
data class ExtractedDelta(
    val newTasks: List<ExtractedTaskDraft> = emptyList(),
    val newGoals: List<ExtractedGoalDraft> = emptyList(),
    val completedTaskIds: List<String> = emptyList(),
    val coreMotivations: List<String> = emptyList(),
    val needsWebLookupQuery: String? = null,
    val taskUpdates: List<ExtractedTaskUpdate> = emptyList(),
    val clarificationQuestions: List<String> = emptyList(),
    val understandingSummary: String? = null,
)

@Serializable
data class ExtractedTaskDraft(
    val title: String,
    val timeBucket: TimeBucket = TimeBucket.ANY,
    val isUrgentTimeCrunch: Boolean = false,
    val isRecurringDaily: Boolean = false,
    val deadlineText: String? = null,
    val deadlineIso: String? = null,
    val estimatedMinutes: Int? = null,
    val dependsOnTitles: List<String> = emptyList(),
)

@Serializable
data class ExtractedGoalDraft(
    val goalTitle: String,
    val orderedSteps: List<String> = emptyList(),
    val requiresExternalFacts: Boolean = false,
    val suggestedSearchQuery: String? = null,
    val deadlineText: String? = null,
    val deadlineIso: String? = null,
)

@Serializable
data class ExtractedTaskUpdate(
    val taskId: String,
    val newTitle: String? = null,
    val newTimeBucket: TimeBucket? = null,
    val isUrgentTimeCrunch: Boolean? = null,
    val deadlineText: String? = null,
    val deadlineIso: String? = null,
    val estimatedMinutes: Int? = null,
)

/**
 * Represents the outcome of parsing and validating raw model extraction output.
 */
sealed interface ExtractionOutcome {
    data class Success(val delta: ExtractedDelta) : ExtractionOutcome
    data class Failure(val reason: String, val rawOutput: String? = null) : ExtractionOutcome
}

interface TaskIntelligenceEngine {
    suspend fun isModelReady(): Boolean
    suspend fun extractUserDelta(
        rawNotesAndComments: List<String>,
        activeTasks: List<Pair<String, String>>,
    ): ExtractedDelta
    suspend fun generateReelMarkdown(
        reelType: ReelType,
        subjectTitle: String,
        ragContextSnippets: List<String>,
        likedStyleExamples: List<String>,
    ): String
}
