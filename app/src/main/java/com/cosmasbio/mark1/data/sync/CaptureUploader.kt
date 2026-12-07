package com.cosmasbio.mark1.data.sync

import android.util.Log
import com.cosmasbio.mark1.data.local.AnalysisEntity
import com.cosmasbio.mark1.data.local.CaptureEntity
import com.cosmasbio.mark1.data.local.PersonEntity
import com.cosmasbio.mark1.data.local.SyncStatus
import com.cosmasbio.mark1.data.remote.AnalysisUploadDto
import com.cosmasbio.mark1.data.remote.CaptureCreateDto
import com.cosmasbio.mark1.data.remote.PersonCreateDto
import kotlinx.serialization.json.*
import kotlinx.serialization.encodeToString
import com.cosmasbio.mark1.data.integrity.ResultPayload
import com.cosmasbio.mark1.data.integrity.ResultImageProcessor
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/** 업로드가 필요로 하는 저장소 기능. 앱에서는 Room, 테스트에서는 메모리로 구현한다. */
interface UploadRepository {
    suspend fun person(personId: String?): PersonEntity?
    suspend fun analysisOf(captureId: String): AnalysisEntity?

    /** 검사 행의 전송 상태를 저장한다(행을 지우고 다시 넣지 않고 갱신해야 한다). */
    suspend fun save(capture: CaptureEntity)
}

/** 검사 1건 업로드의 결과. 호출한 쪽(전송 작업)이 재시도 여부를 정한다. */
sealed interface UploadOutcome {
    /** 이 묶음의 모든 단계를 서버가 접수했다. */
    data object Completed : UploadOutcome

    /** Explicit original-only transfer; the watermarked result still awaits server integration. */
    data object OriginalOnlyCompleted : UploadOutcome

    /** 서버가 검토 대상으로 접수했다(202 review_required). 자동으로 더 보내지 않는다. */
    data object ReviewReceived : UploadOutcome

    data class Failed(val kind: FailureKind, val error: Throwable) : UploadOutcome
}

/**
 * 검사 1건(= 한 전송 묶음)을 서버에 올린다. 대상자 → 메타데이터 → 이미지 → 분석 결과 순서이며,
 *
 * - 첫 요청 **전에** `upload_id` 를 만들어 저장하고, 같은 묶음의 재시도에는 같은 값을 쓴다.
 * - 단계가 성공할 때마다 바로 저장해서, 앱이 종료되거나 응답이 유실돼도 실패한 단계부터 이어서 보낸다.
 *   (응답을 못 받은 단계는 성공으로 기록하지 않으므로 같은 단계를 같은 `upload_id` 로 다시 보낸다.)
 * - 신규 dual-image-v2는 원본과 결과 PNG를 각각 전송하고 기존 계약은 변경하지 않는다.
 * - 401 이면 토큰을 갱신해 그 요청을 한 번만 다시 보낸다.
 * - 409 · 202 review_required 는 원본을 보존한 채 멈춘다(새 ID 로 우회하지 않는다).
 */
class CaptureUploader(
    private val repo: UploadRepository,
    private val auth: ServerAuth,
    private val newUploadId: () -> String = { UUID.randomUUID().toString() },
    private val fileExists: (String) -> Boolean = { File(it).exists() },
    private val imageBody: (String) -> okhttp3.RequestBody = { path ->
        File(path).asRequestBody(contentTypeOf(path).toMediaType())
    },
) {
    private var authorized: AuthorizedApi? = null

    /** 지금까지 저장한 가장 최신 상태. 실패를 기록할 때 이미 성공한 단계 표시를 덮어쓰지 않으려고 따로 들고 있다. */
    private lateinit var state: CaptureEntity

    private suspend fun persist(capture: CaptureEntity) {
        state = capture
        repo.save(capture)
    }

    suspend fun upload(initial: CaptureEntity, userId: String): UploadOutcome =
        uploadInternal(initial, userId, originalOnly = false)

    /** Explicitly requested original+analysis transfer. Never marks the complete result as SYNCED. */
    suspend fun uploadOriginalOnly(initial: CaptureEntity, userId: String): UploadOutcome =
        uploadInternal(initial, userId, originalOnly = true)

    private suspend fun uploadInternal(initial: CaptureEntity, userId: String, originalOnly: Boolean): UploadOutcome {
        if (!originalOnly && initial.imageRole == "ORIGINAL" && initial.resultStatus == com.cosmasbio.mark1.data.local.ResultStatus.READY &&
            initial.payloadCanonical?.let { runCatching { ResultPayload.decode(it).schemaVersion == 2 }.getOrDefault(false) } == true) {
            return uploadDual(initial, userId)
        }
        if (!originalOnly && initial.resultStatus != com.cosmasbio.mark1.data.local.ResultStatus.LEGACY &&
            (initial.resultStatus != com.cosmasbio.mark1.data.local.ResultStatus.READY || initial.imageRole != "WATERMARKED_RESULT")) {
            return UploadOutcome.Failed(FailureKind.ACTION_REQUIRED,
                IllegalStateException("Final image is not ready for automatic upload"))
        }
        var capture = initial
        state = initial
        try {
            if (!originalOnly && initial.imageRole == "WATERMARKED_RESULT") validateFinal(initial, userId)
            if (originalOnly) {
                check(initial.imageRole == "ORIGINAL") { "Original-only testing cannot send a final image" }
                check(initial.resultStatus == com.cosmasbio.mark1.data.local.ResultStatus.READY)
                check(initial.ownerUserId == userId) { "Capture owner must match the signed-in account" }
                com.cosmasbio.mark1.data.integrity.ResultImageProcessor.verifiedFile(initial.localImagePath, initial.imageSha256)
                com.cosmasbio.mark1.data.integrity.ResultImageProcessor.verifiedFile(initial.resultImagePath, initial.resultSha256)
                check(initial.uploadSnapshot?.let { UploadSnapshot.decode(it).analysis } != null || repo.analysisOf(initial.captureId) != null) { "Analysis is required" }
            }
            // 첫 요청 전에 upload_id 를 영속화한다.
            if (capture.uploadId == null) {
                capture = capture.copy(uploadId = newUploadId())
            }
            capture = freezeUpload(capture, userId, dual = false)
            capture = capture.copy(syncStatus = SyncStatus.UPLOADING, syncError = null, lastHttpStatus = null)
            persist(capture)

            var result = runPass(capture)
            // 서버가 ④/⑤에서 이 검사를 모른다(404)고 하면, 메타데이터 접수가 유실된 것이므로 ③부터 한 번 다시 보낸다.
            if (result is Pass.MetaLost) {
                capture = result.capture.copy(metaSynced = false)
                persist(capture)
                result = runPass(capture)
            }
            return when (result) {
                is Pass.Done -> {
                    if (originalOnly) {
                        check(result.capture.metaSynced && result.capture.imageSynced && result.capture.analysisSynced)
                        persist(result.capture.copy(syncStatus = SyncStatus.LOCAL,
                            syncError = "Original and analysis received. Waiting to send watermarked result image", lastHttpStatus = null))
                        UploadOutcome.OriginalOnlyCompleted
                    } else {
                        if (result.capture.imageRole == "WATERMARKED_RESULT" &&
                            !(result.capture.metaSynced && result.capture.imageSynced && result.capture.analysisSynced &&
                                result.capture.resultImageSynced && result.capture.serverStatus == "COMPLETE")) {
                            throw ServerContractException("Final image verification or COMPLETE acknowledgement missing")
                        }
                        persist(result.capture.copy(syncStatus = SyncStatus.SYNCED, syncError = null, lastHttpStatus = null))
                        UploadOutcome.Completed
                    }
                }
                is Pass.Review -> {
                    persist(result.capture.copy(syncStatus = SyncStatus.REVIEW_RECEIVED, syncError = null, lastHttpStatus = 202))
                    UploadOutcome.ReviewReceived
                }
                is Pass.MetaLost -> fail(state, ServerHttpException(404, null, null))
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return fail(state, e)
        }
    }

    /** v2 keeps the captured source and the immutable result PNG as separate stages. */
    private suspend fun uploadDual(initial: CaptureEntity, userId: String): UploadOutcome {
        state = initial
        var c = initial
        try {
            check(c.ownerUserId == userId) { "Capture owner does not match signed-in account" }
            val source = ResultImageProcessor.verifiedFile(c.localImagePath, c.imageSha256)
            val result = ResultImageProcessor.verifiedFile(c.resultImagePath, c.resultSha256)
            check(source.canonicalPath != result.canonicalPath) { "Original and result must be separate files" }
            val raw = requireNotNull(c.payloadCanonical)
            val payload = ResultPayload.decode(raw)
            val uploadId = requireNotNull(c.uploadId)
            c = freezeUpload(c, userId, dual = true)
            val snapshot = UploadSnapshot.decode(requireNotNull(c.uploadSnapshot))
            val dto = Json.decodeFromString<AnalysisUploadDto>(requireNotNull(snapshot.analysis) { "Analysis is missing" })
            check(IntegrityHasher.sha256(raw) == c.payloadHash && payload.schemaVersion == 2 &&
                payload.rendererVersion == 1 && payload.captureId == c.captureId && payload.uploadId == uploadId &&
                payload.resultSerial == c.resultSerial && payload.issuerId == c.resultIssuerId &&
                payload.resultSequence == c.resultSequence && payload.sourceImageSha256 == c.imageSha256 &&
                payload.capturedAtUtc == utcMillis(c.capturedAt) && payload.channelName == dto.channelName &&
                payload.cPosition == dto.cPosition && payload.tPosition == dto.tPosition &&
                payload.tDetected == dto.tDetected && payload.tWeak == dto.tWeak && payload.h1SplitValid == dto.h1SplitValid) {
                "Dual-image payload does not match the immutable source and analysis"
            }
            val caps = withAuth { it.capabilities().toReply() }.json
            val supported = caps?.get("supported_contracts") as? JsonArray
            check(supported?.any { (it as? JsonPrimitive)?.content == "dual-image-v2" } == true) {
                "Server does not support dual-image-v2; transmission paused"
            }
            val limit = minOf(10_485_760L, (caps["max_image_bytes"] as? JsonPrimitive)?.longOrNull ?: 0)
            check(limit > 0 && source.length() <= limit && result.length() <= limit) { "Image exceeds server file limit" }
            c = c.copy(syncStatus = SyncStatus.UPLOADING, syncError = null, lastHttpStatus = null)
            persist(c)
            suspend fun review(reply: ServerReply): Boolean {
                if (!reply.reviewRequired) return false
                c = c.withReply(reply).copy(syncStatus = SyncStatus.REVIEW_RECEIVED,
                    serverStatus = reply.syncStatus ?: c.serverStatus, lastHttpStatus = 202)
                persist(c)
                return true
            }
            if (snapshot.person != null && !c.personSynced) {
                val reply = withAuth { it.createFrozenPerson(snapshot.person.jsonRequestBody()).toReply() }
                Log.i(TAG, "step=person ${reply.summary()}")
                c = c.copy(personSynced = true).withReply(reply); persist(c)
            }
            if (!c.metaSynced) {
                val reply = withAuth { it.createFrozenCapture(snapshot.metadata.jsonRequestBody()).toReply() }
                Log.i(TAG, "step=meta ${reply.summary()}")
                if (review(reply)) return UploadOutcome.ReviewReceived
                c = c.copy(metaSynced = true, serverStatus = reply.syncStatus).withReply(reply); persist(c)
            }
            for (isResult in listOf(false, true)) {
                if (if (isResult) c.resultImageSynced else c.imageSynced) continue
                val file = if (isResult) result else source
                val reply = withAuth {
                    val part = MultipartBody.Part.createFormData("file", file.name, imageBody(file.path))
                    (if (isResult) it.uploadResultImage(c.captureId, uploadId, part)
                     else it.uploadImage(c.captureId, uploadId, part)).toReply()
                }
                val stage = if (isResult) "result-image" else "image"
                Log.i(TAG, "step=$stage ${reply.summary()}")
                if (review(reply)) return UploadOutcome.ReviewReceived
                val issues = reply.imageVerificationIssues(c, if (isResult) "WATERMARKED_RESULT" else "ORIGINAL",
                    if (isResult) c.resultSha256 else c.imageSha256)
                if (issues.isNotEmpty()) throw ServerContractException("step=$stage verification_failed " + issues.joinToString(" "))
                c = if (isResult) c.copy(resultImageSynced = true, remoteResultImageKey = reply.imageKey)
                    else c.copy(imageSynced = true, remoteImageKey = reply.imageKey)
                c = c.copy(serverStatus = reply.syncStatus).withReply(reply); persist(c)
            }
            if (!c.analysisSynced || c.serverStatus != "COMPLETE") {
                val reply = withAuth { it.uploadFrozenAnalysis(c.captureId, uploadId, requireNotNull(snapshot.analysis).jsonRequestBody()).toReply() }
                Log.i(TAG, "step=analysis ${reply.summary()}")
                if (review(reply)) return UploadOutcome.ReviewReceived
                if (reply.syncStatus != "COMPLETE") throw ServerContractException("Server has not verified the complete dual-image bundle")
                c = c.copy(analysisSynced = true, serverStatus = reply.syncStatus).withReply(reply); persist(c)
            }
            check(c.metaSynced && c.imageSynced && c.resultImageSynced && c.analysisSynced && c.serverStatus == "COMPLETE")
            persist(c.copy(syncStatus = SyncStatus.SYNCED, syncError = null, lastHttpStatus = null))
            return UploadOutcome.Completed
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return fail(state, if (e is IllegalArgumentException || e is IllegalStateException)
                ServerContractException(e.message ?: "Invalid dual-image data") else e)
        }
    }

    /** Persist exact wire bodies before authentication or upload. Never rebuild a retry from mutable rows. */
    private suspend fun freezeUpload(c: CaptureEntity, userId: String, dual: Boolean): CaptureEntity {
        c.uploadSnapshot?.let {
            UploadSnapshot.decode(it).validate(c, userId, dual)
            return c
        }
        // Migrated ambiguous attempts carry an explicit marker. A fresh record may already be
        // ACTION_REQUIRED (e.g. login needed) without having made any network request.
        if (c.personSynced || c.metaSynced || c.imageSynced || c.resultImageSynced || c.analysisSynced) {
            throw ServerContractException("Original request unavailable for this older upload; compare with the server receipt before retrying")
        }
        val person = repo.person(c.personId)
        val analysis = repo.analysisOf(c.captureId)
        val finalImage = c.imageRole == "WATERMARKED_RESULT"
        val metadata = CaptureCreateDto(
            captureId = c.captureId, uploadId = requireNotNull(c.uploadId), userId = userId,
            personId = person?.personId, deviceId = SERVER_DEVICE_ID, capturedAt = utcMillis(c.capturedAt),
            imageSha256 = c.imageSha256.ifBlank { null }, imageContentType = contentTypeOf(c.localImagePath),
            testType = SERVER_TEST_TYPE, contractVersion = "dual-image-v2".takeIf { dual },
            resultImageSha256 = c.resultSha256.takeIf { dual },
            imageRole = c.imageRole.takeIf { finalImage },
            sourceImageSha256 = if (dual) c.imageSha256 else c.sourceImageSha256.takeIf { finalImage },
            resultSerial = c.resultSerial.takeIf { dual || finalImage },
            resultIssuerId = c.resultIssuerId.takeIf { dual || finalImage },
            resultSequence = c.resultSequence?.toString().takeIf { dual || finalImage },
            payloadCanonical = c.payloadCanonical.takeIf { dual || finalImage },
            payloadHash = c.payloadHash.takeIf { dual || finalImage },
        )
        val wireJson = Json { encodeDefaults = true; explicitNulls = false }
        val analysisJson = if (dual) Json { encodeDefaults = true; explicitNulls = true } else wireJson
        val dto = analysis?.let {
            if (dual) it.toDto().copy(tDetected = it.tDetected, tWeak = it.tWeak, h1SplitValid = it.h1SplitValid)
            else it.toDto()
        }
        if (dual && dto == null) throw ServerContractException("Analysis is missing")
        val snapshot = UploadSnapshot(
            captureId = c.captureId, uploadId = requireNotNull(c.uploadId), userId = userId,
            imagePath = c.localImagePath, imageSha256 = c.imageSha256,
            resultImagePath = c.resultImagePath, resultSha256 = c.resultSha256,
            imageRole = c.imageRole, payloadCanonical = c.payloadCanonical,
            person = person?.let { wireJson.encodeToString(it.toDto()) },
            metadata = wireJson.encodeToString(metadata), analysis = dto?.let { analysisJson.encodeToString(it) },
        )
        return c.copy(uploadSnapshot = snapshot.encode(), syncStatus = SyncStatus.UPLOADING,
            syncError = null, lastHttpStatus = null).also { persist(it) }
    }

    private suspend fun validateFinal(c: CaptureEntity, userId: String) {
        fun requireContract(value: Boolean, message: String) { if (!value) throw ServerContractException(message) }
        requireContract(c.ownerUserId == userId, "Capture owner does not match signed-in account")
        requireContract(c.resultError == null && c.localImagePath == c.resultImagePath && c.imageSha256 == c.resultSha256,
            "Final image references are inconsistent")
        try {
            com.cosmasbio.mark1.data.integrity.ResultImageProcessor.verifiedFile(c.localImagePath, c.imageSha256)
            val raw = requireNotNull(c.payloadCanonical)
            val p = com.cosmasbio.mark1.data.integrity.ResultPayload.decode(raw)
            requireContract(com.cosmasbio.mark1.data.integrity.IntegrityHasher.sha256(raw) == c.payloadHash &&
                p.captureId == c.captureId && p.resultSerial == c.resultSerial && p.issuerId == c.resultIssuerId &&
                p.resultSequence == c.resultSequence && p.sourceImageSha256 == c.sourceImageSha256 &&
                p.schemaVersion == 1 && p.rendererVersion == 1 &&
                p.resultSerial == com.cosmasbio.mark1.data.integrity.ResultSerialGenerator.serial(p.issuerId, p.resultSequence),
                "Final image payload mismatch")
        } catch (e: Exception) {
            throw ServerContractException("Final image file or payload failed local validation")
        }
        requireContract(c.uploadSnapshot?.let { UploadSnapshot.decode(it).analysis } != null || repo.analysisOf(c.captureId) != null, "Analysis is required for a final image")
    }

    /** 서버가 준 판독 상태·영수증을 검사 행에 반영한다(응답에 없으면 이전 값을 유지). */
    private fun CaptureEntity.withReply(reply: ServerReply) = copy(
        interpretationStatus = reply.interpretationStatus ?: interpretationStatus,
        receiptId = reply.receiptId ?: receiptId,
    )

    private sealed interface Pass {
        data class Done(val capture: CaptureEntity) : Pass
        data class Review(val capture: CaptureEntity) : Pass
        data class MetaLost(val capture: CaptureEntity) : Pass
    }

    private suspend fun runPass(start: CaptureEntity): Pass {
        var c = start
        val uploadId = requireNotNull(c.uploadId)
        val snapshot = UploadSnapshot.decode(requireNotNull(c.uploadSnapshot))

        // ② 대상자 (있을 때만). 재시도 시에도 최초 전송 본문을 그대로 보낸다.
        if (snapshot.person != null && !c.personSynced) {
            val reply = withAuth { it.createFrozenPerson(snapshot.person.jsonRequestBody()).toReply() }
            Log.i(TAG, "step=person ${reply.summary()}")
            c = c.copy(personSynced = true).withReply(reply)
            persist(c)
            // 대상자 정보가 서버에 이미 있는 값과 다르면 서버는 덮어쓰지 않고 202(검토 접수)로 보존한다.
            // 대상자는 이미 서버에 있으므로 검사 자체는 계속 보낸다(검사 정보·이미지·분석의 202만 전송을 멈춘다).
            if (reply.reviewRequired) Log.w(TAG, "person differs from server copy - kept for review, continuing")
        }

        // ③ 검사 메타데이터
        if (!c.metaSynced) {
            val reply = withAuth { it.createFrozenCapture(snapshot.metadata.jsonRequestBody()).toReply() }
            Log.i(TAG, "step=meta ${reply.summary()}")
            c = c.copy(metaSynced = true, serverStatus = reply.syncStatus ?: c.serverStatus).withReply(reply)
            persist(c)
            if (reply.reviewRequired) return Pass.Review(c)
        }

        // ④ 원본 이미지 (파일이 있을 때만). 원본 바이트 그대로 보낸다.
        if (!c.imageSynced && fileExists(c.localImagePath)) {
            val reply = try {
                withAuth {
                    val part = MultipartBody.Part.createFormData("file", File(c.localImagePath).name, imageBody(c.localImagePath))
                    it.uploadImage(c.captureId, uploadId, part).toReply()
                }
            } catch (e: ServerHttpException) {
                if (e.code == 404 && (c.imageRole != "WATERMARKED_RESULT" || e.errorCode == "CAPTURE_NOT_FOUND")) return Pass.MetaLost(c)
                throw e
            }
            Log.i(TAG, "step=image ${reply.summary()}")
            val finalImage = c.imageRole == "WATERMARKED_RESULT"
            if (finalImage && !reply.reviewRequired) {
                val issues = reply.imageVerificationIssues(c)
                if (issues.isNotEmpty()) {
                    val diagnostic = "step=image verification_failed " + issues.joinToString(" ")
                    Log.w(TAG, diagnostic)
                    throw ServerContractException(diagnostic)
                }
            }
            c = c.copy(
                resultImageSynced = if (finalImage) !reply.reviewRequired else c.resultImageSynced,
                remoteResultImageKey = if (c.imageRole == "WATERMARKED_RESULT") reply.imageKey else c.remoteResultImageKey,
                imageSynced = true,
                remoteImageKey = reply.imageKey ?: c.remoteImageKey,
                serverStatus = reply.syncStatus ?: c.serverStatus,
            ).withReply(reply)
            persist(c)
            if (reply.reviewRequired) return Pass.Review(c)
        }

        // ⑤ 분석 결과 (있을 때만)
        if (snapshot.analysis != null && !c.analysisSynced) {
            val reply = try {
                withAuth { it.uploadFrozenAnalysis(c.captureId, uploadId, snapshot.analysis.jsonRequestBody()).toReply() }
            } catch (e: ServerHttpException) {
                if (e.code == 404 && (c.imageRole != "WATERMARKED_RESULT" || e.errorCode == "CAPTURE_NOT_FOUND")) return Pass.MetaLost(c)
                throw e
            }
            Log.i(TAG, "step=analysis ${reply.summary()}")
            if (c.imageRole == "WATERMARKED_RESULT" && !reply.reviewRequired && reply.syncStatus != "COMPLETE") {
                // Keep this stage retryable with the same upload ID after server support is corrected.
                throw ServerContractException("Server has not acknowledged the complete final-image bundle")
            }
            c = c.copy(analysisSynced = true, serverStatus = reply.syncStatus ?: c.serverStatus).withReply(reply)
            persist(c)
            if (reply.reviewRequired) return Pass.Review(c)
        }
        return Pass.Done(c)
    }

    /** 요청 하나를 보낸다. 401 이면 토큰을 갱신해 같은 요청을 한 번만 다시 보낸다. */
    private suspend fun <T> withAuth(block: suspend (com.cosmasbio.mark1.data.remote.Mark1Api) -> T): T {
        val current = authorized ?: auth.current().also { authorized = it }
        try {
            return block(current.api)
        } catch (e: ServerHttpException) {
            if (e.code != 401) throw e
            val renewed = auth.renewAfterUnauthorized(current)
            authorized = renewed
            return block(renewed.api)
        }
    }

    /** 실패를 검사 행에 기록한다. 자동 재시도 여부는 상태([SyncStatus])로 구분된다. */
    private suspend fun fail(capture: CaptureEntity, e: Throwable): UploadOutcome.Failed {
        val kind = classifyFailure(e)
        val status = when (kind) {
            FailureKind.TRANSIENT, FailureKind.UNAUTHORIZED -> SyncStatus.FAILED
            FailureKind.ACTION_REQUIRED -> SyncStatus.ACTION_REQUIRED
            FailureKind.CONFLICT -> SyncStatus.CONFLICT
        }
        val http = (e as? ServerHttpException)?.code
        Log.w(TAG, "upload failed capture=${capture.captureId} kind=$kind http=$http code=${(e as? ServerHttpException)?.errorCode ?: "none"} request=${(e as? ServerHttpException)?.requestId ?: "none"}")
        if (e is ServerContractException) Log.w(TAG, e.message.orEmpty())
        runCatching {
            persist(capture.copy(syncStatus = status, syncError = describeFailure(e).take(500), lastHttpStatus = http))
        }
        return UploadOutcome.Failed(kind, e)
    }

    private fun PersonEntity.toDto() = PersonCreateDto(
        personId = personId,
        name = name,
        dateOfBirth = toServerDate(dateOfBirth),
        email = email,
        phoneNumber = phoneNumber,
        organization = organization,
        regionName = registrationLocation?.regionName?.takeIf { it.isNotBlank() },
        latitude = registrationLocation?.latitude,
        longitude = registrationLocation?.longitude,
    )

    /**
     * 분석값을 서버 규격으로 바꾼다. 가이드에 따라 측정하지 못한 항목은 0·false 대신 null(필드 생략)로 보낸다.
     *  - ROI: 폭·높이가 0이면 영역을 찾지 못한 것으로 보고 네 값 모두 생략
     *  - C·T 선 위치가 모두 없으면 선 검출 자체를 하지 못한 것이므로 t_detected · t_weak · h1_split_valid 생략
     *  - 피크가 하나도 없으면 peak_separation_px · num_peaks 생략, 잡음이 0이고 C 신호도 없으면 noise_sigma 생략
     */
    private fun AnalysisEntity.toDto(): AnalysisUploadDto {
        val hasRoi = roiW > 0 && roiH > 0
        val hasLines = cPosition != null || tPosition != null
        val hasPeaks = numPeaks > 0
        return AnalysisUploadDto(
            testType = SERVER_TEST_TYPE,
            testInfo = testInfo.ifBlank { DEFAULT_TEST_INFO },
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            roiX = roiX.takeIf { hasRoi },
            roiY = roiY.takeIf { hasRoi },
            roiW = roiW.takeIf { hasRoi },
            roiH = roiH.takeIf { hasRoi },
            channelName = channelName.ifBlank { null },
            noiseSigma = noiseSigma.takeIf { it != 0.0 || cSnr != null },
            cPosition = cPosition,
            cSnr = cSnr,
            tPosition = tPosition,
            tSnr = tSnr,
            tDetected = tDetected.takeIf { hasLines },
            tWeak = tWeak.takeIf { hasLines },
            h1SplitValid = h1SplitValid.takeIf { hasLines },
            peakSeparationPx = peakSeparationPx.takeIf { hasPeaks },
            numPeaks = numPeaks.takeIf { hasPeaks },
            rawJson = rawJson,
        )
    }

    private companion object {
        const val TAG = "CaptureUploader"

        // 팀장 가이드(D-Free App–Worker 연동 가이드)의 값. 앱 안의 검사 유형·기기 모델명과 별개로 서버에는 이 값을 보낸다.
        const val SERVER_TEST_TYPE = "THC_FENTANYL"
        const val SERVER_DEVICE_ID = "DFREE-READER-001"

        // 검사 설명(test_info)이 비어 있을 때 보내는 기본값. 이 앱의 분석은 THC/Fentanyl 패널용이다.
        const val DEFAULT_TEST_INFO = "THC, FYL"
    }
}

private val MonthDayYear = Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})$""")
private val YearMonthDay = Regex("""^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})$""")

/**
 * 서버로 보내는 생년월일을 `YYYY-MM-DD`로 맞춘다. 앱 입력창은 `MM/dd/yyyy`로 받고 저장도 그대로 하지만,
 * 서버에는 항상 연-월-일로 보낸다. 서버는 같은 person_id의 값이 달라지면 덮어쓰지 않고 보류(202)하므로,
 * 한 번 정한 형식을 바꾸면 안 된다. 날짜로 읽을 수 없는 값(입력 도중 등)은 바꾸지 않고 그대로 둔다.
 */
internal fun toServerDate(raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return text
    val (y, m, d) = MonthDayYear.matchEntire(text)?.destructured?.let { (mm, dd, yy) -> Triple(yy, mm, dd) }
        ?: YearMonthDay.matchEntire(text)?.destructured?.let { (yy, mm, dd) -> Triple(yy, mm, dd) }
        ?: return raw
    return try {
        java.time.LocalDate.of(y.toInt(), m.toInt(), d.toInt()).toString()
    } catch (e: java.time.DateTimeException) {
        raw
    }
}

private val UtcMillisFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

/** 가이드 형식(UTC, 밀리초 3자리, Z 접미). `Instant.toString()`은 밀리초가 0이면 소수부를 생략해서 쓰지 않는다. */
internal fun utcMillis(epochMillis: Long): String = UtcMillisFormat.format(Instant.ofEpochMilli(epochMillis))

internal fun contentTypeOf(path: String): String =
    if (path.endsWith(".png", ignoreCase = true)) "image/png" else "image/jpeg"
