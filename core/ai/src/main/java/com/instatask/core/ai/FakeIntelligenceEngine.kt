package com.instatask.core.ai

import com.instatask.core.model.ReelType
import com.instatask.core.model.TimeBucket
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay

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

            title.isNotBlank() &&
                rawNotesAndComments.any { note ->
                    val text = note.trim().lowercase().trimEnd('.', '!', ' ')

                    Regex(
                        """i (?:have |just |have just )?(?:completed|finished) (?:my |the )?$name"""
                    ).matches(text) ||
                        Regex(
                            """(?:i am|i'm|i’m) done with (?:my |the )?$name"""
                        ).matches(text)
                } &&
                activeTasks.count {
                    it.second.equals(title, ignoreCase = true)
                } == 1
        }.map { it.first }

        val newTasks = rawNotesAndComments.mapNotNull { note ->
            val intention = Regex(
                """(?i)^\s*i (?:need to|have to|must|plan to|want to)\s+(.+?)[.!]?\s*$"""
            ).matchEntire(note)?.groupValues?.get(1)?.trim()
                ?: return@mapNotNull null

            if (
                Regex("""(?i)^(?:not|never|do not|don't)\b""")
                    .containsMatchIn(intention)
            ) {
                return@mapNotNull null
            }

            val title = intention.replace(
                Regex(
                    """(?i)\s+(?:tomorrow|tommorrow|today|next (?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)|\d{4}-\d{2}-\d{2}|in the (?:morning|afternoon|evening)|at night|every day|daily)\b"""
                ),
                ""
            ).trim().take(60)

            if (
                title.isBlank() ||
                activeTasks.any { it.second.equals(title, ignoreCase = true) }
            ) {
                null
            } else {
                val deadline = findDeadline(note)

                ExtractedTaskDraft(
                    title = title,

                    timeBucket = when {
                        note.contains("morning", true) -> TimeBucket.MORNING
                        note.contains("afternoon", true) -> TimeBucket.AFTERNOON
                        note.contains("evening", true) -> TimeBucket.EVENING
                        note.contains("night", true) -> TimeBucket.NIGHT
                        else -> TimeBucket.ANY
                    },

                    isUrgentTimeCrunch =
                        note.contains("tomorrow", true) ||
                            note.contains("tommorrow", true) ||
                            note.contains("urgent", true) ||
                            note.contains("deadline", true),

                    deadlineText = deadline,

                    deadlineIso = deadline?.let(::normalizeDeadline),

                    estimatedMinutes = findMinutes(note),

                    isRecurringDaily = Regex(
                        """(?i)\b(?:daily|every day)\b"""
                    ).containsMatchIn(note),
                )
            }
        }.distinctBy { it.title.lowercase() }

        val goalPhrase = rawNotesAndComments.lastOrNull {
            it.contains("goal", true)
        }

        val motivations = if (joined.contains("because") || goalPhrase != null) {
            listOf(
                goalPhrase ?: rawNotesAndComments.lastOrNull().orEmpty()
            )
        } else {
            emptyList()
        }

        val needsWeb = when {
            joined.contains("learn") ->
                "how to " + rawNotesAndComments.last().take(80)

            joined.contains("research") ->
                rawNotesAndComments.last().take(80)

            else -> null
        }

        return ExtractedDelta(
            newTasks = newTasks,
            completedTaskIds = completedIds,
            coreMotivations = motivations.filter(String::isNotBlank),
            needsWebLookupQuery = needsWeb,

            understandingSummary =
                "Found ${newTasks.size} task(s) and ${completedIds.size} completion(s).",

            clarificationQuestions = if (
                rawNotesAndComments.any {
                    Regex(
                        """(?i)^\s*i (?:need to|have to|plan to|want to)\s*[.!]?\s*$"""
                    ).matches(it)
                }
            ) {
                listOf("What would you like to do?")
            } else {
                emptyList()
            },
        )
    }

    private fun findDeadline(note: String): String? =
        Regex(
            """(?i)\b(?:\d{4}-\d{2}-\d{2}|tomorrow|today|next (?:monday|tuesday|wednesday|thursday|friday|saturday|sunday))\b"""
        ).find(note)?.value

    private fun normalizeDeadline(text: String): String? = try {
        val today = LocalDate.now()

        when (text.lowercase()) {
            "today" -> today
            "tomorrow" -> today.plusDays(1)

            else -> {
                if (text.startsWith("next ", ignoreCase = true)) {
                    val day = DayOfWeek.valueOf(
                        text.substringAfter(" ").uppercase()
                    )

                    today.with(TemporalAdjusters.next(day))
                } else {
                    LocalDate.parse(text)
                }
            }
        }.toString()
    } catch (_: java.time.DateTimeException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun findMinutes(note: String): Int? =
        Regex(
            """(?i)\b(\d{1,4})\s*(minutes?|mins?|hours?|hrs?)\b"""
        ).find(note)?.let {
            val amount = it.groupValues[1].toInt()

            val minutes = if (
                it.groupValues[2].startsWith("h", ignoreCase = true)
            ) {
                amount * 60
            } else {
                amount
            }

            minutes.takeIf { value -> value in 1..1440 }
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