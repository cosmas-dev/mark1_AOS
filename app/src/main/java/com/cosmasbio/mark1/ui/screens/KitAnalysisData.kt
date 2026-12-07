package com.cosmasbio.mark1.ui.screens

import com.cosmasbio.mark1.model.CaptureResult
import org.json.JSONObject
import java.io.File

/** Coordinates belong to the aligned DOT_INT8 frame, never an arbitrary reader photograph. */
internal enum class KitSpot(val storedName: String, val label: String, val x: Float, val y: Float) {
    LC("Left C", "LC", 316.2f, 292.4f),
    LT("Left T", "LT", 316.1f, 473.0f),
    RC("Right C", "RC", 438.4f, 292.4f),
    RT("Right T", "RT", 438.9f, 473.2f),
}

internal data class KitSpotResult(val spot: KitSpot, val score: Double, val present: Boolean)

/** Read the scores already produced by the model for this capture; opening the panel never changes them. */
internal fun storedKitResults(capture: CaptureResult, width: Int, height: Int): List<KitSpotResult>? = runCatching {
    val analysis = requireNotNull(capture.analysis)
    require(analysis.channelName == "DOT_INT8")
    require(width == 820 && height == 768)
    require(analysis.imageWidth == width && analysis.imageHeight == height)
    require(File(analysis.imagePath).canonicalPath == File(capture.imagePath).canonicalPath)
    val values = JSONObject(analysis.rawJson).getJSONArray("spots")
    require(values.length() == KitSpot.entries.size)
    val results = (0 until values.length()).map { index ->
        val value = values.getJSONObject(index)
        val spot = KitSpot.entries.single { it.storedName == value.getString("spot") }
        val score = value.getDouble("score")
        require(score.isFinite() && score in 0.0..1.0)
        val present = value.get("present")
        require(present is Boolean)
        KitSpotResult(spot, score, present)
    }
    require(results.map { it.spot }.toSet().size == KitSpot.entries.size)
    KitSpot.entries.map { spot -> results.single { it.spot == spot } }
}.getOrNull()
