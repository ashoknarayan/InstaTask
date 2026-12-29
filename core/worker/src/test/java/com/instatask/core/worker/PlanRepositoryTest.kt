package com.instatask.core.worker

import com.instatask.core.database.*
import com.instatask.core.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanRepositoryTest {
    private val dao = FakeDao()
    private val repository = PlanRepository(dao, transaction = { it() }, now = { 100L })

    private fun seed(status: PlanStatus = PlanStatus.PROPOSED, vararg steps: PlanStep = arrayOf(
        PlanStep(0, "Read", StepStatus.PENDING),
        PlanStep(1, "Practise", StepStatus.PENDING),
    )) {
        dao.plans["p"] = PlanEntity("p", "Exam", "r", steps.toList(), 0, status, 1L)
        dao.reels["r"] = ReelEntity(
            reelId = "r", reelType = ReelType.PLAN, linkedTaskId = null, linkedPlanId = "p",
            markdownContent = "", moodCategory = MoodCategory.PEACEFUL, audioTrackId = null,
            backgroundThemeId = "calm_mint", createdAtEpochMs = 1L,
        )
    }

    @Test
    fun approvingTwiceCreatesOneTaskForTheFirstStep() = runBlocking {
        seed()
        assertEquals(PlanActionResult.SUCCESS, repository.approve("p"))
        assertEquals(PlanActionResult.ALREADY_APPROVED, repository.approve("p"))
        assertEquals(PlanStatus.ACTIVE, dao.plans.getValue("p").status)
        assertEquals(StepStatus.CURRENT, dao.plans.getValue("p").steps[0].status)
        assertEquals(listOf("Read"), dao.tasks.values.map { it.title })
        assertEquals(0, dao.tasks.values.single().stepIndex)
    }

    @Test
    fun saveAndApproveTwiceDoesNotDuplicateSteps() = runBlocking {
        seed()
        val edits = listOf(StepEdit(1, "Practise"), StepEdit(null, "Revise"))
        assertEquals(PlanActionResult.SUCCESS, repository.saveAndApprove("p", "Finals", edits))
        assertEquals(PlanActionResult.ALREADY_APPROVED, repository.saveAndApprove("p", "Finals", edits))
        assertEquals(listOf("Practise", "Revise"), dao.plans.getValue("p").steps.map { it.title })
        assertEquals(listOf("Practise"), dao.tasks.values.map { it.title })
    }

    @Test
    fun editingProposedPlanReordersStepsWithoutCreatingTasks() = runBlocking {
        seed()
        val result = repository.saveEdits("p", "Finals", listOf(StepEdit(1, "Practise"), StepEdit(null, "Revise")))
        assertEquals(PlanActionResult.SUCCESS, result)
        assertEquals(listOf("Practise", "Revise"), dao.plans.getValue("p").steps.map { it.title })
        assertEquals(listOf(0, 1), dao.plans.getValue("p").steps.map { it.index })
        assertTrue(dao.reels.getValue("r").markdownContent.startsWith("## Finals"))
        assertTrue(dao.tasks.isEmpty())
    }

    @Test
    fun discardedPlanCannotBeApproved() = runBlocking {
        seed()
        assertEquals(PlanActionResult.SUCCESS, repository.discard("p"))
        assertEquals(PlanActionResult.NOT_ALLOWED, repository.approve("p"))
        assertEquals(PlanStatus.ARCHIVED, dao.plans.getValue("p").status)
        assertEquals(false, dao.reels.getValue("r").inActiveSessionDeck)
        assertTrue(dao.tasks.isEmpty())
    }

    @Test
    fun emptyPlanCannotBeApproved() = runBlocking {
        seed(steps = emptyArray())
        assertEquals(PlanActionResult.INVALID, repository.approve("p"))
        assertTrue(dao.tasks.isEmpty())
    }

    @Test
    fun editingActivePlanKeepsProgressAndRenamesCurrentTask() = runBlocking {
        seed()
        repository.approve("p")
        val result = repository.saveEdits(
            "p", "Exam", listOf(StepEdit(0, "Read chapter 1"), StepEdit(null, "Revise")),
        )
        assertEquals(PlanActionResult.SUCCESS, result)
        assertEquals(listOf(0, 2), dao.plans.getValue("p").steps.map { it.index })
        assertEquals("Read chapter 1", dao.tasks.values.single().title)
    }

    @Test
    fun activePlanRejectsRemovingCurrentStepOrChangingCompletedStep() {
        val steps = listOf(
            PlanStep(0, "Read", StepStatus.COMPLETED),
            PlanStep(1, "Practise", StepStatus.CURRENT),
            PlanStep(2, "Revise", StepStatus.PENDING),
        )
        fun edit(vararg edits: StepEdit) = PlanLifecycle.applyEdits(PlanStatus.ACTIVE, steps, edits.toList())

        assertNull(edit(StepEdit(0, "Read"), StepEdit(2, "Revise")))
        assertNull(edit(StepEdit(0, "Changed"), StepEdit(1, "Practise")))
        assertNull(edit(StepEdit(1, "Practise"), StepEdit(0, "Read")))
    }

    private class FakeDao : InstaTaskDao {
        val plans = mutableMapOf<String, PlanEntity>()
        val tasks = mutableMapOf<String, TaskEntity>()
        val reels = mutableMapOf<String, ReelEntity>()

        override fun observeActiveSessionDeck(): Flow<List<ReelEntity>> = error("unused")
        override fun observeStarredReels(): Flow<List<ReelEntity>> = error("unused")
        override fun observeLikedReels(): Flow<List<ReelEntity>> = error("unused")
        override suspend fun getRecentLikedReels(): List<ReelEntity> = error("unused")
        override suspend fun getReel(reelId: String): ReelEntity? = reels[reelId]
        override fun observeCommentsForReel(reelId: String): Flow<List<CommentEntity>> = error("unused")
        override suspend fun setReelLiked(reelId: String, liked: Boolean) = error("unused")
        override suspend fun setReelStarred(reelId: String, starred: Boolean, starredAt: Long?) = error("unused")
        override suspend fun approvePermissionReel(reelId: String, updatedMarkdown: String) = error("unused")
        override suspend fun insertComment(comment: CommentEntity) = error("unused")
        override suspend fun insertChatMessage(msg: ChatMessageEntity) = error("unused")
        override suspend fun getUnprocessedChatMessages(): List<ChatMessageEntity> = error("unused")
        override fun observeChatMessages(): Flow<List<ChatMessageEntity>> = error("unused")
        override suspend fun getUnprocessedComments(): List<CommentEntity> = error("unused")
        override suspend fun markChatsProcessed(ids: List<String>) = error("unused")
        override suspend fun markCommentsProcessed(ids: List<String>) = error("unused")
        override suspend fun getActiveTasks(): List<TaskEntity> = error("unused")
        override fun observeAllTasks(): Flow<List<TaskEntity>> = error("unused")
        override fun observeTaskById(taskId: String): Flow<TaskEntity?> = error("unused")
        override suspend fun getTaskById(taskId: String): TaskEntity? = tasks[taskId]
        override suspend fun getActiveTaskForPlanStep(planId: String, stepIndex: Int): TaskEntity? = tasks.values.firstOrNull { it.parentPlanId == planId && it.stepIndex == stepIndex && it.status == TaskStatus.ACTIVE }
        override suspend fun getTaskReel(taskId: String): ReelEntity? = reels.values.firstOrNull { it.linkedTaskId == taskId && it.reelType == ReelType.TASK }
        override suspend fun getPlanReel(planId: String): ReelEntity? = error("unused")
        override suspend fun getPlanById(planId: String): PlanEntity? = plans[planId]
        override fun observePlanById(planId: String): Flow<PlanEntity?> = error("unused")
        override fun observeAllPlans(): Flow<List<PlanEntity>> = error("unused")
        override suspend fun getActivePlans(): List<PlanEntity> = error("unused")
        override suspend fun addFocusedTime(taskId: String, deltaMs: Long) = error("unused")
        override suspend fun markTaskCompleted(taskId: String) = error("unused")
        override suspend fun updateTaskStatus(taskId: String, status: TaskStatus, updatedAtEpochMs: Long) = error("unused")
        override suspend fun deleteTaskById(taskId: String) = error("unused")
        override suspend fun deleteTaskReelsForTask(taskId: String) = error("unused")
        override suspend fun updatePlan(plan: PlanEntity) = error("unused")
        override suspend fun updateReels(reels: List<ReelEntity>) { reels.forEach { this.reels[it.reelId] = it } }
        override suspend fun updatePlanReelMarkdown(planReelId: String, newMarkdown: String) { reels[planReelId]?.let { reels[planReelId] = it.copy(markdownContent = newMarkdown) } }
        override suspend fun upsertTask(task: TaskEntity) { tasks[task.taskId] = task }
        override suspend fun upsertPlan(plan: PlanEntity) { plans[plan.planId] = plan }
        override suspend fun upsertReels(reels: List<ReelEntity>) { reels.forEach { this.reels[it.reelId] = it } }
        override suspend fun insertMemoryChunk(chunk: MemoryChunkEntity) = error("unused")
        override suspend fun getAllMemoryChunks(): List<MemoryChunkEntity> = error("unused")
        override suspend fun activeDeckCount(): Int = error("unused")
        override suspend fun getActiveDeck(): List<ReelEntity> = error("unused")
        override suspend fun clearActiveDeck() = error("unused")
    }
}
