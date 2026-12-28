package com.instatask.core.media

import android.content.Context
import android.content.SharedPreferences
import com.instatask.core.model.StopwatchRunState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class PersistedStopwatchSession(
    val sessionId: String,
    val taskId: String?,
    val taskTitle: String,
    val runState: StopwatchRunState,
    val accumulatedMs: Long,
    val lastResumedRealtimeMs: Long,
    val lastResumedWallEpochMs: Long,
)

interface StopwatchSessionStore {
    fun loadActiveSession(): PersistedStopwatchSession?
    fun saveActiveSession(session: PersistedStopwatchSession)
    fun clearActiveSession()
    fun tryMarkSessionRecorded(sessionId: String): Boolean
}

@Singleton
class SharedPreferencesStopwatchSessionStore @Inject constructor(
    @ApplicationContext context: Context,
) : StopwatchSessionStore {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    override fun loadActiveSession(): PersistedStopwatchSession? = synchronized(lock) {
        val sessionId = prefs.getString(KEY_SESSION_ID, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@synchronized null
        val runStateName = prefs.getString(KEY_RUN_STATE, null) ?: return@synchronized null
        val runState = runCatching { StopwatchRunState.valueOf(runStateName) }.getOrNull()
            ?: return@synchronized null
        if (runState == StopwatchRunState.IDLE) return@synchronized null

        PersistedStopwatchSession(
            sessionId = sessionId,
            taskId = prefs.getString(KEY_TASK_ID, null),
            taskTitle = prefs.getString(KEY_TASK_TITLE, "").orEmpty(),
            runState = runState,
            accumulatedMs = prefs.getLong(KEY_ACCUMULATED_MS, 0L).coerceAtLeast(0L),
            lastResumedRealtimeMs = prefs.getLong(KEY_LAST_RESUMED_REALTIME_MS, 0L),
            lastResumedWallEpochMs = prefs.getLong(KEY_LAST_RESUMED_WALL_EPOCH_MS, 0L),
        )
    }

    override fun saveActiveSession(session: PersistedStopwatchSession) {
        synchronized(lock) {
            prefs.edit()
                .putString(KEY_SESSION_ID, session.sessionId)
                .putString(KEY_TASK_ID, session.taskId)
                .putString(KEY_TASK_TITLE, session.taskTitle)
                .putString(KEY_RUN_STATE, session.runState.name)
                .putLong(KEY_ACCUMULATED_MS, session.accumulatedMs.coerceAtLeast(0L))
                .putLong(KEY_LAST_RESUMED_REALTIME_MS, session.lastResumedRealtimeMs)
                .putLong(KEY_LAST_RESUMED_WALL_EPOCH_MS, session.lastResumedWallEpochMs)
                .commit()
        }
    }

    override fun clearActiveSession() {
        synchronized(lock) {
            prefs.edit()
                .remove(KEY_SESSION_ID)
                .remove(KEY_TASK_ID)
                .remove(KEY_TASK_TITLE)
                .remove(KEY_RUN_STATE)
                .remove(KEY_ACCUMULATED_MS)
                .remove(KEY_LAST_RESUMED_REALTIME_MS)
                .remove(KEY_LAST_RESUMED_WALL_EPOCH_MS)
                .commit()
        }
    }

    override fun tryMarkSessionRecorded(sessionId: String): Boolean = synchronized(lock) {
        val cleanId = sessionId.trim()
        if (cleanId.isEmpty()) return@synchronized false

        val existing = prefs.getString(KEY_RECORDED_SESSION_IDS, "")
            .orEmpty()
            .split('\n')
            .filter { it.isNotBlank() }
            .toMutableList()
        if (cleanId in existing) return@synchronized false

        existing.add(cleanId)
        val trimmed = if (existing.size > MAX_RECORDED_SESSIONS) {
            existing.takeLast(MAX_RECORDED_SESSIONS)
        } else {
            existing
        }
        prefs.edit()
            .putString(KEY_RECORDED_SESSION_IDS, trimmed.joinToString("\n"))
            .commit()
        true
    }

    private companion object {
        const val PREFS_NAME = "instatask_stopwatch"
        const val KEY_SESSION_ID = "session_id"
        const val KEY_TASK_ID = "task_id"
        const val KEY_TASK_TITLE = "task_title"
        const val KEY_RUN_STATE = "run_state"
        const val KEY_ACCUMULATED_MS = "accumulated_ms"
        const val KEY_LAST_RESUMED_REALTIME_MS = "last_resumed_realtime_ms"
        const val KEY_LAST_RESUMED_WALL_EPOCH_MS = "last_resumed_wall_epoch_ms"
        const val KEY_RECORDED_SESSION_IDS = "recorded_session_ids"
        const val MAX_RECORDED_SESSIONS = 200
    }
}
