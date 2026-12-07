package com.cosmasbio.mark1.data.reading

import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.model.reading.ReadingResultV1
import com.cosmasbio.mark1.model.reading.ScreeningBand
import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReadingContractTest {
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private fun bytes(name: String) = assets.open(name).use { it.readBytes() }
    private fun json(name: String) = JSONObject(bytes(name).decodeToString())
    private fun sha256(name: String) = MessageDigest.getInstance("SHA-256")
        .digest(bytes(name)).joinToString("") { "%02x".format(it) }

    @Test fun readingRoundTripsEveryBandWithoutLosingEvidence() {
        val result = ReadingResultV1.decode(bytes("result.json").decodeToString())
        assertEquals(Json.parseToJsonElement(bytes("result.json").decodeToString()),
            Json.parseToJsonElement(Json.encodeToString(result)))
        assertEquals(sha256("source.png"), result.imageSha256)
        val baseline = json("baseline.json")
        assertEquals(baseline.getString("panel_id"), result.cartridge.panelId)
        for (lane in result.lanes) {
            assertEquals(baseline.getJSONObject("lane_map").getString(lane.lane), lane.analyte)
        }
        assertEquals(baseline.getJSONObject("web_values").keys().asSequence().toSet(),
            ScreeningBand.entries.map { it.name }.toSet())
        for (band in ScreeningBand.entries + listOf(null)) {
            val variant = result.copy(lanes = result.lanes.map { it.copy(band = band) })
            assertEquals(variant, ReadingResultV1.decode(Json.encodeToString(variant)))
        }
        val unknown = json("result.json").put("record", "dfree.rvlm.result/2")
        assertThrows(IllegalArgumentException::class.java) { ReadingResultV1.decode(unknown.toString()) }
    }

    @Test fun explanationAndOpinionResolveToTheSameEvidence() {
        val result = ReadingResultV1.decode(bytes("result.json").decodeToString())
        val explanation = json("explain.json")
        assertEquals("dfree.rvlm.explain/1", explanation.getString("schema"))
        val lanes = explanation.getJSONArray("lanes")
        assertEquals(result.lanes.size, lanes.length())
        for (i in 0 until lanes.length()) {
            val item = lanes.getJSONObject(i)
            val lane = result.lanes.single { it.lane == item.getString("lane") }
            assertEquals(lane.analyte, item.getString("analyte"))
            assertEquals("H.${lane.lane}.band", item.getString("band_ref"))
            val refs = item.getJSONArray("evidence")
            for (j in 0 until refs.length()) assertEquals(4, result.evidence.spots.getValue(refs.getString(j)).size)
        }
        val opinion = json("opinion.json")
        val final = json("opinion-result.json")
        assertEquals("dfree.opinion/1", opinion.getString("schema"))
        assertEquals("dfree.opinion.result/1", final.getString("record"))
        for (obj in listOf(opinion, final, json("opinion-input.json"))) {
            assertEquals(result.recordRef, obj.getString("record_ref"))
        }
        assertEquals(sha256("opinion-input.json"), final.getString("input_sha256"))
    }
}
