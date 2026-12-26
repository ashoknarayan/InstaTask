package com.instatask.core.worker

import androidx.work.ListenableWorker
import com.instatask.core.ai.DeterministicTextEmbedder
import com.instatask.core.ai.ExtractedDelta
import com.instatask.core.ai.ExtractedTaskDraft
import com.instatask.core.ai.ExtractedTaskUpdate
import com.instatask.core.ai.FakeIntelligenceEngine
import com.instatask.core.ai.LocalRagRetriever
import com.instatask.core.ai.TaskIntelligenceEngine
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.CommentEntity
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.MemoryChunkEntity
import com.instatask.core.database.PlanEntity
import com.instatask.core.database.ReelEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.ReelType
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchWorkProcessorTest {

    private fun processor(
        dao: InMemoryInstaTaskDao,
        aiEngine: TaskIntelligenceEngine,
        zoneId: ZoneId = ZoneId.of("UTC"),
    ): BatchWorkProcessor = BatchWorkProcessor(
        dao = dao,
        aiEngine = aiEngine,
        ragRetriever = LocalRagRetriever(dao, DeterministicTextEmbedder()),
        runInTransaction = { block -> dao.runAtomic(block) },
        nowProvider = { 1_700_000_000_000L },
        zoneId = zoneId,
        nowBucketProvider = { TimeBucket.MORNING },
    )

    @Test
    fun appliesTaskUpdatesAndPersistsDeadlineAndEstimatedMinutes() = runBlocking {
        val dao = InMemoryInstaTaskDao()
        dao.upsertTask(
            TaskEntity(
                taskId = "t1",
                parentPlanId = null,
                stepIndex = null,
                title = "Read paper",
                preferredTimeOfDay = TimeBucket.ANY,
                isUrgentTimeCrunch = false,
                isRecurringDaily = false,
                status = TaskStatus.ACTIVE,
                createdAtEpochMs = 100L,
            ),
        )
        dao.upsertReels(
            listOf(
                ReelEntity(
                    reelId = "r1",
                    reelType = ReelType.TASK,
                    linkedTaskId = "t1",
                    linkedPlanId = null,
                    markdownContent = "old",
                    moodCategory = com.instatask.core.model.MoodCategory.ENERGETIC,
                    audioTrackId = null,
                    backgroundThemeId = "energy_blue",
                    createdAtEpochMs = 100L,
                ),
            ),
        )
        dao.insertChatMessage(
            ChatMessageEntity(
                messageId = "m1",
                isFromUser = true,
                text = "Move Read paper to evening and write slides tomorrow 45 mins",
                isProcessedByWorker = false,
                createdAtEpochMs = 200L,
            ),
        )

        val engine = object : TaskIntelligenceEngine {
            override suspend fun isModelReady(): Boolean = true
            override suspend fun extractUserDelta(
                rawNotesAndComments: List<String>,
                activeTasks: List<Pair<String, String>>,
            ) = ExtractedDelta(
                newTasks = listOf(
                    ExtractedTaskDraft(
                        title = "Write slides",
                        timeBucket = TimeBucket.MORNING,
                        deadlineText = "tomorrow",
                        deadlineIso = "2026-12-22",
                        estimatedMinutes = 45,
                    ),
                ),
                taskUpdates = listOf(
                    ExtractedTaskUpdate(
                        taskId = "t1",
                        newTimeBucket = TimeBucket.EVENING,
                        isUrgentTimeCrunch = true,
                    ),
                ),
                understandingSummary = "Updated 1 task and added 1 task.",
            )

            override suspend fun generateReelMarkdown(
                reelType: ReelType,
                subjectTitle: String,
                ragContextSnippets: List<String>,
                likedStyleExamples: List<String>,
            ) = "## $subjectTitle"
        }

        val result = processor(dao, engine).execute(runAttemptCount = 0)

        assertEquals(ListenableWorker.Result.success(), result)
        val updated = dao.getTaskById("t1")!!
        assertEquals(TimeBucket.EVENING, updated.preferredTimeOfDay)
        assertTrue(updated.isUrgentTimeCrunch)
        assertEquals("## Read paper", dao.reelsById["r1"]?.markdownContent)
        assertEquals(ReelType.MOTIVATIONAL, dao.reelsById["r1"]?.reelType)

        val added = dao.tasksById.values.single { it.taskId != "t1" }
        assertEquals("Write slides", added.title)
        assertEquals(45, added.estimatedMinutes)
        assertNotNull(added.dueAtEpochMs)

        assertTrue(dao.chatsById["m1"]!!.isProcessedByWorker)
        val assistantMessages = dao.chatsById.values.filter { !it.isFromUser }
        assertEquals(1, assistantMessages.size)
        assertEquals("Updated 1 task and added 1 task.", assistantMessages.single().text)
    }

    @Test
    fun extractionFailurePreservesUnprocessedMessagesAndRetriesBeforeFailing() = runBlocking {
        val dao = InMemoryInstaTaskDao()
        dao.insertChatMessage(
            ChatMessageEntity(
                messageId = "m1",
                isFromUser = true,
                text = "Prepare physics slides tomorrow",
                isProcessedByWorker = false,
                createdAtEpochMs = 200L,
            ),
        )
        val failingEngine = object : TaskIntelligenceEngine {
            override suspend fun isModelReady(): Boolean = true
            override suspend fun extractUserDelta(
                rawNotesAndComments: List<String>,
                activeTasks: List<Pair<String, String>>,
            ): ExtractedDelta = throw IllegalStateException("Malformed LLM output")

            override suspend fun generateReelMarkdown(
                reelType: ReelType,
                subjectTitle: String,
                ragContextSnippets: List<String>,
                likedStyleExamples: List<String>,
            ) = ""
        }

        val firstAttempt = processor(dao, failingEngine).execute(runAttemptCount = 0)
        val exhaustedAttempt = processor(dao, failingEngine).execute(
            runAttemptCount = WorkerRecoveryPolicy.MAX_BATCH_RETRY_ATTEMPTS,
        )

        assertEquals(ListenableWorker.Result.retry(), firstAttempt)
        assertEquals(ListenableWorker.Result.failure(), exhaustedAttempt)
        assertFalse(dao.chatsById["m1"]!!.isProcessedByWorker)
        assertTrue(dao.tasksById.isEmpty())
    }

    @Test
    fun retryingSameBatchDoesNotCreateDuplicateTasksOrAssistantReplies() = runBlocking {
        val dao = InMemoryInstaTaskDao()
        dao.insertChatMessage(
            ChatMessageEntity(
                messageId = "m1",
                isFromUser = true,
                text = "Prepare physics slides tomorrow",
                isProcessedByWorker = false,
                createdAtEpochMs = 200L,
            ),
        )
        val fakeEngine = FakeIntelligenceEngine()
        val p = processor(dao, fakeEngine)

        assertEquals(ListenableWorker.Result.success(), p.execute(runAttemptCount = 0))
        // Simulate crash before markChatsProcessed committed: chat stays unprocessed on retry.
        dao.chatsById["m1"] = dao.chatsById["m1"]!!.copy(isProcessedByWorker = false)
        assertEquals(ListenableWorker.Result.success(), p.execute(runAttemptCount = 1))

        assertEquals(1, dao.tasksById.size)
        assertEquals(1, dao.chatsById.values.count { !it.isFromUser })
    }

    @Test
    fun casualChatInWorkerCreatesZeroTasksAndMarksMessageProcessed() = runBlocking {
        val dao = InMemoryInstaTaskDao()
        dao.insertChatMessage(
            ChatMessageEntity(
                messageId = "m1",
                isFromUser = true,
                text = "hi, I feel tired today",
                isProcessedByWorker = false,
                createdAtEpochMs = 200L,
            ),
        )
        val fakeEngine = FakeIntelligenceEngine()

        val result = processor(dao, fakeEngine).execute(runAttemptCount = 0)

        assertEquals(ListenableWorker.Result.success(), result)
        assertTrue(dao.tasksById.isEmpty())
        assertTrue(dao.chatsById["m1"]!!.isProcessedByWorker)
        val reply = dao.chatsById.values.single { !it.isFromUser }
        assertTrue(reply.text.contains("no tasks or updates detected", ignoreCase = true))
    }

    @Test
    fun ambiguousChatPersistsClarificationQuestionReply() = runBlocking {
        val dao = InMemoryInstaTaskDao()
        dao.insertChatMessage(
            ChatMessageEntity(
                messageId = "m1",
                isFromUser = true,
                text = "help me plan something",
                isProcessedByWorker = false,
                createdAtEpochMs = 200L,
            ),
        )
        val fakeEngine = FakeIntelligenceEngine()

        val result = processor(dao, fakeEngine).execute(runAttemptCount = 0)

        assertEquals(ListenableWorker.Result.success(), result)
        assertTrue(dao.tasksById.isEmpty())
        val reply = dao.chatsById.values.single { !it.isFromUser }
        assertTrue(reply.text.contains("clarify", ignoreCase = true))
    }
}

private class InMemoryInstaTaskDao : InstaTaskDao {
    val tasksById = linkedMapOf<String, TaskEntity>()
    val plansById = linkedMapOf<String, PlanEntity>()
    val reelsById = linkedMapOf<String, ReelEntity>()
    val commentsById = linkedMapOf<String, CommentEntity>()
    val chatsById = linkedMapOf<String, ChatMessageEntity>()
    val chunksById = linkedMapOf<String, MemoryChunkEntity>()

    suspend fun runAtomic(block: suspend () -> Unit) {
        val taskSnapshot = tasksById.toMap()
        val planSnapshot = plansById.toMap()
        val reelSnapshot = reelsById.toMap()
        val chatSnapshot = chatsById.toMap()
        val commentSnapshot = commentsById.toMap()
        val chunkSnapshot = chunksById.toMap()
        try {
            block()
        } catch (t: Throwable) {
            tasksById.clear(); tasksById.putAll(taskSnapshot)
            plansById.clear(); plansById.putAll(planSnapshot)
            reelsById.clear(); reelsById.putAll(reelSnapshot)
            chatsById.clear(); chatsById.putAll(chatSnapshot)
            commentsById.clear(); commentsById.putAll(commentSnapshot)
            chunksById.clear(); chunksById.putAll(chunkSnapshot)
            throw t
        }
    }

    override fun observeActiveSessionDeck(): Flow<List<ReelEntity>> = flowOf(emptyList())
    override fun observeStarredReels(): Flow<List<ReelEntity>> = flowOf(emptyList())
    override fun observeLikedReels(): Flow<List<ReelEntity>> = flowOf(emptyList())
    override suspend fun getRecentLikedReels(): List<ReelEntity> = emptyList()
    override suspend fun getReel(reelId: String): ReelEntity? = reelsById[reelId]
    override fun observeCommentsForReel(reelId: String): Flow<List<CommentEntity>> = flowOf(emptyList())
    override suspend fun setReelLiked(reelId: String, liked: Boolean) {}
    override suspend fun setReelStarred(reelId: String, starred: Boolean, starredAt: Long?) {}
    override suspend fun approvePermissionReel(reelId: String, updatedMarkdown: String) {}
    override suspend fun insertComment(comment: CommentEntity) { commentsById[comment.commentId] = comment }
    override suspend fun insertChatMessage(msg: ChatMessageEntity) { chatsById[msg.messageId] = msg }
    override suspend fun getUnprocessedChatMessages(): List<ChatMessageEntity> =
        chatsById.values.filter { !it.isProcessedByWorker }.sortedBy { it.createdAtEpochMs }
    override fun observeChatMessages(): Flow<List<ChatMessageEntity>> = flowOf(chatsById.values.toList())
    override suspend fun getUnprocessedComments(): List<CommentEntity> =
        commentsById.values.filter { !it.isProcessedByWorker }.sortedBy { it.createdAtEpochMs }
    override suspend fun markChatsProcessed(ids: List<String>) {
        ids.forEach { id -> chatsById[id]?.let { chatsById[id] = it.copy(isProcessedByWorker = true) } }
    }
    override suspend fun markCommentsProcessed(ids: List<String>) {
        ids.forEach { id -> commentsById[id]?.let { commentsById[id] = it.copy(isProcessedByWorker = true) } }
    }
    override suspend fun getActiveTasks(): List<TaskEntity> = tasksById.values.filter { it.status == TaskStatus.ACTIVE }
    override fun observeAllTasks(): Flow<List<TaskEntity>> = flowOf(tasksById.values.toList())
    override fun observeTaskById(taskId: String): Flow<TaskEntity?> = flowOf(tasksById[taskId])
    override suspend fun getTaskById(taskId: String): TaskEntity? = tasksById[taskId]
    override suspend fun getActiveTaskForPlanStep(planId: String, stepIndex: Int): TaskEntity? =
        tasksById.values.firstOrNull { it.parentPlanId == planId && it.stepIndex == stepIndex && it.status == TaskStatus.ACTIVE }
    override suspend fun getTaskReel(taskId: String): ReelEntity? =
        reelsById.values.firstOrNull { it.linkedTaskId == taskId && it.reelType == ReelType.TASK }
    override suspend fun getPlanReel(planId: String): ReelEntity? =
        reelsById.values.firstOrNull { it.linkedPlanId == planId && it.reelType == ReelType.PLAN }
    override suspend fun getPlanById(planId: String): PlanEntity? = plansById[planId]
    override fun observePlanById(planId: String): Flow<PlanEntity?> = flowOf(plansById[planId])
    override fun observeAllPlans(): Flow<List<PlanEntity>> = flowOf(plansById.values.toList())
    override suspend fun getActivePlans(): List<PlanEntity> =
        plansById.values.filter { it.status == com.instatask.core.model.PlanStatus.ACTIVE }
    override suspend fun addFocusedTime(taskId: String, deltaMs: Long) {}
    override suspend fun markTaskCompleted(taskId: String) {
        tasksById[taskId]?.let { tasksById[taskId] = it.copy(status = TaskStatus.COMPLETED) }
    }
    override suspend fun updateTaskStatus(taskId: String, status: TaskStatus, updatedAtEpochMs: Long) {
        tasksById[taskId]?.let { tasksById[taskId] = it.copy(status = status, updatedAtEpochMs = updatedAtEpochMs) }
    }
    override suspend fun deleteTaskById(taskId: String) { tasksById.remove(taskId) }
    override suspend fun deleteTaskReelsForTask(taskId: String) {
        reelsById.entries.removeIf { it.value.linkedTaskId == taskId && it.value.reelType == ReelType.TASK }
    }
    override suspend fun updatePlan(plan: PlanEntity) { plansById[plan.planId] = plan }
    override suspend fun updateReels(reels: List<ReelEntity>) { reels.forEach { reelsById[it.reelId] = it } }
    override suspend fun updatePlanReelMarkdown(planReelId: String, newMarkdown: String) {
        reelsById[planReelId]?.let { reelsById[planReelId] = it.copy(markdownContent = newMarkdown) }
    }
    override suspend fun upsertTask(task: TaskEntity) { tasksById[task.taskId] = task }
    override suspend fun upsertPlan(plan: PlanEntity) { plansById[plan.planId] = plan }
    override suspend fun upsertReels(reels: List<ReelEntity>) { reels.forEach { reelsById[it.reelId] = it } }
    override suspend fun insertMemoryChunk(chunk: MemoryChunkEntity) { chunksById[chunk.chunkId] = chunk }
    override suspend fun getAllMemoryChunks(): List<MemoryChunkEntity> = chunksById.values.toList()
    override suspend fun activeDeckCount(): Int = reelsById.values.count { it.inActiveSessionDeck }
    override suspend fun getActiveDeck(): List<ReelEntity> = reelsById.values.filter { it.inActiveSessionDeck }
    override suspend fun clearActiveDeck() {
        reelsById.replaceAll { _, reel -> reel.copy(inActiveSessionDeck = false) }
    }
}
