package com.instatask.core.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerRecoveryPolicyTest {

    @Test
    fun shouldRetryRespectsMaxAttemptLimit() {
        assertTrue(WorkerRecoveryPolicy.shouldRetry(runAttemptCount = 0, maxAttempts = 3))
        assertTrue(WorkerRecoveryPolicy.shouldRetry(runAttemptCount = 1, maxAttempts = 3))
        assertTrue(WorkerRecoveryPolicy.shouldRetry(runAttemptCount = 2, maxAttempts = 3))
        assertFalse(WorkerRecoveryPolicy.shouldRetry(runAttemptCount = 3, maxAttempts = 3))
        assertFalse(WorkerRecoveryPolicy.shouldRetry(runAttemptCount = 5, maxAttempts = 3))
    }

    @Test
    fun deterministicIdIsStableAndNamespaceScoped() {
        val id1 = WorkerRecoveryPolicy.deterministicId("memory:comment", "comment-123")
        val id2 = WorkerRecoveryPolicy.deterministicId("memory:comment", "comment-123")
        val otherNamespace = WorkerRecoveryPolicy.deterministicId("memory:win", "comment-123")
        val otherPart = WorkerRecoveryPolicy.deterministicId("memory:comment", "comment-124")

        assertEquals(id1, id2)
        assertNotEquals(id1, otherNamespace)
        assertNotEquals(id1, otherPart)
    }

    @Test
    fun deterministicIdPreventsBoundaryCollisions() {
        val first = WorkerRecoveryPolicy.deterministicId("task", "a", "bc")
        val second = WorkerRecoveryPolicy.deterministicId("task", "ab", "c")

        assertNotEquals(first, second)
    }

    @Test
    fun batchKeyIsOrderIndependentAndSeparatesChatsFromComments() {
        val keyA = WorkerRecoveryPolicy.batchKey(
            chatIds = listOf("m2", "m1"),
            commentIds = listOf("c2", "c1"),
        )
        val keyB = WorkerRecoveryPolicy.batchKey(
            chatIds = listOf("m1", "m2"),
            commentIds = listOf("c1", "c2"),
        )
        val swapped = WorkerRecoveryPolicy.batchKey(
            chatIds = listOf("c1", "c2"),
            commentIds = listOf("m1", "m2"),
        )

        assertEquals(keyA, keyB)
        assertNotEquals(keyA, swapped)
    }

    @Test
    fun uniqueWorkNameMatchesTalkViewModelContract() {
        assertEquals("instatask-inter-session", FeedOrdering.UNIQUE_BATCH_WORK_NAME)
        assertEquals("instatask-web-search-", FeedOrdering.UNIQUE_WEB_SEARCH_WORK_PREFIX)
    }
}
