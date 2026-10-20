package com.cosmasbio.mark1.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.cosmasbio.mark1.model.ExamHistoryRow
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(account: AccountEntity)

    @Query("SELECT * FROM accounts WHERE email = :email LIMIT 1")
    suspend fun findByEmail(email: String): AccountEntity?

    @Query("UPDATE accounts SET lastLoginAt = :now WHERE accountId = :accountId")
    suspend fun updateLastLogin(accountId: String, now: Long)

    /** 서버가 인정한 새 비밀번호로 로컬 해시를 맞춘다. */
    @Query(
        "UPDATE accounts SET passwordHash = :hash, passwordSalt = :salt, passwordIterations = :iterations, " +
            "lastLoginAt = :now WHERE accountId = :accountId"
    )
    suspend fun updatePassword(accountId: String, hash: String, salt: String, iterations: Int, now: Long)

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int
}

/** [PersonDao.observeAll] 결과 한 줄: 대상자 + 그 사람의 검사 횟수. */
data class PersonListRow(
    @Embedded val person: PersonEntity,
    val captureCount: Int,
)

@Dao
interface PersonDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(person: PersonEntity)

    /** 등록된 대상자 전체(최근 등록순)와 각자의 검사 횟수. 대상자 선택 화면이 구독한다. */
    @Query(
        "SELECT p.*, (SELECT COUNT(*) FROM captures c WHERE c.personId = p.personId) AS captureCount " +
            "FROM persons p ORDER BY p.createdAt DESC"
    )
    fun observeAll(): Flow<List<PersonListRow>>

    /** 아직 서버로 보내지 못한(전송 대기·실패) 검사 수. 이 사람을 지우면 그 검사가 대상자 없이 올라가므로 센다. */
    @Query(
        "SELECT COUNT(*) FROM captures WHERE personId = :personId " +
            "AND syncStatus IN ('LOCAL', 'UPLOAD_PENDING', 'UPLOADING', 'FAILED')"
    )
    suspend fun countUnsentCaptures(personId: String): Int

    // captures.personId 는 ON DELETE SET NULL 이라 검사 기록은 남고 대상자 연결만 끊어진다.
    @Query("DELETE FROM persons WHERE personId = :personId")
    suspend fun delete(personId: String)

    @Query("SELECT * FROM persons WHERE personId = :personId")
    suspend fun findById(personId: String): PersonEntity?

    @Query("SELECT * FROM persons WHERE name = :name AND dateOfBirth = :dateOfBirth LIMIT 1")
    suspend fun findByNameAndBirth(name: String, dateOfBirth: String): PersonEntity?

    // upsert(REPLACE)는 같은 personId로 충돌할 때 내부적으로 delete+insert를 하기 때문에,
    // captures.personId(ON DELETE SET NULL)가 끊어질 수 있다. 기존 인물 수정은 반드시 이 UPDATE로 한다.
    @Query(
        "UPDATE persons SET name = :name, dateOfBirth = :dateOfBirth, email = :email, " +
            "phoneNumber = :phoneNumber, organization = :organization WHERE personId = :personId"
    )
    suspend fun update(
        personId: String,
        name: String,
        dateOfBirth: String,
        email: String,
        phoneNumber: String,
        organization: String,
    )
}

@Dao
interface CaptureDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(capture: CaptureEntity)

    @Query("SELECT * FROM captures WHERE captureId = :captureId")
    suspend fun findById(captureId: String): CaptureEntity?

    /**
     * 전송 단계 상태를 갱신한다. REPLACE 로 다시 넣으면 검사 행이 지워지면서 분석 결과가
     * CASCADE 로 함께 지워지므로, 갱신에는 반드시 UPDATE 를 쓴다.
     */
    @androidx.room.Update
    suspend fun update(capture: CaptureEntity)

    /**
     * 자동으로 보낼 대상. UPLOADING 은 앱이 전송 도중 종료돼 남은 상태이므로 다시 이어서 보낸다
     * (전송 작업은 하나만 실행되므로 동시에 전송 중인 건은 없다).
     * ACTION_REQUIRED / REVIEW_RECEIVED / CONFLICT 는 자동 재시도하지 않는다.
     */
    @Query(
        "SELECT * FROM captures WHERE syncStatus IN ('LOCAL', 'UPLOAD_PENDING', 'UPLOADING', 'FAILED') " +
            "AND (ownerUserId = :userId OR ownerUserId IS NULL) ORDER BY capturedAt ASC"
    )
    suspend fun findPendingSync(userId: String): List<CaptureEntity>

    @Query("UPDATE captures SET syncStatus = :status, syncError = :error, updatedAt = :now WHERE captureId = :captureId")
    suspend fun updateSyncStatus(
        captureId: String,
        status: SyncStatus,
        error: String? = null,
        now: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE captures SET syncStatus = 'SYNCED', remoteImageKey = :remoteImageKey, " +
            "syncError = NULL, updatedAt = :now WHERE captureId = :captureId"
    )
    suspend fun markSynced(
        captureId: String,
        remoteImageKey: String?,
        now: Long = System.currentTimeMillis(),
    )

    /**
     * 사용자 조치가 필요해 멈춘 검사를 다시 전송 대기로 돌린다. `uploadId` 와 단계별 접수 상태는 그대로 두어
     * 같은 묶음으로 이어서 보낸다. 충돌(CONFLICT) · 검토 접수(REVIEW_RECEIVED)는 사용자가 되돌릴 수 없다.
     */
    @Query(
        "UPDATE captures SET syncStatus = 'UPLOAD_PENDING', syncError = NULL, lastHttpStatus = NULL, " +
            "updatedAt = :now WHERE captureId = :captureId AND syncStatus = 'ACTION_REQUIRED'"
    )
    suspend fun requeueActionRequired(captureId: String, now: Long = System.currentTimeMillis()): Int

    @Query("SELECT COUNT(*) FROM captures WHERE syncStatus != 'SYNCED'")
    suspend fun countUnsynced(): Int

    /** 검사 이력 화면에서 대상자 정보를 새로 등록/매칭한 뒤, 해당 촬영을 그 인물과 연결한다. */
    @Query("UPDATE captures SET personId = :personId, updatedAt = :now WHERE captureId = :captureId")
    suspend fun updatePersonLink(
        captureId: String,
        personId: String?,
        now: Long = System.currentTimeMillis(),
    )

    @Query(
        "SELECT c.captureId AS captureId, " +
            "c.personId AS personId, " +
            "COALESCE(p.name, '') AS personName, " +
            "COALESCE(p.organization, '') AS organization, " +
            "COALESCE(a.testType, '') AS diagnosisType, " +
            "COALESCE(a.testInfo, '') AS diagnosisItems, " +
            "c.capturedAt AS capturedAt, " +
            "COALESCE(a.tDetected, 0) AS positive, " +
            "c.syncStatus AS syncStatus, " +
            "c.interpretationStatus AS interpretationStatus " +
            "FROM captures c " +
            "LEFT JOIN persons p ON c.personId = p.personId " +
            "LEFT JOIN analysis_results a ON a.captureId = c.captureId " +
            "ORDER BY c.capturedAt DESC"
    )
    fun observeExamHistory(): Flow<List<ExamHistoryRow>>
}

@Dao
interface AnalysisDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(analysis: AnalysisEntity)

    @Query("SELECT * FROM analysis_results WHERE captureId = :captureId")
    suspend fun findByCaptureId(captureId: String): AnalysisEntity?
}
