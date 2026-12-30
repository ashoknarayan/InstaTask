package com.instatask.feature.tasks

import android.app.Application
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.PlanEntity
import com.instatask.core.database.ReelEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.PlanStatus
import com.instatask.core.model.PlanStep
import com.instatask.core.model.ReelType
import com.instatask.core.model.StepStatus
import com.instatask.core.model.TaskPriority
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class TasksViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val tasksFlow = MutableStateFlow<List<TaskEntity>>(emptyList())
    private val plansFlow = MutableStateFlow<List<PlanEntity>>(emptyList())
    private val reelsStore = mutableListOf<ReelEntity>()
    private val planMarkdownUpdates = mutableMapOf<String, String>()
    private var enqueueCount = 0
    private val startedFocusTasks = mutableListOf<TaskEntity>()
    private var fakeNow = 1_700_000_000_000L

    private lateinit var fakeDao: InstaTaskDao
    private val fakeApp = Application()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        tasksFlow.value = emptyList()
        plansFlow.value = emptyList()
        reelsStore.clear()
        planMarkdownUpdates.clear()
        enqueueCount = 0
        startedFocusTasks.clear()

        fakeDao = Proxy.newProxyInstance(
            InstaTaskDao::class.java.classLoader,
            arrayOf(InstaTaskDao::class.java),
        ) { _, method, args ->
            when (method.name) {
                "observeAllTasks" -> tasksFlow as Flow<List<TaskEntity>>
                "observeAllPlans" -> plansFlow as Flow<List<PlanEntity>>
                "upsertTask" -> {
                    val task = args!![0] as TaskEntity
                    tasksFlow.value = tasksFlow.value.filterNot { it.taskId == task.taskId } + task
                    Unit
                }
                "upsertReels" -> {
                    @Suppress("UNCHECKED_CAST")
                    val incoming = args!![0] as List<ReelEntity>
                    val ids = incoming.map { it.reelId }.toSet()
                    reelsStore.removeAll { it.reelId in ids }
                    reelsStore.addAll(incoming)
                    Unit
                }
                "updateReels" -> {
                    @Suppress("UNCHECKED_CAST")
                    val incoming = args!![0] as List<ReelEntity>
                    val ids = incoming.map { it.reelId }.toSet()
                    reelsStore.removeAll { it.reelId in ids }
                    reelsStore.addAll(incoming)
                    Unit
                }
                "getTaskReel" -> {
                    val taskId = args!![0] as String
                    reelsStore.firstOrNull { it.linkedTaskId == taskId && it.reelType == ReelType.TASK }
                }
                "deleteTaskReelsForTask" -> {
                    val taskId = args!![0] as String
                    reelsStore.removeAll { it.linkedTaskId == taskId && it.reelType == ReelType.TASK }
                    Unit
                }
                "deleteTaskById" -> {
                    val taskId = args!![0] as String
                    tasksFlow.value = tasksFlow.value.filterNot { it.taskId == taskId }
                    Unit
                }
                "updateTaskStatus" -> {
                    val taskId = args!![0] as String
                    val status = args[1] as TaskStatus
                    val updatedAt = args[2] as Long
                    tasksFlow.value = tasksFlow.value.map {
                        if (it.taskId == taskId) it.copy(status = status, updatedAtEpochMs = updatedAt) else it
                    }
                    Unit
                }
                "getPlanById" -> {
                    val planId = args!![0] as String
                    plansFlow.value.firstOrNull { it.planId == planId }
                }
                "updatePlan" -> {
                    val plan = args!![0] as PlanEntity
                    plansFlow.value = plansFlow.value.filterNot { it.planId == plan.planId } + plan
                    Unit
                }
                "updatePlanReelMarkdown" -> {
                    val reelId = args!![0] as String
                    val markdown = args[1] as String
                    planMarkdownUpdates[reelId] = markdown
                    Unit
                }
                "getActiveTaskForPlanStep" -> {
                    val planId = args!![0] as String
                    val stepIndex = args[1] as Int
                    tasksFlow.value.firstOrNull {
                        it.parentPlanId == planId && it.stepIndex == stepIndex && it.status == TaskStatus.ACTIVE
                    }
                }
                else -> throw UnsupportedOperationException("Unexpected DAO call: ${method.name}")
            }
        } as InstaTaskDao
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = TasksViewModel(
        app = fakeApp,
        dao = fakeDao,
        enqueueWork = { enqueueCount++ },
        nowProvider = { fakeNow },
        startFocusService = { startedFocusTasks.add(it) },
    )

    @Test
    fun `createTask inserts task and linked task reel and skips blank title`() = runTest {
        val vm = createViewModel()

        vm.createTask(TaskFormDraft(title = "   "))
        advanceUntilIdle()
        assertEquals(0, tasksFlow.value.size)

        vm.createTask(
            TaskFormDraft(
                title = "Revise DSP Chapter 3",
                description = "Focus on Z-transform",
                estimatedMinutes = 45,
                priority = TaskPriority.HIGH,
                preferredTimeOfDay = TimeBucket.EVENING,
            ),
        )
        advanceUntilIdle()

        assertEquals(1, tasksFlow.value.size)
        val created = tasksFlow.value.first()
        assertEquals("Revise DSP Chapter 3", created.title)
        assertEquals(45, created.estimatedMinutes)
        assertEquals(TaskPriority.HIGH, created.priority)
        assertEquals(1, reelsStore.size)
        assertEquals(created.taskId, reelsStore.first().linkedTaskId)
        assertEquals(1, enqueueCount)
    }

    @Test
    fun `completeTask advances parent plan and creates next step task`() = runTest {
        val plan = PlanEntity(
            planId = "plan-1",
            goalTitle = "Ace DSP Exam",
            planReelId = "plan-reel-1",
            steps = listOf(
                PlanStep(0, "Review slides", StepStatus.CURRENT),
                PlanStep(1, "Solve past paper", StepStatus.PENDING),
            ),
            currentStepIndex = 0,
            status = PlanStatus.ACTIVE,
            updatedAtEpochMs = fakeNow,
        )
        val step0Task = TaskEntity(
            taskId = "task-0",
            parentPlanId = "plan-1",
            stepIndex = 0,
            title = "Review slides",
            preferredTimeOfDay = TimeBucket.ANY,
            isUrgentTimeCrunch = false,
            isRecurringDaily = false,
            status = TaskStatus.ACTIVE,
            createdAtEpochMs = fakeNow,
        )
        plansFlow.value = listOf(plan)
        tasksFlow.value = listOf(step0Task)

        val vm = createViewModel()
        vm.completeTask(step0Task)
        advanceUntilIdle()

        val completed = tasksFlow.value.first { it.taskId == "task-0" }
        assertEquals(TaskStatus.COMPLETED, completed.status)

        val nextTask = tasksFlow.value.first { it.taskId != "task-0" }
        assertEquals("Solve past paper", nextTask.title)
        assertEquals(1, nextTask.stepIndex)
        assertEquals(TaskStatus.ACTIVE, nextTask.status)

        val updatedPlan = plansFlow.value.first()
        assertEquals(1, updatedPlan.currentStepIndex)
        assertEquals(StepStatus.COMPLETED, updatedPlan.steps[0].status)
        assertEquals(StepStatus.CURRENT, updatedPlan.steps[1].status)
        assertTrue(planMarkdownUpdates.containsKey("plan-reel-1"))
    }

    @Test
    fun `reopenTask and deleteTask update tasks and reels cleanly`() = runTest {
        val task = TaskEntity(
            taskId = "t-1",
            parentPlanId = null,
            stepIndex = null,
            title = "Finish lab report",
            preferredTimeOfDay = TimeBucket.MORNING,
            isUrgentTimeCrunch = false,
            isRecurringDaily = false,
            status = TaskStatus.COMPLETED,
            createdAtEpochMs = fakeNow,
        )
        tasksFlow.value = listOf(task)

        val vm = createViewModel()
        vm.reopenTask(task)
        advanceUntilIdle()

        assertEquals(TaskStatus.ACTIVE, tasksFlow.value.first().status)
        assertEquals(1, reelsStore.size)

        vm.deleteTask(tasksFlow.value.first())
        advanceUntilIdle()

        assertTrue(tasksFlow.value.isEmpty())
        assertTrue(reelsStore.isEmpty())
    }

    @Test
    fun `rescheduleTask and startFocusSession work as expected`() = runTest {
        val task = TaskEntity(
            taskId = "t-2",
            parentPlanId = null,
            stepIndex = null,
            title = "Practice coding",
            preferredTimeOfDay = TimeBucket.ANY,
            isUrgentTimeCrunch = false,
            isRecurringDaily = false,
            status = TaskStatus.ACTIVE,
            createdAtEpochMs = fakeNow,
        )
        tasksFlow.value = listOf(task)

        val vm = createViewModel()
        vm.rescheduleTask(task, newDueAtEpochMs = fakeNow + 86_400_000L, newTimeBucket = TimeBucket.NIGHT)
        advanceUntilIdle()

        val updated = tasksFlow.value.first()
        assertEquals(fakeNow + 86_400_000L, updated.dueAtEpochMs)
        assertEquals(TimeBucket.NIGHT, updated.preferredTimeOfDay)

        vm.startFocusSession(updated)
        assertEquals(listOf(updated), startedFocusTasks)
    }
}
