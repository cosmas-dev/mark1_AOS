package com.cosmasbio.mark1.analyzer

import android.graphics.Rect
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.MainActivity
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.data.integrity.ResultImageProcessor
import com.cosmasbio.mark1.data.integrity.ResultPayload
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.local.ResultStatus
import com.cosmasbio.mark1.data.local.SyncStatus
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import com.cosmasbio.mark1.data.auth.ServerCredentialStore
import com.cosmasbio.mark1.data.remote.SyncConfig
import com.cosmasbio.mark1.data.sync.serverLogin
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class NewRegistrationRecordingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.uiAutomation
    private val args = InstrumentationRegistry.getArguments()
    private val take = args.getString("take", "new-registration")
    private val name = args.getString("person", "Taylor Kim")
    private val email = args.getString("email", "taylor.kim@example.com")
    private val phone = args.getString("phone", "202-555-0148")
    private val company = args.getString("company", "COSMAS Bioscience")

    /** Opt-in preparation only. Credentials arrive through a private file, never test arguments or logs. */
    @Test
    fun prepareRecording() = runBlocking<Unit> {
        assumeTrue(args.getString("prepareRegistration") == "true")
        prepareSavedImagesAndLogin()
    }

    @Test
    fun prepareStoredImagesForRecording() = runBlocking<Unit> {
        assumeTrue(args.getString("prepareStoredImages") == "true")
        check(android.os.Build.MODEL.startsWith("sdk_gphone") ||
            android.os.Build.FINGERPRINT.startsWith("generic"))
        prepareSavedImages()
    }

    /** Explicit emulator-only setup. Exam data and serial counters remain intact. */
    @Test
    fun clearRegisteredPeopleForRecording() = runBlocking<Unit> {
        assumeTrue(args.getString("emptyPersonsForRecording") == "true")
        val app = instrumentation.targetContext
        check(com.cosmasbio.mark1.BuildConfig.OFFLINE_DEMO && app.packageName.endsWith(".demo"))
        check(android.os.Build.MODEL.startsWith("sdk_gphone") ||
            android.os.Build.FINGERPRINT.startsWith("generic"))
        val db = Mark1Database.getInstance(app)
        val before = personCount()
        db.withTransaction {
            db.openHelper.writableDatabase.execSQL("DELETE FROM persons")
        }
        check(personCount() == 0)
        mark("EMPTY_PERSON_LIST_PREPARED removed=$before remaining=0")
    }

    private fun personCount(): Int = Mark1Database.getInstance(instrumentation.targetContext)
        .openHelper.readableDatabase.query("SELECT COUNT(*) FROM persons").use { cursor ->
            check(cursor.moveToFirst())
            cursor.getInt(0)
        }

    private suspend fun prepareSavedImages() {
        val app = instrumentation.targetContext
        check(com.cosmasbio.mark1.BuildConfig.OFFLINE_DEMO)
        val folder = File(app.filesDir, "dot_src/test").apply { mkdirs() }
        for (image in listOf("D0080.png", "D0493.png")) {
            val target = File(folder, image)
            if (!target.exists()) instrumentation.context.assets.open("four_spot/$image").use { source ->
                target.outputStream().use { source.copyTo(it) }
            }
        }
        val seeded = DotDatasetSeeder.run(app) {}
        check(seeded.failed == 0 && seeded.total > 0)
        mark("STORED_IMAGES_READY savedImages=${seeded.saved + seeded.skipped}")
    }

    private suspend fun prepareSavedImagesAndLogin() {
        prepareSavedImages()
        val app = instrumentation.targetContext
        val loginFile = File(app.filesDir, ".recording-login.json")
        val login = try { JSONObject(loginFile.readText()) } finally { loginFile.delete() }
        val user = login.getString("user_id")
        val password = login.getString("password")
        val tokens = serverLogin(SyncConfig.serverUrl(app), user, password)
        val store = ServerCredentialStore(app)
        check(store.save(user, password))
        check(store.saveTokens(user, tokens.accessToken, tokens.refreshToken, tokens.expiresIn))
        // Instrumentation can exit without an Activity lifecycle flush. Persist queued edits.
        check(app.getSharedPreferences("mark1_server_credential", 0).edit().commit())
        check(store.load() != null)
        mark("PREPARATION_READY")
    }

    @Test
    fun recordNewPersonFlow() {
        assumeTrue(args.getString("recordRegistration") == "true")
        val expectEmptyPersons = args.getString("expectEmptyPersons") == "true"
        if (File(instrumentation.targetContext.filesDir, ".recording-login.json").exists()) {
            runBlocking { prepareSavedImagesAndLogin() }
        }
        if (args.getString("liveDashboard") == "true") {
            check(ServerCredentialStore(instrumentation.targetContext).load() != null) {
                "Connect the dashboard before starting the recording."
            }
        }
        if (expectEmptyPersons) check(personCount() == 0)
        ActivityScenario.launch(MainActivity::class.java).use {
            find("START")
            mark("HOME_READY")
            SystemClock.sleep(4_000)
            tap("START")
            SystemClock.sleep(1_100)
            tap("Connect")
            SystemClock.sleep(1_100)
            tap("Start Diagnosis")
            SystemClock.sleep(1_100)
            if (expectEmptyPersons) {
                find("No test information yet")
                check(personCount() == 0)
                mark("EMPTY_PERSON_LIST_VISIBLE")
                SystemClock.sleep(3_500)
            }
            tap(if (expectEmptyPersons) "Add New Registration" else "Add diagnosis information")
            find("New Registration")
            SystemClock.sleep(1_200)
            setField(0, name)
            SystemClock.sleep(950)
            setField(1, "08/14/1992")
            SystemClock.sleep(950)
            setField(2, email)
            SystemClock.sleep(950)
            setField(3, phone)
            SystemClock.sleep(950)
            setField(4, company)
            for (value in listOf(name, "08/14/1992", email, phone, company)) find(value)
            mark("REGISTRATION_FILLED")
            SystemClock.sleep(4_500)
            tap("Register")
            find("Please select the basic.")
            find(name)
            if (expectEmptyPersons) check(personCount() == 1)
            mark("NEW_PERSON_REGISTERED")
            SystemClock.sleep(if (expectEmptyPersons) 4_000 else 2_300)
            tap(name)
            find("Scanning your test...")
            find("Scan complete")
            SystemClock.sleep(1_000)
            tap("Start Analysis")
            find("COSMAS Report")
            mark("REPORT_VISIBLE")
            SystemClock.sleep(2_400)
            if (args.getString("showSpotDetails", "true") == "true") {
                scrollTo("Result window, lanes, and detected C/T spots")
                SystemClock.sleep(2_400)
                for (spot in listOf("Left C", "Left T", "Right C", "Right T")) {
                    val row = findPrefix("$spot:")
                    Log.i(TAG, "take=$take ${row.text}")
                }
                find("Result window, lanes, and detected C/T spots")
                mark("ALL_SPOT_ROWS_AND_IMAGE_VISIBLE")
            }
            SystemClock.sleep(3_000)
            tap("Control Center")
            find("Post-Test Action")
            find("Save Test Record")
            SystemClock.sleep(2_500)
            tap("Save Test Record")
            find("Test record saved")
            mark("SAVE_TEST_RECORD_PRESSED")
            val live = args.getString("liveDashboard") == "true"
            if (live) {
                timeout(waitMillis = 60_000) {
                    runBlocking {
                        val dao = Mark1Database.getInstance(instrumentation.targetContext).captureDao()
                        val id = nodes().mapNotNull { it.text?.toString() }
                            .firstOrNull { Regex("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}").matches(it) }
                        id?.let { dao.findById(it) }?.takeIf {
                            it.syncStatus == SyncStatus.SYNCED && it.serverStatus == "COMPLETE" &&
                                it.imageSynced && it.resultImageSynced && it.analysisSynced
                        }
                    }
                }
            } else {
                find("Connect to the dashboard to upload this record.")
                find("Connect Dashboard")
            }
            val captureIdPattern = Regex("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")
            val captureId = timeout {
                nodes().mapNotNull { it.text?.toString() }.firstOrNull { captureIdPattern.matches(it) }
            }
            runBlocking {
                val db = Mark1Database.getInstance(instrumentation.targetContext)
                val dao = db.captureDao()
                val capture = requireNotNull(dao.findById(captureId))
                val person = requireNotNull(db.personDao().findById(requireNotNull(capture.personId)))
                check(person.name == name && person.dateOfBirth == "08/14/1992" &&
                    person.email == email && person.phoneNumber == phone && person.organization == company)
                if (expectEmptyPersons) check(personCount() == 1)
                mark("ALL_REGISTRATION_FIELDS_SAVED")
                check(capture.resultStatus == ResultStatus.READY)
                ResultImageProcessor.verifiedFile(capture.localImagePath, capture.imageSha256)
                ResultImageProcessor.verifiedFile(capture.resultImagePath, capture.resultSha256)
                check(dao.demoDotImagePaths().any { IntegrityHasher.sha256(File(it)) == capture.imageSha256 })
                val payload = ResultPayload.decode(requireNotNull(capture.payloadCanonical))
                check(payload.sourceImageSha256 == capture.imageSha256)
                check(IntegrityHasher.sha256(requireNotNull(capture.payloadCanonical)) == capture.payloadHash)
                if (live) {
                    check(capture.syncStatus == SyncStatus.SYNCED && capture.serverStatus == "COMPLETE")
                    check(capture.imageSynced && capture.resultImageSynced && capture.analysisSynced)
                    mark("DASHBOARD_COMPLETE capture=$captureId source=${capture.imageSha256} result=${capture.resultSha256} receipt=${capture.receiptId}")
                } else {
                    check(capture.ownerUserId == null && !capture.metaSynced && !capture.resultImageSynced)
                    mark("LOCAL_HASHES_VERIFIED capture=$captureId source=${capture.imageSha256} result=${capture.resultSha256}")
                }
            }
            SystemClock.sleep(4_000)
            mark("CAPTURE_COMPLETE")
            SystemClock.sleep(4_000)
            if (args.getString("awaitDashboardLogin") == "true") {
                tap("Connect Dashboard")
                find("Login")
                mark("DASHBOARD_SIGNIN_READY")
                val deadline = SystemClock.elapsedRealtime() + 10 * 60_000
                var uploaded = false
                while (!uploaded && SystemClock.elapsedRealtime() < deadline) {
                    uploaded = nodes().any { it.text?.toString() == "Synced to the admin system" }
                    if (!uploaded) SystemClock.sleep(750)
                }
                if (!uploaded) return@use
                runBlocking {
                    val db = Mark1Database.getInstance(instrumentation.targetContext)
                    val capture = requireNotNull(db.captureDao().findById(captureId))
                    check(capture.syncStatus == SyncStatus.SYNCED && capture.serverStatus == "COMPLETE")
                    check(capture.imageSynced && capture.resultImageSynced && capture.analysisSynced)
                    ResultImageProcessor.verifiedFile(capture.localImagePath, capture.imageSha256)
                    ResultImageProcessor.verifiedFile(capture.resultImagePath, capture.resultSha256)
                    mark("DASHBOARD_COMPLETE capture=$captureId source=${capture.imageSha256} result=${capture.resultSha256} receipt=${capture.receiptId}")
                }
                SystemClock.sleep(12_000)
            }
        }
    }

    private fun setField(index: Int, value: String) {
        val input = timeout {
            nodes().filter { it.className?.toString() == "android.widget.EditText" }
                .sortedBy { field -> Rect().also(field::getBoundsInScreen).top }
                .getOrNull(index)
        }
        val text = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        check(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, text)) { "Unable to set field $index" }
    }

    private fun find(label: String) = timeout {
        nodes().firstOrNull { it.text?.toString() == label || it.contentDescription?.toString() == label }
    }

    private fun scrollTo(label: String) {
        repeat(12) {
            if (nodes().any { it.text?.toString() == label }) return
            shell("input swipe 535 1710 535 800 1000")
            SystemClock.sleep(700)
        }
        find(label)
    }

    private fun findPrefix(label: String) = timeout {
        nodes().firstOrNull { it.text?.toString()?.startsWith(label) == true }
    }

    private fun tap(label: String) = tapNode(find(label))

    private fun tapNode(node: AccessibilityNodeInfo) {
        val bounds = Rect().also(node::getBoundsInScreen)
        shell("input tap ${bounds.centerX()} ${bounds.centerY()}")
    }

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        val root = automation.rootInActiveWindow ?: return emptyList()
        return buildList {
            fun visit(node: AccessibilityNodeInfo) {
                if (node.packageName?.toString() == "com.cosmasbio.mark1.demo" && node.isVisibleToUser) add(node)
                for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
            }
            visit(root)
        }
    }

    private fun <T> timeout(waitMillis: Long = 15_000, get: () -> T?): T {
        val end = SystemClock.elapsedRealtime() + waitMillis
        do {
            get()?.let { return it }
            SystemClock.sleep(140)
        } while (SystemClock.elapsedRealtime() < end)
        error("Screen did not advance. Visible labels: ${nodes().mapNotNull { it.text ?: it.contentDescription }}")
    }

    private fun mark(phase: String) = Log.i(TAG, "take=$take $phase")

    private companion object {
        const val TAG = "NewRegistrationVideo"
    }
}
