package com.instatask.core.worker

import com.instatask.core.ai.LocalRagRetriever
import com.instatask.core.ai.TaskIntelligenceEngine
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.PlanEntity
import com.instatask.core.database.PlanMarkdownFormatter
import com.instatask.core.database.ReelEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.MoodCategory
import com.instatask.core.model.PlanStatus
import com.instatask.core.model.PlanStep
import com.instatask.core.model.ReelType
import com.instatask.core.model.StepStatus
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket
import java.util.UUID
import javax.inject.Inject

/** Applies the shared plan-step transition after a linked task is completed. */
class PlanProgressionHandler @Inject constructor(
    private val dao: InstaTaskDao,
    private val aiEngine: TaskIntelligenceEngine,
    private val ragRetriever: LocalRagRetriever,
) {
    suspend fun advanceAfterCompletion(task: TaskEntity) {
        val planId = task.parentPlanId ?: return
        val completedStepIndex = task.stepIndex ?: return
        val plan = dao.getPlanById(planId) ?: return
        if (plan.status != PlanStatus.ACTIVE) return

        val nextStep = plan.steps
            .filter { it.index > completedStepIndex }
            .minByOrNull { it.index }
        val updatedSteps = plan.steps.map { step ->
            when {
                step.index <= completedStepIndex -> step.copy(status = StepStatus.COMPLETED)
                step.index == nextStep?.index -> step.copy(status = StepStatus.CURRENT)
                else -> step.copy(status = StepStatus.PENDING)
            }
        }
        val updatedPlan = plan.copy(
            steps = updatedSteps,
            currentStepIndex = nextStep?.index ?: (completedStepIndex + 1),
            status = if (nextStep == null) PlanStatus.COMPLETED else PlanStatus.ACTIVE,
            updatedAtEpochMs = System.currentTimeMillis(),
        )

        dao.updatePlan(updatedPlan)
        dao.updatePlanReelMarkdown(
            plan.planReelId,
            PlanMarkdownFormatter.renderPlanReel(plan.goalTitle, updatedSteps),
        )

        if (nextStep != null && dao.getActiveTaskForPlanStep(planId, nextStep.index) == null) {
            createTaskForPlanStep(updatedPlan, nextStep)
        }
    }

    suspend fun createTaskForPlanStep(plan: PlanEntity, step: PlanStep) {
        val taskId = UUID.randomUUID().toString()
        val task = TaskEntity(
            taskId = taskId,
            parentPlanId = plan.planId,
            stepIndex = step.index,
            title = step.title,
            preferredTimeOfDay = TimeBucket.ANY,
            isUrgentTimeCrunch = false,
            isRecurringDaily = false,
            status = TaskStatus.ACTIVE,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        dao.upsertTask(task)
        val memories = ragRetriever.retrieveTopK(step.title)
        val markdown = aiEngine.generateReelMarkdown(ReelType.TASK, step.title, memories, emptyList())
        dao.upsertReels(
            listOf(
                ReelEntity(
                    reelId = UUID.randomUUID().toString(),
                    reelType = ReelType.TASK,
                    linkedTaskId = taskId,
                    linkedPlanId = plan.planId,
                    markdownContent = markdown,
                    moodCategory = MoodCategory.ENERGETIC,
                    audioTrackId = null,
                    backgroundThemeId = "energy_blue",
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            ),
        )
    }
}
