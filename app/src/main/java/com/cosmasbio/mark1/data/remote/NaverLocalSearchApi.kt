package com.cosmasbio.mark1.data.remote

import com.cosmasbio.mark1.BuildConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

// --- NAVER 검색 API : 지역(Local) 검색 DTO ---
// 2026-07-31부로 신규 발급이 developers.naver.com에서 NCP 콘솔의 'NAVER API HUB'로
// 이전되었다. 엔드포인트/인증 헤더가 예전 오픈API와 다르다:
//   base url: naverapihub.apigw.ntruss.com (old: openapi.naver.com)
//   헤더: X-NCP-APIGW-API-KEY-ID / X-NCP-APIGW-API-KEY (old: X-Naver-Client-Id/-Secret)
// 응답 구조(total/items 등)는 기존과 동일.

@Serializable
data class LocalSearchItemDto(
    val title: String = "",
    val category: String = "",
    val telephone: String = "",
    val address: String = "",
    val roadAddress: String = "",
    // 실제 좌표에 10,000,000을 곱한 정수(문자열)로 내려온다. mapx = 경도, mapy = 위도.
    val mapx: String = "0",
    val mapy: String = "0",
)

@Serializable
data class LocalSearchResponseDto(val items: List<LocalSearchItemDto> = emptyList())

interface NaverLocalSearchApi {
    @GET("search/v1/local")
    suspend fun searchLocal(
        @Header("X-NCP-APIGW-API-KEY-ID") clientId: String,
        @Header("X-NCP-APIGW-API-KEY") clientSecret: String,
        @Query("query") query: String,
        @Query("display") display: Int = 20,
        // random = 정확도(유사도)순, comment = 리뷰 많은 순. 리뷰순은 검색어와 무관한 인기 병원이 앞서므로 정확도순을 쓴다.
        @Query("sort") sort: String = "random",
    ): LocalSearchResponseDto
}

/** 지도에 그대로 뿌릴 수 있게 정리한, 화면에서 쓰는 형태의 주변 장소 정보. */
data class NearbyPlace(
    val name: String,
    val category: String,
    val phone: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
)

object NaverLocalSearchClient {
    private const val COORD_SCALE = 10_000_000.0
    private val HTML_TAG_REGEX = Regex("<[^>]*>")

    private val api: NaverLocalSearchApi by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        Retrofit.Builder()
            .baseUrl("https://naverapihub.apigw.ntruss.com/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(NaverLocalSearchApi::class.java)
    }

    // 사용자가 흔히 쓰는 줄임말을 네이버 업종명에 맞춘다. (검색어와 업종 필터 모두에 사용)
    private val keywordAliases = mapOf(
        "신경정신과" to "정신건강의학과",
        "정신과" to "정신건강의학과",
        "소아과" to "소아청소년과",
        "비뇨기과" to "비뇨의학과",
    )

    // 검색어에 들어 있으면 결과를 해당 진료과로 좁힐 수 있는 업종명.
    private val departments = listOf(
        "정신건강의학과", "소아청소년과", "비뇨의학과", "이비인후과", "정형외과", "신경외과", "재활의학과",
        "가정의학과", "산부인과", "피부과", "신경과", "내과", "치과", "안과", "한의원",
    )

    private fun normalizeKeyword(keyword: String): String =
        keywordAliases.entries.fold(keyword.trim()) { acc, (alias, official) -> acc.replace(alias, official) }

    /**
     * 지역명 여러 개([regionPrefixes], 예: "수원시 권선구", "구운동", "수원시")를 각각 [keyword] 앞에 붙여
     * 검색한 뒤 합친다. 네이버 지역 검색은 한 번에 최대 5건만 주므로 지역 범위를 달리해 결과를 늘린다.
     * 검색어에 진료과가 들어 있으면 그 진료과 업종만 남긴다(하나도 없으면 그대로 둔다).
     */
    suspend fun searchNearby(regionPrefixes: List<String>, keyword: String): List<NearbyPlace> = coroutineScope {
        val normalized = normalizeKeyword(keyword)
        val queries = (regionPrefixes.ifEmpty { listOf("") }).map { "$it $normalized".trim() }.distinct()
        val results = queries.map { q -> async { runCatching { search(q) } } }.awaitAll()
        // 전부 실패했을 때만 오류로 알린다. 일부만 실패하면 받은 결과로 계속한다.
        results.firstOrNull { it.isSuccess } ?: throw results.first().exceptionOrNull() ?: IllegalStateException()
        val merged = results.flatMap { it.getOrDefault(emptyList()) }.distinctBy { it.name + "|" + it.address }
        val department = departments.firstOrNull { normalized.contains(it) }
        if (department == null) merged
        else merged.filter { it.category.contains(department) }.ifEmpty { merged }
    }

    /** [query] 그대로 지역 검색을 한 번 수행한다. 위치 기반 반경 검색이 아니라 텍스트 검색이다. */
    suspend fun search(query: String): List<NearbyPlace> {
        val response = api.searchLocal(
            clientId = BuildConfig.NAVER_SEARCH_CLIENT_ID,
            clientSecret = BuildConfig.NAVER_SEARCH_CLIENT_SECRET,
            query = query,
        )
        return response.items.mapNotNull { item ->
            val longitude = item.mapx.toDoubleOrNull()?.div(COORD_SCALE) ?: return@mapNotNull null
            val latitude = item.mapy.toDoubleOrNull()?.div(COORD_SCALE) ?: return@mapNotNull null
            NearbyPlace(
                name = item.title.replace(HTML_TAG_REGEX, ""),
                category = item.category,
                phone = item.telephone,
                address = item.roadAddress.ifBlank { item.address },
                latitude = latitude,
                longitude = longitude,
            )
        }
    }
}
