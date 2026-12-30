package com.instatask.core.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.instatask.core.ai.LocalRagRetriever
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.InstaTaskDatabase
import com.instatask.core.model.MemorySource
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@HiltWorker
class ConstrainedWebSearchWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val database: InstaTaskDatabase,
    private val dao: InstaTaskDao,
    private val ragRetriever: LocalRagRetriever,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val query = inputData.getString("query")?.trim()?.take(180)
        if (query.isNullOrBlank()) return Result.failure()
        val reelId = inputData.getString("reelId")?.takeIf { it.isNotBlank() }

        return try {
            // Skip duplicate network lookups and memory writes if this permission reel already succeeded.
            if (reelId != null && dao.getReel(reelId)?.permissionApproved == true) {
                return Result.success()
            }

            val snippets = fetchSnippets(query)
            if (snippets.isBlank()) {
                return retryOrFail()
            }

            val memoryChunk = ragRetriever.buildMemoryChunk(
                source = MemorySource.WEB_SNIPPET,
                text = snippets,
                chunkId = WorkerRecoveryPolicy.deterministicId(
                    "memory:web",
                    reelId ?: query.lowercase(),
                ),
            )

            database.withTransaction {
                if (reelId != null && dao.getReel(reelId)?.permissionApproved == true) {
                    return@withTransaction
                }
                memoryChunk?.let { dao.insertMemoryChunk(it) }
                reelId?.let {
                    dao.approvePermissionReel(
                        it,
                        "## Research Approved\n\nThis topic is queued for background synthesis.",
                    )
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            retryOrFail()
        } catch (_: Exception) {
            retryOrFail()
        }
    }

    private suspend fun fetchSnippets(query: String): String = withContext(Dispatchers.IO) {
        val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
        val encoded = URLEncoder.encode(query, Charsets.UTF_8.name())
        val request = Request.Builder()
            .url("https://html.duckduckgo.com/html/?q=$encoded")
            .header("User-Agent", "Mozilla/5.0 (Android; Mobile) InstaTask/1.0")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Web search failed with HTTP ${response.code}")
            }
            val html = response.body?.string().orEmpty()
            Jsoup.parse(html)
                .select(".result__snippet")
                .take(4)
                .joinToString(" ") { it.text() }
                .take(1500)
        }
    }

    private fun retryOrFail(): Result =
        if (WorkerRecoveryPolicy.shouldRetry(
                runAttemptCount = runAttemptCount,
                maxAttempts = WorkerRecoveryPolicy.MAX_WEB_SEARCH_RETRY_ATTEMPTS,
            )
        ) {
            Result.retry()
        } else {
            Result.failure()
        }
}
