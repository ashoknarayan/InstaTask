package com.instatask.core.media

import android.content.Context
import com.instatask.core.model.ActiveStopwatchState
import com.instatask.core.model.StopwatchRunState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import java.util.UUID
import android.provider.Settings

@Singleton
class StopwatchState @Inject constructor(
    @ApplicationContext private val appContext: Context
) {
    private val sessionPrefs = appContext.getSharedPreferences(
        "session_prefs",
        Context.MODE_PRIVATE
    )
    private val _state = MutableStateFlow(
         restore(),
    )
    val state: StateFlow<ActiveStopwatchState> = _state.asStateFlow()
    private val _completedSession = MutableStateFlow<StopwatchCompletedEvent?>(null)
    val completedSession: StateFlow<StopwatchCompletedEvent?> = _completedSession.asStateFlow()

    private fun restore(): ActiveStopwatchState{
        val rawRunState = sessionPrefs.getString("run_state", null)
        if(rawRunState == null){
            return ActiveStopwatchState(null, "", StopwatchRunState.IDLE, 0L, 0L)
        }

        val taskId = sessionPrefs.getString("task_id", null)
        val taskTitle = sessionPrefs.getString("task_title", null)?: ""
        val sessionId = sessionPrefs.getString("session_id", null)
        val accumulatedMs = sessionPrefs.getLong("accumulated_ms", 0L)
        val lastResumedRealtimeMs = sessionPrefs.getLong("last_resumed_realtime_ms", 0L)
        val savedBootCount = sessionPrefs.getInt("boot_count", -1)
        val currentBootCount = currentBootCount()

        val savedRunState: StopwatchRunState = StopwatchRunState.valueOf(rawRunState)
        val runState =
            if (savedRunState == StopwatchRunState.RUNNING && savedBootCount != currentBootCount){
                StopwatchRunState.PAUSED
            } else savedRunState

        return ActiveStopwatchState(taskId, taskTitle, runState, accumulatedMs, lastResumedRealtimeMs, sessionId)
    }

    private fun currentBootCount(): Int =
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private fun save(current: ActiveStopwatchState){
        sessionPrefs.edit()
            .putString("task_id", current.taskId)
            .putString("task_title", current.taskTitle)
            .putString("session_id", current.sessionId)
            .putLong("accumulated_ms", current.accumulatedMs)
            .putLong("last_resumed_realtime_ms", current.lastResumedRealtimeMs)
            .putString("run_state",current.runState.name)
            .putInt("boot_count", currentBootCount())
            .apply()
    }

    fun start(taskId: String?, title: String, now: Long) {
        val sessionId = UUID.randomUUID().toString()
        _state.value = ActiveStopwatchState(taskId, title, StopwatchRunState.RUNNING, 0L, now, sessionId)
        save(_state.value)
    }

    fun pause(now: Long) {
        val current = _state.value
        if (current.runState == StopwatchRunState.RUNNING) {
            val elapsed = current.computeCurrentElapsedMs(now)
            _state.value = current.copy(runState = StopwatchRunState.PAUSED, accumulatedMs = elapsed)
            save(_state.value)
        }
    }

    fun resume(now: Long) {
        val current = _state.value
        if (current.runState == StopwatchRunState.PAUSED) {
            _state.value = current.copy(runState = StopwatchRunState.RUNNING, lastResumedRealtimeMs = now)
            save(_state.value)
        }
    }

    fun stop(now: Long): ActiveStopwatchState? {
        val completed = _state.value

        if(completed.runState == StopwatchRunState.IDLE){
            return null
        }

        val elapsed = completed.computeCurrentElapsedMs(now)
        val result = completed.copy(runState = StopwatchRunState.IDLE, accumulatedMs = elapsed)
        _state.value = ActiveStopwatchState(null, "", StopwatchRunState.IDLE, 0L, 0L)
        sessionPrefs.edit()
            .clear()
            .apply()
        return result
    }

    fun emitCompletedSession(taskId: String, elapsedMs: Long, sessionId: String) {
        _completedSession.value = StopwatchCompletedEvent(
            taskId = taskId,
            elapsedMs = elapsedMs,
            sessionId = sessionId,
        )
    }

    fun acknowledgeCompletedSession(sessionId: String) {
        if (_completedSession.value?.sessionId == sessionId) {
            _completedSession.value = null
        }
    }
}

data class StopwatchCompletedEvent(val sessionId: String, val taskId: String, val elapsedMs: Long)
