package com.cosmasbio.mark1.data.sync

import android.os.SystemClock
import android.net.LocalServerSocket
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.MainActivity
import com.cosmasbio.mark1.analyzer.captureDemoDots
import com.cosmasbio.mark1.data.auth.ServerCredentialStore
import com.cosmasbio.mark1.data.demo.OfflineDemo
import com.cosmasbio.mark1.data.integrity.ResultImageProcessor
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.local.SyncStatus
import com.cosmasbio.mark1.data.remote.SyncConfig
import com.cosmasbio.mark1.data.repository.ExamRepository
import com.cosmasbio.mark1.model.TestDraft
import com.cosmasbio.mark1.ui.Mark1ViewModel
import com.cosmasbio.mark1.ui.screens.LoginScreen
import com.cosmasbio.mark1.ui.theme.IotAppTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicit emulator-only live check. Login uses the normal app UI; no credential files. */
class LocationDashboardAcceptanceTest {
    @Test fun storedImageAndRegisteredLocationReachWorker() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("liveLocationUpload") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        check(BuildConfig.OFFLINE_DEMO && android.os.Build.MODEL.startsWith("sdk_gphone"))
        val repo = ExamRepository(Mark1Database.getInstance(app))
        val person = requireNotNull(repo.personInfo(requireNotNull(args.getString("personId")))).copy(
            personId = args.getString("personId"))
        val location = requireNotNull(person.registrationLocation)
        check(location.regionName.isNotBlank())
        val store = ServerCredentialStore(app)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            if (store.load() == null) {
                var loginVm: Mark1ViewModel? = null
                scenario.onActivity { activity ->
                    val vm = ViewModelProvider(activity)[Mark1ViewModel::class.java]
                    loginVm = vm
                    activity.setContent {
                        val state by vm.loginState.collectAsState()
                        IotAppTheme {
                            LoginScreen(uiState = state, onBack = {},
                                onSubmit = { email, password, _ -> vm.connectDemoDashboard(email, password) {} },
                                onClearError = vm::clearLoginError, onShowMessage = {})
                        }
                    }
                }
                if (args.getString("memoryOnlyLogin") == "true") {
                    // One-shot local transport: no credential file, shell argument, or log.
                    LocalServerSocket("mark1_location_qa_login").use { listener ->
                        println("LOCATION_QA memory_login_ready")
                        listener.accept().use { socket ->
                            socket.soTimeout = 120_000
                            val input = JSONObject(socket.inputStream.bufferedReader().readLine())
                            val user = input.getString("user_id")
                            check(user == args.getString("expectedUser"))
                            scenario.onActivity {
                                requireNotNull(loginVm).connectDemoDashboard(user, input.getString("password")) {}
                            }
                        }
                    }
                }
                println("LOCATION_QA awaiting_normal_app_login")
                val deadline = SystemClock.elapsedRealtime() + 600_000
                while (store.load() == null && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(500)
            }
            val credential = requireNotNull(store.load()) { "App login was not completed" }
            check(credential.userId == args.getString("expectedUser"))
            val capture = requireNotNull(captureDemoDots(app, TestDraft(name = person.name,
                type = "THC_FENTANYL", person = person))) { "No stored image available" }
            repo.saveExam(person, capture, capture.analysis, OfflineDemo.DEVICE_ID, credential.userId)
            val prepared = ResultImageProcessor(app, Mark1Database.getInstance(app)).prepare(capture.captureId)
            val outcome = CaptureUploader(repo, ServerAuthSession(SyncConfig.serverUrl(app), store, credential))
                .upload(prepared, credential.userId)
            val saved = requireNotNull(repo.captureById(capture.captureId))
            val snapshot = UploadSnapshot.decode(requireNotNull(saved.uploadSnapshot))
            val payload = JSONObject(requireNotNull(snapshot.person))
            assertEquals(location.regionName, payload.getString("region_name"))
            assertEquals(location.latitude, payload.getDouble("latitude"), 0.0)
            assertEquals(location.longitude, payload.getDouble("longitude"), 0.0)
            val report = JSONObject().put("capture_id", saved.captureId).put("upload_id", saved.uploadId)
                .put("person", payload).put("sync_status", saved.syncStatus.name)
                .put("server_status", saved.serverStatus).put("http_status", saved.lastHttpStatus)
                .put("original_received", saved.imageSynced).put("result_received", saved.resultImageSynced)
                .put("analysis_received", saved.analysisSynced).put("error", saved.syncError)
                .put("outcome", outcome.javaClass.simpleName)
            File(app.cacheDir, "location-dashboard-acceptance.json").writeText(report.toString(2))
            println("LOCATION_QA capture=${saved.captureId} upload=${saved.uploadId} status=${saved.syncStatus} server=${saved.serverStatus} outcome=${outcome.javaClass.simpleName}")
            assertEquals(UploadOutcome.Completed, outcome)
            assertEquals(SyncStatus.SYNCED, saved.syncStatus)
            assertTrue(saved.imageSynced && saved.resultImageSynced && saved.analysisSynced)
        }
    }
}
