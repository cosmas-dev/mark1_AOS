package com.cosmasbio.mark1.shadow

import android.util.JsonReader
import android.util.JsonToken
import com.cosmasbio.mark1.model.reading.ReadingResultV1
import com.cosmasbio.mark1.model.reading.ScreeningBand
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.StringReader
import kotlin.math.abs

@Serializable
private data class Explanation(
    val schema: String, val validity: String, @SerialName("qc_codes") val qcCodes: List<String>,
    val lanes: List<Lane>, val action: String, @SerialName("rationale_codes") val rationales: List<String>,
) {
    @Serializable
    data class Lane(val lane: String, val analyte: String, @SerialName("band_ref") val band: String,
                    val evidence: List<String>, @SerialName("note_code") val note: String)
}

internal object ExplanationVerifier {
    fun checkHead(binding: Binding, rules: Rules, result: ReadingResultV1): Reason? {
        if (result.record != "dfree.rvlm.result/1" || result.captureId != binding.captureId ||
            result.imageSha256 != binding.imageHash || result.cartridge != binding.cartridge ||
            result.policyVersion != binding.policy || result.modelVersion != binding.model) return Reason.SOURCE
        if (result.lanes.any { it.qcCodes.isNotEmpty() || it.band == ScreeningBand.INVALID }) return Reason.QC
        val ids = setOf("L1","L2")
        if (result.lanes.size != 2 || result.lanes.map { it.lane }.toSet() != ids || rules.lanes.keys != ids)
            return Reason.SCHEMA
        if (!result.l1DeltaOk) return Reason.AGREEMENT
        for (lane in result.lanes) {
            val rule = rules.lanes.getValue(lane.lane)
            if (lane.analyte != rule.analyte || lane.band != rule.band) return Reason.AGREEMENT
            val q = lane.tc ?: return Reason.AGREEMENT
            if (listOf(q.p05,q.p50,q.p95,rule.opticalRatio,rule.delta,rule.positiveBoundary).any { !it.isFinite() || it < 0 } ||
                q.p05 > q.p50 || q.p50 > q.p95 || abs(rule.opticalRatio-q.p50) > rule.delta / 2) return Reason.AGREEMENT
            if (lane.band in setOf(ScreeningBand.POSITIVE, ScreeningBand.POSITIVE_GE_2X) && q.p95 >= rule.positiveBoundary)
                return Reason.AGREEMENT
            if (lane.band == ScreeningBand.NEGATIVE && q.p05 <= rule.positiveBoundary) return Reason.AGREEMENT
            if (lane.band == ScreeningBand.POSITIVE_GE_2X) {
                val twice = rule.twiceBoundary ?: return Reason.POLICY
                if (!twice.isFinite() || twice <= 0 || twice >= rule.positiveBoundary || q.p95 >= twice)
                    return Reason.AGREEMENT
            }
        }
        val evidence = result.evidence
        if (evidence.frame != rules.frame || evidence.units != "px_xywh" ||
            evidence.spots.keys != ids.flatMap { listOf("S.$it.C","S.$it.T") }.toSet()) return Reason.REFERENCE
        for (box in evidence.spots.values) {
            if (box.size != 4 || box[0] < 0 || box[1] < 0 || box[2] <= 0 || box[3] <= 0 ||
                box[0].toLong()+box[2] > rules.width || box[1].toLong()+box[3] > rules.height) return Reason.REFERENCE
        }
        return null
    }

    fun checkText(rules: Rules, result: ReadingResultV1, raw: String): Reason? {
        if (raw.length !in 2..8192) return Reason.SCHEMA
        val explanation = try {
            JsonReader(StringReader(raw)).use { reader ->
                inspect(reader,0)
                if (reader.peek()!=JsonToken.END_DOCUMENT) throw Reject(Reason.SCHEMA)
            }
            Json.decodeFromString<Explanation>(raw)
        } catch (e: Reject) { return e.reason } catch (_: Exception) { return Reason.SCHEMA }
        if (explanation.schema != "dfree.rvlm.explain/1" || explanation.validity != "VALID" ||
            explanation.qcCodes.isNotEmpty()) return Reason.SCHEMA
        if (explanation.lanes.size != 2 || explanation.lanes.map { it.lane }.toSet() != rules.lanes.keys)
            return Reason.REFERENCE
        for (lane in explanation.lanes) {
            val rule = rules.lanes.getValue(lane.lane)
            if (lane.analyte != rule.analyte || lane.band != "H.${lane.lane}.band" ||
                lane.evidence.size != 2 || lane.evidence.toSet() != setOf("S.${lane.lane}.C","S.${lane.lane}.T") ||
                lane.evidence.any { it !in result.evidence.spots }) return Reason.REFERENCE
            if (lane.note != rule.note || lane.note !in setOf("T_SPOT_RETAINED","T_SPOT_REDUCED")) return Reason.POLICY
        }
        if (explanation.action != rules.action || explanation.action !in setOf("CONFIRM_REQUEST","NONE") ||
            explanation.rationales.toSet() != rules.rationales || explanation.rationales.size != rules.rationales.size ||
            explanation.rationales.any { it !in setOf("CONTROL_OK","COMPETITIVE_T_DROP") }) return Reason.POLICY
        // Shadow catalog only. Check the expanded text as well as the SLM action.
        val permitted = when (explanation.action) {
            "CONFIRM_REQUEST" -> setOf("확인 검사를 요청합니다.", "Confirmation requested.")
            "NONE" -> setOf("추가 안내가 없습니다.", "No additional message.")
            else -> emptySet()
        }
        return if (rules.expandedTemplate in permitted) null else Reason.POLICY
    }

    // The code-only contract allows strings, objects and arrays. Reject duplicate fields before deserializing.
    private fun inspect(reader: JsonReader, depth: Int) {
        if (depth > 8) throw Reject(Reason.SCHEMA)
        when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                reader.beginObject()
                val keys = mutableSetOf<String>()
                while (reader.hasNext()) {
                    if (!keys.add(reader.nextName())) throw Reject(Reason.SCHEMA)
                    inspect(reader,depth+1)
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) inspect(reader,depth+1)
                reader.endArray()
            }
            JsonToken.STRING -> reader.nextString()
            JsonToken.NUMBER -> throw Reject(Reason.REFERENCE)
            else -> throw Reject(Reason.SCHEMA)
        }
    }
}
