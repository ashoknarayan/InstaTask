package com.instatask.core.ai

import com.instatask.core.model.TimeBucket
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantReplyFormatterTest {

    @Test
    fun nothingExtracted() {
        val reply = AssistantReplyFormatter.format(ExtractedDelta(), emptyList())

        assertEquals("Please tell what to track.", reply)
    }

    @Test
    fun newTaskIsConfirmed(){
        val delta = ExtractedDelta(newTasks = listOf(ExtractedTaskDraft(title = "Gym")))

        val reply = AssistantReplyFormatter.format(delta, emptyList())

        assertEquals("Added task: Gym\nWhen would you like to do Gym?", reply)
    }

    @Test
    fun addTimeUrgencyAndRecurringCheck(){
        val delta = ExtractedDelta(newTasks = listOf(ExtractedTaskDraft(title = "Gym", timeBucket = TimeBucket.MORNING, isUrgentTimeCrunch = true, isRecurringDaily = true)))

        val reply = AssistantReplyFormatter.format(delta, emptyList())

        assertEquals("Added task: Gym (for the morning, urgent, repeats daily)", reply)
    }

    @Test
    fun goalShowsStepCount() {
        val delta = ExtractedDelta(newGoals = listOf(
            ExtractedGoalDraft(goalTitle = "Learn Kotlin", orderedSteps = listOf("Tour", "Koans"))
        ))
        assertEquals("Added goal: Learn Kotlin (steps: 2)",
            AssistantReplyFormatter.format(delta, emptyList()))
    }

    @Test
    fun goalWithoutStepsAsksForFirstStep() {
        val delta = ExtractedDelta(newGoals = listOf(ExtractedGoalDraft(goalTitle = "Get fit")))

        val reply = AssistantReplyFormatter.format(delta, emptyList())

        assertEquals("Added goal: Get fit\nWhat is the first step toward Get fit?", reply)
    }

    @Test
    fun unknownCompletedIdStillReplies() {
        val delta = ExtractedDelta(completedTaskIds = listOf("nope"))
        assertEquals("Please tell what to track.",
            AssistantReplyFormatter.format(delta, emptyList()))
    }

    @Test
    fun completedTaskShowsTitle() {
        val delta = ExtractedDelta(completedTaskIds = listOf("t1"))
        val activeTasks = listOf("t1" to "SQL practice")

        val reply = AssistantReplyFormatter.format(delta, activeTasks)

        assertEquals("Task completed: SQL practice", reply)
    }

    @Test
    fun motivationIsAcknowledged() {
        val delta = ExtractedDelta(coreMotivations = listOf("get lots of money"))

        val reply = AssistantReplyFormatter.format(delta, emptyList())

        assertEquals("Noted what drives you: get lots of money", reply)
    }

    @Test
    fun webLookupIsAcknowledged() {
        val delta = ExtractedDelta(needsWebLookupQuery = "best Kotlin course")

        val reply = AssistantReplyFormatter.format(delta, emptyList())

        assertEquals("Noted to look up: best Kotlin course", reply)
    }

    @Test
    fun fullExtraction() {
        val delta = ExtractedDelta(
            newTasks = listOf(ExtractedTaskDraft(title = "Gym", timeBucket = TimeBucket.MORNING)),
            newGoals = listOf(ExtractedGoalDraft(goalTitle = "Learn Kotlin", orderedSteps = listOf("Tour"))),
            completedTaskIds = listOf("t1"),
            coreMotivations = listOf("get a better job"),
            needsWebLookupQuery = "Kotlin course"
        )

        val reply = AssistantReplyFormatter.format(delta, listOf("t1" to "SQL practice"))

        assertEquals(
            "Added task: Gym (for the morning)\n" +
                    "Added goal: Learn Kotlin (steps: 1)\n" +
                    "Task completed: SQL practice\n" +
                    "Noted what drives you: get a better job\n" +
                    "Noted to look up: Kotlin course",
            reply,
        )
    }

    @Test
    fun blankQueryIsIgnored() {
        val delta = ExtractedDelta(needsWebLookupQuery = "   ")

        val reply = AssistantReplyFormatter.format(delta, emptyList())

        assertEquals("Please tell what to track.", reply)
    }
}