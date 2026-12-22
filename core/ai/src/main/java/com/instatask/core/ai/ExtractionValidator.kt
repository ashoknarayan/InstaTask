package com.instatask.core.ai

import java.time.LocalDate
import java.util.Locale

/**
 * Application-side safety net for [ExtractedDelta]s produced by a model.
 *
 * Pure and deterministic: no I/O, no clock access except the injectable `today` argument.
 * It never adds information the model did not return; it only removes or nulls out what
 * cannot be trusted:
 *
 * - `completedTaskIds` must exist in `activeTasks` AND be backed by explicit, non-negated,
 *   task-related completion evidence in the user's own text.
 * - `taskUpdates` must reference an existing task, appear once per task, and change something.
 * - New tasks are de-duplicated against active tasks and within the delta itself.
 * - Deadlines are re-derived with [DateNormalizer]. A model-supplied `deadlineIso` is only kept
 *   when there is no `deadlineText` to check it against (then it must be a real ISO date).
 *   If `deadlineText` is present, the normalizer's answer wins, and `null` if it can't resolve it.
 */
class ExtractionValidator(
    private val dateNormalizer: DateNormalizer = DateNormalizer(),
) {

    /**
     * @param delta raw model output.
     * @param activeTasks `(taskId, title)` pairs, same shape as [TaskIntelligenceEngine.extractUserDelta].
     * @param userTexts the notes/comments that were given to the model; used as completion evidence.
     * @param today reference date for relative deadlines.
     */
    fun validate(
        delta: ExtractedDelta,
        activeTasks: List<Pair<String, String>>,
        userTexts: List<String>,
        today: LocalDate = dateNormalizer.today(),
    ): ExtractedDelta {
        val titleById = activeTasks.associate { (id, title) -> id.trim() to title }

        val completed = delta.completedTaskIds
            .map { it.trim() }
            .filter { it in titleById }
            .distinct()
            .filter { id -> hasCompletionEvidence(titleById.getValue(id), userTexts) }

        val updates = delta.taskUpdates
            .map { it.copy(taskId = it.taskId.trim()) }
            .filter { it.taskId in titleById }
            .map { sanitizeUpdate(it, today) }
            .filter { it.hasAnyChange() }
            .distinctBy { it.taskId }

        val seenTaskKeys = activeTasks.map { titleKey(it.second) }.toMutableSet()
        val newTasks = delta.newTasks
            .map { sanitizeTask(it, today) }
            .filter { it.title.isNotEmpty() }
            .filter { task ->
                val key = titleKey(task.title)
                key.isNotEmpty() && seenTaskKeys.add(key)
            }

        val seenGoalKeys = mutableSetOf<String>()
        val newGoals = delta.newGoals
            .map { sanitizeGoal(it, today) }
            .filter { it.goalTitle.isNotEmpty() }
            .filter { goal ->
                val key = titleKey(goal.goalTitle)
                key.isNotEmpty() && seenGoalKeys.add(key)
            }

        return delta.copy(
            newTasks = newTasks,
            newGoals = newGoals,
            completedTaskIds = completed,
            taskUpdates = updates,
        )
    }

    // ---------------------------------------------------------------- sanitizing

    private fun sanitizeTask(task: ExtractedTaskDraft, today: LocalDate): ExtractedTaskDraft {
        val (text, iso) = resolveDeadline(task.deadlineText, task.deadlineIso, today)
        return task.copy(
            title = task.title.trim(),
            deadlineText = text,
            deadlineIso = iso,
            estimatedMinutes = task.estimatedMinutes?.takeIf { it > 0 },
            dependsOnTitles = task.dependsOnTitles.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        )
    }

    private fun sanitizeGoal(goal: ExtractedGoalDraft, today: LocalDate): ExtractedGoalDraft {
        val (text, iso) = resolveDeadline(goal.deadlineText, goal.deadlineIso, today)
        return goal.copy(
            goalTitle = goal.goalTitle.trim(),
            deadlineText = text,
            deadlineIso = iso,
        )
    }

    private fun sanitizeUpdate(update: ExtractedTaskUpdate, today: LocalDate): ExtractedTaskUpdate {
        val (text, iso) = resolveDeadline(update.deadlineText, update.deadlineIso, today)
        return update.copy(
            newTitle = update.newTitle?.trim()?.takeIf { it.isNotEmpty() },
            deadlineText = text,
            deadlineIso = iso,
            estimatedMinutes = update.estimatedMinutes?.takeIf { it > 0 },
        )
    }

    private fun ExtractedTaskUpdate.hasAnyChange(): Boolean =
        newTitle != null || newTimeBucket != null || isUrgentTimeCrunch != null ||
            deadlineText != null || deadlineIso != null || estimatedMinutes != null

    /** Returns `(cleanedDeadlineText, validatedIsoOrNull)`. */
    private fun resolveDeadline(
        deadlineText: String?,
        deadlineIso: String?,
        today: LocalDate,
    ): Pair<String?, String?> {
        val text = deadlineText?.trim()?.takeIf { it.isNotEmpty() }
        val date = if (text != null) {
            dateNormalizer.normalize(text, today)
        } else {
            dateNormalizer.parseIso(deadlineIso)
        }
        return text to date?.toString()
    }

    // ---------------------------------------------------------------- duplicates

    /**
     * Case/punctuation/article/plural-insensitive key, so "Finish the assignment!",
     * "finish assignment" and "Finishing assignments" all collapse to the same key.
     */
    private fun titleKey(title: String): String =
        tokenize(title).filter { it !in TITLE_FILLER }.joinToString(" ") { stem(it) }

    // ---------------------------------------------------------------- completion evidence

    private fun hasCompletionEvidence(taskTitle: String, userTexts: List<String>): Boolean =
        userTexts.any { text ->
            splitIntoClauses(text).any { clause ->
                isCompletionClaim(clause) && isAboutTask(clause, taskTitle)
            }
        }

    /**
     * Splits text into small independent clauses. Questions ("Did I finish the assignment?")
     * are dropped entirely: asking about something is not evidence that it happened.
     */
    private fun splitIntoClauses(text: String): List<String> =
        normalizeText(text)
            .split(SENTENCE_SPLIT)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.endsWith("?") }
            .flatMap { it.split(CLAUSE_SPLIT) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /** True for "I finished it", false for "I'm not done", "I will finish", "almost done", etc. */
    private fun isCompletionClaim(clause: String): Boolean {
        if (!COMPLETION_WORDS.containsMatchIn(clause)) return false
        if (FUTURE_OR_CONDITIONAL.containsMatchIn(clause)) return false
        val tokens = tokenize(clause)
        if (tokens.any { it in NEGATIONS || it.endsWith("n't") }) return false
        if (tokens.any { it in INCOMPLETE_MARKERS }) return false
        return true
    }

    /** The clause must mention at least half of the task title's meaningful words. */
    private fun isAboutTask(clause: String, taskTitle: String): Boolean {
        val clauseTokens = tokenize(clause)
        val titleTokens = tokenize(taskTitle)

        // "Finish assignment 2" must not be completed by "assignment 1 done".
        val titleNumbers = titleTokens.filter { token -> token.all(Char::isDigit) }
        if (!clauseTokens.containsAll(titleNumbers)) return false

        val clauseStems = clauseTokens.map(::stem).toSet()
        var titleStems = titleTokens
            .filter { it !in TITLE_FILLER && it !in TITLE_VERBS && it.length >= 3 }
            .map(::stem)
            .distinct()
        if (titleStems.isEmpty()) {
            // Title is only verbs/short words (e.g. "Do it"): fall back to whatever meaningful words exist.
            titleStems = titleTokens.filter { it !in TITLE_FILLER && it.length >= 2 }.map(::stem).distinct()
        }
        if (titleStems.isEmpty()) return false
        val required = (titleStems.size + 1) / 2
        return titleStems.count { it in clauseStems } >= required
    }

    // ---------------------------------------------------------------- text helpers

    private fun normalizeText(text: String): String =
        text.lowercase(Locale.ROOT).replace('\u2019', '\'').replace('\u2018', '\'')

    private fun tokenize(text: String): List<String> =
        TOKEN.findAll(normalizeText(text))
            .map { it.value.trim('\'') }
            .filter { it.isNotEmpty() }
            .toList()

    private fun stem(token: String): String {
        if (token.length <= 4) return token
        return when {
            token.endsWith("ies") -> token.dropLast(3) + "y"
            token.endsWith("ing") && token.length > 5 -> token.dropLast(3)
            token.endsWith("ed") && token.length > 4 -> token.dropLast(2)
            token.endsWith("es") && token.length > 4 -> token.dropLast(2)
            token.endsWith("s") -> token.dropLast(1)
            else -> token
        }
    }

    private companion object {
        val TOKEN = Regex("""[a-z0-9']+""")

        /** Keeps the terminating "?"/"."/"!" with its sentence so questions can be recognised. */
        val SENTENCE_SPLIT = Regex("""(?<=[.!?])\s+|\n+|;""")

        /** Sentences and clauses are judged independently so "X done but not Y" works. */
        val CLAUSE_SPLIT = Regex("""[.!?;,\n]+|\b(?:and|but|however|although|though|while|whereas)\b""")

        val COMPLETION_WORDS = Regex(
            """\b(?:done|finished|completed|wrapped up|submitted|handed in|turned in|crossed off|ticked off|did)\b""",
        )

        val FUTURE_OR_CONDITIONAL = Regex(
            """\b(?:will|won't|gonna|going to|need to|needs to|have to|has to|want to|wanna|""" +
                """plan to|planning to|should|must|try to|trying to|about to|supposed to|if|unless)\b|""" +
                """\b(?:once|when|after)\s+(?:i'm|i am|i've|i have|it's|it is)\b""",
        )

        val NEGATIONS = setOf(
            "not", "no", "never", "none", "neither", "nor", "cannot", "without",
            "dont", "didnt", "havent", "hasnt", "hadnt", "isnt", "wasnt", "wont", "cant",
            "couldnt", "wouldnt", "shouldnt", "arent", "werent", "aint",
        )

        val INCOMPLETE_MARKERS = setOf(
            "almost", "nearly", "halfway", "half", "partly", "partially", "barely", "hardly",
            "unfinished", "incomplete", "undone",
        )

        val TITLE_FILLER = setOf(
            "a", "an", "the", "my", "our", "your", "to", "of", "for", "and", "with", "on", "in",
            "at", "it", "this", "that", "i", "me", "up", "out", "is", "be",
        )

        /** Verbs that appear in titles but also in completion phrases; they say nothing about *which* task. */
        val TITLE_VERBS = setOf("finish", "complete", "do", "done", "submit")
    }
}
