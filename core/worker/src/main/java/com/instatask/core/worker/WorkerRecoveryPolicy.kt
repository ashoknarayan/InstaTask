package com.instatask.core.worker

import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Shared retry, backoff, and deterministic-idempotency policy for background workers.
 *
 * Deriving primary keys from source input IDs ensures retried or recovered worker runs
 * overwrite/upsert the same rows instead of creating duplicates.
 */
object WorkerRecoveryPolicy {
    const val MAX_BATCH_RETRY_ATTEMPTS = 3
    const val MAX_WEB_SEARCH_RETRY_ATTEMPTS = 3
    const val RETRY_BACKOFF_SECONDS = 30L

    fun shouldRetry(runAttemptCount: Int, maxAttempts: Int): Boolean =
        runAttemptCount < maxAttempts

    fun deterministicId(namespace: String, vararg parts: String): String {
        val builder = StringBuilder()
        appendLengthPrefixed(builder, namespace)
        for (part in parts) {
            appendLengthPrefixed(builder, part)
        }
        return UUID.nameUUIDFromBytes(builder.toString().toByteArray(StandardCharsets.UTF_8))
            .toString()
    }

    fun batchKey(chatIds: Collection<String>, commentIds: Collection<String>): String =
        deterministicId(
            "batch",
            chatIds.sorted().joinToString(","),
            commentIds.sorted().joinToString(","),
        )

    private fun appendLengthPrefixed(target: StringBuilder, value: String) {
        target.append(value.length).append(':').append(value).append('|')
    }
}
