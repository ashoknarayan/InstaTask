package com.instatask.core.ai

import com.instatask.core.model.TimeBucket
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractionValidatorTest {
    private val validator = ExtractionValidator(DateNormalizer(ZoneId.of("UTC")))

    // Monday
    private val today = LocalDate.of(2026, 12, 21)

    private val active = listOf(
        "t1" to "Finish assignment",
        "t2" to "Buy groceries",
    )

    private fun run(delta: ExtractedDelta, vararg texts: String) =
        validator.validate(delta, active, texts.toList(), today)

    private fun completing(vararg ids: String) = ExtractedDelta(completedTaskIds = ids.toList())

    // ------------------------------------------------------------ completedTaskIds

    @Test
    fun keepsCompletionWithExplicitEvidence() {
        val result = run(completing("t1"), "I finished the assignment")
        assertEquals(listOf("t1"), result.completedTaskIds)
    }

    @Test
    fun dropsUnknownCompletedTaskIds() {
        val result = run(completing("ghost", "t1"), "I finished the assignment")
        assertEquals(listOf("t1"), result.completedTaskIds)
    }

    @Test
    fun dropsCompletionWhenThereIsNoEvidenceText() {
        assertTrue(run(completing("t1")).completedTaskIds.isEmpty())
    }

    @Test
    fun rejectsNegatedDone() {
        assertTrue(run(completing("t1"), "I am not done with the assignment").completedTaskIds.isEmpty())
        assertTrue(run(completing("t1"), "I haven't finished the assignment yet").completedTaskIds.isEmpty())
        assertTrue(run(completing("t1"), "I didn't complete the assignment").completedTaskIds.isEmpty())
        assertTrue(run(completing("t1"), "I'm not done with the assignment").completedTaskIds.isEmpty())
        assertTrue(run(completing("t1"), "never finished the assignment").completedTaskIds.isEmpty())
    }

    @Test
    fun rejectsUnrelatedDone() {
        assertTrue(run(completing("t1"), "I'm done for the day").completedTaskIds.isEmpty())
        assertTrue(run(completing("t1"), "Finished the laundry").completedTaskIds.isEmpty())
    }

    @Test
    fun rejectsFutureOrConditionalCompletion() {
        assertTrue(run(completing("t1"), "I will finish the assignment tomorrow").completedTaskIds.isEmpty())
        assertTrue(run(completing("t1"), "I need to finish the assignment").completedTaskIds.isEmpty())
        assertTrue(run(completing("t1"), "If I finished the assignment I could relax").completedTaskIds.isEmpty())
    }

    @Test
    fun rejectsPartialProgress() {
        assertTrue(run(completing("t1"), "almost done with the assignment").completedTaskIds.isEmpty())
        assertTrue(run(completing("t1"), "the assignment is half done").completedTaskIds.isEmpty())
    }

    @Test
    fun judgesEachClauseSeparately() {
        val result = run(
            completing("t1", "t2"),
            "I finished the groceries but I'm not done with the assignment",
        )
        assertEquals(listOf("t2"), result.completedTaskIds)
    }

    @Test
    fun matchesTaskWordsDespitePluralsAndCase() {
        val result = run(completing("t2"), "DONE with the grocery shopping.")
        assertEquals(listOf("t2"), result.completedTaskIds)
    }

    @Test
    fun evidenceMayComeFromAnyUserText() {
        val result = run(completing("t2"), "random note", "ok so I completed the groceries")
        assertEquals(listOf("t2"), result.completedTaskIds)
    }

    @Test
    fun duplicateCompletedIdsCollapse() {
        val result = run(completing("t1", "t1"), "assignment done")
        assertEquals(listOf("t1"), result.completedTaskIds)
    }

    @Test
    fun questionsAreNotCompletionEvidence() {
        assertTrue(run(completing("t1"), "Did I finish the assignment?").completedTaskIds.isEmpty())
        assertTrue(run(completing("t1"), "Is the assignment done?").completedTaskIds.isEmpty())
        // ...but a statement after a question still counts.
        assertEquals(
            listOf("t1"),
            run(completing("t1"), "Is it done? Yes, I finished the assignment.").completedTaskIds,
        )
    }

    @Test
    fun quotedNegationStillCountsAsNegation() {
        assertTrue(run(completing("t1"), "'not' done with the assignment").completedTaskIds.isEmpty())
    }

    @Test
    fun quotedTaskWordsStillMatch() {
        assertEquals(listOf("t1"), run(completing("t1"), "I finished the 'assignment'").completedTaskIds)
    }

    @Test
    fun numberedTasksNeedTheirNumberInTheEvidence() {
        val numbered = listOf("a1" to "Finish assignment 1", "a2" to "Finish assignment 2")
        val delta = ExtractedDelta(completedTaskIds = listOf("a1", "a2"))
        val result = validator.validate(delta, numbered, listOf("I finished assignment 2"), today)
        assertEquals(listOf("a2"), result.completedTaskIds)
        val noNumber = validator.validate(delta, numbered, listOf("I finished the assignment"), today)
        assertTrue(noNumber.completedTaskIds.isEmpty())
    }

    @Test
    fun pronounOnlyEvidenceIsNotEnough() {
        assertTrue(run(completing("t1", "t2"), "I'm done with it").completedTaskIds.isEmpty())
    }

    // ------------------------------------------------------------ taskUpdates

    @Test
    fun dropsUpdatesForUnknownTasks() {
        val delta = ExtractedDelta(
            taskUpdates = listOf(
                ExtractedTaskUpdate(taskId = "ghost", newTitle = "x"),
                ExtractedTaskUpdate(taskId = "t1", newTitle = "Finish essay"),
            ),
        )
        val result = run(delta)
        assertEquals(listOf("t1"), result.taskUpdates.map { it.taskId })
    }

    @Test
    fun dropsEmptyAndRepeatedUpdates() {
        val delta = ExtractedDelta(
            taskUpdates = listOf(
                ExtractedTaskUpdate(taskId = "t1", newTitle = "   "),
                ExtractedTaskUpdate(taskId = "t2", newTimeBucket = TimeBucket.MORNING),
                ExtractedTaskUpdate(taskId = "t2", newTimeBucket = TimeBucket.EVENING),
            ),
        )
        val result = run(delta)
        assertEquals(1, result.taskUpdates.size)
        assertEquals(TimeBucket.MORNING, result.taskUpdates.single().newTimeBucket)
    }

    @Test
    fun trimsUpdateIdsAndSkipsAnEmptyFirstUpdateForTheSameTask() {
        val delta = ExtractedDelta(
            taskUpdates = listOf(
                ExtractedTaskUpdate(taskId = "t1"),
                ExtractedTaskUpdate(taskId = " t1 ", newTitle = "Write essay"),
            ),
        )
        val update = run(delta).taskUpdates.single()
        assertEquals("t1", update.taskId)
        assertEquals("Write essay", update.newTitle)
    }

    @Test
    fun updateDeadlinesAreNormalizedAndBadMinutesRemoved() {
        val delta = ExtractedDelta(
            taskUpdates = listOf(
                ExtractedTaskUpdate(taskId = "t1", deadlineText = "tomorrow", estimatedMinutes = -5),
            ),
        )
        val update = run(delta).taskUpdates.single()
        assertEquals("2026-12-22", update.deadlineIso)
        assertNull(update.estimatedMinutes)
    }

    // ------------------------------------------------------------ new tasks

    @Test
    fun dropsNewTaskDuplicatingActiveTask() {
        val delta = ExtractedDelta(
            newTasks = listOf(
                ExtractedTaskDraft(title = "Finish the assignment!"),
                ExtractedTaskDraft(title = "Call mom"),
            ),
        )
        assertEquals(listOf("Call mom"), run(delta).newTasks.map { it.title })
    }

    @Test
    fun dropsDuplicatesWithinTheSameDelta() {
        val delta = ExtractedDelta(
            newTasks = listOf(
                ExtractedTaskDraft(title = "Call mom"),
                ExtractedTaskDraft(title = "  call   MOM. "),
                ExtractedTaskDraft(title = "Water plants"),
            ),
        )
        assertEquals(listOf("Call mom", "Water plants"), run(delta).newTasks.map { it.title })
    }

    @Test
    fun dropsNearDuplicatesWithPluralsAndInflections() {
        val delta = ExtractedDelta(
            newTasks = listOf(
                ExtractedTaskDraft(title = "Buy grocery"), // active: "Buy groceries"
                ExtractedTaskDraft(title = "Call mom"),
                ExtractedTaskDraft(title = "Calling mom"),
            ),
        )
        assertEquals(listOf("Call mom"), run(delta).newTasks.map { it.title })
    }

    @Test
    fun dropsBlankTitles() {
        val delta = ExtractedDelta(
            newTasks = listOf(ExtractedTaskDraft(title = "  "), ExtractedTaskDraft(title = "!!")),
        )
        assertTrue(run(delta).newTasks.isEmpty())
    }

    @Test
    fun cleansDependenciesAndEstimates() {
        val delta = ExtractedDelta(
            newTasks = listOf(
                ExtractedTaskDraft(
                    title = "Write report",
                    estimatedMinutes = 0,
                    dependsOnTitles = listOf(" Research ", "", "Research"),
                ),
            ),
        )
        val task = run(delta).newTasks.single()
        assertNull(task.estimatedMinutes)
        assertEquals(listOf("Research"), task.dependsOnTitles)
    }

    // ------------------------------------------------------------ deadlines

    @Test
    fun fillsDeadlineIsoFromRelativeText() {
        val delta = ExtractedDelta(
            newTasks = listOf(ExtractedTaskDraft(title = "Submit form", deadlineText = "next Friday")),
        )
        val task = run(delta).newTasks.single()
        assertEquals("next Friday", task.deadlineText)
        assertEquals("2026-12-25", task.deadlineIso)
    }

    @Test
    fun missingDeadlinesStayNull() {
        val task = run(ExtractedDelta(newTasks = listOf(ExtractedTaskDraft(title = "Read book")))).newTasks.single()
        assertNull(task.deadlineText)
        assertNull(task.deadlineIso)
    }

    @Test
    fun hallucinatedIsoIsDroppedWhenTextIsAmbiguous() {
        val delta = ExtractedDelta(
            newTasks = listOf(
                ExtractedTaskDraft(title = "Submit form", deadlineText = "next week", deadlineIso = "2026-12-28"),
            ),
        )
        assertNull(run(delta).newTasks.single().deadlineIso)
    }

    @Test
    fun deterministicDateOverridesConflictingModelIso() {
        val delta = ExtractedDelta(
            newTasks = listOf(
                ExtractedTaskDraft(title = "Submit form", deadlineText = "tomorrow", deadlineIso = "2030-01-01"),
            ),
        )
        assertEquals("2026-12-22", run(delta).newTasks.single().deadlineIso)
    }

    @Test
    fun keepsValidIsoWithoutTextAndDropsInvalidIso() {
        val delta = ExtractedDelta(
            newTasks = listOf(
                ExtractedTaskDraft(title = "A thing", deadlineIso = "2026-12-25"),
                ExtractedTaskDraft(title = "Another thing", deadlineIso = "2026-02-30"),
                ExtractedTaskDraft(title = "Third thing", deadlineIso = "soon"),
            ),
        )
        val tasks = run(delta).newTasks
        assertEquals("2026-12-25", tasks[0].deadlineIso)
        assertNull(tasks[1].deadlineIso)
        assertNull(tasks[2].deadlineIso)
    }

    @Test
    fun goalDatesAreNormalizedAndDuplicateGoalsRemoved() {
        val delta = ExtractedDelta(
            newGoals = listOf(
                ExtractedGoalDraft(goalTitle = "Prepare for exam", deadlineText = "in 2 weeks"),
                ExtractedGoalDraft(goalTitle = "prepare for the exam"),
            ),
        )
        val goals = run(delta).newGoals
        assertEquals(1, goals.size)
        assertEquals("2027-01-04", goals.single().deadlineIso)
    }

    // ------------------------------------------------------------ pass-through

    @Test
    fun leavesUnrelatedFieldsUntouched() {
        val delta = ExtractedDelta(
            coreMotivations = listOf("Get fit"),
            needsWebLookupQuery = "how to learn guitar",
            clarificationQuestions = listOf("Which subject?"),
            understandingSummary = "Summary",
        )
        val result = run(delta)
        assertEquals(delta.coreMotivations, result.coreMotivations)
        assertEquals(delta.needsWebLookupQuery, result.needsWebLookupQuery)
        assertEquals(delta.clarificationQuestions, result.clarificationQuestions)
        assertEquals(delta.understandingSummary, result.understandingSummary)
    }

    @Test
    fun emptyDeltaStaysEmpty() {
        assertEquals(ExtractedDelta(), run(ExtractedDelta()))
    }
}
