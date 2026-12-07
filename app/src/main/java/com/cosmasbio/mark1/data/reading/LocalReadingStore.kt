package com.cosmasbio.mark1.data.reading

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Query
import androidx.room.withTransaction
import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.analyzer.LaneMeasurement
import com.cosmasbio.mark1.analyzer.PHOTOMETRY_METHOD_VERSION
import com.cosmasbio.mark1.analyzer.PhotometryResult
import com.cosmasbio.mark1.data.input.KitInputReceipt
import com.cosmasbio.mark1.data.input.ReaderInput
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.data.local.Mark1Database
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "local_readings", primaryKeys = ["captureId", "revision"],
    indices = [Index(value = ["captureId", "runKey"], unique = true)],
    foreignKeys = [ForeignKey(entity = ReaderInput::class, parentColumns = ["captureId"],
        childColumns = ["captureId"], onDelete = ForeignKey.CASCADE)])
data class LocalReadingRow(
    val captureId: String, val revision: Int, val runKey: String, val envelope: ByteArray,
    val transferState: String = "LOCAL_ONLY",
)

@Entity(tableName = "local_reading_lanes", primaryKeys = ["captureId", "revision", "slot"],
    foreignKeys = [ForeignKey(entity = LocalReadingRow::class, parentColumns = ["captureId", "revision"],
        childColumns = ["captureId", "revision"], onDelete = ForeignKey.CASCADE)])
data class LocalLaneRow(val captureId: String, val revision: Int, val slot: Int, val envelope: ByteArray)

data class StoredExamIndex(val captureId: String, val source: String, val capturedAt: Long, val revision: Int?)

@Dao
interface LocalReadingDao {
    @Insert suspend fun insert(row: LocalReadingRow)
    @Insert suspend fun insert(rows: List<LocalLaneRow>)
    @Query("SELECT * FROM local_readings WHERE captureId = :id ORDER BY revision DESC LIMIT 1")
    suspend fun latest(id: String): LocalReadingRow?
    @Query("SELECT * FROM local_readings WHERE captureId = :id AND runKey = :key")
    suspend fun byRun(id: String, key: String): LocalReadingRow?
    @Query("SELECT * FROM local_readings WHERE captureId = :id AND revision = :revision")
    suspend fun byRevision(id: String, revision: Int): LocalReadingRow?
    @Query("SELECT * FROM local_reading_lanes WHERE captureId = :id AND revision = :revision ORDER BY slot")
    suspend fun lanes(id: String, revision: Int): List<LocalLaneRow>
    @Query("""
        SELECT captureId, 'LEGACY' AS source, capturedAt, NULL AS revision FROM captures
        WHERE :includeLegacy AND personId IS :person AND ownerUserId IS :owner
        UNION ALL
        SELECT i.captureId, 'READER' AS source, i.receivedAt AS capturedAt,
            (SELECT MAX(r.revision) FROM local_readings r WHERE r.captureId=i.captureId) AS revision
        FROM reader_inputs i WHERE i.personId IS :person AND i.ownerUserId IS :owner
        ORDER BY capturedAt DESC, captureId, source
    """)
    suspend fun examIndex(person: String?, owner: String?, includeLegacy: Boolean = true): List<StoredExamIndex>
}

@Serializable
internal data class ExamPlace(
    val state: State, val latitude: Double? = null, val longitude: Double? = null,
    val accuracyMeters: Float? = null, val fixTime: Long? = null,
) {
    enum class State { CAPTURED, PERMISSION, DISABLED, UNAVAILABLE, NOT_RECORDED }
    init {
        if (state == State.CAPTURED) {
            require(latitude != null && latitude in -90.0..90.0 && longitude != null && longitude in -180.0..180.0)
            require(fixTime != null && (accuracyMeters == null || accuracyMeters.isFinite() && accuracyMeters >= 0))
        } else require(latitude == null && longitude == null && accuracyMeters == null && fixTime == null)
    }
}

@Serializable
internal data class ReadingRun(
    val method: String = PHOTOMETRY_METHOD_VERSION, val appVersion: String = BuildConfig.VERSION_NAME,
    val appBuild: Int = BuildConfig.VERSION_CODE, val alignment: String?, val calibration: String?,
    val model: String? = null, val policy: String? = null,
)

internal enum class LocalReadingStatus { HELD, LOCAL_PROVISIONAL }

@Serializable
internal data class ReadingHeader(
    val captureId: String, val sourceSha256: String, val receivedAt: Long, val evaluatedAt: Long,
    val run: ReadingRun, val status: LocalReadingStatus, val laneCount: Int, val photometry: PhotometryResult,
)

internal data class SavedReading(
    val revision: Int, val evaluatedAt: Long, val run: ReadingRun, val status: LocalReadingStatus, val transferState: String,
    val place: ExamPlace,
)

internal class LocalReadingStore(private val db: Mark1Database, private val protection: ProtectedReadingStore) {
    private val dao = db.localReadingDao()
    private val json = Json { encodeDefaults = true }

    private inline fun <reified T> seal(id: String, field: String, value: T) =
        protection.sealInput(id, field, json.encodeToString(value).encodeToByteArray())
    private inline fun <reified T> open(id: String, field: String, bytes: ByteArray): T =
        json.decodeFromString(protection.openInput(id, field, bytes).decodeToString())

    fun sealPlace(id: String, place: ExamPlace) = seal(id, "exam-place/1", place)

    private suspend fun restore(input: ReaderInput, row: LocalReadingRow): KitInputReceipt {
        val id = input.captureId
        val field = "reading/1/${row.revision}"
        val head = open<ReadingHeader>(id, field, row.envelope)
        check(head.captureId == id && head.sourceSha256 == input.imageSha256 && head.receivedAt == input.receivedAt)
        check(row.runKey == IntegrityHasher.sha256(json.encodeToString(head.run)))
        val rows = dao.lanes(id, row.revision)
        check(rows.size == head.laneCount)
        val result = when (val result = head.photometry) {
            is PhotometryResult.Held -> result.also { check(rows.isEmpty()) }
            is PhotometryResult.Measured -> {
                check(rows.size == 2 && result.lanes.isEmpty())
                val lanes = rows.mapIndexed { index, lane ->
                    check(index == lane.slot)
                    open<LaneMeasurement>(id, "$field/lane/$index", lane.envelope)
                }
                check(lanes.map { it.lane }.toSet() == setOf("L1", "L2"))
                result.copy(lanes = lanes)
            }
        }
        val place = input.examPlace?.let { open<ExamPlace>(id, "exam-place/1", it) }
            ?: ExamPlace(ExamPlace.State.NOT_RECORDED)
        return KitInputReceipt(input, result, SavedReading(row.revision, head.evaluatedAt, head.run, head.status, row.transferState, place))
    }

    suspend fun byRevision(input: ReaderInput, revision: Int): KitInputReceipt? = db.withTransaction {
        dao.byRevision(input.captureId, revision)?.let { restore(input, it) }
    }

    suspend fun readOrMeasure(
        input: ReaderInput, run: ReadingRun, compute: suspend () -> PhotometryResult,
    ): KitInputReceipt {
        val id = input.captureId
        val key = IntegrityHasher.sha256(json.encodeToString(run))
        // Ordinary receipt lookup returns the frozen result, even after an app update.
        suspend fun existing() = if (run.alignment == null && run.calibration == null) dao.latest(id)
            else dao.byRun(id, key)
        db.withTransaction { existing()?.let { restore(input, it) } }?.let { return it }
        val result = compute()
        val evaluatedAt = System.currentTimeMillis()
        return db.withTransaction {
            existing()?.let { return@withTransaction restore(input, it) }
            val revision = (dao.latest(id)?.revision ?: 0) + 1
            val field = "reading/1/$revision"
            val lanes = (result as? PhotometryResult.Measured)?.lanes.orEmpty()
            val summary = if (result is PhotometryResult.Measured) {
                require(result.captureId == id && result.sourceSha256 == input.imageSha256 &&
                    result.methodVersion == run.method && result.calibrationVersion == run.calibration &&
                    result.alignmentVersion == run.alignment)
                require(lanes.size == 2 && lanes.map { it.lane }.toSet() == setOf("L1", "L2"))
                result.copy(lanes = emptyList())
            } else result
            val status = if (result is PhotometryResult.Measured) LocalReadingStatus.LOCAL_PROVISIONAL else LocalReadingStatus.HELD
            val head = ReadingHeader(id, input.imageSha256, input.receivedAt, evaluatedAt, run, status, lanes.size, summary)
            val row = LocalReadingRow(id, revision, key, seal(id, field, head))
            dao.insert(row)
            dao.insert(lanes.mapIndexed { index, lane ->
                LocalLaneRow(id, revision, index, seal(id, "$field/lane/$index", lane))
            })
            restore(input, row)
        }
    }
}
