package com.instatask.core.ai

import com.instatask.core.model.ReelType
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/** Uses local inference when available and preserves the original request for the fake fallback. */
@Singleton
class FallbackIntelligenceEngine @Inject constructor(
    private val onDevice: LiteRtTaskIntelligenceEngine,
    private val fallback: FakeIntelligenceEngine,
) : TaskIntelligenceEngine {
    override suspend fun isModelReady(): Boolean = onDevice.isModelReady()

    override suspend fun extractUserDelta(
        rawNotesAndComments: List<String>,
        activeTasks: List<Pair<String, String>>,
    ): ExtractedDelta = try {
        if (onDevice.isModelReady()) {
            onDevice.extractUserDelta(rawNotesAndComments, activeTasks).takeIf { it.hasActionableResult() }
                ?: fallback.extractUserDelta(rawNotesAndComments, activeTasks)
        } else fallback.extractUserDelta(rawNotesAndComments, activeTasks)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        fallback.extractUserDelta(rawNotesAndComments, activeTasks)
    }

    override suspend fun generateReelMarkdown(
        reelType: ReelType,
        subjectTitle: String,
        ragContextSnippets: List<String>,
        likedStyleExamples: List<String>,
    ): String = try {
        if (onDevice.isModelReady()) {
            onDevice.generateReelMarkdown(reelType, subjectTitle, ragContextSnippets, likedStyleExamples)
        } else {
            fallback.generateReelMarkdown(reelType, subjectTitle, ragContextSnippets, likedStyleExamples)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        fallback.generateReelMarkdown(reelType, subjectTitle, ragContextSnippets, likedStyleExamples)
    }
}

private fun ExtractedDelta.hasActionableResult(): Boolean =
    newTasks.isNotEmpty() || newGoals.isNotEmpty() || completedTaskIds.isNotEmpty() ||
        coreMotivations.isNotEmpty() || needsWebLookupQuery != null || taskUpdates.isNotEmpty() ||
        clarificationQuestions.isNotEmpty() || understandingSummary != null
