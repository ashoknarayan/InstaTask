package com.instatask

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.instatask.core.ai.LiteRtIntelligenceEngine
import com.instatask.core.ai.LiteRtRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class LiteRtSmokeTest {

    companion object {
        private const val TAG = "InstaTaskLLM"

        private const val MODEL_FILENAME =
            "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm"
    }

    @Test
    fun testModelInference() {
        runBlocking {

            val context = InstrumentationRegistry
                .getInstrumentation()
                .targetContext

            val modelFile = File(
                context.filesDir,
                "models/$MODEL_FILENAME"
            )

            assertTrue(
                "Model file does not exist",
                modelFile.isFile
            )

            assertTrue(
                "Model file is empty",
                modelFile.length() > 0
            )

            val runtime = LiteRtRuntime()
            val engine = LiteRtIntelligenceEngine(runtime)

            try {

                assertFalse(engine.isModelReady())

                val loadStart = System.currentTimeMillis()

                withContext(Dispatchers.Main) {
                    engine.initialize(modelFile.absolutePath)
                }

                Log.i(
                    TAG,
                    "Model loaded in ${System.currentTimeMillis() - loadStart} ms"
                )

                assertTrue(engine.isModelReady())

                // First inference

                val start1 = System.currentTimeMillis()

                val response1 = withContext(Dispatchers.Main) {
                    engine.generateText(
                        "What is 2 + 2? Give a short answer. /no_think"
                    )
                }

                Log.i(TAG, "Response 1: $response1")

                Log.i(
                    TAG,
                    "Inference 1: ${System.currentTimeMillis() - start1} ms"
                )

                assertTrue(
                    "First response is empty",
                    response1.isNotBlank()
                )

                // Second inference: same conversation

                val prompt2 =
                    "What is 4 + 3? Give a short answer. /no_think"

                val start2 = System.currentTimeMillis()

                val response2 = withContext(Dispatchers.Main) {
                    engine.generateText(
                        prompt = prompt2,
                        freshConversation = false
                    )
                }

                Log.i(TAG, "Response 2 (same session): $response2")

                Log.i(
                    TAG,
                    "Inference 2: ${System.currentTimeMillis() - start2} ms"
                )

                // Third inference: fresh conversation

                val start3 = System.currentTimeMillis()

                val response3 = withContext(Dispatchers.Main) {
                    engine.generateText(
                        prompt = prompt2,
                        freshConversation = true
                    )
                }

                Log.i(TAG, "Response 3 (fresh session): $response3")

                Log.i(
                    TAG,
                    "Inference 3: ${System.currentTimeMillis() - start3} ms"
                )

                assertTrue(
                    "Second response is empty in the reused session",
                    response2.isNotBlank()
                )

                assertTrue(
                    "Third response is empty in the fresh session",
                    response3.isNotBlank()
                )

                assertTrue(engine.isModelReady())

            } finally {

                engine.release()

                assertFalse(engine.isModelReady())

                Log.i(TAG, "Model resources released successfully")
            }

            Log.i(TAG, "All LiteRT smoke tests passed")
        }
    }
}