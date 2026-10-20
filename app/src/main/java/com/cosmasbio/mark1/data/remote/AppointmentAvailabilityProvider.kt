package com.cosmasbio.mark1.data.remote

import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * 진료 신청 화면에서 날짜·시간을 고를 수 있는지 알려주는 정보.
 *
 * 병원의 진료시간(요일별)과 점심시간으로 만들어지는 시간 목록은 화면에서 계산하고,
 * 이 인터페이스는 거기에 더해 "이미 예약이 찬 날짜/시각"만 돌려준다.
 * 지금은 [MockAppointmentAvailabilityProvider]가 시안과 비슷하게 하드코딩한 값을 주며,
 * 실제 예약 시스템이 생기면 구현체만 바꾸면 화면 코드는 그대로 쓸 수 있다.
 */
interface AppointmentAvailabilityProvider {
    /** 예약할 수 있는 날짜인지. false 면 날짜 칸이 비활성(회색)으로 보인다. */
    fun isDayAvailable(date: LocalDate): Boolean

    /** [date]에 이미 예약이 차서 고를 수 없는 시작 시각들. */
    fun bookedTimes(date: LocalDate): Set<LocalTime>
}

/** 시안처럼 일부 날짜(내일, 4일 뒤)와 일부 시간을 막아 둔 임시 구현. */
object MockAppointmentAvailabilityProvider : AppointmentAvailabilityProvider {
    override fun isDayAvailable(date: LocalDate): Boolean {
        val offset = ChronoUnit.DAYS.between(LocalDate.now(), date)
        return offset != 1L && offset != 4L
    }

    override fun bookedTimes(date: LocalDate): Set<LocalTime> {
        val offset = ChronoUnit.DAYS.between(LocalDate.now(), date)
        return when (offset) {
            0L -> setOf(LocalTime.of(15, 30))
            3L -> setOf(LocalTime.of(11, 0))
            else -> emptySet()
        }
    }
}
