package com.cosmasbio.mark1.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncThrottleTest {
    private fun err(retryAfter: Long?, msg: String?) = ServerHttpException(429, msg, retryAfter)

    @Test fun Retry_After_헤더가_있으면_그_초를_쓴다() {
        assertEquals(30_000L, SyncThrottle.lockoutMillis(err(30, "Try again in 15 minutes.")))
    }

    @Test fun 헤더가_없으면_메시지의_분을_읽는다() {
        assertEquals(15 * 60_000L, SyncThrottle.lockoutMillis(err(null, "Too many sign-in attempts. Try again in 15 minutes.")))
        assertEquals(2 * 60_000L, SyncThrottle.lockoutMillis(err(null, "retry in 2 Minute")))
    }

    @Test fun 정보가_없으면_기본_15분을_쓴다() {
        assertEquals(SyncThrottle.DEFAULT_BLOCK_MS, SyncThrottle.lockoutMillis(err(null, null)))
        assertEquals(SyncThrottle.DEFAULT_BLOCK_MS, SyncThrottle.lockoutMillis(err(0, "blocked")))
    }
}
