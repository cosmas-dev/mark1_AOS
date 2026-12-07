package com.cosmasbio.mark1.data.sync

import com.cosmasbio.mark1.data.local.CaptureEntity

/** Returns whether WorkManager should retry. A 429 stops the whole batch, including later captures. */
internal suspend fun uploadBatch(
    captures: List<CaptureEntity>,
    upload: suspend (CaptureEntity) -> UploadOutcome,
    onRateLimited: (ServerHttpException) -> Unit,
    onOutcome: (CaptureEntity, UploadOutcome) -> Unit = { _, _ -> },
): Boolean {
    var retry = false
    for (capture in captures) {
        val outcome = upload(capture)
        onOutcome(capture, outcome)
        if (outcome is UploadOutcome.Failed) {
            val http = outcome.error as? ServerHttpException
            if (http?.code == 429) {
                onRateLimited(http)
                return true
            }
            when (outcome.kind) {
                FailureKind.TRANSIENT -> retry = true
                FailureKind.UNAUTHORIZED -> return false
                FailureKind.ACTION_REQUIRED, FailureKind.CONFLICT -> Unit
            }
        }
    }
    return retry
}
