package com.instatask.core.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.instatask.core.ai.LocalRagRetriever
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.InstaTaskDatabase
import com.instatask.core.model.MemorySource
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup

@HiltWorker
class ConstrainedWebSearchWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val database: InstaTaskDatabase,
    private val dao: InstaTaskDao,
    private val ragRetriever: LocalRagRetriever,
) : CoroutineWorker(appContext, params) {

    private val processor = WebSearchWorkProcessor(
        dao = dao,
        ragRetriever = ragRetriever,
        runInTransaction = { block -> database.withTransaction { block() } },
        fetchSnippets = ::fetchSnippets,
    )

    override suspend fun doWork(): Result = processor.execute(
        rawQuery = inputData.getString("query"),
        rawReelId = inputData.getString("reelId"),
        runAttemptCount = runAttemptCount,
    )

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
}

internal class WebSearchWorkProcessor(
    private val dao: InstaTaskDao,
    private val ragRetriever: LocalRagRetriever,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit,
    private val fetchSnippets: suspend (String) -> String,
) {
    suspend fun execute(
        rawQuery: String?,
        rawReelId: String?,
        runAttemptCount: Int,
    ): ListenableWorker.Result {
        val query = rawQuery?.trim()?.take(180)
        if (query.isNullOrBlank()) return ListenableWorker.Result.failure()
        val reelId = rawReelId?.takeIf { it.isNotBlank() }

        return try {
            // Skip duplicate network lookups and memory writes if this permission reel already succeeded.
            if (reelId != null && dao.getReel(reelId)?.permissionApproved == true) {
                return ListenableWorker.Result.success()
            }

            val snippets = fetchSnippets(query)
            if (snippets.isBlank()) {
                return retryOrFail(runAttemptCount)
            }

            val memoryChunk = ragRetriever.buildMemoryChunk(
                source = MemorySource.WEB_SNIPPET,
                text = snippets,
                chunkId = WorkerRecoveryPolicy.deterministicId(
                    "memory:web",
                    reelId ?: query.lowercase(),
                ),
            )

            runInTransaction {
                if (reelId != null && dao.getReel(reelId)?.permissionApproved == true) {
                    return@runInTransaction
                }
                memoryChunk?.let { dao.insertMemoryChunk(it) }
                reelId?.let {
                    dao.approvePermissionReel(
                        it,
                        "## Research Approved\n\nThis topic is queued for background synthesis.",
                    )
                }
            }
            ListenableWorker.Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            retryOrFail(runAttemptCount)
        } catch (_: Exception) {
            retryOrFail(runAttemptCount)
        }
    }

    private fun retryOrFail(runAttemptCount: Int): ListenableWorker.Result =
        if (WorkerRecoveryPolicy.shouldRetry(
                runAttemptCount = runAttemptCount,
                maxAttempts = WorkerRecoveryPolicy.MAX_WEB_SEARCH_RETRY_ATTEMPTS,
            )
        ) {
            ListenableWorker.Result.retry()
        } else {
            ListenableWorker.Result.failure()
        }
}
