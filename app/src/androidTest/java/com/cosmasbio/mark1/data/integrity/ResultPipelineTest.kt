package com.cosmasbio.mark1.data.integrity

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.local.*
import com.cosmasbio.mark1.data.repository.ExamRepository
import com.cosmasbio.mark1.model.AnalysisReport
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.model.PersonInfo
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID

class ResultPipelineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private lateinit var root: File
    private lateinit var context: Context
    private lateinit var db: Mark1Database
    private lateinit var repo: ExamRepository

    @Before fun setup() {
        root = File(app.cacheDir, "integrity-test-${UUID.randomUUID()}").apply { mkdirs() }
        context = object : ContextWrapper(app) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "no-backup").apply { mkdirs() }
        }
        db = Room.inMemoryDatabaseBuilder(app, Mark1Database::class.java).build()
        repo = ExamRepository(db)
    }

    @After fun cleanup() { db.close(); root.deleteRecursively() }

    private suspend fun save(width: Int = 640, height: Int = 480): CaptureResult {
        val id = UUID.randomUUID().toString()
        val source = File(context.filesDir, "$id.png")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val capture = CaptureResult(imagePath = source.path, captureId = id, imageSha256 = IntegrityHasher.sha256(source),
            capturedAtMillis = 1793059200000, type = "THC", info = "test")
        repo.saveExam(PersonInfo(), capture, AnalysisReport(imageWidth = width, imageHeight = height,
            cPosition = 12, tPosition = 24, channelName = "green"), "reader-model", "owner")
        return capture
    }

    @Test fun nativeNoLineAnalysisRetainsAnActualChannel() = runBlocking {
        val input = save()
        val report = com.cosmasbio.mark1.analyzer.IvdAnalyzerRepository().analyzeStrip(input.imagePath, root.path)
        assertTrue(report.channelName.isNotBlank())
        assertTrue(org.json.JSONObject(report.rawJson).getJSONObject("channels").has(report.channelName))
    }

    @Test fun concurrentRetryPreservesSerialFileAnalysisAndUploadState() = runBlocking {
        val input = save()
        val original = requireNotNull(db.captureDao().findById(input.captureId))
        // Fresh records have not been assigned an upload ID yet.
        val analysisId = repo.analysisOf(input.captureId)!!.analysisId
        val results = (1..6).map { async { ResultImageProcessor(context, db).prepare(input.captureId) } }.awaitAll()
        assertTrue(results.all { it.resultStatus == ResultStatus.READY })
        assertEquals(1, results.map { it.resultSerial }.distinct().size)
        assertEquals(1, results.map { it.resultSha256 }.distinct().size)
        val ready = results.first()
        assertEquals(1L, db.serialCounterDao().find(ready.resultIssuerId!!)!!.lastSequence)
        assertNotNull(ready.uploadId)
        assertEquals(ready.uploadId, ResultPayload.decode(ready.payloadCanonical!!).uploadId)
        assertFalse(ready.metaSynced)
        assertEquals("ORIGINAL", ready.imageRole)
        assertNotEquals(ready.localImagePath, ready.resultImagePath)
        assertNotEquals(ready.imageSha256, ready.resultSha256)
        assertEquals(input.imageSha256, ready.sourceImageSha256)
        assertEquals(analysisId, repo.analysisOf(input.captureId)!!.analysisId)
        assertTrue(File(input.imagePath).exists())
        val output = BitmapFactory.decodeFile(ready.resultImagePath)
        assertEquals(640, output.width)
        assertTrue(output.height > 480)
        assertEquals(Color.GREEN, output.getPixel(20, 20))
        assertEquals(Color.BLACK, output.getPixel(0, 481))
        output.recycle()
        assertEquals(ready.resultSerial, repo.captureResultOf(input.captureId)!!.resultSerial)
        assertEquals(1, repo.pendingCaptures("owner").size)
        assertTrue(repo.pendingCaptures("another").isEmpty())
        // Duplicate initial-save calls must not reset the existing record or analysis.
        repo.saveExam(PersonInfo(), input, null, "other", "other")
        assertEquals(analysisId, repo.analysisOf(input.captureId)!!.analysisId)
        assertEquals(ready.uploadId, repo.captureById(input.captureId)!!.uploadId)
        val second = ResultImageProcessor(context, db).prepare(save().captureId)
        assertEquals(2L, second.resultSequence)
    }

    @Test fun unfinishedFileCanResumeButReadyFileCannotBeRegenerated() = runBlocking {
        val input = save()
        val processor = ResultImageProcessor(context, db)
        val originalBytes = File(input.imagePath).readBytes()
        val first = processor.prepare(input.captureId)
        File(input.imagePath).writeBytes(originalBytes)
        // Simulate termination after rename, before the READY commit.
        db.openHelper.writableDatabase.execSQL("UPDATE captures SET resultStatus='PENDING', resultSha256=NULL, resultImagePath=NULL WHERE captureId=?", arrayOf(input.captureId))
        db.captureDao().update(db.captureDao().findById(input.captureId)!!.copy(
            localImagePath = input.imagePath, imageSha256 = input.imageSha256, imageRole = "ORIGINAL"))
        File(first.resultImagePath!!).writeText("incomplete file")
        val resumed = ResultImageProcessor(context, db).prepare(input.captureId)
        assertEquals(ResultStatus.READY, resumed.resultStatus)
        assertEquals(first.resultSerial, resumed.resultSerial)
        assertEquals(first.payloadCanonical, resumed.payloadCanonical)
        assertEquals(first.resultSha256, resumed.resultSha256)
        File(resumed.resultImagePath!!).writeText("changed after READY")
        val checked = processor.prepare(input.captureId)
        assertEquals(ResultStatus.READY, checked.resultStatus)
        assertNotNull(checked.resultError)
        assertEquals("changed after READY", File(checked.resultImagePath!!).readText())
        assertEquals(first.resultSha256, checked.resultSha256)
    }

    @Test fun old_original_upload_is_never_promoted_or_deleted() = runBlocking {
        val input = save()
        // Prepare an old READY record with original still present, then mark an attempted upload.
        val bytes = File(input.imagePath).readBytes()
        val ready = ResultImageProcessor(context, db).prepare(input.captureId)
        File(input.imagePath).writeBytes(bytes)
        db.captureDao().update(ready.copy(localImagePath = input.imagePath, imageSha256 = input.imageSha256,
            imageRole = "ORIGINAL", uploadId = "old-upload", metaSynced = true))
        val checked = ResultImageProcessor(context, db).prepare(input.captureId)
        assertEquals("ORIGINAL", checked.imageRole)
        assertEquals(input.imagePath, checked.localImagePath)
        assertTrue(File(input.imagePath).exists())
        assertEquals("old-upload", checked.uploadId)
    }

    @Test fun old_cleanup_marker_never_deletes_preserved_original() = runBlocking {
        val input = save(); val bytes = File(input.imagePath).readBytes()
        val ready = ResultImageProcessor(context, db).prepare(input.captureId)
        File(input.imagePath).writeBytes(bytes)
        db.captureDao().update(ready.copy(sourceCleanupPath = input.imagePath))
        val checked = ResultImageProcessor(context, db).prepare(input.captureId)
        assertTrue(File(input.imagePath).exists())
        assertEquals(input.imagePath, checked.sourceCleanupPath)
        assertEquals(ready.resultSha256, checked.resultSha256)
    }

    @Test fun renderFailurePreservesExamAndReservation() = runBlocking {
        val input = save(width = 16)
        val processor = ResultImageProcessor(context, db)
        val failed = processor.prepare(input.captureId)
        assertEquals(ResultStatus.FAILED, failed.resultStatus)
        assertNotNull(repo.analysisOf(input.captureId))
        assertTrue(File(input.imagePath).exists())
        assertNull(failed.resultImagePath)
        assertNotNull(failed.resultSerial)
        assertEquals(failed.resultSerial, processor.prepare(input.captureId).resultSerial)
        assertTrue(repo.pendingCaptures("owner").isEmpty())
    }

    @Test fun galleryCopyMatchesFinalPngAndRejectsChangedFile() = runBlocking {
        org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT >= 29)
        val input = save()
        ResultImageProcessor(context, db).prepare(input.captureId)
        val result = repo.captureResultOf(input.captureId)!!
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val selection = "${MediaStore.Images.Media.DISPLAY_NAME} = ?"
        val args = arrayOf("${result.resultSerial}.png")
        try {
            ResultGalleryExporter.save(context, result)
            app.contentResolver.query(collection, arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.IS_PENDING), selection, args, null)!!.use {
                assertTrue(it.moveToFirst())
                assertEquals(0, it.getInt(1))
                val uri = android.content.ContentUris.withAppendedId(collection, it.getLong(0))
                assertEquals(result.resultSha256, app.contentResolver.openInputStream(uri)!!.use(IntegrityHasher::sha256))
            }
            File(result.resultImagePath!!).appendText("tampered")
            try { ResultGalleryExporter.save(context, result); fail("Modified file exported") }
            catch (_: IllegalStateException) { }
            app.contentResolver.query(collection, arrayOf(MediaStore.Images.Media._ID), selection, args, null)!!.use {
                assertEquals(1, it.count)
            }
        } finally { app.contentResolver.delete(collection, selection, args) }
    }

    @Test fun frozenUploadSurvivesDatabaseReopenAndManualRetry() = runBlocking<Unit> {
        val input = save()
        val ready = ResultImageProcessor(context, db).prepare(input.captureId)
        val name = "snapshot-restart-${UUID.randomUUID()}.db"
        val snapshot = "{\"raw_json\":\"{ \\\"value\\\": null }\",\"person\":\"검사 대상자\"}"
        val stored = ready.copy(personId = null, uploadSnapshot = snapshot, syncStatus = SyncStatus.ACTION_REQUIRED)
        var disk = Room.databaseBuilder(app, Mark1Database::class.java, name).build()
        try {
            disk.captureDao().upsert(stored)
            disk.close()
            disk = Room.databaseBuilder(app, Mark1Database::class.java, name).build()
            assertEquals(1, disk.captureDao().requeueActionRequired(stored.captureId))
            val restored = requireNotNull(disk.captureDao().findById(stored.captureId))
            assertEquals(snapshot, restored.uploadSnapshot)
            assertEquals(ready.uploadId, restored.uploadId)
            assertEquals(ready.resultSerial, restored.resultSerial)
            assertEquals(SyncStatus.UPLOAD_PENDING, restored.syncStatus)
            ResultImageProcessor.verifiedFile(restored.localImagePath, restored.imageSha256)
            ResultImageProcessor.verifiedFile(restored.resultImagePath, restored.resultSha256)
        } finally { disk.close(); app.deleteDatabase(name) }
    }

    @Test fun migrationFromActualV5SchemaPreservesLegacyExam() = runBlocking { checkMigration(5) }
    @Test fun migrationFromActualV6SchemaPreservesReceivedOriginalAndResult() = runBlocking { checkMigration(6) }

    @Test fun migrationFromActualV7SchemaPreservesInFlightData() = runBlocking { checkMigration(7) }

    @Test fun migrationFromV9PreservesLegacyExamWithoutInventingLanes() = runBlocking { checkMigration(9) }

    @Test fun migrationFromV10KeepsEncryptedInputAndLegacyExamTogether() = runBlocking { checkMigration(10) }

    private suspend fun checkMigration(version: Int) {
        val name = "migration-test-${UUID.randomUUID()}.db"
        val path = app.getDatabasePath(name).apply { parentFile!!.mkdirs() }
        val schema = JSONObject(instrumentation.context.assets.open("com.cosmasbio.mark1.data.local.Mark1Database/$version.json")
            .bufferedReader().use { it.readText() }).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(path, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.getJSONArray("indices")
                for (j in 0 until indices.length()) old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                if (table == "captures" || table == "analysis_results") {
                    val values = ContentValues()
                    val fields = entity.getJSONArray("fields")
                    for (j in 0 until fields.length()) {
                        val field = fields.getJSONObject(j)
                        if (field.getBoolean("notNull")) {
                            if (field.getString("affinity") == "TEXT") values.put(field.getString("columnName"), "")
                            else values.put(field.getString("columnName"), 0)
                        }
                    }
                    values.put("captureId", "legacy-id")
                    if (table == "captures") {
                        values.put("syncStatus", "UPLOAD_PENDING")
                        if (version >= 7) values.put("imageRole", "ORIGINAL")
                        values.put("uploadId", "old-upload")
                        if (version >= 8) values.put("uploadSnapshot", "{\"frozen\":true}")
                        values.put("ownerUserId", "owner")
                        values.put("imageSynced", 1)
                        if (version >= 6) {
                            values.put("resultStatus", "READY")
                            values.put("resultSerial", "preserved-serial")
                            values.put("resultImagePath", "preserved-result.png")
                            values.put("resultSha256", "preserved-hash")
                        }
                    } else values.put("analysisId", "old-analysis")
                    old.insertOrThrow(table, null, values)
                }
            }
            if (version == 10) {
                val protection = com.cosmasbio.mark1.data.reading.ProtectedReadingStore(app)
                val bytes = byteArrayOf(42, 17)
                old.execSQL("""INSERT INTO reader_inputs (captureId,kitKey,signedQr,imageSha256,imageFormat,
                    width,height,byteCount,receivedAt,command,authenticity,quantitationHold,personId,ownerUserId,readerModel)
                    VALUES ('old-s0','old-key',?,?,'JPEG',20,20,2,123,'IMG_TRANS_CROP','PENDING_SERVER',
                    'LOSSY_JPEG',NULL,'owner','legacy-reader')""",
                    arrayOf(protection.sealInput("old-s0", "qr", "stored-wire".encodeToByteArray()),
                        IntegrityHasher.sha256(bytes.inputStream())))
                old.execSQL("INSERT INTO reader_input_chunks VALUES ('old-s0',0,?)",
                    arrayOf(protection.sealInput("old-s0", "frame/0", bytes)))
            }
            old.version = version
        }
        val migrated = Room.databaseBuilder(app, Mark1Database::class.java, name)
            .addMigrations(Mark1Database.MIGRATION_5_6, Mark1Database.MIGRATION_6_7, Mark1Database.MIGRATION_7_8, Mark1Database.MIGRATION_8_9, Mark1Database.MIGRATION_9_10, Mark1Database.MIGRATION_10_11).build()
        try {
            val capture = migrated.captureDao().findById("legacy-id")!! // Opens + validates the current schema.
            assertEquals(if (version == 5) ResultStatus.LEGACY else ResultStatus.READY, capture.resultStatus)
            assertEquals("ORIGINAL", capture.imageRole)
            assertNull(capture.sourceImageSha256)
            assertNull(capture.sourceCleanupPath)
            assertEquals("old-upload", capture.uploadId)
            assertEquals(if (version >= 8) "{\"frozen\":true}" else "", capture.uploadSnapshot)
            assertTrue(capture.imageSynced)
            if (version == 5) assertNull(capture.resultSerial) else {
                assertEquals("preserved-serial", capture.resultSerial)
                assertEquals("preserved-result.png", capture.resultImagePath)
                assertEquals("preserved-hash", capture.resultSha256)
            }
            assertEquals("old-analysis", migrated.analysisDao().findByCaptureId("legacy-id")!!.analysisId)
            assertNull(migrated.localReadingDao().latest("legacy-id"))
            val exams = ExamRepository(migrated).storedExamIndex(null, "owner")
            assertEquals("LEGACY", exams.single { it.captureId == "legacy-id" }.source)
            assertTrue(exams.all { it.revision == null })
            if (version == 10) {
                assertEquals("READER", exams.single { it.captureId == "old-s0" }.source)
                val store = com.cosmasbio.mark1.data.input.ReaderInputStore(app, migrated)
                val input = migrated.readerInputDao().byId("old-s0")!!
                val receipt = store.receipt(input, com.cosmasbio.mark1.analyzer.IvdAnalyzerRepository())
                assertEquals(123L, input.receivedAt)
                assertArrayEquals(byteArrayOf(42, 17), store.original(input.captureId))
                assertEquals(com.cosmasbio.mark1.data.reading.ExamPlace.State.NOT_RECORDED, receipt.saved.place.state)
                assertTrue(migrated.localReadingDao().lanes(input.captureId, 1).isEmpty())
                assertEquals(1, ExamRepository(migrated).storedExamIndex(null, "owner").first { it.source == "READER" }.revision)
                assertTrue(ExamRepository(migrated).storedExamIndex(null, "another-owner").isEmpty())
            }
            assertEquals(if (version == 5) 1 else 0, migrated.captureDao().findPendingSync("owner").size)
        } finally { migrated.close(); app.deleteDatabase(name) }
    }
}
