package com.instatask.core.ai

import com.instatask.core.model.TimeBucket

object AssistantReplyFormatter {
    fun format(delta: ExtractedDelta, activeTasks: List<Pair<String, String>>): String {
        val lines = mutableListOf<String>()

        // New tasks
        for (task in delta.newTasks) {
            val details = mutableListOf<String>()
            if (task.timeBucket != TimeBucket.ANY) details.add("for the ${task.timeBucket.name.lowercase().replace('_', ' ')}")
            if (task.isUrgentTimeCrunch) details.add("urgent")
            if (task.isRecurringDaily) details.add("repeats daily")

            var line = "Added task: ${task.title}"
            if (details.isNotEmpty()) line += " (${details.joinToString(", ")})"
            lines.add(line)

            if (task.timeBucket == TimeBucket.ANY && !task.isUrgentTimeCrunch) {
                lines.add("When would you like to do ${task.title}?")
            }
        }

        // New goals
        for (goal in delta.newGoals) {
            val line = "Added goal: ${goal.goalTitle}"
            val count = goal.orderedSteps.size

            if (count > 0) {
                lines.add("$line (steps: $count)")
            } else {
                lines.add(line)
                lines.add("What is the first step toward ${goal.goalTitle}?")
            }
        }

        // Completed tasks
        val titles = activeTasks.toMap()   // taskId -> title
        for (id in delta.completedTaskIds.distinct()) {
            val title = titles[id] ?: continue   // skip an unknown ID
            lines.add("Task completed: $title")
        }

        // Motivations
        for (motivation in delta.coreMotivations) {
            lines.add("Noted what drives you: $motivation")
        }

        // Web lookups, without duplicates
        val queries = (
                listOfNotNull(delta.needsWebLookupQuery) +
                        delta.newGoals.mapNotNull { it.suggestedSearchQuery }
                )
            .map {it.trim()}
            .filter {it.isNotBlank()}        //drops the empty string
            .distinct()

        for (query in queries) {
            lines.add("Noted to look up: $query")
        }

        // Covers an empty delta and unknown IDs
        if (lines.isEmpty()) return "Please tell what to track."
        return lines.joinToString("\n")
    }
}