package com.cosmasbio.mark1.data.sync

import com.cosmasbio.mark1.data.integrity.*
import com.cosmasbio.mark1.data.local.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

class DualImageUploadTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: MockWebServer
    private lateinit var repo: FakeUploadRepository
    private lateinit var c: CaptureEntity
    private lateinit var uploader: CaptureUploader
    private val upload = "33333333-3333-4333-8333-333333333333"
    @Before fun setup() {
        server = MockWebServer().apply { start() }
        val id = "22222222-2222-4222-8222-222222222222"
        val source = Fixtures.imageFile(tmp.root, id)
        val result = tmp.newFile("result.png").apply { writeText("different immutable result bytes") }
        val a = Fixtures.analysis(id)
        val base = Fixtures.capture(id, source.path)
        val issuer = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        val payload = ResultPayload(appVersion="test", captureId=id, uploadId=upload, issuerId=issuer,
            resultSequence=9007199254740993L, resultSerial=ResultSerialGenerator.serial(issuer,9007199254740993L),
            capturedAtUtc=utcMillis(base.capturedAt),resultCreatedAtUtc="now",displayTimeZone="UTC",displayTimeText="test",
            sourceImageSha256=IntegrityHasher.sha256(source),localDeviceLabel="test",localTestType="test",
            channelName=a.channelName,cPosition=a.cPosition,tPosition=a.tPosition,tDetected=a.tDetected,tWeak=a.tWeak,h1SplitValid=a.h1SplitValid)
        c = base.copy(uploadId=upload, imageSha256=payload.sourceImageSha256, resultStatus=ResultStatus.READY,
            resultImagePath=result.path,resultSha256=IntegrityHasher.sha256(result),resultSerial=payload.resultSerial,
            resultIssuerId=issuer,resultSequence=payload.resultSequence,payloadCanonical=payload.canonical(),payloadHash=IntegrityHasher.sha256(payload.canonical()))
        repo=FakeUploadRepository(persons=emptyMap(),analyses=mapOf(id to a))
        val store=FakeTokenStore().apply { seed(Fixtures.USER,"access-1","refresh-1") }
        uploader=CaptureUploader(repo,Harness.create(server,store).session)
    }
    @After fun close() { server.shutdown() }
    private fun enqueue(body:String,code:Int=200) { server.enqueue(MockResponse().setResponseCode(code).setBody(body)) }
    private fun caps()=enqueue("""{"supported_contracts":["dual-image-v2"],"max_image_bytes":10485760,"max_image_side":8192,"max_image_pixels":16777216}""")
    private fun imageBody(result: Boolean = false, hash: String? = null) = buildJsonObject {
        put("capture_id", c.captureId); put("upload_id", upload)
        put("image_role", if (result) "WATERMARKED_RESULT" else "ORIGINAL")
        put("image_received", true); put("integrity_status", "VERIFIED")
        put("image_sha256", hash ?: if (result) c.resultSha256 else c.imageSha256)
        // The deployed original-image receipt omits the result number; the final PNG must echo it.
        if (result) put("result_serial", c.resultSerial)
        put("sync_status", "PENDING")
    }
    private fun image(result: Boolean = false, hash: String? = null) = enqueue(imageBody(result, hash).toString())
    private fun newUploader(repository: FakeUploadRepository): CaptureUploader {
        val store = FakeTokenStore().apply { seed(Fixtures.USER, "access-1", "refresh-1") }
        return CaptureUploader(repository, Harness.create(server, store).session)
    }

    @Test fun sends_hidden_registration_coordinates_and_region_with_person() = runBlocking {
        val location = com.cosmasbio.mark1.model.RegistrationLocation(
            "South Korea · Gyeonggi-do · Suwon", 37.2636, 127.0286, 5f, 1_700_000_000_000L)
        val person = Fixtures.person().copy(registrationLocation = location)
        val repository = FakeUploadRepository(persons = mapOf(person.personId to person),
            analyses = mapOf(c.captureId to Fixtures.analysis(c.captureId)))
        caps(); enqueue("{}"); enqueue("{}"); image(); image(true)
        enqueue("""{"sync_status":"COMPLETE"}""")
        assertEquals(UploadOutcome.Completed, newUploader(repository).upload(c.copy(personId = person.personId), Fixtures.USER))
        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("/api/v1/persons", request.path)
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(location.regionName, body["region_name"]!!.jsonPrimitive.content)
        assertEquals(location.latitude, body["latitude"]!!.jsonPrimitive.double, 0.0)
        assertEquals(location.longitude, body["longitude"]!!.jsonPrimitive.double, 0.0)
    }

    @Test fun sends_distinct_files_and_string_sequence_with_one_persisted_upload()=runBlocking {
        caps();enqueue("{}");image();image(true);enqueue("""{"sync_status":"COMPLETE","result":null,"interpretation_status":"uninterpreted"}""")
        assertEquals(UploadOutcome.Completed,uploader.upload(c,Fixtures.USER))
        assertEquals("/api/v1/capabilities",server.takeRequest().path)
        val metadata=Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("dual-image-v2",metadata["contract_version"]!!.jsonPrimitive.content)
        assertEquals(c.resultSerial, metadata["result_serial"]!!.jsonPrimitive.content)
        val payload = ResultPayload.decode(metadata["payload_canonical"]!!.jsonPrimitive.content)
        assertEquals(c.resultSerial, payload.resultSerial)
        assertTrue(metadata["result_sequence"]!!.jsonPrimitive.isString)
        assertEquals("9007199254740993",metadata["result_sequence"]!!.jsonPrimitive.content)
        for (stage in listOf("image","result-image","analysis")) {
            val r=server.takeRequest();assertEquals("/api/v1/captures/${c.captureId}/$stage",r.path);assertEquals(upload,r.getHeader("X-Upload-Id"))
            if(stage == "analysis") {
                val body=Json.parseToJsonElement(r.body.readUtf8()).jsonObject
                assertTrue(body.containsKey("c_position"));assertEquals(JsonNull,body["c_position"])
                assertEquals(false,body["t_detected"]!!.jsonPrimitive.boolean)
            }
        }
        val saved=repo.saved.getValue(c.captureId)
        assertTrue(saved.imageSynced && saved.resultImageSynced && saved.analysisSynced)
        assertTrue(java.io.File(c.localImagePath).exists())
        assertNotEquals(saved.localImagePath,saved.resultImagePath)
    }
    @Test fun unsupported_contract_does_not_send_metadata_or_fall_back()=runBlocking {
        enqueue("""{"supported_contracts":["legacy-v1"]}""")
        assertTrue(uploader.upload(c,Fixtures.USER) is UploadOutcome.Failed)
        assertEquals(1,server.requestCount)
    }
    @Test fun result_failure_resumes_without_resending_original_and_keeps_ids()=runBlocking {
        caps();enqueue("{}");image();enqueue("""{"error":{"code":"STORAGE_UNAVAILABLE"}}""",503)
        assertTrue(uploader.upload(c,Fixtures.USER) is UploadOutcome.Failed)
        val saved=repo.saved.getValue(c.captureId);assertTrue(saved.imageSynced);assertFalse(saved.resultImageSynced)
        repeat(4){server.takeRequest()}
        caps();image(true);enqueue("""{"sync_status":"COMPLETE"}""")
        assertEquals(UploadOutcome.Completed,uploader.upload(saved,Fixtures.USER))
        server.takeRequest();assertTrue(server.takeRequest().path!!.endsWith("/result-image"))
        assertEquals(upload,repo.saved.getValue(c.captureId).uploadId)
    }
    @Test fun mismatched_result_hash_stops_before_analysis()=runBlocking {
        caps();enqueue("{}");image();image(true,"0".repeat(64))
        assertTrue(uploader.upload(c,Fixtures.USER) is UploadOutcome.Failed)
        assertEquals(4,server.requestCount);assertFalse(repo.saved.getValue(c.captureId).analysisSynced)
    }
    @Test fun review_stops_without_claiming_verified_image()=runBlocking {
        caps();enqueue("{}");enqueue("""{"review_required":true,"sync_status":"PENDING"}""",202)
        assertEquals(UploadOutcome.ReviewReceived,uploader.upload(c,Fixtures.USER))
        assertFalse(repo.saved.getValue(c.captureId).imageSynced)
        assertEquals(3,server.requestCount)
    }
    @Test fun original_response_requires_identity_role_integrity_hash_and_receipt_and_retries_the_same_image() = runBlocking {
        for (field in listOf("capture_id", "upload_id", "image_role", "integrity_status", "image_sha256", "image_received")) {
            for (missing in listOf(true, false)) {
                val r = FakeUploadRepository(analyses = mapOf(c.captureId to Fixtures.analysis(c.captureId)))
                val before = server.requestCount
                val bad = imageBody().toMutableMap().apply {
                    if (missing) remove(field) else put(field, JsonNull)
                }
                caps(); enqueue("{}"); enqueue(JsonObject(bad).toString())
                val failed = newUploader(r).upload(c, Fixtures.USER) as UploadOutcome.Failed
                assertEquals(FailureKind.ACTION_REQUIRED, failed.kind)
                assertTrue(failed.error.message.orEmpty().contains("$field=${if (missing) "missing" else "mismatch"}"))
                val saved = r.saved.getValue(c.captureId)
                assertFalse(saved.imageSynced); assertFalse(saved.analysisSynced)
                assertEquals(3, server.requestCount - before)
                repeat(2) { server.takeRequest() }
                val initialImage = server.takeRequest().body.readUtf8().substringAfter("Content-Type:").substringBeforeLast("\r\n--")
                caps(); image(); image(true); enqueue("""{"sync_status":"COMPLETE"}""")
                assertEquals(UploadOutcome.Completed, newUploader(r).upload(saved, Fixtures.USER))
                server.takeRequest()
                val retry = server.takeRequest()
                assertEquals(upload, retry.getHeader("X-Upload-Id"))
                assertEquals(initialImage, retry.body.readUtf8().substringAfter("Content-Type:").substringBeforeLast("\r\n--"))
                repeat(2) { server.takeRequest() }
            }
        }
    }

    @Test fun original_serial_when_returned_must_match_the_saved_result_number() = runBlocking {
        for (serial in listOf(JsonNull, JsonPrimitive("another-result"), JsonPrimitive(c.resultSerial))) {
            val r = FakeUploadRepository(analyses = mapOf(c.captureId to Fixtures.analysis(c.captureId)))
            val body = JsonObject(imageBody().toMutableMap().apply { put("result_serial", serial) })
            caps(); enqueue("{}"); enqueue(body.toString())
            if (serial == JsonPrimitive(c.resultSerial)) {
                image(true); enqueue("""{"sync_status":"COMPLETE"}""")
                assertEquals(UploadOutcome.Completed, newUploader(r).upload(c, Fixtures.USER))
            } else {
                val failed = newUploader(r).upload(c, Fixtures.USER) as UploadOutcome.Failed
                assertEquals(FailureKind.ACTION_REQUIRED, failed.kind)
                assertTrue(failed.error.message.orEmpty().contains("result_serial=mismatch"))
                assertFalse(r.saved.getValue(c.captureId).imageSynced)
                assertFalse(r.saved.getValue(c.captureId).analysisSynced)
            }
        }
    }

    @Test fun result_serial_is_required_before_analysis_even_when_original_does_not_return_it() = runBlocking {
        for (serial in listOf(null, JsonNull, JsonPrimitive("another-result"))) {
            val r = FakeUploadRepository(analyses = mapOf(c.captureId to Fixtures.analysis(c.captureId)))
            val bad = JsonObject(imageBody(true).toMutableMap().apply {
                if (serial == null) remove("result_serial") else put("result_serial", serial)
            })
            val before = server.requestCount
            caps(); enqueue("{}"); image(); enqueue(bad.toString())
            val failed = newUploader(r).upload(c, Fixtures.USER) as UploadOutcome.Failed
            assertEquals(FailureKind.ACTION_REQUIRED, failed.kind)
            assertTrue(failed.error.message.orEmpty().contains("result_serial=${if (serial == null) "missing" else "mismatch"}"))
            val saved = r.saved.getValue(c.captureId)
            assertTrue(saved.imageSynced)
            assertFalse(saved.resultImageSynced)
            assertFalse(saved.analysisSynced)
            assertEquals(4, server.requestCount - before)
            caps(); image(true); enqueue("""{"sync_status":"COMPLETE"}""")
            assertEquals(UploadOutcome.Completed, newUploader(r).upload(saved, Fixtures.USER))
            assertEquals(c.uploadId, r.saved.getValue(c.captureId).uploadId)
            assertEquals(c.resultSerial, r.saved.getValue(c.captureId).resultSerial)
        }
    }

    @Test fun four_dot_analysis_uses_the_same_saved_serial_and_final_image_contract_as_lfa() = runBlocking {
        val a = Fixtures.analysis(c.captureId).copy(channelName = "DOT_INT8",
            rawJson = """{"source":"dot_dataset","not_for_diagnosis":true,"spots":[]}""")
        val payload = ResultPayload.decode(c.payloadCanonical!!).copy(channelName = a.channelName)
        val dot = c.copy(payloadCanonical = payload.canonical(), payloadHash = IntegrityHasher.sha256(payload.canonical()))
        val r = FakeUploadRepository(analyses = mapOf(c.captureId to a))
        caps(); enqueue("{}"); image(); image(true); enqueue("""{"sync_status":"COMPLETE"}""")
        assertEquals(UploadOutcome.Completed, newUploader(r).upload(dot, Fixtures.USER))
        server.takeRequest()
        val metadata = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(dot.resultSerial, metadata["result_serial"]!!.jsonPrimitive.content)
        assertEquals(dot.resultSerial, ResultPayload.decode(metadata["payload_canonical"]!!.jsonPrimitive.content).resultSerial)
        repeat(2) { server.takeRequest() }
        val analysis = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("DOT_INT8", analysis["channel_name"]!!.jsonPrimitive.content)
        assertEquals(a.rawJson, analysis["raw_json"]!!.jsonPrimitive.content)
        assertEquals(SyncStatus.SYNCED, r.saved.getValue(c.captureId).syncStatus)
    }

    @Test fun edited_person_link_and_analysis_cannot_change_saved_requests_after_restart() = runBlocking {
        val person = Fixtures.person()
        val a = Fixtures.analysis(c.captureId).copy(rawJson = "{ \"original\": [1, 2], \"unicode\": \"검사\" }")
        val r = FakeUploadRepository(persons = mapOf(person.personId to person), analyses = mapOf(c.captureId to a))
        caps(); enqueue("{}", 503) // Person response is lost; no stage is acknowledged.
        assertTrue(newUploader(r).upload(c, Fixtures.USER) is UploadOutcome.Failed)
        server.takeRequest()
        val firstPerson = server.takeRequest().body.readUtf8()
        val saved = r.saved.getValue(c.captureId)
        val frozen = UploadSnapshot.decode(requireNotNull(saved.uploadSnapshot))
        val replacement = person.copy(personId = "replacement-person", name = "Changed name")
        val edited = FakeUploadRepository(persons = mapOf(replacement.personId to replacement),
            analyses = mapOf(c.captureId to a.copy(rawJson = "{}", tPosition = 999, tDetected = true)))
        caps(); enqueue("{}"); enqueue("{}"); image(); image(true); enqueue("""{"sync_status":"COMPLETE"}""")
        assertEquals(UploadOutcome.Completed, newUploader(edited).upload(saved.copy(personId = replacement.personId), Fixtures.USER))
        server.takeRequest()
        assertEquals(firstPerson, server.takeRequest().body.readUtf8())
        assertEquals(frozen.metadata, server.takeRequest().body.readUtf8())
        repeat(2) { server.takeRequest() }
        assertEquals(frozen.analysis, server.takeRequest().body.readUtf8())
        assertEquals(saved.uploadSnapshot, edited.saved.getValue(c.captureId).uploadSnapshot)
        assertEquals(a.rawJson, Json.parseToJsonElement(frozen.analysis!!).jsonObject["raw_json"]!!.jsonPrimitive.content)
    }

    @Test fun analysis_response_loss_retries_identical_bytes_even_if_local_rows_are_removed() = runBlocking {
        caps(); enqueue("{}"); image(); image(true); enqueue("{}", 503)
        assertTrue(uploader.upload(c, Fixtures.USER) is UploadOutcome.Failed)
        repeat(4) { server.takeRequest() }
        val first = server.takeRequest().body.readUtf8()
        val saved = repo.saved.getValue(c.captureId)
        val empty = FakeUploadRepository()
        caps(); enqueue("""{"sync_status":"COMPLETE"}""")
        assertEquals(UploadOutcome.Completed, newUploader(empty).upload(saved, Fixtures.USER))
        server.takeRequest()
        assertEquals(first, server.takeRequest().body.readUtf8())
    }

    @Test fun lost_metadata_reply_reuses_original_body_without_adding_newly_linked_person() = runBlocking {
        caps(); enqueue("{}", 503)
        assertTrue(uploader.upload(c, Fixtures.USER) is UploadOutcome.Failed)
        server.takeRequest()
        val first = server.takeRequest().body.readUtf8()
        val saved = repo.saved.getValue(c.captureId)
        val person = Fixtures.person()
        val edited = FakeUploadRepository(persons = mapOf(person.personId to person))
        caps(); enqueue("{}"); image(); image(true); enqueue("""{"sync_status":"COMPLETE"}""")
        assertEquals(UploadOutcome.Completed, newUploader(edited).upload(saved.copy(personId = person.personId), Fixtures.USER))
        server.takeRequest()
        val retry = server.takeRequest()
        assertEquals("/api/v1/captures", retry.path)
        assertEquals(first, retry.body.readUtf8())
    }

    @Test fun image_received_must_be_a_boolean_not_a_string() = runBlocking {
        val body = imageBody().toMutableMap().apply { put("image_received", JsonPrimitive("true")) }
        caps(); enqueue("{}"); enqueue(JsonObject(body).toString())
        val failed = uploader.upload(c, Fixtures.USER) as UploadOutcome.Failed
        assertEquals(FailureKind.ACTION_REQUIRED, failed.kind)
        assertTrue(failed.error.message.orEmpty().contains("image_received=mismatch"))
        assertEquals(3, server.requestCount)
    }

    @Test fun first_upload_can_start_after_login_needed_without_any_previous_network_attempt() = runBlocking {
        caps(); enqueue("{}"); image(); image(true); enqueue("""{"sync_status":"COMPLETE"}""")
        assertEquals(UploadOutcome.Completed, uploader.upload(c.copy(syncStatus = SyncStatus.ACTION_REQUIRED), Fixtures.USER))
        assertNotNull(repo.saved.getValue(c.captureId).uploadSnapshot)
    }

    @Test fun old_inflight_request_without_snapshot_is_preserved_and_not_reconstructed() = runBlocking {
        val old = c.copy(metaSynced = true, syncStatus = SyncStatus.FAILED)
        val outcome = uploader.upload(old, Fixtures.USER) as UploadOutcome.Failed
        assertEquals(FailureKind.ACTION_REQUIRED, outcome.kind)
        assertEquals(0, server.requestCount)
        val saved = repo.saved.getValue(c.captureId)
        assertEquals(old.uploadId, saved.uploadId); assertTrue(saved.metaSynced)
        assertTrue(java.io.File(saved.localImagePath).exists())
    }

    @Test fun snapshot_is_persisted_before_any_request_and_corruption_cannot_be_rebuilt() = runBlocking {
        caps(); enqueue("{}", 503)
        assertTrue(uploader.upload(c, Fixtures.USER) is UploadOutcome.Failed)
        assertNotNull(repo.history.first().uploadSnapshot)
        val before = server.requestCount
        val saved = repo.saved.getValue(c.captureId)
        val failed = newUploader(repo).upload(saved.copy(uploadSnapshot = "invalid"), Fixtures.USER) as UploadOutcome.Failed
        assertEquals(FailureKind.ACTION_REQUIRED, failed.kind)
        assertEquals(before, server.requestCount)
    }

}
