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

    @Test
    fun emptyDatabase_returnsSuccess(){
        val fakeEmbedder = object : OnDeviceTextEmbedder {
            override suspend fun embed(text: String): FloatArray = FloatArray(1)
        }
        val retriever = LocalRagRetriever(dao, fakeEmbedder)
        val engine = FakeIntelligenceEngine()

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

        val worker = TestListenableWorkerBuilder<InterSessionBatchWorker>(context).setWorkerFactory(workerFactory).build()
        val result = runBlocking {
            worker.doWork()
        }
        assertEquals(ListenableWorker.Result.success(), result)
    }

    @Test
    fun chatInputPersistsAssistantReply(){
        val fakeEmbedder = object : OnDeviceTextEmbedder {
            override suspend fun embed(text: String): FloatArray = FloatArray(1)
        }
        val retriever = LocalRagRetriever(dao, fakeEmbedder)
        val engine = FakeIntelligenceEngine()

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

        val worker = TestListenableWorkerBuilder<InterSessionBatchWorker>(context).setWorkerFactory(workerFactory).build()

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
}