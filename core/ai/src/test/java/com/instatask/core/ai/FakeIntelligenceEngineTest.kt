package com.instatask.core.ai

import com.instatask.core.model.TimeBucket
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeIntelligenceEngineTest {
    private val fixedToday = LocalDate.of(2026, 12, 21) // Monday
    private val engine = FakeIntelligenceEngine(
        todayProvider = { fixedToday },
        delayMs = 0L,
    )

    @Test
    fun repeatingExistingTaskTitleDoesNotCompleteOrDuplicateIt() = runBlocking {
        val activeTasks = listOf("t1" to "play chess")

        val exactRepeat = engine.extractUserDelta(
            rawNotesAndComments = listOf("play chess"),
            activeTasks = activeTasks,
        )
        val caseAndSpaceRepeat = engine.extractUserDelta(
            rawNotesAndComments = listOf("  Play   Chess "),
            activeTasks = activeTasks,
        )

        assertTrue(exactRepeat.completedTaskIds.isEmpty())
        assertTrue(exactRepeat.newTasks.isEmpty())
        assertTrue(caseAndSpaceRepeat.completedTaskIds.isEmpty())
        assertTrue(caseAndSpaceRepeat.newTasks.isEmpty())
    }

    @Test
    fun casualConversationalStatementsCreateZeroTasks() = runBlocking {
        val casualInputs = listOf(
            "hi",
            "Hello!",
            "Good morning",
            "Thanks",
            "I'm feeling tired today",
            "hi, I feel tired today",
            "I am stressed",
            "just thinking out loud",
            "maybe later",
            "I haven't started yet",
        )

        for (note in casualInputs) {
            val delta = engine.extractUserDelta(
                rawNotesAndComments = listOf(note),
                activeTasks = listOf("t1" to "Finish assignment"),
            )
            assertTrue("Expected 0 tasks for casual input '$note'", delta.newTasks.isEmpty())
            assertTrue("Expected 0 completions for casual input '$note'", delta.completedTaskIds.isEmpty())
            assertNotNull(delta.understandingSummary)
        }
    }

    @Test
    fun completionWithTaskTitleCompletesOnlyMatchingTask() = runBlocking {
        val delta = engine.extractUserDelta(
            rawNotesAndComments = listOf("done play chess"),
            activeTasks = listOf(
                "t1" to "play chess",
                "t2" to "read book",
            ),
        )

        assertEquals(listOf("t1"), delta.completedTaskIds)
        assertTrue(delta.newTasks.isEmpty())
    }

    @Test
    fun negatedAndUnrelatedDoneDoesNotCompleteTasksOrCreateBogusTasks() = runBlocking {
        val active = listOf("t1" to "Finish assignment")

        val negatedExact = engine.extractUserDelta(listOf("not done Finish assignment"), active)
        val negatedNatural = engine.extractUserDelta(listOf("I am not done with the assignment"), active)
        val unrelatedDone = engine.extractUserDelta(listOf("I'm done for the day"), active)
        val questionDone = engine.extractUserDelta(listOf("Is the assignment done?"), active)
        val futureDone = engine.extractUserDelta(listOf("I will finish the assignment tomorrow"), active)

        assertTrue(negatedExact.completedTaskIds.isEmpty())
        assertTrue(negatedExact.newTasks.isEmpty())
        assertTrue(negatedNatural.completedTaskIds.isEmpty())
        assertTrue(negatedNatural.newTasks.isEmpty())
        assertTrue(unrelatedDone.completedTaskIds.isEmpty())
        assertTrue(unrelatedDone.newTasks.isEmpty())
        assertTrue(questionDone.completedTaskIds.isEmpty())
        assertTrue(questionDone.newTasks.isEmpty())
        assertTrue(futureDone.completedTaskIds.isEmpty())
        assertTrue(futureDone.newTasks.isEmpty())
    }

    @Test
    fun mixedMultiClauseBatchCompletesOneAndRejectsNegatedOther() = runBlocking {
        val active = listOf(
            "t1" to "Finish assignment",
            "t2" to "Buy groceries",
        )

        val delta = engine.extractUserDelta(
            rawNotesAndComments = listOf("I finished the groceries, but I'm not done with the assignment"),
            activeTasks = active,
        )

        assertEquals(listOf("t2"), delta.completedTaskIds)
        assertTrue(delta.newTasks.isEmpty())
    }

    @Test
    fun extractsTaskUpdatesWithoutCreatingDuplicateTask() = runBlocking {
        val active = listOf(
            "t1" to "Finish assignment",
            "t2" to "Play chess",
        )

        val reschedule = engine.extractUserDelta(
            rawNotesAndComments = listOf("Move play chess to evening and make play chess urgent"),
            activeTasks = active,
        )
        val durationAndDeadline = engine.extractUserDelta(
            rawNotesAndComments = listOf("Finish assignment takes 45 minutes and due tomorrow"),
            activeTasks = active,
        )

        assertTrue(reschedule.newTasks.isEmpty())
        assertEquals(1, reschedule.taskUpdates.size)
        val firstUpdate = reschedule.taskUpdates.single()
        assertEquals("t2", firstUpdate.taskId)
        assertEquals(TimeBucket.EVENING, firstUpdate.newTimeBucket)
        assertEquals(true, firstUpdate.isUrgentTimeCrunch)

        assertTrue(durationAndDeadline.newTasks.isEmpty())
        val secondUpdate = durationAndDeadline.taskUpdates.single()
        assertEquals("t1", secondUpdate.taskId)
        assertEquals(45, secondUpdate.estimatedMinutes)
        assertEquals("2026-12-22", secondUpdate.deadlineIso)
    }

    @Test
    fun ambiguousInputsProduceClarificationQuestionsAndSummaryWithoutCreatingTasks() = runBlocking {
        val ambiguousVague = engine.extractUserDelta(
            rawNotesAndComments = listOf("help me plan something"),
            activeTasks = emptyList(),
        )
        val ambiguousNumberedCompletion = engine.extractUserDelta(
            rawNotesAndComments = listOf("I finished the assignment"),
            activeTasks = listOf("a1" to "Finish assignment 1", "a2" to "Finish assignment 2"),
        )
        val ambiguousUpdate = engine.extractUserDelta(
            rawNotesAndComments = listOf("Reschedule my task"),
            activeTasks = listOf("t1" to "Read book"),
        )

        assertTrue(ambiguousVague.newTasks.isEmpty())
        assertTrue(ambiguousVague.clarificationQuestions.isNotEmpty())
        assertFalse(ambiguousVague.understandingSummary.isNullOrBlank())

        assertTrue(ambiguousNumberedCompletion.completedTaskIds.isEmpty())
        assertTrue(ambiguousNumberedCompletion.clarificationQuestions.isNotEmpty())

        assertTrue(ambiguousUpdate.taskUpdates.isEmpty())
        assertTrue(ambiguousUpdate.clarificationQuestions.isNotEmpty())
    }

    @Test
    fun extractsExplicitDeadlineDurationAndLeavesMissingDatesNull() = runBlocking {
        val withDeadline = engine.extractUserDelta(
            rawNotesAndComments = listOf("Submit physics report next Friday 45 mins"),
            activeTasks = emptyList(),
        )
        val withoutDate = engine.extractUserDelta(
            rawNotesAndComments = listOf("Clean desk soon"),
            activeTasks = emptyList(),
        )

        val firstTask = withDeadline.newTasks.single()
        assertEquals("2026-12-25", firstTask.deadlineIso)
        assertEquals(45, firstTask.estimatedMinutes)
        assertNotNull(withDeadline.understandingSummary)

        val secondTask = withoutDate.newTasks.single()
        assertNull(secondTask.deadlineIso)
    }
}
