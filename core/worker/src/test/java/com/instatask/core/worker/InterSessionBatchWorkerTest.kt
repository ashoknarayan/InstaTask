package com.instatask.core.worker
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.instatask.core.ai.FakeIntelligenceEngine
import com.instatask.core.ai.LocalRagRetriever
import com.instatask.core.ai.OnDeviceTextEmbedder
import com.instatask.core.ai.TaskIntelligenceEngine
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.InstaTaskDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InterSessionBatchWorkerTest {
    private lateinit var db: InstaTaskDatabase
    private lateinit var dao: InstaTaskDao
    private lateinit var context: Context

    @Before
    fun createDb() {
        context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, InstaTaskDatabase::class.java).allowMainThreadQueries().build()
        dao = db.dao()
    }

    @After
    fun closeDb() {
        db.close()
    }

    private fun buildWorker(engine: TaskIntelligenceEngine = FakeIntelligenceEngine(), attempt: Int = 0): InterSessionBatchWorker {
        val fakeEmbedder = object : OnDeviceTextEmbedder {
            override suspend fun embed(text: String): FloatArray = FloatArray(1)
        }
        val retriever = LocalRagRetriever(dao, fakeEmbedder)

        val workerFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker? {
                return if (workerClassName == InterSessionBatchWorker::class.java.name) {
                    InterSessionBatchWorker(
                        appContext = appContext,
                        params = workerParameters,
                        database = db,
                        dao = dao,
                        aiEngine = engine,
                        ragRetriever = retriever
                    )
                } else {
                    null
                }
            }
        }

        return TestListenableWorkerBuilder<InterSessionBatchWorker>(context).setWorkerFactory(workerFactory).setRunAttemptCount(attempt).build()
    }

    @Test
    fun emptyDatabase_returnsSuccess(){

        val worker = buildWorker()
        val result = runBlocking {
            worker.doWork()
        }
        assertEquals(ListenableWorker.Result.success(), result)
    }

    @Test
    fun chatInputPersistsAssistantReply(){

        val worker = buildWorker()

        val chat1 = ChatMessageEntity(
            messageId = "user-1",
            isFromUser = true,
            text = "new trending song",
            isProcessedByWorker = false,
            createdAtEpochMs = 1240L
        )

        runBlocking {
            dao.insertChatMessage(chat1)
        }

        val result = runBlocking {
            worker.doWork()
        }

        assertEquals(ListenableWorker.Result.success(), result)

        val messages = runBlocking {
            dao.observeChatMessages().first()
        }

        val assistantMessages = messages.filter { !it.isFromUser }
        assertEquals(1, assistantMessages.size)

        val reply = assistantMessages.single()
        assertTrue(reply.messageId.startsWith("assistant-"))
        assertTrue(reply.isProcessedByWorker)

        val userMessage = messages.first { it.messageId == "user-1" }
        assertTrue(userMessage.isProcessedByWorker)
    }

    @Test
    fun reRun_doesNotDuplicateReply() {
        val worker1 = buildWorker()

        val chat1 = ChatMessageEntity(
            messageId = "user-1",
            isFromUser = true,
            text = "new trending song",
            isProcessedByWorker = false,
            createdAtEpochMs = 1240L
        )

        runBlocking {
            dao.insertChatMessage(chat1)
        }

        val result1 = runBlocking {
            worker1.doWork()
        }

        assertEquals(ListenableWorker.Result.success(), result1)

        val messagesAfterRun1 = runBlocking {
            dao.observeChatMessages().first()
        }
        val assistantMessagesAfterRun1 = messagesAfterRun1.filter { !it.isFromUser }
        assertEquals(1, assistantMessagesAfterRun1.size)

        val worker2 = buildWorker()

        // Reset the same row before re-running to verify idempotency.
        runBlocking {
            dao.insertChatMessage(chat1)
        }

        val result2 = runBlocking {
            worker2.doWork()
        }

        assertEquals(ListenableWorker.Result.success(), result2)

        val messagesAfterRun2 = runBlocking {
            dao.observeChatMessages().first()
        }

        val assistantMessagesAfterRun2 = messagesAfterRun2.filter { !it.isFromUser }
        assertEquals(1, assistantMessagesAfterRun2.size)
    }
}