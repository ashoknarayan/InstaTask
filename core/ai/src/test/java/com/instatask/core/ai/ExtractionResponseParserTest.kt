package com.instatask.core.ai

import com.instatask.core.model.TimeBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractionResponseParserTest {
    @Test
    fun parsesValidExtractionDelta() {
        val raw = """
            {
              "newTasks": [{"title":"Study biology","timeBucket":"EVENING","estimatedMinutes":30}],
              "newGoals": [{"goalTitle":"Pass exam","orderedSteps":["Review notes"]}],
              "completedTaskIds": ["task-1"],
              "taskUpdates": [{"taskId":"task-2","newTimeBucket":"MORNING","isUrgentTimeCrunch":false}],
              "clarificationQuestions": ["Which chapter?"],
              "understandingSummary": "Study for the exam."
            }
        """.trimIndent()

        val outcome = ExtractionResponseParser.parse(raw)

        assertTrue(outcome is ExtractionOutcome.Success)
        val delta = (outcome as ExtractionOutcome.Success).delta
        assertEquals("Study biology", delta.newTasks.single().title)
        assertEquals(TimeBucket.EVENING, delta.newTasks.single().timeBucket)
        assertEquals("Pass exam", delta.newGoals.single().goalTitle)
        assertEquals(listOf("task-1"), delta.completedTaskIds)
        assertEquals(TimeBucket.MORNING, delta.taskUpdates.single().newTimeBucket)
        assertEquals(false, delta.taskUpdates.single().isUrgentTimeCrunch)
        assertEquals(listOf("Which chapter?"), delta.clarificationQuestions)
    }

    @Test
    fun stripsThinkBlockAndMarkdownFenceAndIgnoresUnknownKeys() {
        val raw = """
            <think>Need to return the extraction object.</think>
            ```json
            {"newTasks":[{"title":"Walk","modelNote":"ignored"}],"extra":"ignored"}
            ```
        """.trimIndent()

        val outcome = ExtractionResponseParser.parse(raw)

        assertTrue(outcome is ExtractionOutcome.Success)
        val delta = (outcome as ExtractionOutcome.Success).delta
        assertEquals("Walk", delta.newTasks.single().title)
    }

    @Test
    fun parsesMinimalJsonUsingContractDefaults() {
        val outcome = ExtractionResponseParser.parse("""{"newTasks":[{"title":"Buy milk"}]}""")

        assertTrue(outcome is ExtractionOutcome.Success)
        val delta = (outcome as ExtractionOutcome.Success).delta
        assertEquals(TimeBucket.ANY, delta.newTasks.single().timeBucket)
        assertFalse(delta.newTasks.single().isUrgentTimeCrunch)
        assertTrue(delta.newGoals.isEmpty())
        assertTrue(delta.taskUpdates.isEmpty())
        assertTrue(delta.clarificationQuestions.isEmpty())
        assertEquals(null, delta.understandingSummary)
    }

    @Test
    fun malformedJsonReturnsFailureWithOriginalOutput() {
        val raw = """{"newTasks":[ """

        val outcome = ExtractionResponseParser.parse(raw)

        assertTrue(outcome is ExtractionOutcome.Failure)
        val failure = outcome as ExtractionOutcome.Failure
        assertTrue(failure.reason.isNotBlank())
        assertEquals(raw, failure.rawOutput)
    }
}
