package com.cosmasbio.mark1.data.remote

/**
 * 병원 목록에 같이 보여주는 부가 정보(예약 접수 · 현재 대기 · 진료시간 · 거리 · 리뷰).
 *
 * 네이버 지역 검색 API 는 이름/주소/전화/좌표만 주기 때문에 이 정보는 별도 출처가 필요하다.
 * 지금은 [MockHospitalExtraInfoProvider] 가 시안과 같은 값을 하드코딩해서 돌려주며,
 * 실제 데이터(예약 시스템, 건강보험심사평가원 진료시간, 리뷰 등)가 준비되면
 * [HospitalExtraInfoProvider] 구현체만 교체하면 화면 코드는 그대로 쓸 수 있다.
 */
data class HospitalExtraInfo(
    /** 예약 접수 가능 여부. true 면 "예약 접수" 태그를 보여준다. */
    val reservationAvailable: Boolean = false,
    /** 현재 대기 인원. null 이면 "현재 대기" 태그를 숨긴다. */
    val waitingCount: Int? = null,
    /** 오늘 진료 시작/종료 시각 ("09:00"). 하나라도 null 이면 진료시간을 숨긴다. */
    val openTime: String? = null,
    val closeTime: String? = null,
    /** 표시할 거리(km). null 이면 현재 위치 기준으로 계산한 실제 거리를 쓴다. */
    val distanceKm: Double? = null,
    /** 별점. null 이면 별점을 숨긴다. */
    val rating: Double? = null,
    /** 리뷰 수. null 이면 "리뷰 미제공"으로 표시한다. */
    val reviewCount: Int? = null,
)

interface HospitalExtraInfoProvider {
    /**
     * @param rank 거리순 목록에서의 순번(0부터). 하드코딩 값을 순서대로 배정하는 데 쓴다.
     */
    fun infoFor(place: NearbyPlace, rank: Int): HospitalExtraInfo
}

/** 시안의 값을 그대로 하드코딩한 임시 구현. 실제 데이터 연동 시 이 객체를 다른 구현체로 바꾼다. */
object MockHospitalExtraInfoProvider : HospitalExtraInfoProvider {

    // 앞의 세 개는 시안과 동일하고, 이후는 같은 형식의 예시 값이다. 거리는 순번이 늘수록 커진다.
    private val samples = listOf(
        HospitalExtraInfo(true, 1, "09:00", "18:00", 2.6, 5.0, 25),
        HospitalExtraInfo(true, 1, "09:30", "17:30", 5.3, 4.5, 45),
        HospitalExtraInfo(true, 1, "09:30", "17:30", 7.4, null, null),
        HospitalExtraInfo(true, 2, "09:00", "18:30", 8.1, 4.8, 112),
        HospitalExtraInfo(false, null, "10:00", "19:00", 8.9, 4.2, 18),
        HospitalExtraInfo(true, 3, "09:00", "18:00", 9.6, 4.6, 63),
        HospitalExtraInfo(false, null, "09:30", "17:00", 10.4, null, null),
        HospitalExtraInfo(true, 1, "09:00", "18:00", 11.2, 4.9, 87),
        HospitalExtraInfo(true, 2, "10:00", "18:30", 12.0, 4.1, 9),
        HospitalExtraInfo(false, null, "09:00", "17:30", 12.8, 4.4, 31),
        HospitalExtraInfo(true, 1, "09:30", "18:00", 13.5, null, null),
        HospitalExtraInfo(true, 4, "09:00", "19:00", 14.3, 4.7, 54),
    )

    override fun infoFor(place: NearbyPlace, rank: Int): HospitalExtraInfo {
        if (rank < samples.size) return samples[rank]
        // 샘플보다 많은 항목은 마지막 값을 거리만 늘려서 이어 붙인다.
        val last = samples.last()
        return last.copy(distanceKm = (last.distanceKm ?: 0.0) + 0.8 * (rank - samples.size + 1))
    }
}
