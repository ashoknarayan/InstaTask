package com.instatask.core.ai

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DateNormalizerTest {
    private val normalizer = DateNormalizer(ZoneId.of("UTC"))

    // Monday
    private val today = LocalDate.of(2026, 12, 21)

    private fun n(text: String?, ref: LocalDate = today) = normalizer.normalize(text, ref)

    @Test
    fun missingBlankAndUnrelatedTextStayNull() {
        assertNull(n(null))
        assertNull(n(""))
        assertNull(n("   "))
        assertNull(n("whenever you get a chance"))
        assertNull(n("soon"))
    }

    @Test
    fun parsesIsoDates() {
        assertEquals(LocalDate.of(2026, 12, 25), n("2026-12-25"))
        assertEquals(LocalDate.of(2026, 12, 25), n("due 2026-12-25 please"))
    }

    @Test
    fun invalidIsoDatesStayNull() {
        assertNull(n("2026-02-30"))
        assertNull(n("2026-13-01"))
        assertNull(n("2026-00-10"))
        assertNull(n("0000-01-01"))
        assertNull(n("9999-12-31"))
    }

    @Test
    fun leapDayIsAcceptedOnlyInLeapYears() {
        assertEquals(LocalDate.of(2028, 2, 29), n("2028-02-29"))
        assertNull(n("2027-02-29"))
    }

    @Test
    fun resolvesTodayAndTomorrow() {
        assertEquals(today, n("today"))
        assertEquals(today, n("tonight"))
        assertEquals(LocalDate.of(2026, 12, 22), n("tomorrow"))
        assertEquals(LocalDate.of(2026, 12, 22), n("TOMORROW"))
        assertEquals(LocalDate.of(2026, 12, 22), n("tmrw"))
    }

    @Test
    fun dayAfterTomorrowIsNotConfusedWithTomorrow() {
        assertEquals(LocalDate.of(2026, 12, 23), n("the day after tomorrow"))
    }

    @Test
    fun nextWeekdayMatchesContractExample() {
        // Contract example: "next Friday" -> 2026-12-25 when today is Monday 2026-12-21.
        assertEquals(LocalDate.of(2026, 12, 25), n("next Friday"))
        assertEquals(LocalDate.of(2026, 12, 25), n("finish it by next Friday evening"))
    }

    @Test
    fun bareAndThisWeekdayUseUpcomingOccurrence() {
        assertEquals(LocalDate.of(2026, 12, 25), n("friday"))
        assertEquals(LocalDate.of(2026, 12, 25), n("this friday"))
        assertEquals(LocalDate.of(2026, 12, 25), n("on Friday"))
    }

    @Test
    fun bareWeekdayThatIsTodayIsAmbiguousButThisWeekdayIsToday() {
        assertNull(n("monday")) // today is Monday: today or next week? don't guess
        assertEquals(today, n("this monday"))
    }

    @Test
    fun nextWeekdayOnTheSameWeekdayMeansSevenDaysLater() {
        assertEquals(LocalDate.of(2026, 12, 28), n("next monday"))
    }

    @Test
    fun resolvesInNDaysAndWeeks() {
        assertEquals(LocalDate.of(2026, 12, 24), n("in 3 days"))
        assertEquals(LocalDate.of(2026, 12, 28), n("in a week"))
        assertEquals(LocalDate.of(2027, 1, 4), n("in 2 weeks"))
        assertEquals(LocalDate.of(2026, 12, 26), n("in five days"))
    }

    @Test
    fun crossesYearBoundary() {
        assertEquals(
            LocalDate.of(2027, 1, 1),
            n("tomorrow", LocalDate.of(2026, 12, 31)),
        )
    }

    @Test
    fun resultDependsOnlyOnInjectedReferenceDate() {
        val a = n("tomorrow", LocalDate.of(2026, 1, 1))
        val b = n("tomorrow", LocalDate.of(2026, 6, 15))
        assertEquals(LocalDate.of(2026, 1, 2), a)
        assertEquals(LocalDate.of(2026, 6, 16), b)
    }

    @Test
    fun vagueOrPastPhrasesStayNull() {
        assertNull(n("next week"))
        assertNull(n("next month"))
        assertNull(n("this weekend"))
        assertNull(n("end of the month"))
        assertNull(n("yesterday"))
        assertNull(n("last friday"))
    }

    @Test
    fun conflictingDatesInOneTextStayNull() {
        assertNull(n("tomorrow or friday"))
        assertNull(n("tomorrow or next week"))
    }

    @Test
    fun sameDateStatedTwiceIsNotAmbiguous() {
        assertEquals(LocalDate.of(2026, 12, 22), n("tomorrow, that is 2026-12-22"))
    }

    @Test
    fun normalizeToIsoReturnsIsoStringOrNull() {
        assertEquals("2026-12-25", normalizer.normalizeToIso("next friday", today))
        assertNull(normalizer.normalizeToIso("next week", today))
    }

    @Test
    fun parseIsoIsStrict() {
        assertEquals(LocalDate.of(2026, 12, 25), normalizer.parseIso("2026-12-25"))
        assertEquals(LocalDate.of(2026, 12, 25), normalizer.parseIso(" 2026-12-25 "))
        assertNull(normalizer.parseIso(null))
        assertNull(normalizer.parseIso(""))
        assertNull(normalizer.parseIso("25-12-2026"))
        assertNull(normalizer.parseIso("2026-02-30"))
        assertNull(normalizer.parseIso("tomorrow"))
    }
}
