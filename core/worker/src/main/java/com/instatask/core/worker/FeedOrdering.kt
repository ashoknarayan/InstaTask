package com.instatask.core.worker

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object FeedOrdering {
    const val UNIQUE_BATCH_WORK_NAME = "instatask-inter-session"
    const val UNIQUE_WEB_SEARCH_WORK_PREFIX = "instatask-web-search-"

    /**
     * Enqueues batch processing for newly saved input or an explicit user retry.
     * Uses [ExistingWorkPolicy.APPEND_OR_REPLACE] so new input inserted while a batch is
     * running is processed in a follow-up run, while failed/cancelled work is replaced.
     */
    fun enqueueBatch(workManager: WorkManager) {
        workManager.enqueueUniqueWork(
            UNIQUE_BATCH_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            buildBatchRequest(),
        )
    }

    /**
     * Enqueues recovery work on app startup without duplicating already-pending or running work.
     * Uses [ExistingWorkPolicy.KEEP] so scheduled retries continue undisturbed while missing,
     * cancelled, or previously failed work is scheduled again.
     */
    fun enqueueRecovery(workManager: WorkManager) {
        workManager.enqueueUniqueWork(
            UNIQUE_BATCH_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            buildBatchRequest(),
        )
    }

    /**
     * Enqueues a permissioned web search with network constraints, exponential backoff,
     * and per-reel uniqueness so duplicate taps or restarts cannot run duplicate lookups.
     */
    fun enqueueWebSearch(workManager: WorkManager, query: String, reelId: String) {
        val data = Data.Builder()
            .putString("query", query)
            .putString("reelId", reelId)
            .build()
        val request = OneTimeWorkRequestBuilder<ConstrainedWebSearchWorker>()
            .setInputData(data)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkerRecoveryPolicy.RETRY_BACKOFF_SECONDS,
                TimeUnit.SECONDS,
            )
            .build()
        workManager.enqueueUniqueWork(
            "$UNIQUE_WEB_SEARCH_WORK_PREFIX$reelId",
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    private fun buildBatchRequest(): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<InterSessionBatchWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkerRecoveryPolicy.RETRY_BACKOFF_SECONDS,
                TimeUnit.SECONDS,
            )
            .build()
}
