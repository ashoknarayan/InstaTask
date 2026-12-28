package com.instatask.core.media

import com.instatask.core.model.StopwatchRunState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StopwatchStateTest {

    @Test
    fun restoresRunningSessionAcrossProcessDeathWithAccurateElapsedTime() {
        val store = InMemoryStopwatchSessionStore()
        var realtimeNow = 10_000L
        var wallNow = 1_700_000_000_000L
        var nextId = 0

        val initial = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { realtimeNow },
            nowWallEpochProvider = { wallNow },
            sessionIdGenerator = { "session-${++nextId}" },
        )
        initial.start(taskId = "task-1", title = "Study math", now = realtimeNow)
        realtimeNow += 15_000L
        wallNow += 15_000L

        // Simulate process death and cold restart 30s later (monotonic clock kept ticking).
        realtimeNow += 30_000L
        wallNow += 30_000L
        val restored = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { realtimeNow },
            nowWallEpochProvider = { wallNow },
            sessionIdGenerator = { "session-${++nextId}" },
        )

        val current = restored.state.value
        assertEquals("session-1", current.sessionId)
        assertEquals("task-1", current.taskId)
        assertEquals("Study math", current.taskTitle)
        assertEquals(StopwatchRunState.RUNNING, current.runState)
        assertEquals(45_000L, current.computeCurrentElapsedMs(realtimeNow))
    }

    @Test
    fun restoresPausedSessionWithoutDoubleCountingAcrossPauseResumeCycles() {
        val store = InMemoryStopwatchSessionStore()
        var realtimeNow = 1_000L
        var wallNow = 1_700_000_000_000L

        val first = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { realtimeNow },
            nowWallEpochProvider = { wallNow },
            sessionIdGenerator = { "session-pause" },
        )
        first.start(taskId = "task-2", title = "Write notes", now = realtimeNow)
        realtimeNow += 20_000L
        first.pause(realtimeNow)
        realtimeNow += 60_000L // Time passes while paused -> must NOT accumulate.
        first.resume(realtimeNow)
        realtimeNow += 10_000L
        first.pause(realtimeNow)

        realtimeNow += 120_000L // Process dies while paused.
        val restored = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { realtimeNow },
            nowWallEpochProvider = { wallNow },
            sessionIdGenerator = { "unused" },
        )

        val current = restored.state.value
        assertEquals("session-pause", current.sessionId)
        assertEquals(StopwatchRunState.PAUSED, current.runState)
        assertEquals(30_000L, current.accumulatedMs)
        assertEquals(30_000L, current.computeCurrentElapsedMs(realtimeNow))
    }

    @Test
    fun recoversElapsedTimeAcrossDeviceRebootWhenMonotonicClockResets() {
        val store = InMemoryStopwatchSessionStore()
        var realtimeNow = 500_000L
        var wallNow = 1_700_000_000_000L

        val first = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { realtimeNow },
            nowWallEpochProvider = { wallNow },
            sessionIdGenerator = { "session-reboot" },
        )
        first.start(taskId = "task-3", title = "Review slides", now = realtimeNow)

        // Device reboots: elapsedRealtime resets to 2_000L while 25s of wall time passed.
        realtimeNow = 2_000L
        wallNow += 25_000L
        val restored = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { realtimeNow },
            nowWallEpochProvider = { wallNow },
            sessionIdGenerator = { "unused" },
        )

        val current = restored.state.value
        assertEquals(StopwatchRunState.RUNNING, current.runState)
        assertEquals(25_000L, current.accumulatedMs)
        assertEquals(2_000L, current.lastResumedRealtimeMs)
        assertEquals(25_000L, current.computeCurrentElapsedMs(realtimeNow))
    }

    @Test
    fun repeatedStopReturnsNullAndPreventsDuplicateSessionRecording() {
        val store = InMemoryStopwatchSessionStore()
        var realtimeNow = 5_000L

        val state = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { realtimeNow },
            nowWallEpochProvider = { 1_700_000_000_000L },
            sessionIdGenerator = { "session-once" },
        )
        state.start(taskId = "task-1", title = "Deep work", now = realtimeNow)
        realtimeNow += 12_000L

        val firstStop = state.stop(realtimeNow)
        val secondStop = state.stop(realtimeNow + 1_000L)

        assertNotNull(firstStop)
        assertEquals("session-once", firstStop!!.sessionId)
        assertEquals(12_000L, firstStop.accumulatedMs)
        assertNull(secondStop)
        assertEquals(StopwatchRunState.IDLE, state.state.value.runState)
        assertNull(store.loadActiveSession())

        assertTrue(state.markSessionRecorded("session-once"))
        assertFalse(state.markSessionRecorded("session-once"))
    }

    @Test
    fun reconcileActiveTaskClearsStaleOrCompletedSessionOnStartup() = runBlocking {
        val store = InMemoryStopwatchSessionStore()
        val first = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { 1_000L },
            nowWallEpochProvider = { 1_700_000_000_000L },
            sessionIdGenerator = { "session-stale" },
        )
        first.start(taskId = "deleted-task", title = "Old task", now = 1_000L)

        val restored = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { 5_000L },
            nowWallEpochProvider = { 1_700_000_004_000L },
            sessionIdGenerator = { "unused" },
        )
        val cleared = restored.reconcileActiveTask { taskId -> taskId != "deleted-task" }

        assertTrue(cleared)
        assertEquals(StopwatchRunState.IDLE, restored.state.value.runState)
        assertNull(store.loadActiveSession())
    }

    @Test
    fun reconcileActiveTaskKeepsValidActiveSessionIntact() = runBlocking {
        val store = InMemoryStopwatchSessionStore()
        val state = StopwatchState(
            sessionStore = store,
            nowRealtimeProvider = { 1_000L },
            nowWallEpochProvider = { 1_700_000_000_000L },
            sessionIdGenerator = { "session-active" },
        )
        state.start(taskId = "active-task", title = "Active work", now = 1_000L)

        val cleared = state.reconcileActiveTask { taskId -> taskId == "active-task" }

        assertFalse(cleared)
        assertEquals(StopwatchRunState.RUNNING, state.state.value.runState)
        assertNotNull(store.loadActiveSession())
    }
}

private class InMemoryStopwatchSessionStore : StopwatchSessionStore {
    private var active: PersistedStopwatchSession? = null
    private val recorded = mutableSetOf<String>()

    override fun loadActiveSession(): PersistedStopwatchSession? = active
    override fun saveActiveSession(session: PersistedStopwatchSession) { active = session }
    override fun clearActiveSession() { active = null }
    override fun tryMarkSessionRecorded(sessionId: String): Boolean = recorded.add(sessionId)
}
