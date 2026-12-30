package com.instatask.core.media

import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.instatask.core.model.StopwatchRunState
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertNotNull
import junit.framework.TestCase.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)

class StopwatchStateTest{
    @Test
    fun pausedSessionIsRestored(){
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val first = StopwatchState(context)

        first.start("task-1", "first test", 1_000L)
        first.pause(61_000L)

        val second = StopwatchState(context)

        assertEquals(60000L, second.state.value.accumulatedMs)
        assertEquals(StopwatchRunState.PAUSED, second.state.value.runState)
        assertEquals("task-1", second.state.value.taskId)
        assertNotNull(first.state.value.sessionId)
        assertEquals(first.state.value.sessionId, second.state.value.sessionId)
    }

    @Test
    fun secondStopReturnsNull(){
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val third = StopwatchState(context)

        third.start("task-2", "second test", 1000L)
        val firstStop = third.stop(2300L)
        assertNotNull(firstStop)

        val secondStop = third.stop(2600L)
        assertNull(secondStop)

        val fourth = StopwatchState(context)
        assertEquals(StopwatchRunState.IDLE, fourth.state.value.runState)
    }

    @Test
    fun restoredAsPausedAfterReboot(){
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 1)

        val fifth = StopwatchState(context)
        fifth.start("task-3", "third test", 1_000L)
        fifth.pause(61_000L)
        fifth.resume(100_000L)

        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 2)

        val sixth = StopwatchState(context)
        assertEquals(StopwatchRunState.PAUSED, sixth.state.value.runState)
        assertEquals(60_000L, sixth.state.value.accumulatedMs)
    }
}
