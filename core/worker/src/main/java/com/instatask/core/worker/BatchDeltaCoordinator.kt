package com.instatask.core.worker

import com.instatask.core.ai.ExtractedDelta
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

        val activeNormalizedTitles = activeTasks
            .asSequence()
            .map { normalizeTitle(it.title) }
            .filter { it.isNotEmpty() }
            .toMutableSet()
        val dedupedNewTasks = chatDelta.newTasks.filter { draft ->
            val normalized = normalizeTitle(draft.title)
            normalized.isNotEmpty() && activeNormalizedTitles.add(normalized)
        }

        val activeTaskIds = activeTasks.map { it.taskId }.toSet()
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
            completedTaskIds = (chatDelta.completedTaskIds + commentCompletedIds).distinct(),
        )
    }

    internal fun isCompletionComment(text: String): Boolean {
        val normalized = text.trim().lowercase()
        if (normalized.isEmpty()) return false
        return !NEGATION_OR_PARTIAL_REGEX.containsMatchIn(normalized) &&
            COMPLETION_PHRASE_REGEX.containsMatchIn(normalized)
    }

    private fun normalizeTitle(value: String): String =
        value.trim().lowercase().replace(WHITESPACE_REGEX, " ")

    private val WHITESPACE_REGEX = Regex("""\s+""")
}
