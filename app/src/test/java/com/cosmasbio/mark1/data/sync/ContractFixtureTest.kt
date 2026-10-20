package com.cosmasbio.mark1.data.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

/**
 * 앱의 **실제 직렬화기**로 만든 요청을 모의 서버에서 받아 fixture 파일로 저장한다.
 * 개인정보·계정·토큰이 없는 합성(synthetic) 값만 쓴다. 출력 위치는 시스템 속성 `fixture.out`
 * (기본 `build/fixtures`)이고, 저장소 `docs/fixtures/` 에 복사해 팀에 전달한다.
 */
class ContractFixtureTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: MockWebServer
    private val pretty = Json { prettyPrint = true }
    private val captureId = "22222222-2222-4222-8222-222222222222"

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    private fun out(): File = File(System.getProperty("fixture.out") ?: "build/fixtures").also { it.mkdirs() }

    @Test fun 요청_fixture를_실제_직렬화기로_생성한다() = runBlocking {
        val store = FakeTokenStore()   // 토큰 없음 → 로그인부터
        val h = Harness.create(server, store)
        server.enqueue(MockResponse().setBody("""{"access_token":"<synthetic>","refresh_token":"<synthetic>","expires_in":3600}"""))
        repeat(4) { server.enqueue(MockResponse().setResponseCode(200).setBody("{}")) }
        val image = Fixtures.imageFile(tmp.root, captureId)
        val repo = FakeUploadRepository(
            persons = mapOf(Fixtures.person().personId to Fixtures.person()),
            analyses = mapOf(captureId to Fixtures.analysis(captureId)),
        )
        // 앱이 촬영 직후 계산해 두는 원본 SHA-256 을 흉내 낸다(③ 본문의 image_sha256 과 ④ 정보가 같아야 한다).
        val originalSha = MessageDigest.getInstance("SHA-256").digest(image.readBytes()).joinToString("") { "%02x".format(it) }
        val capture = Fixtures.capture(captureId, image.absolutePath).copy(imageSha256 = originalSha)
        CaptureUploader(repo, h.session).upload(capture, Fixtures.USER)

        val login = server.takeRequest()
        val person = server.takeRequest()
        val meta = server.takeRequest()
        val imageReq = server.takeRequest()
        val analysis = server.takeRequest()

        fun write(name: String, json: String) =
            File(out(), name).writeText(pretty.encodeToString(JsonObject.serializer(), Json.parseToJsonElement(json).jsonObject) + "\n")

        // 비밀번호는 fixture 에 넣지 않는다(필드 모양만 보여주는 자리 표시).
        write("01_login_request.json", login.body.readUtf8().replace("pw-for-tests", "<password>"))
        write("02_person_request.json", person.body.readUtf8())
        write("03_capture_meta_request.json", meta.body.readUtf8())
        write("05_analysis_request.json", analysis.body.readUtf8())

        val sha = MessageDigest.getInstance("SHA-256").digest(image.readBytes()).joinToString("") { "%02x".format(it) }
        val imageInfo = buildJsonObject {
            put("note", "synthetic bytes (PNG 시그니처로 시작하지만 실제 이미지가 아님)")
            put("method", "POST")
            put("path", imageReq.path)
            put("header_X-Upload-Id", imageReq.getHeader("X-Upload-Id") ?: "")
            put("multipart_part_name", "file")
            put("part_filename", image.name)
            put("part_content_type", "image/png")
            put("part_size_bytes", image.length())
            put("sha256_of_original_bytes", sha)
            put("resized_or_recompressed", false)
        }
        File(out(), "04_image_request_info.json").writeText(pretty.encodeToString(JsonObject.serializer(), imageInfo) + "\n")

        // 기대 응답(서버 계약이 아니라 앱이 정상으로 받아들이는 모양의 예시).
        val expected = buildJsonObject {
            put("note", "앱이 정상으로 해석하는 응답 예시(synthetic). 모르는 필드·빈 본문·result:null 도 허용한다.")
            put("example_200_flat", Json.parseToJsonElement("""{"capture_id":"$captureId","sync_status":"PENDING"}"""))
            put("example_200_uninterpreted", Json.parseToJsonElement("""{"result":null,"interpretation_status":"uninterpreted"}"""))
            put("example_202_review", Json.parseToJsonElement("""{"review_required":true}"""))
            put("example_error_envelope", Json.parseToJsonElement("""{"error":{"message":"..."}}"""))
        }
        File(out(), "06_expected_responses.json").writeText(pretty.encodeToString(JsonObject.serializer(), expected) + "\n")
    }
}
