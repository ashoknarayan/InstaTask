package com.instatask.core.database

object TaskMarkdownFormatter {
    fun withUpdatedTitle(markdown: String, title: String): String {
        val cleanTitle = title.trim().replace(Regex("\\s+"), " ")
        if (cleanTitle.isBlank()) return markdown

        val lines = markdown.lines().toMutableList()
        val headingIndex = lines.indexOfFirst { it.isNotBlank() }
        if (headingIndex == -1) return "## Focus Block: $cleanTitle"

        val heading = lines[headingIndex].trimStart()
        val replacement = when {
            heading.startsWith("## Focus Block:") -> "## Focus Block: $cleanTitle"
            heading.startsWith("## Task:") -> "## Task: $cleanTitle"
            heading.startsWith("##") -> "## $cleanTitle"
            else -> "## Focus Block: $cleanTitle"
        }
        lines[headingIndex] = replacement
        return lines.joinToString("\n")
    }
}
