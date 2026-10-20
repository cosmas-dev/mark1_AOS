package com.cosmasbio.mark1.data.remote

/** 요일별 진료시간. [open]/[close]가 null 이면 휴진. */
data class DayHours(val day: String, val open: String? = null, val close: String? = null)

data class HospitalReview(
    val nickname: String,
    /** "리뷰 12" 또는 "리뷰 12 · 사진 3" 같이 작성자 이름 아래에 보여줄 요약. */
    val authorSummary: String,
    val rating: Double,
    val content: String,
    /** "8월 7일 · 1번째 방문 · 예약" */
    val meta: String,
    /** 리뷰에 첨부된 사진 수. 0 이면 사진 영역을 숨긴다. */
    val photoCount: Int = 0,
)

/**
 * 병원 상세 화면에 쓰는 정보. 목록에서 쓰는 [HospitalExtraInfo]에 없는 것들(찜 수, 태그, 점심시간,
 * 요일별 진료시간, 진료과목, 주차, 가까운 지하철, 리뷰)을 담는다.
 *
 * 지금은 [MockHospitalDetailProvider]가 시안과 같은 값을 하드코딩해서 돌려준다.
 * 실제 데이터(건강보험심사평가원 진료시간·진료과목, 리뷰 등)가 준비되면 [HospitalDetailProvider]
 * 구현체만 교체하면 화면 코드는 그대로 쓸 수 있다.
 */
data class HospitalDetail(
    val favoriteCount: Int,
    val tags: List<String>,
    val lunchStart: String?,
    val lunchEnd: String?,
    val weeklyHours: List<DayHours>,
    val departments: List<String>,
    val parkingAvailable: Boolean,
    /** "관악산역 807m 이내" 같은 가까운 지하철 안내. null 이면 숨긴다. */
    val subwayInfo: String?,
    val reviewPhotoCount: Int,
    val reviews: List<HospitalReview>,
)

interface HospitalDetailProvider {
    fun detailFor(place: NearbyPlace, extra: HospitalExtraInfo): HospitalDetail
}

/** 시안의 값을 그대로 하드코딩한 임시 구현. 실제 데이터 연동 시 이 객체를 다른 구현체로 바꾼다. */
object MockHospitalDetailProvider : HospitalDetailProvider {

    private val psychiatryDepartments = listOf(
        "정신건강의학과", "일반정신의학과", "중독정신의학과", "수면의학과",
        "법정신의학과", "아동·청소년정신의학과", "노인정신의학과",
    )

    override fun detailFor(place: NearbyPlace, extra: HospitalExtraInfo): HospitalDetail {
        val open = extra.openTime ?: "09:00"
        val close = extra.closeTime ?: "18:00"
        val category = place.category.substringAfterLast('>').trim()
        return HospitalDetail(
            favoriteCount = 12,
            tags = listOf("평일", "토요일", "민생회복 소비쿠폰"),
            lunchStart = "12:40",
            lunchEnd = "14:00",
            weeklyHours = listOf(
                DayHours("월요일", open, close),
                DayHours("화요일", open, close),
                DayHours("수요일", open, close),
                DayHours("목요일", open, close),
                DayHours("금요일", open, close),
                DayHours("토요일", open, "13:00"),
                DayHours("일요일"),
            ),
            departments = if (category.contains("정신")) psychiatryDepartments else listOf(category).filter { it.isNotBlank() },
            parkingAvailable = true,
            subwayInfo = "관악산역 807m 이내",
            reviewPhotoCount = 3,
            reviews = listOf(
                HospitalReview("미소시루223", "리뷰 12", 5.0, "근래 가본 병원 중에 가장 전문가적으로 도움을 받을 수 있었습니다.", "8월 7일 · 1번째 방문 · 예약"),
                HospitalReview("ee23****", "리뷰 12 · 사진 3", 5.0, "원장님이 친절하고, 건물이 깨끗해요.", "8월 11일 · 1번째 방문", photoCount = 1),
            ),
        )
    }
}
