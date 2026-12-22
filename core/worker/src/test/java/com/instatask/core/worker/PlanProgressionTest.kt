package com.instatask.core.worker

import com.instatask.core.model.PlanStatus
import com.instatask.core.model.PlanStep
import com.instatask.core.model.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlanProgressionTest {

    @Test
    fun completingFirstStepAdvancesToSecondStep() {
        val steps = listOf(
            PlanStep(index = 0, title = "Read chapter 1", status = StepStatus.CURRENT),
            PlanStep(index = 1, title = "Solve problems", status = StepStatus.PENDING),
            PlanStep(index = 2, title = "Review notes", status = StepStatus.PENDING),
        )

        val result = PlanProgression.calculateAdvancement(
            status = PlanStatus.ACTIVE,
            steps = steps,
            completedStepIndex = 0,
        )!!

        assertEquals(PlanStatus.ACTIVE, result.newStatus)
        assertEquals(1, result.newCurrentStepIndex)
        assertEquals(1, result.nextStep?.index)
        assertEquals(StepStatus.COMPLETED, result.updatedSteps[0].status)
        assertEquals(StepStatus.CURRENT, result.updatedSteps[1].status)
        assertEquals(StepStatus.PENDING, result.updatedSteps[2].status)
    }

    @Test
    fun completingFinalStepMarksPlanCompleted() {
        val steps = listOf(
            PlanStep(index = 0, title = "Read chapter 1", status = StepStatus.COMPLETED),
            PlanStep(index = 1, title = "Solve problems", status = StepStatus.CURRENT),
        )

        val result = PlanProgression.calculateAdvancement(
            status = PlanStatus.ACTIVE,
            steps = steps,
            completedStepIndex = 1,
        )!!

        assertEquals(PlanStatus.COMPLETED, result.newStatus)
        assertNull(result.nextStep)
        assertEquals(StepStatus.COMPLETED, result.updatedSteps[0].status)
        assertEquals(StepStatus.COMPLETED, result.updatedSteps[1].status)
    }

    @Test
    fun archivedPlanDoesNotAdvance() {
        val steps = listOf(
            PlanStep(index = 0, title = "Step 1", status = StepStatus.CURRENT),
            PlanStep(index = 1, title = "Step 2", status = StepStatus.PENDING),
        )

        val result = PlanProgression.calculateAdvancement(
            status = PlanStatus.ARCHIVED,
            steps = steps,
            completedStepIndex = 0,
        )

        assertNull(result)
    }

    @Test
    fun alreadyCompletedPlanDoesNotAdvance() {
        val steps = listOf(
            PlanStep(index = 0, title = "Step 1", status = StepStatus.COMPLETED),
        )

        val result = PlanProgression.calculateAdvancement(
            status = PlanStatus.COMPLETED,
            steps = steps,
            completedStepIndex = 0,
        )

        assertNull(result)
    }

    @Test
    fun repeatingCompletionForAlreadyCompletedStepReturnsNull() {
        val steps = listOf(
            PlanStep(index = 0, title = "Step 1", status = StepStatus.COMPLETED),
            PlanStep(index = 1, title = "Step 2", status = StepStatus.CURRENT),
        )

        val result = PlanProgression.calculateAdvancement(
            status = PlanStatus.ACTIVE,
            steps = steps,
            completedStepIndex = 0,
        )

        assertNull(result)
    }

    @Test
    fun preservesExistingCompletedStepsAfterPlanEdit() {
        // Simulates an edited plan where step 2 was already completed earlier
        // and step 0 is completed now.
        val steps = listOf(
            PlanStep(index = 0, title = "Added step", status = StepStatus.CURRENT),
            PlanStep(index = 1, title = "Middle step", status = StepStatus.PENDING),
            PlanStep(index = 2, title = "Previously done", status = StepStatus.COMPLETED),
        )

        val result = PlanProgression.calculateAdvancement(
            status = PlanStatus.ACTIVE,
            steps = steps,
            completedStepIndex = 0,
        )!!

        assertEquals(PlanStatus.ACTIVE, result.newStatus)
        assertEquals(1, result.newCurrentStepIndex)
        assertEquals(StepStatus.COMPLETED, result.updatedSteps[0].status)
        assertEquals(StepStatus.CURRENT, result.updatedSteps[1].status)
        assertEquals(StepStatus.COMPLETED, result.updatedSteps[2].status)
    }

    @Test
    fun unknownStepIndexReturnsNull() {
        val steps = listOf(
            PlanStep(index = 0, title = "Step 1", status = StepStatus.CURRENT),
        )

        val result = PlanProgression.calculateAdvancement(
            status = PlanStatus.ACTIVE,
            steps = steps,
            completedStepIndex = 99,
        )

        assertNull(result)
    }
}