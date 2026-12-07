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
            DiagnosisResult("Amphetamine", 0.11, detected = true),
            DiagnosisResult("Marijuana", 0.17, detected = true),
            DiagnosisResult("Cocaine", 0.0, detected = false),
            DiagnosisResult("Opiates", 0.0, detected = false),
            DiagnosisResult("Methamphetamine", 0.0, detected = false),
            DiagnosisResult("Ketamine", 0.0, detected = false),
            DiagnosisResult("Ecstasy", 0.0, detected = false),
        ),
        readerModel = "COSMAS001",
        kitModel = "COSMAS001 KIT",
        diagnosisLocation = "597 Hoam-ro, Gwanak-gu, Seoul",
        patientName = "Gildong Hong",
        patientAge = 31,
        patientEmail = "cosmas@cosmas.com",
        patientPhone = "010-0000-0000",
        patientAddress = "597 Hoam-ro, Gwanak-gu, Seoul",
        companyName = "COSMAS Freight",
        vehicleType = "Vehicle type",
        vehicleNumber = "Busan 40A 2222",
    )
}
