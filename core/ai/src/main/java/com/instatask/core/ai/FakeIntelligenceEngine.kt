package com.instatask.core.ai

import com.instatask.core.model.ReelType
import com.instatask.core.model.TimeBucket
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeIntelligenceEngine @Inject constructor() : TaskIntelligenceEngine {
    override suspend fun isModelReady(): Boolean = true

    override suspend fun extractUserDelta(
        rawNotesAndComments: List<String>,
        activeTasks: List<Pair<String, String>>,
    ): ExtractedDelta {
        delay(150)
        val joined = rawNotesAndComments.joinToString(" ").lowercase()
        val normalizedJoined = normalizeTitle(joined)
        val mentionsCompletionKeyword = COMPLETION_INTENT_REGEX.containsMatchIn(joined)
        val hasCompletionIntent = mentionsCompletionKeyword &&
            !NEGATION_OR_PARTIAL_REGEX.containsMatchIn(joined)

        // Only mark active tasks complete on explicit completion wording; mentioning an
        // existing task title by itself (e.g. re-sending "play chess") must NOT delete it.
        val completedIds = if (hasCompletionIntent) {
            activeTasks
                .filter { (_, title) ->
                    val normalizedTitle = normalizeTitle(title)
                    normalizedTitle.isNotEmpty() && normalizedJoined.contains(normalizedTitle)
                }
                .map { it.first }
        } else {
            emptyList()
        }

        val activeNormalizedTitles = activeTasks.map { normalizeTitle(it.second) }.toSet()
        val candidateTitle = rawNotesAndComments.lastOrNull()?.trim()?.take(60).orEmpty()
        val isDuplicateActiveTask = normalizeTitle(candidateTitle) in activeNormalizedTitles

        val newTasks = if (
            candidateTitle.isNotEmpty() &&
            completedIds.isEmpty() &&
            !mentionsCompletionKeyword &&
            !isDuplicateActiveTask
        ) {
            listOf(
                ExtractedTaskDraft(
                    title = candidateTitle,
                    timeBucket = when {
                        joined.contains("morning") -> TimeBucket.MORNING
                        joined.contains("afternoon") -> TimeBucket.AFTERNOON
                        joined.contains("evening") -> TimeBucket.EVENING
                        joined.contains("night") -> TimeBucket.NIGHT
                        else -> TimeBucket.ANY
                    },
                    isUrgentTimeCrunch = joined.contains("tomorrow") ||
                        joined.contains("urgent") || joined.contains("deadline"),
                ),
            )
        } else {
            emptyList()
        }

        val goalPhrase = rawNotesAndComments.lastOrNull { it.contains("goal", true) }
        val motivations = if (joined.contains("because") || goalPhrase != null) {
            listOf(goalPhrase ?: rawNotesAndComments.lastOrNull().orEmpty())
        } else {
            emptyList()
        }

        val needsWeb = when {
            joined.contains("learn") -> "how to " + rawNotesAndComments.last().take(80)
            joined.contains("research") -> rawNotesAndComments.last().take(80)
            else -> null
        }

        return ExtractedDelta(
            newTasks = newTasks,
            completedTaskIds = completedIds,
            coreMotivations = motivations.filter(String::isNotBlank),
            needsWebLookupQuery = needsWeb,
        )
    }

    private fun normalizeTitle(value: String): String =
        value.trim().lowercase().replace(WHITESPACE_REGEX, " ")

    private companion object {
        val WHITESPACE_REGEX = Regex("""\s+""")
        val COMPLETION_INTENT_REGEX = Regex("""\b(done|completed|finished)\b""")
        val NEGATION_OR_PARTIAL_REGEX = Regex(
            """\b(not\s+(done|completed|finished)|haven't|didn't|almost|half|partially|still)\b|%\s*done""",
        )
    }

    override suspend fun generateReelMarkdown(
        reelType: ReelType,
        subjectTitle: String,
        ragContextSnippets: List<String>,
        likedStyleExamples: List<String>,
    ): String = when (reelType) {
        ReelType.TASK -> """
            ## Focus Block: $subjectTitle
            - **Action:** Tap the stopwatch on the right rail.
            - **Rule:** Zero distractions until you log your reflection.
        """.trimIndent()
        ReelType.PLAN -> """
            ## Roadmap: $subjectTitle
            - ➡️ Start Step 1 today
            - ⬜ Build momentum in focused blocks
        """.trimIndent()
        ReelType.MOTIVATIONAL -> """
            ## You've Handled Harder Than This
            **$subjectTitle** is one focused sprint away.
            ${ragContextSnippets.firstOrNull()?.let { "> $it" }.orEmpty()}
        """.trimIndent()
        ReelType.PERMISSION -> """
            ## External Research Request
            Allow InstaTask to search the web once for **$subjectTitle**?
            - Tap ✓ to approve
            - Scroll past to decline
        """.trimIndent()
        ReelType.INFO -> """
            ## Quick Insight: $subjectTitle
            ${ragContextSnippets.firstOrNull() ?: "Consistency compounds faster than intensity."}
        """.trimIndent()
    }
}
