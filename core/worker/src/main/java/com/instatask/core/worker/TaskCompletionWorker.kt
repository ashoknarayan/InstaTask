package com.instatask.core.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.instatask.core.database.InstaTaskDatabase
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.model.TaskStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class TaskCompletionWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val database: InstaTaskDatabase,
    private val dao: InstaTaskDao,
    private val planProgressionHandler: PlanProgressionHandler,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()

        database.withTransaction {
            val task = dao.getTaskById(taskId)
            if (task != null && task.status == TaskStatus.ACTIVE) {
                dao.markTaskCompleted(taskId)
                dao.deleteTaskReelsForTask(taskId)
                planProgressionHandler.advanceAfterCompletion(task)
            }
        }

        // Re-rank the deck after the next plan-step reel has been inserted.
        FeedOrdering.enqueueBatch(WorkManager.getInstance(applicationContext))
        return Result.success()
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
    }
}
