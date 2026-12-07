package com.cosmasbio.mark1.data.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cosmasbio.mark1.data.auth.ServerCredentialStore
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.remote.SyncConfig
import com.cosmasbio.mark1.data.repository.ExamRepository
import java.util.concurrent.TimeUnit

/**
 * Room 에 저장된 미전송 검사 데이터를 서버(Worker)로 업로드하는 백그라운드 작업.
 *
 * 검사 1건의 전송은 [CaptureUploader] 가 하고(`upload_id` 영속화, 단계별 이어 보내기, 401 갱신),
 * 이 작업은 대상 선정과 재시도 여부만 정한다.
 *
 * - 앱에 로그인한 계정이 검사한 건만 보낸다(다른 계정의 대기 건은 그 계정이 로그인할 때까지 보류).
 * - 일시 오류(네트워크 · 429 · 5xx)가 있으면 WorkManager 지수 백오프로 다시 시도한다.
 * - 영구 실패(400/403/404/413/415 등) · 충돌(409) · 검토 접수(202)는 자동으로 다시 보내지 않는다.
 * - 로그인이 거부되면(계정 정보 무효) 이번 실행을 멈추고 다음 앱 로그인 때 다시 예약된다.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (com.cosmasbio.mark1.BuildConfig.READER_TEST_MODE) return Result.success()
        // [임시] 대시보드(서버)로 보내지 않는다(gradle.properties 의 skipLoginAndUpload).
        if (com.cosmasbio.mark1.BuildConfig.SKIP_LOGIN_AND_UPLOAD) return Result.success()
        val repository = ExamRepository(Mark1Database.getInstance(applicationContext))

        // 앱에 로그인한 계정으로 서버에 로그인한다. 로그인 이력이 없으면 보낼 수 없으므로
        // 재시도하지 않고 끝낸다(다음 로그인 때 다시 예약된다).
        val store = ServerCredentialStore(applicationContext)
        val credential = store.load()
        if (credential == null) {
            Log.i(TAG, "서버 로그인 정보 없음 - 앱 로그인 후 전송")
            return Result.success()
        }

        // 이 계정이 검사한 건만 보낸다. 서버는 로그인한 계정을 검사자로 기록하기 때문이다.
        val db = Mark1Database.getInstance(applicationContext)
        val processor = com.cosmasbio.mark1.data.integrity.ResultImageProcessor(applicationContext, db)
        for (id in db.captureDao().findResultRecovery(credential.userId)) processor.prepare(id)
        val pending = repository.pendingCaptures(credential.userId)
        if (pending.isEmpty()) return Result.success()

        // 서버가 429 로 막은 동안에는 네트워크를 쓰지 않고 기다린다(로그인 시도가 쌓여 막힘이 길어지는 것을 막는다).
        val throttle = SyncThrottle(applicationContext)
        val blockedMs = throttle.blockedRemainingMillis()
        if (blockedMs > 0) {
            Log.i(TAG, "서버 요청 제한 중 - 약 ${blockedMs / 1000}초 후 다시 시도")
            return Result.retry()
        }

        val baseUrl = try {
            SyncConfig.serverUrl(applicationContext)
        } catch (e: com.cosmasbio.mark1.data.remote.InsecureServerUrlException) {
            Log.w(TAG, "Server URL requires HTTPS; pending uploads retained")
            return Result.failure()
        }
        val session = ServerAuthSession(baseUrl, store, credential)
        val uploader = CaptureUploader(repository, session)

        val shouldRetry = uploadBatch(
            captures = pending,
            upload = { capture ->
                if (throttle.isRejected(credential)) {
                    UploadOutcome.Failed(FailureKind.UNAUTHORIZED, CredentialsRejectedException(401))
                } else uploader.upload(capture, credential.userId)
            },
            onRateLimited = { error ->
                throttle.blockUntil(System.currentTimeMillis() + SyncThrottle.lockoutMillis(error))
            },
            onOutcome = { capture, outcome ->
                when (outcome) {
                    UploadOutcome.OriginalOnlyCompleted -> Log.i(TAG, "original received; result image still pending")
                    UploadOutcome.Completed -> Log.i(TAG, "synced capture=${capture.captureId}")
                    UploadOutcome.ReviewReceived -> Log.i(TAG, "review received capture=${capture.captureId}")
                    is UploadOutcome.Failed -> if (outcome.kind == FailureKind.UNAUTHORIZED) throttle.markRejected(credential)
                }
            },
        )
        return if (shouldRetry) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "SyncWorker"
        private const val UNIQUE_WORK_NAME = "mark1_exam_sync"
        private const val FALLBACK_PREFS = "mark1_server_credential_fallback"

        /**
         * 동기화 예약. 네트워크 연결 시 실행되고, 일시 오류면 지수 백오프로 재시도한다.
         * 앱이 종료되어도 WorkManager 가 큐를 유지한다.
         */
        fun enqueue(context: Context) {
            if (com.cosmasbio.mark1.BuildConfig.READER_TEST_MODE) return
            // [임시] 대시보드(서버)로 보내지 않는다(gradle.properties 의 skipLoginAndUpload).
            if (com.cosmasbio.mark1.BuildConfig.SKIP_LOGIN_AND_UPLOAD) return
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request,
            )
        }
    }
}
