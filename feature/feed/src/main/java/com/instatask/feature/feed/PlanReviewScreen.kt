
package com.instatask.feature.feed

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import com.instatask.core.worker.PlanActionResult
import com.instatask.core.worker.StepEdit

@Composable
fun PlanReviewScreen(
    planId: String,
    viewModel: PlanReviewViewModel,
    onApprove: () -> Unit,
    onDiscard: () -> Unit
) {
    var goalTitle by remember(planId) { mutableStateOf("") }
    val steps = remember(planId) { mutableStateListOf<StepEdit>() }

    var isLoading by remember(planId) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<String?>(null) }

    val result by viewModel.lastResult.collectAsState()

    LaunchedEffect(planId) {
        viewModel.observePlan(planId).collect { plan ->
            if (plan != null) {
                goalTitle = plan.goalTitle
                steps.clear()
                steps.addAll(
                    plan.steps.sortedBy { it.index }.map {
                        StepEdit(index = it.index, title = it.title)
                    }
                )
            }
            isLoading = false
        }
    }

    LaunchedEffect(result) {
        if (result != null) {
            isSaving = false

            when (result) {
                PlanActionResult.SUCCESS -> {
                    if (pendingAction == "approve") {
                        onApprove()
                    } else if (pendingAction == "discard") {
                        onDiscard()
                    }
                }

                PlanActionResult.ALREADY_APPROVED ->
                    error = "This plan has already been approved."

                PlanActionResult.NOT_FOUND ->
                    error = "Plan not found."

                PlanActionResult.NOT_ALLOWED ->
                    error = "This action is not allowed for this plan."

                PlanActionResult.INVALID ->
                    error = "Please check the goal title and steps."

                null -> {}
            }

            pendingAction = null
            viewModel.consumeResult()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
    ) {
        Text(
            text = "Review Your Plan",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Awaiting your approval",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge
        )

        Text(
            text = "Review and edit your plan before approving it.",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(20.dp))

        if (isLoading) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            OutlinedTextField(
                value = goalTitle,
                onValueChange = { goalTitle = it },
                label = { Text("Goal title") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isSaving
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Your Steps",
                style = MaterialTheme.typography.titleLarge
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.weight(1f)
            ) {
                itemsIndexed(steps) { index, step ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = step.title,
                            onValueChange = {
                                steps[index] = step.copy(title = it)
                            },
                            label = { Text("Step ${index + 1}") },
                            modifier = Modifier.weight(1f),
                            enabled = !isSaving
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            TextButton(
                                onClick = {
                                    val item = steps.removeAt(index)
                                    steps.add(index - 1, item)
                                },
                                enabled = !isSaving && index > 0
                            ) {
                                Text("↑")
                            }

                            TextButton(
                                onClick = {
                                    val item = steps.removeAt(index)
                                    steps.add(index + 1, item)
                                },
                                enabled = !isSaving && index < steps.lastIndex
                            ) {
                                Text("↓")
                            }
                        }

                        OutlinedButton(
                            onClick = { steps.removeAt(index) },
                            enabled = !isSaving,
                            contentPadding = PaddingValues(
                                horizontal = 8.dp,
                                vertical = 8.dp
                            )
                        ) {
                            Text("Remove")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            TextButton(
                onClick = {
                    steps.add(StepEdit(index = null, title = ""))
                },
                enabled = !isSaving
            ) {
                Text("+ Add Step")
            }

            Spacer(modifier = Modifier.height(12.dp))

            error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        error = null
                        isSaving = true
                        pendingAction = "discard"
                        viewModel.consumeResult()
                        viewModel.discard(planId)
                    },
                    enabled = !isSaving,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Discard")
                }

                Button(
                    onClick = {
                        error = null
                        isSaving = true
                        pendingAction = "approve"
                        viewModel.consumeResult()
                        viewModel.saveAndApprove(
                            planId = planId,
                            goalTitle = goalTitle,
                            steps = steps.toList()
                        )
                    },
                    enabled = !isSaving &&
                        goalTitle.isNotBlank() &&
                        steps.isNotEmpty() &&
                        steps.all { it.title.isNotBlank() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (isSaving) "Approving..." else "Approve"
                    )
                }
            }
        }
    }
}
