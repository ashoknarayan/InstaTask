package com.instatask.feature.tasks

import com.instatask.core.database.TaskEntity
import com.instatask.core.model.TaskPriority
import com.instatask.core.model.TaskStatus
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class GroupedTasks(
    val overdue: List<TaskEntity> = emptyList(),
    val active: List<TaskEntity> = emptyList(),
    val upcoming: List<TaskEntity> = emptyList(),
    val completed: List<TaskEntity> = emptyList(),
) {
    val totalCount: Int
        get() = overdue.size + active.size + upcoming.size + completed.size
}

object TaskGrouping {
    private val DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

    /**
     * Groups [tasks] into Overdue, Active (due today or unscheduled), Upcoming, and Completed.
     * Filtering by [query] matches task title or description case-insensitively.
     */
    fun group(
        tasks: List<TaskEntity>,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        query: String = "",
    ): GroupedTasks {
        val trimmedQuery = query.trim().lowercase()
        val filtered = if (trimmedQuery.isEmpty()) {
            tasks
        } else {
            tasks.filter { task ->
                task.title.lowercase().contains(trimmedQuery) ||
                    (task.description?.lowercase()?.contains(trimmedQuery) == true)
            }
        }

        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val endOfTodayMs = endOfDayEpochMs(today, zoneId)

        val overdue = mutableListOf<TaskEntity>()
        val active = mutableListOf<TaskEntity>()
        val upcoming = mutableListOf<TaskEntity>()
        val completed = mutableListOf<TaskEntity>()

        for (task in filtered) {
            if (task.status == TaskStatus.COMPLETED) {
                completed.add(task)
                continue
            }
            val due = task.dueAtEpochMs
            when {
                due != null && due < nowEpochMs -> overdue.add(task)
                due != null && due > endOfTodayMs -> upcoming.add(task)
                else -> active.add(task)
            }
        }

        return GroupedTasks(
            overdue = overdue.sortedWith(
                compareBy<TaskEntity> { it.dueAtEpochMs ?: Long.MAX_VALUE }
                    .thenByDescending { priorityWeight(it.priority) }
                    .thenByDescending { it.isUrgentTimeCrunch },
            ),
            active = active.sortedWith(
                compareByDescending<TaskEntity> { it.isUrgentTimeCrunch }
                    .thenByDescending { priorityWeight(it.priority) }
                    .thenBy { it.dueAtEpochMs ?: Long.MAX_VALUE }
                    .thenByDescending { it.createdAtEpochMs },
            ),
            upcoming = upcoming.sortedWith(
                compareBy<TaskEntity> { it.dueAtEpochMs ?: Long.MAX_VALUE }
                    .thenByDescending { priorityWeight(it.priority) },
            ),
            completed = completed.sortedByDescending { it.updatedAtEpochMs },
        )
    }

    fun endOfDayEpochMs(date: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): Long =
        date.atTime(LocalTime.MAX).atZone(zoneId).toInstant().toEpochMilli()

    fun utcDatePickerMillisToLocalEndOfDay(
        utcDateMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val selectedDate = Instant.ofEpochMilli(utcDateMillis)
            .atZone(ZoneId.of("UTC"))
            .toLocalDate()
        return endOfDayEpochMs(selectedDate, zoneId)
    }

    fun formatDueDateLabel(
        dueAtEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val dueDate = Instant.ofEpochMilli(dueAtEpochMs).atZone(zoneId).toLocalDate()
        return when (dueDate) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            today.minusDays(1) -> "Yesterday"
            else -> DATE_FORMATTER.format(dueDate)
        }
    }

    fun formatDurationMinutes(minutes: Int): String {
        val safeMinutes = minutes.coerceAtLeast(0)
        val hours = safeMinutes / 60
        val mins = safeMinutes % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m"
            hours > 0 -> "${hours}h"
            else -> "${mins}m"
        }
    }

    fun formatFocusedMs(focusedMs: Long): String {
        val totalMinutes = (focusedMs / 60_000L).toInt()
        if (totalMinutes <= 0) {
            val seconds = (focusedMs / 1_000L).toInt()
            return if (seconds > 0) "${seconds}s" else "0m"
        }
        return formatDurationMinutes(totalMinutes)
    }

    private fun priorityWeight(priority: TaskPriority): Int = when (priority) {
        TaskPriority.HIGH -> 3
        TaskPriority.MEDIUM -> 2
        TaskPriority.LOW -> 1
    }
}
