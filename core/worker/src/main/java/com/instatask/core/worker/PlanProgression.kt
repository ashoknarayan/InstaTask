package com.instatask.core.worker

import com.instatask.core.model.PlanStatus
import com.instatask.core.model.PlanStep
import com.instatask.core.model.StepStatus

/**
 * Result of advancing a plan after a linked task is completed.
 * Returns null if the plan is not eligible to advance.
 */
data class PlanAdvancementResult(
    val updatedSteps: List<PlanStep>,
    val nextStep: PlanStep?,
    val newStatus: PlanStatus,
    val newCurrentStepIndex: Int,
)

object PlanProgression {
    fun calculateAdvancement(
        status: PlanStatus,
        steps: List<PlanStep>,
        completedStepIndex: Int,
    ): PlanAdvancementResult? {
        // 1. Only ACTIVE plans may advance (blocks PROPOSED, ARCHIVED, and COMPLETED).
        if (status != PlanStatus.ACTIVE) return null

        // 2. Find the step that was just completed; ignore if missing or already completed.
        val targetStep = steps.find { it.index == completedStepIndex } ?: return null
        if (targetStep.status == StepStatus.COMPLETED) return null

        // 3. Sort steps by index and find the next uncompleted step.
        val sortedSteps = steps.sortedBy { it.index }
        val nextStep = sortedSteps.firstOrNull {
            it.index != completedStepIndex && it.status != StepStatus.COMPLETED
        }

        // 4. Preserve already-completed steps (safe even after plan edits).
        val updatedSteps = sortedSteps.map { step ->
            when {
                step.index == completedStepIndex -> step.copy(status = StepStatus.COMPLETED)
                step.status == StepStatus.COMPLETED -> step
                step.index == nextStep?.index -> step.copy(status = StepStatus.CURRENT)
                else -> step.copy(status = StepStatus.PENDING)
            }
        }

        // 5. Mark plan COMPLETED if no uncompleted steps remain.
        val newStatus = if (nextStep == null) PlanStatus.COMPLETED else PlanStatus.ACTIVE
        val newCurrentStepIndex = nextStep?.index ?: completedStepIndex

        return PlanAdvancementResult(
            updatedSteps = updatedSteps,
            nextStep = nextStep,
            newStatus = newStatus,
            newCurrentStepIndex = newCurrentStepIndex,
        )
    }
}