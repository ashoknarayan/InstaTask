package com.instatask.core.worker

import com.instatask.core.model.PlanStatus
import com.instatask.core.model.PlanStep
import com.instatask.core.model.StepStatus

/** One step as submitted by the review UI. [index] is null for a newly added step. */
data class StepEdit(val index: Int?, val title: String)

/** Pure rules for proposing, editing and approving plans. */
object PlanLifecycle {
    /** Returns the new step list, or null if the edit is not allowed. */
    fun applyEdits(status: PlanStatus, current: List<PlanStep>, edits: List<StepEdit>): List<PlanStep>? {
        if (edits.isEmpty() || edits.any { it.title.isBlank() }) return null
        val keptIndices = edits.mapNotNull { it.index }
        val byIndex = current.associateBy { it.index }
        if (keptIndices.size != keptIndices.toSet().size) return null
        if (keptIndices.any { it !in byIndex }) return null

        return when (status) {
            // No tasks exist yet, so steps can be freely reordered and renumbered.
            PlanStatus.PROPOSED -> edits.mapIndexed { position, edit ->
                PlanStep(position, edit.title.trim(), StepStatus.PENDING)
            }
            PlanStatus.ACTIVE -> editActive(current, edits, keptIndices)
            PlanStatus.COMPLETED, PlanStatus.ARCHIVED -> null
        }
    }

    /**
     * Tasks point at steps by index, so existing steps keep their index and order.
     * New steps go at the end. Completed and current steps cannot be removed.
     */
    private fun editActive(
        current: List<PlanStep>,
        edits: List<StepEdit>,
        keptIndices: List<Int>,
    ): List<PlanStep>? {
        if (keptIndices != keptIndices.sorted()) return null
        if (edits.dropWhile { it.index != null }.any { it.index != null }) return null
        if (current.any { it.status != StepStatus.PENDING && it.index !in keptIndices }) return null

        val byIndex = current.associateBy { it.index }
        var nextIndex = (current.maxOfOrNull { it.index } ?: -1) + 1
        return edits.map { edit ->
            val title = edit.title.trim()
            val index = edit.index
            if (index == null) {
                PlanStep(nextIndex++, title, StepStatus.PENDING)
            } else {
                val old = byIndex.getValue(index)
                if (old.status == StepStatus.COMPLETED && old.title != title) return null
                old.copy(title = title)
            }
        }
    }

    /** Steps for a newly approved plan: blanks dropped, first step CURRENT. Null if none are usable. */
    fun stepsForApproval(steps: List<PlanStep>): List<PlanStep>? =
        steps.sortedBy { it.index }
            .filter { it.title.isNotBlank() }
            .mapIndexed { position, step ->
                step.copy(
                    index = position,
                    status = if (position == 0) StepStatus.CURRENT else StepStatus.PENDING,
                )
            }
            .takeIf { it.isNotEmpty() }
}
