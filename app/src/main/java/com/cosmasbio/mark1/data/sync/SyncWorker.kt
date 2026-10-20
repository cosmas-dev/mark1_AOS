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
        val pending = repository.pendingCaptures(credential.userId)
        if (pending.isEmpty()) return Result.success()

        // 서버가 429 로 막은 동안에는 네트워크를 쓰지 않고 기다린다(로그인 시도가 쌓여 막힘이 길어지는 것을 막는다).
        val throttle = SyncThrottle(applicationContext)
        val blockedMs = throttle.blockedRemainingMillis()
        if (blockedMs > 0) {
            Log.i(TAG, "서버 요청 제한 중 - 약 ${blockedMs / 1000}초 후 다시 시도")
            return Result.retry()
        }

        val baseUrl = SyncConfig.serverUrl(applicationContext)
        val session = ServerAuthSession(baseUrl, store, credential)
        val uploader = CaptureUploader(repository, session)

        // [개발 빌드] 서버가 앱 로그인 계정을 모르면 대체 계정으로 대신 올린다(SyncFallback 참고).
        // 아이디가 같아도 비밀번호가 다르면 다른 계정 정보이므로 대체 계정으로 쓴다.
        val fallback = SyncFallback.credential()?.takeIf { it.userId != credential.userId || it.password != credential.password }
        val fallbackUploader by lazy {
            val fallbackStore = ServerCredentialStore(applicationContext, FALLBACK_PREFS)
            if (fallbackStore.userId() != fallback!!.userId) fallbackStore.save(fallback.userId, fallback.password)
            CaptureUploader(repository, ServerAuthSession(baseUrl, fallbackStore, fallback))
        }

        var shouldRetry = false
        for (capture in pending) {
            // 최근 서버가 거부한 계정 정보로는 다시 로그인하지 않는다(반복 시도로 서버가 잠그는 것을 막는다).
            var result: UploadOutcome = if (throttle.isRejected(credential)) {
                UploadOutcome.Failed(FailureKind.UNAUTHORIZED, CredentialsRejectedException(401))
            } else {
                uploader.upload(capture, credential.userId).also {
                    if (it is UploadOutcome.Failed && it.kind == FailureKind.UNAUTHORIZED) throttle.markRejected(credential)
                }
            }
            if (result is UploadOutcome.Failed && result.kind == FailureKind.UNAUTHORIZED && fallback != null &&
                !throttle.isRejected(fallback)
            ) {
                Log.i(TAG, "앱 로그인 계정을 서버가 거부함 - 대체 계정으로 전송 capture=${capture.captureId}")
                // 위 시도에서 저장된 단계 상태(upload_id 등)를 이어받아 같은 묶음으로 보낸다.
                val latest = repository.captureById(capture.captureId) ?: capture
                result = fallbackUploader.upload(latest, fallback.userId).also {
                    if (it is UploadOutcome.Failed && it.kind == FailureKind.UNAUTHORIZED) throttle.markRejected(fallback)
                }
            }
            // 429 로 막히면 그 시간 동안은 더 시도하지 않는다.
            (result as? UploadOutcome.Failed)?.error?.let { e ->
                if (e is ServerHttpException && e.code == 429) {
                    throttle.blockUntil(System.currentTimeMillis() + SyncThrottle.lockoutMillis(e))
                }
            }
            when (val outcome = result) {
                UploadOutcome.Completed -> Log.i(TAG, "synced capture=${capture.captureId}")
                UploadOutcome.ReviewReceived -> Log.i(TAG, "review received capture=${capture.captureId}")
                is UploadOutcome.Failed -> when (outcome.kind) {
                    FailureKind.TRANSIENT -> shouldRetry = true
                    // 토큰 갱신 · 로그인까지 거부됨: 자동 재시도로 해결되지 않으니 이번 실행을 멈춘다.
                    FailureKind.UNAUTHORIZED -> return Result.success()
                    // 영구 실패 · 충돌: 이 건은 사용자 조치가 필요하다. 다른 건은 계속 보낸다.
                    FailureKind.ACTION_REQUIRED, FailureKind.CONFLICT -> Unit
                }
            }
        }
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
