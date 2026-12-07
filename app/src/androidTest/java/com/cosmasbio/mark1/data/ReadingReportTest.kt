package com.cosmasbio.mark1.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.analyzer.*
import com.cosmasbio.mark1.data.input.ReaderInput
import com.cosmasbio.mark1.data.input.ReaderInputStore
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.reading.*
import com.cosmasbio.mark1.data.repository.ExamRepository
import com.cosmasbio.mark1.model.ExamHistoryQuery
import com.cosmasbio.mark1.ui.screens.*
import com.cosmasbio.mark1.ui.theme.DesignScale
import com.cosmasbio.mark1.ui.theme.IotAppTheme
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReadingReportTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, Mark1Database::class.java).build()
    private val repo = ExamRepository(db)
    private val inputs = ReaderInputStore(context, db)
    private val store = LocalReadingStore(db, ProtectedReadingStore(context))
    private val id = UUID.randomUUID().toString()

    @After fun close() { db.close() }

    private suspend fun input(key: String = id, owner: String? = "owner", person: String = "person"): ReaderInput {
        val row = ReaderInput(key, key, byteArrayOf(), "fixture-image", "PNG", 1700, 1700, 1,
            System.currentTimeMillis(), "TEST", "PENDING_SERVER", "TEST_FULL", person, owner, "MARK1")
        db.readerInputDao().insert(row)
        return row
    }

    private suspend fun measured(row: ReaderInput, cal: String) =
        store.readOrMeasure(row, ReadingRun(alignment = "test-align", calibration = cal)) {
            val c = SpotMeasurement(SpotCenter(0,0), 12.345, 4, .9876, .111, 0)
            val lanes = listOf(LaneMeasurement("L1", "THC", c, c, .7654321, emptySet()),
                LaneMeasurement("L2", "FYL", c, c, null, setOf(PhotometryQc.LOW_CONTROL)))
            PhotometryResult.Measured(row.captureId, row.imageSha256, 5555555L, 7777777L, "test", 1,
                cal, "test-align", SamplingRadii(8,13,19), lanes)
        }

    @Test fun scopeAndCutoffUseTheSameReaderRowsAsHistory() = runBlocking {
        val row = input()
        val restored = measured(row, "A")
        measured(row, "B")
        measured(input("other-owner", "other"), "A")
        measured(input("anonymous", null, "other-person"), "A")
        val query = ExamHistoryQuery()
        suspend fun rows(owner: String?, person: String?) =
            repo.examHistory(query, MutableStateFlow(1), true, owner, person).first().rows
        val only = rows("owner", null).single()
        assertEquals(id, only.captureId)
        assertEquals(2, only.readingRevision)
        assertTrue(only.hasReadingLanes)
        assertEquals(row.receivedAt, repo.latestExamTime(true, "owner", null).first())
        assertTrue(rows(null, "person").isEmpty())
        assertEquals("anonymous", rows(null, "other-person").single().captureId)
        assertTrue(repo.examHistory(query, MutableStateFlow(1)).first().rows.isEmpty())
        val display = ReadingDisplay.from(context, restored).lines.joinToString("\n")
        for (privateValue in listOf("0.7654321", "12.345", "0.9876", "5555555", "7777777", "ng/mL"))
            assertFalse(privateValue, privateValue in display)
        assertTrue(display.contains("INV-LOW"))
    }

    private fun galleryFile(): Uri? {
        val table = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        return context.contentResolver.query(table, arrayOf(MediaStore.Images.Media._ID),
            "${MediaStore.Images.Media.DISPLAY_NAME}=?", arrayOf("reading-$id-r1.png"), null)?.use {
            if (it.moveToFirst()) ContentUris.withAppendedId(table, it.getLong(0)) else null
        }
    }

    @Test fun frozenRevisionFromHistoryDrivesDetailsSavedScreenAndGalleryPixels() {
        val row = runBlocking { input() }
        val receipt = runBlocking { measured(row, "test-cal-A") }
        val display = ReadingDisplay.from(context, receipt)
        try {
            compose.setContent {
                var selected by remember { mutableStateOf<Pair<String, Int>?>(null) }
                val pin = selected
                IotAppTheme { DesignScale {
                    if (pin == null) {
                        DiagnosisReportScreen(
                            { query, pages -> repo.examHistory(query, pages, true, "owner", null) },
                            row.receivedAt, onMenuClick = {}, onAddClick = {},
                            onItemClick = { selected = it.captureId to requireNotNull(it.readingRevision) },
                            onMoreClick = {}, onChecklistClick = {}, onSettingsClick = {}, onHomeClick = {},
                        )
                    } else ReadingReportRoute(pin.first, pin.second,
                        { capture, revision -> inputs.savedRevision(capture, revision, "person", "owner") },
                        onBack = { selected = null })
                } }
            }
            val revision = context.getString(R.string.s8_revision, 1)
            compose.waitUntil(10000) { compose.onAllNodesWithText(revision).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(context.getString(R.string.s8_id, id)).assertExists()
            compose.onNodeWithText(context.getString(R.string.s8_provisional)).assertExists()
            compose.onNodeWithText(revision).performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithText(display.title).fetchSemanticsNodes().isNotEmpty() }
            runBlocking { measured(row, "test-cal-B") }
            for (line in display.lines) compose.onNodeWithText(line).assertExists()
            compose.onNodeWithText(context.getString(R.string.s8_revision, 2)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.s8_export)).performScrollTo().performClick()
            compose.waitUntil(15000) {
                compose.onAllNodesWithText(context.getString(R.string.s8_image_saved)).fetchSemanticsNodes().isNotEmpty()
            }
            for (line in display.lines) compose.onNodeWithText(line).assertExists()
            val uri = requireNotNull(galleryFile())
            val saved = requireNotNull(context.contentResolver.openInputStream(uri)).use(IntegrityHasher::sha256)
            assertEquals(IntegrityHasher.sha256(display.png().inputStream()), saved)
        } finally { galleryFile()?.let { context.contentResolver.delete(it, null, null) } }
    }

    @Test fun heldRevisionShowsItsSavedReasonWithoutInventingLanes() {
        val row = runBlocking { input() }
        val receipt = runBlocking {
            store.readOrMeasure(row, ReadingRun(alignment = null, calibration = null)) {
                KitAlignment.Reason.UNVERIFIED_FRAME.photometryHold()
            }
        }
        compose.setContent {
            ReadingReportRoute(id, receipt.saved.revision,
                { key, rev -> inputs.savedRevision(key, rev, "person", "owner") }, {})
        }
        val reason = context.getString(R.string.s0_crop_hold)
        compose.waitUntil(10000) { compose.onAllNodesWithText(reason).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(context.getString(R.string.s8_held)).assertExists()
        compose.onNodeWithText(context.getString(R.string.s8_revision, 1)).assertExists()
        compose.onNodeWithText("THC", substring = true).assertDoesNotExist()
        compose.onNodeWithText("ng/mL", substring = true).assertDoesNotExist()
    }

    @Test fun missingRevisionNeverFallsBackToAnotherRecord() {
        val row = runBlocking { input() }
        runBlocking {
            store.readOrMeasure(row, ReadingRun(alignment = null, calibration = null)) {
                KitAlignment.Reason.UNVERIFIED_FRAME.photometryHold()
            }
            val index = repo.examHistory(ExamHistoryQuery(), MutableStateFlow(1), true, "owner", null).first().rows.single()
            assertFalse(index.hasReadingLanes)
            assertEquals(1, index.readingRevision)
        }
        compose.setContent {
            ReadingReportRoute(id, 2, { capture, rev -> inputs.savedRevision(capture, rev, "person", "owner") }, {})
        }
        val unavailable = context.getString(R.string.s8_unavailable)
        compose.waitUntil(10000) { compose.onAllNodesWithText(unavailable).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(context.getString(R.string.s8_export)).assertDoesNotExist()
    }
}
