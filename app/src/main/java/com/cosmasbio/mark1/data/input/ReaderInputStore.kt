package com.cosmasbio.mark1.data.input

import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.analyzer.IvdAnalyzerRepository
import com.cosmasbio.mark1.analyzer.KitAlignmentProfile
import com.cosmasbio.mark1.analyzer.PhotometryCalibration
import com.cosmasbio.mark1.analyzer.PhotometryResult
import android.content.Context
import android.graphics.BitmapFactory
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.withTransaction
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.reading.ProtectedReadingStore
import com.cosmasbio.mark1.data.reading.ExamPlace
import com.cosmasbio.mark1.data.reading.LocalReadingStore
import com.cosmasbio.mark1.data.reading.ReadingRun
import com.cosmasbio.mark1.data.reading.SavedReading
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate

@Entity(tableName = "reader_inputs", indices = [Index(value = ["kitKey"], unique = true)])
data class ReaderInput(
    @PrimaryKey val captureId: String, val kitKey: String, val signedQr: ByteArray,
    val imageSha256: String, val imageFormat: String, val width: Int, val height: Int,
    val byteCount: Int, val receivedAt: Long, val command: String, val authenticity: String,
    val quantitationHold: String, val personId: String?, val ownerUserId: String?, val readerModel: String,
    val examPlace: ByteArray? = null,
)

@Entity(tableName = "reader_input_chunks", primaryKeys = ["captureId", "part"],
    foreignKeys = [ForeignKey(entity = ReaderInput::class, parentColumns = ["captureId"],
        childColumns = ["captureId"], onDelete = ForeignKey.CASCADE)])
data class ReaderInputChunk(val captureId: String, val part: Int, val ciphertext: ByteArray)

@Dao
interface ReaderInputDao {
    @Insert suspend fun insert(input: ReaderInput)
    @Insert suspend fun insert(chunk: ReaderInputChunk)
    @Query("SELECT * FROM reader_inputs WHERE captureId = :id") suspend fun byId(id: String): ReaderInput?
    @Query("SELECT captureId FROM reader_inputs WHERE kitKey = :key") suspend fun owner(key: String): String?
    @Query("SELECT ciphertext FROM reader_input_chunks WHERE captureId = :id AND part = :part")
    suspend fun chunk(id: String, part: Int): ByteArray
}

internal data class KitInputReceipt(val input: ReaderInput, val photometry: PhotometryResult, val saved: SavedReading)

internal fun interface ReadingReceiptObserver {
    fun onLocalReceipt(receipt: KitInputReceipt)
}

internal class ReaderInputStore(context: Context, private val db: Mark1Database) {
    private val protection = ProtectedReadingStore(context)
    private val observer = context.applicationContext as? ReadingReceiptObserver
    private val readings = LocalReadingStore(db, protection)
    private val dao = db.readerInputDao()
    private fun kitKey(kit: KitQr) = IntegrityHasher.sha256("test-f0/${kit.lot}/${kit.serial}")

    suspend fun checkAvailable(id: String, kit: KitQr) {
        if (dao.owner(kitKey(kit))?.let { it != id } == true)
            throw KitInputException(KitInputException.Reason.DUPLICATE)
    }

    suspend fun capture(
        id: String, kit: KitQr, personId: String?, ownerUserId: String?, readerModel: String,
        locate: suspend () -> ExamPlace = { ExamPlace(ExamPlace.State.NOT_RECORDED) },
        receive: suspend () -> ByteArray,
    ): ReaderInput {
        val key = kitKey(kit)
        // A retry after a committed insert returns the original acquisition, even after expiry.
        fun verify(row: ReaderInput): ReaderInput {
            check(row.personId == personId && row.ownerUserId == ownerUserId)
            check(row.kitKey == key && protection.openInput(id, "qr", row.signedQr).decodeToString() == kit.wire)
            return row
        }
        dao.byId(id)?.let { return verify(it) }
        if (kit.expires < LocalDate.now()) throw KitInputException(KitInputException.Reason.EXPIRED)
        checkAvailable(id, kit)
        val (image, receivedAt, place) = coroutineScope {
            val location = async { locate() }
            val frame = receive()
            Triple(frame, System.currentTimeMillis(), location.await())
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, options)
        val format = when (options.outMimeType) {
            "image/png" -> "PNG"
            "image/jpeg" -> "JPEG"
            else -> throw KitInputException(KitInputException.Reason.IMAGE)
        }
        if (options.outWidth <= 0 || options.outHeight <= 0) throw KitInputException(KitInputException.Reason.IMAGE)
        val sha = IntegrityHasher.sha256(image.inputStream())
        return db.withTransaction {
            dao.byId(id)?.let { return@withTransaction verify(it) }
            checkAvailable(id, kit)
            val input = ReaderInput(id, key, protection.sealInput(id, "qr", kit.wire.encodeToByteArray()),
                sha, format, options.outWidth, options.outHeight, image.size, receivedAt,
                "IMG_TRANS_CROP", "PENDING_SERVER", if (format == "JPEG") "LOSSY_JPEG" else "UNVERIFIED_CROP",
                personId, ownerUserId, readerModel, readings.sealPlace(id, place))
            dao.insert(input)
            // Bounded rows fit the Android SQLite cursor window. All chunks commit with the QR.
            for (offset in image.indices step CHUNK_SIZE) {
                val part = offset / CHUNK_SIZE
                val plain = image.copyOfRange(offset, minOf(offset + CHUNK_SIZE, image.size))
                dao.insert(ReaderInputChunk(id, part, protection.sealInput(id, "frame/$part", plain)))
            }
            input
        }
    }

    suspend fun receipt(
        input: ReaderInput, analyzer: IvdAnalyzerRepository,
        alignmentProfile: KitAlignmentProfile? = null, calibration: PhotometryCalibration? = null,
    ): KitInputReceipt {
        val run = ReadingRun(alignment = alignmentProfile?.version, calibration = calibration?.version)
        return readings.readOrMeasure(input, run) {
            analyzer.measureKit(input, capturedKit = {
                val wire = protection.openInput(input.captureId, "qr", input.signedQr).decodeToString()
                KitQr.decodeCaptured(wire, BuildConfig.DEBUG).also { check(kitKey(it) == input.kitKey) }
            }, alignmentProfile = alignmentProfile, calibration = calibration) { original(input.captureId) }
        }.also { observer?.onLocalReceipt(it) }
    }

    suspend fun savedRevision(id: String, revision: Int, person: String?, owner: String?): KitInputReceipt? {
        val input = dao.byId(id)?.takeIf { it.personId == person && it.ownerUserId == owner } ?: return null
        return readings.byRevision(input, revision)
    }

    suspend fun original(id: String): ByteArray = db.withTransaction {
        val input = requireNotNull(dao.byId(id))
        val result = ByteArray(input.byteCount)
        for (offset in result.indices step CHUNK_SIZE) {
            val part = offset / CHUNK_SIZE
            val bytes = protection.openInput(id, "frame/$part", dao.chunk(id, part))
            check(bytes.size == minOf(CHUNK_SIZE, result.size - offset))
            bytes.copyInto(result, offset)
        }
        check(IntegrityHasher.sha256(result.inputStream()) == input.imageSha256)
        result
    }

    companion object { private const val CHUNK_SIZE = 256 * 1024 }
}
