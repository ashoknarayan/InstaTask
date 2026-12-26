package com.instatask.core.worker

import com.instatask.core.ai.ExtractedDelta
import com.instatask.core.ai.ExtractedTaskUpdate
import com.instatask.core.ai.TaskIntelligenceEngine
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.CommentEntity
import com.instatask.core.database.TaskEntity

internal object BatchDeltaCoordinator {
    private val COMPLETION_PHRASE_REGEX = Regex("""\b(done|completed|finished)\b""")
    private val NEGATION_OR_PARTIAL_REGEX = Regex(
        """\b(not\s+(done|completed|finished)|haven't|didn't|almost|half|partially|distracted|later|tomorrow|still)\b|%\s*done""",
    )

    suspend fun extractDelta(
        chats: List<ChatMessageEntity>,
        comments: List<CommentEntity>,
        activeTasks: List<TaskEntity>,
        aiEngine: TaskIntelligenceEngine,
    ): ExtractedDelta {
        val chatInputs = chats.asSequence().filter { it.isFromUser }.map { it.text }.toList()
        val chatDelta = if (chatInputs.isNotEmpty()) {
            aiEngine.extractUserDelta(
                rawNotesAndComments = chatInputs,
                activeTasks = activeTasks.map { it.taskId to it.title },
            )
        } else {
            ExtractedDelta()
        }

        val activeTaskIds = activeTasks.map { it.taskId }.toSet()
        val activeNormalizedTitles = activeTasks
            .asSequence()
            .map { normalizeTitle(it.title) }
            .filter { it.isNotEmpty() }
            .toMutableSet()

        val dedupedNewTasks = chatDelta.newTasks.mapNotNull { draft ->
            val cleanedTitle = draft.title.trim()
            val normalized = normalizeTitle(cleanedTitle)
            if (cleanedTitle.isNotEmpty() && normalized.isNotEmpty() && activeNormalizedTitles.add(normalized)) {
                draft.copy(
                    title = cleanedTitle,
                    estimatedMinutes = draft.estimatedMinutes?.takeIf { it > 0 },
                    dependsOnTitles = draft.dependsOnTitles.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                )
            } else {
                null
            }
        }

        val seenGoalTitles = mutableSetOf<String>()
        val dedupedGoals = chatDelta.newGoals.mapNotNull { goal ->
            val cleanedTitle = goal.goalTitle.trim()
            val normalized = normalizeTitle(cleanedTitle)
            if (cleanedTitle.isNotEmpty() && normalized.isNotEmpty() && seenGoalTitles.add(normalized)) {
                goal.copy(
                    goalTitle = cleanedTitle,
                    orderedSteps = goal.orderedSteps.map { it.trim() }.filter { it.isNotEmpty() },
                    suggestedSearchQuery = goal.suggestedSearchQuery?.trim()?.takeIf { it.isNotEmpty() },
                )
            } else {
                null
            }
        }

        val validatedUpdates = chatDelta.taskUpdates
            .map { update ->
                update.copy(
                    taskId = update.taskId.trim(),
                    newTitle = update.newTitle?.trim()?.takeIf { it.isNotEmpty() },
                    estimatedMinutes = update.estimatedMinutes?.takeIf { it > 0 },
                    deadlineText = update.deadlineText?.trim()?.takeIf { it.isNotEmpty() },
                    deadlineIso = update.deadlineIso?.trim()?.takeIf { it.isNotEmpty() },
                )
            }
            .filter { it.taskId in activeTaskIds && it.hasEffectiveChange() }
            .distinctBy { it.taskId }

        val validChatCompletions = chatDelta.completedTaskIds
            .map { it.trim() }
            .filter { it in activeTaskIds }

        val commentCompletedIds = comments
            .asSequence()
            .filter { comment ->
                val taskId = comment.linkedTaskId
                (taskId != null && taskId in activeTaskIds) && isCompletionComment(comment.text)
            }
            .mapNotNull { it.linkedTaskId }
            .distinct()
            .toList()

        return chatDelta.copy(
            newTasks = dedupedNewTasks,
            newGoals = dedupedGoals,
            completedTaskIds = (validChatCompletions + commentCompletedIds).distinct(),
            coreMotivations = chatDelta.coreMotivations.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            needsWebLookupQuery = chatDelta.needsWebLookupQuery?.trim()?.takeIf { it.isNotEmpty() },
            taskUpdates = validatedUpdates,
            clarificationQuestions = chatDelta.clarificationQuestions.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            understandingSummary = chatDelta.understandingSummary?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    internal fun isCompletionComment(text: String): Boolean {
        val normalized = text.trim().lowercase()
        if (normalized.isEmpty()) return false
        return !NEGATION_OR_PARTIAL_REGEX.containsMatchIn(normalized) &&
            COMPLETION_PHRASE_REGEX.containsMatchIn(normalized)
    }

    private fun ExtractedTaskUpdate.hasEffectiveChange(): Boolean =
        newTitle != null || newTimeBucket != null || isUrgentTimeCrunch != null ||
            deadlineText != null || deadlineIso != null || estimatedMinutes != null

    private fun normalizeTitle(value: String): String =
        value.trim().lowercase().replace(WHITESPACE_REGEX, " ")

    private val WHITESPACE_REGEX = Regex("""\s+""")
}
