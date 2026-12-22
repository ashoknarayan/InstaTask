package com.instatask.core.ai

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Deterministic normalizer for explicitly stated dates.
 *
 * It only understands a small, well-defined set of phrases and returns `null` for anything
 * missing, unparseable, or ambiguous. It never invents a deadline.
 *
 * Supported (case-insensitive, may appear inside a longer sentence):
 * - ISO calendar dates: `2026-12-25` (must be a real calendar date)
 * - `today`, `tonight`, `tomorrow`, `tmrw`, `day after tomorrow`
 * - `in 3 days`, `in 2 weeks`, `in a week` (digits, or one..ten)
 * - `friday`: the upcoming such weekday. If today already is that weekday the text is
 *   ambiguous (today or next week?) and the result is `null`
 * - `this friday`: the nearest such weekday on or after the reference date
 * - `next friday`: the nearest such weekday strictly after the reference date
 *
 * Deliberately NOT resolved (returns `null`): `next week`, `next month`, `this weekend`,
 * `end of month`, `yesterday`, `last friday`, and text that contains two different dates.
 *
 * The reference date is injectable so results are reproducible in tests.
 */
class DateNormalizer(
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    /** Today's date in this normalizer's [zoneId]. */
    fun today(): LocalDate = LocalDate.now(zoneId)

    /**
     * Returns the single date explicitly stated in [text], relative to [today], or `null`.
     */
    fun normalize(text: String?, today: LocalDate = today()): LocalDate? {
        if (text.isNullOrBlank()) return null

        var remaining = " " + text.lowercase(Locale.ROOT) + " "
        val found = mutableSetOf<LocalDate>()
        var ambiguous = false

        for (rule in rules) {
            remaining = rule.regex.replace(remaining) { match ->
                when (val outcome = rule.resolve(match, today)) {
                    null -> ambiguous = true
                    else -> found += outcome
                }
                " " // consume the matched text so later rules cannot match it again
            }
        }

        return if (ambiguous || found.size != 1) null else found.single()
    }

    /** Same as [normalize] but returns the ISO-8601 string (`yyyy-MM-dd`) or `null`. */
    fun normalizeToIso(text: String?, today: LocalDate = today()): String? =
        normalize(text, today)?.toString()

    /** Strictly parses an ISO `yyyy-MM-dd` string. Returns `null` if blank or not a real date. */
    fun parseIso(value: String?): LocalDate? {
        val trimmed = value?.trim().orEmpty()
        val match = ISO_EXACT.matchEntire(trimmed) ?: return null
        return toDate(match)
    }

    private class Rule(
        val regex: Regex,
        /** Returns the resolved date, or `null` to flag the text as ambiguous/invalid. */
        val resolve: (MatchResult, LocalDate) -> LocalDate?,
    )

    private val rules: List<Rule> = listOf(
        Rule(ISO_ANYWHERE) { m, _ -> toDate(m) },
        Rule(Regex("""\bday after tomorrow\b""")) { _, today -> today.plusDays(2) },
        // Phrases we recognise but refuse to guess at: they make the whole text ambiguous.
        Rule(Regex("""\b(?:next|this|last)\s+(?:week|month|year|weekend)\b""")) { _, _ -> null },
        Rule(Regex("""\bend of (?:the )?(?:week|month|year)\b""")) { _, _ -> null },
        Rule(Regex("""\byesterday\b""")) { _, _ -> null },
        Rule(Regex("""\blast\s+(?:$WEEKDAY_NAMES)\b""")) { _, _ -> null },
        Rule(Regex("""\b(?:tomorrow|tmrw)\b""")) { _, today -> today.plusDays(1) },
        Rule(Regex("""\b(?:today|tonight)\b""")) { _, today -> today },
        Rule(IN_N_UNITS) { m, today ->
            val amount = NUMBER_WORDS[m.groupValues[1]] ?: m.groupValues[1].toLongOrNull()
            if (amount == null) {
                null
            } else if (m.groupValues[2].startsWith("week")) {
                today.plusWeeks(amount)
            } else {
                today.plusDays(amount)
            }
        },
        Rule(Regex("""\bnext\s+($WEEKDAY_NAMES)\b""")) { m, today ->
            strictlyAfter(today, WEEKDAYS.getValue(m.groupValues[1]))
        },
        Rule(Regex("""\b(this\s+)?($WEEKDAY_NAMES)\b""")) { m, today ->
            val target = WEEKDAYS.getValue(m.groupValues[2])
            val explicitlyThis = m.groupValues[1].isNotEmpty()
            // A bare weekday that is today is ambiguous ("Monday" said on a Monday), so don't guess.
            if (!explicitlyThis && target == today.dayOfWeek) null else onOrAfter(today, target)
        },
    )

    private fun onOrAfter(today: LocalDate, target: DayOfWeek): LocalDate {
        val diff = (target.value - today.dayOfWeek.value + 7) % 7
        return today.plusDays(diff.toLong())
    }

    private fun strictlyAfter(today: LocalDate, target: DayOfWeek): LocalDate {
        val diff = (target.value - today.dayOfWeek.value + 7) % 7
        return today.plusDays(if (diff == 0) 7L else diff.toLong())
    }

    private fun toDate(match: MatchResult): LocalDate? {
        val year = match.groupValues[1].toInt()
        if (year !in MIN_YEAR..MAX_YEAR) return null
        return try {
            LocalDate.of(year, match.groupValues[2].toInt(), match.groupValues[3].toInt())
        } catch (_: DateTimeException) {
            null
        }
    }

    private companion object {
        val WEEKDAYS: Map<String, DayOfWeek> = mapOf(
            "monday" to DayOfWeek.MONDAY,
            "tuesday" to DayOfWeek.TUESDAY,
            "wednesday" to DayOfWeek.WEDNESDAY,
            "thursday" to DayOfWeek.THURSDAY,
            "friday" to DayOfWeek.FRIDAY,
            "saturday" to DayOfWeek.SATURDAY,
            "sunday" to DayOfWeek.SUNDAY,
        )
        val WEEKDAY_NAMES: String = WEEKDAYS.keys.joinToString("|")

        val NUMBER_WORDS: Map<String, Long> = mapOf(
            "a" to 1L, "an" to 1L, "one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L,
            "five" to 5L, "six" to 6L, "seven" to 7L, "eight" to 8L, "nine" to 9L, "ten" to 10L,
        )

        /** Rejects obvious garbage such as `0000-01-01` or `9999-12-31`. */
        const val MIN_YEAR = 1900
        const val MAX_YEAR = 2200

        val IN_N_UNITS = Regex(
            """\bin\s+(\d{1,3}|${NUMBER_WORDS.keys.joinToString("|")})\s+(day|days|week|weeks)\b""",
        )

        val ISO_ANYWHERE = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""")
        val ISO_EXACT = Regex("""(\d{4})-(\d{2})-(\d{2})""")
    }
}
