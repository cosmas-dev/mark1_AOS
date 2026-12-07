package com.cosmasbio.mark1.data.demo

import android.content.Context
import android.util.Log
import com.cosmasbio.mark1.data.auth.ServerCredentialStore
import com.cosmasbio.mark1.data.integrity.ResultImageProcessor
import com.cosmasbio.mark1.data.local.ResultStatus
import com.cosmasbio.mark1.data.local.SyncStatus
import com.cosmasbio.mark1.data.remote.SyncConfig
import com.cosmasbio.mark1.data.repository.ExamRepository
import com.cosmasbio.mark1.data.sync.CaptureUploader
import com.cosmasbio.mark1.data.sync.ServerAuthSession
import com.cosmasbio.mark1.data.sync.UploadOutcome
import com.cosmasbio.mark1.data.sync.FailureKind
import org.json.JSONObject

/** Sends only the synthetic capture explicitly selected on the demo save screen. */
internal class DemoDashboardUpload(
    private val context: Context,
    private val repository: ExamRepository,
    private val processor: ResultImageProcessor,
    private val credentialStore: ServerCredentialStore,
) {
    suspend fun submit(captureId: String) {
        val capture = repository.captureById(captureId) ?: return
        if (capture.deviceId != OfflineDemo.DEVICE_ID || capture.syncStatus in listOf(
                SyncStatus.SYNCED, SyncStatus.REVIEW_RECEIVED, SyncStatus.CONFLICT,
            )
        ) return

        val analysis = repository.analysisOf(captureId)
        val tags = analysis?.rawJson?.let { runCatching { JSONObject(it) }.getOrNull() }
        val credential = credentialStore.load()
        val error = when {
            tags?.optBoolean("not_for_diagnosis") != true || tags.optString("source") != "dot_dataset" ->
                "A seeded synthetic 4-spot image is required for demo upload."
            credential == null -> "Connect to the dashboard to upload this record."
            capture.ownerUserId != null && capture.ownerUserId != credential.userId ->
                "The demo dashboard account has changed."
            else -> null
        }
        if (error != null) {
            repository.save(capture.copy(syncStatus = SyncStatus.ACTION_REQUIRED, syncError = error))
            return
        }
        val account = requireNotNull(credential)
        val prepared = processor.prepare(captureId)
        if (prepared.resultStatus != ResultStatus.READY || prepared.resultError != null) {
            repository.save(prepared.copy(syncStatus = SyncStatus.ACTION_REQUIRED,
                syncError = prepared.resultError ?: "The result image is not ready."))
            return
        }
        val owned = if (prepared.ownerUserId == null) {
            prepared.copy(ownerUserId = account.userId).also { repository.save(it) }
        } else prepared
        val session = ServerAuthSession(SyncConfig.serverUrl(context), credentialStore, account)
        val result = CaptureUploader(repository, session).upload(owned, account.userId)
        if (result == UploadOutcome.Completed) {
            Log.i("DemoDashboardUpload", "Dashboard verified both images for capture=$captureId")
        } else if (result is UploadOutcome.Failed && result.kind == FailureKind.UNAUTHORIZED) {
            val failed = repository.captureById(captureId) ?: return
            repository.save(failed.copy(lastHttpStatus = 401,
                syncError = "Sign in to the dashboard again to upload this record."))
        }
    }
}
