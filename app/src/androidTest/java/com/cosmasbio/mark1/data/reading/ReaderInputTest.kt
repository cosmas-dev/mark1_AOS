package com.cosmasbio.mark1.data.reading

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.input.*
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.ui.screens.readKitCode
import com.google.mlkit.vision.common.InputImage
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReaderInputTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext
    private val today = LocalDate.of(2026, 12, 3)
    private val vectors get() = JSONObject(inst.context.assets.open("s0/vectors.json").bufferedReader().use { it.readText() })
    private fun kit(name: String) = KitQr.parse(vectors.getString(name), today, true)

    @Test fun photoDecodesOfflineAndKitFieldsMatch() = runBlocking {
        val photo = inst.context.assets.open("s0/test-kit.png").use { BitmapFactory.decodeStream(it) }
        val raw = readKitCode(InputImage.fromBitmap(photo, 0))
        assertEquals(vectors.getString("valid"), raw)
        val qr = KitQr.parse(raw, LocalDate.of(2099, 6, 30), true)
        assertEquals(42L, qr.lot)
        assertEquals(12345L, qr.serial)
        assertEquals("THC-FYL-2", qr.panel)
        assertEquals(3, qr.calibration)
        assertEquals(today.withDayOfYear(1), qr.manufactured)
        assertEquals(LocalDate.of(2099, 6, 30), qr.expires)
    }

    @Test fun malformedExpiredUnsupportedAndUnapprovedCodesAreRejected() {
        fun reject(reason: KitInputException.Reason, block: () -> Unit) =
            assertEquals(reason, assertThrows(KitInputException::class.java, block).reason)
        reject(KitInputException.Reason.MALFORMED) { KitQr.parse("x", today, true) }
        reject(KitInputException.Reason.MALFORMED) { KitQr.parse(":".repeat(38), today, true) }
        reject(KitInputException.Reason.MALFORMED) { KitQr.parse(vectors.getString("valid").dropLast(2) + "::", today, true) }
        reject(KitInputException.Reason.EXPIRED) { kit("expired") }
        reject(KitInputException.Reason.UNSUPPORTED_PANEL) { kit("other_panel") }
        reject(KitInputException.Reason.UNKNOWN_LAYOUT) { kit("unknown") }
        reject(KitInputException.Reason.UNKNOWN_LAYOUT) { KitQr.parse(vectors.getString("valid"), today, false) }
    }

    @Test fun simultaneousUseHasOneOwnerAndReopenReturnsExactJpegWithoutRecapture() = runBlocking {
        val dbName = "s0-${UUID.randomUUID()}"
        fun open() = Room.databaseBuilder(app, Mark1Database::class.java, dbName).build()
        var db = open()
        try {
            val store = ReaderInputStore(app, db)
            val image = ByteArrayOutputStream().use {
                Bitmap.createBitmap(120, 100, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
                it.toByteArray()
            }
            val qr = kit("valid")
            val attempts = listOf("first", "second").map { id ->
                async { runCatching { store.capture(id, qr, "subject", "owner", "loopback") { image } } }
            }.awaitAll()
            val saved = attempts.mapNotNull { it.getOrNull() }.single()
            assertEquals(KitInputException.Reason.DUPLICATE, (attempts.single { it.isFailure }.exceptionOrNull() as KitInputException).reason)
            assertEquals("LOSSY_JPEG", saved.quantitationHold)
            assertEquals("PENDING_SERVER", saved.authenticity)
            assertEquals("JPEG", saved.imageFormat)
            assertEquals("subject", saved.personId)
            assertEquals("owner", saved.ownerUserId)
            assertEquals(120, saved.width)
            assertEquals(100, saved.height)
            assertEquals(IntegrityHasher.sha256(image.inputStream()), saved.imageSha256)
            assertEquals("IMG_TRANS_CROP", saved.command)
            assertFalse(saved.signedQr.decodeToString().contains(qr.wire))
            assertNull(db.captureDao().findById(saved.captureId))
            db.close()
            db = open()
            val reopened = ReaderInputStore(app, db)
            val retry = reopened.capture(saved.captureId, qr, "subject", "owner", "loopback") { error("Unexpected recapture") }
            assertEquals(saved.imageSha256, retry.imageSha256)
            assertArrayEquals(image, reopened.original(saved.captureId))
            val error = runCatching { reopened.capture("different", kit("different_tag"), "subject", "owner", "loopback") { error("Unexpected capture") } }.exceptionOrNull()
            assertEquals(KitInputException.Reason.DUPLICATE, (error as KitInputException).reason)
        } finally { db.close(); app.deleteDatabase(dbName) }
    }

    @Test fun failedInputDoesNotConsumeKitAndLosslessCropKeepsQuantitationOnHold() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app, Mark1Database::class.java).build()
        try {
            val store = ReaderInputStore(app, db)
            val qr = kit("valid")
            val failure = runCatching { store.capture("failed", qr, null, null, "loopback") { byteArrayOf(1,2,3) } }.exceptionOrNull()
            assertEquals(KitInputException.Reason.IMAGE, (failure as KitInputException).reason)
            assertNull(db.readerInputDao().byId("failed"))
            val pixels = IntArray(512 * 512) { kotlin.random.Random.nextInt() or 0xff000000.toInt() }
            val png = ByteArrayOutputStream().use {
                Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
                it.toByteArray()
            }
            assertTrue(png.size > 256 * 1024)
            val result = store.capture("png", qr, null, null, "loopback") { png }
            assertEquals("UNVERIFIED_CROP", result.quantitationHold)
            assertEquals("PENDING_SERVER", result.authenticity)
            assertArrayEquals(png, store.original(result.captureId))
        } finally { db.close() }
    }
}
