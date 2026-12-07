package com.cosmasbio.mark1.analyzer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@RunWith(AndroidJUnit4::class)
class DotPresenceAnalyzerTest {
    @Test
    fun bundledModelMatchesGoldenDecisionsOnNativePngs() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val appAssets = instrumentation.targetContext.assets
        val fixtures = instrumentation.context.assets
        val evidence = JSONArray()

        // Frozen desktop decisions in left C, left T, right C, right T order.
        val samples = listOf(
            Triple(appAssets, "dot/sample.png", listOf(true, true, true, true)), // D0382
            Triple(fixtures, "four_spot/D0080.png", listOf(true, false, true, false)),
            Triple(fixtures, "four_spot/D0493.png", listOf(false, true, false, false)),
        )
        for ((assets, path, expected) in samples) {
            val bitmap = assets.open(path).use { requireNotNull(BitmapFactory.decodeStream(it)) }
            try {
                assertTrue(path, DotReferenceFrame.matches(bitmap))
                val actual = DotPresenceAnalyzer.analyze(appAssets, bitmap)
                assertEquals(path, DotPresenceAnalyzer.Spot.entries, actual.map { it.spot })
                assertEquals(path, expected, actual.map { it.present })
                evidence.put(JSONObject().apply {
                    put("sample", path)
                    put("spots", JSONArray().apply {
                        actual.forEach { call -> put(JSONObject().apply {
                            put("spot", call.spot.label)
                            put("score", call.score)
                            put("present", call.present)
                        }) }
                    })
                })
                Log.i("DotModelVerification", "$path ${actual.map { "${it.spot.label}=${it.score}/${it.present}" }}")
                val overlay = DotDetectionOverlay.render(bitmap, actual)
                try {
                    assertEquals(bitmap.width, overlay.width)
                    assertEquals(bitmap.height, overlay.height)
                    actual.forEach { call ->
                        val x = call.spot.centerX.toInt()
                        val y = (call.spot.centerY + 32f).toInt()
                        val markerDrawn = overlay.getPixel(x, y) != bitmap.getPixel(x, y)
                        assertEquals("$path ${call.spot}", call.present, markerDrawn)
                    }
                } finally {
                    overlay.recycle()
                }
            } finally {
                bitmap.recycle()
            }
        }
        if (InstrumentationRegistry.getArguments().getString("exportDotComparison") == "true") {
            File(instrumentation.targetContext.filesDir, "dot-model-verification.json").writeText(evidence.toString(2))
        }
    }
    @Test
    fun rejectsAnImageWithTheSameDimensionsButDifferentFrame() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        val bitmap = assets.open("dot/sample.png").use { requireNotNull(BitmapFactory.decodeStream(it)) }
        val changedFrame = checkNotNull(bitmap.copy(Bitmap.Config.ARGB_8888, true))
        try {
            changedFrame.setPixel(0, 0, Color.MAGENTA)
            assertFalse(DotReferenceFrame.matches(changedFrame))
        } finally {
            changedFrame.recycle()
            bitmap.recycle()
        }
    }

}
