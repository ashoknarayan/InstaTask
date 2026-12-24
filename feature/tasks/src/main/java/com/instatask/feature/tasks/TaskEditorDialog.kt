package com.instatask.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.instatask.core.database.PlanEntity
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.StepStatus
import com.instatask.core.model.TaskPriority
import com.instatask.core.model.TaskStatus
import com.instatask.core.model.TimeBucket
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditorDialog(
    initialTask: TaskEntity?,
    onDismiss: () -> Unit,
    onSave: (TaskFormDraft) -> Unit,
) {
    var title by remember(initialTask) { mutableStateOf(initialTask?.title.orEmpty()) }
    var description by remember(initialTask) { mutableStateOf(initialTask?.description.orEmpty()) }
    var dueAtEpochMs by remember(initialTask) { mutableStateOf(initialTask?.dueAtEpochMs) }
    var estimatedMinutesText by remember(initialTask) {
        mutableStateOf(initialTask?.estimatedMinutes?.toString().orEmpty())
    }
    var priority by remember(initialTask) {
        mutableStateOf(initialTask?.priority ?: TaskPriority.MEDIUM)
    }
    var preferredTimeOfDay by remember(initialTask) {
        mutableStateOf(initialTask?.preferredTimeOfDay ?: TimeBucket.ANY)
    }
    var isUrgent by remember(initialTask) {
        mutableStateOf(initialTask?.isUrgentTimeCrunch ?: false)
    }
    var isRecurringDaily by remember(initialTask) {
        mutableStateOf(initialTask?.isRecurringDaily ?: false)
    }
    var showDatePicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialTask == null) "Create Task" else "Edit Task",
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Notes / description") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Priority", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TaskPriority.entries.forEach { entry ->
                        FilterChip(
                            selected = priority == entry,
                            onClick = { priority = entry },
                            label = { Text(entry.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }

                Text("Due date", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = dueAtEpochMs?.let { TaskGrouping.formatDueDateLabel(it) } ?: "No due date",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val today = LocalDate.now()
                    FilterChip(
                        selected = false,
                        onClick = { dueAtEpochMs = TaskGrouping.endOfDayEpochMs(today) },
                        label = { Text("Today") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { dueAtEpochMs = TaskGrouping.endOfDayEpochMs(today.plusDays(1)) },
                        label = { Text("Tomorrow") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { dueAtEpochMs = TaskGrouping.endOfDayEpochMs(today.plusWeeks(1)) },
                        label = { Text("Next week") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { showDatePicker = true },
                        label = { Text("Pick date") },
                    )
                    if (dueAtEpochMs != null) {
                        FilterChip(
                            selected = false,
                            onClick = { dueAtEpochMs = null },
                            label = { Text("Clear") },
                        )
                    }
                }

                OutlinedTextField(
                    value = estimatedMinutesText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() } && input.length <= 4) {
                            estimatedMinutesText = input
                        }
                    },
                    label = { Text("Estimated duration (minutes)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60, 90).forEach { mins ->
                        FilterChip(
                            selected = estimatedMinutesText == mins.toString(),
                            onClick = { estimatedMinutesText = mins.toString() },
                            label = { Text(TaskGrouping.formatDurationMinutes(mins)) },
                        )
                    }
                }

                Text("Preferred time", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TimeBucket.entries.forEach { bucket ->
                        FilterChip(
                            selected = preferredTimeOfDay == bucket,
                            onClick = { preferredTimeOfDay = bucket },
                            label = { Text(bucket.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Urgent / time crunch")
                    Switch(checked = isUrgent, onCheckedChange = { isUrgent = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Recurring daily")
                    Switch(checked = isRecurringDaily, onCheckedChange = { isRecurringDaily = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        TaskFormDraft(
                            title = title,
                            description = description,
                            dueAtEpochMs = dueAtEpochMs,
                            estimatedMinutes = estimatedMinutesText.toIntOrNull()?.takeIf { it > 0 },
                            priority = priority,
                            preferredTimeOfDay = preferredTimeOfDay,
                            isUrgentTimeCrunch = isUrgent,
                            isRecurringDaily = isRecurringDaily,
                        ),
                    )
                },
                enabled = title.trim().isNotEmpty(),
            ) {
                Text(if (initialTask == null) "Create" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = dueAtEpochMs ?: System.currentTimeMillis(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            dueAtEpochMs = TaskGrouping.utcDatePickerMillisToLocalEndOfDay(millis)
                        }
                        showDatePicker = false
                    },
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RescheduleDialog(
    task: TaskEntity,
    onDismiss: () -> Unit,
    onReschedule: (Long?, TimeBucket) -> Unit,
) {
    var selectedDue by remember(task) { mutableStateOf(task.dueAtEpochMs) }
    var selectedBucket by remember(task) { mutableStateOf(task.preferredTimeOfDay) }
    var showDatePicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reschedule Task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(task.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    "Due: ${selectedDue?.let { TaskGrouping.formatDueDateLabel(it) } ?: "No due date"}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val today = LocalDate.now()
                    FilterChip(
                        selected = false,
                        onClick = { selectedDue = TaskGrouping.endOfDayEpochMs(today) },
                        label = { Text("Today") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { selectedDue = TaskGrouping.endOfDayEpochMs(today.plusDays(1)) },
                        label = { Text("Tomorrow") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { selectedDue = TaskGrouping.endOfDayEpochMs(today.plusWeeks(1)) },
                        label = { Text("Next week") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { showDatePicker = true },
                        label = { Text("Pick date") },
                    )
                    if (selectedDue != null) {
                        FilterChip(
                            selected = false,
                            onClick = { selectedDue = null },
                            label = { Text("Clear date") },
                        )
                    }
                }
                Text("Time of day", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeBucket.entries.forEach { bucket ->
                        FilterChip(
                            selected = selectedBucket == bucket,
                            onClick = { selectedBucket = bucket },
                            label = { Text(bucket.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onReschedule(selectedDue, selectedBucket) }) {
                Text("Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDue ?: System.currentTimeMillis(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            selectedDue = TaskGrouping.utcDatePickerMillisToLocalEndOfDay(millis)
                        }
                        showDatePicker = false
                    },
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailSheet(
    task: TaskEntity,
    parentPlan: PlanEntity?,
    onDismiss: () -> Unit,
    onToggleComplete: () -> Unit,
    onEdit: () -> Unit,
    onReschedule: () -> Unit,
    onStartFocus: () -> Unit,
    onOpenPlan: (PlanEntity) -> Unit,
    onOpenFeed: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            if (!task.description.isNullOrBlank()) {
                Text(
                    text = task.description!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()
            DetailRow("Status", task.status.name.lowercase().replaceFirstChar { it.uppercase() })
            DetailRow("Priority", task.priority.name.lowercase().replaceFirstChar { it.uppercase() })
            DetailRow(
                "Due Date",
                task.dueAtEpochMs?.let { TaskGrouping.formatDueDateLabel(it) } ?: "Not scheduled",
            )
            DetailRow(
                "Preferred Time",
                task.preferredTimeOfDay.name.lowercase().replaceFirstChar { it.uppercase() },
            )
            task.estimatedMinutes?.let {
                DetailRow("Estimated Duration", TaskGrouping.formatDurationMinutes(it))
            }
            DetailRow("Focused So Far", TaskGrouping.formatFocusedMs(task.totalFocusedMs))
            if (task.isRecurringDaily) {
                DetailRow("Schedule", "Recurring daily")
            }
            if (parentPlan != null) {
                OutlinedButton(
                    onClick = { onOpenPlan(parentPlan) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Parent Plan: ${parentPlan.goalTitle}")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (task.status == TaskStatus.ACTIVE) {
                    Button(
                        onClick = onStartFocus,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Start Focus")
                    }
                }
                OutlinedButton(
                    onClick = onToggleComplete,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (task.status == TaskStatus.ACTIVE) "Complete" else "Reopen")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Edit")
                }
                OutlinedButton(
                    onClick = onReschedule,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Reschedule")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = onOpenFeed) {
                    Text("View in Feed")
                }
                TextButton(
                    onClick = onRequestDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete Task")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanDetailSheet(
    plan: PlanEntity,
    onDismiss: () -> Unit,
    onOpenFeed: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = plan.goalTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Status: ${plan.status.name.lowercase().replaceFirstChar { it.uppercase() }}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            HorizontalDivider()
            val sortedSteps = plan.steps.sortedBy { it.index }
            sortedSteps.forEach { step ->
                val icon = when (step.status) {
                    StepStatus.COMPLETED -> Icons.Default.CheckCircle
                    StepStatus.CURRENT -> Icons.Default.PlayArrow
                    StepStatus.PENDING -> Icons.Default.RadioButtonUnchecked
                }
                val tint = when (step.status) {
                    StepStatus.COMPLETED -> Color(0xFF4ADE80)
                    StepStatus.CURRENT -> Color(0xFFCBAAFF)
                    StepStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(icon, contentDescription = step.status.name, tint = tint)
                    Text(
                        text = "${step.index + 1}. ${step.title}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onOpenFeed,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Open Plan in Feed")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun DeleteTaskConfirmationDialog(
    task: TaskEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete Task?") },
        text = { Text("Remove \"${task.title}\" permanently? Linked task reels will also be removed.") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}
