package com.instatask.core.database

import androidx.room.withTransaction
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TaskRepository @Inject constructor(
    private val database: InstaTaskDatabase,
    private val dao: InstaTaskDao,
) {
    suspend fun updateTask(task: TaskEntity) {
        database.withTransaction {
            dao.updateTask(task)
            dao.getTaskReel(task.taskId)?.let { reel ->
                dao.updateTaskReelMarkdown(
                    reel.reelId,
                    TaskMarkdownFormatter.withUpdatedTitle(reel.markdownContent, task.title),
                )
            }
        }
    }
}
