package com.instatask.feature.chat

import android.app.Application
import androidx.work.WorkInfo
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.InstaTaskDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class TalkViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val messagesFlow = MutableStateFlow<List<ChatMessageEntity>>(emptyList())
    private val workerStateFlow = MutableStateFlow<WorkInfo.State?>(null)
    private val insertedMessages = mutableListOf<ChatMessageEntity>()
    private var enqueueCount = 0

    private lateinit var fakeDao: InstaTaskDao
    private val fakeApp = Application()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        insertedMessages.clear()
        enqueueCount = 0
        messagesFlow.value = emptyList()
        workerStateFlow.value = null

        // Dynamic proxy implements only the InstaTaskDao methods TalkViewModel calls,
        // so unrelated DAO methods never break this test.
        fakeDao = Proxy.newProxyInstance(
            InstaTaskDao::class.java.classLoader,
            arrayOf(InstaTaskDao::class.java),
        ) { _, method, args ->
            when (method.name) {
                "observeChatMessages" -> messagesFlow as Flow<List<ChatMessageEntity>>
                "insertChatMessage" -> {
                    val entity = args?.firstOrNull() as? ChatMessageEntity
                    if (entity != null) {
                        insertedMessages.add(entity)
                        messagesFlow.value = messagesFlow.value + entity
                    }
                    Unit
                }
                else -> throw UnsupportedOperationException("Unexpected DAO call: ${method.name}")
            }
        } as InstaTaskDao
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = TalkViewModel(
        app = fakeApp,
        dao = fakeDao,
        workerStateFlow = workerStateFlow,
        enqueueWork = { enqueueCount++ },
    )

    @Test
    fun `send inserts unprocessed user message and enqueues batch work`() = runTest {
        val viewModel = createViewModel()

        viewModel.send("Prepare DSP exam by Friday")
        advanceUntilIdle()

        assertEquals(1, insertedMessages.size)
        assertTrue(insertedMessages[0].isFromUser)
        assertFalse(insertedMessages[0].isProcessedByWorker)
        assertEquals("Prepare DSP exam by Friday", insertedMessages[0].text)
        assertEquals(1, enqueueCount)
    }

    @Test
    fun `send ignores blank input`() = runTest {
        val viewModel = createViewModel()

        viewModel.send("   ")
        advanceUntilIdle()

        assertTrue(insertedMessages.isEmpty())
        assertEquals(0, enqueueCount)
    }

    @Test
    fun `isProcessing is true when unprocessed user message exists and worker has not failed`() = runTest {
        val viewModel = createViewModel()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        messagesFlow.value = listOf(
            ChatMessageEntity(
                messageId = "msg-1",
                isFromUser = true,
                text = "Study DSP",
                isProcessedByWorker = false,
                createdAtEpochMs = 1_000L,
            ),
        )
        workerStateFlow.value = WorkInfo.State.RUNNING
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.messages.size)
        assertTrue(state.isProcessing)
        assertFalse(state.hasError)

        collectJob.cancel()
    }

    @Test
    fun `hasError is true and isProcessing is false when unprocessed user message exists and worker failed`() = runTest {
        val viewModel = createViewModel()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        messagesFlow.value = listOf(
            ChatMessageEntity(
                messageId = "msg-1",
                isFromUser = true,
                text = "Study DSP",
                isProcessedByWorker = false,
                createdAtEpochMs = 1_000L,
            ),
        )
        workerStateFlow.value = WorkInfo.State.FAILED
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.hasError)
        assertFalse(state.isProcessing)

        collectJob.cancel()
    }

    @Test
    fun `isProcessing and hasError are false once all user messages are processed`() = runTest {
        val viewModel = createViewModel()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        messagesFlow.value = listOf(
            ChatMessageEntity(
                messageId = "msg-1",
                isFromUser = true,
                text = "Study DSP",
                isProcessedByWorker = true,
                createdAtEpochMs = 1_000L,
            ),
            ChatMessageEntity(
                messageId = "assistant-1",
                isFromUser = false,
                text = "Added task: Study DSP.",
                isProcessedByWorker = true,
                createdAtEpochMs = 2_000L,
            ),
        )
        workerStateFlow.value = WorkInfo.State.SUCCEEDED
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isProcessing)
        assertFalse(state.hasError)

        collectJob.cancel()
    }

    @Test
    fun `retry re-enqueues batch work`() = runTest {
        val viewModel = createViewModel()

        viewModel.retry()

        assertEquals(1, enqueueCount)
    }
}