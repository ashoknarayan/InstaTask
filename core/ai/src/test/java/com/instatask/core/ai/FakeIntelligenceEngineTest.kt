package com.instatask.core.ai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeIntelligenceEngineTest {
    private val engine = FakeIntelligenceEngine()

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
    fun negatedCompletionDoesNotCompleteOrDuplicateTask() = runBlocking {
        val delta = engine.extractUserDelta(
            rawNotesAndComments = listOf("not done play chess"),
            activeTasks = listOf("t1" to "play chess"),
        )

        assertTrue(delta.completedTaskIds.isEmpty())
        assertTrue(delta.newTasks.isEmpty())
    }
}
