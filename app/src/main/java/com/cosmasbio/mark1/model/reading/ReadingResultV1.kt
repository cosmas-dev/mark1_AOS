package com.cosmasbio.mark1.model.reading

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ScreeningBand { NEGATIVE, INDETERMINATE, POSITIVE, POSITIVE_GE_2X, INVALID }

/** P0 wire contract. A band belongs to a single analyte within a versioned panel. */
@Serializable
data class ReadingResultV1(
    val record: String,
    @SerialName("capture_id") val captureId: String,
    @SerialName("record_ref") val recordRef: String? = null,
    @SerialName("image_sha256") val imageSha256: String,
    val cartridge: Cartridge,
    val lanes: List<Lane>,
    val evidence: Evidence,
    @SerialName("l1_delta_ok") val l1DeltaOk: Boolean,
    val verifier: List<String>,
    @SerialName("model_ver") val modelVersion: String,
    @SerialName("policy_ver") val policyVersion: String,
    val tier: String,
) {
    @Serializable
    data class Cartridge(
        val lot: String,
        val serial: String,
        @SerialName("panel_id") val panelId: String,
        @SerialName("cal_ver") val calibrationVersion: String,
    )

    @Serializable
    data class Lane(
        val lane: String,
        val analyte: String,
        val band: ScreeningBand?,
        val tc: Quantiles?,
        @SerialName("conc_interval") val concentrationInterval: String?,
        @SerialName("cutoff_regime") val cutoffRegime: String?,
        @SerialName("cutoff_ngml") val cutoffNgMl: Double?,
        @SerialName("qc_codes") val qcCodes: List<String>,
    )

    @Serializable
    data class Quantiles(val p05: Double, val p50: Double, val p95: Double)

    @Serializable
    data class Evidence(val frame: String, val units: String, val spots: Map<String, List<Int>>)

    companion object {
        fun decode(json: String): ReadingResultV1 =
            Json.decodeFromString<ReadingResultV1>(json).also { require(it.record == "dfree.rvlm.result/1") }
    }
}
