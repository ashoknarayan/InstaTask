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
        val completedIds = activeTasks.filter { (_, title) ->
            val name = Regex.escape(title.trim().lowercase())
            title.isNotBlank() && rawNotesAndComments.any { note ->
                val text = note.trim().lowercase().trimEnd('.', '!', ' ')
                Regex("""i (?:have |just |have just )?(?:completed|finished) (?:my |the )?$name""").matches(text) ||
                    Regex("""(?:i am|i'm|i’m) done with (?:my |the )?$name""").matches(text)
            } && activeTasks.count { it.second.equals(title, ignoreCase = true) } == 1
        }.map { it.first }

        val newTasks = rawNotesAndComments.mapNotNull { note ->
            val intention = Regex("""(?i)^\s*i (?:need to|have to|must|plan to|want to)\s+(.+?)[.!]?\s*$""")
                .matchEntire(note)?.groupValues?.get(1)?.trim() ?: return@mapNotNull null
            if (Regex("""(?i)^(?:not|never|do not|don't)\b""").containsMatchIn(intention)) return@mapNotNull null
            val title = intention.replace(Regex("""(?i)\s+(?:tomorrow|tommorrow|today|in the (?:morning|afternoon|evening)|at night|every day|daily)\b"""), "")
                .trim().take(60)
            if (title.isBlank() || activeTasks.any { it.second.equals(title, ignoreCase = true) }) null
            else
                ExtractedTaskDraft(
                    title = title,
                    timeBucket = when {
                        note.contains("morning", true) -> TimeBucket.MORNING
                        note.contains("afternoon", true) -> TimeBucket.AFTERNOON
                        note.contains("evening", true) -> TimeBucket.EVENING
                        note.contains("night", true) -> TimeBucket.NIGHT
                        else -> TimeBucket.ANY
                    },
                    isUrgentTimeCrunch = note.contains("tomorrow", true) || note.contains("tommorrow", true) ||
                        note.contains("urgent", true) || note.contains("deadline", true),
                    isRecurringDaily = Regex("""(?i)\b(?:daily|every day)\b""").containsMatchIn(note),
                )
        }.distinctBy { it.title.lowercase() }

        val goalPhrase = rawNotesAndComments.lastOrNull { it.contains("goal", true) }
        val motivations = if (joined.contains("because") || goalPhrase != null) {
            listOf(goalPhrase ?: rawNotesAndComments.lastOrNull().orEmpty())
        } else emptyList()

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
