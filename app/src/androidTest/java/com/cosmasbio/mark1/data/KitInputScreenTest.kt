package com.cosmasbio.mark1.data

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import com.cosmasbio.mark1.analyzer.IvdAnalyzerRepository
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.input.*
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.ui.screens.KitInputScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate

class KitInputScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectedQrPhotoLeadsToPendingReceipt() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val photo = File.createTempFile("kit-qr", ".png", context.cacheDir)
        val database = Room.inMemoryDatabaseBuilder(context, Mark1Database::class.java).build()
        try {
            inst.context.assets.open("s0/test-kit.png").use { input -> photo.outputStream().use { input.copyTo(it) } }
            val frame = inst.context.assets.open("source.png").use { it.readBytes() }
            val store = ReaderInputStore(context, database)
            val owner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                        dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(photo)))
                    }
                }
            }
            val analyzer = IvdAnalyzerRepository()
            val screen = mutableIntStateOf(0)
            compose.setContent {
                key(screen.intValue) {
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                        KitInputScreen(
                            validate = { id, raw -> KitQr.parse(raw, LocalDate.now(), true).also { store.checkAvailable(id, it) } },
                            capture = { id, qr -> withContext(Dispatchers.IO) {
                                val input = store.capture(id, qr, "subject", "owner", "test") { frame }
                                store.receipt(input, analyzer)
                            } },
                            lookup = { id, revision ->
                                if (revision != null) store.savedRevision(id, revision, "subject", "owner")
                                else database.readerInputDao().byId(id)?.let { store.receipt(it, analyzer) }
                            },
                            listSaved = { database.localReadingDao().examIndex("subject", "owner").filter { it.source == "READER" } },
                            onReport = { _, _ -> }, onLegacy = { error("Unexpected legacy capture") }, onClose = {},
                        )
                    }
                }
            }
            val pick = context.getString(R.string.s0_photo)
            val start = context.getString(R.string.s0_capture)
            val saved = context.getString(R.string.s0_saved)
            compose.onNodeWithText(start).assertDoesNotExist()
            compose.waitUntil(10000) { runCatching { compose.onNodeWithText(pick).assertIsEnabled() }.isSuccess }
            compose.onNodeWithText(pick).performClick()
            compose.waitUntil(20000) { compose.onAllNodesWithText(start).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(start).performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithText(saved).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(context.getString(R.string.s0_crop_hold)).assertIsDisplayed()
            val id = runBlocking { database.localReadingDao().examIndex("subject", "owner").single().captureId }
            compose.runOnIdle { screen.intValue++ }
            val archive = context.getString(R.string.s7_receipts)
            compose.waitUntil(10000) { runCatching { compose.onNodeWithText(archive).assertIsEnabled() }.isSuccess }
            compose.onNodeWithText(archive).performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithText(id, substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(id, substring = true).performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithText(saved).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(context.getString(R.string.s0_crop_hold)).assertIsDisplayed()
            assertEquals(1, runBlocking { database.localReadingDao().latest(id)!!.revision })
        } finally { database.close(); photo.delete() }
    }
}
