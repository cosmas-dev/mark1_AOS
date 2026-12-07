package com.cosmasbio.mark1.data.integrity

import android.content.Context
import androidx.room.withTransaction
import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.data.local.CaptureEntity
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.local.ResultStatus
import com.cosmasbio.mark1.data.local.SerialCounterEntity
import com.cosmasbio.mark1.data.sync.utcMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

class ResultImageProcessor(private val context: Context, private val db: Mark1Database) {
    /** Serialize file generation across processor instances in this app process. */
    suspend fun prepare(captureId: String): CaptureEntity = withContext(Dispatchers.IO) {
        generationLock.withLock {
            var capture = requireNotNull(db.captureDao().findById(captureId))
            if (capture.resultStatus == ResultStatus.LEGACY) return@withLock capture
            if (capture.resultStatus == ResultStatus.READY) {
                val error = try {
                    verifiedFile(capture.resultImagePath, capture.resultSha256)
                    if (capture.imageRole == "ORIGINAL") verifiedFile(capture.localImagePath, capture.imageSha256)
                    null
                } catch (e: Exception) { e.message ?: "Result file unavailable" }
                db.captureDao().recordResultFileError(captureId, error)
                return@withLock requireNotNull(db.captureDao().findById(captureId))
            }

            var temporary: File? = null
            try {
                UUID.fromString(captureId) // The capture ID also becomes a filename.
                val source = verifiedFile(capture.localImagePath, capture.imageSha256)
                capture = reserve(captureId)
                val canonical = requireNotNull(capture.payloadCanonical)
                val payloadHash = requireNotNull(capture.payloadHash)
                check(IntegrityHasher.sha256(canonical) == payloadHash) { "Payload hash mismatch" }
                val payload = ResultPayload.decode(canonical)
                check(payload.schemaVersion == 2 && payload.captureId == captureId &&
                    payload.resultSerial == capture.resultSerial && payload.sourceImageSha256 == capture.imageSha256)
                val directory = File(context.filesDir, "results").apply { mkdirs() }
                val target = File(directory, "${captureId}_result.png")
                temporary = File(directory, "${captureId}_result.tmp")
                ResultWatermarker().render(source, temporary, payload, payloadHash)
                currentCoroutineContext().ensureActive()
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                val hash = IntegrityHasher.sha256(target)
                currentCoroutineContext().ensureActive()
                check(db.captureDao().completeResult(captureId, payload.resultSerial, target.path, hash) == 1) {
                    "Result state changed during generation"
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                db.captureDao().failResult(captureId, (e.message ?: "Result generation failed").take(300))
            } catch (e: OutOfMemoryError) {
                db.captureDao().failResult(captureId, "Insufficient memory to create result image")
            } finally {
                temporary?.delete()
            }
            requireNotNull(db.captureDao().findById(captureId))
        }
    }

    private suspend fun reserve(captureId: String): CaptureEntity {
        return db.withTransaction {
            val capture = requireNotNull(db.captureDao().findById(captureId))
            if (capture.resultSerial != null) return@withTransaction capture
            val uploadId = capture.uploadId ?: UUID.randomUUID().toString()
            val issuer = InstallationIssuer.load(context)
            check(capture.resultStatus == ResultStatus.PENDING || capture.resultStatus == ResultStatus.FAILED)
            val analysis = requireNotNull(db.analysisDao().findByCaptureId(captureId)) { "Analysis is missing" }
            val sequence = ResultSerialGenerator.next(db.serialCounterDao().find(issuer)?.lastSequence ?: 0)
            val serial = ResultSerialGenerator.serial(issuer, sequence)
            val zone = ZoneId.systemDefault()
            val payload = ResultPayload(
                appVersion = BuildConfig.VERSION_NAME,
                captureId = captureId, uploadId = uploadId, issuerId = issuer, resultSequence = sequence, resultSerial = serial,
                capturedAtUtc = utcMillis(capture.capturedAt), resultCreatedAtUtc = utcMillis(System.currentTimeMillis()),
                displayTimeZone = zone.id,
                displayTimeText = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX", Locale.ROOT)
                    .withZone(zone).format(Instant.ofEpochMilli(capture.capturedAt)),
                sourceImageSha256 = capture.imageSha256, localDeviceLabel = capture.deviceId,
                localTestType = analysis.testType, channelName = analysis.channelName.ifBlank { null },
                cPosition = analysis.cPosition, tPosition = analysis.tPosition,
                tDetected = analysis.tDetected,
                tWeak = analysis.tWeak,
                h1SplitValid = analysis.h1SplitValid,
            ).canonical()
            db.captureDao().update(capture.copy(uploadId = uploadId))
            db.serialCounterDao().save(SerialCounterEntity(issuer, sequence))
            check(db.captureDao().reserveResult(captureId, issuer, sequence, serial, payload, IntegrityHasher.sha256(payload)) == 1)
            requireNotNull(db.captureDao().findById(captureId))
        }
    }

    companion object {
        private val generationLock = Mutex()
        fun verifiedFile(path: String?, expectedHash: String?): File {
            require(!path.isNullOrBlank() && !expectedHash.isNullOrBlank()) { "Result file is not ready" }
            val file = File(path)
            check(file.isFile && file.length() > 0) { "Image file is missing" }
            check(IntegrityHasher.sha256(file) == expectedHash) { "Image file hash mismatch" }
            return file
        }
    }
}
