package com.instatask.feature.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.instatask.core.database.TaskEntity
import com.instatask.core.model.TimeBucket

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskEditSheet(
    task: TaskEntity,
    onDismiss: () -> Unit,
    onSave: (title: String, timeBucket: TimeBucket, urgent: Boolean) -> Unit,
) {
    var title by remember(task.taskId) { mutableStateOf(task.title) }
    var timeBucket by remember(task.taskId) { mutableStateOf(task.preferredTimeOfDay) }
    var urgent by remember(task.taskId) { mutableStateOf(task.isUrgentTimeCrunch) }
    var timeMenuExpanded by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text("Edit task", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Task title") },
                singleLine = true,
            )
            Spacer(Modifier.height(16.dp))

            Text("Preferred time", style = MaterialTheme.typography.labelLarge)
            androidx.compose.foundation.layout.Box {
                OutlinedButton(onClick = { timeMenuExpanded = true }) {
                    Text(timeBucket.label())
                }
                DropdownMenu(
                    expanded = timeMenuExpanded,
                    onDismissRequest = { timeMenuExpanded = false },
                ) {
                    TimeBucket.values().forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label()) },
                            onClick = {
                                timeBucket = option
                                timeMenuExpanded = false
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Urgent", style = MaterialTheme.typography.bodyLarge)
                    Text("Prioritize this task in the feed", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = urgent, onCheckedChange = { urgent = it })
            }
            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = { onSave(title, timeBucket, urgent) },
                    enabled = title.isNotBlank(),
                ) { Text("Save") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun TimeBucket.label(): String = when (this) {
    TimeBucket.MORNING -> "Morning"
    TimeBucket.AFTERNOON -> "Afternoon"
    TimeBucket.EVENING -> "Evening"
    TimeBucket.NIGHT -> "Night"
    TimeBucket.ANY -> "Any time"
}
