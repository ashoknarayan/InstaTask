package com.instatask.core.database

import com.instatask.core.model.PlanStep
import com.instatask.core.model.StepStatus
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvertersTest {
    private val converters = Converters()

    @Test
    fun planStepsRoundTripAndIgnoreFutureUnknownFields() {
        val original = listOf(
            PlanStep(0, "Outline scope", StepStatus.COMPLETED),
            PlanStep(1, "Write migration", StepStatus.CURRENT),
            PlanStep(2, "Verify data", StepStatus.PENDING),
        )

        val encoded = converters.fromPlanSteps(original)
        assertEquals(original, converters.toPlanSteps(encoded))
        assertTrue(converters.toPlanSteps("   ").isEmpty())

        val futurePayload =
            """[{"index":0,"title":"Persisted step","status":"CURRENT","estimatedMinutes":25}]"""
        val decoded = converters.toPlanSteps(futurePayload)
        assertEquals(listOf(PlanStep(0, "Persisted step", StepStatus.CURRENT)), decoded)
    }

    @Test
    fun floatArrayEmbeddingsRoundTripWithoutPrecisionLoss() {
        val embedding = floatArrayOf(0f, 0.25f, -0.5f, 1.0f, 3.1415927f)
        val bytes = converters.fromFloatArray(embedding)
        assertArrayEquals(embedding, converters.toFloatArray(bytes), 0f)
        assertEquals(0, converters.toFloatArray(byteArrayOf()).size)
    }
}
