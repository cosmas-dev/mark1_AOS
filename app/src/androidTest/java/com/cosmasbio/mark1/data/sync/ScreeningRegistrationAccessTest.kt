package com.cosmasbio.mark1.data.sync

import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.auth.ServerCredentialStore
import com.cosmasbio.mark1.data.remote.SyncConfig
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

/** Opt-in check of the documented web import endpoint using the app's own Bearer session.
 * Only use an explicitly selected synthetic capture. Never copies browser cookies or registers a result.
 */
class ScreeningRegistrationAccessTest {
    @Test fun inspectImportAccessWithAppSession() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("liveRegistrationAccess") == "true")
        val capture = UUID.fromString(requireNotNull(args.getString("captureId"))).toString()
        val upload = UUID.fromString(requireNotNull(args.getString("uploadId"))).toString()
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ServerCredentialStore(app)
        val credential = requireNotNull(store.load())
        val base = SyncConfig.serverUrl(app).trimEnd('/')
        val session = ServerAuthSession(base, store, credential).current()
        val capabilities = session.api.capabilities().toReply()
        println("REGISTRATION_ACCESS capabilities_http=${capabilities.httpStatus}")
        val request = Request.Builder()
            .url("$base/api/v1/mobile-receipts/$capture/import")
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("Origin", base)
            .post("{\"upload_id\":\"$upload\"}".toRequestBody("application/json".toMediaType()))
            .build()
        OkHttpClient.Builder().followRedirects(false).build().newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            println("REGISTRATION_ACCESS http=${response.code} code=${extractErrorCode(body)} request=${response.header("X-Request-Id")}")
            println("REGISTRATION_ACCESS message=${extractErrorMessage(body)}")
            check(response.code in listOf(200, 201, 401, 403)) { "Unexpected endpoint response: ${response.code}" }
        }
    }
}
