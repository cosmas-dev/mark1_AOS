package com.cosmasbio.mark1.data.remote

import com.cosmasbio.mark1.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Body
import retrofit2.Response
import okhttp3.ResponseBody
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

// --- DTO (서버 스키마와 snake_case 로 일치) ---

@Serializable
data class LoginRequestDto(
    @SerialName("user_id") val userId: String,
    val password: String,
)

@Serializable
data class RefreshRequestDto(@SerialName("refresh_token") val refreshToken: String)

@Serializable
data class TokenResponseDto(
    @SerialName("access_token") val accessToken: String,
    // 응답에 없으면 저장하지 않는다(만료 시 다시 로그인). 서버 응답 변화에 앱이 깨지지 않도록 선택으로 둔다.
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Int = 0,
)

@Serializable
data class PersonCreateDto(
    @SerialName("person_id") val personId: String,
    val name: String,
    @SerialName("date_of_birth") val dateOfBirth: String = "",
    val email: String = "",
    @SerialName("phone_number") val phoneNumber: String = "",
    val organization: String = "",
    @SerialName("region_name") val regionName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

@Serializable
data class CaptureCreateDto(
    @SerialName("capture_id") val captureId: String,
    /** 이 전송 묶음의 ID. 같은 묶음을 다시 보낼 때는 항상 같은 값이다. ④⑤ 요청에는 같은 값이 `X-Upload-Id` 헤더로 간다. */
    @SerialName("upload_id") val uploadId: String? = null,
    /** 검사자 = 로그인 계정 ID. */
    @SerialName("user_id") val userId: String? = null,
    @SerialName("person_id") val personId: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
    @SerialName("captured_at") val capturedAt: String,
    @SerialName("image_sha256") val imageSha256: String? = null,
    @SerialName("image_content_type") val imageContentType: String = "image/jpeg",
    @SerialName("contract_version") val contractVersion: String? = null,
    @SerialName("result_image_sha256") val resultImageSha256: String? = null,
    @SerialName("image_role") val imageRole: String? = null,
    @SerialName("source_image_sha256") val sourceImageSha256: String? = null,
    @SerialName("result_serial") val resultSerial: String? = null,
    @SerialName("result_issuer_id") val resultIssuerId: String? = null,
    @SerialName("result_sequence") val resultSequence: String? = null,
    @SerialName("payload_canonical") val payloadCanonical: String? = null,
    @SerialName("payload_hash") val payloadHash: String? = null,
    @SerialName("test_type") val testType: String = "",
)

@Serializable
data class AnalysisUploadDto(
    @SerialName("test_type") val testType: String = "",
    @SerialName("test_info") val testInfo: String = "",
    @SerialName("image_width") val imageWidth: Int = 0,
    @SerialName("image_height") val imageHeight: Int = 0,
    // 아래 측정값은 측정하지 못했으면 null로 두어 필드 자체를 보내지 않는다(0·false를 보내면 서버가 측정값으로 해석).
    @SerialName("roi_x") val roiX: Int? = null,
    @SerialName("roi_y") val roiY: Int? = null,
    @SerialName("roi_w") val roiW: Int? = null,
    @SerialName("roi_h") val roiH: Int? = null,
    @SerialName("channel_name") val channelName: String? = null,
    @SerialName("noise_sigma") val noiseSigma: Double? = null,
    @SerialName("c_position") val cPosition: Int? = null,
    @SerialName("c_snr") val cSnr: Double? = null,
    @SerialName("t_position") val tPosition: Int? = null,
    @SerialName("t_snr") val tSnr: Double? = null,
    @SerialName("t_detected") val tDetected: Boolean? = null,
    @SerialName("t_weak") val tWeak: Boolean? = null,
    @SerialName("h1_split_valid") val h1SplitValid: Boolean? = null,
    @SerialName("peak_separation_px") val peakSeparationPx: Double? = null,
    @SerialName("num_peaks") val numPeaks: Int? = null,
    @SerialName("raw_json") val rawJson: String = "",
)

// --- Retrofit API ---
//
// 모든 응답을 `Response<ResponseBody>` 로 받는다. 상태 코드(200/202/409/…)와 본문을 앱이 직접,
// 모르는 필드와 빈 본문에도 깨지지 않게 해석하기 위해서다([ServerReply] 참고).

interface Mark1Api {
    // Snapshot bodies have already been serialized. Send the stored bytes unchanged on every retry.
    @POST("api/v1/persons")
    suspend fun createFrozenPerson(@Body body: okhttp3.RequestBody): Response<ResponseBody>

    @POST("api/v1/captures")
    suspend fun createFrozenCapture(@Body body: okhttp3.RequestBody): Response<ResponseBody>

    @POST("api/v1/captures/{captureId}/analysis")
    suspend fun uploadFrozenAnalysis(@Path("captureId") captureId: String,
        @Header("X-Upload-Id") uploadId: String, @Body body: okhttp3.RequestBody): Response<ResponseBody>

    @GET("api/v1/capabilities")
    suspend fun capabilities(): Response<ResponseBody>

    @Multipart
    @POST("api/v1/captures/{captureId}/result-image")
    suspend fun uploadResultImage(@Path("captureId") captureId: String,
        @Header("X-Upload-Id") uploadId: String, @Part file: MultipartBody.Part): Response<ResponseBody>

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequestDto): Response<ResponseBody>

    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body body: RefreshRequestDto): Response<ResponseBody>

    /** 서버 세션을 끝낸다. 본문 규격이 알려지지 않아 Bearer 만 보낸다. */
    @POST("api/v1/auth/logout")
    suspend fun logout(): Response<ResponseBody>

    @POST("api/v1/persons")
    suspend fun createPerson(@Body body: PersonCreateDto): Response<ResponseBody>

    @POST("api/v1/captures")
    suspend fun createCapture(@Body body: CaptureCreateDto): Response<ResponseBody>

    @Multipart
    @POST("api/v1/captures/{captureId}/image")
    suspend fun uploadImage(
        @Path("captureId") captureId: String,
        @Header("X-Upload-Id") uploadId: String,
        @Part file: MultipartBody.Part,
    ): Response<ResponseBody>

    @POST("api/v1/captures/{captureId}/analysis")
    suspend fun uploadDualAnalysis(
        @Path("captureId") captureId: String,
        @Header("X-Upload-Id") uploadId: String,
        @Body body: kotlinx.serialization.json.JsonObject,
    ): Response<ResponseBody>

    @POST("api/v1/captures/{captureId}/analysis")
    suspend fun uploadAnalysis(
        @Path("captureId") captureId: String,
        @Header("X-Upload-Id") uploadId: String,
        @Body body: AnalysisUploadDto,
    ): Response<ResponseBody>
}

class InsecureServerUrlException : IllegalArgumentException("HTTPS is required for this server")

object ApiClient {
    // encodeDefaults = true: 앱이 가진 값(0, false, "")을 "생략"과 구분해 그대로 보낸다. null 은 보내지 않는다.
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    /**
     * [accessToken] 이 있으면 모든 요청에 Bearer 로 붙인다.
     * 토큰의 저장·재사용은 [com.cosmasbio.mark1.data.auth.ServerCredentialStore] 가 맡는다.
     */
    fun create(
        baseUrl: String,
        accessToken: String? = null,
        /** 테스트에서 OkHttp 설정(예: 자동 재전송 끄기)을 바꾸는 용도. 앱은 쓰지 않는다. */
        configure: (OkHttpClient.Builder) -> Unit = {},
    ): Mark1Api {
        val clientBuilder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .also(configure)

        val url = baseUrl.toHttpUrl()
        if (!url.isHttps && !(BuildConfig.DEBUG && url.host in setOf("localhost", "127.0.0.1"))) {
            throw InsecureServerUrlException()
        }
        clientBuilder.followSslRedirects(false)

        if (accessToken != null) {
            clientBuilder.addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("Authorization", "Bearer $accessToken")
                        .build()
                )
            }
        }

        return Retrofit.Builder()
            .baseUrl(if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/")
            .client(clientBuilder.build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(Mark1Api::class.java)
    }
}
