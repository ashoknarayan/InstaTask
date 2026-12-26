package com.instatask.core.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.instatask.core.ai.ExtractedDelta
import com.instatask.core.ai.LocalRagRetriever
import com.instatask.core.ai.TaskIntelligenceEngine
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.CommentEntity
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.InstaTaskDatabase
import com.instatask.core.database.MemoryChunkEntity
import com.instatask.core.database.PlanEntity
import com.instatask.core.database.PlanMarkdownFormatter
import com.instatask.core.database.ReelEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.MemorySource
import com.instatask.core.model.MoodCategory
import com.instatask.core.model.PlanStatus
import com.instatask.core.model.PlanStep
import com.instatask.core.model.ReelType
import com.instatask.core.model.StepStatus
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException

@HiltWorker
class InterSessionBatchWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val database: InstaTaskDatabase,
    private val dao: InstaTaskDao,
    private val aiEngine: TaskIntelligenceEngine,
    private val ragRetriever: LocalRagRetriever,
) : CoroutineWorker(appContext, params) {

    private val processor = BatchWorkProcessor(
        dao = dao,
        aiEngine = aiEngine,
        ragRetriever = ragRetriever,
        runInTransaction = { block -> database.withTransaction { block() } },
    )

    override suspend fun doWork(): Result = processor.execute(runAttemptCount)
}

internal class BatchWorkProcessor(
    private val dao: InstaTaskDao,
    private val aiEngine: TaskIntelligenceEngine,
    private val ragRetriever: LocalRagRetriever,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val nowBucketProvider: () -> TimeBucket = { FeedRanker.currentTimeBucket(LocalTime.now().hour) },
) {
    suspend fun execute(runAttemptCount: Int): ListenableWorker.Result = try {
        val chats = dao.getUnprocessedChatMessages()
        val comments = dao.getUnprocessedComments()

        if (chats.isNotEmpty() || comments.isNotEmpty()) {
            val chatIds = chats.map { it.messageId }
            val commentIds = comments.map { it.commentId }
            val activeTasks = dao.getActiveTasks()
            val delta = BatchDeltaCoordinator.extractDelta(
                chats = chats,
                comments = comments,
                activeTasks = activeTasks,
                aiEngine = aiEngine,
            )
            // Compute all AI outputs and embeddings outside the Room write transaction so
            // slow or failing inference never leaves partial DB state or holds a write lock.
            val prepared = prepareDelta(
                batchKey = WorkerRecoveryPolicy.batchKey(chatIds, commentIds),
                delta = delta,
                chats = chats,
                comments = comments,
                activeTasks = activeTasks,
            )
            runInTransaction {
                applyPreparedDelta(prepared)
                if (chatIds.isNotEmpty()) dao.markChatsProcessed(chatIds)
                if (commentIds.isNotEmpty()) dao.markCommentsProcessed(commentIds)
                ensureStarterDeckIfNeeded()
                rankAndPersistActiveDeck()
            }
        } else {
            runInTransaction {
                ensureStarterDeckIfNeeded()
                rankAndPersistActiveDeck()
            }
        }
        ListenableWorker.Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        if (WorkerRecoveryPolicy.shouldRetry(
                runAttemptCount = runAttemptCount,
                maxAttempts = WorkerRecoveryPolicy.MAX_BATCH_RETRY_ATTEMPTS,
            )
        ) {
            ListenableWorker.Result.retry()
        } else {
            ListenableWorker.Result.failure()
        }
    }

    private suspend fun prepareDelta(
        batchKey: String,
        delta: ExtractedDelta,
        chats: List<ChatMessageEntity>,
        comments: List<CommentEntity>,
        activeTasks: List<TaskEntity>,
    ): PreparedBatch {
        val now = nowProvider()
        val memoryChunks = mutableListOf<MemoryChunkEntity>()
        val tasks = mutableListOf<TaskEntity>()
        val plans = mutableListOf<PlanEntity>()
        val reels = mutableListOf<ReelEntity>()
        val completions = mutableListOf<PreparedCompletion>()
        val taskUpdates = mutableListOf<PreparedTaskUpdate>()

        delta.coreMotivations.forEachIndexed { index, motivation ->
            ragRetriever.buildMemoryChunk(
                source = MemorySource.ONBOARDING_WHY,
                text = motivation,
                chunkId = WorkerRecoveryPolicy.deterministicId(
                    "memory:motivation",
                    batchKey,
                    index.toString(),
                    motivation.trim().lowercase(),
                ),
            )?.let(memoryChunks::add)
        }

        comments.forEach { comment ->
            ragRetriever.buildMemoryChunk(
                source = MemorySource.COMMENT_FEEDBACK,
                text = comment.text,
                chunkId = WorkerRecoveryPolicy.deterministicId("memory:comment", comment.commentId),
            )?.let(memoryChunks::add)
        }

        for (completedId in delta.completedTaskIds.distinct()) {
            val task = activeTasks.find { it.taskId == completedId } ?: continue
            val winChunk = ragRetriever.buildMemoryChunk(
                source = MemorySource.COMPLETED_WIN,
                text = "Completed: ${task.title}",
                chunkId = WorkerRecoveryPolicy.deterministicId("memory:win", task.taskId),
            )
            val nextStepPayload = task.parentPlanId?.let { planId ->
                prepareNextPlanStepPayload(planId, task.stepIndex ?: 0, now)
            }
            completions.add(
                PreparedCompletion(
                    task = task,
                    winChunk = winChunk,
                    nextStepPayload = nextStepPayload,
                ),
            )
        }

        val completedSet = completions.map { it.task.taskId }.toSet()
        for (update in delta.taskUpdates) {
            if (update.taskId in completedSet) continue
            val existing = activeTasks.find { it.taskId == update.taskId } ?: continue
            val updatedTask = existing.copy(
                title = update.newTitle?.trim()?.takeIf { it.isNotEmpty() } ?: existing.title,
                preferredTimeOfDay = update.newTimeBucket ?: existing.preferredTimeOfDay,
                isUrgentTimeCrunch = update.isUrgentTimeCrunch ?: existing.isUrgentTimeCrunch,
                estimatedMinutes = update.estimatedMinutes?.takeIf { it > 0 } ?: existing.estimatedMinutes,
                dueAtEpochMs = parseDeadlineIsoToEpochMs(update.deadlineIso) ?: existing.dueAtEpochMs,
                updatedAtEpochMs = now,
            )
            if (updatedTask == existing.copy(updatedAtEpochMs = now)) continue
            val reelType = taskReelType(updatedTask.isUrgentTimeCrunch)
            val context = ragRetriever.retrieveTopK(updatedTask.title)
            val markdown = aiEngine.generateReelMarkdown(reelType, updatedTask.title, context, emptyList())
            taskUpdates.add(PreparedTaskUpdate(updatedTask = updatedTask, updatedReelMarkdown = markdown))
        }

        delta.newTasks.forEachIndexed { index, draft ->
            val taskId = WorkerRecoveryPolicy.deterministicId(
                "task",
                batchKey,
                index.toString(),
                draft.title.trim().lowercase(),
            )
            tasks.add(
                TaskEntity(
                    taskId = taskId,
                    parentPlanId = null,
                    stepIndex = null,
                    title = draft.title,
                    preferredTimeOfDay = draft.timeBucket,
                    isUrgentTimeCrunch = draft.isUrgentTimeCrunch,
                    isRecurringDaily = draft.isRecurringDaily,
                    dueAtEpochMs = parseDeadlineIsoToEpochMs(draft.deadlineIso),
                    estimatedMinutes = draft.estimatedMinutes?.takeIf { it > 0 },
                    createdAtEpochMs = now,
                ),
            )
            val reelType = taskReelType(draft.isUrgentTimeCrunch)
            val context = ragRetriever.retrieveTopK(draft.title)
            val markdown = aiEngine.generateReelMarkdown(reelType, draft.title, context, emptyList())
            reels.add(
                ReelEntity(
                    reelId = WorkerRecoveryPolicy.deterministicId("task-reel", taskId),
                    reelType = reelType,
                    linkedTaskId = taskId,
                    linkedPlanId = null,
                    markdownContent = markdown,
                    moodCategory = taskMoodCategory(draft.isUrgentTimeCrunch),
                    audioTrackId = null,
                    backgroundThemeId = taskThemeId(draft.isUrgentTimeCrunch),
                    createdAtEpochMs = now,
                ),
            )
        }

        delta.newGoals.forEachIndexed { index, goal ->
            val planId = WorkerRecoveryPolicy.deterministicId(
                "plan",
                batchKey,
                index.toString(),
                goal.goalTitle.trim().lowercase(),
            )
            val planReelId = WorkerRecoveryPolicy.deterministicId("plan-reel", planId)
            val steps = goal.orderedSteps.mapIndexed { stepIndex, title ->
                PlanStep(
                    index = stepIndex,
                    title = title,
                    status = if (stepIndex == 0) StepStatus.CURRENT else StepStatus.PENDING,
                )
            }
            val plan = PlanEntity(
                planId = planId,
                goalTitle = goal.goalTitle,
                planReelId = planReelId,
                steps = steps,
                currentStepIndex = steps.firstOrNull()?.index ?: 0,
                status = if (steps.isEmpty()) PlanStatus.COMPLETED else PlanStatus.ACTIVE,
                updatedAtEpochMs = now,
            )
            plans.add(plan)
            reels.add(
                ReelEntity(
                    reelId = planReelId,
                    reelType = ReelType.PLAN,
                    linkedTaskId = null,
                    linkedPlanId = planId,
                    markdownContent = PlanMarkdownFormatter.renderPlanReel(goal.goalTitle, steps),
                    moodCategory = MoodCategory.PEACEFUL,
                    audioTrackId = null,
                    backgroundThemeId = "calm_mint",
                    createdAtEpochMs = now,
                ),
            )
            steps.firstOrNull()?.let { step ->
                val stepPayload = buildPlanStepPayload(plan, step, now)
                tasks.add(stepPayload.task)
                reels.add(stepPayload.reel)
            }
            if (goal.requiresExternalFacts) {
                buildPermissionReel(
                    batchKey = batchKey,
                    sourceKey = "goal-$index",
                    query = goal.suggestedSearchQuery ?: goal.goalTitle,
                    createdAtEpochMs = now,
                )?.let(reels::add)
            }
        }

        delta.needsWebLookupQuery?.let { query ->
            buildPermissionReel(
                batchKey = batchKey,
                sourceKey = "delta",
                query = query,
                createdAtEpochMs = now,
            )?.let(reels::add)
        }

        val assistantReply = buildAssistantReply(
            batchKey = batchKey,
            chats = chats,
            delta = delta,
            createdAtEpochMs = now,
        )

        return PreparedBatch(
            memoryChunks = memoryChunks,
            completions = completions,
            taskUpdates = taskUpdates,
            tasks = tasks,
            plans = plans,
            reels = reels,
            assistantReply = assistantReply,
        )
    }

    private suspend fun applyPreparedDelta(prepared: PreparedBatch) {
        prepared.memoryChunks.forEach { dao.insertMemoryChunk(it) }

        val currentlyActiveIds = dao.getActiveTasks().map { it.taskId }.toSet()
        for (completion in prepared.completions) {
            val task = completion.task
            if (task.taskId !in currentlyActiveIds) continue
            dao.markTaskCompleted(task.taskId)
            dao.deleteTaskReelsForTask(task.taskId)
            completion.winChunk?.let { dao.insertMemoryChunk(it) }
            task.parentPlanId?.let { planId ->
                advanceParentPlanInPlace(
                    planId = planId,
                    completedStepIndex = task.stepIndex ?: 0,
                    prebuiltNextStep = completion.nextStepPayload,
                )
            }
        }

        for (update in prepared.taskUpdates) {
            val updated = update.updatedTask
            if (updated.taskId !in currentlyActiveIds) continue
            dao.upsertTask(updated)
            dao.getTaskReel(updated.taskId)?.let { existingReel ->
                dao.updateReels(
                    listOf(
                        existingReel.copy(
                            reelType = taskReelType(updated.isUrgentTimeCrunch),
                            markdownContent = update.updatedReelMarkdown,
                            moodCategory = taskMoodCategory(updated.isUrgentTimeCrunch),
                            backgroundThemeId = taskThemeId(updated.isUrgentTimeCrunch),
                        ),
                    ),
                )
            }
        }

        prepared.tasks.forEach { dao.upsertTask(it) }
        prepared.plans.forEach { dao.upsertPlan(it) }
        if (prepared.reels.isNotEmpty()) {
            dao.upsertReels(prepared.reels)
        }
        prepared.assistantReply?.let { dao.insertChatMessage(it) }
    }

    private fun buildAssistantReply(
        batchKey: String,
        chats: List<ChatMessageEntity>,
        delta: ExtractedDelta,
        createdAtEpochMs: Long,
    ): ChatMessageEntity? {
        if (chats.none { it.isFromUser }) return null
        val sections = mutableListOf<String>()
        delta.understandingSummary?.trim()?.takeIf { it.isNotEmpty() }?.let(sections::add)
        if (delta.clarificationQuestions.isNotEmpty()) {
            sections += delta.clarificationQuestions.joinToString("\n") { question -> "- $question" }
        }
        if (sections.isEmpty()) return null
        return ChatMessageEntity(
            messageId = WorkerRecoveryPolicy.deterministicId("assistant-reply", batchKey),
            isFromUser = false,
            text = sections.joinToString("\n\n"),
            isProcessedByWorker = true,
            createdAtEpochMs = createdAtEpochMs,
        )
    }

    private fun parseDeadlineIsoToEpochMs(deadlineIso: String?): Long? {
        val raw = deadlineIso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            LocalDate.parse(raw)
                .atTime(LocalTime.MAX)
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
        } catch (_: DateTimeException) {
            null
        }
    }

    private fun taskReelType(isUrgent: Boolean): ReelType =
        if (isUrgent) ReelType.MOTIVATIONAL else ReelType.TASK

    private fun taskMoodCategory(isUrgent: Boolean): MoodCategory =
        if (isUrgent) MoodCategory.MOTIVATIONAL else MoodCategory.ENERGETIC

    private fun taskThemeId(isUrgent: Boolean): String =
        if (isUrgent) "motivation_amber" else "energy_blue"

    private suspend fun prepareNextPlanStepPayload(
        planId: String,
        completedStepIndex: Int,
        createdAtEpochMs: Long,
    ): PreparedPlanStep? {
        val plan = dao.getPlanById(planId) ?: return null
        val result = PlanProgression.calculateAdvancement(
            status = plan.status,
            steps = plan.steps,
            completedStepIndex = completedStepIndex,
        ) ?: return null
        val nextStep = result.nextStep ?: return null
        if (dao.getActiveTaskForPlanStep(planId, nextStep.index) != null) return null
        return buildPlanStepPayload(plan, nextStep, createdAtEpochMs)
    }

    private suspend fun advanceParentPlanInPlace(
        planId: String,
        completedStepIndex: Int,
        prebuiltNextStep: PreparedPlanStep?,
    ) {
        val plan = dao.getPlanById(planId) ?: return
        val result = PlanProgression.calculateAdvancement(
            status = plan.status,
            steps = plan.steps,
            completedStepIndex = completedStepIndex,
        ) ?: return

        val updatedPlan = plan.copy(
            steps = result.updatedSteps,
            currentStepIndex = result.newCurrentStepIndex,
            status = result.newStatus,
            updatedAtEpochMs = nowProvider(),
        )
        dao.updatePlan(updatedPlan)
        dao.updatePlanReelMarkdown(
            plan.planReelId,
            PlanMarkdownFormatter.renderPlanReel(plan.goalTitle, result.updatedSteps),
        )
        val nextStep = result.nextStep
        if (nextStep != null &&
            dao.getActiveTaskForPlanStep(planId, nextStep.index) == null &&
            prebuiltNextStep?.task?.stepIndex == nextStep.index
        ) {
            dao.upsertTask(prebuiltNextStep.task)
            dao.upsertReels(listOf(prebuiltNextStep.reel))
        }
    }

    private suspend fun buildPlanStepPayload(
        plan: PlanEntity,
        step: PlanStep,
        createdAtEpochMs: Long,
    ): PreparedPlanStep {
        val taskId = WorkerRecoveryPolicy.deterministicId(
            "plan-step-task",
            plan.planId,
            step.index.toString(),
        )
        val task = TaskEntity(
            taskId = taskId,
            parentPlanId = plan.planId,
            stepIndex = step.index,
            title = step.title,
            preferredTimeOfDay = TimeBucket.ANY,
            isUrgentTimeCrunch = false,
            isRecurringDaily = false,
            status = TaskStatus.ACTIVE,
            createdAtEpochMs = createdAtEpochMs,
        )
        val memories = ragRetriever.retrieveTopK(step.title)
        val markdown = aiEngine.generateReelMarkdown(ReelType.TASK, step.title, memories, emptyList())
        val reel = ReelEntity(
            reelId = WorkerRecoveryPolicy.deterministicId(
                "plan-step-reel",
                plan.planId,
                step.index.toString(),
            ),
            reelType = ReelType.TASK,
            linkedTaskId = taskId,
            linkedPlanId = plan.planId,
            markdownContent = markdown,
            moodCategory = MoodCategory.ENERGETIC,
            audioTrackId = null,
            backgroundThemeId = "energy_blue",
            createdAtEpochMs = createdAtEpochMs,
        )
        return PreparedPlanStep(task = task, reel = reel)
    }

    private fun buildPermissionReel(
        batchKey: String,
        sourceKey: String,
        query: String,
        createdAtEpochMs: Long,
    ): ReelEntity? {
        val cleanQuery = query.trim().take(180)
        if (cleanQuery.isBlank()) return null
        return ReelEntity(
            reelId = WorkerRecoveryPolicy.deterministicId(
                "permission-reel",
                batchKey,
                sourceKey,
                cleanQuery.lowercase(),
            ),
            reelType = ReelType.PERMISSION,
            linkedTaskId = null,
            linkedPlanId = null,
            markdownContent = "## External Research Request\n\nAllow InstaTask to search the web once for **$cleanQuery**?\n\n- Tap ✓ to approve\n- Scroll past to decline",
            moodCategory = MoodCategory.SILENT,
            audioTrackId = null,
            backgroundThemeId = "permission_black",
            permissionQuery = cleanQuery,
            createdAtEpochMs = createdAtEpochMs,
        )
    }

    private suspend fun ensureStarterDeckIfNeeded() {
        if (dao.activeDeckCount() > 0) return
        val now = nowProvider()
        val starter = listOf(
            starterReel(
                "starter-motivation",
                ReelType.MOTIVATIONAL,
                "## You are ready to begin\n\n**Start small.** One honest action is enough.",
                MoodCategory.MOTIVATIONAL,
                "motivation_amber",
                now,
            ),
            starterReel(
                "starter-talk",
                ReelType.INFO,
                "## Talk With Me\n\nTell me what is on your mind. A deadline, a goal, or even a messy vent.",
                MoodCategory.PEACEFUL,
                "calm_mint",
                now,
            ),
            starterReel(
                "starter-task",
                ReelType.TASK,
                "## Choose today's one thing\n\n- Open Talk With Me\n- Add one clear task",
                MoodCategory.ENERGETIC,
                "energy_blue",
                now,
            ),
            starterReel(
                "starter-plan",
                ReelType.PLAN,
                "## A simple weekly reset\n\n- ➡️ Clarify the priority\n- ⬜ Choose two focus blocks\n- ⬜ Review what changed",
                MoodCategory.PEACEFUL,
                "calm_mint",
                now,
            ),
        ).map { fresh ->
            dao.getReel(fresh.reelId)?.copy(inActiveSessionDeck = true) ?: fresh
        }
        dao.upsertReels(starter)
    }

    private fun starterReel(
        id: String,
        type: ReelType,
        content: String,
        mood: MoodCategory,
        theme: String,
        createdAt: Long,
    ) = ReelEntity(
        reelId = id,
        reelType = type,
        linkedTaskId = null,
        linkedPlanId = null,
        markdownContent = content,
        moodCategory = mood,
        audioTrackId = null,
        backgroundThemeId = theme,
        createdAtEpochMs = createdAt,
    )

    private suspend fun rankAndPersistActiveDeck() {
        val reels = dao.getActiveDeck()
        if (reels.isEmpty()) return
        val ranked = FeedRanker.rank(
            reels = reels,
            tasks = dao.getActiveTasks(),
            activePlans = dao.getActivePlans(),
            nowBucket = nowBucketProvider(),
        )
        dao.updateReels(
            ranked.mapIndexed { index, reel ->
                reel.copy(
                    inActiveSessionDeck = index < SESSION_DECK_CAP,
                    sessionOrderRank = ranked.size - index.toFloat(),
                )
            },
        )
    }

    private data class PreparedBatch(
        val memoryChunks: List<MemoryChunkEntity>,
        val completions: List<PreparedCompletion>,
        val taskUpdates: List<PreparedTaskUpdate>,
        val tasks: List<TaskEntity>,
        val plans: List<PlanEntity>,
        val reels: List<ReelEntity>,
        val assistantReply: ChatMessageEntity?,
    )

    private data class PreparedCompletion(
        val task: TaskEntity,
        val winChunk: MemoryChunkEntity?,
        val nextStepPayload: PreparedPlanStep?,
    )

    private data class PreparedTaskUpdate(
        val updatedTask: TaskEntity,
        val updatedReelMarkdown: String,
    )

    private data class PreparedPlanStep(
        val task: TaskEntity,
        val reel: ReelEntity,
    )

    private companion object {
        const val SESSION_DECK_CAP = 60
    }
}
