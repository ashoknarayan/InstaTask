package com.instatask

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.media.StopwatchState
import com.instatask.core.model.TaskStatus
import com.instatask.core.worker.FeedOrdering
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class InstaTaskApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var stopwatchState: StopwatchState
    @Inject lateinit var dao: InstaTaskDao

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        FeedOrdering.enqueueRecovery(WorkManager.getInstance(this))
        appScope.launch {
            try {
                stopwatchState.reconcileActiveTask { taskId ->
                    dao.getTaskById(taskId)?.status == TaskStatus.ACTIVE
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep restored session state if startup DB lookup fails transiently.
            }
        }
    }
}
