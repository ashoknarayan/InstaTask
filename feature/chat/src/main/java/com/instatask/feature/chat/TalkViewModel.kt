package com.instatask.feature.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.worker.FeedOrdering
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class TalkUiState(
    val messages: List<ChatMessageEntity> = emptyList(),
    val isProcessing: Boolean = false,
    val hasError: Boolean = false,
)

@HiltViewModel
class TalkViewModel(
    app: Application,
    private val dao: InstaTaskDao,
    workerStateFlow: Flow<WorkInfo.State?>,
    private val enqueueWork: () -> Unit,
) : AndroidViewModel(app) {

    @Inject
    constructor(
        app: Application,
        dao: InstaTaskDao,
    ) : this(
        app = app,
        dao = dao,
        workerStateFlow = WorkManager.getInstance(app)
            .getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME)
            .map { workInfos ->
                workInfos.lastOrNull { it.state == WorkInfo.State.RUNNING }?.state
                    ?: workInfos.lastOrNull()?.state
            },
        enqueueWork = {
            FeedOrdering.enqueueBatch(WorkManager.getInstance(app))
        },
    )

    companion object {
        const val UNIQUE_WORK_NAME = "instatask-inter-session"
    }

    // Kept temporarily so TalkWithMeScreen.kt compiles cleanly until Person 4 merges Sub-Issue 04.4
    val messages: StateFlow<List<ChatMessageEntity>> = dao.observeChatMessages()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val uiState: StateFlow<TalkUiState> = combine(
        dao.observeChatMessages(),
        workerStateFlow,
    ) { chatMessages, workerState ->
        val hasUnprocessedUserMessages = chatMessages.any {
            it.isFromUser && !it.isProcessedByWorker
        }
        val hasError = hasUnprocessedUserMessages && workerState == WorkInfo.State.FAILED
        val isProcessing = hasUnprocessedUserMessages && !hasError

        TalkUiState(
            messages = chatMessages,
            isProcessing = isProcessing,
            hasError = hasError,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TalkUiState(),
    )

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return

        viewModelScope.launch {
            dao.insertChatMessage(
                ChatMessageEntity(
                    messageId = UUID.randomUUID().toString(),
                    isFromUser = true,
                    text = trimmed,
                    isProcessedByWorker = false,
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
            enqueueWork()
        }
    }

    fun retry() {
        enqueueWork()
    }
}
