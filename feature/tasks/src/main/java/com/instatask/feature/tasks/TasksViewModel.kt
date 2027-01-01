package com.instatask.feature.tasks

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.PlanEntity
import com.instatask.core.database.PlanMarkdownFormatter
import com.instatask.core.database.ReelEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.media.StopwatchForegroundService
import com.instatask.core.model.MoodCategory
import com.instatask.core.model.ReelType
import com.instatask.core.model.TaskPriority
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket
import com.instatask.core.worker.FeedOrdering
import com.instatask.core.worker.PlanProgression
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class TaskFormDraft(
    val title: String,
    val description: String = "",
    val dueAtEpochMs: Long? = null,
    val estimatedMinutes: Int? = null,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val preferredTimeOfDay: TimeBucket = TimeBucket.ANY,
    val isUrgentTimeCrunch: Boolean = false,
    val isRecurringDaily: Boolean = false,
)

data class TasksUiState(
    val grouped: GroupedTasks = GroupedTasks(),
    val plansById: Map<String, PlanEntity> = emptyMap(),
    val searchQuery: String = "",
    val isLoading: Boolean = true,
) {
    val hasAnyTasks: Boolean
        get() = grouped.totalCount > 0
}

@HiltViewModel
class TasksViewModel(
    app: Application,
    private val dao: InstaTaskDao,
    private val enqueueWork: () -> Unit,
    private val nowProvider: () -> Long,
    private val startFocusService: (TaskEntity) -> Unit,
) : AndroidViewModel(app) {

    @Inject
    constructor(
        app: Application,
        dao: InstaTaskDao,
    ) : this(
        app = app,
        dao = dao,
        enqueueWork = {
            FeedOrdering.enqueueBatch(WorkManager.getInstance(app))
        },
        nowProvider = { System.currentTimeMillis() },
        startFocusService = { task ->
            val intent = Intent(app, StopwatchForegroundService::class.java).apply {
                action = StopwatchForegroundService.ACTION_START
                putExtra(StopwatchForegroundService.EXTRA_TASK_ID, task.taskId)
                putExtra(StopwatchForegroundService.EXTRA_TASK_TITLE, task.title)
            }
            app.startForegroundService(intent)
        },
    )

    private val searchQueryFlow = MutableStateFlow("")

    val uiState: StateFlow<TasksUiState> = combine(
        dao.observeAllTasks(),
        dao.observeAllPlans(),
        searchQueryFlow,
    ) { tasks, plans, query ->
        TasksUiState(
            grouped = TaskGrouping.group(
                tasks = tasks,
                nowEpochMs = nowProvider(),
                query = query,
            ),
            plansById = plans.associateBy { it.planId },
            searchQuery = query,
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TasksUiState(),
    )

    fun onSearchQueryChange(query: String) {
        searchQueryFlow.value = query
    }

    fun createTask(draft: TaskFormDraft) {
        val cleanTitle = draft.title.trim()
        if (cleanTitle.isBlank()) return

        viewModelScope.launch {
            val now = nowProvider()
            val taskId = UUID.randomUUID().toString()
            val task = TaskEntity(
                taskId = taskId,
                parentPlanId = null,
                stepIndex = null,
                title = cleanTitle,
                preferredTimeOfDay = draft.preferredTimeOfDay,
                isUrgentTimeCrunch = draft.isUrgentTimeCrunch || draft.priority == TaskPriority.HIGH,
                isRecurringDaily = draft.isRecurringDaily,
                totalFocusedMs = 0L,
                status = TaskStatus.ACTIVE,
                createdAtEpochMs = now,
                description = draft.description.trim().takeIf { it.isNotEmpty() },
                dueAtEpochMs = draft.dueAtEpochMs,
                estimatedMinutes = draft.estimatedMinutes?.takeIf { it > 0 },
                priority = draft.priority,
                updatedAtEpochMs = now,
            )
            dao.upsertTask(task)
            dao.upsertReels(listOf(buildTaskReel(task, now)))
            enqueueWork()
        }
    }

    fun updateTask(existing: TaskEntity, draft: TaskFormDraft) {
        val cleanTitle = draft.title.trim()
        if (cleanTitle.isBlank()) return

        viewModelScope.launch {
            val now = nowProvider()
            val updated = existing.copy(
                title = cleanTitle,
                description = draft.description.trim().takeIf { it.isNotEmpty() },
                dueAtEpochMs = draft.dueAtEpochMs,
                estimatedMinutes = draft.estimatedMinutes?.takeIf { it > 0 },
                priority = draft.priority,
                preferredTimeOfDay = draft.preferredTimeOfDay,
                isUrgentTimeCrunch = draft.isUrgentTimeCrunch,
                isRecurringDaily = draft.isRecurringDaily,
                updatedAtEpochMs = now,
            )
            dao.upsertTask(updated)
            val existingReel = dao.getTaskReel(existing.taskId)
            if (existingReel != null) {
                dao.updateReels(
                    listOf(
                        existingReel.copy(
                            markdownContent = renderTaskReelMarkdown(updated),
                            moodCategory = if (updated.isUrgentTimeCrunch) {
                                MoodCategory.MOTIVATIONAL
                            } else {
                                MoodCategory.ENERGETIC
                            },
                            backgroundThemeId = if (updated.isUrgentTimeCrunch) {
                                "motivation_amber"
                            } else {
                                "energy_blue"
                            },
                        ),
                    ),
                )
            }
            enqueueWork()
        }
    }

    fun rescheduleTask(
        task: TaskEntity,
        newDueAtEpochMs: Long?,
        newTimeBucket: TimeBucket,
    ) {
        viewModelScope.launch {
            val now = nowProvider()
            val updated = task.copy(
                dueAtEpochMs = newDueAtEpochMs,
                preferredTimeOfDay = newTimeBucket,
                updatedAtEpochMs = now,
            )
            dao.upsertTask(updated)
            enqueueWork()
        }
    }

    fun toggleComplete(task: TaskEntity) {
        if (task.status == TaskStatus.ACTIVE) {
            completeTask(task)
        } else {
            reopenTask(task)
        }
    }

    fun completeTask(task: TaskEntity) {
        if (task.status == TaskStatus.COMPLETED) return
        viewModelScope.launch {
            val now = nowProvider()
            dao.updateTaskStatus(task.taskId, TaskStatus.COMPLETED, now)
            dao.deleteTaskReelsForTask(task.taskId)
            task.parentPlanId?.let { planId ->
                advanceParentPlan(planId, task.stepIndex ?: 0, now)
            }
            enqueueWork()
        }
    }

    fun reopenTask(task: TaskEntity) {
        if (task.status == TaskStatus.ACTIVE) return
        viewModelScope.launch {
            val now = nowProvider()
            dao.updateTaskStatus(task.taskId, TaskStatus.ACTIVE, now)
            if (dao.getTaskReel(task.taskId) == null) {
                dao.upsertReels(listOf(buildTaskReel(task.copy(status = TaskStatus.ACTIVE), now)))
            }
            enqueueWork()
        }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch {
            dao.deleteTaskReelsForTask(task.taskId)
            dao.deleteTaskById(task.taskId)
            enqueueWork()
        }
    }

    fun startFocusSession(task: TaskEntity) {
        startFocusService(task)
    }

    private suspend fun advanceParentPlan(planId: String, completedStepIndex: Int, now: Long) {
        val plan = dao.getPlanById(planId) ?: return
        val result = PlanProgression.calculateAdvancement(
            status = plan.status,
            steps = plan.steps,
            completedStepIndex = completedStepIndex,
        ) ?: return

        val updatedPlan = plan.copy(
            steps = result.updatedSteps,
            currentStepIndex = result.newCurrentStepIndex,
            status = result.newStatus,
            updatedAtEpochMs = now,
        )
        dao.updatePlan(updatedPlan)
        dao.updatePlanReelMarkdown(
            plan.planReelId,
            PlanMarkdownFormatter.renderPlanReel(plan.goalTitle, result.updatedSteps),
        )

        val nextStep = result.nextStep
        if (nextStep != null && dao.getActiveTaskForPlanStep(planId, nextStep.index) == null) {
            val nextTaskId = UUID.randomUUID().toString()
            val nextTask = TaskEntity(
                taskId = nextTaskId,
                parentPlanId = plan.planId,
                stepIndex = nextStep.index,
                title = nextStep.title,
                preferredTimeOfDay = TimeBucket.ANY,
                isUrgentTimeCrunch = false,
                isRecurringDaily = false,
                status = TaskStatus.ACTIVE,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            )
            dao.upsertTask(nextTask)
            dao.upsertReels(listOf(buildTaskReel(nextTask, now)))
        }
    }

    private fun buildTaskReel(task: TaskEntity, now: Long): ReelEntity =
        ReelEntity(
            reelId = UUID.randomUUID().toString(),
            reelType = ReelType.TASK,
            linkedTaskId = task.taskId,
            linkedPlanId = task.parentPlanId,
            markdownContent = renderTaskReelMarkdown(task),
            moodCategory = if (task.isUrgentTimeCrunch) MoodCategory.MOTIVATIONAL else MoodCategory.ENERGETIC,
            audioTrackId = null,
            backgroundThemeId = if (task.isUrgentTimeCrunch) "motivation_amber" else "energy_blue",
            createdAtEpochMs = now,
        )

    private fun renderTaskReelMarkdown(task: TaskEntity): String = buildString {
        append("## Focus Block: ${task.title}")
        task.description?.let { append("\n\n$it") }
        append("\n- **Action:** Tap the stopwatch on the right rail.")
        task.estimatedMinutes?.let { append("\n- **Estimate:** ${TaskGrouping.formatDurationMinutes(it)}") }
    }
}
