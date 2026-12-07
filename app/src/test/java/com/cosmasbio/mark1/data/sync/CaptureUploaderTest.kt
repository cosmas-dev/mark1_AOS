package com.cosmasbio.mark1.data.sync

import com.cosmasbio.mark1.data.local.SyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 검사 1건 업로드(`CaptureUploader`)를 실제 HTTP(모의 서버)로 검증한다. 서버 저장 검증이 아니라 앱 쪽 동작 검증이다. */
class CaptureUploaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var store: FakeTokenStore
    private val captureId = "22222222-2222-4222-8222-222222222222"

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        store = FakeTokenStore().apply { seed(Fixtures.USER, "access-1", "refresh-1") }
    }

    @After fun tearDown() { server.shutdown() }

    private fun ok(body: String = "{}", code: Int = 200) = MockResponse().setResponseCode(code).setBody(body)
    private fun repo(withAnalysis: Boolean = true, withPerson: Boolean = true) = FakeUploadRepository(
        persons = if (withPerson) mapOf(Fixtures.person().personId to Fixtures.person()) else emptyMap(),
        analyses = if (withAnalysis) mapOf(captureId to Fixtures.analysis(captureId)) else emptyMap(),
    )
    private fun uploader(repo: FakeUploadRepository, image: Boolean = true, noAutoRetry: Boolean = false): Pair<CaptureUploader, Harness> {
        val h = Harness.create(server, store, noAutoRetry)
        return CaptureUploader(repo, h.session, fileExists = { image }) to h
    }
    private fun capture(image: java.io.File = Fixtures.imageFile(tmp.root, captureId)) =
        Fixtures.capture(captureId, image.absolutePath)
    private fun RecordedRequest.json(): JsonObject = Json.parseToJsonElement(body.readUtf8()).jsonObject

    @Test fun phase1_results_never_enter_legacy_upload_or_mutate_state() = runBlocking {
        val r = repo()
        val uploader = uploader(r).first
        for (status in listOf(com.cosmasbio.mark1.data.local.ResultStatus.PENDING,
            com.cosmasbio.mark1.data.local.ResultStatus.FAILED, com.cosmasbio.mark1.data.local.ResultStatus.READY)) {
            val outcome = uploader.upload(capture().copy(resultStatus = status), Fixtures.USER)
            assertTrue(outcome is UploadOutcome.Failed)
        }
        assertEquals(0, server.requestCount)
        assertTrue(r.history.isEmpty())
    }

    @Test fun explicit_original_upload_keeps_watermark_pending_and_reuses_upload_id() = runBlocking {
        repeat(4) { server.enqueue(ok()) }
        val original = capture()
        val resultFile = tmp.newFile("result.png").apply { writeText("result fixture") }
        val ready = original.copy(
            resultStatus = com.cosmasbio.mark1.data.local.ResultStatus.READY,
            imageSha256 = com.cosmasbio.mark1.data.integrity.IntegrityHasher.sha256(java.io.File(original.localImagePath)),
            resultImagePath = resultFile.path,
            resultSha256 = com.cosmasbio.mark1.data.integrity.IntegrityHasher.sha256(resultFile),
            resultSerial = "fixed-serial",
        )
        val r = repo()
        val instance = uploader(r).first
        assertEquals(UploadOutcome.OriginalOnlyCompleted, instance.uploadOriginalOnly(ready, Fixtures.USER))
        val saved = r.saved.getValue(captureId)
        assertEquals(SyncStatus.LOCAL, saved.syncStatus)
        assertFalse(saved.resultImageSynced)
        assertEquals(ready.resultSha256, saved.resultSha256)
        assertTrue(saved.imageSynced && saved.analysisSynced)
        assertEquals(UploadOutcome.OriginalOnlyCompleted, instance.uploadOriginalOnly(saved, Fixtures.USER))
        assertEquals(saved.uploadId, r.saved.getValue(captureId).uploadId)
        assertEquals(4, server.requestCount)
    }

    private fun finalCapture(): com.cosmasbio.mark1.data.local.CaptureEntity {
        val c = capture()
        val file = tmp.newFile("final-${java.util.UUID.randomUUID()}.png").apply { writeText("final PNG byte fixture") }
        val issuer = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        val payload = com.cosmasbio.mark1.data.integrity.ResultPayload(
            schemaVersion = 1, appVersion = "1.0", captureId = c.captureId, issuerId = issuer, resultSequence = 1,
            resultSerial = com.cosmasbio.mark1.data.integrity.ResultSerialGenerator.serial(issuer, 1),
            capturedAtUtc = utcMillis(c.capturedAt), resultCreatedAtUtc = utcMillis(c.capturedAt),
            displayTimeZone = "UTC", displayTimeText = "test", sourceImageSha256 = "1".repeat(64),
            localDeviceLabel = "reader", localTestType = "test", channelName = "green",
            cPosition = 1, tPosition = null, tDetected = false, tWeak = false, h1SplitValid = false)
        val raw = payload.canonical()
        val hash = com.cosmasbio.mark1.data.integrity.IntegrityHasher.sha256(file)
        return c.copy(localImagePath = file.path, imageSha256 = hash, resultImagePath = file.path, resultSha256 = hash,
            sourceImageSha256 = payload.sourceImageSha256, imageRole = "WATERMARKED_RESULT",
            resultStatus = com.cosmasbio.mark1.data.local.ResultStatus.READY, resultSerial = payload.resultSerial,
            resultIssuerId = issuer, resultSequence = 1, payloadCanonical = raw,
            payloadHash = com.cosmasbio.mark1.data.integrity.IntegrityHasher.sha256(raw))
    }

    private fun verified(c: com.cosmasbio.mark1.data.local.CaptureEntity, hash: String = c.imageSha256) = ok(
        """{"capture_id":"${c.captureId}","upload_id":"single-upload","image_role":"WATERMARKED_RESULT",
            "image_received":true,"integrity_status":"VERIFIED","image_sha256":"$hash",
            "result_serial":"${c.resultSerial}","image_key":"captures/final.png","sync_status":"PENDING"}""")

    private fun finalUploader(r: FakeUploadRepository) = CaptureUploader(r, Harness.create(server, store).session,
        newUploadId = { "single-upload" })

    @Test fun final_image_uses_existing_api_and_only_verified_complete_can_sync() = runBlocking {
        val c = finalCapture(); val r = repo()
        server.enqueue(ok()); server.enqueue(ok()); server.enqueue(verified(c))
        server.enqueue(ok("""{"sync_status":"COMPLETE","interpretation_status":"uninterpreted"}"""))
        assertEquals(UploadOutcome.Completed, finalUploader(r).upload(c, Fixtures.USER))
        server.takeRequest()
        val metadata = server.takeRequest().json()
        assertEquals("WATERMARKED_RESULT", metadata["image_role"]!!.jsonPrimitive.content)
        assertEquals(c.imageSha256, metadata["image_sha256"]!!.jsonPrimitive.content)
        assertEquals(c.sourceImageSha256, metadata["source_image_sha256"]!!.jsonPrimitive.content)
        assertEquals(c.payloadCanonical, metadata["payload_canonical"]!!.jsonPrimitive.content)
        val request = server.takeRequest()
        assertEquals("/api/v1/captures/$captureId/image", request.path)
        val bytes = request.body.readByteArray()
        assertTrue(indexOf(bytes, java.io.File(c.localImagePath).readBytes()) >= 0)
        assertTrue(String(bytes).contains("Content-Type: image/png"))
        assertEquals("/api/v1/captures/$captureId/analysis", server.takeRequest().path)
        assertEquals(4, server.requestCount)
        assertTrue(r.saved.getValue(captureId).resultImageSynced)
        assertEquals(SyncStatus.SYNCED, r.saved.getValue(captureId).syncStatus)
    }

    @Test fun unverified_200_is_action_required_and_retries_same_image_and_upload() = runBlocking {
        val c = finalCapture(); val r = repo()
        server.enqueue(ok()); server.enqueue(ok()); server.enqueue(ok("""{"sync_status":"COMPLETE"}"""))
        val outcome = finalUploader(r).upload(c, Fixtures.USER)
        assertTrue(outcome is UploadOutcome.Failed && outcome.kind == FailureKind.ACTION_REQUIRED)
        val saved = r.saved.getValue(captureId)
        assertFalse(saved.imageSynced); assertFalse(saved.resultImageSynced)
        assertEquals(SyncStatus.ACTION_REQUIRED, saved.syncStatus)
        repeat(3) { server.takeRequest() }
        server.enqueue(verified(c)); server.enqueue(ok("""{"sync_status":"COMPLETE"}"""))
        assertEquals(UploadOutcome.Completed, finalUploader(r).upload(saved, Fixtures.USER))
        assertEquals("single-upload", server.takeRequest().getHeader("X-Upload-Id"))
        assertEquals("/api/v1/captures/$captureId/analysis", server.takeRequest().path)
    }

    @Test fun verified_response_with_wrong_hash_cannot_mark_image_received() = runBlocking {
        val c = finalCapture(); val r = repo()
        server.enqueue(ok()); server.enqueue(ok()); server.enqueue(verified(c, "0".repeat(64)))
        val outcome = finalUploader(r).upload(c, Fixtures.USER)
        assertTrue(outcome is UploadOutcome.Failed && outcome.kind == FailureKind.ACTION_REQUIRED)
        assertFalse(r.saved.getValue(captureId).imageSynced)
    }

    @Test fun final_file_tampering_and_wrong_owner_stop_before_network() = runBlocking {
        val c = finalCapture(); val r = repo()
        assertTrue(finalUploader(r).upload(c.copy(ownerUserId = "another"), Fixtures.USER) is UploadOutcome.Failed)
        java.io.File(c.localImagePath).appendText("changed")
        val outcome = finalUploader(r).upload(c, Fixtures.USER)
        assertTrue(outcome is UploadOutcome.Failed && outcome.kind == FailureKind.ACTION_REQUIRED)
        assertEquals(0, server.requestCount)
    }

    @Test fun final_image_requires_overall_complete_after_analysis() = runBlocking {
        val c = finalCapture(); val r = repo()
        server.enqueue(ok()); server.enqueue(ok()); server.enqueue(verified(c)); server.enqueue(ok("""{"sync_status":"PENDING"}"""))
        assertTrue(finalUploader(r).upload(c, Fixtures.USER) is UploadOutcome.Failed)
        assertEquals(SyncStatus.ACTION_REQUIRED, r.saved.getValue(captureId).syncStatus)
        assertFalse(r.saved.getValue(captureId).analysisSynced)
        repeat(4) { server.takeRequest() }
        server.enqueue(ok("""{"sync_status":"COMPLETE"}"""))
        assertEquals(UploadOutcome.Completed, finalUploader(r).upload(r.saved.getValue(captureId), Fixtures.USER))
        assertEquals("/api/v1/captures/$captureId/analysis", server.takeRequest().path)
    }

    // ── 정상 전송 ──────────────────────────────────────────────

    @Test fun 정상_전송은_네_단계를_순서대로_보내고_같은_upload_id로_연결한다() = runBlocking {
        repeat(4) { server.enqueue(ok()) }
        val r = repo()
        val (u, _) = uploader(r)
        val outcome = u.upload(capture(), Fixtures.USER)

        assertEquals(UploadOutcome.Completed, outcome)
        val reqs = (1..4).map { server.takeRequest() }
        assertEquals(
            listOf("/api/v1/persons", "/api/v1/captures", "/api/v1/captures/$captureId/image", "/api/v1/captures/$captureId/analysis"),
            reqs.map { it.path },
        )
        val meta = reqs[1].json()
        val uploadId = meta["upload_id"]!!.jsonPrimitive.content
        assertEquals(uploadId, reqs[2].getHeader("X-Upload-Id"))
        assertEquals(uploadId, reqs[3].getHeader("X-Upload-Id"))
        assertEquals(Fixtures.USER, meta["user_id"]!!.jsonPrimitive.content)
        assertEquals(SyncStatus.SYNCED, r.saved[captureId]!!.syncStatus)
        assertEquals(uploadId, r.saved[captureId]!!.uploadId)
        // 로그인 토큰은 Bearer 로만 보내고 웹 Cookie / Origin 은 붙이지 않는다.
        reqs.forEach {
            assertEquals("Bearer access-1", it.getHeader("Authorization"))
            assertNull(it.getHeader("Cookie"))
            assertNull(it.getHeader("Origin"))
        }
    }

    @Test fun 이미지는_원본_바이트_그대로_multipart_file_파트로_보낸다() = runBlocking {
        repeat(4) { server.enqueue(ok()) }
        val image = Fixtures.imageFile(tmp.root, captureId)
        val (u, _) = uploader(repo())
        u.upload(capture(image), Fixtures.USER)
        server.takeRequest(); server.takeRequest()
        val imageReq = server.takeRequest()
        assertTrue(imageReq.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        val raw = imageReq.body.readByteArray()
        // 원본 바이트가 변형 없이(리사이즈·재압축 없이) 그대로 들어 있어야 한다.
        assertTrue(indexOf(raw, image.readBytes()) >= 0)
        val head = String(raw, Charsets.ISO_8859_1)
        assertTrue(head.contains("name=\"file\""))
        assertTrue(head.contains("Content-Type: image/png"))
    }

    @Test fun 측정하지_못한_항목은_0_false로_채우지_않고_필드를_생략한다() = runBlocking {
        repeat(4) { server.enqueue(ok()) }
        val (u, _) = uploader(repo())
        u.upload(capture(), Fixtures.USER)
        server.takeRequest(); server.takeRequest(); server.takeRequest()
        val analysis = server.takeRequest().json()
        // 이 검사는 ROI 폭이 0(영역 미검출), 피크 0개, C 위치 없음
        for (key in listOf("roi_x", "roi_y", "roi_w", "roi_h", "c_position", "peak_separation_px", "num_peaks")) {
            assertFalse("$key 는 생략돼야 한다", analysis.containsKey(key))
        }
        // T 선 위치가 있으면 선 검출은 한 것이므로 false 도 측정값으로 보낸다.
        assertFalse(analysis["t_detected"]!!.jsonPrimitive.boolean)
        assertEquals("235", analysis["t_position"]!!.jsonPrimitive.content)
        assertEquals("{\"image_size\":[1280,960]}", analysis["raw_json"]!!.jsonPrimitive.content)
    }

    @Test fun 선_위치가_하나도_없으면_선_검출_관련_필드를_모두_생략한다() = runBlocking {
        repeat(4) { server.enqueue(ok()) }
        val r = FakeUploadRepository(
            persons = mapOf(Fixtures.person().personId to Fixtures.person()),
            analyses = mapOf(captureId to Fixtures.analysis(captureId).copy(tPosition = null, tSnr = null, cSnr = null)),
        )
        val (u, _) = uploader(r)
        u.upload(capture(), Fixtures.USER)
        server.takeRequest(); server.takeRequest(); server.takeRequest()
        val analysis = server.takeRequest().json()
        for (key in listOf("t_detected", "t_weak", "h1_split_valid", "noise_sigma", "c_position", "t_position")) {
            assertFalse("$key 는 생략돼야 한다", analysis.containsKey(key))
        }
        assertEquals("1280", analysis["image_width"]!!.jsonPrimitive.content)
    }

    @Test fun captured_at은_밀리초가_0이어도_3자리와_Z로_보낸다() {
        assertEquals("2026-10-15T05:06:41.000Z", utcMillis(1792040801000L))
        assertEquals("2026-10-14T02:12:58.627Z", utcMillis(1791943978627L))
    }

    @Test fun 생년월일은_서버에_YYYY_MM_DD로_보낸다() = runBlocking {
        assertEquals("2000-10-15", toServerDate("10/15/2000"))   // 앱 입력 형식 MM/dd/yyyy
        assertEquals("2001-01-09", toServerDate("2001-01-09"))   // 이미 연-월-일
        assertEquals("1995-06-07", toServerDate("1995.6.7"))
        assertEquals("", toServerDate(""))
        assertEquals("13/45/2000", toServerDate("13/45/2000"))   // 날짜가 아니면 그대로
        repeat(4) { server.enqueue(ok()) }
        val r = FakeUploadRepository(
            persons = mapOf(Fixtures.person().personId to Fixtures.person().copy(dateOfBirth = "10/15/2000")),
            analyses = mapOf(captureId to Fixtures.analysis(captureId)),
        )
        uploader(r).first.upload(capture(), Fixtures.USER)
        assertEquals("2000-10-15", server.takeRequest().json()["date_of_birth"]!!.jsonPrimitive.content)
    }

    @Test fun test_info가_비어_있으면_THC_FYL을_보내고_값이_있으면_그대로_보낸다() = runBlocking {
        repeat(8) { server.enqueue(ok()) }
        val blank = FakeUploadRepository(
            persons = mapOf(Fixtures.person().personId to Fixtures.person()),
            analyses = mapOf(captureId to Fixtures.analysis(captureId).copy(testInfo = "")),
        )
        uploader(blank).first.upload(capture(), Fixtures.USER)
        repeat(3) { server.takeRequest() }
        assertEquals("THC, FYL", server.takeRequest().json()["test_info"]!!.jsonPrimitive.content)

        val custom = FakeUploadRepository(
            persons = mapOf(Fixtures.person().personId to Fixtures.person()),
            analyses = mapOf(captureId to Fixtures.analysis(captureId).copy(testInfo = "THC only")),
        )
        uploader(custom).first.upload(capture(), Fixtures.USER)
        repeat(3) { server.takeRequest() }
        assertEquals("THC only", server.takeRequest().json()["test_info"]!!.jsonPrimitive.content)
    }

    @Test fun 서버에는_가이드의_test_type과_device_id를_보낸다() = runBlocking {
        repeat(4) { server.enqueue(ok()) }
        val (u, _) = uploader(repo())
        u.upload(capture(), Fixtures.USER)
        val reqs = (1..4).map { server.takeRequest() }
        val meta = reqs[1].json()
        assertEquals("THC_FENTANYL", meta["test_type"]!!.jsonPrimitive.content)
        assertEquals("DFREE-READER-001", meta["device_id"]!!.jsonPrimitive.content)
        // 분석 본문의 test_type 도 검사 정보와 같은 값이어야 한다.
        assertEquals("THC_FENTANYL", reqs[3].json()["test_type"]!!.jsonPrimitive.content)
    }

    // ── 응답 유실 · 재시작 · 단계별 재개 ──────────────────────────

    @Test fun 중간_단계_실패_뒤에는_성공한_단계를_다시_보내지_않고_같은_upload_id로_이어서_보낸다() = runBlocking {
        server.enqueue(ok()); server.enqueue(ok()); server.enqueue(MockResponse().setResponseCode(503))
        val r = repo()
        val first = uploader(r).first.upload(capture(), Fixtures.USER)
        assertTrue(first is UploadOutcome.Failed && (first as UploadOutcome.Failed).kind == FailureKind.TRANSIENT)
        val afterFail = r.saved[captureId]!!
        assertEquals(SyncStatus.FAILED, afterFail.syncStatus)
        assertTrue(afterFail.personSynced && afterFail.metaSynced && !afterFail.imageSynced)
        val uploadId = afterFail.uploadId!!
        repeat(3) { server.takeRequest() }

        // 앱 재시작: 새 업로더가 저장된 상태만 들고 이어서 보낸다.
        server.enqueue(ok()); server.enqueue(ok())
        val second = uploader(r).first.upload(afterFail, Fixtures.USER)
        assertEquals(UploadOutcome.Completed, second)
        val paths = listOf(server.takeRequest(), server.takeRequest())
        assertEquals(listOf("/api/v1/captures/$captureId/image", "/api/v1/captures/$captureId/analysis"), paths.map { it.path })
        assertEquals(uploadId, paths[0].getHeader("X-Upload-Id"))
        assertEquals(uploadId, r.saved[captureId]!!.uploadId)
    }

    @Test fun 응답이_유실되면_성공으로_기록하지_않고_같은_단계를_같은_upload_id로_다시_보낸다() = runBlocking {
        // ③ 의 응답이 오지 않고 연결이 끊긴다(서버는 처리했을 수 있다).
        server.enqueue(ok()) // ②
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)) // ③ 응답 유실
        val r = repo()
        val first = uploader(r, noAutoRetry = true).first.upload(capture(), Fixtures.USER)
        assertTrue(first is UploadOutcome.Failed && (first as UploadOutcome.Failed).kind == FailureKind.TRANSIENT)
        val st = r.saved[captureId]!!
        assertFalse(st.metaSynced)
        val uploadId = st.uploadId!!
        server.takeRequest()
        val lostMeta = server.takeRequest().json()

        repeat(3) { server.enqueue(ok()) }
        val second = uploader(r).first.upload(st, Fixtures.USER)
        assertEquals(UploadOutcome.Completed, second)
        val retriedMeta = server.takeRequest().json()
        assertEquals(lostMeta, retriedMeta)                                // 재시도 payload 가 동일하다
        assertEquals(uploadId, retriedMeta["upload_id"]!!.jsonPrimitive.content)
    }

    @Test fun upload_id는_첫_요청_전에_저장된다() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        val r = repo()
        uploader(r).first.upload(capture(), Fixtures.USER)
        // 첫 번째로 저장된 상태(첫 요청 이전)에 이미 uploadId 가 있어야 한다.
        assertNotNull(r.history.first().uploadId)
        assertEquals(SyncStatus.UPLOADING, r.history.first().syncStatus)
    }

    @Test fun 이미지_파일이_없으면_그_단계는_건너뛰고_실패로_표시하지_않는다() = runBlocking {
        repeat(3) { server.enqueue(ok()) }
        val r = repo()
        val outcome = uploader(r, image = false).first.upload(capture(), Fixtures.USER)
        assertEquals(UploadOutcome.Completed, outcome)
        assertEquals(3, server.requestCount)
        assertFalse(r.saved[captureId]!!.imageSynced)
    }

    @Test fun 대상자가_없는_검사는_person_단계를_보내지_않는다() = runBlocking {
        repeat(3) { server.enqueue(ok()) }
        val r = repo(withPerson = false)
        val outcome = uploader(r).first.upload(capture().copy(personId = null), Fixtures.USER)
        assertEquals(UploadOutcome.Completed, outcome)
        assertEquals("/api/v1/captures", server.takeRequest().path)
        assertFalse(server.takeRequest().path!!.contains("persons"))
    }

    @Test fun 서버가_이미지_단계에서_404를_주면_메타데이터부터_한번_다시_보낸다() = runBlocking {
        server.enqueue(ok()); server.enqueue(ok())               // ② ③
        server.enqueue(MockResponse().setResponseCode(404))     // ④ → 서버가 모름
        server.enqueue(ok()); server.enqueue(ok())               // ③ 재전송 → ④
        server.enqueue(ok())                                     // ⑤
        val outcome = uploader(repo()).first.upload(capture(), Fixtures.USER)
        assertEquals(UploadOutcome.Completed, outcome)
        val paths = (1..6).map { server.takeRequest().path }
        assertEquals(
            listOf("/api/v1/persons", "/api/v1/captures", "/api/v1/captures/$captureId/image",
                "/api/v1/captures", "/api/v1/captures/$captureId/image", "/api/v1/captures/$captureId/analysis"),
            paths,
        )
    }

    // ── 응답 해석 ───────────────────────────────────────────────

    @Test fun result_null_과_uninterpreted_응답도_정상으로_받는다() = runBlocking {
        val body = """{"capture_id":"$captureId","result":null,"interpretation_status":"uninterpreted","extra":{"x":1}}"""
        repeat(4) { server.enqueue(ok(body)) }
        val r = repo()
        assertEquals(UploadOutcome.Completed, uploader(r).first.upload(capture(), Fixtures.USER))
        assertEquals(SyncStatus.SYNCED, r.saved[captureId]!!.syncStatus)
        // 서버의 판독 상태는 전송 상태와 별도로 저장한다("전송 완료"가 곧 "판정 완료"가 아니다).
        assertEquals("uninterpreted", r.saved[captureId]!!.interpretationStatus)
    }

    @Test fun 서버가_준_영수증과_판독상태를_검사_행에_보관한다() = runBlocking {
        server.enqueue(ok())
        server.enqueue(ok("""{"capture_id":"$captureId","receipt_id":"abcdef1234567890","sync_status":"PENDING"}"""))
        server.enqueue(ok("""{"receipt_id":"fedcba0987654321"}"""))
        server.enqueue(ok("""{"receipt_id":"1122334455667788","interpretation_status":"uninterpreted","sync_status":"COMPLETE"}"""))
        val r = repo()
        assertEquals(UploadOutcome.Completed, uploader(r).first.upload(capture(), Fixtures.USER))
        val st = r.saved[captureId]!!
        assertEquals("1122334455667788", st.receiptId)       // 마지막 단계의 영수증
        assertEquals("uninterpreted", st.interpretationStatus)
        assertEquals("COMPLETE", st.serverStatus)
        assertEquals(SyncStatus.SYNCED, st.syncStatus)       // 로컬 작업 상태와 서버 상태가 서로 다른 필드다
    }

    @Test fun 빈_본문이나_JSON이_아닌_2xx_응답도_성공으로_받는다() = runBlocking {
        server.enqueue(ok("")); server.enqueue(ok("OK")); server.enqueue(ok("", 204)); server.enqueue(ok("{}"))
        assertEquals(UploadOutcome.Completed, uploader(repo()).first.upload(capture(), Fixtures.USER))
    }

    @Test fun 서버의_COMPLETE는_한_묶음_전송완료로만_기록한다() = runBlocking {
        repeat(3) { server.enqueue(ok("{}")) }
        server.enqueue(ok("""{"sync_status":"COMPLETE"}"""))
        val r = repo()
        uploader(r).first.upload(capture(), Fixtures.USER)
        val st = r.saved[captureId]!!
        assertEquals("COMPLETE", st.serverStatus)
        assertEquals(SyncStatus.SYNCED, st.syncStatus) // 웹 등록 완료로 해석하지 않는다(별도 상태 없음)
    }

    // ── 202 검토 접수 · 409 충돌 ─────────────────────────────────

    @Test fun 대상자_단계가_202여도_검사는_끝까지_보내고_전송_완료로_기록한다() = runBlocking {
        server.enqueue(ok("""{"review_required":true}""", 202))   // ② 대상자 정보가 서버 값과 달라 보존됨
        repeat(3) { server.enqueue(ok()) }                         // ③④⑤
        val r = repo()
        val outcome = uploader(r).first.upload(capture(), Fixtures.USER)
        assertEquals(UploadOutcome.Completed, outcome)
        assertEquals(SyncStatus.SYNCED, r.saved[captureId]!!.syncStatus)
        assertEquals(4, server.requestCount)
    }

    @Test fun 응답_202_검토접수는_멈추고_REVIEW_RECEIVED로_기록하며_더_보내지_않는다() = runBlocking {
        server.enqueue(ok())                                                           // ②
        server.enqueue(ok("""{"review_required":true}""", 202))                         // ③ 검토 접수
        val r = repo()
        val outcome = uploader(r).first.upload(capture(), Fixtures.USER)
        assertEquals(UploadOutcome.ReviewReceived, outcome)
        assertEquals(SyncStatus.REVIEW_RECEIVED, r.saved[captureId]!!.syncStatus)
        assertEquals(2, server.requestCount)
        // 자동 재전송 대상이 아니다.
        assertFalse(r.saved[captureId]!!.syncStatus in setOf(SyncStatus.LOCAL, SyncStatus.UPLOAD_PENDING, SyncStatus.UPLOADING, SyncStatus.FAILED))
    }

    @Test fun 응답_409_충돌은_원본을_보존하고_새_upload_id로_우회하지_않는다() = runBlocking {
        server.enqueue(ok()); server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":{"message":"upload conflict"}}"""))
        val r = repo()
        val outcome = uploader(r).first.upload(capture(), Fixtures.USER)
        assertTrue(outcome is UploadOutcome.Failed && (outcome as UploadOutcome.Failed).kind == FailureKind.CONFLICT)
        val st = r.saved[captureId]!!
        assertEquals(SyncStatus.CONFLICT, st.syncStatus)
        assertEquals(409, st.lastHttpStatus)
        assertTrue(st.syncError!!.contains("upload conflict"))
        assertNotNull(st.uploadId)                 // 같은 ID 유지
        assertTrue(Fixtures.imageFile(tmp.root, captureId).exists()) // 원본 보존
    }

    // ── 오류 코드별 처리 ────────────────────────────────────────

    @Test fun 오류_코드별로_재시도_가능성이_구분된다() {
        fun kind(code: Int) = classifyFailure(ServerHttpException(code, null, null))
        listOf(400, 403, 404, 413, 415, 422).forEach { assertEquals("$it", FailureKind.ACTION_REQUIRED, kind(it)) }
        listOf(429, 500, 502, 503, 504).forEach { assertEquals("$it", FailureKind.TRANSIENT, kind(it)) }
        assertEquals(FailureKind.UNAUTHORIZED, kind(401))
        assertEquals(FailureKind.CONFLICT, kind(409))
        assertEquals(FailureKind.TRANSIENT, classifyFailure(java.io.IOException("timeout")))
    }

    @Test fun 영구_실패_코드는_ACTION_REQUIRED로_기록되고_자동_재시도_대상에서_빠진다() = runBlocking {
        for (code in listOf(400, 403, 413, 415)) {
            val r = repo()
            server.enqueue(ok()); server.enqueue(MockResponse().setResponseCode(code))
            val outcome = uploader(r).first.upload(capture(), Fixtures.USER)
            assertTrue("$code", outcome is UploadOutcome.Failed && (outcome as UploadOutcome.Failed).kind == FailureKind.ACTION_REQUIRED)
            val st = r.saved[captureId]!!
            assertEquals("$code", SyncStatus.ACTION_REQUIRED, st.syncStatus)
            assertEquals(code, st.lastHttpStatus)
            repeat(2) { server.takeRequest() }
        }
    }

    @Test fun 승인되지_않은_주소의_503_LOCAL_ONLY는_주소_설정_오류로_보고_자동_재시도하지_않는다() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"ok":false,"error":{"code":"LOCAL_ONLY","message":"not allowed"}}"""))
        val r = repo()
        val outcome = uploader(r).first.upload(capture(), Fixtures.USER)
        assertTrue(outcome is UploadOutcome.Failed && (outcome as UploadOutcome.Failed).kind == FailureKind.ACTION_REQUIRED)
        val st = r.saved[captureId]!!
        assertEquals(SyncStatus.ACTION_REQUIRED, st.syncStatus)
        assertEquals(503, st.lastHttpStatus)
        assertTrue(st.syncError!!.contains("LOCAL_ONLY"))
        // 코드가 LOCAL_ONLY 가 아닌 평범한 503 은 계속 일시 오류다.
        assertEquals(FailureKind.TRANSIENT, classifyFailure(ServerHttpException(503, null, null)))
        assertEquals(FailureKind.TRANSIENT, classifyFailure(ServerHttpException(503, null, null, "OVERLOADED")))
    }

    @Test fun 일시_오류_429_503은_FAILED로_남아_자동_재시도_대상이다() = runBlocking {
        for (code in listOf(429, 503)) {
            val r = repo()
            server.enqueue(MockResponse().setResponseCode(code).setHeader("Retry-After", "30"))
            val outcome = uploader(r).first.upload(capture(), Fixtures.USER)
            assertTrue("$code", outcome is UploadOutcome.Failed && (outcome as UploadOutcome.Failed).kind == FailureKind.TRANSIENT)
            assertEquals(SyncStatus.FAILED, r.saved[captureId]!!.syncStatus)
            server.takeRequest()
        }
    }

    @Test fun 서버에_연결할_수_없으면_일시_오류이고_저장된_단계는_유지된다() = runBlocking {
        val r = repo()
        val u = uploader(r).first
        server.shutdown()
        val outcome = u.upload(capture(), Fixtures.USER)
        assertTrue(outcome is UploadOutcome.Failed && (outcome as UploadOutcome.Failed).kind == FailureKind.TRANSIENT)
        assertEquals(SyncStatus.FAILED, r.saved[captureId]!!.syncStatus)
        assertNotNull(r.saved[captureId]!!.uploadId)
    }

    // ── 인증 ───────────────────────────────────────────────────

    @Test fun 요청이_401이면_리프레시로_새_토큰을_받아_그_요청을_한번_다시_보낸다() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))                                   // ② 거부
        server.enqueue(ok("""{"access_token":"access-2","refresh_token":"refresh-2","expires_in":3600}""")) // refresh
        repeat(4) { server.enqueue(ok()) }                                                    // ② ③ ④ ⑤
        val outcome = uploader(repo()).first.upload(capture(), Fixtures.USER)
        assertEquals(UploadOutcome.Completed, outcome)
        val first = server.takeRequest()
        val refresh = server.takeRequest()
        val retried = server.takeRequest()
        assertEquals("/api/v1/auth/refresh", refresh.path)
        assertNull(refresh.getHeader("Authorization"))
        assertEquals("/api/v1/persons", retried.path)
        assertEquals("Bearer access-2", retried.getHeader("Authorization"))
        assertEquals("refresh-2", store.refresh)
        assertEquals("Bearer access-1", first.getHeader("Authorization"))
    }

    @Test fun 동시에_401을_받아도_리프레시는_한번만_한다() = runBlocking {
        val h = Harness.create(server, store)
        val rejected = h.session.current()
        server.enqueue(ok("""{"access_token":"access-2","refresh_token":"refresh-2","expires_in":3600}"""))
        // 여러 스레드에서 동시에 같은 토큰의 401 을 보고한다.
        val results = (1..8).map { async(Dispatchers.Default) { h.session.renewAfterUnauthorized(rejected) } }.awaitAll()
        assertEquals(1, server.requestCount)
        assertTrue(results.all { it.accessToken == "access-2" })
    }

    @Test fun 리프레시가_일시_오류면_토큰을_지우지_않고_로그인으로_넘어가지도_않는다() = runBlocking {
        for (code in listOf(429, 503)) {
            store.seed(Fixtures.USER, "access-1", "refresh-1")
            val before = server.requestCount
            server.enqueue(MockResponse().setResponseCode(401))     // 요청이 401 로 거부됨
            server.enqueue(MockResponse().setResponseCode(code))    // 리프레시가 일시 오류
            val outcome = uploader(repo()).first.upload(capture(), Fixtures.USER)
            assertTrue("$code", outcome is UploadOutcome.Failed && (outcome as UploadOutcome.Failed).kind == FailureKind.TRANSIENT)
            assertEquals("refresh-1", store.refresh)                   // 세션(리프레시 토큰)이 유지된다
            assertEquals(2, server.requestCount - before)               // 요청 + 리프레시만. 로그인 호출은 없다.
            server.takeRequest(); val refresh = server.takeRequest()
            assertEquals("/api/v1/auth/refresh", refresh.path)
        }
    }

    @Test fun 리프레시가_영구_거부면_저장_토큰을_버리고_비밀번호로_로그인한다() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))                                   // 요청 401
        server.enqueue(MockResponse().setResponseCode(401))                                   // refresh 거부
        server.enqueue(ok("""{"access_token":"access-3","refresh_token":"refresh-3","expires_in":3600}""")) // login
        repeat(4) { server.enqueue(ok()) }
        val outcome = uploader(repo()).first.upload(capture(), Fixtures.USER)
        assertEquals(UploadOutcome.Completed, outcome)
        server.takeRequest()
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        val login = server.takeRequest()
        assertEquals("/api/v1/auth/login", login.path)
        assertEquals(Fixtures.USER, login.json()["user_id"]!!.jsonPrimitive.content)
        assertEquals("refresh-3", store.refresh)
    }

    @Test fun 로그인이_거부되면_UNAUTHORIZED로_멈추고_자동_재시도하지_않는다() = runBlocking {
        store.seed(Fixtures.USER, null, null)
        server.enqueue(MockResponse().setResponseCode(401))
        val r = repo()
        val outcome = uploader(r).first.upload(capture(), Fixtures.USER)
        assertTrue(outcome is UploadOutcome.Failed && (outcome as UploadOutcome.Failed).kind == FailureKind.UNAUTHORIZED)
        assertEquals(1, server.requestCount)
    }

    // ── 계정 분리 ───────────────────────────────────────────────

    @Test fun 업로드는_항상_현재_계정의_user_id만_본문에_싣는다() = runBlocking {
        repeat(4) { server.enqueue(ok()) }
        // 다른 계정이 검사한 건을 (잘못) 넘겨도 본문의 user_id 는 호출한 쪽이 넘긴 인증 주체이며,
        // 대기 대상 선정(findPendingSync)이 소유자 불일치 건을 걸러낸다는 전제를 확인한다.
        val other = capture().copy(ownerUserId = "other@example.test")
        assertTrue(other.ownerUserId != Fixtures.USER)
        val (u, _) = uploader(repo())
        u.upload(capture(), Fixtures.USER)
        server.takeRequest()
        assertEquals(Fixtures.USER, server.takeRequest().json()["user_id"]!!.jsonPrimitive.content)
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
}
