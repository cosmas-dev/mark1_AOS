package com.cosmasbio.mark1.data.sync

import com.cosmasbio.mark1.data.auth.ServerCredential
import com.cosmasbio.mark1.data.remote.ApiClient
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * **실제 서버**(local.properties 의 SYNC_BASE_URL)로 한 묶음을 보내 보는 확인용 테스트.
 *
 * 평소 테스트 실행에서는 돌지 않는다. `LIVE_SMOKE=1` 환경변수를 켰을 때만 실행한다:
 *   LIVE_SMOKE=1 ./gradlew :app:testDebugUnitTest --tests '*LiveWorkerSmokeTest*'
 *
 * - 계정은 local.properties 의 ADMIN_ID / ADMIN_PW 를 읽는다(출력하지 않는다).
 * - 보내는 대상자·이미지·분석 값은 모두 합성(synthetic)이며, 이름에 SYNTHETIC-TEST 를 붙인다.
 * - 로그에는 메서드·경로·상태 코드와 응답 본문만 남긴다. 요청 본문, 토큰, 비밀번호는 기록하지 않는다
 *   (로그인·갱신 응답은 필드 이름과 expires_in 만 기록).
 */
class LiveWorkerSmokeTest {
    @get:Rule val tmp = TemporaryFolder()

    private val log = StringBuilder()
    private fun note(line: String) { log.appendLine(line); println(line) }

    private fun localProps(): Properties = Properties().apply {
        val f = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "local.properties") }.firstOrNull { it.exists() }
        f?.inputStream()?.use { load(it) }
    }

    @Test fun 실제_서버로_한_묶음을_보내_본다() = runBlocking {
        assumeTrue("LIVE_SMOKE=1 일 때만 실행", System.getenv("LIVE_SMOKE") == "1")
        val props = localProps()
        val base = props.getProperty("SYNC_BASE_URL").orEmpty().trim()
        val userId = props.getProperty("ADMIN_ID").orEmpty().trim()
        val password = props.getProperty("ADMIN_PW").orEmpty()
        assumeTrue("local.properties 에 SYNC_BASE_URL / ADMIN_ID / ADMIN_PW 가 필요", base.isNotBlank() && userId.isNotBlank() && password.isNotBlank())
        note("base=$base")

        // 요청·응답 요약만 기록하는 인터셉터(요청 본문·토큰은 기록하지 않는다).
        val logger = Interceptor { chain ->
            val req = chain.request()
            val resp = chain.proceed(req)
            val p = req.url.encodedPath
            val peek = resp.peekBody(2000).string()
            val shown = if (p.endsWith("/auth/login") || p.endsWith("/auth/refresh")) {
                val keys = Regex("\"([A-Za-z_]+)\"\\s*:").findAll(peek).map { it.groupValues[1] }.toList()
                val exp = Regex("\"expires_in\"\\s*:\\s*(\\d+)").find(peek)?.groupValues?.get(1)
                "keys=$keys expires_in=$exp"
            } else peek.take(400)
            note("${req.method} $p -> ${resp.code}  $shown")
            resp
        }
        val store = FakeTokenStore()
        val session = ServerAuthSession(
            baseUrl = base,
            store = store,
            credential = ServerCredential(userId, password),
            apiFactory = { url, token -> ApiClient.create(url, token) { it.addInterceptor(logger) } },
        )

        // 합성 데이터: 이름에 SYNTHETIC-TEST, 실제로 열리는 작은 PNG.
        val captureId = UUID.randomUUID().toString()
        val image = File(tmp.root, "$captureId.png").also { it.writeBytes(validPng(64, 64)) }
        val sha = MessageDigest.getInstance("SHA-256").digest(image.readBytes()).joinToString("") { "%02x".format(it) }
        val person = Fixtures.person().copy(personId = UUID.randomUUID().toString(), name = "SYNTHETIC-TEST 앱 연동 시험")
        val repo = FakeUploadRepository(
            persons = mapOf(person.personId to person),
            analyses = mapOf(captureId to Fixtures.analysis(captureId)),
        )
        val capture = Fixtures.capture(captureId, image.absolutePath, person.personId)
            .copy(imageSha256 = sha, ownerUserId = userId, deviceId = "SYNTHETIC-TEST")
        note("capture_id=$captureId person_id=${person.personId} image_bytes=${image.length()} sha256=$sha")

        val outcome = CaptureUploader(repo, session).upload(capture, userId)
        val st = repo.saved[captureId]
        note("outcome=$outcome")
        note("saved: status=${st?.syncStatus} http=${st?.lastHttpStatus} err=${st?.syncError} upload_id=${st?.uploadId} " +
            "person=${st?.personSynced} meta=${st?.metaSynced} image=${st?.imageSynced} analysis=${st?.analysisSynced} server=${st?.serverStatus}")

        // 서버 세션 정리(로그아웃 호출도 함께 확인).
        session.logout()

        File("build").mkdirs()
        File("build/live-smoke.log").writeText(log.toString())
    }

    /** 외부 라이브러리 없이 만드는 작은 RGB PNG(IHDR + IDAT + IEND). 서버가 이미지를 열어 볼 수 있다. */
    private fun validPng(w: Int, h: Int): ByteArray {
        val raw = java.io.ByteArrayOutputStream()
        for (y in 0 until h) {
            raw.write(0) // 필터 없음
            for (x in 0 until w) { raw.write(x * 4); raw.write(y * 4); raw.write(0x80) }
        }
        val deflater = Deflater().apply { setInput(raw.toByteArray()); finish() }
        val z = java.io.ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!deflater.finished()) z.write(buf, 0, deflater.deflate(buf))
        fun chunk(type: String, data: ByteArray): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val len = java.nio.ByteBuffer.allocate(4).putInt(data.size).array()
            val t = type.toByteArray(Charsets.US_ASCII)
            val crc = CRC32().apply { update(t); update(data) }.value
            out.write(len); out.write(t); out.write(data)
            out.write(java.nio.ByteBuffer.allocate(4).putInt(crc.toInt()).array())
            return out.toByteArray()
        }
        val ihdr = java.nio.ByteBuffer.allocate(13).putInt(w).putInt(h).put(8).put(2).put(0).put(0).put(0).array()
        return byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
            chunk("IHDR", ihdr) + chunk("IDAT", z.toByteArray()) + chunk("IEND", ByteArray(0))
    }
}
