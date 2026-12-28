package com.instatask.core.database

import com.instatask.core.model.MemorySource
import com.instatask.core.model.MoodCategory
import com.instatask.core.model.PlanStatus
import com.instatask.core.model.PlanStep
import com.instatask.core.model.ReelType
import com.instatask.core.model.StepStatus
import com.instatask.core.model.TaskPriority
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalDataExporterTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun exportsAllUserRecordsToInspectableJsonFileAtomically() = runBlocking {
        val exportDir = Files.createTempDirectory("instatask-export-test").toFile()
        try {
            val dao = StubExportDao(
                tasks = listOf(
                    TaskEntity(
                        taskId = "task-1",
                        parentPlanId = "plan-1",
                        stepIndex = 0,
                        title = "Outline physics presentation",
                        preferredTimeOfDay = TimeBucket.MORNING,
                        isUrgentTimeCrunch = true,
                        isRecurringDaily = false,
                        totalFocusedMs = 900_000L,
                        status = TaskStatus.ACTIVE,
                        createdAtEpochMs = 1_000L,
                        description = "Focus on section 1",
                        dueAtEpochMs = 5_000L,
                        estimatedMinutes = 30,
                        priority = TaskPriority.HIGH,
                        updatedAtEpochMs = 2_000L,
                    ),
                ),
                plans = listOf(
                    PlanEntity(
                        planId = "plan-1",
                        goalTitle = "Ace physics talk",
                        planReelId = "reel-plan-1",
                        steps = listOf(
                            PlanStep(0, "Outline slides", StepStatus.CURRENT),
                            PlanStep(1, "Rehearse", StepStatus.PENDING),
                        ),
                        currentStepIndex = 0,
                        status = PlanStatus.ACTIVE,
                        updatedAtEpochMs = 3_000L,
                    ),
                ),
                reels = listOf(
                    ReelEntity(
                        reelId = "reel-task-1",
                        reelType = ReelType.TASK,
                        linkedTaskId = "task-1",
                        linkedPlanId = null,
                        markdownContent = "## Outline physics presentation",
                        moodCategory = MoodCategory.MOTIVATIONAL,
                        audioTrackId = null,
                        backgroundThemeId = "motivation_amber",
                        isStarred = true,
                        starredAtEpochMs = 2_500L,
                        createdAtEpochMs = 1_000L,
                    ),
                ),
                comments = listOf(
                    CommentEntity(
                        commentId = "c1",
                        reelId = "reel-task-1",
                        linkedTaskId = "task-1",
                        text = "Finished intro slides",
                        stopwatchSessionMs = 900_000L,
                        isProcessedByWorker = true,
                        createdAtEpochMs = 2_100L,
                    ),
                ),
                chats = listOf(
                    ChatMessageEntity(
                        messageId = "m1",
                        isFromUser = true,
                        text = "Help me prepare my physics talk",
                        isProcessedByWorker = true,
                        createdAtEpochMs = 900L,
                    ),
                ),
                chunks = listOf(
                    MemoryChunkEntity(
                        chunkId = "mem-1",
                        sourceType = MemorySource.ONBOARDING_WHY,
                        contentText = "Presenting clearly matters",
                        embedding = FloatArray(384) { 0.1f },
                        createdAtEpochMs = 950L,
                    ),
                ),
            )

            val exporter = LocalDataExporter(
                dao = dao,
                exportDirectoryProvider = { exportDir },
                nowEpochMsProvider = { 1_700_000_000_000L },
            )

            val result = exporter.exportToFile()

            assertTrue(result.file.isFile)
            assertFalse(File(exportDir, "${result.file.name}.tmp").exists())
            assertEquals(1, result.taskCount)
            assertEquals(1, result.planCount)
            assertEquals(1, result.reelCount)
            assertEquals(1, result.commentCount)
            assertEquals(1, result.chatMessageCount)
            assertEquals(1, result.memoryChunkCount)
            assertTrue(result.byteCount > 0L)

            val decoded = json.decodeFromString<InstaTaskExportPayload>(result.file.readText())
            assertEquals(1, decoded.exportFormatVersion)
            assertEquals(2, decoded.databaseSchemaVersion)
            assertEquals(1_700_000_000_000L, decoded.exportedAtEpochMs)
            assertEquals("Outline physics presentation", decoded.tasks.single().title)
            assertEquals(30, decoded.tasks.single().estimatedMinutes)
            assertEquals(listOf("Outline slides", "Rehearse"), decoded.plans.single().steps.map { it.title })
            assertEquals(384, decoded.memoryChunks.single().embeddingDimensions)
        } finally {
            exportDir.deleteRecursively()
        }
    }

    @Test
    fun exportHandlesEmptyDatabaseAndOverwritesTargetFileCleanly() = runBlocking {
        val exportDir = Files.createTempDirectory("instatask-export-empty").toFile()
        val target = File(exportDir, "backup.json")
        try {
            val exporter = LocalDataExporter(
                dao = StubExportDao(),
                exportDirectoryProvider = { exportDir },
                nowEpochMsProvider = { 1_700_000_123_000L },
            )

            val first = exporter.exportToFile(target)
            val second = exporter.exportToFile(target)

            assertEquals(target.absolutePath, second.file.absolutePath)
            assertTrue(first.byteCount > 0L)
            assertEquals(0, second.taskCount)
            assertEquals(0, second.planCount)
            assertFalse(File(exportDir, "${target.name}.tmp").exists())
            val decoded = json.decodeFromString<InstaTaskExportPayload>(target.readText())
            assertTrue(decoded.tasks.isEmpty())
            assertTrue(decoded.plans.isEmpty())
        } finally {
            exportDir.deleteRecursively()
        }
    }
}

private class StubExportDao(
    private val tasks: List<TaskEntity> = emptyList(),
    private val plans: List<PlanEntity> = emptyList(),
    private val reels: List<ReelEntity> = emptyList(),
    private val comments: List<CommentEntity> = emptyList(),
    private val chats: List<ChatMessageEntity> = emptyList(),
    private val chunks: List<MemoryChunkEntity> = emptyList(),
) : InstaTaskDao {
    override suspend fun getAllTasks(): List<TaskEntity> = tasks
    override suspend fun getAllPlans(): List<PlanEntity> = plans
    override suspend fun getAllReels(): List<ReelEntity> = reels
    override suspend fun getAllComments(): List<CommentEntity> = comments
    override suspend fun getAllChatMessages(): List<ChatMessageEntity> = chats
    override suspend fun getAllMemoryChunks(): List<MemoryChunkEntity> = chunks

    override fun observeActiveSessionDeck(): Flow<List<ReelEntity>> = flowOf(emptyList())
    override fun observeStarredReels(): Flow<List<ReelEntity>> = flowOf(emptyList())
    override fun observeLikedReels(): Flow<List<ReelEntity>> = flowOf(emptyList())
    override suspend fun getRecentLikedReels(): List<ReelEntity> = emptyList()
    override suspend fun getReel(reelId: String): ReelEntity? = null
    override fun observeCommentsForReel(reelId: String): Flow<List<CommentEntity>> = flowOf(emptyList())
    override suspend fun setReelLiked(reelId: String, liked: Boolean) {}
    override suspend fun setReelStarred(reelId: String, starred: Boolean, starredAt: Long?) {}
    override suspend fun approvePermissionReel(reelId: String, updatedMarkdown: String) {}
    override suspend fun insertComment(comment: CommentEntity) {}
    override suspend fun insertChatMessage(msg: ChatMessageEntity) {}
    override suspend fun getUnprocessedChatMessages(): List<ChatMessageEntity> = emptyList()
    override fun observeChatMessages(): Flow<List<ChatMessageEntity>> = flowOf(emptyList())
    override suspend fun getUnprocessedComments(): List<CommentEntity> = emptyList()
    override suspend fun markChatsProcessed(ids: List<String>) {}
    override suspend fun markCommentsProcessed(ids: List<String>) {}
    override suspend fun getActiveTasks(): List<TaskEntity> = emptyList()
    override fun observeAllTasks(): Flow<List<TaskEntity>> = flowOf(emptyList())
    override fun observeTaskById(taskId: String): Flow<TaskEntity?> = flowOf(null)
    override suspend fun getTaskById(taskId: String): TaskEntity? = null
    override suspend fun getActiveTaskForPlanStep(planId: String, stepIndex: Int): TaskEntity? = null
    override suspend fun getTaskReel(taskId: String): ReelEntity? = null
    override suspend fun getPlanReel(planId: String): ReelEntity? = null
    override suspend fun getPlanById(planId: String): PlanEntity? = null
    override fun observePlanById(planId: String): Flow<PlanEntity?> = flowOf(null)
    override fun observeAllPlans(): Flow<List<PlanEntity>> = flowOf(emptyList())
    override suspend fun getActivePlans(): List<PlanEntity> = emptyList()
    override suspend fun addFocusedTime(taskId: String, deltaMs: Long) {}
    override suspend fun markTaskCompleted(taskId: String) {}
    override suspend fun updateTaskStatus(taskId: String, status: TaskStatus, updatedAtEpochMs: Long) {}
    override suspend fun deleteTaskById(taskId: String) {}
    override suspend fun deleteTaskReelsForTask(taskId: String) {}
    override suspend fun updatePlan(plan: PlanEntity) {}
    override suspend fun updateReels(reels: List<ReelEntity>) {}
    override suspend fun updatePlanReelMarkdown(planReelId: String, newMarkdown: String) {}
    override suspend fun upsertTask(task: TaskEntity) {}
    override suspend fun upsertPlan(plan: PlanEntity) {}
    override suspend fun upsertReels(reels: List<ReelEntity>) {}
    override suspend fun insertMemoryChunk(chunk: MemoryChunkEntity) {}
    override suspend fun activeDeckCount(): Int = 0
    override suspend fun getActiveDeck(): List<ReelEntity> = emptyList()
    override suspend fun clearActiveDeck() {}
}
