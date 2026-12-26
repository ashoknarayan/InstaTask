package com.instatask.core.ai

import com.instatask.core.model.ReelType
import com.instatask.core.model.TimeBucket
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Singleton
class FakeIntelligenceEngine internal constructor(
    private val todayProvider: () -> LocalDate,
    private val delayMs: Long = 150L,
) : TaskIntelligenceEngine {

    @Inject
    constructor() : this(todayProvider = { LocalDate.now() }, delayMs = 150L)

    override suspend fun isModelReady(): Boolean = true

    override suspend fun extractUserDelta(
        rawNotesAndComments: List<String>,
        activeTasks: List<Pair<String, String>>,
    ): ExtractedDelta {
        if (delayMs > 0L) delay(delayMs)
        val nonBlankNotes = rawNotesAndComments.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonBlankNotes.isEmpty()) {
            return ExtractedDelta(understandingSummary = "No user input provided.")
        }

        val today = todayProvider()
        val activeEntries = activeTasks.map { (id, title) -> id.trim() to title.trim() }.filter { it.first.isNotEmpty() }
        val activeKeys = activeEntries.map { normalizeKey(it.second) }.filter { it.isNotEmpty() }.toMutableSet()

        val completedIds = mutableListOf<String>()
        val updatesById = linkedMapOf<String, ExtractedTaskUpdate>()
        val newTasks = mutableListOf<ExtractedTaskDraft>()
        val newGoals = mutableListOf<ExtractedGoalDraft>()
        val seenGoalKeys = mutableSetOf<String>()
        val motivations = mutableListOf<String>()
        val clarifications = linkedSetOf<String>()
        var webQuery: String? = null

        val clauses = nonBlankNotes.flatMap { splitNoteIntoItems(it) }
        for (rawItem in clauses) {
            val item = stripLeadingConversationalFiller(rawItem)
            val lower = normalizePunctuation(item)
            if (lower.isEmpty()) continue

            if (isQuestion(item, lower)) {
                if (ABOUT_PLANNING_OR_TASK_QUESTION.containsMatchIn(lower)) {
                    clarifications += "Which task or goal would you like to add, update, or clarify?"
                }
                continue
            }

            if (lower.contains("because")) {
                motivations += item
            }
            if (lower.contains("learn")) {
                webQuery = webQuery ?: ("how to " + item.take(80))
            } else if (lower.contains("research")) {
                webQuery = webQuery ?: item.take(80)
            }

            val completedMatches = matchCompletionTargets(item, lower, activeEntries)
            if (completedMatches.isNotEmpty()) {
                completedIds.addAll(completedMatches)
                continue
            }

            if (isCompletionSentenceWithoutSpecificMatch(lower, activeEntries)) {
                val ambiguousNumbered = findAmbiguousTaskCandidates(lower, activeEntries)
                if (ambiguousNumbered.size > 1) {
                    clarifications += "Which task did you finish: ${ambiguousNumbered.joinToString(" or ")}?"
                }
                continue
            }

            val matchedUpdate = extractTaskUpdate(item, lower, activeEntries, today)
            if (matchedUpdate != null) {
                updatesById.putIfAbsent(matchedUpdate.taskId, matchedUpdate)
                continue
            }

            if (isExplicitUpdateWithoutTarget(lower)) {
                clarifications += "Which existing task would you like to update, and what should change?"
                continue
            }

            val goalMatch = extractGoal(item, lower, today)
            if (goalMatch != null) {
                val key = normalizeKey(goalMatch.goalTitle)
                if (key.isNotEmpty() && seenGoalKeys.add(key)) {
                    newGoals += goalMatch
                    motivations += item
                }
                continue
            }

            if (isAmbiguousActionRequest(lower)) {
                clarifications += buildClarificationForAmbiguousInput(lower)
                continue
            }

            if (isCasualOrConversational(item, lower)) {
                continue
            }

            if (FUTURE_OR_CONDITIONAL.containsMatchIn(lower) &&
                activeEntries.any { (_, title) -> isClauseAboutTask(lower, title) }
            ) {
                continue
            }

            val cleanedTitle = cleanTaskTitle(item)
            val key = normalizeKey(cleanedTitle)
            if (cleanedTitle.isNotEmpty() && key.isNotEmpty() && activeKeys.add(key)) {
                val (deadlineText, deadlineIso) = extractDeadline(lower, today)
                newTasks += ExtractedTaskDraft(
                    title = cleanedTitle.take(60),
                    timeBucket = detectTimeBucket(lower),
                    isUrgentTimeCrunch = detectUrgency(lower),
                    isRecurringDaily = detectRecurring(lower),
                    deadlineText = deadlineText,
                    deadlineIso = deadlineIso,
                    estimatedMinutes = extractEstimatedMinutes(lower),
                )
            }
        }

        val distinctCompleted = completedIds.distinct()
        val taskUpdates = updatesById.values.toList()
        val summary = buildSummary(
            newTasks = newTasks,
            newGoals = newGoals,
            completedIds = distinctCompleted,
            taskUpdates = taskUpdates,
            clarifications = clarifications.toList(),
        )

        return ExtractedDelta(
            newTasks = newTasks,
            newGoals = newGoals,
            completedTaskIds = distinctCompleted,
            coreMotivations = motivations.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            needsWebLookupQuery = webQuery,
            taskUpdates = taskUpdates,
            clarificationQuestions = clarifications.toList(),
            understandingSummary = summary,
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

    private fun splitNoteIntoItems(note: String): List<String> =
        note.split(SENTENCE_OR_LIST_SPLIT)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private fun matchCompletionTargets(
        rawClause: String,
        lowerClause: String,
        activeTasks: List<Pair<String, String>>,
    ): List<String> {
        val matched = mutableListOf<String>()
        for (subClause in lowerClause.split(SUBCLAUSE_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }) {
            if (!isAffirmativeCompletionClaim(subClause)) continue
            for ((taskId, title) in activeTasks) {
                if (isClauseAboutTask(subClause, title)) {
                    matched += taskId
                }
            }
        }
        return matched
    }

    private fun isAffirmativeCompletionClaim(clause: String): Boolean {
        if (!COMPLETION_WORDS.containsMatchIn(clause)) return false
        if (FUTURE_OR_CONDITIONAL.containsMatchIn(clause)) return false
        val tokens = tokenize(clause)
        if (tokens.any { it in NEGATIONS || it.endsWith("n't") }) return false
        if (tokens.any { it in INCOMPLETE_MARKERS }) return false
        return true
    }

    private fun isCompletionSentenceWithoutSpecificMatch(
        lowerClause: String,
        activeTasks: List<Pair<String, String>>,
    ): Boolean {
        if (!COMPLETION_WORDS.containsMatchIn(lowerClause)) return false
        // Any completion keyword (even negated/unrelated/partial) must not create a new task.
        return matchCompletionTargets(lowerClause, lowerClause, activeTasks).isEmpty()
    }

    private fun findAmbiguousTaskCandidates(
        lowerClause: String,
        activeTasks: List<Pair<String, String>>,
    ): List<String> {
        val clauseStems = tokenize(lowerClause)
            .filter { it !in TITLE_FILLER && it !in TITLE_VERBS && it.length >= 3 }
            .map(::stem)
            .toSet()
        if (clauseStems.isEmpty()) return emptyList()
        return activeTasks
            .map { it.second }
            .filter { title ->
                val titleStems = tokenize(title)
                    .filter { it !in TITLE_FILLER && it !in TITLE_VERBS && it.length >= 3 }
                    .map(::stem)
                titleStems.any { it in clauseStems }
            }
    }

    private fun extractTaskUpdate(
        rawClause: String,
        lowerClause: String,
        activeTasks: List<Pair<String, String>>,
        today: LocalDate,
    ): ExtractedTaskUpdate? {
        if (!UPDATE_HINT.containsMatchIn(lowerClause)) return null

        val target = activeTasks.firstOrNull { (_, title) -> isClauseAboutTask(lowerClause, title) }
            ?: return null

        val newBucket = if (TIME_CHANGE_HINT.containsMatchIn(lowerClause)) {
            detectTimeBucket(lowerClause).takeIf { it != TimeBucket.ANY }
        } else {
            null
        }
        val urgencyChange = when {
            NOT_URGENT_REGEX.containsMatchIn(lowerClause) -> false
            MAKE_URGENT_REGEX.containsMatchIn(lowerClause) -> true
            else -> null
        }
        val newTitle = RENAME_REGEX.find(rawClause)?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
        val minutes = extractEstimatedMinutes(lowerClause)
        val (deadlineText, deadlineIso) = extractDeadline(lowerClause, today)

        val update = ExtractedTaskUpdate(
            taskId = target.first,
            newTitle = newTitle,
            newTimeBucket = newBucket,
            isUrgentTimeCrunch = urgencyChange,
            deadlineText = deadlineText,
            deadlineIso = deadlineIso,
            estimatedMinutes = minutes,
        )
        return update.takeIf {
            it.newTitle != null || it.newTimeBucket != null || it.isUrgentTimeCrunch != null ||
                it.deadlineText != null || it.deadlineIso != null || it.estimatedMinutes != null
        }
    }

    private fun isExplicitUpdateWithoutTarget(lowerClause: String): Boolean =
        UPDATE_COMMAND_VERB.containsMatchIn(lowerClause) &&
            GENERIC_TASK_NOUN.containsMatchIn(lowerClause)

    private fun extractGoal(
        rawClause: String,
        lowerClause: String,
        today: LocalDate,
    ): ExtractedGoalDraft? {
        val match = EXPLICIT_GOAL_PREFIX.find(rawClause) ?: return null
        val goalTitle = match.groupValues[1].trim().trimEnd('.', '!')
        if (goalTitle.isEmpty()) return null
        val (deadlineText, deadlineIso) = extractDeadline(lowerClause, today)
        return ExtractedGoalDraft(
            goalTitle = goalTitle.take(80),
            orderedSteps = listOf(
                "Define the first concrete milestone for $goalTitle",
                "Schedule a focused starter block",
                "Review progress and adjust next steps",
            ),
            deadlineText = deadlineText,
            deadlineIso = deadlineIso,
        )
    }

    private fun isQuestion(rawClause: String, lowerClause: String): Boolean =
        rawClause.trimEnd().endsWith("?") || QUESTION_START.containsMatchIn(lowerClause)

    private fun isAmbiguousActionRequest(lowerClause: String): Boolean =
        AMBIGUOUS_PHRASES.any { it.containsMatchIn(lowerClause) }

    private fun buildClarificationForAmbiguousInput(lowerClause: String): String = when {
        VAGUE_TIME_WORDS.containsMatchIn(lowerClause) ->
            "What exact task and target date or time of day would you like to schedule?"
        else ->
            "Could you clarify the specific task or goal you want to capture?"
    }

    private fun isCasualOrConversational(rawClause: String, lowerClause: String): Boolean {
        val tokens = tokenize(lowerClause)
        if (tokens.isEmpty()) return true
        if (GREETING_OR_ACK.matches(lowerClause.trim('.', '!', ' '))) return true
        if (CASUAL_REFLECTION.containsMatchIn(lowerClause)) return true
        if (tokens.any { it in NEGATIONS || it.endsWith("n't") } &&
            !EXPLICIT_TASK_INTENT.containsMatchIn(lowerClause)
        ) {
            return true
        }
        // Single casual words without action intent (e.g. "hmm", "later", "nice") should not become tasks.
        if (tokens.size == 1 && !ACTION_VERBS.contains(tokens.first())) return true
        return false
    }

    private fun cleanTaskTitle(rawClause: String): String =
        rawClause.trim()
            .replace(LEADING_TASK_PREFIX, "")
            .trim()
            .trimEnd('.', '!')

    private fun stripLeadingConversationalFiller(rawClause: String): String {
        var cleaned = rawClause.trim()
        while (true) {
            val next = cleaned.replace(LEADING_FILLER_PREFIX, "").trim()
            if (next == cleaned) return cleaned
            cleaned = next
        }
    }

    private fun isClauseAboutTask(clause: String, taskTitle: String): Boolean {
        val normalizedClause = normalizeWhitespace(clause)
        val normalizedTitle = normalizeWhitespace(taskTitle.lowercase(Locale.ROOT))
        if (normalizedTitle.isNotEmpty() && normalizedClause.contains(normalizedTitle)) {
            return true
        }
        val clauseTokens = tokenize(clause)
        val titleTokens = tokenize(taskTitle)
        val titleNumbers = titleTokens.filter { token -> token.all(Char::isDigit) }
        if (!clauseTokens.containsAll(titleNumbers)) return false

        val clauseStems = clauseTokens.map(::stem).toSet()
        var titleStems = titleTokens
            .filter { it !in TITLE_FILLER && it !in TITLE_VERBS && it.length >= 3 }
            .map(::stem)
            .distinct()
        if (titleStems.isEmpty()) {
            titleStems = titleTokens.filter { it !in TITLE_FILLER && it.length >= 2 }.map(::stem).distinct()
        }
        if (titleStems.isEmpty()) return false
        val required = (titleStems.size + 1) / 2
        return titleStems.count { it in clauseStems } >= required
    }

    private fun detectTimeBucket(lower: String): TimeBucket = when {
        lower.contains("morning") -> TimeBucket.MORNING
        lower.contains("afternoon") -> TimeBucket.AFTERNOON
        lower.contains("evening") -> TimeBucket.EVENING
        lower.contains("night") -> TimeBucket.NIGHT
        else -> TimeBucket.ANY
    }

    private fun detectUrgency(lower: String): Boolean =
        URGENCY_HINT.containsMatchIn(lower)

    private fun detectRecurring(lower: String): Boolean =
        RECURRING_HINT.containsMatchIn(lower)

    private fun extractEstimatedMinutes(lower: String): Int? {
        DURATION_MIN_REGEX.find(lower)?.let { match ->
            return match.groupValues[1].toIntOrNull()?.takeIf { it > 0 }
        }
        DURATION_HOUR_REGEX.find(lower)?.let { match ->
            val hours = match.groupValues[1].toDoubleOrNull() ?: return null
            return (hours * 60.0).roundToInt().takeIf { it > 0 }
        }
        return null
    }

    private fun extractDeadline(lower: String, today: LocalDate): Pair<String?, String?> {
        if (VAGUE_DEADLINE_REGEX.containsMatchIn(lower)) {
            val vagueText = VAGUE_DEADLINE_REGEX.find(lower)?.value
            return vagueText to null
        }

        ISO_DATE_REGEX.find(lower)?.let { match ->
            val iso = parseValidIso(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt())
            if (iso != null) return match.value to iso.toString()
        }
        if (DAY_AFTER_TOMORROW_REGEX.containsMatchIn(lower)) {
            return "day after tomorrow" to today.plusDays(2).toString()
        }
        TOMORROW_REGEX.find(lower)?.let { match ->
            return match.value to today.plusDays(1).toString()
        }
        TODAY_REGEX.find(lower)?.let { match ->
            return match.value to today.toString()
        }
        IN_N_UNITS_REGEX.find(lower)?.let { match ->
            val amount = NUMBER_WORDS[match.groupValues[1]] ?: match.groupValues[1].toLongOrNull()
            if (amount != null && amount > 0) {
                val date = if (match.groupValues[2].startsWith("week")) {
                    today.plusWeeks(amount)
                } else {
                    today.plusDays(amount)
                }
                return match.value to date.toString()
            }
        }
        NEXT_WEEKDAY_REGEX.find(lower)?.let { match ->
            val day = WEEKDAYS[match.groupValues[1]] ?: return@let
            val diff = (day.value - today.dayOfWeek.value + 7) % 7
            val resolved = today.plusDays(if (diff == 0) 7L else diff.toLong())
            return match.value to resolved.toString()
        }
        THIS_OR_BARE_WEEKDAY_REGEX.find(lower)?.let { match ->
            val isExplicitThis = match.groupValues[1].isNotEmpty()
            val day = WEEKDAYS[match.groupValues[2]] ?: return@let
            if (!isExplicitThis && day == today.dayOfWeek) {
                return match.value to null
            }
            val diff = (day.value - today.dayOfWeek.value + 7) % 7
            return match.value to today.plusDays(diff.toLong()).toString()
        }
        return null to null
    }

    private fun parseValidIso(year: Int, month: Int, day: Int): LocalDate? {
        if (year !in 1900..2200) return null
        return try {
            LocalDate.of(year, month, day)
        } catch (_: DateTimeException) {
            null
        }
    }

    private fun buildSummary(
        newTasks: List<ExtractedTaskDraft>,
        newGoals: List<ExtractedGoalDraft>,
        completedIds: List<String>,
        taskUpdates: List<ExtractedTaskUpdate>,
        clarifications: List<String>,
    ): String {
        val parts = mutableListOf<String>()
        if (newTasks.isNotEmpty()) parts += "added ${newTasks.size} task(s)"
        if (newGoals.isNotEmpty()) parts += "created ${newGoals.size} goal plan(s)"
        if (taskUpdates.isNotEmpty()) parts += "updated ${taskUpdates.size} task(s)"
        if (completedIds.isNotEmpty()) parts += "completed ${completedIds.size} task(s)"
        if (clarifications.isNotEmpty()) parts += "need clarification on ${clarifications.size} point(s)"
        return if (parts.isEmpty()) {
            "Noted your message; no tasks or updates detected."
        } else {
            parts.joinToString(", ").replaceFirstChar { it.uppercaseChar() } + "."
        }
    }

    private fun normalizePunctuation(value: String): String =
        value.lowercase(Locale.ROOT)
            .replace('\u2019', '\'')
            .replace('\u2018', '\'')
            .trim()

    private fun normalizeWhitespace(value: String): String =
        value.trim().lowercase(Locale.ROOT).replace(WHITESPACE_REGEX, " ")

    private fun normalizeKey(title: String): String =
        tokenize(title).filter { it !in TITLE_FILLER }.joinToString(" ") { stem(it) }

    private fun tokenize(text: String): List<String> =
        TOKEN_REGEX.findAll(normalizePunctuation(text))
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
        val WHITESPACE_REGEX = Regex("""\s+""")
        val TOKEN_REGEX = Regex("""[a-z0-9']+""")
        val SENTENCE_OR_LIST_SPLIT = Regex("""(?<=[.!?])\s+|\n+|;""")
        val SUBCLAUSE_SPLIT = Regex("""[.!?;,\n]+|\b(?:and|but|however|although|though|while|whereas)\b""")

        val COMPLETION_WORDS = Regex(
            """\b(?:done|finished|completed|wrapped up|submitted|handed in|turned in|crossed off|ticked off)\b""",
        )
        val FUTURE_OR_CONDITIONAL = Regex(
            """\b(?:will|won't|gonna|going to|need to|needs to|have to|has to|want to|wanna|""" +
                """plan to|planning to|should|must|try to|trying to|about to|supposed to|if|unless)\b""",
        )
        val NEGATIONS = setOf(
            "not", "no", "never", "none", "neither", "nor", "cannot", "without",
            "dont", "didnt", "havent", "hasnt", "hadnt", "isnt", "wasnt", "wont", "cant",
            "couldnt", "wouldnt", "shouldnt", "arent", "werent", "aint",
        )
        val INCOMPLETE_MARKERS = setOf(
            "almost", "nearly", "halfway", "half", "partly", "partially", "still", "barely",
            "hardly", "unfinished", "incomplete", "undone",
        )

        val UPDATE_HINT = Regex(
            """\b(?:move|reschedule|shift|change|rename|update|make|mark|set|switch|delay|push)\b|\b(?:takes?|spend)\s+\d+|\bdue\b""",
        )
        val UPDATE_COMMAND_VERB = Regex("""\b(?:move|reschedule|shift|change|rename|update)\b""")
        val GENERIC_TASK_NOUN = Regex("""\b(?:my\s+task|that\s+task|the\s+task|it|something|stuff|things)\b""")
        val TIME_CHANGE_HINT = Regex("""\b(?:to|in|at|for|morning|afternoon|evening|night)\b""")
        val MAKE_URGENT_REGEX = Regex("""\b(?:make|mark|set)\b.*\burgent\b|\bis\s+(?:urgent|high priority)\b""")
        val NOT_URGENT_REGEX = Regex("""\b(?:not\s+urgent|low\s+priority|no\s+longer\s+urgent)\b""")
        val RENAME_REGEX = Regex("""(?i)\b(?:rename|change)\s+(.+?)\s+to\s+(.+)$""")

        val EXPLICIT_GOAL_PREFIX = Regex("""(?i)^(?:my\s+goal\s+is\s+(?:to\s+)?|long[- ]term\s+goal\s*[:\-]?\s*|goal\s*[:\-]\s*)(.+)$""")
        val QUESTION_START = Regex("""^(?:what|why|how|when|where|who|which|should\s+i|could\s+i|can\s+i|did\s+i|is\s+it|are\s+we)\b""")
        val ABOUT_PLANNING_OR_TASK_QUESTION = Regex("""\b(?:do|focus|start|plan|task|tasks|done|finish|study|schedule|work)\b""")

        val AMBIGUOUS_PHRASES = listOf(
            Regex("""^(?:help\s+me\s+plan(?:\s+something|\s+things)?|plan\s+something|do\s+something|handle\s+(?:the\s+)?(?:stuff|things?)|work\s+on\s+(?:stuff|things?)|need\s+to\s+do\s+(?:some\s+)?(?:stuff|things?))$"""),
            Regex("""^(?:do|handle|finish)\s+(?:that|this|it|something)(?:\s+(?:soon|later|eventually))?$"""),
        )
        val VAGUE_TIME_WORDS = Regex("""\b(?:soon|eventually|sometime|later|next week|next month)\b""")

        val GREETING_OR_ACK = Regex(
            """^(?:hi+|hello+|hey+|good\s+(?:morning|afternoon|evening|night)|thanks?|thank\s+you|ok|okay|k|cool|nice|great|sure|alright|yes|no|nope|yep|yeah|hmm+|lol|haha|bye|goodnight|sounds\s+good|got\s+it)$""",
        )
        val CASUAL_REFLECTION = Regex(
            """^(?:i\s+feel\b|(?:i'm|i\s+am)\s+(?:just\s+|so\s+)?(?:feeling\s+)?(?:tired|exhausted|bored|happy|sad|stressed|anxious|overwhelmed|confused|lost|stuck|fine|good|okay|busy)|feeling\s+(?:tired|stressed|overwhelmed|stuck|good|down)|just\s+(?:thinking|venting|checking|saying)|today\s+was\s+|having\s+a\s+(?:rough|hard|long|good)\s+day|not\s+sure\s+what\s+to\s+do|maybe\s+later|nothing\s+much|never\s*mind)""",
        )
        val EXPLICIT_TASK_INTENT = Regex("""^(?:todo|task|remind me|add|need to|have to|must|should)\b""")
        val LEADING_FILLER_PREFIX = Regex(
            """(?i)^(?:hi+|hello+|hey+|ok|okay|alright|sure|well|yeah|yep|yes|no|hmm+|thanks?|thank\s+you)(?:[,\s\-:]+|$)""",
        )
        val LEADING_TASK_PREFIX = Regex("""(?i)^(?:todo\s*[:\-]\s*|task\s*[:\-]\s*|remind\s+me\s+to\s+)""")

        val URGENCY_HINT = Regex("""\b(?:tomorrow|tmrw|today|tonight|urgent|asap|deadline)\b""")
        val RECURRING_HINT = Regex("""\b(?:daily|every\s+day|everyday|each\s+(?:day|morning|evening|night))\b""")

        val DURATION_MIN_REGEX = Regex("""\b(\d{1,3})\s*(?:min|mins|minute|minutes)\b""")
        val DURATION_HOUR_REGEX = Regex("""\b(\d+(?:\.\d+)?)\s*(?:hr|hrs|hour|hours)\b""")

        val WEEKDAYS = mapOf(
            "monday" to DayOfWeek.MONDAY,
            "tuesday" to DayOfWeek.TUESDAY,
            "wednesday" to DayOfWeek.WEDNESDAY,
            "thursday" to DayOfWeek.THURSDAY,
            "friday" to DayOfWeek.FRIDAY,
            "saturday" to DayOfWeek.SATURDAY,
            "sunday" to DayOfWeek.SUNDAY,
        )
        val WEEKDAY_NAMES = WEEKDAYS.keys.joinToString("|")
        val NUMBER_WORDS = mapOf(
            "a" to 1L, "an" to 1L, "one" to 1L, "two" to 2L, "three" to 3L,
            "four" to 4L, "five" to 5L, "six" to 6L, "seven" to 7L,
            "eight" to 8L, "nine" to 9L, "ten" to 10L,
        )
        val VAGUE_DEADLINE_REGEX = Regex("""\b(?:next\s+(?:week|month|year|weekend)|this\s+weekend|end\s+of\s+(?:the\s+)?(?:week|month|year)|soon|whenever|sometime|yesterday|last\s+(?:$WEEKDAY_NAMES))\b""")
        val ISO_DATE_REGEX = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""")
        val DAY_AFTER_TOMORROW_REGEX = Regex("""\bday after tomorrow\b""")
        val TOMORROW_REGEX = Regex("""\b(?:tomorrow|tmrw)\b""")
        val TODAY_REGEX = Regex("""\b(?:today|tonight)\b""")
        val IN_N_UNITS_REGEX = Regex("""\bin\s+(\d{1,3}|${NUMBER_WORDS.keys.joinToString("|")})\s+(day|days|week|weeks)\b""")
        val NEXT_WEEKDAY_REGEX = Regex("""\bnext\s+($WEEKDAY_NAMES)\b""")
        val THIS_OR_BARE_WEEKDAY_REGEX = Regex("""\b(this\s+)?($WEEKDAY_NAMES)\b""")

        val ACTION_VERBS = setOf(
            "prepare", "finish", "complete", "buy", "call", "email", "send", "read", "write",
            "study", "revise", "review", "practice", "submit", "clean", "pay", "book", "schedule",
            "fix", "build", "update", "create", "make", "plan", "organize", "check", "workout",
            "exercise", "meditate", "cook", "draft", "watch", "learn", "research", "solve",
            "attend", "meet", "upload", "deploy", "test", "debug", "play", "walk", "run", "pack",
        )
        val TITLE_FILLER = setOf(
            "a", "an", "the", "my", "our", "your", "to", "of", "for", "and", "with", "on", "in",
            "at", "it", "this", "that", "i", "me", "up", "out", "is", "be",
        )
        val TITLE_VERBS = setOf("finish", "complete", "do", "done", "submit")
    }
}
