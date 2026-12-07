package com.cosmasbio.mark1.data.sync

import com.cosmasbio.mark1.data.auth.ServerCredential
import com.cosmasbio.mark1.data.auth.TokenStore
import com.cosmasbio.mark1.data.local.AnalysisEntity
import com.cosmasbio.mark1.data.local.CaptureEntity
import com.cosmasbio.mark1.data.local.PersonEntity
import com.cosmasbio.mark1.data.local.SyncStatus
import com.cosmasbio.mark1.data.remote.ApiClient
import okhttp3.mockwebserver.MockWebServer
import java.io.File

/** 메모리 토큰 저장소. 실제 앱의 Keystore 저장소 대신 쓴다. */
class FakeTokenStore : TokenStore {
    var userId: String? = null
    var access: String? = null
    var refresh: String? = null
    var accessValid = false

    override fun loadValidToken(userId: String) = if (this.userId == userId && accessValid) access else null
    override fun loadRefreshToken(userId: String) = if (this.userId == userId) refresh else null
    override fun saveTokens(userId: String, accessToken: String, refreshToken: String, expiresInSeconds: Int): Boolean {
        if (expiresInSeconds <= 0) return false
        this.userId = userId
        access = accessToken
        refresh = refreshToken.ifBlank { null }
        accessValid = true
        return true
    }
    override fun clearAccessToken() { accessValid = false }
    override fun clearTokens() { access = null; refresh = null; accessValid = false }

    fun seed(user: String, accessToken: String?, refreshToken: String?) {
        userId = user; access = accessToken; refresh = refreshToken; accessValid = accessToken != null
    }
}

/** 메모리 저장소. 실제 Room 처럼 저장된 최신 상태만 남는다(앱 재시작 = 새 업로더에 이 상태를 다시 넘기는 것). */
class FakeUploadRepository(
    private val persons: Map<String, PersonEntity> = emptyMap(),
    private val analyses: Map<String, AnalysisEntity> = emptyMap(),
) : UploadRepository {
    val saved = mutableMapOf<String, CaptureEntity>()
    val history = mutableListOf<CaptureEntity>()

    override suspend fun person(personId: String?) = personId?.let { persons[it] }
    override suspend fun analysisOf(captureId: String) = analyses[captureId]
    override suspend fun save(capture: CaptureEntity) {
        saved[capture.captureId] = capture
        history += capture
    }
}

object Fixtures {
    const val USER = "inspector@example.test"

    fun person() = PersonEntity(
        personId = "11111111-1111-4111-8111-111111111111",
        name = "테스트 대상자",
        dateOfBirth = "1990-01-01",
        email = "",
        phoneNumber = "",
        organization = "",
        createdAt = 0L,
    )

    fun analysis(captureId: String) = AnalysisEntity(
        analysisId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
        captureId = captureId,
        testType = "Multi-Panel Drug Test",
        testInfo = "THC, FYL",
        imageWidth = 1280,
        imageHeight = 960,
        roiX = 0,
        roiY = 0,
        roiW = 0,
        roiH = 120,
        channelName = "green",
        noiseSigma = 0.0,
        cPosition = null,
        cSnr = 2.1081,
        tPosition = 235,
        tSnr = 3.0454,
        tDetected = false,
        tWeak = false,
        h1SplitValid = true,
        peakSeparationPx = 42.5,
        numPeaks = 0,
        rawJson = "{\"image_size\":[1280,960]}",
        analyzedAt = 0L,
    )

    /** 합성(synthetic) 이미지 바이트. 일부러 PNG 시그니처로 시작하지만 실제 이미지는 아니다. */
    fun imageFile(dir: File, captureId: String): File {
        val file = File(dir, "$captureId.png")
        file.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(2048) { (it * 31).toByte() })
        return file
    }

    fun capture(id: String, imagePath: String, personId: String? = person().personId) = CaptureEntity(
        captureId = id,
        personId = personId,
        deviceId = "COSMAS-TEST",
        capturedAt = 1_788_314_932_538L,
        localImagePath = imagePath,
        remoteImageKey = null,
        imageSha256 = "0".repeat(64),
        syncStatus = SyncStatus.UPLOAD_PENDING,
        ownerUserId = USER,
    )
}

/** 모의 서버와 인증 세션을 한 번에 만든다. */
class Harness(val server: MockWebServer, val store: FakeTokenStore, val session: ServerAuthSession) {
    companion object {
        /** [noAutoRetry] 가 true 면 OkHttp 가 끊어진 연결에서 같은 요청을 몰래 다시 보내지 않게 해서, "응답 유실"을 정확히 흉내 낸다. */
        fun create(server: MockWebServer, store: FakeTokenStore, noAutoRetry: Boolean = false): Harness {
            val mockUrl = server.url("/")
            val base = mockUrl.newBuilder().scheme("https").port(mockUrl.port).build().toString()
            val session = ServerAuthSession(
                baseUrl = base,
                store = store,
                credential = ServerCredential(Fixtures.USER, "pw-for-tests"),
                apiFactory = { url, token ->
                    ApiClient.create(url, token) { builder ->
                        // Only this JVM fixture routes requests to the local HTTP MockWebServer.
                        builder.addInterceptor { chain ->
                            val request = chain.request()
                            val target = request.url.newBuilder().scheme(mockUrl.scheme).host(mockUrl.host).port(mockUrl.port).build()
                            chain.proceed(request.newBuilder().url(target).build())
                        }
                        if (noAutoRetry) builder.retryOnConnectionFailure(false)
                    }
                },
            )
            return Harness(server, store, session)
        }
    }
}
