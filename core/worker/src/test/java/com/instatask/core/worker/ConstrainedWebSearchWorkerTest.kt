package com.instatask.core.worker

import androidx.work.ListenableWorker
import com.instatask.core.ai.DeterministicTextEmbedder
import com.instatask.core.ai.LocalRagRetriever
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.CommentEntity
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.MemoryChunkEntity
import com.instatask.core.database.PlanEntity
import com.instatask.core.database.ReelEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.MoodCategory
import com.instatask.core.model.ReelType
import com.instatask.core.model.TaskStatus
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConstrainedWebSearchWorkerTest {

    private fun createProcessor(
        dao: WebSearchFakeDao,
        fetchSnippets: suspend (String) -> String,
    ) = WebSearchWorkProcessor(
        dao = dao,
        ragRetriever = LocalRagRetriever(dao, DeterministicTextEmbedder()),
        runInTransaction = { block -> dao.runAtomic(block) },
        fetchSnippets = fetchSnippets,
    )

    @Test
    fun blankOrMissingQueryFailsImmediatelyWithoutNetworkCall() = runBlocking {
        val dao = WebSearchFakeDao()
        var fetchCalls = 0
        val processor = createProcessor(dao) {
            fetchCalls++
            "unused"
        }

        assertEquals(ListenableWorker.Result.failure(), processor.execute(null, "perm-1", 0))
        assertEquals(ListenableWorker.Result.failure(), processor.execute("   ", "perm-1", 0))
        assertEquals(0, fetchCalls)
    }

    @Test
    fun alreadyApprovedPermissionReelSkipsDuplicateLookupAndWrite() = runBlocking {
        val dao = WebSearchFakeDao()
        dao.reelsById["perm-1"] = permissionReel(id = "perm-1", approved = true)
        var fetchCalls = 0
        val processor = createProcessor(dao) {
            fetchCalls++
            "new snippet"
        }

        val result = processor.execute("learn kotlin", "perm-1", 0)

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(0, fetchCalls)
        assertTrue(dao.chunksById.isEmpty())
    }

    @Test
    fun successfulSearchApprovesReelAndRetriesRemainIdempotent() = runBlocking {
        val dao = WebSearchFakeDao()
        dao.reelsById["perm-1"] = permissionReel(id = "perm-1", approved = false)
        var fetchCalls = 0
        val processor = createProcessor(dao) {
            fetchCalls++
            "Kotlin coroutines structured concurrency guide"
        }

        assertEquals(ListenableWorker.Result.success(), processor.execute("learn kotlin", "perm-1", 0))
        assertEquals(1, fetchCalls)
        assertEquals(1, dao.chunksById.size)
        assertTrue(dao.reelsById["perm-1"]!!.permissionApproved)

        // Second execution (e.g., duplicate enqueue/recovery) skips fetch and keeps 1 chunk.
        assertEquals(ListenableWorker.Result.success(), processor.execute("learn kotlin", "perm-1", 1))
        assertEquals(1, fetchCalls)
        assertEquals(1, dao.chunksById.size)
    }

    @Test
    fun networkFailureRetriesUpToPolicyLimitWithoutMarkingPermissionApproved() = runBlocking {
        val dao = WebSearchFakeDao()
        dao.reelsById["perm-1"] = permissionReel(id = "perm-1", approved = false)
        val processor = createProcessor(dao) {
            throw IOException("Network timeout")
        }

        assertEquals(ListenableWorker.Result.retry(), processor.execute("learn kotlin", "perm-1", 0))
        assertEquals(
            ListenableWorker.Result.failure(),
            processor.execute("learn kotlin", "perm-1", WorkerRecoveryPolicy.MAX_WEB_SEARCH_RETRY_ATTEMPTS),
        )
        assertFalse(dao.reelsById["perm-1"]!!.permissionApproved)
        assertTrue(dao.chunksById.isEmpty())
    }

    @Test
    fun transactionFailureRollsBackApprovalAndDeterministicChunkIdPreventsDuplicates() = runBlocking {
        val dao = WebSearchFakeDao()
        dao.reelsById["perm-1"] = permissionReel(id = "perm-1", approved = false)
        dao.failOnApprove = true
        val processor = createProcessor(dao) { "Concise Kotlin notes" }

        // Approval threw inside transaction: chunk insert must roll back and worker requests retry.
        assertEquals(ListenableWorker.Result.retry(), processor.execute("learn kotlin", "perm-1", 0))
        assertTrue(dao.chunksById.isEmpty())
        assertFalse(dao.reelsById["perm-1"]!!.permissionApproved)

        // Next retry succeeds cleanly with exactly 1 deterministic chunk.
        dao.failOnApprove = false
        assertEquals(ListenableWorker.Result.success(), processor.execute("learn kotlin", "perm-1", 1))
        assertEquals(1, dao.chunksById.size)
        assertTrue(dao.reelsById["perm-1"]!!.permissionApproved)
    }

    private fun permissionReel(id: String, approved: Boolean) = ReelEntity(
        reelId = id,
        reelType = ReelType.PERMISSION,
        linkedTaskId = null,
        linkedPlanId = null,
        markdownContent = "## External Research Request",
        moodCategory = MoodCategory.SILENT,
        audioTrackId = null,
        backgroundThemeId = "permission_black",
        permissionQuery = "learn kotlin",
        permissionApproved = approved,
        createdAtEpochMs = 100L,
    )
}

private class WebSearchFakeDao : InstaTaskDao {
    val reelsById = linkedMapOf<String, ReelEntity>()
    val chunksById = linkedMapOf<String, MemoryChunkEntity>()
    var failOnApprove = false

    suspend fun runAtomic(block: suspend () -> Unit) {
        val reelsSnap = reelsById.toMap()
        val chunksSnap = chunksById.toMap()
        try {
            block()
        } catch (t: Throwable) {
            reelsById.clear(); reelsById.putAll(reelsSnap)
            chunksById.clear(); chunksById.putAll(chunksSnap)
            throw t
        }
    }

    override suspend fun getReel(reelId: String): ReelEntity? = reelsById[reelId]
    override suspend fun approvePermissionReel(reelId: String, updatedMarkdown: String) {
        if (failOnApprove) throw IllegalStateException("Simulated SQLite write failure")
        reelsById[reelId]?.let {
            reelsById[reelId] = it.copy(permissionApproved = true, markdownContent = updatedMarkdown)
        }
    }
    override suspend fun insertMemoryChunk(chunk: MemoryChunkEntity) { chunksById[chunk.chunkId] = chunk }
    override suspend fun getAllMemoryChunks(): List<MemoryChunkEntity> = chunksById.values.toList()

    override fun observeActiveSessionDeck(): Flow<List<ReelEntity>> = flowOf(emptyList())
    override fun observeStarredReels(): Flow<List<ReelEntity>> = flowOf(emptyList())
    override fun observeLikedReels(): Flow<List<ReelEntity>> = flowOf(emptyList())
    override suspend fun getRecentLikedReels(): List<ReelEntity> = emptyList()
    override suspend fun getAllReels(): List<ReelEntity> = reelsById.values.toList()
    override fun observeCommentsForReel(reelId: String): Flow<List<CommentEntity>> = flowOf(emptyList())
    override suspend fun getAllComments(): List<CommentEntity> = emptyList()
    override suspend fun setReelLiked(reelId: String, liked: Boolean) {}
    override suspend fun setReelStarred(reelId: String, starred: Boolean, starredAt: Long?) {}
    override suspend fun insertComment(comment: CommentEntity) {}
    override suspend fun insertChatMessage(msg: ChatMessageEntity) {}
    override suspend fun getUnprocessedChatMessages(): List<ChatMessageEntity> = emptyList()
    override fun observeChatMessages(): Flow<List<ChatMessageEntity>> = flowOf(emptyList())
    override suspend fun getAllChatMessages(): List<ChatMessageEntity> = emptyList()
    override suspend fun getUnprocessedComments(): List<CommentEntity> = emptyList()
    override suspend fun markChatsProcessed(ids: List<String>) {}
    override suspend fun markCommentsProcessed(ids: List<String>) {}
    override suspend fun getActiveTasks(): List<TaskEntity> = emptyList()
    override fun observeAllTasks(): Flow<List<TaskEntity>> = flowOf(emptyList())
    override suspend fun getAllTasks(): List<TaskEntity> = emptyList()
    override fun observeTaskById(taskId: String): Flow<TaskEntity?> = flowOf(null)
    override suspend fun getTaskById(taskId: String): TaskEntity? = null
    override suspend fun getActiveTaskForPlanStep(planId: String, stepIndex: Int): TaskEntity? = null
    override suspend fun getTaskReel(taskId: String): ReelEntity? = null
    override suspend fun getPlanReel(planId: String): ReelEntity? = null
    override suspend fun getPlanById(planId: String): PlanEntity? = null
    override fun observePlanById(planId: String): Flow<PlanEntity?> = flowOf(null)
    override fun observeAllPlans(): Flow<List<PlanEntity>> = flowOf(emptyList())
    override suspend fun getAllPlans(): List<PlanEntity> = emptyList()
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
    override suspend fun activeDeckCount(): Int = 0
    override suspend fun getActiveDeck(): List<ReelEntity> = emptyList()
    override suspend fun clearActiveDeck() {}
}
