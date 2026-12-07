package com.cosmasbio.mark1.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 서버 전송 상태.
 * 촬영/분석 완료 즉시 Room 에 먼저 저장되므로,
 * 네트워크 장애나 앱 종료가 있어도 현장 데이터는 유실되지 않는다.
 */
enum class SyncStatus {
    LOCAL,           // 로컬 저장만 완료
    UPLOAD_PENDING,  // 전송 대기(WorkManager 예약됨)
    UPLOADING,       // 전송 중(앱이 도중에 종료되면 이 상태로 남아 다음 실행 때 이어서 전송한다)
    SYNCED,          // 서버가 한 묶음의 전송 완료를 확인함 (웹 검사 등록·판독 완료가 아니다)
    FAILED,          // 일시 오류(네트워크·429·5xx 등). 자동으로 다시 시도한다
    ACTION_REQUIRED, // 사용자 조치 필요(400/403/404/413/415 등 영구 실패). 자동 재시도하지 않는다
    REVIEW_RECEIVED, // 서버가 검토 대상으로 접수함(202 review_required). 성공 완료도 실패도 아니다
    CONFLICT,        // 같은 upload 에 다른 내용이 있어 서버가 충돌로 응답함(409). 원본을 보존하고 새 ID 로 우회하지 않는다
}

/**
 * 로그인 계정.
 *
 * 비밀번호는 평문으로 저장하지 않고, 계정마다 다른 salt 로 PBKDF2 해싱한 값만 보관한다.
 * (해시 생성/검증은 [com.cosmasbio.mark1.data.auth.PasswordHasher] 참고)
 */
@Entity(
    tableName = "accounts",
    indices = [Index("email", unique = true)],
)
data class AccountEntity(
    @PrimaryKey val accountId: String,
    /** 대소문자 구분 없이 조회하기 위해 소문자로 정규화해 저장한다. */
    val email: String,
    val displayName: String,
    val passwordHash: String,
    val passwordSalt: String,
    val passwordIterations: Int,
    val createdAt: Long,
    val lastLoginAt: Long? = null,
)

@Entity(tableName = "persons")
data class PersonEntity(
    @PrimaryKey val personId: String,
    val name: String,
    val dateOfBirth: String,
    val email: String,
    val phoneNumber: String,
    val organization: String,
    val createdAt: Long,
    @androidx.room.Embedded(prefix = "registration_")
    val registrationLocation: com.cosmasbio.mark1.model.RegistrationLocation? = null,
)

@Entity(
    tableName = "captures",
    foreignKeys = [
        ForeignKey(
            entity = PersonEntity::class,
            parentColumns = ["personId"],
            childColumns = ["personId"],
            onDelete = ForeignKey.SET_NULL,
        )
    ],
    indices = [Index("personId"), Index("syncStatus"), Index("capturedAt"),
        Index("resultSerial", unique = true), Index(value = ["resultIssuerId", "resultSequence"], unique = true)],
)
data class CaptureEntity(
    @PrimaryKey val captureId: String,
    val personId: String?,
    val deviceId: String,
    val capturedAt: Long,
    val localImagePath: String,
    val remoteImageKey: String?,
    val imageSha256: String,
    val syncStatus: SyncStatus,
    val syncError: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    /** 검사를 한 로그인 계정 ID(= 서버 user_id). 이 계정으로 로그인했을 때만 전송한다. 이전 버전 데이터는 null. */
    val ownerUserId: String? = null,
    /**
     * 이 전송 묶음의 ID(UUID). 첫 요청을 보내기 **전에** 만들어 저장하고, 같은 묶음의 재시도에는
     * 항상 같은 값을 쓴다. ③ 본문의 `upload_id` 와 ④⑤ 요청의 `X-Upload-Id` 헤더에 실린다.
     */
    val uploadId: String? = null,
    /** Serialized requests saved before the first network call; retries must not read edited person data. */
    val uploadSnapshot: String? = null,
    /** 단계별 서버 접수 여부. 성공한 단계는 저장해 두고, 재시도 때 실패한 단계부터 이어서 보낸다. */
    @ColumnInfo(defaultValue = "0") val personSynced: Boolean = false,
    @ColumnInfo(defaultValue = "0") val metaSynced: Boolean = false,
    @ColumnInfo(defaultValue = "0") val imageSynced: Boolean = false,
    @ColumnInfo(defaultValue = "0") val analysisSynced: Boolean = false,
    /** 서버가 마지막으로 알려준 묶음 상태("PENDING"/"COMPLETE" 등). 서버 값 그대로 보관한다. */
    val serverStatus: String? = null,
    /** 마지막 실패의 HTTP 상태 코드. 네트워크 오류 등 응답이 없으면 null. */
    val lastHttpStatus: Int? = null,
    /**
     * 서버가 알려준 판독 상태(예: `uninterpreted`). 서버의 전송 상태(`serverStatus`)와는 별개다 —
     * "전송 완료"는 한 묶음을 접수했다는 뜻이고, 검사 판정(판독)이 끝났다는 뜻이 아니다.
     */
    val interpretationStatus: String? = null,
    /** 서버가 마지막으로 준 접수 영수증 ID(`receipt_id`). 서버 담당자가 이 묶음을 추적할 때 쓴다. */
    val receiptId: String? = null,
    @ColumnInfo(defaultValue = "'LEGACY'") val resultStatus: ResultStatus = ResultStatus.LEGACY,
    val resultError: String? = null,
    val resultSerial: String? = null,
    val resultIssuerId: String? = null,
    val resultSequence: Long? = null,
    val payloadCanonical: String? = null,
    val payloadHash: String? = null,
    val resultImagePath: String? = null,
    val resultSha256: String? = null,
    @ColumnInfo(defaultValue = "0") val resultImageSynced: Boolean = false,
    val remoteResultImageKey: String? = null,
    val sourceImageSha256: String? = null,
    @ColumnInfo(defaultValue = "'ORIGINAL'") val imageRole: String = "ORIGINAL",
    /** Historical cleanup marker retained for compatibility. Originals are no longer automatically deleted. */
    val sourceCleanupPath: String? = null,

)

@Entity(
    tableName = "analysis_results",
    foreignKeys = [
        ForeignKey(
            entity = CaptureEntity::class,
            parentColumns = ["captureId"],
            childColumns = ["captureId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("captureId", unique = true)],
)
data class AnalysisEntity(
    @PrimaryKey val analysisId: String,
    val captureId: String,
    val testType: String,
    val testInfo: String,
    val imageWidth: Int,
    val imageHeight: Int,
    val roiX: Int,
    val roiY: Int,
    val roiW: Int,
    val roiH: Int,
    val channelName: String,
    val noiseSigma: Double,
    val cPosition: Int?,
    val cSnr: Double?,
    val tPosition: Int?,
    val tSnr: Double?,
    val tDetected: Boolean,
    val tWeak: Boolean,
    val h1SplitValid: Boolean,
    val peakSeparationPx: Double,
    val numPeaks: Int,
    val rawJson: String,
    val analyzedAt: Long,
)

/** Independent of server transfer status. READY files are immutable. */
enum class ResultStatus { LEGACY, PENDING, FAILED, READY }

@Entity(tableName = "serial_counter")
data class SerialCounterEntity(@PrimaryKey val issuerId: String, val lastSequence: Long)
