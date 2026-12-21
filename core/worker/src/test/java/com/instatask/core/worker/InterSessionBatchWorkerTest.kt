package com.instatask.core.worker
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.instatask.core.ai.ExtractedDelta
import com.instatask.core.ai.FakeIntelligenceEngine
import com.instatask.core.ai.LocalRagRetriever
import com.instatask.core.ai.OnDeviceTextEmbedder
import com.instatask.core.ai.TaskIntelligenceEngine
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.CommentEntity
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.InstaTaskDatabase
import com.instatask.core.model.ReelType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun engineThrows_firstAttempt_retries(){
        val worker = buildWorker(engine = ThrowingEngine(), attempt = 0)
        val chat = ChatMessageEntity(
            messageId = "user-1",
            isFromUser = true,
            text = "new trending song",
            isProcessedByWorker = false,
            createdAtEpochMs = 1240L
        )

        runBlocking {
            dao.insertChatMessage(chat)
        }

        val result = runBlocking {
            worker.doWork()
        }

        assertEquals(ListenableWorker.Result.retry(), result)

        val messagesAfterRun1 = runBlocking {
            dao.observeChatMessages().first()
        }
        val assistantMessagesAfterRun1 = messagesAfterRun1.filter { !it.isFromUser }
        assertEquals(0, assistantMessagesAfterRun1.size)

        val userMessageAfterRun1 = messagesAfterRun1.first { it.messageId == "user-1" }
        assertFalse(userMessageAfterRun1.isProcessedByWorker)
    }

    @Test
    fun engineThrows_secondAttempt_retries(){
        val worker = buildWorker(engine = ThrowingEngine(), attempt = 1)
        val chat = ChatMessageEntity(
            messageId = "user-1",
            isFromUser = true,
            text = "new trending song",
            isProcessedByWorker = false,
            createdAtEpochMs = 1240L
        )

        runBlocking {
            dao.insertChatMessage(chat)
        }

        val result = runBlocking {
            worker.doWork()
        }

        assertEquals(ListenableWorker.Result.retry(), result)

        val messagesAfterRun2 = runBlocking {
            dao.observeChatMessages().first()
        }
        val assistantMessagesAfterRun2 = messagesAfterRun2.filter { !it.isFromUser }
        assertEquals(0, assistantMessagesAfterRun2.size)

        val userMessageAfterRun2 = messagesAfterRun2.first { it.messageId == "user-1" }
        assertFalse(userMessageAfterRun2.isProcessedByWorker)
    }

    @Test
    fun engineThrows_thirdAttempt_fails(){
        val worker = buildWorker(engine = ThrowingEngine(), attempt = 2)
        val chat = ChatMessageEntity(
            messageId = "user-1",
            isFromUser = true,
            text = "new trending song",
            isProcessedByWorker = false,
            createdAtEpochMs = 1240L
        )

        runBlocking {
            dao.insertChatMessage(chat)
        }

        val result = runBlocking {
            worker.doWork()
        }

        assertEquals(ListenableWorker.Result.failure(), result)

        val messagesAfterRun3 = runBlocking {
            dao.observeChatMessages().first()
        }
        val assistantMessagesAfterRun3 = messagesAfterRun3.filter { !it.isFromUser }
        assertEquals(0, assistantMessagesAfterRun3.size)

        val userMessageAfterRun3 = messagesAfterRun3.first { it.messageId == "user-1" }
        assertFalse(userMessageAfterRun3.isProcessedByWorker)
    }

    @Test
    fun commentsOnly_doesNotInsertReply() {
        val comment1 = CommentEntity(
            commentId = "comment-1",
            reelId = "reel-1",
            linkedTaskId = null,
            text = "Nice video",
            stopwatchSessionMs = null,
            isProcessedByWorker = false,
            createdAtEpochMs = 1000L
        )

        runBlocking {
            dao.insertComment(comment = comment1)
        }

        val worker = buildWorker()

        val result = runBlocking {
            worker.doWork()
        }

        assertEquals(ListenableWorker.Result.success(), result)

        val messages = runBlocking {
            dao.observeChatMessages().first()
        }
        val assistantMessages = messages.filter { !it.isFromUser }
        assertEquals(0, assistantMessages.size)

        val remainingUnprocessed = runBlocking { dao.getUnprocessedComments() }
        assertEquals(0, remainingUnprocessed.size)
    }

    private class ThrowingEngine : TaskIntelligenceEngine{
        override suspend fun isModelReady(): Boolean {
            throw IllegalStateException("should not be called")
        }

        override suspend fun extractUserDelta(
            rawNotesAndComments: List<String>,
            activeTasks: List<Pair<String, String>>,
        ): ExtractedDelta {
            throw RuntimeException("boom")
        }

        override suspend fun generateReelMarkdown(
            reelType: ReelType,
            subjectTitle: String,
            ragContextSnippets: List<String>,
            likedStyleExamples: List<String>,
        ): String {
            throw IllegalStateException("should not be called")
        }
    }
}