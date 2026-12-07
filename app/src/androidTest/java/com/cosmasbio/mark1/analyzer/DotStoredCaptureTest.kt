package com.cosmasbio.mark1.analyzer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Offset
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.local.CaptureEntity
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.local.SyncStatus
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DotStoredCaptureTest {
    @Test
    fun readsOwnedRawCaptureAndMapsDetectionsToOriginalFrame() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "dot-capture-test-${UUID.randomUUID()}").apply { mkdirs() }
        val file = File(folder, "reader.png")
        val original = context.assets.open("dot/sample.png").use { BitmapFactory.decodeStream(it) }
        val scaled = Bitmap.createScaledBitmap(original, original.width * 2, original.height * 2, false)
        file.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        scaled.recycle()
        original.recycle()
        val db = Room.inMemoryDatabaseBuilder(context, Mark1Database::class.java).build()
        try {
            val dao = db.captureDao()
            dao.insert(CaptureEntity(
                captureId = "reader",
                personId = null,
                deviceId = "reader-test-fixture",
                capturedAt = 0L,
                localImagePath = file.path,
                remoteImageKey = null,
                imageSha256 = "",
                syncStatus = SyncStatus.LOCAL,
                ownerUserId = "owner",
            ))
            val source = DotStoredCaptureSource(dao, folder)
            assertNull(source.random("other", false, null))
            // Even with a valid stored alternative, a report's missing/rejected image stays missing.
            assertNull(source.forReport(File(folder, "missing.png").path, "owner", false, null))
            assertNull(source.forReport(file.path, "owner", false, null) { false })
            val exact = checkNotNull(source.forReport(file.path, "owner", false, null))
            assertEquals(file.path, exact.path)
            exact.bitmap.recycle()
            val capture = checkNotNull(source.random("owner", false, null))
            assertEquals(file.path, capture.path)
            val alignment = DotCaptureAlignment.fromCorners(listOf(
                Offset(532f, 226f), Offset(974f, 226f), Offset(974f, 1300f), Offset(532f, 1300f),
            ))
            val aligned = alignment.normalize(capture.bitmap)
            try {
                val calls = DotPresenceAnalyzer.analyze(context.assets, aligned)
                assertEquals(listOf(true, true, true, true), calls.map { it.present })
                val rendered = DotDetectionOverlay.render(capture.bitmap, calls, alignment.referenceToSource)
                try {
                    assertEquals(1640, rendered.width)
                    assertEquals(1536, rendered.height)
                    assertNotEquals(capture.bitmap.getPixel(632, 648), rendered.getPixel(632, 648))
                } finally {
                    rendered.recycle()
                }
            } finally {
                aligned.recycle()
                capture.bitmap.recycle()
            }
        } finally {
            db.close()
            file.delete()
            folder.delete()
        }
    }
}
