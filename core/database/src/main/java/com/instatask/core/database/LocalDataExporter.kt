package com.instatask.core.database

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class InstaTaskExportPayload(
    val exportFormatVersion: Int = 1,
    val databaseSchemaVersion: Int = 2,
    val exportedAtEpochMs: Long,
    val exportedAtIso: String,
    val tasks: List<ExportedTask>,
    val plans: List<ExportedPlan>,
    val reels: List<ExportedReel>,
    val comments: List<ExportedComment>,
    val chatMessages: List<ExportedChatMessage>,
    val memoryChunks: List<ExportedMemorySummary>,
)

@Serializable
data class ExportedTask(
    val taskId: String,
    val parentPlanId: String?,
    val stepIndex: Int?,
    val title: String,
    val description: String?,
    val preferredTimeOfDay: String,
    val isUrgentTimeCrunch: Boolean,
    val isRecurringDaily: Boolean,
    val priority: String,
    val estimatedMinutes: Int?,
    val dueAtEpochMs: Long?,
    val totalFocusedMs: Long,
    val status: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Serializable
data class ExportedPlan(
    val planId: String,
    val goalTitle: String,
    val planReelId: String,
    val currentStepIndex: Int,
    val status: String,
    val steps: List<ExportedPlanStep>,
    val updatedAtEpochMs: Long,
)

@Serializable
data class ExportedPlanStep(
    val index: Int,
    val title: String,
    val status: String,
)

@Serializable
data class ExportedReel(
    val reelId: String,
    val reelType: String,
    val linkedTaskId: String?,
    val linkedPlanId: String?,
    val markdownContent: String,
    val moodCategory: String,
    val isLiked: Boolean,
    val isStarred: Boolean,
    val starredAtEpochMs: Long?,
    val permissionQuery: String?,
    val permissionApproved: Boolean,
    val inActiveSessionDeck: Boolean,
    val createdAtEpochMs: Long,
)

@Serializable
data class ExportedComment(
    val commentId: String,
    val reelId: String,
    val linkedTaskId: String?,
    val text: String,
    val stopwatchSessionMs: Long?,
    val isProcessedByWorker: Boolean,
    val createdAtEpochMs: Long,
)

@Serializable
data class ExportedChatMessage(
    val messageId: String,
    val isFromUser: Boolean,
    val text: String,
    val isProcessedByWorker: Boolean,
    val createdAtEpochMs: Long,
)

@Serializable
data class ExportedMemorySummary(
    val chunkId: String,
    val sourceType: String,
    val contentText: String,
    val embeddingDimensions: Int,
    val createdAtEpochMs: Long,
)

data class LocalExportResult(
    val file: File,
    val byteCount: Long,
    val taskCount: Int,
    val planCount: Int,
    val reelCount: Int,
    val commentCount: Int,
    val chatMessageCount: Int,
    val memoryChunkCount: Int,
    val exportedAtEpochMs: Long,
)

/**
 * Exports user productivity records (tasks, plans, reels, reflections, chat history, and memory
 * summaries) as a human-inspectable JSON document written atomically to local storage.
 */
@Singleton
class LocalDataExporter internal constructor(
    private val dao: InstaTaskDao,
    private val exportDirectoryProvider: () -> File,
    private val nowEpochMsProvider: () -> Long,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        dao: InstaTaskDao,
    ) : this(
        dao = dao,
        exportDirectoryProvider = { File(context.filesDir, "exports") },
        nowEpochMsProvider = { System.currentTimeMillis() },
    )

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun buildExportPayload(): InstaTaskExportPayload {
        val now = nowEpochMsProvider()
        val tasks = dao.getAllTasks().map { task ->
            ExportedTask(
                taskId = task.taskId,
                parentPlanId = task.parentPlanId,
                stepIndex = task.stepIndex,
                title = task.title,
                description = task.description,
                preferredTimeOfDay = task.preferredTimeOfDay.name,
                isUrgentTimeCrunch = task.isUrgentTimeCrunch,
                isRecurringDaily = task.isRecurringDaily,
                priority = task.priority.name,
                estimatedMinutes = task.estimatedMinutes,
                dueAtEpochMs = task.dueAtEpochMs,
                totalFocusedMs = task.totalFocusedMs,
                status = task.status.name,
                createdAtEpochMs = task.createdAtEpochMs,
                updatedAtEpochMs = task.updatedAtEpochMs,
            )
        }
        val plans = dao.getAllPlans().map { plan ->
            ExportedPlan(
                planId = plan.planId,
                goalTitle = plan.goalTitle,
                planReelId = plan.planReelId,
                currentStepIndex = plan.currentStepIndex,
                status = plan.status.name,
                steps = plan.steps.map { step ->
                    ExportedPlanStep(
                        index = step.index,
                        title = step.title,
                        status = step.status.name,
                    )
                },
                updatedAtEpochMs = plan.updatedAtEpochMs,
            )
        }
        val reels = dao.getAllReels().map { reel ->
            ExportedReel(
                reelId = reel.reelId,
                reelType = reel.reelType.name,
                linkedTaskId = reel.linkedTaskId,
                linkedPlanId = reel.linkedPlanId,
                markdownContent = reel.markdownContent,
                moodCategory = reel.moodCategory.name,
                isLiked = reel.isLiked,
                isStarred = reel.isStarred,
                starredAtEpochMs = reel.starredAtEpochMs,
                permissionQuery = reel.permissionQuery,
                permissionApproved = reel.permissionApproved,
                inActiveSessionDeck = reel.inActiveSessionDeck,
                createdAtEpochMs = reel.createdAtEpochMs,
            )
        }
        val comments = dao.getAllComments().map { comment ->
            ExportedComment(
                commentId = comment.commentId,
                reelId = comment.reelId,
                linkedTaskId = comment.linkedTaskId,
                text = comment.text,
                stopwatchSessionMs = comment.stopwatchSessionMs,
                isProcessedByWorker = comment.isProcessedByWorker,
                createdAtEpochMs = comment.createdAtEpochMs,
            )
        }
        val chatMessages = dao.getAllChatMessages().map { message ->
            ExportedChatMessage(
                messageId = message.messageId,
                isFromUser = message.isFromUser,
                text = message.text,
                isProcessedByWorker = message.isProcessedByWorker,
                createdAtEpochMs = message.createdAtEpochMs,
            )
        }
        val memoryChunks = dao.getAllMemoryChunks().map { chunk ->
            ExportedMemorySummary(
                chunkId = chunk.chunkId,
                sourceType = chunk.sourceType.name,
                contentText = chunk.contentText,
                embeddingDimensions = chunk.embedding.size,
                createdAtEpochMs = chunk.createdAtEpochMs,
            )
        }

        return InstaTaskExportPayload(
            exportedAtEpochMs = now,
            exportedAtIso = Instant.ofEpochMilli(now).toString(),
            tasks = tasks,
            plans = plans,
            reels = reels,
            comments = comments,
            chatMessages = chatMessages,
            memoryChunks = memoryChunks,
        )
    }

    suspend fun exportToJson(): String = json.encodeToString(buildExportPayload())

    suspend fun exportToFile(targetFile: File? = null): LocalExportResult = withContext(Dispatchers.IO) {
        val payload = buildExportPayload()
        val encoded = json.encodeToString(payload)
        val destination = targetFile ?: File(
            exportDirectoryProvider(),
            "instatask-export-${payload.exportedAtEpochMs}.json",
        )
        destination.parentFile?.mkdirs()
        val tempFile = File(destination.parentFile, "${destination.name}.tmp")
        try {
            tempFile.writeText(encoded, Charsets.UTF_8)
            if (destination.exists() && !destination.delete()) {
                throw IOException("Failed to replace existing export file: ${destination.absolutePath}")
            }
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(destination, overwrite = true)
                tempFile.delete()
            }
        } catch (failure: Throwable) {
            tempFile.delete()
            throw failure
        }

        LocalExportResult(
            file = destination,
            byteCount = destination.length(),
            taskCount = payload.tasks.size,
            planCount = payload.plans.size,
            reelCount = payload.reels.size,
            commentCount = payload.comments.size,
            chatMessageCount = payload.chatMessages.size,
            memoryChunkCount = payload.memoryChunks.size,
            exportedAtEpochMs = payload.exportedAtEpochMs,
        )
    }
}
