package com.instatask.core.media

import android.os.SystemClock
import com.instatask.core.model.ActiveStopwatchState
import com.instatask.core.model.StopwatchRunState
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Singleton
class StopwatchState internal constructor(
    private val sessionStore: StopwatchSessionStore,
    private val nowRealtimeProvider: () -> Long,
    private val nowWallEpochProvider: () -> Long,
    private val sessionIdGenerator: () -> String,
) {
    @Inject
    constructor(sessionStore: StopwatchSessionStore) : this(
        sessionStore = sessionStore,
        nowRealtimeProvider = { SystemClock.elapsedRealtime() },
        nowWallEpochProvider = { System.currentTimeMillis() },
        sessionIdGenerator = { UUID.randomUUID().toString() },
    )

    private val lock = Any()
    private val _state = MutableStateFlow(restoreInitialState())
    val state: StateFlow<ActiveStopwatchState> = _state.asStateFlow()
    private val _completedSession = MutableStateFlow<StopwatchCompletedEvent?>(null)
    val completedSession: StateFlow<StopwatchCompletedEvent?> = _completedSession.asStateFlow()

    fun start(taskId: String?, title: String, now: Long) {
        synchronized(lock) {
            val sessionId = sessionIdGenerator()
            val wallNow = nowWallEpochProvider()
            val next = ActiveStopwatchState(
                taskId = taskId,
                taskTitle = title,
                runState = StopwatchRunState.RUNNING,
                accumulatedMs = 0L,
                lastResumedRealtimeMs = now,
                sessionId = sessionId,
            )
            _state.value = next
            sessionStore.saveActiveSession(
                PersistedStopwatchSession(
                    sessionId = sessionId,
                    taskId = taskId,
                    taskTitle = title,
                    runState = StopwatchRunState.RUNNING,
                    accumulatedMs = 0L,
                    lastResumedRealtimeMs = now,
                    lastResumedWallEpochMs = wallNow,
                ),
            )
        }
    }

    fun pause(now: Long) {
        synchronized(lock) {
            val current = _state.value
            if (current.runState != StopwatchRunState.RUNNING) return
            val elapsed = current.computeCurrentElapsedMs(now)
            val sessionId = current.sessionId ?: sessionIdGenerator()
            val next = current.copy(
                runState = StopwatchRunState.PAUSED,
                accumulatedMs = elapsed,
                sessionId = sessionId,
            )
            _state.value = next
            sessionStore.saveActiveSession(
                PersistedStopwatchSession(
                    sessionId = sessionId,
                    taskId = next.taskId,
                    taskTitle = next.taskTitle,
                    runState = StopwatchRunState.PAUSED,
                    accumulatedMs = elapsed,
                    lastResumedRealtimeMs = next.lastResumedRealtimeMs,
                    lastResumedWallEpochMs = nowWallEpochProvider(),
                ),
            )
        }
    }

    fun resume(now: Long) {
        synchronized(lock) {
            val current = _state.value
            if (current.runState != StopwatchRunState.PAUSED) return
            val sessionId = current.sessionId ?: sessionIdGenerator()
            val wallNow = nowWallEpochProvider()
            val next = current.copy(
                runState = StopwatchRunState.RUNNING,
                lastResumedRealtimeMs = now,
                sessionId = sessionId,
            )
            _state.value = next
            sessionStore.saveActiveSession(
                PersistedStopwatchSession(
                    sessionId = sessionId,
                    taskId = next.taskId,
                    taskTitle = next.taskTitle,
                    runState = StopwatchRunState.RUNNING,
                    accumulatedMs = next.accumulatedMs,
                    lastResumedRealtimeMs = now,
                    lastResumedWallEpochMs = wallNow,
                ),
            )
        }
    }

    fun stop(now: Long): ActiveStopwatchState? {
        synchronized(lock) {
            val current = _state.value
            if (current.runState == StopwatchRunState.IDLE) return null
            val elapsed = current.computeCurrentElapsedMs(now)
            val completed = current.copy(
                runState = StopwatchRunState.IDLE,
                accumulatedMs = elapsed,
            )
            _state.value = idleState()
            sessionStore.clearActiveSession()
            return completed
        }
    }

    fun markSessionRecorded(sessionId: String): Boolean =
        sessionStore.tryMarkSessionRecorded(sessionId)

    fun emitCompletedSession(
        taskId: String,
        elapsedMs: Long,
        sessionId: String = sessionIdGenerator(),
    ) {
        _completedSession.value = StopwatchCompletedEvent(
            sessionId = sessionId,
            taskId = taskId,
            elapsedMs = elapsedMs,
        )
    }

    fun acknowledgeCompletedSession(sessionId: String) {
        if (_completedSession.value?.sessionId == sessionId) {
            _completedSession.value = null
        }
    }

    suspend fun reconcileActiveTask(isTaskStillActive: suspend (String) -> Boolean): Boolean {
        val snapshot = synchronized(lock) { _state.value }
        if (snapshot.runState == StopwatchRunState.IDLE) return false
        val linkedTaskId = snapshot.taskId ?: return false
        val active = isTaskStillActive(linkedTaskId)
        if (!active) {
            synchronized(lock) {
                val current = _state.value
                if (current.sessionId == snapshot.sessionId && current.taskId == linkedTaskId) {
                    _state.value = idleState()
                    sessionStore.clearActiveSession()
                    return true
                }
            }
        }
        return false
    }

    private fun restoreInitialState(): ActiveStopwatchState {
        val persisted = sessionStore.loadActiveSession() ?: return idleState()
        if (persisted.runState == StopwatchRunState.RUNNING) {
            val nowRealtime = nowRealtimeProvider()
            // After a device reboot elapsedRealtime() resets below the saved anchor; fall back
            // to wall-clock elapsed delta once and re-anchor on the current monotonic clock.
            if (nowRealtime < persisted.lastResumedRealtimeMs) {
                val nowWall = nowWallEpochProvider()
                val wallDelta = if (persisted.lastResumedWallEpochMs > 0L) {
                    (nowWall - persisted.lastResumedWallEpochMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                val reconciledAccumulated = persisted.accumulatedMs + wallDelta
                sessionStore.saveActiveSession(
                    persisted.copy(
                        accumulatedMs = reconciledAccumulated,
                        lastResumedRealtimeMs = nowRealtime,
                        lastResumedWallEpochMs = nowWall,
                    ),
                )
                return ActiveStopwatchState(
                    taskId = persisted.taskId,
                    taskTitle = persisted.taskTitle,
                    runState = StopwatchRunState.RUNNING,
                    accumulatedMs = reconciledAccumulated,
                    lastResumedRealtimeMs = nowRealtime,
                    sessionId = persisted.sessionId,
                )
            }
        }
        return ActiveStopwatchState(
            taskId = persisted.taskId,
            taskTitle = persisted.taskTitle,
            runState = persisted.runState,
            accumulatedMs = persisted.accumulatedMs,
            lastResumedRealtimeMs = persisted.lastResumedRealtimeMs,
            sessionId = persisted.sessionId,
        )
    }

    private fun idleState() = ActiveStopwatchState(
        taskId = null,
        taskTitle = "",
        runState = StopwatchRunState.IDLE,
        accumulatedMs = 0L,
        lastResumedRealtimeMs = 0L,
        sessionId = null,
    )
}

data class StopwatchCompletedEvent(val sessionId: String, val taskId: String, val elapsedMs: Long)
