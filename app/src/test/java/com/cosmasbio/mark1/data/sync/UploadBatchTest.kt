package com.cosmasbio.mark1.data.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UploadBatchTest {
    private val captures = listOf("first", "second").map { Fixtures.capture(it, "/unused.png") }

    @Test fun rate_limit_stops_before_next_capture_and_preserves_retry_delay() = runBlocking {
        val attempted = mutableListOf<String>()
        var delay: Long? = null
        val retry = uploadBatch(captures, upload = {
            attempted += it.captureId
            UploadOutcome.Failed(FailureKind.TRANSIENT, ServerHttpException(429, null, 120))
        }, onRateLimited = { delay = SyncThrottle.lockoutMillis(it) { 0L } })
        assertTrue(retry)
        assertEquals(listOf("first"), attempted)
        assertEquals(120_000L, delay)
    }

    @Test fun permission_failure_does_not_block_other_captures_or_request_automatic_retry() = runBlocking {
        val attempted = mutableListOf<String>()
        val retry = uploadBatch(captures, upload = {
            attempted += it.captureId
            if (it.captureId == "first") UploadOutcome.Failed(FailureKind.ACTION_REQUIRED,
                ServerHttpException(403, null, null)) else UploadOutcome.Completed
        }, onRateLimited = { fail("No rate limit expected") })
        assertFalse(retry)
        assertEquals(listOf("first", "second"), attempted)
    }
}
