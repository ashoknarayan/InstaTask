package com.instatask

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.instatask.core.ai.LiteRtLmRuntime
import com.instatask.core.ai.LiteRtLmIntelligenceEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class LiteRtLmSmokeTest {

    @Test
    fun generateResponses() = runBlocking {

        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val modelPath = File(
            context.filesDir,
            "models/qwen3.litertlm"
        ).absolutePath

        val runtime = LiteRtLmRuntime()

        try {
            val first = runtime.generate(
                modelPath,
                "/no_think\nWhat is 2 + 2?"
            )

            Log.i("LiteRtSmoke", "Response 1: $first")
            assertTrue(first.isNotBlank())

            val second = runtime.generate(
                modelPath,
                "/no_think\nName one primary colour."
            )

            Log.i("LiteRtSmoke", "Response 2: $second")
            assertTrue(second.isNotBlank())

        } finally {
            runtime.release()
        }
    }

    @Test
    fun testIntelligenceEngine() = runBlocking {

        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val runtime = LiteRtLmRuntime()
        val engine = LiteRtLmIntelligenceEngine(context, runtime)

        try {
            assertTrue(engine.isModelReady())

            val delta = engine.extractUserDelta(
                rawNotesAndComments = listOf(
                    "I need to revise organic chemistry tomorrow."
                ),
                activeTasks = emptyList()
            )

            File(context.filesDir, "litert-result.txt")
                .writeText(delta.toString())

            assertTrue(
                "Expected at least one extracted task",
                delta.newTasks.isNotEmpty()
            )

            assertTrue(delta.completedTaskIds.isEmpty())

        } finally {
            runtime.release()
        }
    }
}