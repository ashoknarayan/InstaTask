package com.instatask.core.worker

import com.instatask.core.ai.FakeIntelligenceEngine
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.CommentEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchDeltaCoordinatorTest {
    private val aiEngine = FakeIntelligenceEngine()

    @Test
    fun commentAloneDoesNotCreateNewTasksGoalsOrPermissionQueries() = runBlocking {
        val comments = listOf(
            CommentEntity(
                commentId = "c1",
                reelId = "starter-motivation",
                linkedTaskId = null,
                text = "Need to learn Kotlin tomorrow because it is urgent",
                stopwatchSessionMs = null,
                createdAtEpochMs = 100L,
            ),
        )

        val delta = BatchDeltaCoordinator.extractDelta(
            chats = emptyList(),
            comments = comments,
            activeTasks = listOf(activeTask("t1", "Existing task")),
            aiEngine = aiEngine,
        )

        assertTrue(delta.newTasks.isEmpty())
        assertTrue(delta.newGoals.isEmpty())
        assertTrue(delta.completedTaskIds.isEmpty())
        assertTrue(delta.coreMotivations.isEmpty())
        assertNull(delta.needsWebLookupQuery)
    }

    @Test
    fun chatStillCreatesTaskAndIgnoresCommentTextWhenBothPresent() = runBlocking {
        val chats = listOf(
            ChatMessageEntity(
                messageId = "m1",
                isFromUser = true,
                text = "Prepare physics slides tomorrow",
                createdAtEpochMs = 100L,
            ),
        )
        val comments = listOf(
            CommentEntity(
                commentId = "c1",
                reelId = "reel-1",
                linkedTaskId = "t1",
                text = "Feeling focused",
                stopwatchSessionMs = 60_000L,
                createdAtEpochMs = 101L,
            ),
        )

        val delta = BatchDeltaCoordinator.extractDelta(
            chats = chats,
            comments = comments,
            activeTasks = listOf(activeTask("t1", "Existing task")),
            aiEngine = aiEngine,
        )

        assertEquals(1, delta.newTasks.size)
        assertEquals("Prepare physics slides tomorrow", delta.newTasks.single().title)
        assertTrue(delta.newTasks.single().isUrgentTimeCrunch)
        assertTrue(delta.completedTaskIds.isEmpty())
    }

    @Test
    fun completionCommentOnlyCompletesItsLinkedActiveTaskWithoutCreatingNewTask() = runBlocking {
        val comments = listOf(
            CommentEntity(
                commentId = "c1",
                reelId = "reel-1",
                linkedTaskId = "t1",
                text = "Finished completely",
                stopwatchSessionMs = 300_000L,
                createdAtEpochMs = 100L,
            ),
        )

        val delta = BatchDeltaCoordinator.extractDelta(
            chats = emptyList(),
            comments = comments,
            activeTasks = listOf(
                activeTask("t1", "Task One"),
                activeTask("t2", "Task Two"),
            ),
            aiEngine = aiEngine,
        )

        assertEquals(listOf("t1"), delta.completedTaskIds)
        assertTrue(delta.newTasks.isEmpty())
    }

    @Test
    fun partialOrNegatedCommentDoesNotCompleteLinkedTaskOrCreateNewTask() = runBlocking {
        val comments = listOf(
            CommentEntity(
                commentId = "c1",
                reelId = "reel-1",
                linkedTaskId = "t1",
                text = "Got 80% done, got distracted",
                stopwatchSessionMs = 120_000L,
                createdAtEpochMs = 100L,
            ),
            CommentEntity(
                commentId = "c2",
                reelId = "reel-1",
                linkedTaskId = "t1",
                text = "Not done yet",
                stopwatchSessionMs = null,
                createdAtEpochMs = 101L,
            ),
        )

        val delta = BatchDeltaCoordinator.extractDelta(
            chats = emptyList(),
            comments = comments,
            activeTasks = listOf(activeTask("t1", "Task One")),
            aiEngine = aiEngine,
        )

        assertTrue(delta.completedTaskIds.isEmpty())
        assertTrue(delta.newTasks.isEmpty())
    }

    @Test
    fun completionCommentOnUnlinkedReelDoesNotCompleteAnyActiveTasks() = runBlocking {
        val comments = listOf(
            CommentEntity(
                commentId = "c1",
                reelId = "starter-motivation",
                linkedTaskId = null,
                text = "Done!",
                stopwatchSessionMs = null,
                createdAtEpochMs = 100L,
            ),
        )

        val delta = BatchDeltaCoordinator.extractDelta(
            chats = emptyList(),
            comments = comments,
            activeTasks = listOf(activeTask("t1", "Task One")),
            aiEngine = aiEngine,
        )

        assertTrue(delta.completedTaskIds.isEmpty())
        assertTrue(delta.newTasks.isEmpty())
    }

    @Test
    fun duplicateActiveTaskTitlesFromChatAreFilteredRegardlessOfEngine() = runBlocking {
        val chats = listOf(
            ChatMessageEntity(
                messageId = "m1",
                isFromUser = true,
                text = "Play chess",
                createdAtEpochMs = 100L,
            ),
        )
        val duplicateEngine = object : com.instatask.core.ai.TaskIntelligenceEngine {
            override suspend fun isModelReady(): Boolean = true
            override suspend fun extractUserDelta(
                rawNotesAndComments: List<String>,
                activeTasks: List<Pair<String, String>>,
            ) = com.instatask.core.ai.ExtractedDelta(
                newTasks = listOf(
                    com.instatask.core.ai.ExtractedTaskDraft("Play chess"),
                    com.instatask.core.ai.ExtractedTaskDraft("play   chess "),
                    com.instatask.core.ai.ExtractedTaskDraft("Read book"),
                    com.instatask.core.ai.ExtractedTaskDraft("read book"),
                ),
            )

            override suspend fun generateReelMarkdown(
                reelType: com.instatask.core.model.ReelType,
                subjectTitle: String,
                ragContextSnippets: List<String>,
                likedStyleExamples: List<String>,
            ) = ""
        }

        val delta = BatchDeltaCoordinator.extractDelta(
            chats = chats,
            comments = emptyList(),
            activeTasks = listOf(activeTask("t1", "play chess")),
            aiEngine = duplicateEngine,
        )

        assertTrue(delta.completedTaskIds.isEmpty())
        assertEquals(listOf("Read book"), delta.newTasks.map { it.title })
    }

    @Test
    fun unknownCompletedAndUpdateTaskIdsAreFilteredOut() = runBlocking {
        val engineWithBadIds = object : com.instatask.core.ai.TaskIntelligenceEngine {
            override suspend fun isModelReady(): Boolean = true
            override suspend fun extractUserDelta(
                rawNotesAndComments: List<String>,
                activeTasks: List<Pair<String, String>>,
            ) = com.instatask.core.ai.ExtractedDelta(
                completedTaskIds = listOf("ghost", "t1", "t1"),
                taskUpdates = listOf(
                    com.instatask.core.ai.ExtractedTaskUpdate(taskId = "ghost", newTitle = "Nope"),
                    com.instatask.core.ai.ExtractedTaskUpdate(taskId = " t1 ", newTitle = "  "),
                    com.instatask.core.ai.ExtractedTaskUpdate(taskId = "t1", newTimeBucket = TimeBucket.EVENING),
                    com.instatask.core.ai.ExtractedTaskUpdate(taskId = "t1", newTimeBucket = TimeBucket.NIGHT),
                ),
            )

            override suspend fun generateReelMarkdown(
                reelType: com.instatask.core.model.ReelType,
                subjectTitle: String,
                ragContextSnippets: List<String>,
                likedStyleExamples: List<String>,
            ) = ""
        }

        val delta = BatchDeltaCoordinator.extractDelta(
            chats = listOf(
                ChatMessageEntity(
                    messageId = "m1",
                    isFromUser = true,
                    text = "Update t1",
                    createdAtEpochMs = 100L,
                ),
            ),
            comments = emptyList(),
            activeTasks = listOf(activeTask("t1", "Existing task")),
            aiEngine = engineWithBadIds,
        )

        assertEquals(listOf("t1"), delta.completedTaskIds)
        assertEquals(1, delta.taskUpdates.size)
        assertEquals("t1", delta.taskUpdates.single().taskId)
        assertEquals(TimeBucket.EVENING, delta.taskUpdates.single().newTimeBucket)
    }

    private fun activeTask(id: String, title: String) = TaskEntity(
        taskId = id,
        parentPlanId = null,
        stepIndex = null,
        title = title,
        preferredTimeOfDay = TimeBucket.ANY,
        isUrgentTimeCrunch = false,
        isRecurringDaily = false,
        status = TaskStatus.ACTIVE,
        createdAtEpochMs = 0L,
    )
}
