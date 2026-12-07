package com.cosmasbio.mark1.data.sync

import android.content.Context
import com.cosmasbio.mark1.data.auth.ServerCredential
import java.security.MessageDigest

/**
 * 서버에 불필요한 요청을 반복하지 않게 하는 장치.
 *
 * - **서버가 429(로그인 시도 과다 등)로 막으면** 그 시간 동안은 네트워크를 쓰지 않고 기다린다.
 *   앱을 여러 번 열거나 전송 작업이 연달아 예약돼도 로그인 시도가 쌓이지 않는다.
 * - **계정 정보가 서버에서 거부된(401) 경우** 같은 계정 정보로는 일정 시간 다시 시도하지 않는다.
 *   (비밀번호가 틀린 계정으로 계속 시도하면 서버가 잠그기 때문이다.) 계정 정보를 바꾸면 바로 다시 시도한다.
 *
 * 비밀번호는 저장하지 않고 아이디+비밀번호의 해시 지문만 비교한다.
 */
class SyncThrottle(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("mark1_sync_throttle", Context.MODE_PRIVATE)

    /** 429 로 막힌 상태에서 남은 시간(ms). 막히지 않았으면 0. */
    fun blockedRemainingMillis(now: Long = System.currentTimeMillis()): Long =
        (prefs.getLong(KEY_BLOCKED_UNTIL, 0L) - now).coerceAtLeast(0L)

    fun blockUntil(untilMillis: Long) {
        prefs.edit().putLong(KEY_BLOCKED_UNTIL, maxOf(prefs.getLong(KEY_BLOCKED_UNTIL, 0L), untilMillis)).apply()
    }

    /** 이 계정 정보가 최근 서버에서 거부됐는지. */
    fun isRejected(credential: ServerCredential, now: Long = System.currentTimeMillis()): Boolean =
        prefs.getString(rejectedKey(credential), null) != null &&
            now < prefs.getLong(rejectedUntilKey(credential), 0L)

    fun markRejected(credential: ServerCredential, now: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putString(rejectedKey(credential), "1")
            .putLong(rejectedUntilKey(credential), now + REJECTED_COOLDOWN_MS)
            .apply()
    }

    private fun fingerprint(c: ServerCredential): String =
        MessageDigest.getInstance("SHA-256").digest("${c.userId}\n${c.password}".toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    private fun rejectedKey(c: ServerCredential) = "rejected_${fingerprint(c)}"
    private fun rejectedUntilKey(c: ServerCredential) = "rejected_until_${fingerprint(c)}"

    companion object {
        private const val KEY_BLOCKED_UNTIL = "blocked_until"

        /** 거부된 계정 정보를 다시 시도하기 전까지의 대기 시간. */
        const val REJECTED_COOLDOWN_MS = 30 * 60 * 1000L

        /** 429 응답에 대기 시간 정보가 없을 때의 기본 대기 시간. */
        const val DEFAULT_BLOCK_MS = 15 * 60 * 1000L

        /**
         * 429 응답에서 기다릴 시간(ms)을 읽는다. `Retry-After` 헤더(초)를 우선하고,
         * 없으면 메시지의 "N minutes"(예: "Try again in 15 minutes")를, 그것도 없으면 기본값을 쓴다.
         */
        fun lockoutMillis(
            error: ServerHttpException,
            jitter: (Long) -> Long = { maximum -> kotlin.random.Random.nextLong(maximum + 1) },
        ): Long {
            val seconds = error.retryAfterSeconds?.takeIf { it > 0 }
            val minutes = Regex("(\\d+)\\s*minute", RegexOption.IGNORE_CASE).find(error.serverMessage.orEmpty())
                ?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }
            // Bound arithmetic only, never shorten a normal server-provided delay.
            val maximumBase = Long.MAX_VALUE / 4
            val base = when {
                seconds != null -> seconds.coerceAtMost(maximumBase / 1000L) * 1000L
                minutes != null -> minutes.coerceAtMost(maximumBase / 60_000L) * 60_000L
                else -> DEFAULT_BLOCK_MS
            }
            val spread = (base / 10).coerceIn(1_000L, 30_000L)
            return base + jitter(spread).coerceIn(0L, spread)
        }
    }
}
