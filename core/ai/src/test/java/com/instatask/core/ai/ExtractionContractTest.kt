package com.instatask.core.ai

import com.instatask.core.model.TimeBucket
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractionContractTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun extractedDeltaPreservesDefaultsAndRoundTripsNewContractFields() {
        val original = ExtractedDelta(
            newTasks = listOf(
                ExtractedTaskDraft(
                    title = "Revise chapter 1",
                    timeBucket = TimeBucket.EVENING,
                    isUrgentTimeCrunch = true,
                    deadlineText = "next Friday",
                    deadlineIso = "2026-12-25",
                    estimatedMinutes = 60,
                    dependsOnTitles = listOf("Read syllabus"),
                ),
            ),
            newGoals = listOf(
                ExtractedGoalDraft(
                    goalTitle = "Prepare for exam",
                    orderedSteps = listOf("Revise chapter 1"),
                    deadlineText = "next Friday",
                    deadlineIso = "2026-12-25",
                ),
            ),
            taskUpdates = listOf(
                ExtractedTaskUpdate(
                    taskId = "task-1",
                    newTitle = "Updated task title",
                    newTimeBucket = TimeBucket.MORNING,
                    isUrgentTimeCrunch = false,
                    estimatedMinutes = 30,
                ),
            ),
            clarificationQuestions = listOf("Which subject is the exam for?"),
            understandingSummary = "Extracted 1 exam goal, 1 task, and 1 clarification.",
        )

        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<ExtractedDelta>(encoded)

        assertEquals(original, decoded)
        val outcome: ExtractionOutcome = ExtractionOutcome.Success(decoded)
        assertTrue(outcome is ExtractionOutcome.Success)
    }

    @Test
    fun minimalTaskAndDeltaJsonDeserializesWithSafeDefaults() {
        val raw = """{"newTasks":[{"title":"Buy milk"}]}"""
        val decoded = json.decodeFromString<ExtractedDelta>(raw)

        assertEquals(1, decoded.newTasks.size)
        val task = decoded.newTasks.single()
        assertEquals("Buy milk", task.title)
        assertEquals(TimeBucket.ANY, task.timeBucket)
        assertNull(task.deadlineIso)
        assertNull(task.estimatedMinutes)
        assertTrue(decoded.taskUpdates.isEmpty())
        assertTrue(decoded.clarificationQuestions.isEmpty())
        assertNull(decoded.understandingSummary)
    }
}
