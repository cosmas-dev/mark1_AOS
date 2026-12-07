package com.cosmasbio.mark1.data.sync

import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.auth.ServerCredentialStore
import com.cosmasbio.mark1.data.remote.SyncConfig
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Explicit device-only diagnostic. Uses encrypted app session; never prints credentials/tokens. */
class LiveResultServerTest {
    @Test fun uploadActualCaptureOriginal() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("liveOriginalUpload") == "true")
        val captureId = requireNotNull(args.getString("captureId"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ServerCredentialStore(context)
        val credential = requireNotNull(store.load())
        check(credential.userId == args.getString("expectedUser"))
        val db = com.cosmasbio.mark1.data.local.Mark1Database.getInstance(context)
        val repo = com.cosmasbio.mark1.data.repository.ExamRepository(db)
        val original = requireNotNull(repo.captureById(captureId))
        check(original.ownerUserId == null || original.ownerUserId == credential.userId)
        val capture = original.copy(ownerUserId = credential.userId)
        repo.save(capture)
        val outcome = CaptureUploader(repo, ServerAuthSession(SyncConfig.serverUrl(context), store, credential))
            .uploadOriginalOnly(capture, credential.userId)
        val saved = requireNotNull(repo.captureById(captureId))
        println("ACTUAL_ORIGINAL_UPLOAD captureId=$captureId outcome=${outcome.javaClass.simpleName} " +
            "http=${saved.lastHttpStatus} person=${saved.personSynced} meta=${saved.metaSynced} " +
            "image=${saved.imageSynced} analysis=${saved.analysisSynced} serverStatus=${saved.serverStatus} " +
            "localStatus=${saved.syncStatus} resultImageSynced=${saved.resultImageSynced} receipt=${saved.receiptId}")
        check(outcome == UploadOutcome.OriginalOnlyCompleted) { "Original upload did not complete; inspect sanitized status" }
    }

    @Test fun inspectResultApiSupport() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveResultProbe") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ServerCredentialStore(context)
        val credential = requireNotNull(store.load()) { "Sign in using the app first" }
        val base = SyncConfig.serverUrl(context).trimEnd('/')
        val session = ServerAuthSession(base, store, credential).current()
        val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS).build()
        for (path in listOf("/api/v1/openapi.json", "/api/v1/verify?serial=capability-check&sha256=${"0".repeat(64)}",
            "/api/v1/captures/capability-check/result-image")) {
            client.newCall(Request.Builder().url(base + path)
                .header("Authorization", "Bearer ${session.accessToken}").build()).execute().use {
                val json = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()
                println("READ_ONLY_PROBE path=${path.substringBefore('?')} http=${it.code} errorCode=${json?.optJSONObject("error")?.optString("code")} keys=${json?.keys()?.asSequence()?.toList()}")
            }
        }
    }
}
