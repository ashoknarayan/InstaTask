package com.instatask.core.worker

import androidx.room.withTransaction
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.InstaTaskDatabase
import com.instatask.core.database.PlanEntity
import com.instatask.core.database.PlanMarkdownFormatter
import com.instatask.core.database.ReelEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.MoodCategory
import com.instatask.core.model.PlanStatus
import com.instatask.core.model.ReelType
import com.instatask.core.model.StepStatus
import com.instatask.core.model.TimeBucket
import javax.inject.Inject

enum class PlanActionResult { SUCCESS, ALREADY_APPROVED, NOT_FOUND, NOT_ALLOWED, INVALID }

/** Database operations for the plan lifecycle. Every write runs in one transaction. */
class PlanRepository(
    private val dao: InstaTaskDao,
    private val transaction: suspend (suspend () -> PlanActionResult) -> PlanActionResult,
    private val now: () -> Long,
) {
    @Inject
    constructor(database: InstaTaskDatabase, dao: InstaTaskDao) : this(
        dao = dao,
        transaction = { block -> database.withTransaction { block() } },
        now = { System.currentTimeMillis() },
    )

    suspend fun saveEdits(planId: String, goalTitle: String, edits: List<StepEdit>): PlanActionResult =
        transaction {
            val plan = dao.getPlanById(planId) ?: return@transaction PlanActionResult.NOT_FOUND
            if (plan.status != PlanStatus.PROPOSED && plan.status != PlanStatus.ACTIVE) {
                return@transaction PlanActionResult.NOT_ALLOWED
            }
            val title = goalTitle.trim()
            val steps = PlanLifecycle.applyEdits(plan.status, plan.steps, edits)
            if (title.isEmpty() || steps == null) return@transaction PlanActionResult.INVALID

            val updated = plan.copy(goalTitle = title, steps = steps, updatedAtEpochMs = now())
            dao.upsertPlan(updated)
            updatePlanReel(updated)
            if (updated.status == PlanStatus.ACTIVE) renameCurrentTask(updated)
            PlanActionResult.SUCCESS
        }

    /** For the Approve button: saves the edits, then approves. A second tap changes nothing. */
    suspend fun saveAndApprove(planId: String, goalTitle: String, edits: List<StepEdit>): PlanActionResult =
        transaction {
            val plan = dao.getPlanById(planId) ?: return@transaction PlanActionResult.NOT_FOUND
            if (plan.status == PlanStatus.ACTIVE) return@transaction PlanActionResult.ALREADY_APPROVED
            if (plan.status != PlanStatus.PROPOSED) return@transaction PlanActionResult.NOT_ALLOWED
            val saved = saveEdits(planId, goalTitle, edits)
            if (saved == PlanActionResult.SUCCESS) approve(planId) else saved
        }

    /** Safe to call twice: a second call changes nothing. */
    suspend fun approve(planId: String): PlanActionResult = transaction {
        val plan = dao.getPlanById(planId) ?: return@transaction PlanActionResult.NOT_FOUND
        if (plan.status == PlanStatus.ACTIVE) return@transaction PlanActionResult.ALREADY_APPROVED
        if (plan.status != PlanStatus.PROPOSED) return@transaction PlanActionResult.NOT_ALLOWED
        val steps = PlanLifecycle.stepsForApproval(plan.steps)
        if (plan.goalTitle.isBlank() || steps == null) return@transaction PlanActionResult.INVALID

        val timestamp = now()
        val approved = plan.copy(
            steps = steps,
            currentStepIndex = 0,
            status = PlanStatus.ACTIVE,
            updatedAtEpochMs = timestamp,
        )
        dao.upsertPlan(approved)
        updatePlanReel(approved)
        // Sequential strategy: only the first step gets a task. PlanProgression creates the rest.
        createFirstTask(approved, timestamp)
        PlanActionResult.SUCCESS
    }

    /** Discarded plans are kept as ARCHIVED, leave the feed and can no longer be approved. */
    suspend fun discard(planId: String): PlanActionResult = transaction {
        val plan = dao.getPlanById(planId) ?: return@transaction PlanActionResult.NOT_FOUND
        if (plan.status != PlanStatus.PROPOSED) return@transaction PlanActionResult.NOT_ALLOWED
        dao.upsertPlan(plan.copy(status = PlanStatus.ARCHIVED, updatedAtEpochMs = now()))
        dao.getReel(plan.planReelId)?.let {
            dao.updateReels(listOf(it.copy(inActiveSessionDeck = false)))
        }
        PlanActionResult.SUCCESS
    }

    private suspend fun updatePlanReel(plan: PlanEntity) {
        dao.updatePlanReelMarkdown(
            plan.planReelId,
            PlanMarkdownFormatter.renderPlanReel(
                goalTitle = plan.goalTitle,
                steps = plan.steps,
                isProposed = plan.status == PlanStatus.PROPOSED,
            ),
        )
    }

    private suspend fun createFirstTask(plan: PlanEntity, timestamp: Long) {
        val step = plan.steps.first()
        val taskId = WorkerRecoveryPolicy.deterministicId("plan-step-task", plan.planId, step.index.toString())
        if (dao.getTaskById(taskId) != null) return
        dao.upsertTask(
            TaskEntity(
                taskId = taskId,
                parentPlanId = plan.planId,
                stepIndex = step.index,
                title = step.title,
                preferredTimeOfDay = TimeBucket.ANY,
                isUrgentTimeCrunch = false,
                isRecurringDaily = false,
                createdAtEpochMs = timestamp,
            ),
        )
        dao.upsertReels(
            listOf(
                ReelEntity(
                    reelId = WorkerRecoveryPolicy.deterministicId(
                        "plan-step-reel",
                        plan.planId,
                        step.index.toString(),
                    ),
                    reelType = ReelType.TASK,
                    linkedTaskId = taskId,
                    linkedPlanId = plan.planId,
                    markdownContent = taskReelMarkdown(step.title),
                    moodCategory = MoodCategory.ENERGETIC,
                    audioTrackId = null,
                    backgroundThemeId = "energy_blue",
                    createdAtEpochMs = timestamp,
                ),
            ),
        )
    }

    private suspend fun renameCurrentTask(plan: PlanEntity) {
        val step = plan.steps.firstOrNull { it.status == StepStatus.CURRENT } ?: return
        val task = dao.getActiveTaskForPlanStep(plan.planId, step.index) ?: return
        if (task.title == step.title) return
        dao.upsertTask(task.copy(title = step.title, updatedAtEpochMs = now()))
        dao.getTaskReel(task.taskId)?.let {
            dao.updateReels(listOf(it.copy(markdownContent = taskReelMarkdown(step.title))))
        }
    }

    private fun taskReelMarkdown(title: String) =
        "## Focus Block: $title\n- **Action:** Tap the stopwatch on the right rail."
}
