package com.instatask.feature.tasks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.instatask.core.database.PlanEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.TaskPriority
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket

private val TasksBg = Color(0xFF10131A)
private val TasksCardBg = Color(0xFF1A2236)
private val TasksAccent = Color(0xFFCBAAFF)
private val OverdueTint = Color(0xFFF87171)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    onBack: () -> Unit,
    onOpenFeed: (taskId: String?, planId: String?) -> Unit,
    onOpenPlanReview: (String) -> Unit = {},
    viewModel: TasksViewModel = hiltViewModel(),
){
    val uiState by viewModel.uiState.collectAsState()

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskEntity?>(null) }
    var reschedulingTask by remember { mutableStateOf<TaskEntity?>(null) }
    var detailTask by remember { mutableStateOf<TaskEntity?>(null) }
    var detailPlan by remember { mutableStateOf<PlanEntity?>(null) }
    var deletingTask by remember { mutableStateOf<TaskEntity?>(null) }

    Scaffold(
        containerColor = TasksBg,
        topBar = {
            TopAppBar(
                title = { Text("Tasks", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = TasksBg),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = TasksAccent,
                contentColor = Color(0xFF141118),
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create task")
            }
        },
    ) { padding ->
        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            !uiState.hasAnyTasks && uiState.searchQuery.isBlank() -> {
                OverallEmptyTasksState(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    onCreateTask = { showCreateDialog = true },
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "search_bar") {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = viewModel::onSearchQueryChange,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Search tasks...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                            trailingIcon = {
                                if (uiState.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                        )
                    }

                    // Overdue section
                    item(key = "header_overdue") {
                        SectionHeader(
                            title = "Overdue",
                            count = uiState.grouped.overdue.size,
                            accentColor = OverdueTint,
                        )
                    }
                    if (uiState.grouped.overdue.isEmpty()) {
                        item(key = "empty_overdue") {
                            SectionEmptyState("Nothing overdue — you're caught up.")
                        }
                    } else {
                        items(uiState.grouped.overdue, key = { "overdue_${it.taskId}" }) { task ->
                            TaskItemCard(
                                task = task,
                                parentPlan = task.parentPlanId?.let(uiState.plansById::get),
                                isOverdue = true,
                                onCardClick = { detailTask = task },
                                onToggleComplete = { viewModel.toggleComplete(task) },
                                onStartFocus = {
                                    viewModel.startFocusSession(task)
                                    onOpenFeed(task.taskId, null)
                                },
                                onEdit = { editingTask = task },
                                onReschedule = { reschedulingTask = task },
                                onDelete = { deletingTask = task },
                                onOpenPlan = { plan -> detailPlan = plan },
                                onOpenPlanReview = onOpenPlanReview,
                            )
                        }
                    }

                    // Active section
                    item(key = "header_active") {
                        SectionHeader(
                            title = "Active",
                            count = uiState.grouped.active.size,
                            accentColor = TasksAccent,
                        )
                    }
                    if (uiState.grouped.active.isEmpty()) {
                        item(key = "empty_active") {
                            SectionEmptyState("No active tasks right now. Tap + to add one.")
                        }
                    } else {
                        items(uiState.grouped.active, key = { "active_${it.taskId}" }) { task ->
                            TaskItemCard(
                                task = task,
                                parentPlan = task.parentPlanId?.let(uiState.plansById::get),
                                isOverdue = false,
                                onCardClick = { detailTask = task },
                                onToggleComplete = { viewModel.toggleComplete(task) },
                                onStartFocus = {
                                    viewModel.startFocusSession(task)
                                    onOpenFeed(task.taskId, null)
                                },
                                onEdit = { editingTask = task },
                                onReschedule = { reschedulingTask = task },
                                onDelete = { deletingTask = task },
                                onOpenPlan = { plan -> detailPlan = plan },
                                onOpenPlanReview = onOpenPlanReview,
                            )
                        }
                    }

                    // Upcoming section
                    item(key = "header_upcoming") {
                        SectionHeader(
                            title = "Upcoming",
                            count = uiState.grouped.upcoming.size,
                            accentColor = Color(0xFF60A5FA),
                        )
                    }
                    if (uiState.grouped.upcoming.isEmpty()) {
                        item(key = "empty_upcoming") {
                            SectionEmptyState("No upcoming scheduled tasks.")
                        }
                    } else {
                        items(uiState.grouped.upcoming, key = { "upcoming_${it.taskId}" }) { task ->
                            TaskItemCard(
                                task = task,
                                parentPlan = task.parentPlanId?.let(uiState.plansById::get),
                                isOverdue = false,
                                onCardClick = { detailTask = task },
                                onToggleComplete = { viewModel.toggleComplete(task) },
                                onStartFocus = {
                                    viewModel.startFocusSession(task)
                                    onOpenFeed(task.taskId, null)
                                },
                                onEdit = { editingTask = task },
                                onReschedule = { reschedulingTask = task },
                                onDelete = { deletingTask = task },
                                onOpenPlan = { plan -> detailPlan = plan },
                                onOpenPlanReview = onOpenPlanReview,
                            )
                        }
                    }

                    // Completed section
                    item(key = "header_completed") {
                        SectionHeader(
                            title = "Completed",
                            count = uiState.grouped.completed.size,
                            accentColor = Color(0xFF4ADE80),
                        )
                    }
                    if (uiState.grouped.completed.isEmpty()) {
                        item(key = "empty_completed") {
                            SectionEmptyState("Completed tasks will appear here.")
                        }
                    } else {
                        items(uiState.grouped.completed, key = { "completed_${it.taskId}" }) { task ->
                            TaskItemCard(
                                task = task,
                                parentPlan = task.parentPlanId?.let(uiState.plansById::get),
                                isOverdue = false,
                                onCardClick = { detailTask = task },
                                onToggleComplete = { viewModel.toggleComplete(task) },
                                onStartFocus = {
                                    viewModel.startFocusSession(task)
                                    onOpenFeed(task.taskId, null)
                                },
                                onEdit = { editingTask = task },
                                onReschedule = { reschedulingTask = task },
                                onDelete = { deletingTask = task },
                                onOpenPlan = { plan -> detailPlan = plan },
                                onOpenPlanReview = onOpenPlanReview,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        TaskEditorDialog(
            initialTask = null,
            onDismiss = { showCreateDialog = false },
            onSave = { draft ->
                viewModel.createTask(draft)
                showCreateDialog = false
            },
        )
    }

    editingTask?.let { task ->
        TaskEditorDialog(
            initialTask = task,
            onDismiss = { editingTask = null },
            onSave = { draft ->
                viewModel.updateTask(task, draft)
                editingTask = null
            },
        )
    }

    reschedulingTask?.let { task ->
        RescheduleDialog(
            task = task,
            onDismiss = { reschedulingTask = null },
            onReschedule = { dueAt, bucket ->
                viewModel.rescheduleTask(task, dueAt, bucket)
                reschedulingTask = null
            },
        )
    }

    detailTask?.let { task ->
        val latestTask = (uiState.grouped.overdue + uiState.grouped.active +
            uiState.grouped.upcoming + uiState.grouped.completed)
            .find { it.taskId == task.taskId } ?: task
        TaskDetailSheet(
            task = latestTask,
            parentPlan = latestTask.parentPlanId?.let(uiState.plansById::get),
            onDismiss = { detailTask = null },
            onToggleComplete = {
                viewModel.toggleComplete(latestTask)
                detailTask = null
            },
            onEdit = {
                detailTask = null
                editingTask = latestTask
            },
            onReschedule = {
                detailTask = null
                reschedulingTask = latestTask
            },
            onStartFocus = {
                detailTask = null
                viewModel.startFocusSession(latestTask)
                onOpenFeed(latestTask.taskId, null)
            },
            onOpenPlan = { plan ->
                detailTask = null
                detailPlan = plan
            },
            onOpenFeed = {
                detailTask = null
                onOpenFeed(latestTask.taskId, latestTask.parentPlanId)
            },
            onRequestDelete = {
                detailTask = null
                deletingTask = latestTask
            },
        )
    }

    detailPlan?.let { plan ->
        PlanDetailSheet(
            plan = plan,
            onDismiss = { detailPlan = null },
            onOpenFeed = {
                detailPlan = null
                onOpenFeed(null, plan.planId)
            },
        )
    }

    deletingTask?.let { task ->
        DeleteTaskConfirmationDialog(
            task = task,
            onDismiss = { deletingTask = null },
            onConfirm = {
                viewModel.deleteTask(task)
                deletingTask = null
            },
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    accentColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = accentColor,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFF9CA3AF),
        )
    }
}

@Composable
private fun SectionEmptyState(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF151B29),
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF9CA3AF),
        )
    }
}

@Composable
private fun OverallEmptyTasksState(
    modifier: Modifier = Modifier,
    onCreateTask: () -> Unit,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "No tasks yet",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = "Create a task manually or share a brain dump in Talk With Me.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF9CA3AF),
            )
            Spacer(Modifier.height(4.dp))
            Button(onClick = onCreateTask) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Create Task")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskItemCard(
    task: TaskEntity,
    parentPlan: PlanEntity?,
    isOverdue: Boolean,
    onCardClick: () -> Unit,
    onToggleComplete: () -> Unit,
    onStartFocus: () -> Unit,
    onEdit: () -> Unit,
    onReschedule: () -> Unit,
    onDelete: () -> Unit,
    onOpenPlan: (PlanEntity) -> Unit,
    onOpenPlanReview: (String) -> Unit,
) {
    val isCompleted = task.status == TaskStatus.COMPLETED
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick),
        shape = RoundedCornerShape(18.dp),
        color = TasksCardBg,
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onToggleComplete,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (isCompleted) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.RadioButtonUnchecked
                        },
                        contentDescription = if (isCompleted) "Reopen task" else "Complete task",
                        tint = if (isCompleted) Color(0xFF4ADE80) else TasksAccent,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isCompleted) Color(0xFF9CA3AF) else Color.White,
                        textDecoration = if (isCompleted) TextDecoration.LineThrough else null,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!task.description.isNullOrBlank()) {
                        Text(
                            text = task.description!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD1D5DB),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PriorityChip(priority = task.priority, isUrgent = task.isUrgentTimeCrunch)
                task.dueAtEpochMs?.let { due ->
                    InfoPill(
                        text = TaskGrouping.formatDueDateLabel(due),
                        color = if (isOverdue) OverdueTint else Color(0xFF93C5FD),
                    )
                }
                task.estimatedMinutes?.let { mins ->
                    InfoPill(
                        text = "Est ${TaskGrouping.formatDurationMinutes(mins)}",
                        color = Color(0xFFD1D5DB),
                    )
                }
                if (task.totalFocusedMs > 0) {
                    InfoPill(
                        text = "Focused ${TaskGrouping.formatFocusedMs(task.totalFocusedMs)}",
                        color = Color(0xFF4ADE80),
                    )
                }
                if (task.preferredTimeOfDay != TimeBucket.ANY) {
                    InfoPill(
                        text = task.preferredTimeOfDay.name.lowercase().replaceFirstChar { it.uppercase() },
                        color = TasksAccent,
                    )
                }
                if (task.isRecurringDaily) {
                    InfoPill(text = "Daily", color = Color(0xFFFBBF24))
                }
                if (parentPlan != null) {
                    AssistChip(
                        onClick = { onOpenPlan(parentPlan) },
                        label = {
                            Text(
                                text = "Plan: ${parentPlan.goalTitle}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            labelColor = TasksAccent,
                        ),
                    )
                }
                if (parentPlan?.status?.name == "PROPOSED") {
                    AssistChip(
                        onClick = {
                            onOpenPlanReview(parentPlan.planId)
                        },
                        label = {
                            Text("Review plan")
                        },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!isCompleted) {
                    IconButton(onClick = onStartFocus) {
                        Icon(
                            Icons.Default.Timer,
                            contentDescription = "Start focus",
                            tint = Color(0xFF4ADE80),
                        )
                    }
                    IconButton(onClick = onReschedule) {
                        Icon(
                            Icons.Default.Schedule,
                            contentDescription = "Reschedule",
                            tint = Color(0xFF93C5FD),
                        )
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Edit task",
                        tint = Color(0xFFD1D5DB),
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = "Delete task",
                        tint = OverdueTint,
                    )
                }
            }
        }
    }
}

@Composable
private fun PriorityChip(priority: TaskPriority, isUrgent: Boolean) {
    val (label, color) = when {
        isUrgent -> "Urgent" to OverdueTint
        priority == TaskPriority.HIGH -> "High" to Color(0xFFFB923C)
        priority == TaskPriority.MEDIUM -> "Medium" to Color(0xFFFBBF24)
        else -> "Low" to Color(0xFF9CA3AF)
    }
    InfoPill(text = label, color = color)
}

@Composable
private fun InfoPill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Medium,
        )
    }
}
