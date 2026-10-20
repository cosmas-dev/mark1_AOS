package com.cosmasbio.mark1.data.remote

/** 진단 목록 한 줄. [detected]가 true 면 "검출", false 면 "미검출". */
data class DiagnosisResult(val name: String, val valueNgMl: Double, val detected: Boolean)

/**
 * 진료 신청 화면에 보여주는, 환자·검사·소속 정보.
 *
 * 지금은 [MockConsultationInfoProvider]가 시안과 같은 값을 하드코딩해서 돌려준다.
 * 실제로는 방금 한 검사 결과(진단 목록·리더기·키트)와 로그인한 사용자·소속 정보로 채운다.
 * 그때 [ConsultationInfoProvider] 구현체만 바꾸면 화면 코드는 그대로 쓸 수 있다.
 */
data class ConsultationInfo(
    val diagnoses: List<DiagnosisResult>,
    val readerModel: String,
    val kitModel: String,
    val diagnosisLocation: String,
    val patientName: String,
    val patientAge: Int,
    val patientEmail: String,
    val patientPhone: String,
    val patientAddress: String,
    val companyName: String,
    val vehicleType: String,
    val vehicleNumber: String,
)

interface ConsultationInfoProvider {
    fun currentInfo(): ConsultationInfo
}

/** 시안의 값을 그대로 하드코딩한 임시 구현. 실제 데이터 연동 시 이 객체를 다른 구현체로 바꾼다. */
object MockConsultationInfoProvider : ConsultationInfoProvider {
    override fun currentInfo() = ConsultationInfo(
        diagnoses = listOf(
            DiagnosisResult("암페타민", 0.11, detected = true),
            DiagnosisResult("마리화나", 0.17, detected = true),
            DiagnosisResult("코카인", 0.0, detected = false),
            DiagnosisResult("아편류", 0.0, detected = false),
            DiagnosisResult("메스암페타민", 0.0, detected = false),
            DiagnosisResult("케타민", 0.0, detected = false),
            DiagnosisResult("엑스터시", 0.0, detected = false),
        ),
        readerModel = "COSMAS001",
        kitModel = "COSMAS001 KIT",
        diagnosisLocation = "서울 관악구 호암로 597",
        patientName = "홍길동",
        patientAge = 31,
        patientEmail = "cosmas@cosmas.com",
        patientPhone = "010-0000-0000",
        patientAddress = "서울 관악구 호암로 597",
        companyName = "고스마 화물",
        vehicleType = "차량유형",
        vehicleNumber = "부산40라 2222",
    )
}
