package com.cosmasbio.mark1.analyzer

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.input.ReaderInputStore
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.reading.ExamPlace
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import org.json.JSONObject
import java.util.UUID
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import com.cosmasbio.mark1.data.input.KitQr
import com.cosmasbio.mark1.data.input.ReaderInput
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class KitAlignmentTest {
    private val width = KitAlignment.WIDTH
    private val height = KitAlignment.HEIGHT
    private val xs = listOf(40, 640, 640, 40)
    private val ys = listOf(40, 40, 760, 760)
    private val repo = IvdAnalyzerRepository()
    private val kit = KitQr("fixture", 1, 2, LocalDate.MIN, LocalDate.MAX, "test-panel", 1)

    private fun gray(value: Int) = Color.rgb(value, value, value)
    private fun bitmap(w: Int, h: Int, level: Int) =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(gray(level)) }

    private fun reference(missing: Boolean = false, displaced: Boolean = false): Bitmap {
        val result = bitmap(width, height, 90)
        val canvas = Canvas(result)
        val paint = Paint()
        for (i in xs.indices) {
            if (missing && i == 3) continue
            val rng = Random(1234 + i)
            repeat(150) {
                paint.color = gray(rng.nextInt(10, 245))
                val x = xs[i] + rng.nextInt(5, 115) + if (displaced && i == 3) 90 else 0
                canvas.drawCircle(x.toFloat(), (ys[i] + rng.nextInt(5, 115)).toFloat(),
                    rng.nextInt(2, 8).toFloat(), paint)
            }
        }
        paint.color = gray(48)
        canvas.drawRect(250f, 360f, 290f, 410f, paint)
        return result
    }

    private fun png(image: Bitmap) = ByteArrayOutputStream().use {
        check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        it.toByteArray()
    }

    private val corners = floatArrayOf(0f,0f, 813f,0f, 813f,932f, 0f,932f)
    private val upright = floatArrayOf(300f,300f, 1113f,300f, 1113f,1232f, 300f,1232f)
    private fun scene(points: FloatArray, target: Bitmap): ByteArray {
        val frame = bitmap(1700, 1700, 32)
        val matrix = Matrix()
        check(matrix.setPolyToPoly(corners, 0, points, 0, 4))
        Canvas(frame).drawBitmap(target, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        return png(frame)
    }

    private fun profile(white: Bitmap = bitmap(1700, 1700, 192)) = KitAlignmentProfile(
        "synthetic-1", "test-reader", kit.panel, kit.calibration, png(reference()), png(white),
        xs.indices.flatMap { listOf(xs[it], ys[it], 120, 120) }.toIntArray(), 2.5, 0.65, 30,
    )

    private fun row(frame: ByteArray) = ReaderInput("test-capture", "", byteArrayOf(),
        IntegrityHasher.sha256(frame.inputStream()), "PNG", 1700, 1700, frame.size, 0,
        "TEST_FULL", "PENDING_SERVER", "VERIFIED_FULL_FRAME", null, null, "test-reader")

    @Test fun rotationPerspectiveAndWhiteCorrectionKeepCanonicalLaneDirection() = runBlocking {
        val rotated = floatArrayOf(1350f,300f, 1340f,1120f, 380f,1150f, 400f,270f)
        for (cornersInFrame in listOf(upright, rotated)) {
            val white = bitmap(1700, 1700, 192)
            Canvas(white).drawRect(0f, 0f, 800f, 1700f, Paint().apply { color = gray(160) })
            val frame = scene(cornersInFrame, reference())
            val result = repo.alignKit(row(frame), kit, profile(white)) { frame }
            assertTrue("Alignment held: ${(result as? KitAlignment.Held)?.reason}", result is KitAlignment.Aligned)
            result as KitAlignment.Aligned
            val h = result.windowToFrame
            for (i in 0 until 4) {
                val x = corners[i*2]
                val y = corners[i*2+1]
                val w = h[6]*x + h[7]*y + h[8]
                assertEquals(cornersInFrame[i*2].toDouble(), (h[0]*x+h[1]*y+h[2])/w, 2.0)
                assertEquals(cornersInFrame[i*2+1].toDouble(), (h[3]*x+h[4]*y+h[5])/w, 2.0)
            }
            val whiteAtSpot = if (cornersInFrame === upright) 160 else 192
            assertEquals(48.0 / whiteAtSpot, result.normalized[385*width+270].toDouble(), .007)
            val otherWhite = if (cornersInFrame === upright) 192 else 160
            assertEquals(90.0 / otherWhite, result.normalized[740*width+560].toDouble(), .007)
        }
    }

    private fun twoLaneTarget(calibration: PhotometryCalibration): Bitmap {
        val target = reference()
        val canvas = Canvas(target)
        // A flat interior covers the radius-8 disk. The background ring starts at radius 13.
        val levels = listOf(42, 66, 58, 82)
        val centers = calibration.lanes.flatMap { listOf(it.control, it.test) }
        centers.forEachIndexed { index, center ->
            canvas.drawCircle(center.x.toFloat(), center.y.toFloat(), 10.5f,
                Paint().apply { color = gray(levels[index]) })
        }
        return target
    }

    @Test fun fullFrameToTwoLanePhotometryAndCropHold() = runBlocking {
        val calibration = testPhotometryCalibration()
        val target = twoLaneTarget(calibration)
        val frame = scene(upright, target)
        val input = row(frame)
        val alignment = profile()
        val result = repo.measureKit(input, { kit }, alignment, calibration) { frame } as PhotometryResult.Measured
        assertEquals(input.imageSha256, result.sourceSha256)
        assertEquals(input.captureId, result.captureId)
        assertEquals(0.5, result.lanes[0].tc!!, .01)
        assertEquals(0.25, result.lanes[1].tc!!, .01)
        assertEquals(result, repo.measureKit(input, { kit }, alignment, calibration) { frame })
        val crop = input.copy(command = "IMG_TRANS_CROP", quantitationHold = "UNVERIFIED_CROP")
        val held = repo.measureKit(crop, { error("Unexpected QR read") }, alignment, calibration) { error("Unexpected image read") }
        assertEquals(PhotometryResult.Held(PhotometryResult.Hold.ALIGNMENT, KitAlignment.Reason.UNVERIFIED_FRAME), held)
    }

    @Test fun storedPhotometrySurvivesRestartAndVersionChange() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val args = InstrumentationRegistry.getArguments()
        val phase = args.getString("s7Phase")
        val token = args.getString("s7Token")?.let(UUID::fromString) ?: UUID.randomUUID()
        val name = "s7-test-$token.db"
        val place = ExamPlace(ExamPlace.State.CAPTURED, 37.5, 127.25, 3.5f, 1780000000000)
        fun open() = Room.databaseBuilder(app, Mark1Database::class.java, name).build()
        var db = open()
        try {
            if (phase != "read") {
                val store = ReaderInputStore(app, db)
                val wire = inst.context.assets.open("s0/vectors.json").bufferedReader().use {
                    JSONObject(it.readText()).getString("valid")
                }
                val qr = KitQr.parse(wire, LocalDate.now(), true)
                val cal = testPhotometryCalibration().copy(panel = qr.panel, lot = qr.lot, calibrationId = qr.calibration)
                val align = profile().copy(panel = qr.panel, calibration = qr.calibration)
                val frame = scene(upright, twoLaneTarget(cal))
                val row = store.capture("s7", qr, "person", "owner", "test-reader", { place }) { frame }
                // Test firmware supplies a synthetic full frame. Production S0 still holds all crops.
                val sql = db.openHelper.writableDatabase
                sql.execSQL("UPDATE reader_inputs SET command='TEST_FULL', quantitationHold='VERIFIED_FULL_FRAME' WHERE captureId='s7'")
                val input = db.readerInputDao().byId(row.captureId)!!
                sql.execSQL("""CREATE TRIGGER fail_second_lane BEFORE INSERT ON local_reading_lanes
                    WHEN NEW.slot = 1 BEGIN SELECT RAISE(ABORT,'test second lane'); END""")
                val failure = runCatching { store.receipt(input, repo, align, cal) }.exceptionOrNull()
                assertTrue(failure.toString(), failure is android.database.sqlite.SQLiteConstraintException)
                assertNull(db.localReadingDao().latest("s7"))
                assertTrue(db.localReadingDao().lanes("s7", 1).isEmpty())
                sql.execSQL("DROP TRIGGER fail_second_lane")
                val simultaneous = (1..2).map { async { store.receipt(input, repo, align, cal) } }.awaitAll()
                assertEquals(simultaneous[0].photometry, simultaneous[1].photometry)
                assertTrue(simultaneous.all { it.saved.revision == 1 && it.saved.place == place })
                val revised = store.receipt(input, repo, align, cal.copy(version = "test-s2-2", minControlContrast = .2))
                assertEquals(2, revised.saved.revision)
                db.close()
                if (phase == "write") return@runBlocking
                db = open()
            }

            val store = ReaderInputStore(app, db)
            val input = db.readerInputDao().byId("s7")!!
            val original = store.savedRevision("s7", 1, "person", "owner")!!
            val frozen = original.photometry as PhotometryResult.Measured
            assertEquals(0.5, frozen.lanes[0].tc!!, .01)
            assertEquals(0.25, frozen.lanes[1].tc!!, .01)
            assertEquals(input.imageSha256, frozen.sourceSha256)
            assertEquals(input.imageSha256, IntegrityHasher.sha256(store.original("s7").inputStream()))
            assertEquals("test-s2-1", original.saved.run.calibration)
            assertEquals("synthetic-1", original.saved.run.alignment)
            assertEquals(PHOTOMETRY_METHOD_VERSION, frozen.methodVersion)
            assertTrue(original.saved.evaluatedAt >= input.receivedAt)
            val restored = store.receipt(input, repo)
            assertEquals(2, restored.saved.revision)
            assertEquals("LOCAL_ONLY", restored.saved.transferState)
            assertEquals(com.cosmasbio.mark1.data.reading.LocalReadingStatus.LOCAL_PROVISIONAL, restored.saved.status)
            assertNull(restored.saved.run.model)
            assertNull(restored.saved.run.policy)
            assertEquals(place, restored.saved.place)
            assertEquals("test-s2-2", restored.saved.run.calibration)
            val revised = restored.photometry as PhotometryResult.Measured
            assertNull(revised.lanes[1].tc)
            assertEquals(setOf(PhotometryQc.LOW_CONTROL), revised.lanes[1].qc)
            assertNull(store.savedRevision("s7", 1, "wrong", "owner"))
            assertNull(store.savedRevision("s7", 1, "person", "wrong"))
            val raw = db.localReadingDao().lanes("s7", 2)
            assertEquals(2, raw.size)
            assertTrue(raw.none { it.envelope.decodeToString().contains("analyte") })
            // Swapping valid ciphertexts between lane slots must fail authentication.
            db.openHelper.writableDatabase.execSQL("UPDATE local_reading_lanes SET envelope=? WHERE captureId='s7' AND revision=2 AND slot=0",
                arrayOf(raw[1].envelope))
            assertTrue(runCatching { store.receipt(input, repo) }.exceptionOrNull() is javax.crypto.AEADBadTagException)
        } finally {
            db.close()
            if (phase != "write") app.deleteDatabase(name)
        }
    }

    @Test fun missingMirroredAndInconsistentMarksHoldMeasurement() = runBlocking {
        val mirror = floatArrayOf(1113f,300f, 300f,300f, 300f,1232f, 1113f,1232f)
        for (frame in listOf(scene(upright, reference(missing = true)), scene(mirror, reference()),
                             scene(upright, reference(displaced = true)))) {
            val result = repo.alignKit(row(frame), kit, profile()) { frame }
            assertTrue("Expected measurement hold", result is KitAlignment.Held)
        }
    }

    @Test fun partialWindowAndInsufficientConfidenceReturnDistinctHolds() = runBlocking {
        val clipped = floatArrayOf(-10f,300f, 803f,300f, 803f,1232f, -10f,1232f)
        val cropped = scene(clipped, reference())
        assertEquals(KitAlignment.Held(KitAlignment.Reason.OUTSIDE_FRAME),
            repo.alignKit(row(cropped), kit, profile()) { cropped })
        val skew = floatArrayOf(1350f,300f, 1340f,1120f, 380f,1150f, 400f,270f)
        val frame = scene(skew, reference())
        val strict = profile().copy(maxErrorPx = 0.01, minInlierRatio = 0.99)
        assertEquals(KitAlignment.Held(KitAlignment.Reason.LOW_CONFIDENCE),
            repo.alignKit(row(frame), kit, strict) { frame })
    }

    @Test fun invalidWhiteOrInputNeverReturnsPixels() = runBlocking {
        val frame = scene(upright, reference())
        val bad = bitmap(1700, 1700, 192)
        Canvas(bad).drawRect(600f, 600f, 620f, 620f, Paint().apply { color = Color.BLACK })
        assertEquals(KitAlignment.Held(KitAlignment.Reason.INVALID_WHITE),
            repo.alignKit(row(frame), kit, profile(bad)) { frame })
        assertEquals(KitAlignment.Held(KitAlignment.Reason.INVALID_FRAME),
            repo.alignKit(row(frame), kit, profile()) { byteArrayOf() })
    }

    @Test fun s0HoldsAndMissingProfileSkipLoadingImage() = runBlocking {
        val input = row(byteArrayOf())
        val cases = listOf(
            input.copy(imageFormat = "JPEG") to KitAlignment.Reason.LOSSY_JPEG,
            input.copy(command = "IMG_TRANS_CROP") to KitAlignment.Reason.UNVERIFIED_FRAME,
            input.copy(quantitationHold = "UNVERIFIED_CROP") to KitAlignment.Reason.UNVERIFIED_FRAME,
            input to KitAlignment.Reason.NO_PROFILE,
        )
        for ((row, reason) in cases)
            assertEquals(KitAlignment.Held(reason), repo.alignKit(row, kit) { error("unexpected image read") })
    }
}
