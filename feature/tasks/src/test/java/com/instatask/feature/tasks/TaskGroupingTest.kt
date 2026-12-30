package com.instatask.feature.tasks

import com.instatask.core.database.TaskEntity
import com.instatask.core.model.TaskPriority
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class TaskGroupingTest {
    private val zone: ZoneId = ZoneId.of("UTC")
    private val today: LocalDate = LocalDate.of(2026, 12, 19)
    private val nowMs: Long = today.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun groupsOverdueActiveUpcomingAndCompletedCorrectly() {
        val yesterdayEnd = TaskGrouping.endOfDayEpochMs(today.minusDays(1), zone)
        val todayEnd = TaskGrouping.endOfDayEpochMs(today, zone)
        val tomorrowEnd = TaskGrouping.endOfDayEpochMs(today.plusDays(1), zone)

        val overdueTask = task("1", "Overdue", dueAt = yesterdayEnd)
        val todayTask = task("2", "Due today", dueAt = todayEnd)
        val unscheduledTask = task("3", "No due date", dueAt = null, priority = TaskPriority.HIGH)
        val upcomingTask = task("4", "Next week", dueAt = tomorrowEnd)
        val completedTask = task("5", "Done", dueAt = yesterdayEnd, status = TaskStatus.COMPLETED)

        val grouped = TaskGrouping.group(
            tasks = listOf(overdueTask, todayTask, unscheduledTask, upcomingTask, completedTask),
            nowEpochMs = nowMs,
            zoneId = zone,
        )

        assertEquals(listOf("1"), grouped.overdue.map { it.taskId })
        assertEquals(listOf("3", "2"), grouped.active.map { it.taskId })
        assertEquals(listOf("4"), grouped.upcoming.map { it.taskId })
        assertEquals(listOf("5"), grouped.completed.map { it.taskId })
    }

    @Test
    fun searchFiltersByTitleAndDescription() {
        val tasks = listOf(
            task("1", "Submit DSP assignment", description = "Chapter 4 problems"),
            task("2", "Buy groceries", description = "Milk and eggs"),
            task("3", "Review lecture", description = "DSP Fourier notes"),
        )

        val grouped = TaskGrouping.group(
            tasks = tasks,
            nowEpochMs = nowMs,
            zoneId = zone,
            query = "dsp",
        )

        assertEquals(setOf("1", "3"), grouped.active.map { it.taskId }.toSet())
    }

    @Test
    fun formatsDueLabelsAndDurations() {
        assertEquals("Today", TaskGrouping.formatDueDateLabel(nowMs, nowMs, zone))
        assertEquals(
            "Tomorrow",
            TaskGrouping.formatDueDateLabel(
                TaskGrouping.endOfDayEpochMs(today.plusDays(1), zone),
                nowMs,
                zone,
            ),
        )
        assertEquals("45m", TaskGrouping.formatDurationMinutes(45))
        assertEquals("1h 30m", TaskGrouping.formatDurationMinutes(90))
        assertEquals("25m", TaskGrouping.formatFocusedMs(25 * 60_000L))
    }

    private fun task(
        id: String,
        title: String,
        dueAt: Long? = null,
        priority: TaskPriority = TaskPriority.MEDIUM,
        status: TaskStatus = TaskStatus.ACTIVE,
        description: String? = null,
    ) = TaskEntity(
        taskId = id,
        parentPlanId = null,
        stepIndex = null,
        title = title,
        preferredTimeOfDay = TimeBucket.ANY,
        isUrgentTimeCrunch = false,
        isRecurringDaily = false,
        status = status,
        createdAtEpochMs = nowMs,
        description = description,
        dueAtEpochMs = dueAt,
        priority = priority,
        updatedAtEpochMs = nowMs,
    )
}
