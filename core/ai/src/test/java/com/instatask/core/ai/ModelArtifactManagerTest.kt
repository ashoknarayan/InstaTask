
package com.instatask.core.ai

import java.io.File
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ModelArtifactManagerTest {

    private lateinit var server: MockWebServer
    private lateinit var tempDir: File

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()

        tempDir = createTempDir(prefix = "model-test")
    }

    @After
    fun cleanup() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    private fun createManager(): ModelArtifactManager {
        return ModelArtifactManager(
            File(tempDir, "Qwen3-0.6B.litertlm"),
            OkHttpClient(),
            server.url("/model").toString()
        )
    }

    @Test
    fun downloadSuccess_savesModelAndMarksReady() {
        val content = "fake-model-content"

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(content)
        )

        val manager = createManager()

        kotlinx.coroutines.runBlocking {
            val file = manager.download()

            assertTrue(file.exists())
            assertEquals(content, file.readText())
            assertEquals(
                ModelArtifactStatus.READY,
                manager.state.value.status
            )
        }
    }

    @Test
    fun downloadFailure_marksStateFailed() {
        server.enqueue(
            MockResponse().setResponseCode(500)
        )

        val manager = createManager()

        kotlinx.coroutines.runBlocking {
            try {
                manager.download()
                fail("Expected download to fail")
            } catch (_: Exception) {
                assertEquals(
                    ModelArtifactStatus.FAILED,
                    manager.state.value.status
                )
            }
        }
    }

    @Test
    fun existingModel_isNotDownloadedAgain() {
        val file = File(tempDir, "Qwen3-0.6B.litertlm")
        file.writeText("existing-model")

        val manager = createManager()

        kotlinx.coroutines.runBlocking {
            val result = manager.download()

            assertEquals(file, result)
            assertEquals(0, server.requestCount)
            assertEquals(
                ModelArtifactStatus.READY,
                manager.state.value.status
            )
        }
    }

    @Test
    fun markLoading_updatesStatus() {
        val manager = createManager()

        manager.markLoading()

        assertEquals(
            ModelArtifactStatus.LOADING,
            manager.state.value.status
        )
    }

    @Test
    fun markFailed_updatesError() {
        val manager = createManager()

        manager.markFailed(Exception("Test error"))

        assertEquals(
            ModelArtifactStatus.FAILED,
            manager.state.value.status
        )
        assertEquals("Test error", manager.state.value.error)
    }
}
