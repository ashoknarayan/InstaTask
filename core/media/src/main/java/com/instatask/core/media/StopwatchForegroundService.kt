package com.instatask.core.media

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.model.StopwatchRunState
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@AndroidEntryPoint
class StopwatchForegroundService : Service() {
    companion object {
        const val ACTION_START = "com.instatask.action.STOPWATCH_START"
        const val ACTION_PAUSE = "com.instatask.action.STOPWATCH_PAUSE"
        const val ACTION_RESUME = "com.instatask.action.STOPWATCH_RESUME"
        const val ACTION_STOP = "com.instatask.action.STOPWATCH_STOP"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_TASK_TITLE = "task_title"
        const val EXTRA_ELAPSED_MS = "elapsed_ms"
        const val EXTRA_COMPLETED_TASK_ID = "completed_task_id"
        private const val NOTIFICATION_ID = 1001
    }

    @Inject lateinit var stopwatchState: StopwatchState
    @Inject lateinit var dao: InstaTaskDao
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeTaskTitle: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val now = SystemClock.elapsedRealtime()
        val action = intent?.action
        if (action == null) {
            return handleRecoveryRestart(startId)
        }
        when (action) {
            ACTION_START -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID)
                val title = intent.getStringExtra(EXTRA_TASK_TITLE).orEmpty()
                activeTaskTitle = title
                stopwatchState.start(taskId, title, now)
                safeStartForeground(notification(title, paused = false))
            }
            ACTION_PAUSE -> {
                if (stopwatchState.state.value.runState == StopwatchRunState.IDLE) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                stopwatchState.pause(now)
                activeTaskTitle = stopwatchState.state.value.taskTitle.ifBlank { activeTaskTitle }
                safeUpdateNotification(paused = true)
            }
            ACTION_RESUME -> {
                if (stopwatchState.state.value.runState == StopwatchRunState.IDLE) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                stopwatchState.resume(now)
                activeTaskTitle = stopwatchState.state.value.taskTitle.ifBlank { activeTaskTitle }
                safeUpdateNotification(paused = false)
            }
            ACTION_STOP -> {
                val completed = stopwatchState.stop(now)
                if (completed != null) {
                    val taskId = completed.taskId
                    val sessionId = completed.sessionId
                    if (taskId != null && sessionId != null && stopwatchState.markSessionRecorded(sessionId)) {
                        scope.launch(NonCancellable) {
                            dao.addFocusedTime(taskId, completed.accumulatedMs)
                        }
                        stopwatchState.emitCompletedSession(
                            taskId = taskId,
                            elapsedMs = completed.accumulatedMs,
                            sessionId = sessionId,
                        )
                    }
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun handleRecoveryRestart(startId: Int): Int {
        val current = stopwatchState.state.value
        if (current.runState == StopwatchRunState.IDLE) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        activeTaskTitle = current.taskTitle
        safeStartForeground(
            notification(
                title = activeTaskTitle,
                paused = current.runState == StopwatchRunState.PAUSED,
            ),
        )
        return START_STICKY
    }

    private fun safeStartForeground(notification: Notification) {
        try {
            startForeground(NOTIFICATION_ID, notification)
        } catch (error: RuntimeException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                error is ForegroundServiceStartNotAllowedException
            ) {
                stopSelf()
            } else if (error !is SecurityException) {
                throw error
            }
        }
    }

    private fun safeUpdateNotification(paused: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification(activeTaskTitle, paused))
    }

    private fun notification(title: String, paused: Boolean): Notification {
        val channelId = "instatask_focus"
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Focus Stopwatch", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val toggleAction = if (paused) ACTION_RESUME else ACTION_PAUSE
        val toggleLabel = if (paused) "Resume" else "Pause"
        val toggleIcon = if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause

        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Focusing: $title")
            .setContentText(if (paused) "Focus stopwatch is paused" else "InstaTask stopwatch is running")
            .setOngoing(true)
            .addAction(
                toggleIcon,
                toggleLabel,
                servicePendingIntent(toggleAction, if (paused) 1003 else 1002),
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                servicePendingIntent(ACTION_STOP, 1004),
            )
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, StopwatchForegroundService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
